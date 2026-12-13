import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { readFileSync } from 'node:fs';
const require = createRequire(import.meta.url);
const run = require('../../src/main/resources/static/js/run.js');

/*
 * La corsa dal vivo (lotto 1 dei moduli in esecuzione, 10/10): le funzioni pure di run.js. La prima regola - la
 * posizione non lascia il telefono - e' provata qui sulle due uscite che ha: la copia nella memoria del browser e il
 * corpo del salvataggio.
 */

const VERONA = { lat: 45.4384, lon: 10.9916 };
/** Un punto a `meters` metri a nord di Verona, al tempo t, con la precisione data. */
function north(meters, t, accuracy = 5) {
  return { lat: VERONA.lat + meters / 111195, lon: VERONA.lon, accuracy, t };
}

test('the distance between two points is the great circle, to the metre', () => {
  assert.equal(Math.round(run.metersBetween(VERONA, north(1000, 0))), 1000);
  assert.equal(run.metersBetween(VERONA, VERONA), 0);
});

test('a fix worse than 50 metres is dropped, as OpenTracks and Apple do, in every sport', () => {
  const start = { anchor: north(0, 0), jumps: 0 };
  for (const sport of ['RUNNING', 'TRAIL', 'CYCLING']) {
    assert.equal(run.step(start, north(80, 10000, 60), run.RULES[sport]).add, 0, sport + ': 60 m is not a position');
    assert.equal(run.step(start, north(80, 10000, 45), run.RULES[sport]).add > 0, true,
      sport + ': 45 m in a city street is still a position');
  }
});

test('the first good fix anchors, and the jitter of standing still is not distance', () => {
  const first = run.step({ anchor: null, jumps: 0 }, north(0, 0), run.RULES.RUNNING);
  assert.equal(first.add, 0);
  assert.deepEqual(first.anchor, north(0, 0));
  const shaking = run.step({ anchor: first.anchor, jumps: 0 }, north(6, 3000), run.RULES.RUNNING);
  assert.equal(shaking.add, 0);
  assert.deepEqual(shaking.anchor, first.anchor, 'small steps add up from the same anchor');
  const moved = run.step({ anchor: first.anchor, jumps: 0 }, north(30, 9000), run.RULES.RUNNING);
  assert.equal(Math.round(moved.add), 30);
});

test('a jump faster than any athlete is dropped, and three in a row move the anchor', () => {
  let track = { anchor: north(0, 0), jumps: 0 };
  for (let i = 1; i <= 2; i++) {
    const next = run.step(track, north(5000, i * 1000), run.RULES.RUNNING);
    assert.equal(next.add, 0);
    assert.deepEqual(next.anchor, north(0, 0));
    track = { anchor: next.anchor, jumps: next.jumps };
  }
  const third = run.step(track, north(5000, 3000), run.RULES.RUNNING);
  assert.equal(third.add, 0);
  assert.deepEqual(third.anchor, north(5000, 3000), 'the anchor was the wrong one');
});

test('after a gap the stretch counts as a straight line when it is possible, and says how long it was', () => {
  const track = { anchor: north(0, 0), jumps: 0 };
  const plausible = run.step(track, north(600, 180000), run.RULES.RUNNING);
  assert.equal(Math.round(plausible.add), 600);
  assert.equal(plausible.gapMs, 180000);
  const impossible = run.step(track, north(20000, 120000), run.RULES.RUNNING);
  assert.equal(impossible.add, 0);
  assert.deepEqual(impossible.anchor, north(20000, 120000));
});

test('the clock counts moving time from instants, never from ticks', () => {
  const paused = { phase: 'paused', movingMs: 120000, segmentStart: null };
  assert.equal(run.movingMs(paused, 999999999), 120000);
  const running = { phase: 'running', movingMs: 120000, segmentStart: 1000 };
  assert.equal(run.movingMs(running, 61000), 180000);
  assert.equal(run.clockLabel(180000), '03:00');
  assert.equal(run.clockLabel(3725000), '1:02:05');
});

test('a pace is minutes and seconds per kilometre, and there is none without distance', () => {
  assert.equal(run.paceLabel(1000, 301000), '5:01');
  assert.equal(run.paceLabel(10, 60000), null);
  assert.equal(run.paceLabel(100, 400000), null, 'past an hour a kilometre is not a pace');
  assert.equal(Math.round(run.kmPerHour(10000, 1500000) * 10) / 10, 24);
});

test('the ring fills towards the target, or every kilometre', () => {
  assert.equal(run.ringShare({ targetM: 8000, targetS: 0, meters: 4000, movingMs: 0, phase: 'paused' }, 0), 0.5);
  assert.equal(run.ringShare({ targetM: 0, targetS: 600, meters: 0, movingMs: 300000, phase: 'paused' }, 0), 0.5);
  assert.equal(run.ringShare({ targetM: 0, targetS: 0, meters: 2250, movingMs: 0, phase: 'paused' }, 0), 0.25);
  assert.equal(run.targetReached({ targetM: 8000, targetS: 0, meters: 8010, movingMs: 0, phase: 'paused' }, 0), true);
});

test('the copy on the phone holds numbers only: a position put on the run never reaches it', () => {
  const draft = run.draftOf({ v: 1, owner: 'o', key: 'k', sport: 'RUNNING', phase: 'running', startedAt: 1,
    meters: 10, lat: 45.4, lon: 10.9, anchor: VERONA, coords: { latitude: 1 } });
  assert.deepEqual(Object.keys(draft).filter(key => !run.DRAFT_KEYS.includes(key)), []);
  assert.equal(JSON.stringify(draft).includes('45.4'), false);
});

test('a copy of another athlete, an old one or a broken one is forgotten, not resumed', () => {
  const now = 10 * 3600 * 1000;
  const good = JSON.stringify({ v: 1, owner: 'mine', key: 'k', sport: 'RUNNING', phase: 'paused', startedAt: now - 1000,
    movingMs: 500, pauses: 1, meters: 10, lastSeen: now - 900 });
  assert.equal(run.readDraft(good, 'mine', now).forget, false);
  assert.equal(run.readDraft(good, 'mine', now).draft.meters, 10);
  assert.equal(run.readDraft(good, 'someone-else', now).forget, true);
  assert.equal(run.readDraft(good, 'mine', now + run.DRAFT_LIFE_MS).forget, true);
  assert.equal(run.readDraft('{not json', 'mine', now).forget, true);
  assert.equal(run.readDraft(JSON.stringify({ v: 1, owner: 'mine', sport: 'SWIMMING' }), 'mine', now).forget, true);
  // Un passo rotto si toglie, la corsa resta (13/12).
  const broken = run.readDraft(JSON.stringify({ ...JSON.parse(good), trail: [[0, 'x']], trailStep: 2 }), 'mine', now);
  assert.equal(broken.forget, false);
  assert.equal(broken.draft.trail, undefined);
  assert.equal(broken.draft.trailStep, undefined);
  const kept = run.readDraft(JSON.stringify({ ...JSON.parse(good), trail: [[0, 0], [5, 12]], trailStep: 5 }), 'mine', now);
  assert.deepEqual(kept.draft.trail, [[0, 0], [5, 12]]);
});

/*
 * Una registrazione in corso resta in corso (Luca, 15/11: «Il tempo non si deve fermare dopo un minuto, utente deve poter
 * lasciare allenamento in corso anche cambiando app o schermata»). Fino ad allora una corsa «in corso» che il telefono non
 * toccava da piu' di un minuto ripartiva in pausa dall'ultima volta vista; questa prova diceva quello, e ora dice il
 * contrario: dopo ore senza la sua pagina e' ancora in corso, e il tempo e' cresciuto.
 */
test('a run left "running" is still running hours later, and its time has grown', () => {
  const draft = { v: 1, owner: 'o', key: 'k', sport: 'RUNNING', phase: 'running', startedAt: 1, movingMs: 1000,
    segmentStart: 1000, pauses: 0, meters: 3000, lastSeen: 1800000 };
  const now = 1800000 + 2 * 3600000;
  const later = run.unsavedRun(JSON.stringify(draft), 'o', now).draft;
  assert.equal(run.unsavedRun(JSON.stringify(draft), 'o', now).state, 'running');
  assert.equal(later.phase, 'running');
  assert.equal(run.movingMs(later, now), now, 'two and a half hours: every minute since START');
  assert.equal(later.pauses, 0, 'and no pause the athlete did not press');
  assert.equal(later.segmentStart, 1000);
  assert.equal(run.resume, undefined, 'nothing rewrites the copy on the way back any more');
  const paused = run.unsavedRun(JSON.stringify({ ...draft, phase: 'paused', movingMs: 600000,
    segmentStart: null, pausedAt: 600000 }), 'o', now).draft;
  assert.equal(paused.phase, 'paused', 'a pause the athlete pressed stays a pause');
  assert.equal(run.movingMs(paused, now), 600000);
});

test('STOP ends the run at the moment of the pause, also for a run reopened the next day', () => {
  const paused = { v: 1, owner: 'o', key: 'k', sport: 'RUNNING', phase: 'paused', startedAt: 0, movingMs: 1800000,
    segmentStart: null, pausedAt: 1800000, pauses: 1, meters: 3000, lastSeen: 1800000 };
  const nextDay = run.unsavedRun(JSON.stringify({ ...paused, startedAt: 1 }), 'o', 1800000 + 20 * 3600000).draft;
  assert.equal(nextDay.pausedAt, 1800000);
  assert.equal(run.endOf(nextDay, 1800000 + 20 * 3600000), 1800000, 'the pause, not twenty hours later');
  assert.equal(run.endOf({ phase: 'paused', pausedAt: 600000 }, 660000), 600000);
  assert.equal(run.endOf({ phase: 'paused', pausedAt: null }, 660000), 660000);
  assert.equal(run.endOf({ phase: 'running' }, 5000), 5000);
  assert.equal(run.DRAFT_KEYS.includes('pausedAt'), true, 'the pause survives a reload');
});

test('a page reloaded is not another tab, and a paused tab is still a live one', () => {
  const now = 5000000;
  const left = { tab: null, phase: 'running', lastSeen: now - 1000 };
  assert.equal(run.anotherTabHasIt(left, 'new-tab', now), false, 'the page that left wrote no tab');
  const paused = { tab: 'first', phase: 'paused', lastSeen: now - 3000 };
  assert.equal(run.anotherTabHasIt(paused, 'second', now), true);
  assert.equal(run.anotherTabHasIt(paused, 'first', now), false);
  assert.equal(run.anotherTabHasIt({ ...paused, lastSeen: now - run.OTHER_TAB_FRESH_MS }, 'second', now), false);
  assert.equal(run.anotherTabHasIt(null, 'second', now), false);
});

test('a tab that finds the copy written by another tab after its own last write gives it up', () => {
  const mine = { tab: 'first', lastSeen: 1000 };
  assert.equal(run.takenOver({ tab: 'second', lastSeen: 2000 }, mine), true);
  assert.equal(run.takenOver({ tab: 'second', lastSeen: 1000 }, mine), false, 'the copy it resumed from');
  assert.equal(run.takenOver({ tab: 'first', lastSeen: 2000 }, mine), false);
  assert.equal(run.takenOver({ tab: null, lastSeen: 2000 }, mine), false);
  assert.equal(run.takenOver(null, mine), false);
});

test('the ring says how much of the target is done, from the run and not from the page', () => {
  const towards8 = { targetM: 8000, targetS: 0, meters: 6428, movingMs: 0, phase: 'paused' };
  assert.equal(run.targetText(towards8, 'it'), '8 km');
  assert.equal(run.doneText(towards8, 0, 'it'), '6,42');
  assert.equal(run.targetText({ ...towards8, targetM: 8500 }, 'it'), '8,5 km');
  const towards45 = { targetM: 0, targetS: 2700, meters: 0, movingMs: 1950000, phase: 'paused' };
  assert.equal(run.targetText(towards45, 'it'), '45 min');
  assert.equal(run.doneText(towards45, 0, 'it'), '32');
  assert.equal(run.targetText({ targetM: 0, targetS: 0 }, 'it'), null);
  assert.equal(run.doneText({ targetM: 0, targetS: 0, meters: 10 }, 0, 'it'), null);
});

test('the save carries the server\'s keys only, whole numbers, and no distance without GPS', () => {
  const finished = { key: 'k', sport: 'TRAIL', startedAt: 1000.4, stoppedAt: 3601000.6, movingMs: 3000400,
    pauses: 2, meters: 8021.6, owner: 'impronta', lat: 45, anchor: VERONA };
  const body = run.saveBody(finished, 3605000, false);
  assert.deepEqual(Object.keys(body), run.SAVE_KEYS);
  assert.deepEqual(body, { key: 'k', sport: 'TRAIL', startedAt: 1000, stoppedAt: 3601001, movingSeconds: 3000,
    distanceMeters: 8022, pauses: 2, sentAt: 3605000, owner: 'impronta', distanceTyped: false, trailSeconds: null,
    trailMeters: null });
  assert.equal(run.saveBody({ ...finished, movingMs: 3000900 }, 0, false).movingSeconds, 3000,
    'the server truncates the duration: rounded up, the moving time could pass it');
  assert.equal(run.saveBody({ ...finished, meters: 0 }, 0, false).distanceMeters, null);
  assert.equal(run.saveBody(finished, 0, true).distanceMeters, null);
});

/*
 * Il passo (13/12): secondi e metri, mai una posizione. Un punto ogni cinque secondi, al piu' TRAIL_MOST: oltre, uno ogni due
 * e il passo raddoppia. Va con i soli metri del GPS: con i km scritti o senza distanza non parte.
 */
test('the trail keeps seconds and metres, one point a step, and halves past its most', () => {
  const t = { startedAt: 0, meters: 0 };
  for (let s = 0; s <= 60; s++) {
    t.meters = s * 3.2;
    run.addToTrail(t, s * 1000);
  }
  assert.deepEqual(t.trail.map((p) => p[0]), [0, 5, 10, 15, 20, 25, 30, 35, 40, 45, 50, 55, 60]);
  assert.deepEqual(t.trail[1], [5, 16]);
  assert.ok(t.trail.every((p) => p.length === 2 && Number.isInteger(p[0]) && Number.isInteger(p[1])), 'numbers only');
  const long = { startedAt: 0, meters: 0 };
  for (let s = 0; s <= (run.TRAIL_MOST + 1) * 5; s += 5) {
    long.meters = s * 3;
    run.addToTrail(long, s * 1000);
  }
  assert.ok(long.trail.length <= run.TRAIL_MOST, 'never past its most');
  assert.equal(long.trailStep, 10, 'and the step doubles');
  run.addToTrail(long, (long.trail[long.trail.length - 1][0] + 5) * 1000);
  assert.ok(long.trail.length <= run.TRAIL_MOST);
});

test('a run closed at its last sight keeps the trail up to there', () => {
  const long = { key: 'k', sport: 'RUNNING', phase: 'paused', startedAt: 0, stoppedAt: 9000000, movingMs: 5000000,
    pauses: 0, meters: 20000, wholeAt: 1800000, wholeMovingMs: 1700000, wholeMeters: 5000, wholePauses: 0,
    trail: [[0, 0], [600, 1500], [1800, 5000], [3000, 9000]] };
  const closed = run.closedWhole(long, { movingS: 3600, elapsedS: 7200 });
  assert.deepEqual(closed.run.trail, [[0, 0], [600, 1500], [1800, 5000]]);
  assert.equal(long.trail.length, 4, 'the run itself is left as it was');
});

test('the save carries the trail only with the GPS metres', () => {
  const finished = { key: 'k', sport: 'RUNNING', startedAt: 0, stoppedAt: 60000, movingMs: 60000, pauses: 0,
    meters: 200.4, owner: 'o', trail: [[0, 0], [5, 17], [10, 34], [60, 205]] };
  const body = run.saveBody(finished, 61000, false);
  assert.deepEqual(body.trailSeconds, [0, 5, 10, 60]);
  assert.deepEqual(body.trailMeters, [0, 17, 34, 200], 'never past the distance it saves');
  assert.equal(run.saveBody(finished, 0, true).trailSeconds, null, 'without distance, no trail');
  assert.equal(run.saveBody({ ...finished, trail: [[0, 0]] }, 0, false).trailSeconds, null, 'one point is no pace');
  assert.equal(run.saveBody({ ...finished, trail: [[0, 'x']] }, 0, false).trailSeconds, null, 'a broken trail stays home');
});

test('only a session of ours counts as saved', () => {
  assert.equal(run.savedRedirect({ redirect: '/sessions/0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b' }),
    '/sessions/0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b');
  assert.equal(run.savedRedirect({ redirect: 'https://elsewhere.example/sessions/x' }), null);
  assert.equal(run.savedRedirect({ redirect: '/login' }), null);
  assert.equal(run.savedRedirect(null), null);
});

/*
 * La riga della corsa non salvata (lotto 1b, 10/10): in cima a «Che allenamento fai?» e sulla home. Dice lo stato che la
 * corsa avra' riaprendola, e il tempo di adesso, fermo. Senza impronta non legge e non cancella niente: una home resa
 * senza l'attributo avrebbe cancellato la corsa.
 */
test('the unsaved run says the state it will have when reopened, and its time now', () => {
  const now = 10 * 3600 * 1000;
  const base = { v: 1, owner: 'mine', key: 'k', sport: 'TRAIL', startedAt: now - 1800000, movingMs: 600000,
    segmentStart: null, pauses: 1, meters: 5200 };
  const running = JSON.stringify({ ...base, phase: 'running', segmentStart: now - 120000, lastSeen: now - 3000 });
  assert.equal(run.unsavedRun(running, 'mine', now).state, 'running');
  assert.equal(run.unsavedRun(running, 'mine', now).movingMs, 720000, 'the open stretch counts');
  // Lasciata in corso e non vista da un'ora (15/11): e' ancora in corso, e il tempo e' cresciuto. Era «in pausa».
  const left = JSON.stringify({ ...base, phase: 'running', segmentStart: now - 3600000, lastSeen: now - 3590000 });
  assert.equal(run.unsavedRun(left, 'mine', now).state, 'running', 'left running and not seen for an hour: running');
  assert.equal(run.unsavedRun(left, 'mine', now).movingMs, 600000 + 3600000, 'and the hour is in its time');
  assert.equal(run.unsavedRun(JSON.stringify({ ...base, phase: 'paused', lastSeen: now - 5000 }), 'mine', now).state,
    'paused');
  assert.equal(run.unsavedRun(JSON.stringify({ ...base, phase: 'done', lastSeen: now - 5000 }), 'mine', now).state,
    'done');
});

test('without an owner the row reads nothing and forgets nothing; another athlete\'s copy is not shown', () => {
  const now = 10 * 3600 * 1000;
  const copy = JSON.stringify({ v: 1, owner: 'mine', key: 'k', sport: 'RUNNING', phase: 'paused', startedAt: now - 1000,
    movingMs: 500, pauses: 1, meters: 10, lastSeen: now - 900 });
  assert.deepEqual(run.unsavedRun(copy, '', now), { draft: null, forget: false });
  assert.deepEqual(run.unsavedRun(copy, null, now), { draft: null, forget: false });
  assert.equal(run.unsavedRun(copy, 'someone-else', now).draft, null);
  assert.equal(run.unsavedRun(copy, 'someone-else', now).forget, true, 'the choice page deletes it, the home does not');
  assert.deepEqual(run.unsavedRun(null, 'mine', now), { draft: null, forget: false });
});

/*
 * Lo sport di una copia viene dall'elenco chiuso, e un nome che ogni oggetto eredita non e' uno sport (revisione di
 * sicurezza del lotto 1b): «constructor» passava, la home la mostrava, e la pagina della corsa si ricaricava verso
 * ?sport=constructor senza fine.
 */
test('a copy whose sport is a name every object inherits is not a run', () => {
  const now = 10 * 3600 * 1000;
  for (const sport of ['constructor', '__proto__', 'toString', 'hasOwnProperty']) {
    const copy = JSON.stringify({ v: 1, owner: 'mine', key: 'k', sport, phase: 'paused', startedAt: now - 1000,
      movingMs: 500, pauses: 1, meters: 10, lastSeen: now - 900 });
    assert.equal(run.unsavedRun(copy, 'mine', now).draft, null, sport);
  }
});

/*
 * I km del tapis roulant, dei rulli o della cyclette scritti a mano (lotto 1b, 10/10): il campo compare quando il GPS non
 * ha misurato una corsa - zero metri, o il tremolio sotto i 3 km/h -, e i km devono essere possibili per lo sport, con le
 * soglie del server.
 */
test('the summary asks for typed kilometres when the GPS measured nothing, or only the jitter indoors', () => {
  assert.equal(run.asksForTypedKm({ meters: 0, movingMs: 1800000 }), true);
  assert.equal(run.asksForTypedKm({ meters: 300, movingMs: 1800000 }), true, '0.6 km/h is a phone standing still');
  assert.equal(run.asksForTypedKm({ meters: 5000, movingMs: 1800000 }), false);
});

test('typed kilometres are read with a comma or a dot, and must be possible in that time for the sport', () => {
  const treadmill = { sport: 'RUNNING', movingMs: 3000000 };
  assert.equal(run.typedMeters('8,5', treadmill), 8500);
  assert.equal(run.typedMeters('8.5', treadmill), 8500);
  assert.equal(run.typedMeters(' 10 ', treadmill), 10000);
  assert.equal(run.typedMeters('', treadmill), null, 'empty saves without distance');
  assert.ok(Number.isNaN(run.typedMeters('otto', treadmill)));
  assert.ok(Number.isNaN(run.typedMeters('8,555', treadmill)));
  assert.ok(Number.isNaN(run.typedMeters('25', treadmill)), '25 km in 50 minutes is not a run');
  assert.equal(run.typedMeters('0', treadmill), null, 'zero is an empty field (scan del lotto 1b)');
  assert.equal(run.typedMeters('50', { sport: 'CYCLING', movingMs: 7200000 }), 50000, 'on the rollers it is a ride');
  assert.ok(Number.isNaN(run.typedMeters('301', { sport: 'CYCLING', movingMs: 36000000 })));
});

test('the save carries the typed kilometres as such, and never the jitter beside them', () => {
  const finished = { key: 'k', sport: 'RUNNING', startedAt: 0, stoppedAt: 3000000, movingMs: 3000000, pauses: 0,
    meters: 240, owner: 'o' };
  const typed = run.saveBody(finished, 0, false, 8500);
  assert.equal(typed.distanceMeters, 8500);
  assert.equal(typed.distanceTyped, true);
  const without = run.saveBody(finished, 0, true, 8500);
  assert.equal(without.distanceMeters, null);
  assert.equal(without.distanceTyped, false);
  assert.equal(run.saveBody(finished, 0, false, null).distanceTyped, false);
  // Il campo vuoto al chiuso: senza distanza, come dice la frase sotto il campo, non i 240 metri del tremolio come se li
  // avesse misurati il GPS (scan del lotto 1b).
  assert.equal(run.saveBody(finished, 0, false, null).distanceMeters, null);
  // Una corsa che il GPS ha misurato davvero porta i suoi metri.
  const outside = { ...finished, meters: 9000 };
  assert.equal(run.saveBody(outside, 0, false, null).distanceMeters, 9000);
  assert.equal(run.distanceOf(finished, null), null);
  assert.equal(run.distanceOf(outside, null), 9000);
});

test('the limits of the typed kilometres are the server\'s', () => {
  assert.deepEqual(run.TYPED, { fastestRun: 6.7, fastestRide: 22.0, longest: 300000, slowJitterKmh: 3 });
});

/*
 * La copia di un altro sport riapre la pagina del suo sport, e chi era partito dalla home ci torna (lotto 1b, scan): con
 * una corsa non salvata, «Inizia» sulla bici di oggi riapriva la corsa senza «da=home», e la X portava a /allenamento.
 * La seduta della pagina no: la corsa ripresa e' quella della copia, e dal 15/11 la seduta e' quella che la copia porta.
 */
test('the page of the copy\'s sport keeps the way home, and the session of the copy, not the page\'s', () => {
  assert.equal(run.reopenedFor('/allenamento/corsa', '?sport=CYCLING&seduta=abc&da=home', 'RUNNING'),
    '/allenamento/corsa?sport=RUNNING&da=home');
  assert.equal(run.reopenedFor('/allenamento/corsa', '?sport=CYCLING', 'TRAIL'), '/allenamento/corsa?sport=TRAIL');
  assert.equal(run.reopenedFor('/allenamento/corsa', '?da=altrove', 'RUNNING'), '/allenamento/corsa?sport=RUNNING');
  assert.equal(run.reopenedFor('/allenamento/corsa', '?sport=OTHER&da=home', 'OTHER', MOTOCROSS),
    '/allenamento/corsa?sport=OTHER&seduta=' + MOTOCROSS + '&da=home');
});

/*
 * «Altro sport» registrato dal vivo con il nome scritto (Luca, 15/11: «non appare in home come appare con le schede
 * palestra»). La copia non teneva ne' il nome («Motocross») ne' la seduta in programma: la Home diceva «in pausa» senza
 * dire di cosa, e tornando dalla Home la pagina arrivava senza seduta - l'allenamento si salvava «Altro sport» e la
 * seduta «Motocross» restava da fare. La copia e' memoria del browser, la scrive chiunque: un nome piu' lungo di quello
 * che il database tiene (planned_sessions.sport_name, 40) o un id che non e' un UUID e' una copia rotta.
 */
const MOTOCROSS = '3f2b8c1e-5a7d-4e9b-8c6f-0123456789ab';
function motocross(now, more = {}) {
  return { v: 1, owner: 'mine', key: 'k', sport: 'OTHER', phase: 'paused', startedAt: now - 3600000, movingMs: 3286000,
    segmentStart: null, pauses: 1, meters: 0, lastSeen: now - 5000, ownName: 'Motocross', session: MOTOCROSS, ...more };
}

test('the copy keeps the name the athlete wrote and the planned session', () => {
  const now = 10 * 3600 * 1000;
  const read = run.readDraft(JSON.stringify(motocross(now)), 'mine', now);
  assert.equal(read.forget, false);
  assert.equal(read.draft.ownName, 'Motocross');
  assert.equal(read.draft.session, MOTOCROSS);
  assert.equal(run.draftOf(read.draft).ownName, 'Motocross', 'and the copy written again still has them');
  assert.equal(run.draftOf(read.draft).session, MOTOCROSS);
  const plain = run.readDraft(JSON.stringify(motocross(now, { ownName: undefined, session: undefined })), 'mine', now);
  assert.equal(plain.forget, false, 'a run without a planned session has neither, and is a good copy');
  assert.equal('ownName' in plain.draft, false);
});

test('a copy with a name too long, or a session that is not an id, is a broken copy', () => {
  const now = 10 * 3600 * 1000;
  const broken = [{ ownName: 'x'.repeat(41) }, { ownName: '' }, { ownName: '   ' }, { ownName: 7 }, { ownName: null },
    { ownName: ['Motocross'] }, { session: 'abc' }, { session: MOTOCROSS + '&da=altrove' }, { session: 12 },
    { session: null }, { session: '../../logout' }, { session: MOTOCROSS.toUpperCase() + ' ' }];
  for (const more of broken) {
    const read = run.readDraft(JSON.stringify(motocross(now, more)), 'mine', now);
    assert.equal(read.draft, null, JSON.stringify(more));
    assert.equal(read.forget, true, JSON.stringify(more));
  }
  assert.equal(run.readDraft(JSON.stringify(motocross(now, { ownName: 'x'.repeat(40) })), 'mine', now).forget, false);
});

test('the name and the session never travel in the save: the server decides them from the address', () => {
  const now = 10 * 3600 * 1000;
  const body = run.saveBody({ ...motocross(now), phase: 'done', stoppedAt: now - 1000 }, now, false, null);
  assert.equal('ownName' in body, false);
  assert.equal('session' in body, false);
  assert.equal(JSON.stringify(body).includes('Motocross'), false);
  assert.equal(JSON.stringify(body).includes(MOTOCROSS), false);
  assert.equal(run.SAVE_KEYS.includes('ownName') || run.SAVE_KEYS.includes('session'), false);
  assert.equal(run.DRAFT_KEYS.includes('ownName') && run.DRAFT_KEYS.includes('session'), true);
});

/*
 * Il GPS per uno sport «Altro» (Luca, 15/11: «metti gps anche per motocross così uno sa quanti km ha fatto (tieni presente
 * che sono giri ad anello) (anche per enduro, ciclismo ecc coach deve capire che sport è e applicare gps se ha senso)»).
 * Se uno sport scritto si misura in distanza lo dice il server sulla pagina, e la copia lo tiene da START (byDistance):
 * dopo START il modo non cambia piu', nemmeno se la lettura del nome arriva a meta' allenamento e la pagina riaperta
 * avrebbe il GPS - i km partirebbero da meta'.
 */
test('another sport is by time unless its copy says by distance; a run never is', () => {
  assert.equal(run.byTime({ sport: 'OTHER' }), true);
  assert.equal(run.byTime({ sport: 'OTHER', byDistance: true }), false);
  assert.equal(run.byTime({ sport: 'OTHER', byDistance: 'yes' }), true, 'only the value the page writes');
  assert.equal(run.byTime({ sport: 'RUNNING' }), false);
  assert.equal(run.byTime({ sport: 'CYCLING', byDistance: true }), false);
});

test('the copy keeps how the sport is measured, and a copy that says it in another way is broken', () => {
  const now = 10 * 3600 * 1000;
  const read = run.readDraft(JSON.stringify(motocross(now, { byDistance: true, meters: 12400 })), 'mine', now);
  assert.equal(read.forget, false);
  assert.equal(read.draft.byDistance, true);
  assert.equal(run.byTime(read.draft), false);
  assert.equal(run.byTime(run.readDraft(JSON.stringify(motocross(now)), 'mine', now).draft), true,
    'a copy started by time stays by time');
  for (const wrong of [false, 'yes', 1, null, {}]) {
    assert.equal(run.readDraft(JSON.stringify(motocross(now, { byDistance: wrong })), 'mine', now).draft, null,
      JSON.stringify(wrong));
  }
  assert.equal(run.DRAFT_KEYS.includes('byDistance'), true);
  assert.equal(run.SAVE_KEYS.includes('byDistance'), false, 'the server decides it, from the session in the address');
});

test('a sport by distance saves the metres of its laps, and one by time saves none', () => {
  const now = 10 * 3600 * 1000;
  const laps = { ...motocross(now, { byDistance: true, meters: 12400, movingMs: 1200000 }), phase: 'done',
    stoppedAt: now - 1000 };
  assert.equal(run.saveBody(laps, now, false, null).distanceMeters, 12400);
  assert.equal(run.asksForTypedKm(laps), false, 'no treadmill for a motocross: nothing to type');
  assert.equal(run.saveBody({ ...laps, meters: 0 }, now, false, null).distanceMeters, null, 'no fix, no distance');
  assert.equal('byDistance' in run.saveBody(laps, now, false, null), false);
  const card = run.homeCard(run.unsavedRun(JSON.stringify(motocross(now, { byDistance: true, meters: 12400 })), 'mine',
    now), TEXTS, now, 'it');
  assert.equal(card.state, 'Motocross in pausa');
  assert.equal(card.extra, '12,40 km', 'and the home card says the kilometres, as for a run');
});

/*
 * La pagina si disegna per la copia (15/11, revisione). Una registrazione nata in distanza riaperta su una pagina che il
 * server ha disegnato a tempo - la seduta non c'e' piu', o la lettura del nome e' stata tolta - diceva «GPS spento nei
 * consensi», che non era vero, e il passo al posto della velocita'. E' il caso inverso di quella nata a tempo su una pagina
 * col GPS: in tutti e due la copia decide, e la pagina si adegua.
 */
test('the page is drawn for the copy: by time or by distance, whatever the server drew', () => {
  const now = 10 * 3600 * 1000;
  const laps = motocross(now, { byDistance: true, meters: 12400 });
  assert.equal(run.drawnFor(laps, 'OTHER', true), 'distance', 'born by distance, on a page drawn by time');
  assert.equal(run.drawnFor(laps, 'OTHER', false), null, 'already right');
  assert.equal(run.drawnFor(motocross(now), 'OTHER', false), 'time', 'born by time, on a page drawn with the GPS');
  assert.equal(run.drawnFor(motocross(now), 'OTHER', true), null);
  assert.equal(run.drawnFor(null, 'OTHER', true), null, 'no copy: the page is the server\'s');
  assert.equal(run.drawnFor({ sport: 'RUNNING' }, 'RUNNING', false), null, 'a run is never by time');
  assert.equal(run.drawnFor(laps, 'RUNNING', false), null, 'another sport: that page is about to be replaced');
});

/*
 * Una registrazione dimenticata «in corso» (dal 15/11 non si ferma piu' da sola): oltre dodici ore in movimento, o un
 * giorno fra inizio e fine, il server non la salva. Il telefono lo dice prima dell'invio, con i tetti che la pagina
 * porta dal server - non scritti qui una seconda volta - invece di «Questi numeri non si possono salvare» dopo.
 */
test('a recording longer than the server takes is told before it is sent', () => {
  const limits = { movingS: 43200, elapsedS: 86400 };
  const start = 1000000;
  const run12 = { startedAt: start, stoppedAt: start + 43200 * 1000, movingMs: 43200 * 1000 };
  assert.equal(run.tooLong(run12, limits), false, 'twelve hours to the second still saves');
  assert.equal(run.tooLong({ ...run12, movingMs: 43201 * 1000, stoppedAt: start + 43201 * 1000 }, limits), true);
  assert.equal(run.tooLong({ startedAt: start, stoppedAt: start + 86400 * 1000, movingMs: 3600000 }, limits), false);
  assert.equal(run.tooLong({ startedAt: start, stoppedAt: start + 86401 * 1000, movingMs: 3600000 }, limits), true,
    'an hour of moving, but a day and a second from START to STOP');
  assert.equal(run.tooLong(run12, { movingS: 0, elapsedS: 0 }), false, 'a page without the ceilings says nothing');
  assert.equal(run.tooLong(run12, {}), false);
});

/*
 * Una registrazione oltre i tetti si salva fino all'ultima volta che la pagina l'ha vista (Luca, 15/11: «si salva fino
 * all'ultima apertura della pagina? Sì»). La copia tiene quel momento - quando, quanto tempo in movimento, quanti metri e
 * quante pause - e lo aggiorna solo finche' la registrazione sta nei tetti: riaprire la pagina il giorno dopo non lo
 * sposta. Allo STOP il riepilogo e il salvataggio usano la registrazione chiusa li'; se anche cosi' non sta nei tetti, o
 * non c'e' un momento a cui tornare, resta solo «Elimina».
 */
const LIMITS = { movingS: 43200, elapsedS: 86400 };

test('the copy remembers the last time the page saw the recording within the ceilings', () => {
  const start = 1000000;
  const going = { phase: 'running', startedAt: start, movingMs: 0, segmentStart: start, pauses: 0, meters: 3000 };
  const anHourIn = run.seenWhole(going, start + 3600000, LIMITS);
  assert.deepEqual(anHourIn, { wholeAt: start + 3600000, wholeMovingMs: 3600000, wholeMeters: 3000, wholePauses: 0 });
  assert.equal(run.seenWhole(going, start + 13 * 3600000, LIMITS), null, 'thirteen hours in: over, the moment stays');
  assert.equal(run.seenWhole({ ...going, phase: 'paused', segmentStart: null, movingMs: 600000 },
    start + 25 * 3600000, LIMITS), null, 'a day after START: over, even paused');
  assert.equal(run.seenWhole({ ...going, phase: 'done' }, start + 3600000, LIMITS), null, 'a finished one is not moving');
  assert.deepEqual(run.seenWhole(going, start + 3600000, {}), { wholeAt: start + 3600000, wholeMovingMs: 3600000,
    wholeMeters: 3000, wholePauses: 0 }, 'a page without the ceilings still remembers');
  for (const key of ['wholeAt', 'wholeMovingMs', 'wholeMeters', 'wholePauses']) {
    assert.equal(run.DRAFT_KEYS.includes(key), true, key);
    assert.equal(run.SAVE_KEYS.includes(key), false, key);
  }
});

test('a copy written before this is closed where the page last saw it', () => {
  const start = 1000000;
  const old = { phase: 'running', startedAt: start, movingMs: 600000, segmentStart: start + 900000, pauses: 1,
    meters: 5200, lastSeen: start + 2700000 };
  assert.deepEqual(run.wholeFromLastSeen(old), { wholeAt: start + 2700000, wholeMovingMs: 600000 + 1800000,
    wholeMeters: 5200, wholePauses: 1 });
  assert.equal(run.wholeFromLastSeen({ ...old, wholeAt: start + 5000 }), null, 'a copy that already has the moment');
  assert.equal(run.wholeFromLastSeen({ ...old, lastSeen: 0 }), null);
});

test('a recording over the ceilings is closed at the last time it was seen whole, if that fits', () => {
  const start = 1000000;
  const forgotten = { key: 'k', owner: 'o', sport: 'RUNNING', phase: 'done', startedAt: start,
    stoppedAt: start + 26 * 3600000, movingMs: 26 * 3600000, pauses: 1, meters: 9000,
    wholeAt: start + 2700000, wholeMovingMs: 2700000, wholeMeters: 5200, wholePauses: 0 };
  const closed = run.closedWhole(forgotten, LIMITS);
  assert.equal(closed.at, start + 2700000);
  assert.equal(closed.run.stoppedAt, start + 2700000);
  assert.equal(closed.run.movingMs, 2700000);
  assert.equal(closed.run.meters, 5200);
  assert.equal(closed.run.pauses, 0, 'the PAUSA pressed a day later to reach STOP is not part of the workout');
  assert.equal(forgotten.stoppedAt, start + 26 * 3600000, 'the recording itself is not rewritten: X goes back to it');
  const body = run.saveBody(closed.run, start + 26 * 3600000 + 5000, false, null);
  assert.equal(body.movingSeconds, 2700);
  assert.equal(body.stoppedAt, start + 2700000);
  assert.equal(body.distanceMeters, 5200);
  assert.equal(run.tooLong(closed.run, LIMITS), false);

  assert.equal(run.closedWhole({ ...forgotten, stoppedAt: start + 3600000, movingMs: 3600000 }, LIMITS), null,
    'within the ceilings: nothing to close');
  assert.deepEqual(run.closedWhole({ ...forgotten, wholeAt: undefined }, LIMITS), { run: null },
    'no moment to go back to: only delete');
  assert.deepEqual(run.closedWhole({ ...forgotten, wholeAt: start + 25 * 3600000, wholeMovingMs: 3600000 }, LIMITS),
    { run: null }, 'still over the ceilings: only delete');
  assert.deepEqual(run.closedWhole({ ...forgotten, wholeMovingMs: 30000 }, LIMITS), { run: null },
    'less than a minute seen: nothing to save');
  assert.deepEqual(run.closedWhole({ ...forgotten, wholeAt: start - 5000 }, LIMITS), { run: null });
});

test('a copy with a broken memory of the last time is a broken copy', () => {
  const now = 10 * 3600 * 1000;
  const good = motocross(now, { wholeAt: now - 60000, wholeMovingMs: 120000, wholeMeters: 0, wholePauses: 1 });
  assert.equal(run.readDraft(JSON.stringify(good), 'mine', now).draft.wholeAt, now - 60000);
  for (const wrong of [{ wholeAt: 'ieri' }, { wholeMovingMs: -1 }, { wholeMeters: null }, { wholePauses: {} },
    { wholeAt: [1] }]) {
    assert.equal(run.readDraft(JSON.stringify({ ...good, ...wrong }), 'mine', now).draft, null, JSON.stringify(wrong));
  }
});

/*
 * Il server sa che una registrazione e' aperta (Luca, 15/11: passata la mezzanotte il coach lo scrive in chat, con il
 * bottone che la riapre). La pagina glielo dice a START e quando la riprende, con il minimo: la chiave, lo sport, l'inizio
 * e la seduta in programma. Mai la posizione, e nemmeno i metri o il tempo: quelli restano sul telefono fino a «Salva».
 */
test('what the page tells the server about an open recording is four things, and no measure', () => {
  const now = 10 * 3600 * 1000;
  const going = { ...motocross(now, { phase: 'running', meters: 12400, byDistance: true }),
    key: '0f0e0d0c-0b0a-4908-8706-050403020100', lat: 45.4, lon: 10.9 };
  assert.deepEqual(run.openNote(going, now), { key: '0f0e0d0c-0b0a-4908-8706-050403020100', sport: 'OTHER',
    startedAt: String(now - 3600000), sentAt: String(now), seduta: MOTOCROSS });
  assert.deepEqual(Object.keys(run.openNote({ ...going, session: undefined }, now)),
    ['key', 'sport', 'startedAt', 'sentAt'], 'without a planned session; and the phone\'s own now, to correct its clock');
  assert.equal(JSON.stringify(run.openNote(going)).includes('12400'), false);
  assert.equal(JSON.stringify(run.openNote(going)).includes('Motocross'), false, 'not even the name: the server has it');
  assert.equal(run.openNote({ ...going, phase: 'ready' }), null, 'nothing is open before START');
  assert.equal(run.openNote({ ...going, key: null }), null);
  assert.equal(run.openNote({ ...going, startedAt: 0 }), null);
  assert.equal(run.openNote({ ...going, phase: 'done' }).key, going.key, 'stopped and not saved yet: still open');
});

/*
 * Un nome non ancora letto quando la pagina si apre: la lettura parte in sottofondo e arriva in pochi secondi, e la
 * pagina lo richiede al server prima di START. Qualche volta e basta, e mai dopo START: nessun giro senza fine.
 */
test('the page asks whether the sport is by distance a few times, only before START', () => {
  assert.equal(run.measureAgain(0, 'ready'), true);
  assert.equal(run.measureAgain(run.MEASURE_TRIES - 1, 'ready'), true);
  assert.equal(run.measureAgain(run.MEASURE_TRIES, 'ready'), false, 'a ceiling');
  assert.equal(run.measureAgain(1000, 'ready'), false);
  for (const phase of ['running', 'paused', 'done']) {
    assert.equal(run.measureAgain(0, phase), false, phase + ': after START the way it is measured does not change');
  }
  assert.equal(run.MEASURE_TRIES <= 6, true, 'a handful of small requests, not a poll');
});

/*
 * Il riquadro della Home (15/11): si legge come la carta della palestra in corso. L'occhiello dice lo stato con il nome
 * scritto, o lo sport; i km e «ieri» stanno accanto, piu' quieti, dove la palestra ha il nome della scheda; la cifra e'
 * il tempo, nella forma di quello della palestra («0:54:46»), e scorre solo finche' la registrazione e' in corso.
 */
const TEXTS = { 'sport.OTHER': 'Altro sport', 'sport.TRAIL': 'Trail', 'home.running': '{0} in corso',
  'home.paused': '{0} in pausa', 'home.done': '{0} da salvare', 'home.yesterday': 'ieri' };

test('the home card names the sport the athlete wrote, in each of the three states', () => {
  const now = new Date(2026, 10, 15, 18, 0, 0).getTime();
  const card = more => run.homeCard(run.unsavedRun(JSON.stringify(motocross(now, more)), 'mine', now), TEXTS, now, 'it');
  assert.equal(card({ phase: 'running', segmentStart: now - 2000, lastSeen: now - 1000 }).state, 'Motocross in corso');
  assert.equal(card({}).state, 'Motocross in pausa');
  assert.equal(card({ phase: 'done' }).state, 'Motocross da salvare');
  assert.equal(card({ ownName: undefined }).state, 'Altro sport in pausa', 'without a name, the sport');
  assert.equal(card({ ownName: '$& $1' }).state, '$& $1 in pausa', 'a name is text, not a pattern');
});

test('the home card has the clock of the gym card, and it runs only while the recording does', () => {
  const now = new Date(2026, 10, 15, 18, 0, 0).getTime();
  const card = more => run.homeCard(run.unsavedRun(JSON.stringify(motocross(now, more)), 'mine', now), TEXTS, now, 'it');
  const paused = card({});
  assert.equal(paused.clock, '0:54:46', 'hours first, as the gym card writes it');
  assert.equal(paused.started, null, 'paused: the figure stands still');
  assert.equal(card({ phase: 'done' }).started, null);
  const running = card({ phase: 'running', segmentStart: now - 2000, lastSeen: now - 1000 });
  assert.equal(running.clock, '0:54:48');
  assert.equal(running.started, now - 3288000, 'running: the instant the counter counts from');
  assert.equal('recheckIn' in running, false, 'nothing to look at again: a running recording does not stop by itself');
  assert.equal(card({ movingMs: 3725000 }).clock, '1:02:05');
  const left = card({ movingMs: 0, phase: 'running', segmentStart: now - 3600000, lastSeen: now - 3590000 });
  assert.equal(left.clock, '1:00:00', 'left running an hour ago with another app in front: the hour is there');
  assert.equal(left.started, now - 3600000, 'and it is still counting');
});

/*
 * Una copia con l'ultima volta vista nel futuro (l'orologio del telefono corretto all'indietro, o una copia scritta a
 * mano). Finche' c'era la pausa dopo un minuto la Home si dava un appuntamento per riscrivere la carta, e con un futuro
 * oltre i 25 giorni quel ritardo superava quello che un timer del browser tiene: scattava subito, senza fine (revisione
 * indipendente, 15/11). Dal 15/11 la pausa da sola non c'e' e l'appuntamento nemmeno: la carta non ne chiede uno, e il
 * tempo di una copia partita «nel futuro» e' zero, non negativo.
 */
test('a copy seen or started in the future asks for no timer, and its time is never negative', () => {
  const now = new Date(2026, 10, 15, 18, 0, 0).getTime();
  for (const ahead of [5000, 3600000, 40 * 24 * 3600000]) {
    const found = run.unsavedRun(JSON.stringify(motocross(now, { phase: 'running', movingMs: 0,
      segmentStart: now + ahead, lastSeen: now + ahead })), 'mine', now);
    const card = run.homeCard(found, TEXTS, now, 'it');
    assert.equal(card.clock, '0:00:00', 'started ' + ahead + ' ms from now');
    assert.equal('recheckIn' in card, false);
  }
  assert.equal(run.STALE_RUN_MS, undefined, 'the minute is the rule of the live intervals only, and lives there');
});

/*
 * La cifra della carta dal vivo la scrive run.js (counterLabel) finche' e' ferma e app.js (durata) quando scorre: due
 * funzioni in due file, che devono scrivere la stessa cosa o la cifra cambia forma al primo secondo. Qui si prende durata
 * dal sorgente di app.js e si confrontano i risultati.
 */
test('the standing clock of run.js and the running clock of app.js write the same figure', () => {
  const app = readFileSync(new URL('../../src/main/resources/static/js/app.js', import.meta.url), 'utf8');
  const source = app.match(/function durata\(secondi\) \{[\s\S]*?\n  \}\n/);
  assert.ok(source, 'durata is where this test looks for it');
  const durata = new Function(source[0] + 'return durata;')();
  for (const seconds of [0, 1, 9, 59, 60, 61, 599, 3286, 3599, 3600, 3725, 35999, 36000, 86399, 90061, 360000]) {
    assert.equal(run.counterLabel(seconds * 1000), durata(seconds), seconds + ' s');
    assert.equal(run.counterLabel(seconds * 1000 + 999), durata(seconds + 0.999), seconds + ' s and a bit');
  }
  assert.equal(run.counterLabel(-5000), durata(-5));
});

test('the kilometres of the copy are written by the one function that writes every decimal of the page', () => {
  assert.equal(run.decimals(5.2, 2, 'it'), '5,20');
  assert.equal(run.decimals(5.2, 2, 'en'), '5.20');
  assert.equal(run.decimals(12.34, 1, 'it'), '12,3');
  assert.equal(run.kmLabel, undefined);
});

test('the home card puts the kilometres and the day beside the state, where the gym card has the plan', () => {
  const now = new Date(2026, 10, 15, 18, 0, 0).getTime();
  const card = more => run.homeCard(run.unsavedRun(JSON.stringify(motocross(now, more)), 'mine', now), TEXTS, now, 'it');
  assert.equal(card({}).extra, '', 'a sport by time has no kilometres');
  assert.equal(card({ sport: 'TRAIL', ownName: undefined, meters: 5200 }).extra, '5,20 km');
  assert.equal(card({ sport: 'TRAIL', ownName: undefined, meters: 5200 }).state, 'Trail in pausa');
  assert.equal(card({ startedAt: now - 20 * 3600000, meters: 21100, sport: 'TRAIL' }).extra, '21,10 km · ieri');
});

test('the way back from the home carries the planned session of the copy', () => {
  const now = 10 * 3600 * 1000;
  assert.equal(run.draftAddress('/allenamento/corsa', motocross(now), true),
    '/allenamento/corsa?sport=OTHER&seduta=' + MOTOCROSS + '&da=home');
  assert.equal(run.draftAddress('/allenamento/corsa', motocross(now, { session: undefined }), true),
    '/allenamento/corsa?sport=OTHER&da=home');
  assert.equal(run.draftAddress('/allenamento/corsa', motocross(now), false),
    '/allenamento/corsa?sport=OTHER&seduta=' + MOTOCROSS);
  assert.equal(run.draftAddress('/allenamento/corsa', { sport: 'constructor' }, true),
    '/allenamento/corsa?sport=RUNNING&da=home');
});

test('a page opened without the session of the copy is reopened with it, once', () => {
  const now = 10 * 3600 * 1000;
  assert.equal(run.wrongPageFor(motocross(now), 'OTHER', '?sport=OTHER&da=home'), true, 'no session in the address');
  assert.equal(run.wrongPageFor(motocross(now), 'OTHER', '?sport=OTHER&seduta=' + MOTOCROSS + '&da=home'), false,
    'already asked for: if the server did not give it, asking again would never end');
  assert.equal(run.wrongPageFor(motocross(now), 'RUNNING', '?sport=RUNNING&seduta=' + MOTOCROSS), true, 'another sport');
  assert.equal(run.wrongPageFor(motocross(now, { session: undefined }), 'OTHER', '?sport=OTHER'), false);
});

/*
 * Lo scan del lotto 1b. Un trail sotto i 3 km/h e' una salita ripida misurata dal GPS, non un tapis roulant: chiede i km
 * solo senza distanza (architetto). «0» e' un campo vuoto; quello che non e' un numero ha la sua frase, e il tempo si
 * conta in secondi interi come il server, o km al limite accendevano «Salva» e prendevano un 422 (funzionale, architetto).
 */
test('a steep trail keeps its GPS kilometres; a treadmill run asks for them', () => {
  const half = 30 * 60 * 1000;
  assert.equal(run.asksForTypedKm({ sport: 'TRAIL', meters: 1000, movingMs: half }), false);
  assert.equal(run.asksForTypedKm({ sport: 'TRAIL', meters: 0, movingMs: half }), true);
  assert.equal(run.asksForTypedKm({ sport: 'RUNNING', meters: 1000, movingMs: half }), true);
  assert.equal(run.asksForTypedKm({ sport: 'CYCLING', meters: 1000, movingMs: half }), true);
  assert.equal(run.distanceOf({ sport: 'TRAIL', meters: 1000, movingMs: half }, null), 1000);
});

test('zero is an empty field, words have their own sentence, and the time counts in whole seconds', () => {
  const fifty = { sport: 'RUNNING', movingMs: 50 * 60 * 1000 };
  for (const zero of ['0', '0,0', '0.00']) {
    assert.equal(run.typedMeters(zero, fifty), null, zero);
    assert.equal(run.typedProblem(zero, fifty), null, zero);
  }
  assert.equal(run.typedProblem('', fifty), null);
  assert.equal(run.typedProblem('8,5', fifty), null);
  assert.equal(run.typedProblem('otto', fifty), 'format');
  assert.equal(run.typedProblem('-3', fifty), 'format');
  assert.equal(run.typedProblem('25', fifty), 'impossible');
  // 6,71 km in 1001,9 secondi: 6,697 m/s al millisecondo, 6,703 sui 1001 secondi che legge il server, oltre i 6,7.
  assert.ok(Number.isNaN(run.typedMeters('6,71', { sport: 'RUNNING', movingMs: 1001900 })));
});

test('a finished run under a minute is not a run to go back to from the home', () => {
  assert.equal(run.worthGoingBackTo({ state: 'done', movingMs: 12000 }), false);
  assert.equal(run.worthGoingBackTo({ state: 'paused', movingMs: 12000 }), true);
  assert.equal(run.worthGoingBackTo({ state: 'done', movingMs: 120000 }), true);
});

/*
 * Camminata e trekking col GPS del telefono (Luca, 11/10): lo stesso filtro della corsa; il trekking, come il trail, sotto
 * i 3 km/h e' una salita e tiene i metri del GPS; la camminata lenta al chiuso e' il tapis roulant.
 */
test('walking and hiking are recorded live; a slow hike keeps its GPS metres', () => {
  assert.ok(run.RULES.WALKING && run.RULES.HIKING);
  const half = 30 * 60 * 1000;
  assert.equal(run.asksForTypedKm({ sport: 'HIKING', meters: 1000, movingMs: half }), false);
  assert.equal(run.asksForTypedKm({ sport: 'WALKING', meters: 1000, movingMs: half }), true);
});

/*
 * Il passo camminando (Luca, 12/10, due catture della camminata con «-:--» a 1,53 km): la finestra di 15 secondi a piedi
 * copre 15-18 metri, sotto i 20 il passo non c'e'. La finestra tiene anche almeno 40 metri, fino a un minuto.
 */
test('a walking pace is shown: the window keeps forty metres, up to a minute', () => {
  const now = 120000;
  const walk = [];
  for (let t = 0; t <= now; t += 2000) {
    walk.push({ t, meters: t / 1000 * 1.25 });
  }
  const kept = run.trimPace(walk.slice(), now);
  const first = kept[0];
  const last = kept[kept.length - 1];
  assert.ok(last.meters - first.meters >= 40, 'at least forty metres');
  assert.ok(now - first.t <= 60000, 'never older than a minute');
  assert.equal(run.paceLabel(last.meters - first.meters, last.t - first.t), '13:20');
  // Correndo resta la finestra corta: 15 secondi bastano, e il passo segue i cambi di ritmo.
  const runPoints = [];
  for (let t = 0; t <= now; t += 1000) {
    runPoints.push({ t, meters: t / 1000 * 3.5 });
  }
  const short = run.trimPace(runPoints.slice(), now);
  assert.ok(now - short[0].t <= 16000, 'running keeps the fifteen-second window');
});

/*
 * La distanza sale di 10 in 10 metri (Luca, 12/10: «Incremento distanza ogni 10m»): il GPS conta un tratto solo oltre la
 * sua precisione, e con 30 m di precisione la cifra saltava di 30 in 30. Fra un punto e l'altro la cifra avanza col passo
 * del momento, mai oltre il tratto non ancora contato e mai indietro; da fermi non si muove. Si salva solo quello contato.
 */
test('the distance shown climbs ten metres at a time, never past what the GPS has not counted yet', () => {
  assert.equal(run.shownMeters(1000, 3, 5000, 30, 0), 1010);
  assert.equal(run.shownMeters(1000, 3, 60000, 30, 0), 1030, 'never past the chunk the GPS has not counted');
  assert.equal(run.shownMeters(1000, 0, 5000, 30, 0), 1000, 'standing still it does not move');
  assert.equal(run.shownMeters(1000, 3, 1000, 30, 1020), 1020, 'never back');
  assert.equal(run.shownMeters(1000, 0, 1000, 30, 1090), 1030, 'and never further than the chunk past what is counted');
  assert.equal(run.shownMeters(1047, 0, 0, 30, 0), 1040);
});

test('standing still for the phone, a jump past the jitter does not count, and starting again counts it all', () => {
  const rules = run.RULES.RUNNING;
  const anchor = north(0, 0, 5);
  const drift = Object.assign(north(14, 5000, 5), { speed: 0.1 });
  const still = run.step({ anchor, jumps: 0 }, drift, rules);
  assert.equal(still.add, 0, 'fermi, 14 metri di tremolio non si contano');
  assert.equal(still.anchor, anchor, 'l\'ancora resta');
  const moving = Object.assign(north(30, 15000, 5), { speed: 3 });
  assert.equal(Math.round(run.step({ anchor, jumps: 0 }, moving, rules).add), 30, 'ripartendo, il tratto si conta tutto');
  const unknown = north(14, 5000, 5);
  assert.equal(Math.round(run.step({ anchor, jumps: 0 }, unknown, rules).add), 14, 'senza la velocita\' del telefono, il filtro di sempre');
  const hiking = Object.assign(north(12, 30000, 5), { speed: 0.4 });
  assert.equal(Math.round(run.step({ anchor, jumps: 0 }, hiking, run.RULES.HIKING).add), 12, 'una salita a 0,4 m/s si conta');
});

test('the shown distance and the pace stop when the phone says still', () => {
  const rules = run.RULES.RUNNING;
  assert.equal(run.stoppedNow({ t: 1000, speed: 0.2 }, rules, 3000), true);
  assert.equal(run.stoppedNow({ t: 1000, speed: 0.2 }, rules, 7000), false, 'una velocita\' vecchia non decide');
  assert.equal(run.stoppedNow({ t: 1000, speed: 3 }, rules, 2000), false);
  assert.equal(run.stoppedNow({ t: 1000, speed: null }, rules, 2000), false);
  assert.equal(run.stoppedNow(null, rules, 2000), false);
  assert.equal(run.shownMeters(500, 0, 20000, 30, 500), 500, 'a velocita\' zero la cifra non sale');
});

/*
 * Il passo e l'ora dei punti (13/10). Luca, con il Garmin al polso: «il passo istantaneo calcolato in app sballa
 * totalmente rispetto al mio Garmin. A volte è molto più veloce, a volte è troppo lento». Il passo era la media fra i
 * pochi punti che superano la precisione del GPS, a istanti irregolari, e l'istante di un punto era quello in cui
 * arrivava alla pagina. Ora l'istante è quello del telefono (position.timestamp), e il passo viene dalla velocità che il
 * telefono misura da sé (Doppler, coords.speed), smussata su pochi secondi: è quella che usa l'orologio.
 */

test('a fix keeps the time the phone measured it, not the time it reached the page', () => {
  const position = { coords: { latitude: 45.4, longitude: 10.9, accuracy: 8, speed: 3.1 }, timestamp: 1000000 };
  const fix = run.fixOf(position, 1004000);
  assert.equal(fix.t, 1000000, 'four seconds late, still its own second');
  assert.equal(fix.speed, 3.1);
  assert.equal(run.fixOf({ coords: position.coords }, 1004000).t, 1004000, 'without a timestamp, the arrival');
  assert.equal(run.fixOf({ coords: position.coords, timestamp: 1009000 }, 1004000).t, 1004000,
    'a timestamp from the future is not believed');
});

test('the pace follows the speed the phone measures, smoothed: it does not jump between 4:46 and 6:40', () => {
  let smooth = null;
  // Un passo costante di 5:33 (3 m/s), con il Doppler che balla di mezzo metro al secondo a ogni punto.
  // Venti secondi, guardati dal decimo: il tempo che anche un orologio si prende per assestarsi alla partenza.
  const speeds = Array.from({ length: 20 }, (_, i) => (i % 2 ? 2.5 : 3.5));
  const labels = [];
  speeds.forEach((speed, i) => {
    smooth = run.doppler(smooth, { accuracy: 8, speed, t: 10000 + i * 1000 }, run.RULES.RUNNING);
    if (i >= 10) {
      labels.push(run.paceOfSpeed(run.speedNow(smooth, 10000 + i * 1000)));
    }
  });
  for (const label of labels) {
    const [m, s] = label.split(':').map(Number);
    const seconds = m * 60 + s;
    assert.ok(seconds >= 5 * 60 + 15 && seconds <= 5 * 60 + 52, label + ' is within twenty seconds of 5:33');
  }
  assert.equal(run.paceOfSpeed(3), '5:33');
});

test('a speed the phone did not measure, or measured badly, or long ago, is not a pace', () => {
  const first = run.doppler(null, { accuracy: 8, speed: 3, t: 0 }, run.RULES.RUNNING);
  assert.equal(run.doppler(first, { accuracy: 8, speed: null, t: 1000 }, run.RULES.RUNNING), first);
  assert.equal(run.doppler(first, { accuracy: 8, speed: -1, t: 1000 }, run.RULES.RUNNING), first);
  assert.equal(run.doppler(first, { accuracy: 80, speed: 9, t: 1000 }, run.RULES.RUNNING), first, 'a fix too vague');
  assert.equal(run.speedNow(first, 1000), 3);
  assert.equal(run.speedNow(first, 9000), 3, 'a few seconds without a speed keep the phone\'s speed (04/12)');
  assert.equal(run.speedNow(first, 10000), null, 'ten seconds without a speed: the window decides');
  assert.equal(run.speedNow(null, 0), null);
  assert.equal(run.paceOfSpeed(0.2), null, 'slower than an hour a kilometre is no pace');
});

// 04/12, Luca con l'iPhone in mano nelle ripetute, a 5:00 costante: «passava da segnare 7 al minuto a 6,30, poi 5, poi di nuovo
// 6, poi 4,30». La velocita' del telefono in mano porta l'oscillazione del braccio e qualche valore isolato fuori scala.
function pacesFor(speeds) {
  let smooth = null;
  const labels = [];
  speeds.forEach((speed, i) => {
    smooth = run.doppler(smooth, { accuracy: 8, speed, t: 10000 + i * 1000 }, run.RULES.RUNNING);
    if (i >= 10) {
      labels.push(run.paceOfSpeed(run.speedNow(smooth, 10000 + i * 1000)));
    }
  });
  return labels.map((label) => {
    const [m, s] = label.split(':').map(Number);
    return m * 60 + s;
  });
}

test('the arm swinging the phone in the hand reads as the runner\'s pace (04/12)', () => {
  // Il braccio a 85 oscillazioni al minuto, +-1 m/s, letto una volta al secondo: a 1 Hz diventa un'onda lenta.
  const speeds = Array.from({ length: 60 }, (_, i) => 1000 / 300 + Math.sin(2 * Math.PI * (85 / 60) * i + 0.3));
  for (const seconds of pacesFor(speeds)) {
    assert.ok(Math.abs(seconds - 300) <= 15, seconds + ' s/km is within fifteen seconds of 5:00');
  }
});

