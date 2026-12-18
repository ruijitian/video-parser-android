const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const test = require('node:test');

const mid = '3537107247172282';
const source = fs.readFileSync(path.join(__dirname, '../app/src/main/assets/bilibili-author-feed.js'), 'utf8');

function makeResponse(status, body) {
  return { status, ok: status >= 200 && status < 300, clone: () => ({ text: async () => body }) };
}

function harness(fetchResponses = []) {
  const messages = [];
  const fetchCalls = [];
  let clicked = 0;
  let responseIndex = 0;
  const resourceObservers = [];
  class MockPerformanceObserver {
    constructor(callback) { this.callback = callback; }
    observe(options) { if (options.type === 'resource') resourceObservers.push(this); }
  }
  const button = {
    disabled: false,
    getAttribute: () => null,
    classList: { contains: () => false },
    click: () => clicked++,
  };
  function XMLHttpRequest() {
    this.status = 200;
    this.responseType = '';
    this.responseText = '{"code":0}';
    this.listeners = [];
  }
  XMLHttpRequest.prototype.open = function () {};
  XMLHttpRequest.prototype.send = function () { this.listeners.forEach((listener) => listener.call(this)); };
  XMLHttpRequest.prototype.addEventListener = function (_, listener) { this.listeners.push(listener); };
  const response = makeResponse(200, '{"code":0}');
  const window = {
    vpBiliFeed: { postMessage: (message) => {
      try { messages.push(JSON.parse(message)); } catch (_) { messages.push(message); }
    } },
    fetch: async (url) => {
      fetchCalls.push(String(url));
      return fetchResponses[responseIndex++] || response;
    },
  };
  const document = {
    querySelector: (selector) => selector === '.vui_pagenation--btn-next' ? button : null,
    querySelectorAll: () => [],
  };
  const script = source.replace('__VP_AUTHOR_MID__', JSON.stringify(mid));
  vm.runInNewContext(script, { window, URL, location: { href: `https://space.bilibili.com/${mid}/video` }, document, XMLHttpRequest, PerformanceObserver: MockPerformanceObserver });
  const observerReady = messages.includes('__vp_bilibili_observer_ready__');
  messages.length = 0;
  return {
    window,
    XMLHttpRequest,
    messages,
    observerReady,
    fetchCalls,
    observeResource(name) {
      for (const observer of resourceObservers) observer.callback({ getEntries: () => [{ name }] });
    },
    get clicked() { return clicked; },
    response,
  };
}

test('signals observer readiness before waiting for profile responses', () => {
  assert.equal(harness().observerReady, true);
});

test('captures an official profile response missed by fetch and XHR hooks', async () => {
  const body = JSON.stringify({ code: 0, data: { list: { vlist: [] }, page: { pn: 1, ps: 30, count: 0 } } });
  const h = harness([makeResponse(200, body)]);
  const url = `https://api.bilibili.com/x/space/wbi/arc/search?mid=${mid}&pn=1&ps=30&w_rid=signature`;

  h.observeResource(url);
  await new Promise((resolve) => setImmediate(resolve));
  assert.deepEqual(h.fetchCalls, [url]);
  assert.equal(h.messages.length, 1);
  assert.equal(h.messages[0].body, body);
  h.observeResource(url);
  await new Promise((resolve) => setImmediate(resolve));
  assert.equal(h.fetchCalls.length, 1);
  h.observeResource(url.replace(`mid=${mid}`, 'mid=123'));
  assert.equal(h.fetchCalls.length, 1);
});
test('captures only the official feed for the selected mid and leaves Fetch responses unchanged', async () => {
  const h = harness();
  const valid = `https://api.bilibili.com/x/space/wbi/arc/search?mid=${mid}&pn=1&ps=30&w_rid=signature`;
  assert.equal(await h.window.fetch(valid), h.response);
  await new Promise((resolve) => setImmediate(resolve));
  assert.equal(h.messages.length, 1);
  assert.equal(h.messages[0].url, valid);
  await h.window.fetch(valid.replace(`mid=${mid}`, 'mid=123'));
  await h.window.fetch(valid.replace('api.bilibili.com', 'evil.example'));
  const legacy = `https://api.bilibili.com/x/space/arc/search?mid=${mid}&pn=1&ps=30`;
  await h.window.fetch(legacy);
  await new Promise((resolve) => setImmediate(resolve));
  assert.equal(h.messages.length, 2);
  assert.equal(h.messages[1].url, legacy);
});

test('captures matching XHR responses and advances only through the next-page control', () => {
  const h = harness();
  const xhr = new h.XMLHttpRequest();
  xhr.open('GET', `https://api.bilibili.com/x/space/wbi/arc/search?mid=${mid}&pn=2&ps=30&w_rid=signature`);
  xhr.send();
  assert.equal(h.messages.length, 1);
  assert.equal(h.messages[0].body, '{"code":0}');
  assert.equal(h.window.__vpBiliNextPage(), true);
  assert.equal(h.clicked, 1);
});

test('falls back to the legacy public feed when the series endpoint is unavailable and paginates it', async () => {
  const firstPage = JSON.stringify({ code: 0, data: { archives: [{ bvid: 'BV1dhCWzHEzx' }] } });
  const responses = [
    makeResponse(412, '{"code":-412}'),
    makeResponse(200, firstPage),
    makeResponse(200, firstPage),
  ];
  const h = harness(responses);

  assert.equal(await h.window.__vpBiliFallbackPage(2), true);
  assert.equal(h.messages.length, 1);
  assert.match(h.messages[0].url, /\/x\/space\/arc\/search\?/);
  assert.equal(new URL(h.messages[0].url).searchParams.get('mid'), mid);
  assert.equal(new URL(h.messages[0].url).searchParams.get('pn'), '2');

  assert.equal(await h.window.__vpBiliNextPage(2), true);
  assert.equal(h.messages.length, 2);
  assert.equal(new URL(h.messages[1].url).searchParams.get('pn'), '3');
  assert.equal(h.fetchCalls.length, 3);
});
