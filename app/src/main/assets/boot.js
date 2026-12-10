// Classic script, loaded after the reader module is requested but before it runs.
// The app can ask for a book before the engine is ready, so the request is held
// here and handed on when the engine arrives. Losing an early request is a reader
// that spins for twelve seconds and then says the book did not open.
(function () {
    window.MaktabaBoot = function (url, cfi, prefs, plugins, fraction) {
        window.__mkBoot = [url, cfi, prefs, plugins, fraction];
        if (window.Reader && typeof window.Reader.open === 'function') {
            window.Reader.open(url, cfi, prefs, plugins, fraction);
        }
    };

    // Anything that breaks before or inside the module has to reach the app,
    // otherwise all the app knows is that nothing happened.
    window.MaktabaReport = function (text) {
        try {
            if (window.Android) window.Android.error(String(text));
        } catch (e) { /* the app is gone */ }
    };

    window.addEventListener('error', function (event) {
        var target = event && event.target;
        var message = event && (event.message || (event.error && event.error.message));
        if (!message && target && target.tagName === 'SCRIPT') {
            message = 'script failed: ' + (target.src || 'inline');
        }
        window.MaktabaReport(message || 'error');
    }, true);

    window.addEventListener('unhandledrejection', function (event) {
        var reason = event && event.reason;
        window.MaktabaReport('rejection: ' + ((reason && reason.message) || reason));
    });

    var moduleTag = document.querySelector('script[type="module"][src="reader.js"]');
    if (moduleTag) {
        moduleTag.addEventListener('error', function () {
            window.MaktabaReport('reader.js did not load');
        });
    }
})();
