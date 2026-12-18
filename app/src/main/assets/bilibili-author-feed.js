(function () {
  if (window.__vpBiliFeedInstalled) return;
  window.__vpBiliFeedInstalled = true;
  const selectedMid = __VP_AUTHOR_MID__;
  try { window.vpBiliFeed.postMessage('__vp_bilibili_observer_ready__'); } catch (_) {}
  const fallbackPath = '/x/series/recArchivesByKeywords';
  const feedPaths = new Set(['/x/space/wbi/arc/search', '/x/space/arc/search', fallbackPath]);
  let fallbackMode = false;

  const allowed = (raw) => {
    try {
      const url = new URL(raw, location.href);
      if (url.protocol !== 'https:' || url.hostname !== 'api.bilibili.com' ||
        !feedPaths.has(url.pathname) || url.searchParams.getAll('mid').length !== 1 ||
        url.searchParams.get('mid') !== selectedMid || url.searchParams.getAll('pn').length !== 1 ||
        url.searchParams.getAll('ps').length !== 1) return false;
      return url.pathname === fallbackPath ||
        url.searchParams.getAll('w_rid').length <= 1;
    } catch (_) {
      return false;
    }
  };

  const send = (url, status, body) => {
    try {
      window.vpBiliFeed.postMessage(JSON.stringify({ url, status, body }));
    } catch (_) {}
  };

  const originalFetch = window.fetch;
  const interceptedUrls = new Set();
  const replayedUrls = new Set();
  const acceptedUrl = (raw) => {
    try {
      const url = new URL(raw, location.href);
      return allowed(url.href) ? url.href : null;
    } catch (_) {
      return null;
    }
  };

  const replayMissedResource = (raw) => {
    const url = acceptedUrl(raw);
    if (!url || interceptedUrls.has(url) || replayedUrls.has(url)) return;
    replayedUrls.add(url);
    originalFetch.call(window, url, {
      credentials: 'include',
      cache: 'no-store',
      headers: { Accept: 'application/json, text/plain, */*' },
    }).then((response) => {
      response.clone().text().then((body) => send(url, response.status, body));
    }).catch(() => send(url, 0, ''));
  };

  try {
    const resourceObserver = new PerformanceObserver((list) => {
      for (const entry of list.getEntries()) replayMissedResource(entry.name);
    });
    resourceObserver.observe({ type: 'resource', buffered: true });
  } catch (_) {
    try {
      const scanResources = () => {
        for (const entry of performance.getEntriesByType('resource')) replayMissedResource(entry.name);
      };
      scanResources();
      const timer = setInterval(scanResources, 1000);
      setTimeout(() => clearInterval(timer), 35000);
    } catch (_) {}
  }
  window.fetch = function (input, init) {
    const raw = typeof input === 'string' || input instanceof URL ? String(input) : input && input.url;
    const url = raw ? acceptedUrl(raw) : null;
    if (url) interceptedUrls.add(url);
    const promise = originalFetch.apply(this, arguments);
    if (url) {
      promise.then((response) => {
        response.clone().text().then((body) => send(url, response.status, body));
      }).catch(() => {});
    }
    return promise;
  };

  const originalOpen = XMLHttpRequest.prototype.open;
  const originalSend = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.open = function (method, url) {
    this.__vpBiliUrl = url;
    return originalOpen.apply(this, arguments);
  };
  XMLHttpRequest.prototype.send = function () {
    const url = this.__vpBiliUrl ? acceptedUrl(this.__vpBiliUrl) : null;
    if (url) {
      interceptedUrls.add(url);
      this.addEventListener('load', function () {
        try {
          const body = this.responseType === 'json' ? JSON.stringify(this.response) : this.responseText;
          send(url, this.status, body);
        } catch (_) {}
      });
    }
    return originalSend.apply(this, arguments);
  };

  const loadFallbackPage = async (page) => {
    fallbackMode = true;
    const pageNumber = String(Math.max(1, Number(page) || 1));
    const endpoints = [
      {
        path: fallbackPath,
        params: { mid: selectedMid, keywords: '', pn: pageNumber, ps: '30', orderby: 'pubdate' },
      },
      {
        path: '/x/space/arc/search',
        params: { mid: selectedMid, pn: pageNumber, ps: '30' },
      },
    ];
    let lastResponse = null;
    for (const endpoint of endpoints) {
      const url = new URL(`https://api.bilibili.com${endpoint.path}`);
      for (const [key, value] of Object.entries(endpoint.params)) url.searchParams.set(key, value);
      try {
        const response = await originalFetch.call(window, url.href, {
          credentials: 'include',
          headers: { Accept: 'application/json' },
        });
        const body = await response.clone().text();
        let json = null;
        try { json = JSON.parse(body); } catch (_) {}
        const data = json && json.data;
        const hasVideoList = Array.isArray(data && data.archives) ||
          Array.isArray(data && data.list && data.list.vlist) ||
          Array.isArray(data && data.list && data.list.archives);
        if (response.ok && Number(json && json.code) === 0 && hasVideoList) {
          send(url.href, response.status, body);
          return true;
        }
        lastResponse = { url: url.href, status: response.status, body };
      } catch (_) {
        lastResponse = { url: url.href, status: 0, body: '' };
      }
    }
    if (lastResponse) send(lastResponse.url, lastResponse.status, lastResponse.body);
    return false;
  };

  window.__vpBiliFallbackPage = (page) => loadFallbackPage(page || 1);

  window.__vpBiliNextPage = function (currentPage) {
    if (fallbackMode) return loadFallbackPage((Number(currentPage) || 1) + 1);
    const selectors = ['.vui_pagenation--btn-next', '.be-pager-next', '[aria-label="下一页"]'];
    let button = null;
    for (const selector of selectors) {
      button = document.querySelector(selector);
      if (button) break;
    }
    if (!button) {
      button = Array.from(document.querySelectorAll('button,a,[role="button"],.vui_pagenation--btn'))
        .find((node) => /^(下一页|下页|next)$/i.test((node.innerText || node.getAttribute('aria-label') || '').trim()));
    }
    if (!button || button.disabled || button.getAttribute('aria-disabled') === 'true' ||
      button.classList.contains('vui_pagenation--btn-disabled') || button.classList.contains('is-disabled')) return false;
    button.click();
    return true;
  };
})();
