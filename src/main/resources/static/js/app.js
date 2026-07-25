/*
 * Application JavaScript, served from this origin so the strict CSP
 * ("script-src 'self'", spec §7.5) needs no exception for inline code.
 *
 * Right now this only wires the CSRF token into fetch/HTMX requests. Those
 * calls are authenticated by the session cookie, which makes them forgeable
 * across sites exactly like a form - so CSRF protection stays enabled for
 * /api/** and the token has to travel in a header (spec §7.4).
 */
(function () {
  "use strict";

  function csrf() {
    var token = document.querySelector('meta[name="_csrf"]');
    var header = document.querySelector('meta[name="_csrf_header"]');
    if (!token || !header || !token.content || !header.content) {
      return null;
    }
    return { header: header.content, token: token.content };
  }

  // HTMX is not bundled yet (it arrives with the import and chat screens); the
  // listener is registered up front so those pages need no extra wiring.
  document.body.addEventListener("htmx:configRequest", function (event) {
    var c = csrf();
    if (c) {
      event.detail.headers[c.header] = c.token;
    }
  });
})();
