/*
 * Le ripetute dal vivo (lotto 2 dei moduli in esecuzione, 12/10; mock 2a-2f di Luca): un'attivita' di corsa o di trail a
 * blocchi, una serie alla volta, col GPS del telefono. docs/prodotto/ALLENAMENTI-IN-ESECUZIONE.md.
 *
 * IL NUCLEO E' QUELLO DELLA CORSA (run.js, caricato prima: window.myonoRunCore): il filtro del GPS, il passo degli ultimi
 * secondi, la cifra di 10 in 10, lo schermo acceso, il gettone. Qui solo quello che le ripetute hanno in piu': le fasi.
 *
 * LE FASI: pronte; una serie in corso ('step'); il recupero dopo una serie ('recovery'); fra due serie senza recupero
 * ('between'); finite ('done'). Una serie finisce da sola al suo bersaglio - i metri del GPS o il tempo - o con FINE; la
 * serie dopo parte con START (Luca, 12/10: «Come i mock»). L'ultima serie non finisce da sola: la chiude STOP - tranne
 * l'AMRAP e, dal 16/12, il test di corsa di un piano (data-iv-ends), che chiude la registrazione alla sua distanza.
 *
 * IL RECUPERO A TEMPO O A DISTANZA (V179, DA-FARE §46; Luca, 26/10: «così si può scegliere se a secondi o a distanza come
 * per le attività»): a tempo l'anello si svuota con i secondi, a distanza con i metri del GPS contati dalla fine della
 * serie (recStartM). Tutti e due finiscono con START, e il bip-bip arriva poco prima: cinque secondi, o venticinque metri.
 * Il recupero si salva sempre in secondi, quanto e' durato davvero: e' quello che si misura.
 *
 * LA POSIZIONE NON LASCIA IL TELEFONO (Luca, 10/10): le coordinate stanno nel nucleo finche' servono al tratto dopo. Nella
 * copia sul telefono e nel salvataggio solo numeri: i metri, i tempi, i recuperi.
 *
 * NIENTE SI SALVA DA SOLO: allo STOP il riepilogo, e la seduta nasce solo con «Salva allenamento».
 *
 * Le funzioni pure stanno in cima e si provano con node (mobile/tests/intervals.test.mjs); sotto, la pagina.
 */
(function (root) {
  'use strict';

  var core = typeof module === 'object' && module.exports ? require('./run.js') : root.myonoRunCore;

  // ---------------------------------------------------------------------------------------------------------------
  // Le funzioni pure
  // ---------------------------------------------------------------------------------------------------------------

  /** Le fasi di una copia da riprendere. 'ready' non si scrive mai: prima di START non c'e' niente da tenere. */
  var PHASES = ['step', 'between', 'recovery', 'done'];

  /** Le sole chiavi della copia sul telefono: numeri e stato, mai una posizione. */
  var DRAFT_KEYS = ['v', 'owner', 'tab', 'key', 'planId', 'planPrint', 'sport', 'phase', 'index', 'startedAt',
    'stoppedAt', 'meters', 'stepStartMs', 'stepStartM', 'recStartMs', 'recStartM', 'lastSeen', 'results', 'undo',
    'phoneSeq', 'phoneGps', 'laps', 'tapAt', 'stepFirstT', 'stepFirstM',
    // Il passo (26/12), come la corsa (run.js addToTrail): coppie [secondi da START, metri fatti], mai una posizione.
    'trail', 'trailStep'];

  /** Le sole chiavi del salvataggio, quelle che il server legge (LiveWorkoutController.IntervalsBody). */
  var SAVE_KEYS = ['key', 'planId', 'planPrint', 'sport', 'startedAt', 'stoppedAt', 'movingSeconds', 'distanceMeters',
    'sentAt', 'owner', 'steps', 'trailSeconds', 'trailMeters'];

  /** La forma di un id di scheda. */
  var UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;

  /** Cinque secondi prima della fine del recupero, il bip-bip (mock 2c: «A -5 s bip-bip»). */
  var WARN_BEFORE_MS = 5000;

  /** Venticinque metri prima della fine di un recupero a distanza: i cinque secondi di una corsa lenta, o poco piu'. */
  var WARN_BEFORE_M = 25;

  /** I limiti delle colonne di una ripetuta (V154): i secondi di una serie, e del recupero. */
  var LONGEST_STEP_S = 36000;
  var LONGEST_RECOVERY_S = 3600;

  /** Una copia nuova, pronta: la scheda della pagina, e nessun numero. */
  function fresh(owner, plan) {
    return { v: 1, owner: owner, tab: null, key: null, planId: plan.planId, planPrint: plan.planPrint,
      sport: plan.sport, phase: 'ready', index: 0, startedAt: 0, stoppedAt: 0, meters: 0, stepStartMs: 0, stepStartM: 0,
      recStartMs: 0, recStartM: 0, lastSeen: 0, results: [], undo: null, laps: 0, tapAt: 0, stepFirstT: 0, stepFirstM: 0 };
  }

  /**
   * Il passo dopo i che si esegue, o -1: i blocchi del giro di un AMRAP (V273, ROUND) non si eseguono da soli - si ripetono
   * dentro la finestra - e si saltano.
   */
  function nextPlayable(steps, i) {
    for (var j = i + 1; j < steps.length; j++) {
      if (steps[j].role !== 'ROUND') {
        return j;
      }
    }
    return -1;
  }

  /** Se la serie in corso e' l'ultima che si esegue: non finisce da sola, la chiude STOP (mock 2e). */
  function isLast(s, steps) {
    return nextPlayable(steps, s.index) < 0;
  }

  /** «Giro completato» (V273): un giro in piu' nella finestra dell'AMRAP in corso. */
  function lap(s) {
    s.laps = (s.laps || 0) + 1;
  }

  /** «Fatto» nel minuto di un EMOM (V273): il lavoro finisce adesso, e il resto del minuto e' riposo. */
  function tapEmom(s, now) {
    s.tapAt = now;
  }

  /**
   * I giri della finestra dell'AMRAP che finisce, sulla finestra e sui blocchi del giro dopo di lei: il server li segna fatti
   * quanto i giri (V273). Su ogni altro passo niente.
   */
  function closeRound(s, steps) {
    var step = steps[s.index];
    if (step.role !== 'AMRAP' || !s.results[s.index]) {
      return;
    }
    s.results[s.index].g = s.laps || 0;
    for (var j = s.index + 1; j < steps.length && steps[j].role === 'ROUND'; j++) {
      s.results[j] = { t: null, m: null, r: null, g: s.laps || 0 };
    }
  }

  /**
   * La serie in corso all'istante now: i millisecondi, i metri contati dal suo inizio, quanto del bersaglio e' fatto (da 0
   * a 1) e se e' raggiunto. Una serie senza misura non ha bersaglio: la chiude l'atleta.
   */
  function progress(s, step, now) {
    var ms = Math.max(0, now - s.stepStartMs);
    var meters = Math.max(0, s.meters - s.stepStartM);
    var share = step.distanceM > 0 ? meters / step.distanceM : (step.durationS > 0 ? ms / 1000 / step.durationS : 0);
    return { ms: ms, meters: meters, share: Math.min(1, share), reached: share >= 1 };
  }

  /** Da quanti secondi e quanti metri una serie ha un passo suo (04/12): prima, la cifra misurerebbe la partenza. */
  var STEP_PACE_MIN_MS = 15000;
  var STEP_PACE_MIN_M = 50;

  /** Fino a quanto il passo della serie si legge all'ultimo tratto contato: oltre, si e' fermi, e il tempo corre. */
  var STEP_PACE_LAG_MS = 5000;

  /**
   * Il primo tratto contato della serie in corso (04/12): da lui parte il suo passo. Il tratto che arriva dopo START porta
   * anche i metri fatti prima, fino all'ultimo punto contato, e contarlo dava 4:40 a una serie a 5:00 nei primi trenta
   * secondi. Lo chiama chi conta un tratto, all'istante t del punto, con i metri gia' sommati.
   */
  function noteCounted(s, t) {
    if (s.phase === 'step' && t >= s.stepStartMs && !(s.stepFirstT >= s.stepStartMs)) {
      s.stepFirstT = t;
      s.stepFirstM = s.meters;
    }
  }

  /**
   * Il passo della serie in corso, «5:00», o null (04/12, Luca con l'iPhone in mano: il passo istantaneo ballava fra 4:30 e
   * 7:00 su un 5:00): i metri diviso il tempo dal primo tratto contato della serie (noteCounted), come il «passo del giro»
   * di un orologio - il braccio e i punti scartati non lo muovono, perche' i metri contati non dipendono dalla velocita' del
   * momento. Si legge all'ultimo tratto contato (last, l'ultimo di recent), non a now: il GPS conta un tratto solo oltre la
   * sua precisione, e fra un tratto e l'altro i metri restano indietro mentre il tempo no. Senza un tratto da
   * STEP_PACE_LAG_MS si e' fermi, e conta now.
   */
  function stepPace(s, last, now) {
    if (!(s.stepFirstT >= s.stepStartMs) || !last || !(last.t > s.stepFirstT)) {
      return null;
    }
    var at = now - last.t > STEP_PACE_LAG_MS ? now : last.t;
    var ms = at - s.stepFirstT;
    var meters = last.meters - s.stepFirstM;
    if (ms < STEP_PACE_MIN_MS || meters < STEP_PACE_MIN_M) {
      return null;
    }
    return core.paceLabel(meters, ms);
  }

  /** Il tempo dell'allenamento, dalla partenza: le ripetute non hanno pause (il recupero e' il loro riposo). */
  function elapsedMs(s, now) {
    if (!(s.startedAt > 0)) {
      return 0;
    }
    return Math.max(0, (s.phase === 'done' ? s.stoppedAt : now) - s.startedAt);
  }

  function startStep(s, now) {
    s.phase = 'step';
    s.stepStartMs = now;
    s.stepStartM = s.meters;
    s.recStartMs = 0;
    s.laps = 0;
    s.tapAt = 0;
  }

  /** START da pronte: la chiave dell'allenamento, e la prima serie. */
  function begin(s, now, key) {
    s.key = key;
    s.startedAt = now;
    s.index = 0;
    s.results = [];
    startStep(s, now);
  }

  /** Il risultato di una serie fermata adesso: i secondi (almeno uno) e i metri del GPS, o niente sotto il secondo. */
  function resultOf(s, step, now) {
    // Nel minuto di un EMOM (V273) il tempo del passo e' il lavoro, fino a «Fatto»: il resto era riposo.
    var done = progress(s, step, step.role === 'EMOM' && s.tapAt > s.stepStartMs ? Math.min(now, s.tapAt) : now);
    if (done.ms < 1000) {
      return null;
    }
    // Una stazione dell'Hyrox (03/12) non ha metri del GPS: la slitta o lo SkiErg non si misurano camminando.
    return { t: Math.min(LONGEST_STEP_S, Math.round(done.ms / 1000)),
      m: !step.byTap && done.meters >= 1 ? Math.round(done.meters) : null, r: null };
  }

  /**
   * La fine di una serie che non e' l'ultima, al bersaglio o con FINE: il suo risultato, e il recupero se la serie ne ha
   * uno, altrimenti l'attesa fra due serie. Una serie a tempo finisce al suo tempo, non quando lo script la vede.
   */
  function endStep(s, steps, now) {
    var step = steps[s.index];
    // Una serie a tempo finisce al suo tempo, anche se lo script se ne accorge dopo: con lo schermo spento la pagina non
    // gira, e una 3:00 riaccesa a 3:40 valeva 3:40, con il recupero partito da li' (scan del lotto 2).
    var end = step.durationS > 0 ? Math.min(now, s.stepStartMs + step.durationS * 1000) : now;
    s.results[s.index] = resultOf(s, step, end) || { t: 1, m: null, r: null };
    closeRound(s, steps);
    s.phase = step.recoveryS > 0 || step.recoveryM > 0 ? 'recovery' : 'between';
    s.recStartMs = end;
    s.recStartM = s.meters;
  }

  /**
   * Nell'Hyrox (03/12, Luca: il cambio «dentro il blocco dopo») fra due serie senza recupero non si aspetta START: la
   * serie dopo parte subito, dall'istante in cui la prima e' finita, e il tempo del cambio e' suo.
   */
  function flowOn(s, steps, continuous) {
    if (continuous && s.phase === 'between') {
      next(s, steps, s.recStartMs);
    }
  }

  /** START dopo il recupero o l'attesa: il recupero quanto e' durato davvero, e la serie dopo. */
  function next(s, steps, now) {
    if (s.phase === 'recovery' && s.results[s.index]) {
      s.results[s.index].r = Math.min(LONGEST_RECOVERY_S, Math.round((now - s.recStartMs) / 1000));
    }
    var after = nextPlayable(steps, s.index);
    s.index = after < 0 ? steps.length - 1 : after;
    startStep(s, now);
  }

  /** Quanto manca alla fine del recupero, in millisecondi; sotto zero, quanto e' andato oltre. */
  function recoveryLeftMs(s, step, now) {
    return (step.recoveryS || 0) * 1000 - (now - s.recStartMs);
  }

  /** Quanti metri mancano alla fine di un recupero a distanza; sotto zero, quanti in piu'. */
  function recoveryLeftM(s, step) {
    return (step.recoveryM || 0) - Math.max(0, s.meters - (s.recStartM || 0));
  }

  /**
   * STOP, da qualunque fase: la serie in corso tiene quello che ha fatto, il recupero quanto e' durato. «undo» ricorda
   * com'era, per la X del riepilogo che torna indietro.
   */
  function stop(s, steps, now) {
    s.undo = { phase: s.phase, result: s.results[s.index] ? Object.assign({}, s.results[s.index]) : null };
    if (s.phase === 'step') {
      s.results[s.index] = resultOf(s, steps[s.index], now);
      closeRound(s, steps);
    } else if (s.phase === 'recovery' && s.results[s.index]) {
      s.results[s.index].r = Math.min(LONGEST_RECOVERY_S, Math.round((now - s.recStartMs) / 1000));
    }
    s.phase = 'done';
    s.stoppedAt = now;
  }

  /** La X del riepilogo: si torna dove si era, e lo STOP non c'e' stato; il tempo non si e' mai fermato. */
  function undoStop(s) {
    if (s.phase !== 'done' || !s.undo) {
      return false;
    }
    s.phase = s.undo.phase;
    s.results[s.index] = s.undo.result;
    s.stoppedAt = 0;
    s.undo = null;
    return true;
  }

  /**
   * Il corpo di «Salva allenamento», con le sole chiavi che il server legge: interi, e una riga per serie nell'ordine dei
   * passi - {t, m, r}, tutti null per una serie non arrivata. withoutDistance toglie i metri dappertutto (la risposta 422).
   */
  function saveBody(s, steps, now, withoutDistance) {
    var meters = Math.round(s.meters);
    var stepsOut = steps.map(function (unused, i) {
      var r = s.results[i];
      return r ? { t: r.t, m: withoutDistance ? null : r.m, r: r.r, g: isCount(r.g) && r.g !== null ? r.g : null }
        : { t: null, m: null, r: null, g: null };
    });
    var body = {
      key: s.key,
      planId: s.planId,
      planPrint: s.planPrint,
      sport: s.sport,
      startedAt: Math.round(s.startedAt),
      stoppedAt: Math.round(s.stoppedAt),
      movingSeconds: Math.floor((s.stoppedAt - s.startedAt) / 1000),
      distanceMeters: withoutDistance || !(meters > 0) ? null : meters,
      sentAt: Math.round(now),
      owner: s.owner,
      steps: stepsOut,
      // Il passo (26/12), solo con i metri del GPS: il grafico del passo dell'allenamento, come per la corsa.
      trailSeconds: null,
      trailMeters: null
    };
    if (!withoutDistance && meters > 0 && core.isTrail(s.trail) && s.trail.length >= 2) {
      body.trailSeconds = s.trail.map(function (point) { return point[0]; });
      body.trailMeters = s.trail.map(function (point) { return Math.min(point[1], meters); });
    }
    var only = {};
    SAVE_KEYS.forEach(function (key) { only[key] = body[key]; });
    return only;
  }

  /** La copia da scrivere: solo le chiavi di DRAFT_KEYS. */
  function draftOf(s) {
    var draft = {};
    DRAFT_KEYS.forEach(function (key) {
      if (s[key] !== undefined) {
        draft[key] = s[key];
      }
    });
    return draft;
  }

  function isCount(value) {
    return value === null || (typeof value === 'number' && value >= 0 && Math.floor(value) === value);
  }

  /** Un risultato scritto bene: null, o tre interi non negativi o null. */
  function isResult(result) {
    return result === null || (typeof result === 'object' && isCount(result.t) && isCount(result.m) && isCount(result.r) &&
      (result.g === undefined || isCount(result.g)));
  }

  /**
   * La copia letta dal telefono per questa pagina, o null. «forget» dice se va tolta: di un altro atleta, scaduta, rotta.
   * Una copia di un'altra scheda resta (otherPlan, con la copia): e' un allenamento non salvato, e la pagina porta li'. Una
   * copia della stessa scheda cambiata nel frattempo (un'altra impronta) si riprende, ma le serie non combaciano piu':
   * planChanged.
   */
  function readDraft(text, owner, plan, stepsCount, now) {
    var draft;
    try {
      draft = JSON.parse(text);
    } catch (unreadable) {
      return { draft: null, forget: true };
    }
    if (!draft || draft.v !== 1 || typeof draft.key !== 'string' || typeof draft.planId !== 'string' ||
        typeof draft.planPrint !== 'string' || PHASES.indexOf(draft.phase) < 0 || !(draft.startedAt > 0) ||
        !core.isSport(draft.sport) || !Array.isArray(draft.results) || draft.results.length > 200 ||
        !draft.results.every(isResult) || !(Math.floor(draft.index) === draft.index && draft.index >= 0)) {
      return { draft: null, forget: true };
    }
    if (draft.owner !== owner || now - draft.startedAt > core.DRAFT_LIFE_MS) {
      return { draft: null, forget: true };
    }
    if (draft.trail !== undefined && !core.isTrail(draft.trail)) {
      // A trail that is not one is dropped, not the intervals: the sets are saved without the pace.
      delete draft.trail;
      delete draft.trailStep;
    }
    if (draft.trailStep !== undefined && !(Number.isInteger(draft.trailStep) && draft.trailStep >= 1)) {
      delete draft.trailStep;
    }
    if (draft.planId !== plan.planId) {
      // Un id che non e' un id si butta: la pagina ci costruirebbe un indirizzo (scan del lotto 2, sicurezza).
      return UUID.test(draft.planId) ? { draft: draftOf(draft), forget: false, otherPlan: draft.planId }
        : { draft: null, forget: true };
    }
    var changed = draft.planPrint !== plan.planPrint || draft.index >= stepsCount || draft.results.length > stepsCount;
    return { draft: draftOf(draft), forget: false, planChanged: changed };
  }

  /**
   * Oltre questo silenzio le ripetute «in corso» alla riapertura si sono interrotte (resume). Stava in run.js, per la corsa
   * e per le ripetute; dal 15/11 la corsa non ha piu' la regola - una registrazione in corso resta in corso - ed e' rimasta
   * solo qui.
   */
  var STALE_MS = 60000;

  /**
   * Le ripetute riprese da una copia. Una serie «in corso» che il telefono non ha toccato da piu' di STALE_MS si e'
   * interrotta - il telefono spento, il browser chiuso -: le ripetute non hanno pausa, quindi si fermano all'ultima volta
   * che il telefono le ha viste, e si va al riepilogo (interruptedAt, per la frase). Con la scheda cambiata, lo stesso, e
   * senza le serie: si salvano i totali.
   */
  function resume(draft, steps, now, planChanged) {
    var s = draftOf(draft);
    s.interruptedAt = null;
    if (planChanged) {
      s.results = [];
      if (s.phase !== 'done') {
        s.phase = 'done';
        s.stoppedAt = Math.min(now, s.lastSeen || now);
      }
      s.undo = null;
      return s;
    }
    if (s.phase !== 'done' && now - s.lastSeen > STALE_MS) {
      stop(s, steps, s.lastSeen);
      s.undo = null;
      s.interruptedAt = s.lastSeen;
    }
    return s;
  }

  /** «1.000 m», o «2 km» per un riscaldamento o un defaticamento di almeno due chilometri; «3:00» a tempo. */
  function measureText(step, language) {
    if (step.distanceM > 0) {
      if (step.kind !== 'WORK' && step.kind !== 'RECOVERY' && step.distanceM >= 2000) {
        return new Intl.NumberFormat(language, { maximumFractionDigits: 2 }).format(step.distanceM / 1000) + ' km';
      }
      return new Intl.NumberFormat(language).format(step.distanceM) + ' m';
    }
    return step.durationS > 0 ? core.clockLabel(step.durationS * 1000).replace(/^0(\d:)/, '$1') : null;
  }

  /**
   * Whether the set in progress ends the whole recording at {@code now}: the last one, at its target, when it is an AMRAP's
   * window or the one block of a plan's running test (16/12, {@code endsAtDistance}); any other last set waits for STOP.
   */
  function endsTheRun(s, steps, endsAtDistance, now) {
    var step = steps[s.index];
    if (s.phase !== 'step' || !step || !isLast(s, steps)) {
      return false;
    }
    var closing = step.role === 'AMRAP' || (endsAtDistance === true && step.distanceM > 0);
    return closing && progress(s, step, now).reached;
  }

  /** Se la cifra dell'anello di una serie a metri e' in chilometri: come measureText. */
  function inKm(step) {
    return step.kind !== 'WORK' && step.kind !== 'RECOVERY' && step.distanceM >= 2000;
  }

  /** «4:21», un tempo corto senza lo zero davanti: «0:45», «12:10», «1:05:00». */
  function shortClock(ms) {
    return core.clockLabel(ms).replace(/^0(\d:)/, '$1');
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = { fresh: fresh, progress: progress, stepPace: stepPace, noteCounted: noteCounted, elapsedMs: elapsedMs, begin: begin, endStep: endStep,
      next: next, flowOn: flowOn, resultOf: resultOf, nextPlayable: nextPlayable, lap: lap, tapEmom: tapEmom,
      closeRound: closeRound, stop: stop, undoStop: undoStop, isLast: isLast, endsTheRun: endsTheRun,
      recoveryLeftMs: recoveryLeftMs,
      recoveryLeftM: recoveryLeftM, saveBody: saveBody, draftOf: draftOf, readDraft: readDraft, resume: resume,
      measureText: measureText, shortClock: shortClock, DRAFT_KEYS: DRAFT_KEYS, SAVE_KEYS: SAVE_KEYS,
      WARN_BEFORE_MS: WARN_BEFORE_MS, WARN_BEFORE_M: WARN_BEFORE_M };
    return;
  }

  // ---------------------------------------------------------------------------------------------------------------
  // La pagina
  // ---------------------------------------------------------------------------------------------------------------

  var doc = root.document;
  var page = doc.querySelector('[data-iv]');
  if (!page || !core) {
    return;
  }
  var DRAFT_STORE = 'myono.ripetute';
  var ARC = 628.32;
  var language = doc.documentElement.getAttribute('lang') || 'it';

  function el(selector) {
    return page.querySelector(selector);
  }
  function texts() {
    var found = {};
    Array.prototype.forEach.call(page.querySelectorAll('[data-iv-texts] [data-k]'), function (item) {
      found[item.getAttribute('data-k')] = item.textContent.trim();
    });
    return found;
  }
  var t = texts();
  function say(key, values) {
    var text = t[key] || '';
    (values || []).forEach(function (value, i) {
      text = text.split('{' + i + '}').join(value);
    });
    return text;
  }
  function decimals(value, digits) {
    return new Intl.NumberFormat(language, { minimumFractionDigits: digits, maximumFractionDigits: digits })
      .format(value);
  }
  function number(value) {
    var parsed = Number(value);
    return parsed > 0 ? parsed : null;
  }

  var steps = Array.prototype.map.call(page.querySelectorAll('[data-iv-steps] li'), function (item) {
    return { kind: item.getAttribute('data-kind'), block: number(item.getAttribute('data-block')),
      set: number(item.getAttribute('data-set')), sets: number(item.getAttribute('data-sets')),
      work: number(item.getAttribute('data-work')) || 0, distanceM: number(item.getAttribute('data-distance')),
      durationS: number(item.getAttribute('data-duration')), recoveryS: number(item.getAttribute('data-recovery')),
      recoveryM: number(item.getAttribute('data-recovery-m')), recoveryMode: item.getAttribute('data-recovery-mode'),
      target: item.textContent.trim() || null, name: item.getAttribute('data-name'),
      byTap: item.getAttribute('data-tap') === 'yes', role: item.getAttribute('data-role') || null };
  });
  // L'Hyrox (03/12): fra due serie senza recupero si va avanti da soli, e ogni passo ha il nome del suo blocco.
  var continuous = page.getAttribute('data-iv-flow') === 'continuous';
  // A plan's running test (16/12, Luca: «da lì rileva il tempo sui 5k»): its one block ends the recording at its distance.
  var endsAtDistance = page.getAttribute('data-iv-ends') === 'at-distance';
  var workCount = steps.filter(function (step) { return step.work > 0; }).length;
  var plan = { planId: page.getAttribute('data-plan-id'), planPrint: page.getAttribute('data-plan-print'),
    sport: page.getAttribute('data-sport') };
  var owner = page.getAttribute('data-draft-owner');
  var tab = Math.random().toString(36).slice(2);

  var ui = {
    kicker: el('[data-iv-kicker]'), phase: el('[data-iv-phase]'), phaseHow: el('[data-iv-phase-how]'),
    gps: el('[data-iv-gps]'), gpsLabel: el('[data-iv-gps-label]'),
    ring: el('[data-iv-ring]'), arc: el('[data-iv-arc]'), value: el('[data-iv-value]'), unit: el('[data-iv-unit]'),
    label: el('[data-iv-label]'), targetBox: el('[data-iv-target-box]'), target: el('[data-iv-target]'),
    targetLabel: el('[data-iv-target-label]'), paceBox: el('[data-iv-pace-box]'),
    targetUnit: el('[data-iv-target-unit]'), pace: el('[data-iv-pace]'),
    paceLabel: el('[data-iv-pace-label]'), paceNow: el('[data-iv-pace-now]'), recLast: el('[data-iv-rec-last]'), recNext: el('[data-iv-rec-next]'),
    noticeTitle: el('[data-iv-notice-title]'), noticeSub: el('[data-iv-notice-sub]'), note: el('[data-iv-note]'),
    main: el('[data-iv-main]'), mainText: el('[data-iv-main-text]'), stopTop: el('[data-iv-stop-top]'),
    summary: el('[data-iv-summary]'), rows: el('[data-iv-rows]'), total: el('[data-iv-total]'),
    error: el('[data-iv-error]'), signIn: el('[data-iv-signin]'), saveWithout: el('[data-iv-save-without]'),
    save: el('[data-iv-save]'), discard: el('[data-iv-discard]')
  };

  var s = fresh(owner, plan);
  // Le coordinate, solo qui e nel nucleo: l'ultimo punto contato, e i metri degli ultimi secondi per il passo.
  var track = { anchor: null, jumps: 0 };
  var recent = [];
  var readyFix = null;
  var lastGoodFix = 0;
  var lastAccuracy = core.JITTER_M;
  // L'ultimo punto buono, per la velocita' del telefono (core.stoppedNow): mai salvato.
  var lastFix = null;
  // La velocita' del telefono smussata (core.doppler), per il passo: se ne va con i punti.
  var smooth = null;
  var watchId = null;
  var gpsState = 'waiting';
  var gpsProblem = null;
  var passive = false;
  var otherTab = false;
  var screenWarning = false;
  var line = null;
  // La frase della ripresa (interrotte, scheda cambiata) anche nel riepilogo, che copre la riga della pagina.
  var summaryLine = null;
  var lineUntil = 0;
  var lastGesture = 0;
  // Dopo un cambio di fase che decide lo script (la serie chiusa al bersaglio) i comandi tacciono di piu': il tocco su FINE
  // a 990 metri cadeva sullo START comparso sotto il dito, e la ripetuta dopo partiva senza recupero (scan del lotto 2).
  var quietUntil = 0;
  var AUTO_QUIET_MS = 1500;
  var paceAt = 0;
  var shown = 0;
  // Il bip-bip dei cinque secondi e la riga «fatto» dell'ultima serie, una volta per serie.
  var warnedFor = -1;
  var lastDoneFor = -1;
  var keepScreenOn = core.screenKeeper(function () { screenWarning = true; render(); });
  // Il GPS (lotto 5, run.js gpsSource): quello del telefono anche a schermo spento; l'ultimo punto contato va nella copia.
  var gps = core.gpsSource(function (position, quiet) { onFix(position, quiet); }, function (error) { onGpsError(error); },
    function (seq) { s.phoneSeq = seq; });

  function storedDraft() {
    try {
      return root.localStorage.getItem(DRAFT_STORE);
    } catch (unavailable) {
      return null;
    }
  }
  /** La scheda verso cui questa scheda del browser ha gia' rimandato, per non rimandarci due volte. */
  function bounced() {
    try {
      return root.sessionStorage.getItem(DRAFT_STORE + '.rimando');
    } catch (unavailable) {
      return null;
    }
  }
  function bounce(planId) {
    try {
      if (planId) {
        root.sessionStorage.setItem(DRAFT_STORE + '.rimando', planId);
      } else {
        root.sessionStorage.removeItem(DRAFT_STORE + '.rimando');
      }
    } catch (unavailable) { /* senza, al piu' un rimando in piu' */ }
  }
  function forgetDraft() {
    try {
      root.localStorage.removeItem(DRAFT_STORE);
    } catch (unavailable) { /* niente da togliere */ }
  }
  function saveDraft() {
    if (passive || s.phase === 'ready') {
      return;
    }
    var current = readDraft(storedDraft() || '', owner, plan, steps.length, Date.now()).draft;
    if (core.takenOver(current, s)) {
      passive = true;
      otherTab = true;
      stopWatching();
      keepScreenOn(false);
      render();
      return;
    }
    s.tab = tab;
    s.lastSeen = Date.now();
    try {
      root.localStorage.setItem(DRAFT_STORE, JSON.stringify(draftOf(s)));
    } catch (unavailable) { /* le ripetute continuano, senza copia */ }
  }

  /** Una frase sotto i numeri, per un po'. */
  function note(text, forMs) {
    line = text || null;
    lineUntil = forMs ? Date.now() + forMs : Infinity;
  }

  // ---------- il suono ----------

  // Il suono del bersaglio e dei cinque secondi (mock 2b, 2c: «suono e vibrazione»). Si crea al primo START: un browser non
  // lascia suonare una pagina prima di un tocco.
  var audio = null;
  function unlockSound() {
    var Context = root.AudioContext || root.webkitAudioContext;
    if (!audio && Context) {
      try {
        audio = new Context();
      } catch (unavailable) {
        audio = null;
      }
    }
  }
  function beep(times) {
    if (!audio) {
      return;
    }
    for (var i = 0; i < times; i++) {
      var start = audio.currentTime + i * 0.22;
      var tone = audio.createOscillator();
      var gain = audio.createGain();
      tone.frequency.value = 880;
      gain.gain.setValueAtTime(0.25, start);
      gain.gain.exponentialRampToValueAtTime(0.001, start + 0.16);
      tone.connect(gain);
      gain.connect(audio.destination);
      tone.start(start);
      tone.stop(start + 0.17);
    }
  }
  function signal(times) {
    core.vibrate(times);
    beep(times);
  }

  // ---------- la copia sul telefono ----------

  // Le ripetute ferme da usare se il telefono non le segue piu' (la ripresa qui sotto, lotto 5), o null.
  var phoneCheck = null;

  (function resumeIfThereIsOne() {
    var stored = storedDraft();
    if (!stored) {
      return;
    }
    var now = Date.now();
    var read = readDraft(stored, owner, plan, steps.length, now);
    if (read.forget) {
      forgetDraft();
      return;
    }
    if (read.otherPlan) {
      // Le ripetute non salvate di un'altra scheda: si riapre quella, non le si sovrascrive. Una volta sola: se quella
      // scheda non si corre piu' dal vivo (tolta, cambiata di sport, svuotata) il server rimanda alla scheda, e tornando qui
      // si rimbalzava per 48 ore, senza poter salvare ne' correre (scan del lotto 2, sicurezza). Al secondo arrivo le
      // ripetute si riprendono qui con i soli totali, da salvare o eliminare.
      if (bounced() !== read.otherPlan) {
        bounce(read.otherPlan);
        root.location.replace(root.location.pathname + '?scheda=' + encodeURIComponent(read.otherPlan) +
          (/(?:^\?|&)da=home(?:&|$)/.test(root.location.search) ? '&da=home' : ''));
        passive = true;
        return;
      }
      read.planChanged = true;
    }
    bounce(null);
    if (core.anotherTabHasIt(read.draft, tab, now)) {
      passive = true;
      otherTab = true;
      return;
    }
    s = resume(read.draft, steps, now, read.planChanged);
    if (s.interruptedAt && read.draft.phoneGps && !read.planChanged) {
      // Il telefono forse le segue ancora (lotto 5): si riprendono come erano, e si fermano all'ultima volta viste solo se
      // l'app e' stata chiusa (phoneCheck, in fondo).
      phoneCheck = s;
      s = draftOf(read.draft);
      s.interruptedAt = null;
    }
    s.tab = tab;
    if (read.planChanged) {
      summaryLine = t.planChanged;
    } else if (s.interruptedAt) {
      var at = new Date(s.interruptedAt);
      summaryLine = say('interrupted', [(at.getHours() < 10 ? '0' : '') + at.getHours() + ':' +
        (at.getMinutes() < 10 ? '0' : '') + at.getMinutes()]);
    }
    note(summaryLine);
    warnedFor = s.phase === 'recovery' ? -1 : s.index;
    lastDoneFor = s.phase === 'step' && isLast(s, steps) && progress(s, steps[s.index], now).reached ? s.index : -1;
  })();

  // ---------- il GPS ----------

  function rules() {
    return core.RULES[s.sport] || core.RULES.RUNNING;
  }
  function moving() {
    return s.phase === 'step' || s.phase === 'between' || s.phase === 'recovery';
  }
  function onFix(position, quiet) {
    // L'istante del telefono, non dell'arrivo, e la sua velocita' per il passo: il nucleo (run.js, 13/10).
    var fix = core.fixOf(position, Date.now());
    if (fix.accuracy > 500) {
      gpsProblem = 'noGps.coarse';
      gpsState = 'none';
      render();
      return;
    }
    if (fix.accuracy <= rules().worstAccuracy) {
      lastGoodFix = fix.t;
      gpsProblem = null;
      lastAccuracy = fix.accuracy;
      lastFix = fix;
    }
    if (moving()) {
      smooth = core.doppler(smooth, fix, rules());
      var step = core.step(track, fix, rules());
      track = { anchor: step.anchor, jumps: step.jumps };
      if (step.add > 0) {
        s.meters += step.add;
        recent.push({ t: fix.t, meters: s.meters });
        noteCounted(s, fix.t);
        core.addToTrail(s, fix.t);
      }
      if (fix.accuracy <= rules().worstAccuracy) {
        gpsState = 'on';
      }
      // Una serie a metri finisce al punto che ci arriva, all'istante di quel punto: anche fra quelli ripresi dal
      // telefono dopo lo schermo spento (lotto 5), dove render() la chiuderebbe adesso, con i metri di tutto il buco.
      if (!passive && endsAtDistance && endsTheRun(s, steps, true, fix.t)) {
        // The running test ends at the fix that reaches its distance, at that fix's instant, like a set below.
        if (!quiet) {
          signal(3);
        }
        finish(fix.t);
        return;
      }
      if (s.phase === 'step' && !passive && !isLast(s, steps) && steps[s.index].distanceM > 0
          && progress(s, steps[s.index], fix.t).reached) {
        endStep(s, steps, fix.t);
        quietUntil = Date.now() + AUTO_QUIET_MS;
        if (!quiet) {
          signal(3);
        }
        shown = 0;
        saveDraft();
      }
    } else if (s.phase === 'ready') {
      gpsState = fix.accuracy <= rules().worstAccuracy ? 'ready' : 'waiting';
      readyFix = gpsState === 'ready' ? fix : readyFix;
    }
    if (!quiet) {
      render();
    }
  }
  function onGpsError(error) {
    if (error && error.code === 1) {
      gpsProblem = 'noGps.denied';
      gpsState = 'none';
      stopWatching();
    } else if (!lastGoodFix) {
      gpsProblem = 'noGps.missing';
      gpsState = 'none';
    }
    render();
  }
  /** Prima di START il GPS della pagina; da START quello del telefono quando l'app lo sa fare (gpsSource, lotto 5). */
  function startWatching() {
    if (watchId !== null || passive) {
      return;
    }
    var how = s.phase === 'ready' ? (gps.ready() ? 'page' : 'none') : gps.run(s.key, s.phoneSeq || 0);
    if (how === 'none') {
      gpsProblem = gps.off ? 'noGps.off' : 'noGps.unsupported';
      gpsState = 'none';
      return;
    }
    if (s.phase !== 'ready') {
      s.phoneGps = how === 'phone';
    }
    watchId = how;
  }
  /** forget: le ripetute sono finite, salvate o buttate, e il telefono butta i suoi punti. */
  function stopWatching(forget) {
    gps.stop(!!forget, forget ? s.key : null);
    watchId = null;
    track = { anchor: null, jumps: 0 };
    recent = [];
    smooth = null;
  }

  // ---------- i gesti ----------

  function gesture(action) {
    return function () {
      var now = Date.now();
      if (passive || now - lastGesture < core.GESTURE_QUIET_MS || now < quietUntil) {
        return;
      }
      lastGesture = now;
      action(now);
    };
  }

  /** Il comando grande: START da pronte e fra due serie, FINE su una serie, STOP sull'ultima. */
  function main(now) {
    if (s.phase === 'ready') {
      unlockSound();
      begin(s, now, core.newKey());
      if (readyFix && now - readyFix.t < 15000) {
        track = { anchor: readyFix, jumps: 0 };
        recent = [{ t: now, meters: 0 }];
      }
      readyFix = null;
      keepScreenOn(true);
      // Il GPS di «pronto» lascia il posto a quello delle ripetute: il telefono, quando l'app lo sa fare.
      gps.leave();
      watchId = null;
      startWatching();
      core.vibrate(2);
    } else if (s.phase === 'step') {
      var current = steps[s.index];
      // «Giro completato» nella finestra di un AMRAP (V273): un giro in piu', e la finestra continua fino allo scadere.
      if (current.role === 'AMRAP') {
        lap(s);
        signal(1);
        saveDraft();
        render();
        return;
      }
      // «Fatto» nel minuto di un EMOM: il lavoro finisce qui, e il minuto continua come riposo. Un secondo tocco chiude il
      // minuto prima.
      if (current.role === 'EMOM' && !(s.tapAt > s.stepStartMs)) {
        tapEmom(s, now);
        signal(1);
        saveDraft();
        render();
        return;
      }
      if (isLast(s, steps)) {
        finish(now);
        return;
      }
      endStep(s, steps, now);
      flowOn(s, steps, continuous);
      signal(3);
    } else if (s.phase === 'done') {
      openSummary();
      return;
    } else if (s.phase === 'recovery' || s.phase === 'between') {
      unlockSound();
      next(s, steps, now);
      warnedFor = -1;
      core.vibrate(2);
    }
    shown = 0;
    paceAt = 0;
    saveDraft();
    render();
  }

  function finish(now) {
    stop(s, steps, now);
    saveDraft();
    render();
    openSummary();
  }

  /**
   * La X del riepilogo: si torna alla serie dov'eri. Dopo un'interruzione o con la scheda cambiata non c'e' una serie a
   * cui tornare: il riepilogo si riapre, o si restava su una pagina senza comandi (scan del lotto 2).
   */
  function back() {
    if (undoStop(s)) {
      saveDraft();
      render();
    } else if (s.phase === 'done') {
      root.setTimeout(openSummary, 0);
    }
  }

  function discard() {
    forgetDraft();
    stopWatching(true);
    keepScreenOn(false);
    s.phase = 'ready';
    root.location.replace(page.getAttribute('data-leave-url'));
  }

  // ---------- il riepilogo e il salvataggio ----------

  function cell(row, text) {
    var td = doc.createElement('td');
    td.textContent = text;
    row.appendChild(td);
  }

  /** Le serie una per una (mock 2f): il riscaldamento, le ripetute col loro numero, il defaticamento. */
  function paintRows() {
    while (ui.rows.firstChild) {
      ui.rows.removeChild(ui.rows.firstChild);
    }
    steps.forEach(function (step, i) {
      var result = s.results[i];
      var row = doc.createElement('tr');
      var head = doc.createElement('th');
      head.scope = 'row';
      head.textContent = step.name ? step.name
        : (step.work > 0 ? String(step.work) : (t['row.' + step.kind] || step.kind));
      row.appendChild(head);
      cell(row, result ? shortClock(result.t * 1000) : '—');
      cell(row, result && result.m ? (core.paceLabel(result.m, result.t * 1000) || '—') : '—');
      cell(row, result && result.r !== null && result.r !== undefined ? shortClock(result.r * 1000) : '—');
      if (!result) {
        row.className = 'is-not-run';
      }
      ui.rows.appendChild(row);
    });
  }

  function openSummary() {
    busy(false);
    showError(null);
    paintRows();
    var total = elapsedMs(s, Date.now());
    var tooShort = total < core.SHORTEST_MOVING_MS;
    var sum = s.meters >= 20 ? say('total', [decimals(s.meters / 1000, 1) + ' km', shortClock(total)])
      : say('totalTime', [shortClock(total)]);
    ui.total.textContent = (summaryLine ? summaryLine + ' ' : '') + sum + ' ' + (tooShort ? t.tooShort : t.notSaved);
    ui.save.hidden = tooShort;
    if (typeof ui.summary.showModal === 'function' && !ui.summary.open) {
      ui.summary.showModal();
    }
  }

  function showError(key, offerWithout, offerSignIn) {
    ui.error.hidden = !key;
    ui.error.textContent = key ? (t[key] || '') : '';
    ui.saveWithout.hidden = !offerWithout;
    ui.signIn.hidden = !offerSignIn;
  }

  function busy(on) {
    ui.save.classList.toggle('is-saving', on);
    ui.save.disabled = on;
    ui.saveWithout.disabled = on;
  }

  /**
   * «Salva allenamento»: come la corsa. La copia si cancella solo quando il server risponde con la seduta salvata, e mai su
   * un rimando, che fetch seguirebbe fino alla pagina d'accesso (redirect 'manual').
   */
  function save(withoutDistance, retried) {
    var token = core.csrf();
    if (!token) {
      showError('error.session', false, true);
      return;
    }
    busy(true);
    var headers = { 'Content-Type': 'application/json', Accept: 'application/json' };
    headers[token.header] = token.token;
    root.fetch(page.getAttribute('data-save-url'), {
      method: 'POST', credentials: 'same-origin', cache: 'no-store', redirect: 'manual', headers: headers,
      signal: core.timeLimit(), body: JSON.stringify(saveBody(s, steps, Date.now(), withoutDistance))
    }).then(function (response) {
      if (response.type === 'opaqueredirect' || response.status === 401 || response.status === 403) {
        if (retried) {
          busy(false);
          showError('error.session', false, true);
          return null;
        }
        return core.refreshToken(page.getAttribute('data-token-url')).then(function (fresh) {
          if (fresh) {
            return save(withoutDistance, true);
          }
          busy(false);
          showError('error.session', false, true);
          return null;
        });
      }
      var refusals = { 422: ['error.implausible', true, false], 409: ['error.owner', false, true],
        429: ['error.limit', false, false], 400: ['error.invalid', false, false], 413: ['error.invalid', false, false] };
      if (refusals[response.status]) {
        busy(false);
        showError.apply(null, refusals[response.status]);
        return null;
      }
      if (!response.ok) {
        busy(false);
        showError('error.server');
        return null;
      }
      return response.json().then(function (json) {
        var to = core.savedRedirect(json);
        if (!to) {
          busy(false);
          showError('error.server');
          return;
        }
        forgetDraft();
        stopWatching(true);
        keepScreenOn(false);
        s.phase = 'ready';
        root.location.replace(to);
      });
    }).catch(function () {
      busy(false);
      showError('error.network');
    });
  }

  // ---------- disegnare ----------

  /** Il passo degli ultimi secondi (il nucleo: paceWindow), o «-:--». */
  function currentPace(now) {
    if (!moving() || core.stoppedNow(lastFix, rules(), now)) {
      return '-:--';
    }
    // La velocita' del telefono quando c'e' (13/10, «sballa rispetto al mio Garmin»), o la finestra dei punti.
    var mps = core.speedNow(smooth, now);
    if (mps !== null) {
      return (mps >= rules().still && core.paceOfSpeed(mps)) || '-:--';
    }
    var span = core.paceWindow(recent, now);
    return (span && core.paceLabel(span.meters, span.ms)) || '-:--';
  }
  function currentSpeed(now) {
    if (core.stoppedNow(lastFix, rules(), now)) {
      return 0;
    }
    var mps = core.speedNow(smooth, now);
    if (mps !== null) {
      return mps < rules().still ? 0 : mps;
    }
    var span = core.paceWindow(recent, now);
    return span ? span.meters / (span.ms / 1000) : 0;
  }

  /** La parte della seduta per le tre linguette: il riscaldamento, la sessione (lavoro e recuperi), il defaticamento. */
  function partOf(step) {
    return step.kind === 'WARMUP' || step.kind === 'COOLDOWN' ? step.kind : 'SESSION';
  }

  /**
   * L'occhiello, come nei mock: «Ripetute · Riscaldamento», «Ripetute · 2 di 4», «Ripetute · Finite», e nel recupero solo
   * «Recupero · dopo la 2» (mock 2c), che con «Ripetute ·» davanti a 360 punti andava su due righe.
   */
  function kicker(step) {
    // L'Hyrox (03/12): «Hyrox · 5 di 18», il blocco fra tutti, perché ogni blocco ha il suo nome grande sotto.
    if (continuous && s.phase !== 'ready' && s.phase !== 'done') {
      // I blocchi del giro di un AMRAP (V273) non si contano: si fanno dentro la finestra.
      var played = steps.filter(function (one) { return one.role !== 'ROUND'; });
      var at = steps.slice(0, s.index + 1).filter(function (one) { return one.role !== 'ROUND'; }).length;
      return (t.kicker || '') + ' · ' + say('state.WORK', [String(at), String(played.length)]);
    }
    if (s.phase === 'recovery' && step.work > 0) {
      return say('state.recovery', [String(step.work)]);
    }
    var state = s.phase === 'ready' ? t['state.ready'] : (s.phase === 'done' ? t['state.done']
      : (step.work > 0 ? say('state.WORK', [String(step.work), String(workCount)]) : t['state.' + step.kind]));
    return (t.kicker || '') + ' · ' + (state || '');
  }

  /** La parola di START per la serie dopo: «Start ripetuta 1», «Start · 3», «Start defaticamento». */
  function startWord(upcoming, fromRecovery) {
    if (!upcoming) {
      return t.start || '';
    }
    if (upcoming.work > 0) {
      return fromRecovery ? say('startNext', [String(upcoming.work)]) : say('startWork', [String(upcoming.work)]);
    }
    return upcoming.kind === 'COOLDOWN' ? (t.startCooldown || '') : (t.start || '');
  }

  /** «Ripetuta 2 fatta», «Riscaldamento fatto», «Defaticamento fatto», «Blocco fatto». */
  /** Il giro di un AMRAP, in una riga: «Rematore inverso 5 rip. · Piegamenti 8 rip. · Squat 12 rip.». */
  function roundText(index) {
    var parts = [];
    for (var j = index + 1; j < steps.length && steps[j].role === 'ROUND'; j++) {
      parts.push([steps[j].name, steps[j].target].filter(Boolean).join(' '));
    }
    return parts.length ? parts.join(' · ') : null;
  }

  function doneText(step) {
    return step.work > 0 ? say('done.WORK', [String(step.work)]) : (t['done.' + step.kind] || '');
  }

  function setMain(kind, text) {
    ui.main.setAttribute('data-iv-kind', kind);
    ui.main.classList.toggle('live-go', kind === 'go');
    ui.main.classList.toggle('live-flow', kind === 'flow');
    ui.main.classList.toggle('live-stop', kind === 'stop');
    ui.mainText.textContent = text;
  }

  /** L'anello di una serie: la cifra, l'unita' e la riga sotto, e quanto e' pieno. */
  function paintStepRing(step, now, finished) {
    var done = finished ? null : progress(s, step, now);
    var result = s.results[s.index];
    var ms = done ? done.ms : (result ? result.t * 1000 : 0);
    var meters = done ? done.meters : (result && result.m ? result.m : 0);
    var share = done ? done.share : 1;
    if (step.distanceM > 0) {
      // I metri di 10 in 10 mentre si corre (il nucleo: shownMeters), come la distanza della corsa.
      var since = recent.length ? now - recent[recent.length - 1].t : 0;
      shown = done && s.phase === 'step'
        ? core.shownMeters(meters, currentSpeed(now), since, Math.max(core.JITTER_M, lastAccuracy), shown)
        : Math.floor(meters / 10) * 10;
      ui.value.textContent = inKm(step) ? decimals(shown / 1000, 2) : new Intl.NumberFormat(language).format(shown);
      ui.unit.textContent = inKm(step) ? 'km' : 'm';
      var of = say('of', [measureText(step, language)]);
      ui.label.textContent = inKm(step) ? of + ' · ' + shortClock(ms) : of;
    } else {
      // A tempo la distanza va nella riga sotto la cifra, come nel mock 2d: «di 3:00 · 540 m».
      ui.value.textContent = shortClock(ms);
      ui.unit.textContent = '';
      var metres = new Intl.NumberFormat(language).format(Math.floor(meters / 10) * 10) + ' m';
      // Una finestra a tempo senza GPS (l'AMRAP del CrossFit, 04/12) dice solo il suo tempo: i metri non contano.
      ui.label.textContent = step.role === 'AMRAP' ? say('of', [measureText(step, language)]) + ' · '
          + say('laps', [String(s.laps || 0)])
        : step.role === 'EMOM' && s.tapAt > s.stepStartMs && s.phase === 'step'
          ? say('emomDone', [shortClock(s.tapAt - s.stepStartMs)])
        : step.durationS > 0 && step.byTap ? say('of', [measureText(step, language)])
        : step.durationS > 0 ? say('ofTime', [measureText(step, language), metres])
        : (step.byTap ? (t.time || '') : (t.time || '') + ' · ' + metres);
    }
    ui.arc.setAttribute('stroke-dashoffset', String(ARC * (1 - share)));
    paintTarget(step);
  }

  /**
   * Il passo obiettivo della serie, nella sua casella bianca (Luca, 12/10): «4:50 /km». Un passo scritto con «/km» perde il
   * suffisso, che la casella ha gia'; una zona («Z2») si scrive com'e', senza «/km». Senza obiettivo la casella non c'e'.
   */
  function paintTarget(step) {
    var target = (step.target || '').replace(/\s*\/\s*km\s*$/i, '').trim();
    ui.targetBox.hidden = !target;
    // Una stazione dell'Hyrox (03/12): «Da fare», e niente passo corrente, che sulla slitta non vuol dire niente.
    if (!ui.targetLabel.hasAttribute('data-pace-label')) {
      ui.targetLabel.setAttribute('data-pace-label', ui.targetLabel.textContent);
    }
    ui.targetLabel.textContent = step.byTap ? ui.targetLabel.getAttribute('data-station-label')
      : ui.targetLabel.getAttribute('data-pace-label');
    ui.paceBox.hidden = !!step.byTap;
    ui.target.textContent = target;
    ui.targetUnit.hidden = !/^\d{1,2}:\d{2}$/.test(target);
  }

  function render() {
    var now = Date.now();
    var step = steps[Math.min(s.index, steps.length - 1)];
    var upcoming = steps[s.index + 1] || null;
    page.setAttribute('data-iv-state', s.phase);
    page.setAttribute('data-iv-step-kind', step.kind);
    ui.kicker.textContent = kicker(step);
    // La parte in corso, grande: la serie, o il recupero (Luca, 12/10, «scritto grosso che sezione è»).
    ui.phase.textContent = s.phase === 'recovery' ? (t['state.RECOVERY'] || '')
      : (step.name ? step.name
        : (step.work > 0 ? say('phase.WORK', [String(step.work), String(workCount)]) : (t['state.' + step.kind] || '')));
    // E come si recupera, sotto, quando la scheda lo dice (V165): nel recupero dopo una serie e in un blocco di recupero.
    var how = (s.phase === 'recovery' || (s.phase === 'step' && step.kind === 'RECOVERY')) && step.recoveryMode
      ? t['how.' + step.recoveryMode] : null;
    // Il giro di un AMRAP (V273), sotto il nome della finestra: i blocchi che si ripetono, con quello che chiedono.
    var round = s.phase === 'step' && step.role === 'AMRAP' ? roundText(s.index) : null;
    ui.phaseHow.hidden = !(how || round);
    ui.phaseHow.textContent = round || how || '';
    ui.phaseHow.classList.toggle('is-round', !!round);

    // Il bersaglio: una serie che non e' l'ultima finisce da sola; l'ultima lo dice, e aspetta STOP - tranne l'AMRAP e il
    // test di corsa di un piano, che chiudono la registrazione.
    if (s.phase === 'step' && !passive && progress(s, step, now).reached) {
      if (step.role === 'AMRAP') {
        // Allo scadere della finestra (V273, «tempo scaduto»): i giri restano detti per qualche secondo.
        note(say('timeUp', [String(s.laps || 0)]), 8000);
      }
      if (endsTheRun(s, steps, endsAtDistance, now)) {
        signal(3);
        finish(now);
        return;
      }
      if (!isLast(s, steps)) {
        endStep(s, steps, now);
        flowOn(s, steps, continuous);
        quietUntil = now + AUTO_QUIET_MS;
        signal(3);
        shown = 0;
        saveDraft();
        step = steps[s.index];
        page.setAttribute('data-iv-state', s.phase);
      } else if (lastDoneFor !== s.index) {
        lastDoneFor = s.index;
        signal(3);
        note(say('lastDone', [doneText(step)]), 30000);
      }
    }

    Array.prototype.forEach.call(page.querySelectorAll('[data-iv-tab]'), function (item) {
      item.classList.toggle('is-current', s.phase !== 'ready' && item.getAttribute('data-iv-tab') === partOf(step));
    });
    Array.prototype.forEach.call(page.querySelectorAll('[data-iv-dot]'), function (dot) {
      var n = Number(dot.getAttribute('data-iv-dot'));
      var current = step.work === n && (s.phase === 'step' || s.phase === 'recovery');
      var done = steps.some(function (one, i) { return one.work === n && s.results[i]; });
      dot.classList.toggle('is-current', current);
      dot.classList.toggle('is-done', done && !current);
    });

    var paceText;
    if (s.phase === 'recovery') {
      // Il recupero (mock 2c): l'anello arancione che si svuota, la ripetuta appena fatta e la prossima. A distanza
      // (V179) si svuota con i metri, e la cifra e' quanti ne mancano.
      var byMetres = !(step.recoveryS > 0) && step.recoveryM > 0;
      var left = byMetres ? recoveryLeftM(s, step) : recoveryLeftMs(s, step, now);
      if (byMetres) {
        ui.value.textContent = (left >= 0 ? '' : '+') + String(Math.round(Math.abs(left)));
        ui.unit.textContent = 'm';
        ui.label.textContent = say('recoveryOf', [step.recoveryM + ' m']);
        ui.arc.setAttribute('stroke-dashoffset', String(ARC * (1 - Math.max(0, left) / step.recoveryM)));
      } else {
        ui.value.textContent = left >= 0 ? shortClock(left + 999) : '+' + shortClock(-left);
        ui.unit.textContent = '';
        ui.label.textContent = say('recoveryOf', [shortClock(step.recoveryS * 1000)]);
        ui.arc.setAttribute('stroke-dashoffset', String(ARC * (1 - Math.max(0, left) / (step.recoveryS * 1000))));
      }
      var result = s.results[s.index];
      ui.recLast.textContent = !result ? '' : (step.work > 0 && step.distanceM > 0
        ? say('recLast', [String(step.work), measureText(step, language), shortClock(result.t * 1000)])
        : (step.work > 0 ? say('recLastTime', [String(step.work), shortClock(result.t * 1000)])
          : (t['state.' + step.kind] || '') + ' · ' + shortClock(result.t * 1000)));
      ui.recNext.textContent = !upcoming ? '' : (upcoming.work > 0
        ? say('recNext', [String(upcoming.work), String(workCount)])
        : (upcoming.kind === 'COOLDOWN' ? t.recNextCooldown : t.recNextBlock) || '');
      if (left <= (byMetres ? WARN_BEFORE_M : WARN_BEFORE_MS) && left > 0 && warnedFor !== s.index) {
        warnedFor = s.index;
        signal(2);
      }
      setMain('go', startWord(upcoming, true));
      paceText = currentPace(now);
    } else if (s.phase === 'between') {
      // Fra due serie senza recupero (mock 2a): l'anello pieno della serie fatta, la carta «fatto», START per la dopo.
      paintStepRing(step, now, true);
      ui.noticeTitle.textContent = doneText(step);
      ui.noticeSub.textContent = !upcoming ? '' : (upcoming.work > 0 ? say('ready.WORK', [String(upcoming.work)])
        : (upcoming.kind === 'COOLDOWN' ? t['ready.COOLDOWN'] : t['ready.other']) || '');
      setMain('go', startWord(upcoming, false));
      paceText = currentPace(now);
    } else if (s.phase === 'step') {
      paintStepRing(step, now, false);
      if (step.role === 'AMRAP') {
        setMain('flow', t.lap || '');
      } else if (step.role === 'EMOM' && !(s.tapAt > s.stepStartMs)) {
        setMain('flow', t.emomTap || '');
      } else if (isLast(s, steps)) {
        setMain('stop', t.stop || '');
      } else {
        // Nell'Hyrox «Fine blocco», anche sul lavoro: non sono ripetute, sono la corsa e le stazioni.
        setMain('flow', (continuous && step.kind === 'WORK' ? t['end.other'] : t['end.' + step.kind]) || t['end.other'] || '');
      }
      paceText = currentPace(now);
    } else if (s.phase === 'done') {
      paintStepRing(step, now, true);
      setMain('stop', t.stop || '');
      paceText = '-:--';
    } else {
      // Pronte: la prima serie a zero, e START.
      s.stepStartMs = now;
      s.stepStartM = 0;
      paintStepRing(step, now, false);
      setMain('go', step.work > 0 ? say('startWork', [String(step.work)]) : (t.start || ''));
      paceText = '-:--';
    }
    if (s.phase !== 'step' || now - paceAt >= core.PACE_EVERY_MS) {
      paceAt = s.phase === 'step' ? now : 0;
      // Nella serie, grande il suo passo e piccolo quello di adesso (04/12): il passo istantaneo col telefono in mano balla.
      var setPace = s.phase === 'step' && !step.byTap ? stepPace(s, recent[recent.length - 1], now) : null;
      ui.pace.textContent = setPace || paceText;
      ui.paceLabel.textContent = (setPace ? (step.kind === 'WORK' ? t.stepPace : t.partPace) : t.pace) || '';
      ui.paceNow.hidden = !setPace;
      ui.paceNow.textContent = setPace ? say('paceNow', [paceText]) : '';
    }

    var gpsShown = gpsState;
    if (moving() && gpsState !== 'none' && lastGoodFix && now - lastGoodFix > 30000) {
      gpsShown = 'lost';
    }
    ui.gps.setAttribute('data-gps', gpsShown);
    ui.gpsLabel.textContent = t['gps.' + gpsShown] || '';
    var gpsLine = gpsProblem ? (t['iv.' + gpsProblem] || t[gpsProblem]) : (gpsShown === 'lost' ? t['noGps.lost'] : null);
    var shownLine = (otherTab ? t.otherTab : null) || (now < lineUntil ? line : null) || gpsLine ||
      (screenWarning ? t['screen.off'] : null);
    ui.note.hidden = !shownLine;
    ui.note.textContent = shownLine || '';
    ui.main.disabled = passive;
    ui.stopTop.disabled = passive;
    ui.value.parentNode.classList.toggle('is-long', ui.value.textContent.length > 5);
  }

  // ---------- gli ascolti ----------

  ui.main.addEventListener('click', gesture(main));
  ui.stopTop.addEventListener('click', gesture(finish));
  el('[data-iv-back]').addEventListener('click', function () { ui.summary.close(); });
  ui.summary.addEventListener('close', back);
  ui.save.addEventListener('click', function () { save(false, false); });
  ui.saveWithout.addEventListener('click', function () { save(true, false); });
  ui.discard.addEventListener('submit', function (event) {
    event.preventDefault();
    discard();
  });
  Array.prototype.forEach.call(page.querySelectorAll('[data-iv-tips-close]'), function (close) {
    close.hidden = false;
    close.addEventListener('click', function () {
      close.closest('[data-iv-tips]').hidden = true;
    });
  });

  root.setInterval(function () {
    if (moving() || s.phase === 'ready') {
      render();
    }
  }, 250);
  root.setInterval(function () {
    if (s.phase !== 'ready') {
      saveDraft();
    }
  }, core.DRAFT_EVERY_MS);
  root.setInterval(function () {
    if (otherTab && !core.anotherTabHasIt(readDraft(storedDraft() || '', owner, plan, steps.length, Date.now()).draft,
        tab, Date.now())) {
      root.location.reload();
    }
  }, 2000);
  root.setInterval(function () {
    if (s.phase !== 'ready' && Date.now() - s.startedAt < core.KEEP_ALIVE_MS) {
      core.refreshToken(page.getAttribute('data-token-url'));
    }
  }, 10 * 60 * 1000);

  doc.addEventListener('visibilitychange', function () {
    if (doc.visibilityState === 'visible' && moving()) {
      keepScreenOn(true);
      // I punti del telefono arrivati mentre la pagina era dietro: tutti, subito (lotto 5).
      gps.pull();
      render();
    }
    if (doc.visibilityState === 'hidden') {
      saveDraft();
    }
  });
  root.addEventListener('pagehide', function () {
    if (!passive && s.phase !== 'ready') {
      s.tab = null;
      s.lastSeen = Date.now();
      try {
        root.localStorage.setItem(DRAFT_STORE, JSON.stringify(draftOf(s)));
      } catch (unavailable) { /* niente */ }
    }
    // Il GPS del telefono continua (lotto 5): la pagina che riapre riprende i suoi punti. Quello della pagina si ferma.
    gps.leave();
    watchId = null;
    track = { anchor: null, jumps: 0 };
    recent = [];
    smooth = null;
    keepScreenOn(false);
  });
  root.addEventListener('pageshow', function (event) {
    if (event.persisted) {
      root.location.reload();
    }
  });

  if (moving()) {
    keepScreenOn(true);
  }
  if (phoneCheck) {
    gps.following(s.key, function (following) {
      if (!following) {
        // L'app era stata chiusa, e il telefono non le ha seguite: ferme all'ultima volta viste, come prima del lotto 5.
        s = phoneCheck;
        s.tab = tab;
        var at = new Date(s.interruptedAt);
        summaryLine = say('interrupted', [(at.getHours() < 10 ? '0' : '') + at.getHours() + ':' +
          (at.getMinutes() < 10 ? '0' : '') + at.getMinutes()]);
        note(summaryLine);
        keepScreenOn(false);
        saveDraft();
        phoneCheck = null;
        render();
        openSummary();
        return;
      }
      phoneCheck = null;
      startWatching();
      render();
    });
  } else if (!passive && s.phase !== 'done') {
    startWatching();
  }
  render();
  if (s.phase === 'done' && !passive) {
    openSummary();
  }
})(typeof window !== 'undefined' ? window : globalThis);
