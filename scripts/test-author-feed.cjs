const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const owner = 'MS4wLjABAAAA_example';
const feed = `https://www.douyin.com/aweme/v1/web/aweme/post/?sec_user_id=${owner}&max_cursor=0&a_bogus=signed%2Bquery`;
const source = fs.readFileSync(path.join(__dirname, '../app/src/main/assets/douyin-author-feed.js'), 'utf8')
    .replace('__VP_AUTHOR_SEC_UID__', JSON.stringify(owner));
const settle = () => new Promise(resolve => setImmediate(() => setImmediate(resolve)));

function browser(body = '{"aweme_list":[],"has_more":0,"max_cursor":0}', options = {}) {
    const messages = [], requests = [];
    class Xhr extends EventTarget {
        open(...args) { this.openArgs = args; }
        send(...args) { this.sendArgs = args; }
    }
    const response = new Response(body, { status: options.status || 200 });
    const originalPromise = Promise.resolve(response);
    const page = { URL, WeakMap, XMLHttpRequest: Xhr,
        location: { href: `https://www.douyin.com/user/${owner}` },
        vpAuthorFeed: { postMessage: value => messages.push(JSON.parse(value)) },
        fetch: function (...args) { requests.push(args); return originalPromise; } };
    page.window = page;
    page.top = options.childFrame ? {} : page;
    vm.runInNewContext(source, page);
    return { page, messages, requests, response, originalPromise };
}

test('fetch observes one real response, preserving the original promise, arguments and readable body', async () => {
    const b = browser();
    const init = { credentials: 'include', headers: { custom: 'unchanged' } };
    const promise = b.page.fetch(feed, init);
    assert.equal(promise, b.originalPromise);
    const response = await promise;
    assert.equal(await response.text(), '{"aweme_list":[],"has_more":0,"max_cursor":0}');
    await settle();
    assert.equal(b.requests.length, 1);
    assert.equal(b.requests[0][0], feed);
    assert.equal(b.requests[0][1], init);
    assert.equal(b.messages.length, 1);
    assert.equal(b.messages[0].url, feed);
    assert.equal(b.messages[0].status, 200);
});

test('rejects other owners, endpoints, origins and duplicate owner parameters', async () => {
    for (const url of [feed.replace(owner, 'different_user'), feed.replace('/post/', '/favorite/'),
        feed.replace('www.douyin.com', 'www.douyin.com.evil.example'), `${feed}&sec_user_id=${owner}`,
        `${feed}&sec_uid=different_user`]) {
        const b = browser();
        await b.page.fetch(url);
        await settle();
        assert.equal(b.requests.length, 1);
        assert.equal(b.messages.length, 0);
    }
});

test('XHR text and JSON are observed after completion, preserving native open and send', () => {
    for (const responseType of ['', 'json']) {
        const b = browser();
        const xhr = new b.page.XMLHttpRequest();
        xhr.open('GET', feed, true);
        const input = { unchanged: true };
        xhr.send(input);
        xhr.status = 200;
        xhr.responseType = responseType;
        xhr.responseText = '{"has_more":1}';
        xhr.response = { has_more: 1 };
        xhr.dispatchEvent(new Event('loadend'));
        xhr.dispatchEvent(new Event('loadend'));
        assert.deepEqual(xhr.openArgs, ['GET', feed, true]);
        assert.equal(xhr.sendArgs[0], input);
        assert.equal(b.messages.length, 1);
        assert.equal(JSON.parse(b.messages[0].body).has_more, 1);
    }
});

test('captures HTTP failure for diagnostics and ignores oversized bodies and child frames', async () => {
    const failed = browser('denied', { status: 403 });
    await failed.page.fetch({ url: feed });
    await settle();
    assert.equal(failed.messages[0].status, 403);
    const large = browser('x'.repeat(5 * 1024 * 1024 + 1));
    await large.page.fetch(feed);
    await settle();
    assert.equal(large.messages.length, 0);
    const child = browser('', { childFrame: true });
    await child.page.fetch(feed);
    await settle();
    assert.equal(child.messages.length, 0);
});
