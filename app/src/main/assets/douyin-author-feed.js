(function () {
    'use strict';
    if (window !== window.top || window.__vpAuthorCaptureInstalled) return;
    Object.defineProperty(window, '__vpAuthorCaptureInstalled', { value: true });
    var owner = __VP_AUTHOR_SEC_UID__;
    var limit = 5 * 1024 * 1024;
    function feedUrl(raw) {
        try {
            var url = new URL(raw, location.href);
            if (url.origin !== 'https://www.douyin.com' || url.username || url.password ||
                url.pathname !== '/aweme/v1/web/aweme/post/') return null;
            var users = url.searchParams.getAll('sec_user_id').concat(url.searchParams.getAll('sec_uid'));
            if (!users.length || users.some(function (value) { return value !== owner; }) ||
                url.searchParams.getAll('sec_user_id').length > 1 || url.searchParams.getAll('sec_uid').length > 1) return null;
            return url.href;
        } catch (_) { return null; }
    }
    function emit(url, status, body) {
        if (typeof body !== 'string' || body.length > limit) return;
        try { vpAuthorFeed.postMessage(JSON.stringify({ url: url, status: status, body: body })); } catch (_) {}
    }
    // Observe the browser's real response. Do not replay signed requests through another HTTP stack.
    var originalFetch = window.fetch;
    if (originalFetch) window.fetch = function () {
        var args = arguments;
        var raw = args[0] && typeof args[0].url === 'string' ? args[0].url : String(args[0]);
        var url = feedUrl(raw);
        var promise = originalFetch.apply(this, args);
        if (url) promise.then(function (response) {
            var clone = response.clone();
            if (Number(clone.headers.get('Content-Length')) > limit) return;
            clone.text().then(function (body) { emit(url, response.status, body); }).catch(function () {});
        }).catch(function () {});
        return promise;
    };
    var proto = window.XMLHttpRequest && window.XMLHttpRequest.prototype;
    if (proto) {
        var urls = new WeakMap();
        var originalOpen = proto.open;
        var originalSend = proto.send;
        proto.open = function (method, raw) {
            urls.set(this, feedUrl(raw));
            return originalOpen.apply(this, arguments);
        };
        proto.send = function () {
            var xhr = this;
            var url = urls.get(xhr);
            if (url) xhr.addEventListener('loadend', function () {
                try {
                    var body = xhr.responseType === 'json' ? JSON.stringify(xhr.response) : xhr.responseText;
                    emit(url, xhr.status, body);
                } catch (_) {}
            }, { once: true });
            return originalSend.apply(this, arguments);
        };
    }
})();
