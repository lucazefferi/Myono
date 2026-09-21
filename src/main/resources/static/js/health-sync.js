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

  function validateWorkoutResult(result, expectedProvider, window) {
    if (!result || result.version !== 1 || result.provider !== expectedProvider ||
        result.truncated === true || !Array.isArray(result.workouts) ||
        result.workouts.length > 500 || !window) throw new Error('INVALID');
    var lower = Date.parse(window.start);
    var upper = Date.parse(window.end);
    if (!Number.isFinite(lower) || !Number.isFinite(upper) || upper <= lower) throw new Error('INVALID');
    var seen = new Set();
    function integer(value, min, max) {
      return Number.isSafeInteger(value) && value >= min && value <= max;
    }
    function decimal(value, min, max, exclusive) {
      return typeof value === 'number' && Number.isFinite(value) &&
        (exclusive ? value > min : value >= min) && value <= max;
    }
    return result.workouts.map(function (workout) {
      if (!workout || typeof workout !== 'object' ||
          typeof workout.externalId !== 'string' ||
          !/^[A-Za-z0-9._:-]{1,120}$/.test(workout.externalId) || seen.has(workout.externalId) ||
          typeof workout.startTime !== 'string' || typeof workout.endTime !== 'string' ||
          typeof workout.sportType !== 'string' || !/^[A-Za-z][A-Za-z0-9_ -]{0,39}$/.test(workout.sportType)) {
        throw new Error('INVALID');
      }
      seen.add(workout.externalId);
      var start = Date.parse(workout.startTime);
      var end = Date.parse(workout.endTime);
      if (!Number.isFinite(start) || !Number.isFinite(end) || start < lower || end > upper ||
          end <= start || end - start > 604800000) throw new Error('INVALID');
      if (workout.title !== undefined && (typeof workout.title !== 'string' || workout.title.length > 120) ||
          workout.originalAppId !== undefined && (typeof workout.originalAppId !== 'string' ||
            !/^[A-Za-z0-9._-]{1,200}$/.test(workout.originalAppId)) ||
          workout.providerModifiedAt !== undefined && (typeof workout.providerModifiedAt !== 'string' ||
            !Number.isFinite(Date.parse(workout.providerModifiedAt)) ||
            Date.parse(workout.providerModifiedAt) < start - 86400000 ||
            Date.parse(workout.providerModifiedAt) > upper + 300000) ||
          workout.movingTimeSeconds !== undefined && !integer(workout.movingTimeSeconds, 1, 604800) ||
          workout.movingTimeSeconds !== undefined && workout.movingTimeSeconds * 1000 > end - start ||
          workout.distanceMeters !== undefined && !decimal(workout.distanceMeters, 0, 1000000, true) ||
          workout.averageHeartRate !== undefined && !integer(workout.averageHeartRate, 20, 300) ||
          workout.maxHeartRate !== undefined && !integer(workout.maxHeartRate, 20, 300) ||
          workout.averageHeartRate !== undefined && workout.maxHeartRate !== undefined &&
            workout.averageHeartRate > workout.maxHeartRate ||
          workout.averagePowerWatts !== undefined && !integer(workout.averagePowerWatts, 1, 5000) ||
          workout.maxPowerWatts !== undefined && !integer(workout.maxPowerWatts, 1, 5000) ||
          workout.averagePowerWatts !== undefined && workout.maxPowerWatts !== undefined &&
            workout.averagePowerWatts > workout.maxPowerWatts ||
          workout.averageCadenceSpm !== undefined && !decimal(workout.averageCadenceSpm, 0, 500, true) ||
          workout.elevationGainMeters !== undefined && !decimal(workout.elevationGainMeters, 0, 100000, false) ||
          workout.calories !== undefined && !integer(workout.calories, 1, 50000)) throw new Error('INVALID');
      var clean = {
        externalId: workout.externalId, startTime: workout.startTime, endTime: workout.endTime,
        sportType: workout.sportType
      };
      ['title', 'originalAppId', 'movingTimeSeconds', 'distanceMeters', 'averageHeartRate',
        'maxHeartRate', 'averagePowerWatts', 'maxPowerWatts', 'averageCadenceSpm',
        'elevationGainMeters', 'calories', 'providerModifiedAt'].forEach(function (key) {
        if (workout[key] !== undefined) clean[key] = workout[key];
      });
      return clean;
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
    module.exports = { validateResult: validateResult, validateWorkoutResult: validateWorkoutResult,
      withTimeout: withTimeout };
    return;
  }
  var card = root.document.querySelector('[data-health-card]');
  if (!card || card.dataset.initialised) return;
  card.dataset.initialised = 'true';
  var status = card.querySelector('[data-health-status]');
  var consent = card.querySelector('[data-health-consent]');
  var sync = card.querySelector('[data-health-sync]');
  var workoutConsent = card.querySelector('[data-health-workout-consent]');
  var workoutSync = card.querySelector('[data-health-workout-sync]');
  var workoutControls = card.querySelector('[data-health-workout-controls]');
  var workoutErase = card.querySelector('[data-health-workout-erase]');
  var erase = card.querySelector('[data-health-erase]');
  var body = card.querySelector('[data-health-history]');
  var controls = card.querySelector('[data-health-controls]');
  var nativeOnly = card.querySelector('[data-health-native-only]');
  var providers = { HEALTHKIT: 'Apple Health', HEALTH_CONNECT: 'Health Connect' };
  var native = root.Capacitor && root.Capacitor.Plugins && root.Capacitor.Plugins.HybrxHealth;
  var provider;
  var busy = false;

  function message(key) { status.textContent = card.dataset[key] || card.dataset.error; }
  function setBusy(value) {
    busy = value;
    sync.disabled = value || !consent.checked;
    if (workoutSync) workoutSync.disabled = value || !workoutConsent.checked;
    erase.disabled = value;
    if (workoutErase) workoutErase.disabled = value;
    card.setAttribute('aria-busy', String(value));
  }

  async function api(path, method, payload, timeoutMs) {
    var token = root.document.querySelector('meta[name="_csrf"]');
    var header = root.document.querySelector('meta[name="_csrf_header"]');
    var headers = { Accept: 'application/json' };
    if (method !== 'GET') {
      if (!token || !token.content || !header || !header.content) throw new Error('SESSION');
      headers[header.content] = token.content;
      headers['Content-Type'] = 'application/json';
    }
    var controller = new AbortController();
    var timer = setTimeout(function () { controller.abort(); }, timeoutMs || 15000);
    try {
      var response = await root.fetch('/api/health/' + path, {
        method: method, headers: headers, credentials: 'same-origin', cache: 'no-store',
        redirect: 'manual', signal: controller.signal,
        body: payload === undefined ? undefined : JSON.stringify(payload)
      });
      if (response.type === 'opaqueredirect' || [401, 403, 409].includes(response.status)) throw new Error('SESSION');
      if (response.status === 429) throw new Error('RATE_LIMIT');
      if (response.status === 422) throw new Error('STORED_LIMIT');
      if (!response.ok) throw new Error('REQUEST_FAILED');
      return response.status === 204 ? null : await response.json();
    } finally { clearTimeout(timer); }
  }

  function failure(error) {
    var code = error.code || error.message;
    message(code === 'SESSION' ? 'session' : code === 'RATE_LIMIT' ? 'rateLimit' :
      code === 'PERMISSION' ? 'permission' : code === 'UNAVAILABLE' ? 'unavailable' :
      code === 'UPDATE' ? 'update' : code === 'STORED_LIMIT' ? 'storedLimit' : 'error');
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
  if (workoutConsent) workoutConsent.addEventListener('change', function () { setBusy(busy); });
  sync.addEventListener('click', async function () {
    if (busy || !consent.checked || !provider) return;
    setBusy(true); message('reading');
    try {
      var context = await api('context', 'POST', {});
      if (context.version !== 1) throw new Error('INVALID');
      var result = await withTimeout(native.readSteps({ windows: context.windows }), 130000);
      var days = validateResult(result, provider, context.windows);
      if (days.length === 0) { message('empty'); return; }
      await api('steps', 'POST', { ticket: context.ticket, consent: true,
        provider: provider, days: days });
      await history();
      message('success');
    } catch (error) { failure(error); }
    finally { setBusy(false); }
  });

  if (workoutSync) workoutSync.addEventListener('click', async function () {
    if (busy || !workoutConsent.checked || !provider) return;
    setBusy(true); message('workoutReading');
    try {
      var context = await api('context', 'POST', {});
      if (context.version !== 1 || !context.workoutWindow ||
          typeof native.readWorkouts !== 'function') throw new Error('UPDATE');
      var result = await withTimeout(native.readWorkouts({ window: context.workoutWindow }), 190000);
      var workouts = validateWorkoutResult(result, provider, context.workoutWindow);
      if (workouts.length === 0) { message('workoutEmpty'); return; }
      for (var offset = 0; offset < workouts.length; offset += 100) {
        await api('workouts', 'POST', {
          ticket: context.ticket, consent: true, provider: provider,
          workouts: workouts.slice(offset, offset + 100)
        }, 60000);
      }
      message('workoutSuccess');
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

  var workoutDialog = card.querySelector('[data-health-workout-confirm]');
  if (workoutErase && workoutDialog) {
    workoutErase.addEventListener('click', function () { if (!busy) workoutDialog.showModal(); });
    workoutDialog.addEventListener('close', async function () {
      if (workoutDialog.returnValue !== 'erase' || busy || !provider) return;
      setBusy(true);
      try { await api('workouts/' + provider, 'DELETE'); message('workoutDeleted'); }
      catch (error) { failure(error); }
      finally { setBusy(false); }
    });
  }

  // Exactly one bounded history request; no polling and no permission request during page load.
  history().catch(failure);
  if (native && typeof native.status === 'function' && typeof native.readSteps === 'function') {
    withTimeout(native.status(), 10000).then(function (result) {
      if (result.version !== 1) { message('update'); return; }
      if (!result.available || !providers[result.provider]) { message('unavailable'); return; }
      provider = result.provider;
      card.querySelector('[data-health-provider]').textContent = providers[provider];
      // Il bridge ha risposto: siamo davvero nel contenitore, qualunque cosa dica lo User-Agent.
      // Il pannello "disponibile nell'app" e' la risposta giusta a un browser e quella sbagliata
      // qui - e lo era per chiunque avesse un APK anteriore al marcatore.
      if (nativeOnly) nativeOnly.hidden = true;
      controls.hidden = false;
      if (workoutControls && typeof native.readWorkouts === 'function') workoutControls.hidden = false;
      message(workoutControls && typeof native.readWorkouts !== 'function' ? 'update' : 'ready');
    }).catch(failure);
  }
})(typeof window === 'undefined' ? globalThis : window);
