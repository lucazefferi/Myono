/* A foreground read belongs to the session that requested it. No tokens or health data are persisted here: only when each
   reading last finished (readOrder), so that an interrupted sync starts again from what it did not finish. */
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
      var row = { date: day.date, steps: day.steps };
      // Le calorie del giorno (20/10): attive e a riposo, come le ha sommate il telefono. Facoltative - un'app di prima non
      // le manda, un permesso negato nemmeno - e una fuori misura si lascia fuori invece di far cadere i passi.
      if (kcal(day.activeKcal, 20000)) row.activeKcal = day.activeKcal;
      if (kcal(day.basalKcal, 10000)) row.basalKcal = day.basalKcal;
      return row;
    });
  }

  function kcal(value, most) {
    return Number.isSafeInteger(value) && value >= 0 && value <= most;
  }

  /**
   * Le calorie del giorno dalla loro lettura (readEnergy), con il loro popup come passi e sonno (Luca, 20/10 sera: «il
   * permesso di leggere le calorie lo deve mostrare come i pop up dei passi, sonno, ecc»). Stesse finestre e stessa
   * diffidenza dei passi; una cifra fuori misura resta fuori, un giorno senza cifre non c'e'.
   */
  function validateEnergyResult(result, expectedProvider, windows) {
    if (!result || result.version !== 1 || result.provider !== expectedProvider ||
        !Array.isArray(result.days) || result.days.length > 7) throw new Error('INVALID');
    var allowed = new Set(windows.map(function (window) { return window.date; }));
    var seen = new Set();
    return result.days.map(function (day) {
      if (!day || !allowed.has(day.date) || seen.has(day.date)) throw new Error('INVALID');
      seen.add(day.date);
      var row = { date: day.date };
      if (kcal(day.activeKcal, 20000)) row.activeKcal = day.activeKcal;
      if (kcal(day.basalKcal, 10000)) row.basalKcal = day.basalKcal;
      return row;
    });
  }

  /** Le calorie dentro ai giorni dei passi, per data: il server le riceve con i passi, come prima. */
  function withEnergy(days, energy) {
    var byDate = new Map(energy.map(function (row) { return [row.date, row]; }));
    return days.map(function (day) {
      var found = byDate.get(day.date);
      if (!found) return day;
      var row = Object.assign({}, day);
      if (found.activeKcal !== undefined) row.activeKcal = found.activeKcal;
      if (found.basalKcal !== undefined) row.basalKcal = found.basalKcal;
      return row;
    });
  }

  /**
   * Le notti, validate come i passi: stesso contratto, stessa diffidenza.
   *
   * <p>Le date ammesse sono quelle delle finestre del sonno, che non sono quelle dei passi: una
   * notte e' etichettata con il mattino che la chiude, e chiedere al telefono giorni solari
   * vorrebbe dire farsi spezzare ogni notte a mezzanotte.
   */
  function validateSleepResult(result, expectedProvider, windows) {
    if (!result || result.version !== 1 || result.provider !== expectedProvider ||
        !Array.isArray(result.nights) || result.nights.length > 7) throw new Error('INVALID');
    var allowed = new Set(windows.map(function (window) { return window.date; }));
    var seen = new Set();
    return result.nights.map(function (night) {
      if (!night || !allowed.has(night.date) || seen.has(night.date) ||
          !Number.isSafeInteger(night.minutes) || night.minutes < 0 ||
          night.minutes > 1200) throw new Error('INVALID');
      seen.add(night.date);
      var row = { date: night.date, minutes: night.minutes };
      var stages = sleepStagesOf(night.stages);
      if (stages) row.stages = stages;
      return row;
    });
  }

  /**
   * The stages of a night (15/12, the sleep in steps): at most 240 stretches, in order and not overlapping, each a stage the server
   * knows and two whole minutes from the start of the window (18:00 the evening before, 1080 minutes long). A list that does not
   * hold is left out whole, and the night keeps its minutes: a wrong stage is not worth a lost night.
   */
  var SLEEP_STAGES = ['AWAKE', 'REM', 'CORE', 'DEEP'];
  function sleepStagesOf(raw) {
    if (!Array.isArray(raw) || !raw.length || raw.length > 240) return undefined;
    var out = [];
    var last = 0;
    for (var i = 0; i < raw.length; i++) {
      var stretch = raw[i];
      if (!stretch || SLEEP_STAGES.indexOf(stretch.stage) < 0 || !Number.isSafeInteger(stretch.from) ||
          !Number.isSafeInteger(stretch.to) || stretch.from < last || stretch.from >= stretch.to ||
          stretch.to > 1080) return undefined;
      out.push({ stage: stretch.stage, from: stretch.from, to: stretch.to });
      last = stretch.to;
    }
    return out;
  }

  /**
   * The lowest and highest heart rate of each two hours of a day (15/12): twelve places, each empty (null) or two whole numbers
   * inside the server's bounds, the lowest first. A list that does not hold is left out whole, and the day keeps the rest.
   */
  function heartBandsOf(raw) {
    if (!Array.isArray(raw) || raw.length !== 12) return undefined;
    var out = [];
    var any = false;
    for (var i = 0; i < raw.length; i++) {
      var band = raw[i];
      if (band === null || band === undefined) { out.push(null); continue; }
      if (!Number.isSafeInteger(band.min) || !Number.isSafeInteger(band.max) || band.min < 25 || band.max > 250 ||
          band.min > band.max) return undefined;
      out.push({ min: band.min, max: band.max });
      any = true;
    }
    return any ? out : undefined;
  }

  /**
   * Resting heart rate and HRV of each day (09/12), and since 15/12 the heart rate's twelve bands of two hours, validated like the nights: only the dates of the ticket's calendar days,
   * whole numbers inside the server's bounds (HealthHeartUpload), and a day with neither value left out.
   */
  function validateHeartDaysResult(result, expectedProvider, windows) {
    if (!result || result.version !== 1 || result.provider !== expectedProvider ||
        !Array.isArray(result.days) || result.days.length > 7) throw new Error('INVALID');
    var allowed = new Set(windows.map(function (window) { return window.date; }));
    var seen = new Set();
    function value(raw, min, max) {
      if (raw === undefined || raw === null) return undefined;
      if (!Number.isSafeInteger(raw) || raw < min || raw > max) throw new Error('INVALID');
      return raw;
    }
    var rows = [];
    result.days.forEach(function (day) {
      if (!day || !allowed.has(day.date) || seen.has(day.date)) throw new Error('INVALID');
      seen.add(day.date);
      var row = { date: day.date };
      var resting = value(day.restingBpm, 25, 130);
      var hrv = value(day.hrvMs, 1, 300);
      var bands = heartBandsOf(day.bands);
      if (resting !== undefined) row.restingBpm = resting;
      if (hrv !== undefined) row.hrvMs = hrv;
      if (bands) row.bands = bands;
      if (resting !== undefined || hrv !== undefined || bands) rows.push(row);
    });
    return rows;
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
    // I lap che l'app ha scritto nel telefono (Luca, 25/09: «I lap servono assolutamente anche con
    // healthkit e connect»). Gli stessi limiti del server (HealthWorkoutUpload.Lap, ActivityLap):
    // al piu' 500, un tempo vero, una distanza non negativa, e tutti insieme non piu' lunghi
    // dell'allenamento. Una lista che non torna resta fuori intera, e l'allenamento entra lo stesso:
    // un lap sbagliato non vale un allenamento perso.
    function cleanLaps(laps, elapsedMs) {
      if (!Array.isArray(laps) || !laps.length || laps.length > 500) return undefined;
      var total = 0;
      var clean = [];
      for (var i = 0; i < laps.length; i++) {
        var lap = laps[i];
        if (!lap || typeof lap !== 'object' || !decimal(lap.elapsedSeconds, 0, 86400, true) ||
            lap.distanceMeters !== undefined && !decimal(lap.distanceMeters, 0, 1000000, false)) {
          return undefined;
        }
        total += lap.elapsedSeconds;
        var one = { elapsedSeconds: lap.elapsedSeconds };
        if (lap.distanceMeters !== undefined) one.distanceMeters = lap.distanceMeters;
        clean.push(one);
      }
      return total <= elapsedMs / 1000 + 1 ? clean : undefined;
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
      // Cominciato e finito dentro la finestra: gli allenamenti passati sono quelli finiti, e uno
      // ancora in corso arriva intero alla sincronizzazione dopo invece che a meta' adesso.
      if (!Number.isFinite(start) || !Number.isFinite(end) || start < lower || start > upper ||
          end > upper || end <= start || end - start > 604800000) throw new Error('INVALID');
      if (workout.title !== undefined && (typeof workout.title !== 'string' || workout.title.length > 120) ||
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
      // Non l'app che l'ha registrato ne' l'ora dell'ultima modifica: un plugin di prima le manda
      // ancora, e il server non le tiene (scan S-164). Dal 05/12 la sola marca, una chiave dell'elenco chiuso che il
      // telefono ha riconosciuto (Luca: «Etichetta myono+salute o myono+garmin, myono+suunto ecc»); una che non e'
      // nell'elenco resta fuori, e l'allenamento entra lo stesso.
      if (BRANDS.indexOf(workout.brand) >= 0) clean.brand = workout.brand;
      ['title', 'movingTimeSeconds', 'distanceMeters', 'averageHeartRate',
        'maxHeartRate', 'averagePowerWatts', 'maxPowerWatts', 'averageCadenceSpm',
        'elevationGainMeters', 'calories'].forEach(function (key) {
        if (workout[key] !== undefined) clean[key] = workout[key];
      });
      var laps = cleanLaps(workout.laps, end - start);
      if (laps) clean.laps = laps;
      return clean;
    });
  }

  /**
   * Le marche che il telefono riconosce dal nome dell'app che ha registrato un allenamento (05/12): le stesse chiavi di
   * DeviceBrand sul server e dei due plugin (TheBrandsAreOneListTest). Il nome dell'app non arriva mai qui.
   */
  var BRANDS = ['garmin', 'suunto', 'polar', 'coros', 'wahoo', 'apple_watch', 'strava', 'zwift'];

  /** Come TelemetryIntake.MOST_SAMPLES_KEPT e HealthSeriesUpload.MOST_POINTS: il telefono riduce, il server non ne tiene di piu'. */
  var MOST_HEART_POINTS = 3600;

  /**
   * Il battito di un allenamento letto dal telefono (05/12, Luca: «Battito e grafici da Salute strada A»): medie di
   * qualche secondo, in secondi dall'inizio dell'allenamento. Stessa diffidenza del resto: una risposta che non e' quella
   * del telefono giusto e' un rifiuto; un punto fuori misura (un battito impossibile, un secondo fuori dall'allenamento o
   * non dopo il precedente) resta fuori da solo, come un lap. Al piu' MOST_HEART_POINTS. Vuoto: niente da mandare.
   */
  function validateHeartRateResult(result, expectedProvider, workout) {
    if (!result || result.version !== 1 || result.provider !== expectedProvider ||
        !Array.isArray(result.offsets) || !Array.isArray(result.heartRate) ||
        result.offsets.length !== result.heartRate.length || result.offsets.length > MOST_HEART_POINTS) {
      throw new Error('INVALID');
    }
    var seconds = (Date.parse(workout.endTime) - Date.parse(workout.startTime)) / 1000;
    if (!Number.isFinite(seconds) || seconds <= 0) throw new Error('INVALID');
    var offsets = [];
    var heartRate = [];
    for (var i = 0; i < result.offsets.length; i++) {
      var at = result.offsets[i];
      var beat = result.heartRate[i];
      if (!Number.isSafeInteger(at) || at < 0 || at > seconds || !Number.isSafeInteger(beat) || beat < 25 ||
          beat > 250 || offsets.length && at <= offsets[offsets.length - 1]) continue;
      offsets.push(at);
      heartRate.push(beat);
    }
    return { offsets: offsets, heartRate: heartRate };
  }

  /**
   * Every series of a workout read from the phone's store (13/12, Luca: «tutti quei grafici [...] da Salute o da Health
   * Connect»), whatever device wrote them. The keys and the limits are the server's (HealthSeriesUpload): a value out of
   * them becomes a gap, a point with no value at all or a second out of order is left out, a series with no reading is
   * not sent. The integers are rounded here, because the server takes only true integers there. Empty: the phone
   * found nothing, and that is sent too, so the server can write it down.
   */
  var SERIES_LIMITS = {
    heartRate: [25, 250, true], speed: [0, 40, false], cadence: [0, 400, true], power: [0, 3000, true],
    altitude: [-500, 9000, false], distance: [0, 1000000, false], groundContact: [0, 2000, true],
    verticalOscillation: [0, 400, false], strideLength: [0, 5, false]
  };
  function validateWorkoutSeriesResult(result, expectedProvider, workout) {
    if (!result || result.version !== 1 || result.provider !== expectedProvider || !Array.isArray(result.offsets) ||
        result.offsets.length > MOST_HEART_POINTS * 4) {
      throw new Error('INVALID');
    }
    var seconds = (Date.parse(workout.endTime) - Date.parse(workout.startTime)) / 1000;
    if (!Number.isFinite(seconds) || seconds <= 0) throw new Error('INVALID');
    var keys = Object.keys(SERIES_LIMITS).filter(function (key) {
      if (result[key] === undefined || result[key] === null) return false;
      if (!Array.isArray(result[key]) || result[key].length !== result.offsets.length) throw new Error('INVALID');
      return true;
    });
    var out = { offsets: [] };
    keys.forEach(function (key) { out[key] = []; });
    for (var i = 0; i < result.offsets.length; i++) {
      var at = result.offsets[i];
      if (!Number.isSafeInteger(at) || at < 0 || at > seconds ||
          out.offsets.length && at <= out.offsets[out.offsets.length - 1]) continue;
      var values = keys.map(function (key) {
        var value = result[key][i];
        var limits = SERIES_LIMITS[key];
        if (typeof value !== 'number' || !Number.isFinite(value)) return null;
        if (limits[2]) value = Math.round(value);
        return value < limits[0] || value > limits[1] ? null : value;
      });
      if (values.every(function (value) { return value === null; })) continue;
      out.offsets.push(at);
      keys.forEach(function (key, k) { out[key].push(values[k]); });
    }
    keys.forEach(function (key) {
      if (out[key].every(function (value) { return value === null; })) delete out[key];
    });
    return thinSeries(out, MOST_HEART_POINTS, SERIES_BYTES);
  }

  /**
   * The series under the server's points and under the bytes of a request (HealthRequestFilter.MAX_WORKOUT_BYTES, 64
   * KiB, with room for the rest of the body): every other point until it fits, the last one always kept.
   */
  var SERIES_BYTES = 56000;
  function thinSeries(series, most, bytes) {
    var keys = Object.keys(series);
    var current = series;
    while (current.offsets.length > most || new TextEncoder().encode(JSON.stringify(current)).length > bytes) {
      var n = current.offsets.length;
      if (n < 2) break;
      var picked = [];
      for (var i = 0; i < n - 1; i += 2) picked.push(i);
      picked.push(n - 1);
      var next = {};
      keys.forEach(function (key) { next[key] = picked.map(function (j) { return current[key][j]; }); });
      current = next;
    }
    return current;
  }

  /**
   * Di quali allenamenti leggere il battito: quelli che il server ha chiesto rispondendo ai lotti (`series`), fra quelli
   * appena mandati, i piu' recenti per primi, al piu' `most`. Un id che il server non ha chiesto, o che non era nel
   * lotto, non si legge.
   */
  var SERIES_PER_READ = 3;
  /** A series read that stopped on the phone: no readings, only why. The code is the bridge's, as codeOf gives it. */
  function seriesFailure(body, code) {
    return { ticket: body.ticket, consent: true, provider: body.provider, externalId: body.externalId, offsets: [],
      failed: /^[A-Z_]{1,24}$/.test(code) ? code : 'ERROR' };
  }

  function seriesToRead(sent, asked, most) {
    var wanted = new Set((Array.isArray(asked) ? asked : []).filter(function (id) {
      return typeof id === 'string' && /^[A-Za-z0-9._:-]{1,120}$/.test(id);
    }));
    return sent.filter(function (workout) { return wanted.has(workout.externalId); })
      .sort(function (a, b) { return Date.parse(b.endTime) - Date.parse(a.endTime); })
      .slice(0, most);
  }

  // Un invio sta sotto i 64 KiB che il server accetta (HealthRequestFilter.MAX_WORKOUT_BYTES) e sotto
  // i cento allenamenti: con i lap, cento riepiloghi possono non starci piu'. Il peso si misura in
  // byte, non in caratteri: un titolo con le lettere accentate pesa di piu' di quanto e' lungo.
  var WORKOUTS_PER_REQUEST = 100;
  var WORKOUT_BYTES_PER_REQUEST = 60000;
  function workoutBatches(workouts) {
    var encoder = new TextEncoder();
    var result = [];
    var current = [];
    var bytes = 0;
    workouts.forEach(function (workout) {
      var weight = encoder.encode(JSON.stringify(workout)).length + 1;
      if (current.length && (current.length === WORKOUTS_PER_REQUEST ||
          bytes + weight > WORKOUT_BYTES_PER_REQUEST)) {
        result.push(current);
        current = [];
        bytes = 0;
      }
      current.push(workout);
      bytes += weight;
    });
    if (current.length) result.push(current);
    return result;
  }

  function withTimeout(promise, milliseconds) {
    var timer;
    return Promise.race([promise, new Promise(function (_, reject) {
      timer = setTimeout(function () { reject(new Error('TIMEOUT')); }, milliseconds);
    })]).finally(function () { clearTimeout(timer); });
  }

  /**
   * Quanto deve essere vecchia l'ultima lettura perche' aprire ne faccia partire un'altra.
   *
   * Una finestra sola per tutte e due le letture, perche' ormai il comando e' uno: *"gli
   * allenamenti servono per forza, quindi tanto vale avere una sola Sync"*. Quindici minuti e non
   * meno perche' qui "apertura" e' ogni navigazione e ogni ritorno in primo piano - senza, andare
   * e tornare da una pagina rileggerebbe il telefono ogni volta.
   */
  // Un minuto: la lettura parte a ogni apertura dell'app (Davide e Luca, 20/10: «La lettura ovviamente deve farla ogni volta
  // che un utente apre l'app»; era un quarto d'ora). Il minuto e' solo il margine contro due letture della stessa apertura -
  // la pagina e il ritorno in primo piano arrivano insieme - e contro il tetto del server, dodici richieste al minuto per
  // atleta (HealthRequestFilter), tre per lettura.
  var AUTO_WINDOW_MS = 60 * 1000;

  /**
   * The automatic read starts at a random moment in the first few seconds after the opening (10/12, the sync under load): a
   * notification sent to everyone makes thousands of phones open together, and they all wrote to the server in the same
   * second. A few seconds keep the read near the opening, which is what Luca and Davide asked for.
   */
  var AUTO_SPREAD_MS = 6000;
  function autoDelayMs(random) {
    var share = Number.isFinite(random) ? Math.min(Math.max(random, 0), 1) : 0;
    return Math.floor(share * AUTO_SPREAD_MS);
  }

  /**
   * A busy server (503, the ceiling of syncs in flight) is asked again after the wait it gave, plus a random spread so the
   * phones it turned away do not come back together; at most half a minute, and {@code BUSY_TRIES} times.
   */
  var BUSY_SPREAD_MS = 3000;
  var BUSY_TRIES = 2;
  function busyWaitMs(retryAfter, random) {
    var seconds = parseInt(retryAfter, 10);
    if (!Number.isFinite(seconds) || seconds < 1) seconds = 5;
    var share = Number.isFinite(random) ? Math.min(Math.max(random, 0), 1) : 0;
    return Math.min(seconds * 1000, 30000) + Math.floor(share * BUSY_SPREAD_MS);
  }

  /**
   * Gli allenamenti degli ultimi 7 giorni, dentro la finestra che il server ha dato (27/11, Davide: «iPhone ma anche Android
   * deve sincronizzare immediatamente!», e poi «Deve importare allenamenti degli ultimi 7 giorni non 48 ore»: i giorni di
   * passi e sonno). Fino ad allora la lettura automatica rileggeva gli allenamenti solo ogni mezz'ora (FULL_EVERY_MS: trenta
   * giorni possono voler dire tre minuti), e l'allenamento appena arrivato in Salute dal Garmin arrivava solo con il bottone.
   * La finestra resta un pezzo di quella del server, che rifiuta il resto; e il server non cancella quello che un invio non
   * porta, quindi chiedere meno giorni non toglie niente. Null se la finestra non si legge.
   */
  var RECENT_WORKOUTS_MS = 7 * 24 * 60 * 60 * 1000;
  function recentWorkoutWindow(window) {
    var start = window && Date.parse(window.start);
    var end = window && Date.parse(window.end);
    if (!Number.isFinite(start) || !Number.isFinite(end) || end <= start) return null;
    var from = Math.max(start, end - RECENT_WORKOUTS_MS);
    return { start: new Date(from).toISOString(), end: window.end };
  }

  /**
   * Se aprire l'app debba far partire una lettura da solo.
   *
   * Tre condizioni, e la prima non e' negoziabile: senza consenso registrato non si legge in
   * silenzio - qui non c'e' nessuna conferma da mostrare e nessuno che la guardi. Le altre due
   * tengono il margine di un minuto ({@code AUTO_WINDOW_MS}) fra una lettura e l'altra: aprire l'app
   * legge ogni volta, ma la stessa apertura non legge due volte.
   *
   * Funzione a parte, e non tre condizioni dentro a un gestore di eventi, perche' e' l'unica parte
   * di questa pagina che decide qualcosa e va provata eseguendola. Il bottone non la chiama: chi
   * tocca vuole adesso, qualunque cosa dica l'orologio.
   */
  function dueForAutoSync(consented, lastRead, now) {
    if (!consented) return false;
    if (!Number.isFinite(lastRead) || lastRead <= 0) return true;
    return now - lastRead > AUTO_WINDOW_MS;
  }

  /**
   * Cosa leggere, dalle letture spente in «I tuoi consensi» (23/10): l'attributo data-off, gli id separati da spazi; e
   * dal 25/10, quando c'e', dall'elenco del server (`reads` del contesto): un consenso per lettura, e si legge solo quello
   * concesso e acceso.
   *
   * Le calorie viaggiano dentro ai giorni dei passi (withEnergy), quindi con i passi spenti non si leggono nemmeno loro.
   * Funzione a parte perche' e' una decisione, e va provata eseguendola. Il server non scrive comunque niente di spento
   * o senza consenso: questo evita di chiederlo al telefono.
   */
  function readsOn(off, allowed) {
    var gone = String(off || '').split(/\s+/);
    function on(what) {
      return gone.indexOf(what) < 0 && (!Array.isArray(allowed) || allowed.indexOf(what) >= 0);
    }
    var reads = { steps: on('steps'), energy: on('steps') && on('energy'), sleep: on('sleep'),
      heart: on('heart'), workouts: on('workouts') };
    reads.any = reads.steps || reads.sleep || reads.heart || reads.workouts;
    return reads;
  }

  /**
   * Le letture da chiedere al telefono insieme, alla prima (23/11, Luca: «non è accettabile un processo così lento e
   * macchinoso sopratutto al primo accesso»). Erano quattro fogli di Salute, uno per lettura nel momento in cui partiva, e
   * fra un foglio e l'altro bastava cambiare pagina per perdere la lettura: al primo accesso di Davide sono arrivati i passi
   * e le calorie, il sonno mai. Ogni lettura porta l'elenco intero (`ask`), e il telefono chiede tutto in un foglio solo;
   * un'app di prima l'elenco lo ignora e chiede come prima. Solo quello che e' concesso e acceso (readsOn).
   */
  function askedOf(wanted) {
    // The heart last (09/12): an app installed before reads only the first four names of the list.
    return ['steps', 'energy', 'sleep', 'workouts', 'heart'].filter(function (what) { return wanted[what] === true; });
  }

  /**
   * In che ordine leggere passi e sonno: prima quello finito da piu' tempo (23/11). Un cambio di pagina interrompe la
   * lettura in corso (il telefono la ferma, la pagina nuova riparte), e ripartendo sempre dai passi il sonno, dopo, non
   * arrivava mai a finire. Cosi' una lettura interrotta riprende da quella che non ha finito. Mai letti: prima i passi,
   * che sono la risposta veloce. Gli allenamenti restano in fondo, perche' sono la lettura lunga. `done` viene dal
   * telefono, e un valore che non e' un istante vale «mai».
   */
  function readOrder(done) {
    function when(value) { return Number.isFinite(value) && value > 0 ? value : 0; }
    var steps = when(done && done.steps);
    var sleep = when(done && done.sleep);
    return sleep < steps ? ['sleep', 'steps'] : ['steps', 'sleep'];
  }

  /**
   * Un istante scritto come lo scrive il server nella stessa riga: 21/09 14:32.
   *
   * L'ora e' quella del telefono, che e' esattamente il posto da cui i passi vengono. La frase che
   * lo contiene arriva dal bundle con il suo segnaposto intatto: tradurla qui vorrebbe dire tenere
   * una copia in inglese dentro a uno script.
   */
  function stamped(ms) {
    var when = new Date(ms);
    function two(value) { return String(value).padStart(2, '0'); }
    return two(when.getDate()) + '/' + two(when.getMonth() + 1) + ' ' +
      two(when.getHours()) + ':' + two(when.getMinutes());
  }

  /**
   * How long the top button's ring takes to close after a read: as long again as the read lasted, so the whole turn is
   * twice the read (10/12, Luca: «troppo veloce e sembra non fare nulla, raddoppiala»). Never under TOP_CLOSE_LEAST_MS,
   * or a read of a tenth of a second is still a flash; never over TOP_CLOSE_MOST_MS, or a long first read keeps turning
   * for minutes after it is done.
   */
  var TOP_CLOSE_LEAST_MS = 600;
  var TOP_CLOSE_MOST_MS = 6000;
  var TOP_TICK_MS = 5000;
  var TOP_FADE_MS = 240;
  function topCloseMs(lasted) {
    var ms = Number.isFinite(lasted) && lasted > 0 ? lasted : 0;
    return Math.round(Math.min(Math.max(ms, TOP_CLOSE_LEAST_MS), TOP_CLOSE_MOST_MS));
  }

  // Export the protocol validator for executable tests, without introducing a frontend build step.
  if (typeof module === 'object' && module.exports) {
    module.exports = { validateResult: validateResult, validateWorkoutResult: validateWorkoutResult,
      validateSleepResult: validateSleepResult, validateHeartDaysResult: validateHeartDaysResult,
      validateEnergyResult: validateEnergyResult, withEnergy: withEnergy,
      withTimeout: withTimeout, dueForAutoSync: dueForAutoSync, autoDelayMs: autoDelayMs, AUTO_SPREAD_MS: AUTO_SPREAD_MS,
      busyWaitMs: busyWaitMs, BUSY_SPREAD_MS: BUSY_SPREAD_MS, BUSY_TRIES: BUSY_TRIES, stamped: stamped, readsOn: readsOn,
      askedOf: askedOf, readOrder: readOrder, AUTO_WINDOW_MS: AUTO_WINDOW_MS, workoutBatches: workoutBatches,
      recentWorkoutWindow: recentWorkoutWindow, RECENT_WORKOUTS_MS: RECENT_WORKOUTS_MS,
      validateHeartRateResult: validateHeartRateResult,
      validateWorkoutSeriesResult: validateWorkoutSeriesResult, thinSeries: thinSeries, SERIES_BYTES: SERIES_BYTES, seriesToRead: seriesToRead, seriesFailure: seriesFailure, SERIES_PER_READ: SERIES_PER_READ,
      BRANDS: BRANDS, MOST_HEART_POINTS: MOST_HEART_POINTS, topCloseMs: topCloseMs, TOP_TICK_MS: TOP_TICK_MS };
    return;
  }
  // Loaded a second time (10/12): the Home's script tag goes with its <main>, so a Home that comes back or is redrawn after
  // a read loads this file again. The first copy holds the card and answers the top button; the second one would take the button
  // and, finding the card taken, say there was nothing to read - every tap went to Sincronizzazioni (Luca: «se premo la
  // seconda volta mi porta alla pagina sincronizzazioni»). So the second load hands over to the first and stops.
  if (typeof root.myonoHealthSyncNow === 'function' && typeof root.myonoHealthSync === 'function') {
    root.myonoHealthSync();
    return;
  }
  // Una radice sola per due pagine: la carta delle connessioni, che ha i comandi, e un elemento
  // vuoto sulla home, che non ne ha. E' lo stesso lavoro - leggi, valida, carica - e la differenza
  // e' solo se c'e' qualcuno che guarda. Tutto cio' che disegna e' facoltativo piu' sotto, perche'
  // la seconda pagina lo trova assente.
  //
  // E si rifa' su un contenitore nuovo (04/11). Nell'app la Home ha questo elemento, e la Home arriva senza ricaricare
  // (app.js, «Fra Home, Calendario e Chat»): fino ad allora il cambio di pagina non sapeva rifare questo script, e ogni
  // tocco della barra da o verso la Home ricaricava la pagina intera, con il nero in mezzo (Luca: «La barra stuttera e
  // ricarica sempre la pagina con una schermata nera in mezzo»). Ora app.js chiama myonoHealthSync() sul <main> nuovo:
  // start si aggancia al contenitore che trova, una volta per contenitore (and a second load of the file stops, above).
  //
  // Fuori da start quello che vale per il documento e non per il contenitore: quando e' stata tentata l'ultima lettura
  // automatica (sotto, maybeAuto: una Home ritrovata non riparte a leggere dopo un tentativo appena fallito) e l'ascolto
  // del ritorno in primo piano, uno solo, che sveglia il contenitore di adesso e non quelli delle Home di prima.
  var lastAttempt = 0;
  // Una lettura alla volta per il documento, non per il contenitore (23/11): la Home si ridisegna dopo ogni lettura arrivata,
  // e il contenitore nuovo partiva libero mentre quella di prima leggeva ancora il sonno - il telefono avrebbe risposto BUSY.
  var busy = false;
  var awake = null;
  root.document.addEventListener('visibilitychange', function () { if (awake) awake(); });
  // E gli altri modi in cui l'app torna davanti (09/11, Luca: «La home non è aggiornata [...] continua ad esserci un ritardo
  // sull'aggiornamento rispetto a salute»): il «resume» che il contenitore nativo manda al documento, la pagina ritrovata
  // dalla cronologia e il fuoco della finestra. Non tutti i WebView mandano visibilitychange al ritorno dall'app; la
  // lettura resta una sola, perche' maybeAuto tiene il minuto fra un tentativo e l'altro.
  root.document.addEventListener('resume', function () { if (awake) awake(); });
  if (typeof root.addEventListener === 'function') {
    root.addEventListener('pageshow', function () { if (awake) awake(); });
    root.addEventListener('focus', function () { if (awake) awake(); });
  }
  // E con la Home aperta davanti, ogni cinque minuti: senza, una Home lasciata aperta non rileggeva mai, e i passi fatti
  // nel frattempo arrivavano solo riaprendo l'app. La lettura breve non rilegge gli allenamenti (FULL_EVERY_MS).
  var POLL_MS = 5 * 60 * 1000;
  if (typeof root.setInterval === 'function') root.setInterval(function () { if (awake) awake(); }, POLL_MS);
  // Quando gli allenamenti sono stati letti l'ultima volta: trenta giorni di allenamenti sono la lettura lunga (fino a 190
  // secondi), e fra un'apertura e l'altra bastano i passi e il sonno. Ogni mezz'ora, e a ogni lettura chiesta col bottone.
  // Dal 23/11 l'istante sta sul telefono con quelli di passi e sonno (finished): era in memoria, e ogni pagina caricata
  // intera rileggeva trenta giorni di allenamenti.
  var FULL_EVERY_MS = 30 * 60 * 1000;
  // Quando ogni lettura e' finita l'ultima volta, sul telefono: solo istanti, niente dati di salute (readOrder). In
  // localStorage perche' deve sopravvivere al cambio di pagina, che e' proprio quello che interrompe; e uno solo per il
  // telefono, non per atleta: un altro atleta sullo stesso telefono cambia solo l'ordine delle letture, e al piu' per
  // mezz'ora non rilegge da solo gli allenamenti (il bottone li rilegge sempre).
  var DONE_KEY = 'myono-health-done';
  function finishedAt() {
    try {
      var saved = JSON.parse(root.localStorage.getItem(DONE_KEY) || '{}');
      return saved && typeof saved === 'object' ? saved : {};
    } catch (unreadable) { return {}; }
  }
  // Una pagina che se ne va non segna niente: la lettura che il telefono ha fermato per il cambio di pagina non e' finita,
  // ed e' quella da cui la pagina dopo deve ripartire.
  var leaving = false;
  if (typeof root.addEventListener === 'function') {
    root.addEventListener('pagehide', function () { leaving = true; });
    root.addEventListener('pageshow', function () { leaving = false; });
  }
  // L'istante e' quello in cui e' partita la lettura, non quello in cui la singola e' finita: due finite nello stesso giro
  // hanno lo stesso istante, e il giro dopo torna all'ordine di sempre (prima i passi). Con l'ora di fine il sonno, letto
  // per primo dopo un'interruzione, finiva prima dei passi e restava primo per sempre (revisione del 23/11).
  function finished(what, startedAt) {
    if (leaving) return;
    var saved = finishedAt();
    saved[what] = startedAt;
    try { root.localStorage.setItem(DONE_KEY, JSON.stringify(saved)); } catch (full) { /* Resta l'ordine di sempre. */ }
  }
  // Il telefono ha fermato la lettura perche' la pagina se ne va (NAVIGATED) o l'app si chiude (CLOSED): non e' un esito, e
  // non si segna. Per il resto si va avanti come per ogni errore: NAVIGATED arriva anche per un collegamento esterno o una
  // mail, con la pagina che resta (revisione del 23/11), e li' i passi letti devono partire lo stesso.
  function interrupted(error) {
    var raw = String(error && (error.code || error.message) || '');
    return raw === 'NAVIGATED' || raw === 'CLOSED';
  }
  root.myonoHealthSync = start;
  // The sync button at the top of the app (10/12): a tap reads now where a card is on the page, and says false where
  // there is nothing to read here, so the caller goes to the Home or to Sincronizzazioni. The flag is a tap made on
  // another page, honoured only on the Home.
  var syncNow = null;
  var TOP_KEY = 'myono-sync-top';
  root.myonoHealthSyncNow = function () {
    start();
    return syncNow ? syncNow() : false;
  };
  function askedFromTop() {
    if (!root.location || root.location.pathname !== '/dashboard') return false;
    try {
      var at = Number(root.sessionStorage.getItem(TOP_KEY));
      root.sessionStorage.removeItem(TOP_KEY);
      return at > 0 && Date.now() - at < 60000;
    } catch (blocked) { return false; }
  }
  var topStartedAt = 0;
  var topTimers = [];
  function eachTop(work) {
    if (typeof root.document.querySelectorAll !== 'function') return;
    root.document.querySelectorAll('[data-health-sync-top]').forEach(work);
  }
  function topRing(button) {
    return typeof button.querySelector === 'function' ? button.querySelector('.top-sync-ring circle') : null;
  }
  function topClasses(button, syncing, closing, done, fading) {
    button.classList.toggle('is-syncing', syncing);
    button.classList.toggle('is-closing', closing);
    button.classList.toggle('is-done', done);
    button.classList.toggle('is-fading', Boolean(fading));
  }
  function later(work, milliseconds) { topTimers.push(setTimeout(work, milliseconds)); }
  /**
   * The top button's look (10/12, Luca: «anello esterno che [...] parte da 0 poi cresce in senso orario», «raddoppiala, solo
   * nell'animazione», «a fine animazione appare una spunta»): 'on' turns and fills the ring, 'done' keeps turning while the
   * ring closes for as long again as the read lasted (topCloseMs), then shows the tick for TOP_TICK_MS and fades both out
   * (TOP_FADE_MS, the stylesheet's --motion-in); 'off' stops at once,
   * with no tick, for a read that failed or never started.
   */
  function markTop(state) {
    topTimers.forEach(clearTimeout);
    topTimers = [];
    if (state === 'on') {
      if (!topStartedAt) topStartedAt = Date.now();
      eachTop(function (button) {
        var ring = topRing(button);
        if (ring) ring.style.strokeDashoffset = '';
        topClasses(button, true, false, false);
        button.setAttribute('aria-busy', 'true');
      });
      return;
    }
    var closeMs = state === 'done' && topStartedAt ? topCloseMs(Date.now() - topStartedAt) : 0;
    topStartedAt = 0;
    eachTop(function (button) {
      button.setAttribute('aria-busy', 'false');
      var ring = topRing(button);
      if (!closeMs) {
        if (ring) ring.style.strokeDashoffset = '';
        topClasses(button, false, false, false);
        return;
      }
      // The fill is a CSS animation: its value is pinned inline before the transition takes over from where it got to.
      if (ring && typeof root.getComputedStyle === 'function') {
        ring.style.strokeDashoffset = root.getComputedStyle(ring).strokeDashoffset;
      }
      button.style.setProperty('--sync-close', closeMs + 'ms');
      topClasses(button, true, true, false);
      if (ring) {
        ring.getBoundingClientRect();
        ring.style.strokeDashoffset = '0';
      }
    });
    if (!closeMs) return;
    later(function () {
      eachTop(function (button) { topClasses(button, false, false, true); });
      later(function () {
        eachTop(function (button) { topClasses(button, false, false, false, true); });
        later(function () {
          eachTop(function (button) {
            var ring = topRing(button);
            if (ring) ring.style.strokeDashoffset = '';
            topClasses(button, false, false, false);
          });
        }, TOP_FADE_MS);
      }, TOP_TICK_MS);
    }, closeMs);
  }
  start();

  function start() {
  var card = root.document.querySelector('[data-health-sync-root]');
  if (!card || card.dataset.initialised) return;
  card.dataset.initialised = 'true';
  var status = card.querySelector('[data-health-status]');
  var sync = card.querySelector('[data-health-sync]');
  // Spento dal server quando non c'e' niente di concesso e acceso da leggere (25/10): resta spento anche dopo una lettura.
  var nothingToSync = !!(sync && sync.getAttribute('data-health-nothing') === 'true');
  var whenLine = card.querySelector('[data-health-when]');
  var state = card.querySelector('[data-health-state]');
  var stateText = card.querySelector('[data-health-state-text]');
  var detailLine = card.querySelector('[data-health-detail]');
  var hint = card.querySelector('[data-health-hint]');
  var openSettings = card.querySelector('[data-health-open]');
  var grant = card.querySelector('[data-health-grant]');
  var controls = card.querySelector('[data-health-controls]');
  var nativeOnly = card.querySelector('[data-health-native-only]');
  var providers = { HEALTHKIT: 'Apple Health', HEALTH_CONNECT: 'Health Connect' };
  // Cosa il ponte dichiara di saper fare. Vuoto finche' non ha risposto; un contenitore vecchio
  // non lo manda, e allora si ricade sui metodi che espone - che e' la domanda sbagliata ma e'
  // l'unica che si poteva fare prima.
  var reads = null;
  var canOpenSettings = false;
  // Quale magazzino ha risposto, come suffisso delle frasi che lo nominano. Parte da Health
  // Connect perche' e' la versione che il server ha gia' reso nella pagina: se il ponte non
  // risponde, quello che si legge resta quello che c'era, invece di diventare un vuoto.
  var spoken = 'Hc';
  function canRead(what, method) {
    return reads ? reads.indexOf(what) >= 0 : typeof native[method] === 'function';
  }
  var native = root.Capacitor && root.Capacitor.Plugins && root.Capacitor.Plugins.MyonoHealth;
  var provider;
  // Il consenso e' quello registrato sul server, uno per lettura, dato dagli interruttori di «I tuoi consensi» (25/10):
  // qui si sa solo se ce n'e' almeno uno. Cancellare una sorgente li ritira tutti.
  var consented = card.dataset.consented === 'true';
  // Le letture che l'ultima lettura ha potuto chiedere, dal server: per dire «senza consenso» dove non c'era.
  var allowed = null;
  var lastRead = Number(card.dataset.lastRead);
  // lastAttempt, fuori da start: quando e' stata *tentata* l'ultima lettura automatica, che non e'
  // quando ne e' riuscita una. Senza, un permesso negato o un provider assente farebbero ripartire la
  // lettura a ogni ritorno in primo piano, per sempre: l'ultima lettura riuscita resterebbe vecchia
  // comunque. Il tetto per minuto risponderebbe con un rifiuto, che e' il posto sbagliato dove accorgersene.

  function message(key) {
    if (status) status.textContent = card.dataset[key] || card.dataset.error;
  }
  function setBusy(value, done) {
    busy = value;
    markTop(value ? 'on' : done ? 'done' : 'off');
    if (sync) sync.disabled = value || nothingToSync;
    card.setAttribute('aria-busy', String(value));
  }

  /** One request to the health API, asked again after the server's wait while it says it is busy (10/12). */
  async function api(path, method, payload, timeoutMs) {
    for (var tried = 0; ; tried++) {
      try {
        return await apiOnce(path, method, payload, timeoutMs);
      } catch (error) {
        if (codeOf(error) !== 'BUSY' || tried >= BUSY_TRIES) throw error;
        await new Promise(function (resolve) { setTimeout(resolve, busyWaitMs(error.retryAfter, Math.random())); });
      }
    }
  }

  async function apiOnce(path, method, payload, timeoutMs) {
    var token = root.document.querySelector('meta[name="_csrf"]');
    var header = root.document.querySelector('meta[name="_csrf_header"]');
    var headers = { Accept: 'application/json' };
    if (!token || !token.content || !header || !header.content) throw new Error('SESSION');
    headers[header.content] = token.content;
    headers['Content-Type'] = 'application/json';
    var controller = new AbortController();
    var timer = setTimeout(function () { controller.abort(); }, timeoutMs || 15000);
    try {
      var response = await root.fetch('/api/health/' + path, {
        method: method, headers: headers, credentials: 'same-origin', cache: 'no-store',
        redirect: 'manual', signal: controller.signal,
        body: payload === undefined ? undefined : JSON.stringify(payload)
      });
      // Un 409 ha due significati, e si legge il corpo per sapere quale: «CONSENT» e' il consenso che
      // non c'e' piu' - ritirato da un altro dispositivo dopo che questa pagina e' stata disegnata, o
      // dato al testo di prima - e vuol dire «chiedi di nuovo»; il resto e' la lettura scaduta
      // (taglio 9, D6). Letto prima di tutto il resto: detto «sessione scaduta» mandava a rifare
      // l'accesso chi doveva solo rispondere alla conferma.
      if (response.status === 409) {
        var refusal = null;
        try { refusal = await response.json(); } catch (unreadable) { refusal = null; }
        throw new Error(refusal && refusal.code === 'CONSENT' ? 'CONSENT' : 'SESSION');
      }
      if (response.type === 'opaqueredirect' || [401, 403].includes(response.status)) throw new Error('SESSION');
      if (response.status === 429) throw new Error('RATE_LIMIT');
      if (response.status === 503) {
        var busy = new Error('BUSY');
        busy.retryAfter = response.headers && response.headers.get('Retry-After');
        throw busy;
      }
      if (response.status === 422) throw new Error('STORED_LIMIT');
      if (!response.ok) throw new Error('REQUEST_FAILED');
      return response.status === 204 ? null : await response.json();
    } finally { clearTimeout(timer); }
  }

  /** Il codice cosi' com'e' arrivato, ridotto a qualcosa che si puo' mostrare e confrontare. */
  function codeOf(error) {
    var raw = String(error && (error.code || error.message) || '');
    return /^[A-Z_]{1,24}$/.test(raw) ? raw : 'ERROR';
  }
  function messageKey(code) {
    return code === 'SESSION' ? 'session' : code === 'RATE_LIMIT' ? 'rateLimit' : code === 'BUSY' ? 'busy' :
      code === 'PERMISSION' ? 'permission' : code === 'UNAVAILABLE' ? 'unavailable' :
      code === 'UPDATE' ? 'update' : code === 'STORED_LIMIT' ? 'storedLimit' :
      code === 'CONSENT' ? 'noConsent' : 'error';
  }
  function failure(error) {
    var code = codeOf(error);
    // Nessun consenso concesso e acceso sul server: la pagina smette di crederci, la frase manda a «I tuoi consensi» e la
    // lettura all'apertura non riparte da sola (dueForAutoSync lo guarda).
    if (code === 'CONSENT') consented = false;
    message(messageKey(code));
    // Il permesso negato e' il caso in cui i collegamenti rapidi servono di piu': la frase dice
    // «controlla i permessi salute del telefono» e fino a ieri non dava nessun modo di arrivarci.
    // Chiesto cosi': *"i collegamenti possono essere utili anche in caso di permessi negati?"*.
    if (code === 'PERMISSION') openHint(true);
  }

  /**
   * Cos'e' arrivato, una lettura per volta.
   *
   * <p>Esisteva un esito solo per tutte e due, e diceva «aggiornati» anche quando gli allenamenti
   * erano zero: riferito come *"gli allenamenti non vengono presi"*, e dalla pagina non c'era modo
   * di sapere se fossero zero perche' il telefono non ne aveva o perche' non li avevamo nemmeno
   * chiesti. Le due cose vanno dette separate, con il numero, e il codice quando non si e' potuto
   * leggere - altrimenti l'unica diagnosi possibile sono i log del server, che l'atleta non ha.
   *
   * <p>Etichette e non frasi: «Allenamenti: 1» non ha un plurale da sbagliare, e questo progetto ha
   * gia' mandato in produzione "Restano 1 sedute".
   */
  function detail(stepDays, nights, workoutCount, workoutCode, unfinished, heartDays) {
    if (!detailLine) return;
    // Una lettura spenta in «I tuoi consensi» dice «spento», non zero: zero e' una risposta del telefono (23/10). E una
    // senza consenso dice «senza consenso» (25/10).
    var wanted = readsOn(card.dataset.off, allowed);
    var gone = String(card.dataset.off || '').split(/\s+/);
    function off(what) {
      return gone.indexOf(what) >= 0 || !card.dataset.labelNotGiven ? card.dataset.labelOff : card.dataset.labelNotGiven;
    }
    var said = !wanted.workouts ? off('workouts') : workoutCode
      ? card.dataset.labelUnread + ' (' + workoutCode + bridge(workoutCode) + ')'
      : String(workoutCount) +
        (unfinished ? ' (' + card.dataset.labelUnfinished + ': ' + unfinished + ')' : '');
    detailLine.textContent = card.dataset.labelSteps + ': ' + (wanted.steps ? stepDays : off('steps')) + ' \u00b7 ' +
      card.dataset.labelSleep + ': ' + (wanted.sleep ? nights : off('sleep')) + ' \u00b7 ' +
      (card.dataset.labelHeart ? card.dataset.labelHeart + ': ' + (wanted.heart ? heartDays || 0 : off('heart')) +
        ' \u00b7 ' : '') +
      card.dataset.labelWorkouts + ': ' + said;
  }

  /**
   * Cosa sa fare il ponte, quando dice di non saper leggere gli allenamenti.
   *
   * <p>Serve a rispondere all'unica domanda che resta aperta da tre giri: *"gli allenamenti non
   * vengono presi"*, con il metodo presente nell'APK e mai chiamato. Da qui non si vede la console
   * del telefono, e i log del server vedono solo le richieste che partono - cioe' non questa.
   * Elencare i nomi che il contenitore espone distingue in una riga un APK vecchio da un ponte che
   * c'e' e rifiuta.
   *
   * <p>Solo su questo codice, e solo nomi di metodo: niente di personale attraversa questa riga.
   */
  function bridge(code) {
    if (code !== 'UPDATE' || !native) return '';
    var names = [];
    for (var key in native) {
      if (typeof native[key] === 'function' && /^[A-Za-z]{1,24}$/.test(key)) names.push(key);
    }
    return names.length ? ': ' + names.sort().join(' ') : '';
  }

  /**
   * Quello che il telefono ha letto, di nuovo dal server dopo una lettura riuscita: il blocco
   * [data-health-read] (le caselle, le righe, il foglio «I dati letti») si chiede intero e si mette al
   * posto di quello della pagina. Erano due tabelle costruite qui, riga per riga, dopo due richieste a
   * ogni apertura (taglio 9, 27/09): ora le scrive il server, anche senza script, e qui si scambia e
   * basta. Sulla home il blocco non c'e', e non si chiede niente.
   */
  async function refreshRead() {
    var shown = root.document.querySelector('[data-health-read]');
    if (!shown) return;
    var controller = new AbortController();
    var timer = setTimeout(function () { controller.abort(); }, 15000);
    try {
      var response = await root.fetch('/connections/phone-fragment', {
        headers: { Accept: 'text/html' }, credentials: 'same-origin', cache: 'no-store',
        redirect: 'manual', signal: controller.signal
      });
      if (!response.ok) return;
      var holder = root.document.createElement('template');
      holder.innerHTML = await response.text();
      var fresh = holder.content.querySelector('[data-health-read]');
      if (fresh) shown.replaceWith(fresh);
    } catch (error) {
      // Il blocco vecchio resta: la lettura e' salvata, e la prossima apertura lo mostra giusto.
    } finally { clearTimeout(timer); }
  }

  /**
   * La riga «ultima lettura 21/09 14:32» e il pallino accanto, senza ricaricare la pagina.
   *
   * Il pallino lo disegna il server con il suo stato iniziale, ma dopo una lettura quello stato e'
   * vecchio di un secondo: verde vuol dire «e' di oggi», e adesso lo e'. La classe si riscrive
   * intera invece di togliere le altre due, perche' le tre sono esclusive per definizione.
   */
  function touch(ms) {
    lastRead = ms;
    if (whenLine && card.dataset.lastReadText) {
      whenLine.textContent = card.dataset.lastReadText.replace('{0}', stamped(ms));
    }
    if (state) {
      state.className = 'status health-status is-ok';
      if (stateText) stateText.textContent = card.dataset.stateFresh || stateText.textContent;
    }
  }

  /**
   * I passi dei sette giorni, con le calorie dentro, e il loro invio: i giorni mandati. Un errore ferma la lettura intera,
   * come sempre; finita bene o male, si segna (readOrder) - non se il telefono l'ha fermata per il cambio di pagina.
   * Le calorie sono facoltative: un loro errore lascia partire i passi senza.
   */
  async function readDays(context, wanted, ask, startedAt) {
    if (!wanted.steps) return [];
    try {
      var days = validateResult(
        await withTimeout(native.readSteps({ windows: context.windows, ask: ask }), 130000),
        provider, context.windows);
      // Le calorie subito dopo, e dentro ai giorni dei passi. Un'app di prima non sa leggerle da sole (le manda con i
      // passi), e un rifiuto o un errore non ferma i passi: sono facoltative come il sonno.
      if (days.length && wanted.energy && canRead('energy', 'readEnergy')) {
        try {
          days = withEnergy(days, validateEnergyResult(
            await withTimeout(native.readEnergy({ windows: context.windows, ask: ask }), 130000),
            provider, context.windows));
        } catch (error) { /* I passi partono senza calorie. */ }
      }
      if (days.length) {
        await api('steps', 'POST', { ticket: context.ticket, consent: true,
          provider: provider, days: days });
      }
      finished('steps', startedAt);
      return days;
    } catch (error) {
      if (!interrupted(error)) finished('steps', startedAt);
      throw error;
    }
  }

  /**
   * Le sette notti e il loro invio: quante ne sono arrivate. Il sonno non blocca il resto, e' la lettura piu' facoltativa:
   * un errore vale zero notti, e si segna, tranne la lettura fermata dal cambio di pagina, che non e' finita.
   */
  async function readNights(context, wanted, ask, startedAt) {
    if (!wanted.sleep || !context.sleepWindows || !canRead('sleep', 'readSleep')) return 0;
    try {
      var slept = validateSleepResult(
        await withTimeout(native.readSleep({ windows: context.sleepWindows, ask: ask }), 130000),
        provider, context.sleepWindows);
      if (slept.length) {
        await api('sleep', 'POST', { ticket: context.ticket, consent: true,
          provider: provider, nights: slept });
      }
      finished('sleep', startedAt);
      return slept.length;
    } catch (error) {
      if (!interrupted(error)) finished('sleep', startedAt);
      return 0;
    }
  }

  /**
   * Resting heart rate and HRV of the last seven days, and their upload (09/12): how many days arrived. Optional like the
   * sleep: an error counts as none, and an app installed before cannot read them (canRead) and is not asked.
   */
  async function readHeartDays(context, wanted, ask) {
    if (!wanted.heart || !context.windows || !canRead('heart', 'readHeartDays')) return 0;
    try {
      var days = validateHeartDaysResult(
        await withTimeout(native.readHeartDays({ windows: context.windows, ask: ask }), 60000),
        provider, context.windows);
      if (days.length) {
        await api('heart', 'POST', { ticket: context.ticket, consent: true, provider: provider, days: days });
      }
      return days.length;
    } catch (error) {
      return 0;
    }
  }

  /**
   * The series of the workouts the server asked for (05/12 the heart rate; 13/12 every series: heart rate, pace,
   * cadence, power, height, running dynamics), after the summaries: one read of the phone and one request per workout,
   * one at a time (the phone answers BUSY to a second), at most SERIES_PER_READ a read - the others come at the next
   * openings, because the server asks only for what has no series yet. Optional like sleep: an error leaves that
   * workout without its charts and goes on; a page change stops it all. An app installed before 13/12 reads only the
   * heart rate (readHeartRate), one before 05/12 nothing. What the phone found, even nothing, is sent: the server writes
   * it in the log, and that is how a missing chart is explained.
   */
  async function readSeries(context, sent, asked, ask) {
    var full = canRead('series', 'readWorkoutSeries');
    var chosen = seriesToRead(sent, asked, SERIES_PER_READ);
    for (var i = 0; i < chosen.length; i++) {
      var workout = chosen[i];
      var body = { ticket: context.ticket, consent: true, provider: provider, externalId: workout.externalId };
      if (!full && !canRead('heartRate', 'readHeartRate')) {
        await sayWhySeriesFailed(body, 'UPDATE');
        continue;
      }
      try {
        if (full) {
          var series = validateWorkoutSeriesResult(await withTimeout(native.readWorkoutSeries({ start: workout.startTime,
            end: workout.endTime, ask: ask, externalId: workout.externalId }), 60000), provider, workout);
          Object.keys(series).forEach(function (key) { body[key] = series[key]; });
        } else {
          var beats = validateHeartRateResult(await withTimeout(native.readHeartRate({
            start: workout.startTime, end: workout.endTime, ask: ask }), 60000), provider, workout);
          body.offsets = beats.offsets;
          body.heartRate = beats.heartRate;
        }
        await api('series', 'POST', body, 60000);
      } catch (error) {
        if (interrupted(error)) return;
        await sayWhySeriesFailed(body, codeOf(error));
      }
    }
  }

  /** Tells the server a series read stopped on the phone, with its code, so the log says where (13/12). Best effort. */
  async function sayWhySeriesFailed(body, code) {
    try {
      await api('series', 'POST', seriesFailure(body, code), 15000);
    } catch (ignored) { /* the report is not the read: nothing more to say */ }
  }

  /**
   * Una lettura sola: i passi e il sonno, nell'ordine di readOrder, poi gli allenamenti, con lo stesso biglietto.
   *
   * In quest'ordine perche' i passi sono sette righe e gli allenamenti fino a cento: il primo esito
   * arriva subito. E in una sola funzione perche' erano due bottoni e la separazione non serviva a
   * nessuno - chi importa gli allenamenti vuole anche i passi, e chi vuole i passi non ha motivo di
   * lasciare indietro gli allenamenti.
   */
  async function run(automatic, fromTop) {
    if (busy || !provider) return;
    if (automatic) lastAttempt = Date.now();
    // Le letture spente in «I tuoi consensi» non si chiedono al telefono (23/10); tutte spente, non si parte nemmeno.
    var wanted = readsOn(card.dataset.off);
    // A read asked from the top button redraws the page as the automatic one does, except where the read block is
    // rewritten in place (Sincronizzazioni).
    var redraws = automatic || (fromTop && !root.document.querySelector('[data-health-read]'));
    if (!wanted.any) {
      if (!automatic) message('allOff');
      return;
    }
    var readOk = false;
    setBusy(true);
    message(automatic ? 'autoSync' : 'reading');
    try {
      var context = await api('context', 'POST', {});
      if (context.version !== 1) throw new Error('INVALID');
      // Solo quello che il server dice concesso e acceso (25/10): un consenso per lettura. Un server di prima non lo manda,
      // e allora restano le letture accese.
      if (Array.isArray(context.reads)) {
        allowed = context.reads.filter(function (one) { return /^[a-z]{1,16}$/.test(one); });
        wanted = readsOn(card.dataset.off, allowed);
        if (!wanted.any) throw new Error('CONSENT');
      }
      // Tutto quello che questa lettura chiedera', in un foglio solo alla prima (askedOf); e prima la lettura finita da piu'
      // tempo, cosi' una interrotta da un cambio di pagina riprende da dove si era fermata (readOrder).
      var ask = askedOf(wanted);
      var startedAt = Date.now();
      var days = [];
      var nights = 0;
      var order = readOrder(finishedAt());
      // Ogni lettura arrivata sul server si vede subito sulla Home, senza aspettare le altre (23/11, Luca: «dev'essere
      // immediato l'import»): i passi appena mandati, poi il sonno. Dal 09/11 la Home si ridisegnava dopo passi e sonno
      // insieme, senza aspettare gli allenamenti; prima ancora solo alla fine, e i passi restavano quelli di prima per minuti.
      var drawn = false;
      for (var o = 0; o < order.length; o++) {
        var brought;
        if (order[o] === 'steps') {
          days = await readDays(context, wanted, ask, startedAt);
          brought = days.length;
        } else {
          nights = await readNights(context, wanted, ask, startedAt);
          brought = nights;
        }
        if (redraws && brought && typeof root.myonoRidisegnaQui === 'function') {
          root.myonoRidisegnaQui();
          drawn = true;
        }
      }
      var heartDays = await readHeartDays(context, wanted, ask);
      // Un istante nel futuro (l'orologio del telefono spostato) non spegne gli allenamenti fino a quel giorno.
      var lastFull = Number(finishedAt().workouts);
      var quick = automatic && Number.isFinite(lastFull) && lastFull <= Date.now() &&
        Date.now() - lastFull < FULL_EVERY_MS;
      var workouts = 0;
      var unfinished = 0;
      var failed = null;
      // La lettura breve chiede gli allenamenti degli ultimi 7 giorni (recentWorkoutWindow), la lunga i trenta.
      var readWindow = quick ? recentWorkoutWindow(context.workoutWindow) : context.workoutWindow;
      if (!wanted.workouts) {
        // Spenti: niente da chiedere, e la riga dice «spento» invece di uno zero (detail).
      } else if (!context.workoutWindow || !readWindow) {
        // Il server non ha mandato la finestra: sarebbe un difetto nostro, e va distinto dal
        // contenitore vecchio - altrimenti si manda l'atleta ad aggiornare un'app che va bene.
        failed = 'NOWINDOW';
      } else if (!canRead('workouts', 'readWorkouts')) {
        failed = 'UPDATE';
      } else {
        try {
          if (!automatic) message('workoutReading');
          var answer = await withTimeout(
            native.readWorkouts({ window: readWindow, ask: ask }), 190000);
          var read = validateWorkoutResult(answer, provider, readWindow);
          // Quante ne ha lasciate indietro perche' non ancora finite. Validato come tutto il resto
          // che arriva dal ponte: e' un numero che finisce sotto gli occhi dell'atleta.
          unfinished = Number.isSafeInteger(answer.skipped) && answer.skipped > 0 &&
            answer.skipped <= 500 ? answer.skipped : 0;
          var batches = workoutBatches(read);
          var asked = [];
          for (var b = 0; b < batches.length; b++) {
            var sent = await api('workouts', 'POST', {
              ticket: context.ticket, consent: true, provider: provider,
              workouts: batches[b]
            }, 60000);
            // Quali di questi aspettano il battito (05/12): un server di prima non lo dice, e non si legge niente.
            if (sent && Array.isArray(sent.series)) asked = asked.concat(sent.series);
          }
          workouts = read.length;
          // Solo la lettura lunga segna l'ora: la breve non toglie la mezz'ora ai trenta giorni.
          if (!quick) finished('workouts', Date.now());
          await readSeries(context, read, asked, ask);
        } catch (error) { failed = codeOf(error); }
      }
      await refreshRead();
      touch(Date.now());
      // La lettura all'apertura ha portato qualcosa: la pagina lo mostra senza ricaricare a mano (07/11, Luca: «se no
      // adesso bisogna [...] refreshare l'app per vedere i dati aggiornati»). Il bottone di Connessioni no: li' il blocco
      // di quello che e' stato letto lo riscrive gia' refreshRead. La pagina ridisegnata ha l'ultima lettura di adesso,
      // quindi non rilegge.
      if (redraws && (workouts || (!drawn && (days.length || nights))) && typeof root.myonoRidisegnaQui === 'function') {
        root.myonoRidisegnaQui();
      }
      detail(days.length, nights, workouts, failed, unfinished, heartDays);
      // Il consiglio su come collegare l'app compare solo dopo una lettura riuscita che non ha
      // trovato niente: prima di quella sarebbe un consiglio dato a caso, e dopo una che ha trovato
      // qualcosa sarebbe rumore. Sparisce da solo il giorno in cui gli allenamenti arrivano.
      if (failed === 'PERMISSION') openHint(true);
      else if (!failed && !workouts && !unfinished && wanted.workouts) openHint(false);
      else if (hint) hint.hidden = true;
      // «Passi e allenamenti aggiornati» con zero allenamenti e' la frase da cui e' cominciato
      // tutto questo: vera a meta' e quindi peggio di una falsa, perche' non si vede che manca.
      // Con qualcosa spento, le due frasi di sopra nominano letture che non ci sono state: si dice quello che e' successo,
      // e il dettaglio sotto dice «spento» dov'e' spento.
      var partial = !wanted.steps || !wanted.energy || !wanted.sleep || !wanted.workouts;
      message(failed ? messageKey(failed)
        : partial ? 'partial'
        : workouts || unfinished ? 'success'
        : days.length || nights ? 'stepsOnly' : 'empty');
      readOk = !failed;
    } catch (error) { failure(error); }
    finally { setBusy(false, readOk); }
  }

  // Apre Health Connect senza far attraversare le impostazioni di sistema a mano. Il bottone
  // compare solo se il ponte sa aprirlo; se poi non ci riesce si toglie di mezzo, perche' un
  // bottone che non fa niente e' peggio delle istruzioni scritte che ha sotto.
  if (openSettings) openSettings.addEventListener('click', async function () {
    try {
      var result = await withTimeout(native.openHealthSettings(), 10000);
      if (!result || result.opened !== true) hide('[data-health-quick-open]');
    } catch (error) { hide('[data-health-quick-open]'); }
  });

  // Il permesso di lettura e' l'unico dei due che possiamo concedere noi: lo chiede il sistema
  // operativo, e un "no" e' una risposta, non un guasto. Se arriva un si', si legge subito -
  // chiedere il permesso e poi far premere un secondo bottone sarebbe un passo di troppo.
  if (grant) grant.addEventListener('click', async function () {
    if (busy || !provider) return;
    try {
      var answer = await withTimeout(native.requestWorkoutAccess(), 180000);
      // Dopo il permesso del telefono la lettura parte - ma solo sotto il consenso di Myono: senza, la frase manda a «I
      // tuoi consensi», dove ogni lettura ha il suo (25/10). Qui partiva senza guardare, e il server scriveva un consenso
      // che nessuno aveva dato (critica al piano, E3); ora il server rifiuterebbe.
      if (answer && answer.granted === true) {
        if (!consented) message('noConsent');
        else { message('grantDone'); run(false); }
      }
      else message('grantRefused');
    } catch (error) { failure(error); }
  });

  // Nessun pop-up qui dal 25/10: il consenso si da' lettura per lettura dagli interruttori di «I tuoi consensi», e
  // «Sincronizza» legge quello che e' concesso e acceso - l'elenco sotto il bottone lo dice (Luca: «fa Sync solo di quello
  // cui hai dato i permessi»). Senza niente da leggere il bottone e' spento.
  if (sync) sync.addEventListener('click', function () {
    if (busy || !provider || nothingToSync) return;
    run(false);
  });
  // Before the phone has answered, the tap is kept and read when it does; a phone that cannot be read gives it back.
  var pendingTop = false;
  var statusSettled = false;
  syncNow = function () {
    if (!card.isConnected || nothingToSync || !consented || !readsOn(card.dataset.off).any) return false;
    if (busy) return true;
    if (!provider) {
      if (statusSettled) return false;
      pendingTop = true;
      markTop('on');
      return true;
    }
    run(false, true);
    return true;
  };
  // The phone answered without a read to make: a kept tap stops turning, and off Sincronizzazioni goes there.
  function settleWithoutPhone() {
    statusSettled = true;
    var asked = askedFromTop() || pendingTop;
    pendingTop = false;
    if (!asked) return;
    markTop('off');
    if (!status) root.location.href = '/connections#salute';
  }

  /**
   * La sincronizzazione all'apertura.
   *
   * Parte solo dove c'e' il ponte, solo se il consenso e' gia' stato dato e solo se l'ultima
   * lettura e' piu' vecchia della finestra: aprire l'app non e' una richiesta di rileggere, e'
   * un'occasione per farlo se e' il momento. Il bottone invece non guarda l'orologio - chi lo tocca
   * vuole adesso.
   */
  function hide(selector) {
    var step = card.querySelector(selector);
    if (step) step.hidden = true;
  }

  /**
   * Riscrive le frasi che nominano il magazzino, con quelle del magazzino che ha risposto.
   *
   * <p>Il server non sa quale telefono sta guardando la pagina - lo User-Agent dice se e' il
   * contenitore, non cosa c'e' dentro - quindi manda tutte e due le versioni e sceglie qui, quando
   * il ponte ha detto chi e'. Prima ne mandava una sola, scritta per Health Connect, e su un
   * iPhone avrebbe detto di aprire una schermata che non esiste.
   */
  function speakFor(which) {
    spoken = which === 'HEALTHKIT' ? 'Hk' : 'Hc';
    var suffix = spoken;
    [['[data-health-hint-how]', 'hintHow'],
     ['[data-health-open-why]', 'openWhy'],
     ['[data-health-open]', 'openLabel']].forEach(function (pair) {
      var element = card.querySelector(pair[0]);
      var said = card.dataset[pair[1] + suffix];
      if (element && said) element.textContent = said;
    });
    // Anche la frase di «non disponibile», che pero' non sta su un elemento: la legge `message`
    // dal dataset, quindi si sostituisce li'.
    if (card.dataset['unavailable' + suffix]) {
      card.dataset.unavailable = card.dataset['unavailable' + suffix];
    }
  }

  function reveal(selector, can) {
    var step = card.querySelector(selector);
    if (step && can) step.hidden = false;
  }

  /**
   * Apre il riquadro dei collegamenti rapidi, con le parole del motivo per cui si apre.
   *
   * <p>I motivi sono due e non uno. Il primo e' quello per cui era nato: una lettura riuscita che
   * non ha trovato allenamenti, cioe' l'app che li registra non li condivide. Il secondo e' il
   * permesso negato o revocato, ed e' quello in cui i due bottoni servono *di piu'* - li' la carta
   * dice «controlla i permessi salute del telefono» e mandava a cercare una schermata a mano, che
   * e' esattamente la strada che questi bottoni saltano.
   *
   * <p>Le parole cambiano con il motivo, perche' «nessun allenamento trovato» sopra a un permesso
   * negato manda a sistemare la cosa sbagliata. E cambiano anche con il magazzino: la riga la
   * sceglie il suffisso che ha lasciato `speakFor`, che e' l'unico posto che sa chi ha risposto.
   */
  function openHint(denied) {
    if (!hint) return;
    var title = card.querySelector('[data-health-hint-title]');
    var how = card.querySelector('[data-health-hint-how]');
    var titleSaid = card.dataset[denied ? 'hintTitleDenied' : 'hintTitle'];
    var howSaid = card.dataset[(denied ? 'deniedHow' : 'hintHow') + spoken];
    if (title && titleSaid) title.textContent = titleSaid;
    if (how && howSaid) how.textContent = howSaid;
    hint.hidden = false;
  }

  /** The automatic read, at a random moment of the first seconds (autoDelayMs), asked again when that moment comes. */
  var autoPending = null;
  function dueNow() {
    var now = Date.now();
    return card.isConnected && provider && !busy && !root.document.hidden && now - lastAttempt > AUTO_WINDOW_MS &&
      dueForAutoSync(consented, lastRead, now);
  }
  function maybeAuto() {
    if (autoPending || !dueNow()) return;
    autoPending = setTimeout(function () {
      autoPending = null;
      if (dueNow()) run(true);
    }, autoDelayMs(Math.random()));
  }
  awake = maybeAuto;

  // No request during page load: what was read is on the page already, written by the server.
  if (native && typeof native.status === 'function' && typeof native.readSteps === 'function') {
    withTimeout(native.status(), 10000).then(function (result) {
      if (result.version !== 1) { message('update'); settleWithoutPhone(); return; }
      // Prima di dire "non disponibile": quella frase nomina il magazzino, e dirla con il nome
      // sbagliato manda a cercare un'app che su quel telefono non esiste.
      if (providers[result.provider]) speakFor(result.provider);
      if (!result.available || !providers[result.provider]) { message('unavailable'); settleWithoutPhone(); return; }
      provider = result.provider;
      statusSettled = true;
      if (Array.isArray(result.reads)) {
        reads = result.reads.filter(function (one) { return /^[a-z]{1,16}$/.test(one); });
      }
      canOpenSettings = result.canOpenSettings === true ||
        typeof native.openHealthSettings === 'function';
      // Le parole che nominano un magazzino le sceglie il magazzino: «Apri Health Connect» su un
      // iPhone e' un'istruzione verso una schermata che non esiste, e le istruzioni sbagliate
      // costano piu' di quelle assenti.
      speakFor(provider);
      var name = card.querySelector('[data-health-provider]');
      if (name) name.textContent = providers[provider];
      // Il bridge ha risposto: siamo davvero nel contenitore, qualunque cosa dica lo User-Agent.
      // Il pannello "disponibile nell'app" e' la risposta giusta a un browser e quella sbagliata
      // qui - e lo era per chiunque avesse un APK anteriore al marcatore.
      if (nativeOnly) nativeOnly.hidden = true;
      if (controls) controls.hidden = false;
      // Lo stato della carta si riferisce solo dove c'e' un telefono da leggere: da un browser
      // sarebbe un chip che parla di una lettura che non si puo' fare.
      if (state) state.hidden = false;
      // Ogni collegamento rapido si apre con la sua spiegazione, non da solo: il bottone e la riga
      // che dice cosa fa sono la stessa cosa, e mostrarne uno senza l'altra e' mezza risposta.
      reveal('[data-health-quick-grant]', typeof native.requestWorkoutAccess === 'function');
      reveal('[data-health-quick-open]', canOpenSettings);
      message('ready');
      // «Collega» on the first Home (28/12): the phone's own sheet comes up now, not some seconds later over the guide.
      if ((askedFromTop() || pendingTop || card.dataset.readNow === '1') && !nothingToSync) {
        pendingTop = false;
        run(false, true);
      } else maybeAuto();
    }).catch(function (error) { failure(error); settleWithoutPhone(); });
  } else settleWithoutPhone();
  }
})(typeof window === 'undefined' ? globalThis : window);
