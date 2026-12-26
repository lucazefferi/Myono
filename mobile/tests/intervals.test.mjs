import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
const require = createRequire(import.meta.url);
const iv = require('../../src/main/resources/static/js/intervals.js');

/*
 * Le ripetute dal vivo (lotto 2 dei moduli in esecuzione, 12/10; mock 2a-2f): le fasi di intervals.js. Una serie finisce al
 * bersaglio o con FINE, il recupero conta quanto e' durato davvero, la serie dopo parte con START; lo STOP tiene quello che
 * c'era; e la posizione non va ne' nella copia ne' nel salvataggio.
 */

const PLAN = { planId: '0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b', planPrint: 'abcdef0123456789', sport: 'RUNNING' };
const OWNER = '0123456789abcdef0123456789abcdef';
const T0 = Date.parse('2026-10-12T18:00:00Z');

/** Riscaldamento 2 km, quattro ripetute da 1000 m con 90 s di recupero (l'ultima senza), defaticamento 2 km: il mock 2. */
const STEPS = [
  { kind: 'WARMUP', work: 0, distanceM: 2000, durationS: null, recoveryS: null },
  { kind: 'WORK', work: 1, distanceM: 1000, durationS: null, recoveryS: 90 },
  { kind: 'WORK', work: 2, distanceM: 1000, durationS: null, recoveryS: 90 },
  { kind: 'WORK', work: 3, distanceM: 1000, durationS: null, recoveryS: 90 },
  { kind: 'WORK', work: 4, distanceM: 1000, durationS: null, recoveryS: null },
  { kind: 'COOLDOWN', work: 0, distanceM: 2000, durationS: null, recoveryS: null }
];

function started() {
  const s = iv.fresh(OWNER, PLAN);
  iv.begin(s, T0, 'b5b0e2c4-9a8f-4c3d-8e2f-1a2b3c4d5e6f');
  return s;
}

test('a set reaches its target in metres, and one in time', () => {
  const s = started();
  s.meters = 1999;
  assert.equal(iv.progress(s, STEPS[0], T0 + 700000).reached, false);
  s.meters = 2000;
  const done = iv.progress(s, STEPS[0], T0 + 708000);
  assert.equal(done.reached, true);
  assert.equal(done.share, 1);
  const timed = { kind: 'WORK', work: 1, distanceM: null, durationS: 180, recoveryS: 60 };
  assert.equal(iv.progress(s, timed, T0 + 179000).reached, false);
  assert.equal(iv.progress(s, timed, T0 + 180000).reached, true);
  const open = { kind: 'WORK', work: 1, distanceM: null, durationS: null, recoveryS: null };
  assert.equal(iv.progress(s, open, T0 + 3600000).reached, false, 'senza misura la chiude l\'atleta');
});

test('the warm-up ends at its metres and waits for START; a repeat goes to its recovery', () => {
  const s = started();
  s.meters = 2003;
  iv.endStep(s, STEPS, T0 + 708000);
  assert.equal(s.phase, 'between', 'il riscaldamento non ha recupero: la carta «fatto» e START');
  assert.deepEqual(s.results[0], { t: 708, m: 2003, r: null });
  iv.next(s, STEPS, T0 + 720000);
  assert.equal(s.phase, 'step');
  assert.equal(s.index, 1);
  assert.equal(s.stepStartM, 2003, 'la serie conta i metri dal suo inizio');
  s.meters = 3004;
  iv.endStep(s, STEPS, T0 + 720000 + 274000);
  assert.equal(s.phase, 'recovery');
  assert.deepEqual(s.results[1], { t: 274, m: 1001, r: null });
});

test('the recovery counts how long it really lasted, past its time too', () => {
  const s = started();
  iv.endStep(s, STEPS, T0 + 600000);
  iv.next(s, STEPS, T0 + 610000);
  iv.endStep(s, STEPS, T0 + 880000);
  assert.equal(iv.recoveryLeftMs(s, STEPS[1], T0 + 880000 + 85000), 5000, 'il bip-bip a cinque secondi');
  assert.equal(iv.recoveryLeftMs(s, STEPS[1], T0 + 880000 + 94000), -4000, 'oltre il recupero, quanto e\' andato oltre');
  iv.next(s, STEPS, T0 + 880000 + 94000);
  assert.equal(s.results[1].r, 94);
  assert.equal(s.index, 2);
});

// Luca, 26/10: «Il recupero mettilo in una riga a parte del blocco, così si può scegliere se a secondi o a distanza come
// per le attività» (V179). Un recupero di 200 m conta i metri del GPS dalla fine della serie, e si salva in secondi.
test('a recovery by distance counts the metres from the end of the repeat, and saves how long it lasted', () => {
  const metres = [{ kind: 'WORK', work: 1, distanceM: 400, durationS: null, recoveryS: null, recoveryM: 200 },
    { kind: 'WORK', work: 2, distanceM: 400, durationS: null, recoveryS: null, recoveryM: null }];
  const s = started();
  s.meters = 402;
  iv.endStep(s, metres, T0 + 90000);
  assert.equal(s.phase, 'recovery', 'un recupero a distanza e\' un recupero');
  assert.equal(s.recStartM, 402);
  s.meters = 580;
  assert.equal(iv.recoveryLeftM(s, metres[0]), 22, 'il bip-bip sotto i venticinque metri');
  assert.ok(iv.recoveryLeftM(s, metres[0]) <= iv.WARN_BEFORE_M);
  s.meters = 612;
  assert.equal(iv.recoveryLeftM(s, metres[0]), -10, 'oltre, quanti metri in piu\'');
  iv.next(s, metres, T0 + 90000 + 75000);
  assert.equal(s.results[0].r, 75, 'si salva quanto e\' durato');
  assert.equal(s.stepStartM, 612);
  assert.ok(iv.DRAFT_KEYS.includes('recStartM'), 'la copia sul telefono tiene da dove contare');
});

test('STOP keeps the set it stopped, and the X of the summary goes back to it', () => {
  const s = started();
  s.meters = 800;
  iv.stop(s, STEPS, T0 + 240000);
  assert.equal(s.phase, 'done');
  assert.deepEqual(s.results[0], { t: 240, m: 800, r: null });
  assert.equal(iv.elapsedMs(s, T0 + 999999), 240000, 'finite, il tempo e\' quello dello STOP');
  assert.equal(iv.undoStop(s), true);
  assert.equal(s.phase, 'step');
  assert.equal(s.results[0], null, 'la serie torna in corso, senza un risultato');
  assert.equal(iv.elapsedMs(s, T0 + 300000), 300000, 'il tempo non si e\' mai fermato');
});

test('a STOP in the recovery keeps the repeat and the recovery so far', () => {
  const s = started();
  iv.endStep(s, STEPS, T0 + 600000);
  iv.next(s, STEPS, T0 + 610000);
  iv.endStep(s, STEPS, T0 + 880000);
  iv.stop(s, STEPS, T0 + 880000 + 30000);
  assert.equal(s.results[1].r, 30);
  assert.equal(s.results[1].t, 270);
});

test('the save body has the keys the server reads, a row per set, and no position', () => {
  const s = started();
  s.meters = 2400.4;
  s.lat = 45.43;
  iv.endStep(s, STEPS, T0 + 600000);
  iv.stop(s, STEPS, T0 + 700000);
  const body = iv.saveBody(s, STEPS, T0 + 701000, false);
  assert.deepEqual(Object.keys(body).sort(), [...iv.SAVE_KEYS].sort());
  assert.equal(body.steps.length, STEPS.length);
  assert.deepEqual(body.steps[2], { t: null, m: null, r: null, g: null }, 'una serie non arrivata e\' vuota (con i giri, V273)');
  assert.equal(body.distanceMeters, 2400);
  assert.equal(body.movingSeconds, 700);
  assert.equal(JSON.stringify(body).includes('45.43'), false);
  const without = iv.saveBody(s, STEPS, T0 + 701000, true);
  assert.equal(without.distanceMeters, null);
  assert.ok(without.steps.every((step) => step.m === null), 'senza distanza, nessuna serie ha metri');
});

/*
 * Il passo delle ripetute (26/12, un allenamento a blocchi registrato in Myono senza il grafico del passo: «Ha gps e tempo
 * registrato deve poterlo fare»): i metri contati, a un punto ogni pochi secondi, con la regola della corsa (run.js
 * addToTrail), nella copia e nel salvataggio. Mai una posizione.
 */
test('the save body carries the trail of the counted metres, and none without the distance', () => {
  const core = require('../../src/main/resources/static/js/run.js');
  const s = started();
  s.lat = 45.43;
  for (let second = 0; second <= 600; second += 5) {
    s.meters = second * 3.3;
    core.addToTrail(s, T0 + second * 1000);
  }
  iv.stop(s, STEPS, T0 + 601000);
  const body = iv.saveBody(s, STEPS, T0 + 602000, false);
  assert.deepEqual(Object.keys(body).sort(), [...iv.SAVE_KEYS].sort());
  assert.equal(body.trailSeconds.length, 121);
  assert.equal(body.trailSeconds[1], 5);
  assert.equal(body.trailMeters[120], Math.min(1980, body.distanceMeters));
  assert.ok(body.trailMeters.every((m, i) => i === 0 || m >= body.trailMeters[i - 1]), 'i metri non tornano indietro');
  assert.equal(JSON.stringify(body).includes('45.43'), false);
  const without = iv.saveBody(s, STEPS, T0 + 602000, true);
  assert.equal(without.trailSeconds, null, 'senza distanza, niente passo');
  assert.equal(without.trailMeters, null);
  assert.ok(iv.DRAFT_KEYS.includes('trail') && iv.DRAFT_KEYS.includes('trailStep'), 'il passo resta nella copia');
});

test('a draft with a broken trail keeps the intervals and drops the trail', () => {
  const s = started();
  s.trail = [[0, 0], [5, 'x']];
  s.lastSeen = T0 + 1000;
  const read = iv.readDraft(JSON.stringify(iv.draftOf(s)), OWNER, PLAN, STEPS.length, T0 + 2000);
  assert.ok(read.draft, 'le ripetute restano');
  assert.equal(read.draft.trail, undefined, 'il passo rotto se ne va');
  s.trail = [[0, 0], [5, 16]];
  assert.deepEqual(iv.readDraft(JSON.stringify(iv.draftOf(s)), OWNER, PLAN, STEPS.length, T0 + 2000).draft.trail,
    [[0, 0], [5, 16]]);
});

test('the draft keeps only numbers and state, and is refused for another athlete or when broken', () => {
  const s = started();
  s.anchor = { lat: 45.43, lon: 10.99 };
  const draft = iv.draftOf(s);
  assert.deepEqual(Object.keys(draft).filter((key) => !iv.DRAFT_KEYS.includes(key)), []);
  assert.equal(JSON.stringify(draft).includes('45.43'), false);
  s.lastSeen = T0 + 1000;
  const text = JSON.stringify(iv.draftOf(s));
  assert.ok(iv.readDraft(text, OWNER, PLAN, STEPS.length, T0 + 2000).draft);
  assert.equal(iv.readDraft(text, 'someone-else', PLAN, STEPS.length, T0 + 2000).forget, true);
  assert.equal(iv.readDraft('{oops', OWNER, PLAN, STEPS.length, T0).forget, true);
  assert.equal(iv.readDraft(text, OWNER, PLAN, STEPS.length, T0 + 49 * 3600 * 1000).forget, true, 'scaduta');
  const other = iv.readDraft(text, OWNER, { ...PLAN, planId: '0190a1b2-c3d4-7e5f-8a9b-000000000000' }, STEPS.length, T0 + 2000);
  assert.equal(other.forget, false, 'le ripetute di un\'altra scheda non si buttano');
  assert.equal(other.otherPlan, PLAN.planId);
  assert.ok(other.draft, 'e si possono riprendere, coi soli totali, se la loro scheda non si apre piu\'');
  const forged = JSON.parse(text);
  forged.planId = '../../logout';
  assert.equal(iv.readDraft(JSON.stringify(forged), OWNER, PLAN, STEPS.length, T0 + 2000).forget, true,
    'un id che non e\' un id non diventa un indirizzo');
  const broken = JSON.parse(text);
  broken.results = [{ t: -3, m: null, r: null }];
  assert.equal(iv.readDraft(JSON.stringify(broken), OWNER, PLAN, STEPS.length, T0 + 2000).forget, true);
});

test('a draft left running and untouched stops where the phone last saw it', () => {
  const s = started();
  s.meters = 900;
  s.lastSeen = T0 + 300000;
  const back = iv.resume(iv.draftOf(s), STEPS, T0 + 3600000, false);
  assert.equal(back.phase, 'done');
  assert.equal(back.stoppedAt, T0 + 300000);
  assert.equal(back.interruptedAt, T0 + 300000);
  assert.deepEqual(back.results[0], { t: 300, m: 900, r: null });
});

test('a plan changed while running saves the totals and no sets', () => {
  const s = started();
  iv.endStep(s, STEPS, T0 + 600000);
  s.lastSeen = T0 + 610000;
  const text = JSON.stringify(iv.draftOf(s));
  const read = iv.readDraft(text, OWNER, { ...PLAN, planPrint: 'ffffffffffffffff' }, STEPS.length, T0 + 611000);
  assert.equal(read.planChanged, true);
  const back = iv.resume(read.draft, STEPS, T0 + 611000, true);
  assert.equal(back.phase, 'done');
  assert.deepEqual(back.results, []);
});

test('the measures read as in the mocks', () => {
  assert.equal(iv.measureText({ kind: 'WORK', distanceM: 1000 }, 'it'), '1000 m'.replace('1000', new Intl.NumberFormat('it').format(1000)));
  assert.equal(iv.measureText({ kind: 'WARMUP', distanceM: 2000 }, 'it'), '2 km');
  assert.equal(iv.measureText({ kind: 'WORK', durationS: 180 }, 'it'), '3:00');
  assert.equal(iv.shortClock(274000), '4:34');
  assert.equal(iv.shortClock(3900000), '1:05:00');
});

test('a timed set ends at its time, even when the script notices it later', () => {
  const timed = [{ kind: 'WORK', work: 1, distanceM: null, durationS: 180, recoveryS: 60 },
    { kind: 'WORK', work: 2, distanceM: null, durationS: 180, recoveryS: null }];
  const s = started();
  iv.endStep(s, timed, T0 + 220000);
  assert.equal(s.results[0].t, 180, 'lo schermo spento non allunga la serie');
  assert.equal(s.recStartMs, T0 + 180000, 'e il recupero parte dalla fine vera');
});

test('the core run.js gives the browser has everything intervals.js reads from it', async () => {
  const fs = await import('node:fs');
  const vm = await import('node:vm');
  const runSource = fs.readFileSync(new URL('../../src/main/resources/static/js/run.js', import.meta.url), 'utf8');
  const ivSource = fs.readFileSync(new URL('../../src/main/resources/static/js/intervals.js', import.meta.url), 'utf8');
  const noop = () => {};
  const doc = { querySelector: () => null, querySelectorAll: () => [], addEventListener: noop,
    documentElement: { getAttribute: () => 'it' } };
  const window = { document: doc, addEventListener: noop, setInterval: noop, localStorage: { getItem: () => null } };
  vm.runInNewContext(runSource, { window, globalThis: window });
  const core = window.myonoRunCore;
  assert.ok(core, 'run.js espone il nucleo nel browser');
  const used = new Set([...ivSource.matchAll(/core\.([A-Za-z_]+)/g)].map((m) => m[1]));
  const missing = [...used].filter((name) => !(name in core));
  assert.deepEqual(missing, [], 'ogni core.X letto da intervals.js');
});

/*
 * L'Hyrox dal vivo (03/12, Luca: «esecuzione live come le ripetute coi blocchi e il tempo che cresce negli esercizi», e il
 * cambio «dentro il blocco dopo»): fra due blocchi senza recupero si va avanti da soli, dall'istante della fine, e una
 * stazione non porta i metri del GPS.
 */
const HYROX = [
  { kind: 'WORK', work: 1, distanceM: 1000, durationS: null, recoveryS: null, byTap: false },
  { kind: 'WORK', work: 2, distanceM: null, durationS: null, recoveryS: null, byTap: true },
  { kind: 'WORK', work: 3, distanceM: 1000, durationS: null, recoveryS: null, byTap: false }
];

test('in a Hyrox the next block starts at once, and the change counts in it', () => {
  const s = started();
  s.meters = 1000;
  iv.endStep(s, HYROX, T0 + 300000);
  iv.flowOn(s, HYROX, true);
  assert.equal(s.phase, 'step', 'nessuna attesa di START');
  assert.equal(s.index, 1);
  assert.equal(s.stepStartMs, T0 + 300000, 'la stazione parte dalla fine della corsa');
  s.meters = 1030;
  iv.endStep(s, HYROX, T0 + 420000);
  assert.equal(s.results[1].t, 120);
  assert.equal(s.results[1].m, null, 'una stazione non ha i metri del GPS');
  const plain = started();
  plain.meters = 1000;
  iv.endStep(plain, HYROX, T0 + 300000);
  iv.flowOn(plain, HYROX, false);
  assert.equal(plain.phase, 'between', 'nelle ripetute si aspetta START');
});

/**
 * Luca, 04/12: «Fai 40 lotto 4». Un AMRAP: la finestra da 12 minuti conta i giri con «Giro completato» e finisce al suo tempo;
 * i blocchi del giro dopo di lei non si eseguono uno per uno, e si salvano con gli stessi giri. Un EMOM: «Fatto» chiude il
 * lavoro e il minuto continua; il minuto dopo parte allo scoccare, e il tempo del minuto è il lavoro.
 */
const WOD = [
  { kind: 'WORK', work: 1, distanceM: null, durationS: 720, recoveryS: null, byTap: true, role: 'AMRAP' },
  { kind: 'WORK', work: 2, distanceM: null, durationS: null, recoveryS: null, byTap: true, role: 'ROUND' },
  { kind: 'WORK', work: 3, distanceM: null, durationS: null, recoveryS: null, byTap: true, role: 'ROUND' },
  { kind: 'WORK', work: 4, distanceM: null, durationS: 60, recoveryS: null, byTap: true, role: 'EMOM' },
  { kind: 'WORK', work: 5, distanceM: null, durationS: 60, recoveryS: null, byTap: true, role: 'EMOM' }
];

test('an AMRAP counts its rounds and skips the blocks of the round; an EMOM rests until the minute is up', () => {
  const s = started();
  iv.lap(s);
  iv.lap(s);
  iv.lap(s);
  assert.equal(iv.isLast(s, WOD), false);
  iv.endStep(s, WOD, T0 + 720000);
  assert.equal(s.results[0].g, 3, 'i giri sulla finestra');
  assert.deepEqual(s.results[1], { t: null, m: null, r: null, g: 3 }, 'e sui blocchi del giro');
  assert.deepEqual(s.results[2], { t: null, m: null, r: null, g: 3 });
  iv.flowOn(s, WOD, true);
  assert.equal(s.index, 3, 'dopo la finestra il minuto, non il giro');
  assert.equal(s.laps, 0, 'i giri ripartono');
  assert.equal(s.stepStartMs, T0 + 720000);

  iv.tapEmom(s, T0 + 762000);
  assert.equal(iv.progress(s, WOD[3], T0 + 770000).reached, false, 'dopo «Fatto» il minuto continua');
  iv.endStep(s, WOD, T0 + 781000);
  assert.equal(s.results[3].t, 42, 'il tempo del minuto è il lavoro');
  iv.flowOn(s, WOD, true);
  assert.equal(s.stepStartMs, T0 + 780000, 'il minuto dopo parte allo scoccare, non quando lo script se ne accorge');
  assert.equal(iv.isLast(s, WOD), true);

  const body = iv.saveBody(s, WOD, T0 + 900000, false);
  assert.deepEqual(body.steps.slice(0, 4).map((step) => step.g), [3, 3, 3, null]);
  assert.deepEqual(Object.keys(body.steps[4]), ['t', 'm', 'r', 'g'], 'ogni serie porta i giri, anche vuoti');
  assert.ok(iv.DRAFT_KEYS.includes('laps') && iv.DRAFT_KEYS.includes('tapAt'), 'i giri e «Fatto» restano nella copia');
});

test('a window that is the last block finishes the workout with its rounds', () => {
  const only = [WOD[0], WOD[1]];
  const s = started();
  assert.equal(iv.isLast(s, only), true, 'dopo la finestra c\'è solo il giro');
  iv.lap(s);
  iv.stop(s, only, T0 + 720000);
  assert.equal(s.results[0].g, 1);
  assert.equal(s.results[1].g, 1);
});

// 04/12, Luca nelle ripetute con l'iPhone in mano: il passo istantaneo ballava fra 4:30 e 7:00 su un 5:00. Il passo della
// serie (i metri dal suo primo tratto diviso il tempo) e' quello su cui ci si regola, e non risente del braccio.
function inASet() {
  const s = started();
  s.phase = 'step';
  s.stepStartMs = T0;
  s.stepStartM = 2000;
  s.meters = 2012;
  iv.noteCounted(s, T0 + 3000);
  return s;
}

test('the pace of the set is its metres over its time, once it has some of both (04/12)', () => {
  const s = inASet();
  assert.equal(iv.stepPace(s, { t: T0 + 13000, meters: 2045 }, T0 + 13000), null, 'ten seconds are not a set pace yet');
  assert.equal(iv.stepPace(s, { t: T0 + 3000, meters: 2012 }, T0 + 30000), null, 'no metres after the first, no pace');
  assert.equal(iv.stepPace(s, { t: T0 + 63000, meters: 2212 }, T0 + 64000), '5:00', '200 m in a minute');
});

test('the metres from before START do not make the set faster (04/12)', () => {
  // Il primo tratto dopo START porta 12 m, di cui quasi tutti corsi prima: il passo parte da lui.
  const s = inASet();
  assert.equal(s.stepFirstT, T0 + 3000);
  assert.equal(s.stepFirstM, 2012);
  s.meters = 2020;
  iv.noteCounted(s, T0 + 6000);
  assert.equal(s.stepFirstT, T0 + 3000, 'only the first one');
  const before = iv.fresh(OWNER, PLAN);
  before.phase = 'step';
  before.stepStartMs = T0;
  iv.noteCounted(before, T0 - 500);
  assert.equal(before.stepFirstT, 0, 'a fix measured before START is not the start of the set');
});

test('the pace of the set is read at the last metre counted, not a second later (04/12)', () => {
  // Il GPS conta un tratto quando supera la sua precisione: fra un tratto e l'altro i metri restano indietro, e il tempo no.
  const s = inASet();
  assert.equal(iv.stepPace(s, { t: T0 + 33000, meters: 2112 }, T0 + 36000), '5:00');
  assert.equal(iv.stepPace(s, { t: T0 + 33000, meters: 2112 }, T0 + 43000), '6:40',
    'standing still for ten seconds the set slows down');
});

test('a plan\'s running test ends the recording at its distance; any other last set waits for STOP', () => {
  const TEST = [{ kind: 'WORK', work: 1, distanceM: 2500, durationS: null, recoveryS: null }];
  const s = started();
  s.meters = 2400;
  assert.equal(iv.endsTheRun(s, TEST, true, T0 + 600000), false, 'non ancora ai 2,5 km');
  s.meters = 2500;
  assert.equal(iv.endsTheRun(s, TEST, true, T0 + 610000), true, '16/12: «da lì rileva il tempo sui 5k»');
  assert.equal(iv.endsTheRun(s, TEST, false, T0 + 610000), false, 'una corsa che non è il test aspetta STOP');

  const other = started();
  other.meters = 1000;
  assert.equal(iv.endsTheRun(other, STEPS, true, T0 + 300000), false, 'solo l\'ultima serie chiude');
});
