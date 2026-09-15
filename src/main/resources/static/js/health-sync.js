/* A foreground read belongs to the session that requested it. No tokens or health data are persisted here. */
(function (root) {
  'use strict';

  function validateResult(result, expectedProvider, windows) {
    if (!result || result.version !== 1 || result.provider !== expectedProvider ||
        !Array.isArray(result.days) || result.days.length > 7) throw new Error('INVALID');
    var allowed = new Set(windows.map(function (window) { return window.date; }));
    var seen = new Set();
    return result.days.map(function (day) {
      if (!day || !allowed.has(day.date) || seen.has(day.date) ||
          !Number.isSafeInteger(day.steps) || day.steps < 0 || day.steps > 200000) throw new Error('INVALID');
      seen.add(day.date);
      return { date: day.date, steps: day.steps };
    });
  }

  function withTimeout(promise, milliseconds) {
    var timer;
    return Promise.race([promise, new Promise(function (_, reject) {
      timer = setTimeout(function () { reject(new Error('TIMEOUT')); }, milliseconds);
    })]).finally(function () { clearTimeout(timer); });
  }

  // Export the protocol validator for executable tests, without introducing a frontend build step.
  if (typeof module === 'object' && module.exports) {
    module.exports = { validateResult: validateResult, withTimeout: withTimeout };
    return;
  }
  var card = root.document.querySelector('[data-health-card]');
  if (!card || card.dataset.initialised) return;
  card.dataset.initialised = 'true';
  var status = card.querySelector('[data-health-status]');
  var consent = card.querySelector('[data-health-consent]');
  var sync = card.querySelector('[data-health-sync]');
  var erase = card.querySelector('[data-health-erase]');
  var body = card.querySelector('[data-health-history]');
  var controls = card.querySelector('[data-health-controls]');
  var providers = { HEALTHKIT: 'Apple Health', HEALTH_CONNECT: 'Health Connect' };
  var native = root.Capacitor && root.Capacitor.Plugins && root.Capacitor.Plugins.HybrxHealth;
  var provider;
  var busy = false;

  function message(key) { status.textContent = card.dataset[key] || card.dataset.error; }
  function setBusy(value) {
    busy = value;
    sync.disabled = value || !consent.checked;
    erase.disabled = value;
    card.setAttribute('aria-busy', String(value));
  }

  async function api(path, method, payload) {
    var token = root.document.querySelector('meta[name="_csrf"]');
    var header = root.document.querySelector('meta[name="_csrf_header"]');
    var headers = { Accept: 'application/json' };
    if (method !== 'GET') {
      if (!token || !token.content || !header || !header.content) throw new Error('SESSION');
      headers[header.content] = token.content;
      headers['Content-Type'] = 'application/json';
    }
    var controller = new AbortController();
    var timer = setTimeout(function () { controller.abort(); }, 15000);
    try {
      var response = await root.fetch('/api/health/' + path, {
        method: method, headers: headers, credentials: 'same-origin', cache: 'no-store',
        redirect: 'manual', signal: controller.signal,
        body: payload === undefined ? undefined : JSON.stringify(payload)
      });
      if (response.type === 'opaqueredirect' || [401, 403, 409].includes(response.status)) throw new Error('SESSION');
      if (response.status === 429) throw new Error('RATE_LIMIT');
      if (!response.ok) throw new Error('REQUEST_FAILED');
      return response.status === 204 ? null : await response.json();
    } finally { clearTimeout(timer); }
  }

  function failure(error) {
    var code = error.code || error.message;
    message(code === 'SESSION' ? 'session' : code === 'RATE_LIMIT' ? 'rateLimit' :
      code === 'PERMISSION' ? 'permission' : code === 'UNAVAILABLE' ? 'unavailable' : 'error');
  }

  async function history() {
    var rows = await api('steps', 'GET');
    if (!Array.isArray(rows)) throw new Error('INVALID');
    body.replaceChildren();
    rows.slice(0, 14).forEach(function (row) {
      if (!providers[row.provider] || !Number.isSafeInteger(row.steps)) return;
      var tr = root.document.createElement('tr');
      [row.date, providers[row.provider], String(row.steps), row.timeZone].forEach(function (value) {
        var td = root.document.createElement('td');
        td.textContent = value;
        tr.appendChild(td);
      });
      body.appendChild(tr);
    });
    card.querySelector('[data-health-saved]').hidden = rows.length === 0;
    var latest = rows.map(function (row) { return Date.parse(row.observedAt); }).filter(Number.isFinite);
    card.querySelector('[data-health-last]').textContent = latest.length ?
      new Date(Math.max.apply(null, latest)).toLocaleString(root.document.documentElement.lang) : '—';
  }

  consent.addEventListener('change', function () { setBusy(busy); });
  sync.addEventListener('click', async function () {
    if (busy || !consent.checked || !provider) return;
    setBusy(true); message('reading');
    try {
      var context = await api('context', 'POST', {});
      if (context.version !== 1) throw new Error('INVALID');
      var result = await withTimeout(native.readSteps({ windows: context.windows }), 130000);
      var days = validateResult(result, provider, context.windows);
      if (days.length === 0) { message('empty'); return; }
      await api('steps', 'POST', { ticket: context.ticket, provider: provider, days: days });
      await history();
      message('success');
    } catch (error) { failure(error); }
    finally { setBusy(false); }
  });

  var dialog = card.querySelector('[data-health-confirm]');
  erase.addEventListener('click', function () { if (!busy) dialog.showModal(); });
  dialog.addEventListener('close', async function () {
    if (dialog.returnValue !== 'erase' || busy) return;
    setBusy(true);
    try { await api('steps', 'DELETE'); await history(); message('deleted'); }
    catch (error) { failure(error); }
    finally { setBusy(false); }
  });

  // Exactly one bounded history request; no polling and no permission request during page load.
  history().catch(failure);
  if (native && typeof native.status === 'function' && typeof native.readSteps === 'function') {
    withTimeout(native.status(), 10000).then(function (result) {
      if (result.version !== 1) { message('update'); return; }
      if (!result.available || !providers[result.provider]) { message('unavailable'); return; }
      provider = result.provider;
      card.querySelector('[data-health-provider]').textContent = providers[provider];
      controls.hidden = false;
      message('ready');
    }).catch(failure);
  }
})(typeof window === 'undefined' ? globalThis : window);
