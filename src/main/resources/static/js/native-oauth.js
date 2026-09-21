/* Native OAuth only transports Strava's one-time response back to the existing server session. */
(function (root) {
  'use strict';

  var CALLBACK_PATH = '/connections/strava/callback';
  var ALLOWED_KEYS = new Set(['code', 'scope', 'error', 'state']);

  function callbackTarget(raw, origin) {
    if (typeof raw !== 'string' || raw.length === 0 || raw.length > 4096) throw new Error('INVALID');
    var expected = new URL(origin);
    var incoming = new URL(raw);
    if (expected.protocol !== 'https:' || incoming.protocol !== 'hybrx:' ||
        incoming.username || incoming.password || incoming.port || incoming.hash ||
        incoming.hostname !== expected.hostname || incoming.pathname !== CALLBACK_PATH) {
      throw new Error('INVALID');
    }
    var counts = new Map();
    incoming.searchParams.forEach(function (_, key) {
      if (!ALLOWED_KEYS.has(key)) throw new Error('INVALID');
      counts.set(key, (counts.get(key) || 0) + 1);
    });
    if ([...counts.values()].some(function (count) { return count !== 1; })) throw new Error('INVALID');
    var state = incoming.searchParams.get('state');
    var code = incoming.searchParams.get('code');
    var scope = incoming.searchParams.get('scope');
    var error = incoming.searchParams.get('error');
    if (!state || !/^[A-Za-z0-9_-]{43}$/.test(state) || Boolean(code) === Boolean(error) ||
        code && code.length > 512 || scope && (scope.length > 256 || !code) ||
        error && error.length > 120) throw new Error('INVALID');
    var clean = new URL(CALLBACK_PATH, expected.origin);
    ['code', 'scope', 'error', 'state'].forEach(function (key) {
      var value = incoming.searchParams.get(key);
      if (value !== null) clean.searchParams.set(key, value);
    });
    return clean.toString();
  }

  function authorizationUrl(raw) {
    if (typeof raw !== 'string' || raw.length > 4096) throw new Error('INVALID');
    var url = new URL(raw);
    if (url.protocol !== 'https:' || url.hostname !== 'www.strava.com' ||
        url.pathname !== '/oauth/mobile/authorize' || url.username || url.password || url.hash) {
      throw new Error('INVALID');
    }
    return url.toString();
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = { callbackTarget: callbackTarget, authorizationUrl: authorizationUrl };
    return;
  }

  var plugins = root.Capacitor && root.Capacitor.Plugins;
  var app = plugins && plugins.App;
  var browser = plugins && plugins.Browser;
  if (!app || !browser) return;

  async function acceptDeepLink(raw) {
    var target;
    try { target = callbackTarget(raw, root.location.origin); }
    catch (_) { return; }
    var state = new URL(target).searchParams.get('state');
    if (root.sessionStorage.getItem('hybrx.oauth.return') === state) return;
    // Store only the random state, never Strava's one-time authorization code.
    root.sessionStorage.setItem('hybrx.oauth.return', state);
    try { await browser.close(); } catch (_) { /* Android closes the custom tab itself. */ }
    root.location.assign(target);
  }

  app.addListener('appUrlOpen', function (event) {
    if (event && event.url) acceptDeepLink(event.url);
  });
  app.getLaunchUrl().then(function (event) {
    if (event && event.url) acceptDeepLink(event.url);
  }).catch(function () { /* A missing cold-start URL is the normal case. */ });

  var opening = false;
  root.document.addEventListener('click', async function (event) {
    var anchor = event.target.closest && event.target.closest('[data-native-strava-connect]');
    if (!anchor || opening) return;
    event.preventDefault();
    opening = true;
    try {
      var token = root.document.querySelector('meta[name="_csrf"]');
      var header = root.document.querySelector('meta[name="_csrf_header"]');
      if (!token || !token.content || !header || !header.content) throw new Error('SESSION');
      var headers = { Accept: 'application/json' };
      headers[header.content] = token.content;
      var response = await root.fetch('/api/mobile/strava/authorize', {
        method: 'POST', headers: headers, credentials: 'same-origin', cache: 'no-store',
        redirect: 'error'
      });
      if (!response.ok) throw new Error('REQUEST');
      var payload = await response.json();
      await browser.open({ url: authorizationUrl(payload.authorizationUrl) });
    } catch (_) {
      // Preserve the existing browser flow if the plugin or mobile endpoint is unavailable.
      root.location.assign(anchor.href);
    } finally { opening = false; }
  });
}(typeof window === 'undefined' ? globalThis : window));
