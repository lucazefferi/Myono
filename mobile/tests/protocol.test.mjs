import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
const require = createRequire(import.meta.url);
const { validateResult, validateWorkoutResult, validateSleepResult, validateEnergyResult, withEnergy, withTimeout,
  dueForAutoSync, stamped, AUTO_WINDOW_MS, workoutBatches, readsOn, askedOf, readOrder, validateHeartRateResult,
  validateHeartDaysResult, validateWorkoutSeriesResult, thinSeries, SERIES_BYTES,
  seriesToRead, seriesFailure, SERIES_PER_READ, MOST_HEART_POINTS, BRANDS } = require('../../src/main/resources/static/js/health-sync.js');
const windows = [{ date: '2026-09-14' }, { date: '2026-09-15' }];

test('missing HealthKit read access is not turned into a zero step count', () => {
  assert.deepEqual(validateResult({ version: 1, provider: 'HEALTHKIT', days: [] }, 'HEALTHKIT', windows), []);
});

test('accepts zero when the platform actually returned it, stripping unexpected fields', () => {
  assert.deepEqual(validateResult({ version: 1, provider: 'HEALTH_CONNECT',
    days: [{ date: '2026-09-14', steps: 0, userId: 'injected' }] }, 'HEALTH_CONNECT', windows),
  [{ date: '2026-09-14', steps: 0 }]);
});

test('the day\'s calories travel with the steps when they are whole numbers in range, and are left out otherwise', () => {
  assert.deepEqual(validateResult({ version: 1, provider: 'HEALTHKIT',
    days: [{ date: '2026-09-14', steps: 4587, activeKcal: 420, basalKcal: 1350 }] }, 'HEALTHKIT', windows),
  [{ date: '2026-09-14', steps: 4587, activeKcal: 420, basalKcal: 1350 }]);
  for (const bad of [-1, 20001, 1.5, '420', null, NaN]) {
    assert.deepEqual(validateResult({ version: 1, provider: 'HEALTHKIT',
      days: [{ date: '2026-09-14', steps: 10, activeKcal: bad, basalKcal: 10001 }] }, 'HEALTHKIT', windows),
    [{ date: '2026-09-14', steps: 10 }]);
  }
});

// Le calorie hanno la loro lettura e il loro popup, come passi, sonno e allenamenti (Luca, 20/10 sera): arrivano da
// readEnergy, si validano come i passi e si uniscono ai giorni dei passi prima di mandarli.
test('the day\'s calories come from their own read, are validated like the steps and join the step days', () => {
  const energy = validateEnergyResult({ version: 1, provider: 'HEALTHKIT', days: [
    { date: '2026-09-14', activeKcal: 420, basalKcal: 1350 },
    { date: '2026-09-15', activeKcal: 1.5, basalKcal: 1200 }] }, 'HEALTHKIT', windows);
  assert.deepEqual(energy, [{ date: '2026-09-14', activeKcal: 420, basalKcal: 1350 },
    { date: '2026-09-15', basalKcal: 1200 }]);
  assert.deepEqual(withEnergy([{ date: '2026-09-14', steps: 4587 }, { date: '2026-09-15', steps: 10 }], energy),
    [{ date: '2026-09-14', steps: 4587, activeKcal: 420, basalKcal: 1350 },
     { date: '2026-09-15', steps: 10, basalKcal: 1200 }]);
  assert.deepEqual(withEnergy([{ date: '2026-09-14', steps: 5 }], []), [{ date: '2026-09-14', steps: 5 }],
    'senza calorie i passi partono com\'erano');
  for (const bad of [null, { version: 2, provider: 'HEALTHKIT', days: [] },
    { version: 1, provider: 'HEALTH_CONNECT', days: [] },
    { version: 1, provider: 'HEALTHKIT', days: [{ date: '2020-01-01', activeKcal: 1 }] },
    { version: 1, provider: 'HEALTHKIT', days: [{ date: '2026-09-14' }, { date: '2026-09-14' }] }]) {
    assert.throws(() => validateEnergyResult(bad, 'HEALTHKIT', windows));
  }
});

test('rejects mismatched versions/providers, duplicate days, unrequested dates and invalid counts', () => {
  const good = { version: 1, provider: 'HEALTHKIT', days: [{ date: '2026-09-14', steps: 1234 }] };
  const bad = [null, { ...good, version: 2 }, { ...good, provider: 'HEALTH_CONNECT' },
    { ...good, days: [...good.days, ...good.days] },
    ...[-1, 200001, 1.5, '1234', null, NaN].map(steps => ({ ...good, days: [{ date: '2026-09-14', steps }] })),
    { ...good, days: [{ date: '2020-01-01', steps: 1234 }] }];
  for (const value of bad) assert.throws(() => validateResult(value, 'HEALTHKIT', windows));
});

test('a hung native bridge releases the UI through a bounded timeout', async () => {
  await assert.rejects(withTimeout(new Promise(() => {}), 10), /TIMEOUT/);
  assert.equal(await withTimeout(Promise.resolve('ok'), 100), 'ok');
});

const workoutWindow = { start: '2026-08-16T12:00:00Z', end: '2026-09-15T12:00:00Z' };
const workout = {
  externalId: 'e5c66a8d-3aa2-4e96-924f-065e6c21d741',
  title: 'Lunch run',
  startTime: '2026-09-14T10:00:00Z', endTime: '2026-09-14T10:45:00Z',
  sportType: 'RUNNING', movingTimeSeconds: 2600, distanceMeters: 10000.5,
  averageHeartRate: 150, maxHeartRate: 178, averagePowerWatts: 275,
  maxPowerWatts: 510, averageCadenceSpm: 172.4, elevationGainMeters: 85.2,
  calories: 680
};

test('accepts a bounded workout summary and strips unrecognised native fields', () => {
  const input = { version: 1, provider: 'HEALTHKIT', workouts: [{ ...workout, route: [[1, 2]], userId: 'x' }] };
  assert.deepEqual(validateWorkoutResult(input, 'HEALTHKIT', workoutWindow), [workout]);
});

// Scan S-164: il server non teneva l'app d'origine ne' l'ora dell'ultima modifica. Un plugin di prima
// li manda ancora, e la pagina non li passa.
test('the source app and the modification time do not leave the page', () => {
  const input = { version: 1, provider: 'HEALTHKIT', workouts: [{ ...workout,
    originalAppId: 'com.example.watch', providerModifiedAt: '2026-09-14T11:00:00Z' }] };
  assert.deepEqual(validateWorkoutResult(input, 'HEALTHKIT', workoutWindow), [workout]);
});

// La marca dell'app che ha registrato l'allenamento (05/12, Luca: «Etichetta myono+salute o myono+garmin, myono+suunto
// ecc»): passa solo una chiave dell'elenco chiuso; il nome dell'app, o una chiave che non c'e', restano sul telefono, e
// l'allenamento entra lo stesso.
test('a known brand travels with the workout, and anything else stays on the phone', () => {
  for (const brand of BRANDS) {
    assert.deepEqual(validateWorkoutResult({ version: 1, provider: 'HEALTHKIT', workouts: [{ ...workout, brand }] },
      'HEALTHKIT', workoutWindow), [{ ...workout, brand }]);
  }
  for (const brand of ['com.garmin.connect.mobile', 'GARMIN', 'nike', '', 1, null]) {
    assert.deepEqual(validateWorkoutResult({ version: 1, provider: 'HEALTHKIT', workouts: [{ ...workout, brand }] },
      'HEALTHKIT', workoutWindow), [workout]);
  }
});

// Il battito di un allenamento (05/12, Luca: «Battito e grafici da Salute strada A»): coppie di secondi e battiti, al piu'
// 3.600; un punto fuori misura resta fuori da solo, una risposta che non e' del telefono giusto e' un rifiuto.
test('the heart rate of a workout keeps its good points and refuses what is not the phone\'s answer', () => {
  const answer = { version: 1, provider: 'HEALTHKIT', offsets: [0, 5, 5, 10, 20, 2701, 30, 40],
    heartRate: [120, 125, 126, 300, 130.5, 140, 'x', 150] };
  assert.deepEqual(validateHeartRateResult(answer, 'HEALTHKIT', workout),
    { offsets: [0, 5, 40], heartRate: [120, 125, 150] }, 'doppioni, impossibili, fuori dall\'allenamento: via');
  assert.equal(MOST_HEART_POINTS, 3600);
  const many = Array.from({ length: MOST_HEART_POINTS + 1 }, (_, i) => i);
  for (const bad of [null, { ...answer, version: 2 }, { ...answer, provider: 'HEALTH_CONNECT' },
    { ...answer, heartRate: [120] }, { ...answer, offsets: 'x' },
    { ...answer, offsets: many, heartRate: many.map(() => 120) }]) {
    assert.throws(() => validateHeartRateResult(bad, 'HEALTHKIT', workout));
  }
});

// Ogni serie dell'allenamento (13/12, Luca: «tutti quei grafici [...] da Salute o da Health Connect»), da qualunque
// dispositivo: un valore fuori misura diventa un buco, un punto senza niente esce, una serie vuota non si manda, gli
// interi si arrotondano (il server vuole interi veri), e tutto sta nei byte di una richiesta.
test('every series of a workout keeps its readings, turns the impossible into gaps and fits a request', () => {
  const answer = { version: 1, provider: 'HEALTH_CONNECT', offsets: [0, 5, 5, 10, 15, 2701],
    heartRate: [120.4, 300, 121, null, null, 130], speed: [3.1, 3.2, 3.3, null, null, 3.4],
    power: [null, null, null, null, null, null], altitude: [210.5, 211, 211, 212, null, 213],
    groundContact: [240.6, 'x', 250, 255, null, 260] };
  assert.deepEqual(validateWorkoutSeriesResult(answer, 'HEALTH_CONNECT', workout), {
    offsets: [0, 5, 10], heartRate: [120, null, null], speed: [3.1, 3.2, null], altitude: [210.5, 211, 212],
    groundContact: [241, null, 255] }, 'il doppione, il punto vuoto e quello fuori dall\'allenamento escono; la potenza vuota non va');
  assert.deepEqual(validateWorkoutSeriesResult({ version: 1, provider: 'HEALTHKIT', offsets: [] }, 'HEALTHKIT', workout),
    { offsets: [] }, 'niente trovato: si manda vuoto, e il server lo scrive');
  for (const bad of [null, { ...answer, version: 2 }, { ...answer, provider: 'HEALTHKIT' },
    { ...answer, speed: [1] }, { ...answer, offsets: 'x' }]) {
    assert.throws(() => validateWorkoutSeriesResult(bad, 'HEALTH_CONNECT', workout));
  }
  const n = 3600;
  const long = { offsets: Array.from({ length: n }, (_, i) => i * 2), heartRate: Array(n).fill(150),
    speed: Array(n).fill(3.456789), altitude: Array(n).fill(1234.56789), distance: Array.from({ length: n }, (_, i) => i * 7.123456) };
  const thin = thinSeries(long, 3600, SERIES_BYTES);
  assert.ok(new TextEncoder().encode(JSON.stringify(thin)).length <= SERIES_BYTES, 'sta nei byte');
  assert.equal(thin.offsets[thin.offsets.length - 1], (n - 1) * 2, 'l\'ultimo punto resta');
  assert.ok(thin.offsets.length < n && thin.offsets.length === thin.heartRate.length);
});

test('only the workouts the server asked for are read, newest first and a few per read', () => {
  const at = (id, end) => ({ ...workout, externalId: id, endTime: end });
  const sent = [at('a', '2026-09-10T10:45:00Z'), at('b', '2026-09-14T10:45:00Z'), at('c', '2026-09-12T10:45:00Z'),
    at('d', '2026-09-13T10:45:00Z'), at('e', '2026-09-11T10:45:00Z')];
  assert.deepEqual(seriesToRead(sent, ['a', 'b', 'c', 'd', 'zzz', '../x'], SERIES_PER_READ).map(w => w.externalId),
    ['b', 'd', 'c']);
  assert.deepEqual(seriesToRead(sent, undefined, 3), [], 'un server di prima non chiede niente');
});

test('a read that stops on the phone tells the server why, with no readings', () => {
  const body = { ticket: 't', consent: true, provider: 'HEALTHKIT', externalId: 'a', offsets: [0], heartRate: [120] };
  assert.deepEqual(seriesFailure(body, 'PERMISSION'),
    { ticket: 't', consent: true, provider: 'HEALTHKIT', externalId: 'a', offsets: [], failed: 'PERMISSION' });
  assert.equal(seriesFailure(body, 'not a code').failed, 'ERROR');
});

test('rejects unsafe, duplicate, contradictory and out-of-window workouts', () => {
  const good = { version: 1, provider: 'HEALTH_CONNECT', workouts: [workout] };
  const bad = [
    { ...good, version: 2 }, { ...good, provider: 'HEALTHKIT' },
    { ...good, workouts: [workout, workout] },
    { ...good, workouts: [{ ...workout, externalId: '../escape' }] },
    { ...good, workouts: [{ ...workout, startTime: '2020-01-01T00:00:00Z' }] },
    { ...good, workouts: [{ ...workout, movingTimeSeconds: 999999 }] },
    { ...good, workouts: [{ ...workout, averageHeartRate: 190, maxHeartRate: 180 }] },
    { ...good, workouts: [{ ...workout, distanceMeters: '10000.5' }] },
    { ...good, workouts: [{ ...workout, calories: 1.5 }] },
    { ...good, truncated: true }
  ];
  for (const value of bad) assert.throws(() =>
    validateWorkoutResult(value, 'HEALTH_CONNECT', workoutWindow));
});

// ---------------------------------------------------------------------------
// Dentro la finestra ci sta l'inizio, non anche la fine.
//
// Riferito guardando Health Connect: una camminata dalle 10:27 alle 10:57, con la lettura chiesta
// alle 10:42, veniva scartata in silenzio perché finiva dopo il fondo della finestra. Stessa sorte
// per una sessione ancora in corso. La domanda che la finestra pone è «negli ultimi trenta
// giorni», e a quella risponde l'inizio.

test('un allenamento non ancora finito non entra: arriva intero alla lettura dopo', () => {
  const bad = [
    // Cominciato dentro la finestra ma finisce dopo il fondo: e' ancora in corso, oppure lo ha
    // scritto un'app avanti con l'orologio. Importarlo adesso vorrebbe dire prendere durata e
    // distanza di meta' lavoro, e poi doverle correggere.
    { ...workout, startTime: '2026-09-15T11:50:00Z', endTime: '2026-09-15T12:20:00Z',
      movingTimeSeconds: 1500 },
    // Comincia dopo il fondo: non e' "negli ultimi trenta giorni", e' domani.
    { ...workout, startTime: '2026-09-15T12:30:00Z', endTime: '2026-09-15T13:00:00Z' },
    // Finito dentro la finestra ma lungo otto giorni: il tetto sulla durata resta.
    { ...workout, startTime: '2026-09-07T11:00:00Z', endTime: '2026-09-15T11:00:00Z' }
  ];
  for (const one of bad) {
    assert.throws(() => validateWorkoutResult(
      { version: 1, provider: 'HEALTHKIT', workouts: [one] }, 'HEALTHKIT', workoutWindow));
  }
});

// ---------------------------------------------------------------------------
// La sincronizzazione all'apertura.
//
// Tre condizioni scritte una volta sola e provate eseguendole, perché la prima è una regola e non
// un risparmio: senza consenso registrato l'app non legge di nascosto. Sulla home non c'è nessuna
// conferma da mostrare e nessuno che la guardi, quindi «non è ancora il momento» e «non me l'hanno
// permesso» devono avere la stessa risposta e ragioni diverse.

test('senza consenso registrato aprire l\'app non legge niente', () => {
  const now = Date.parse('2026-09-21T10:00:00Z');
  assert.equal(dueForAutoSync(false, NaN, now), false);
  assert.equal(dueForAutoSync(false, now - 10 * AUTO_WINDOW_MS, now), false);
});

test('con il consenso e nessuna lettura mai fatta, aprire legge', () => {
  const now = Date.parse('2026-09-21T10:00:00Z');
  for (const never of [NaN, 0, undefined, null]) {
    assert.equal(dueForAutoSync(true, Number(never), now), true);
  }
});

test('una lettura dentro la finestra non ne fa partire un\'altra, appena fuori sì', () => {
  const now = Date.parse('2026-09-21T10:00:00Z');
  assert.equal(dueForAutoSync(true, now, now), false);
  assert.equal(dueForAutoSync(true, now - AUTO_WINDOW_MS, now), false);
  assert.equal(dueForAutoSync(true, now - AUTO_WINDOW_MS - 1, now), true);
});

// La lettura parte a ogni apertura dell'app (Davide e Luca, 20/10: «La lettura ovviamente deve farla ogni volta che un
// utente apre l'app»). Era un quarto d'ora: chi riapriva l'app dopo dieci minuti non vedeva niente di nuovo. Resta un
// minuto, il margine contro due letture per la stessa apertura (la pagina e il ritorno in primo piano insieme) e contro il
// tetto del server, dodici richieste al minuto per atleta, tre per lettura.
test('aprire l\'app legge ogni volta: tre minuti dopo la lettura di prima ne parte un\'altra', () => {
  const now = Date.parse('2026-10-20T20:00:00Z');
  assert.equal(dueForAutoSync(true, now - 3 * 60 * 1000, now), true);
  assert.ok(AUTO_WINDOW_MS <= 60 * 1000, 'al più un minuto di margine');
  assert.ok(AUTO_WINDOW_MS >= 30 * 1000, 'e almeno mezzo, per il tetto del server');
});

test('l\'ultima lettura si scrive con due cifre, anche a gennaio e a mezzanotte', () => {
  assert.equal(stamped(new Date(2026, 0, 5, 0, 7).getTime()), '05/01 00:07');
  assert.equal(stamped(new Date(2026, 11, 31, 23, 59).getTime()), '31/12 23:59');
});

// ---------------------------------------------------------------------------
// Le notti: stesso contratto dei passi, e le date sono quelle delle finestre del sonno.

const nightWindows = [{ date: '2026-09-20' }, { date: '2026-09-21' }];

test('accetta le notti chieste e butta via i campi che non ha chiesto', () => {
  const input = { version: 1, provider: 'HEALTH_CONNECT',
    nights: [{ date: '2026-09-21', minutes: 440, stages: ['deep'], userId: 'x' }] };
  assert.deepEqual(validateSleepResult(input, 'HEALTH_CONNECT', nightWindows),
    [{ date: '2026-09-21', minutes: 440 }]);
});

test('zero minuti e una notte assente sono due cose diverse, e nessuna e un errore', () => {
  assert.deepEqual(validateSleepResult(
    { version: 1, provider: 'HEALTHKIT', nights: [] }, 'HEALTHKIT', nightWindows), []);
  assert.deepEqual(validateSleepResult(
    { version: 1, provider: 'HEALTHKIT', nights: [{ date: '2026-09-21', minutes: 0 }] },
    'HEALTHKIT', nightWindows), [{ date: '2026-09-21', minutes: 0 }]);
});

test('rifiuta versioni, sorgenti, notti ripetute, date non chieste e durate impossibili', () => {
  const good = { version: 1, provider: 'HEALTHKIT', nights: [{ date: '2026-09-21', minutes: 440 }] };
  const bad = [null, { ...good, version: 2 }, { ...good, provider: 'HEALTH_CONNECT' },
    { ...good, nights: [...good.nights, ...good.nights] },
    { ...good, nights: [{ date: '2026-01-01', minutes: 440 }] },
    ...[-1, 1201, 7.5, '440', null, NaN].map(minutes =>
      ({ ...good, nights: [{ date: '2026-09-21', minutes }] }))];
  for (const value of bad) {
    assert.throws(() => validateSleepResult(value, 'HEALTHKIT', nightWindows));
  }
});

// ---------------------------------------------------------------------------
// I lap dal telefono.
//
// Luca, 25/09: «I lap servono assolutamente anche con healthkit e connect». Il plugin li manda con
// l'allenamento; la pagina tiene solo i due campi che il server conosce, e una lista che non torna la
// lascia fuori intera senza perdere l'allenamento: un lap sbagliato non vale un allenamento perso.

const laps = [{ elapsedSeconds: 317.7, distanceMeters: 1000 }, { elapsedSeconds: 309.8 }];

test('i lap passano, con i soli campi che il server conosce', () => {
  const input = { version: 1, provider: 'HEALTH_CONNECT', workouts: [{ ...workout,
    laps: laps.map(lap => ({ ...lap, startTime: '2026-09-14T10:00:00Z', heartRate: 150 })) }] };
  assert.deepEqual(validateWorkoutResult(input, 'HEALTH_CONNECT', workoutWindow), [{ ...workout, laps }]);
});

test('una lista di lap che non torna resta fuori, e l\'allenamento entra lo stesso', () => {
  const bad = [
    'non una lista', [], [null], [{ elapsedSeconds: '317.7' }], [{ elapsedSeconds: 0 }],
    [{ elapsedSeconds: 60, distanceMeters: -1 }], [{ distanceMeters: 1000 }],
    Array.from({ length: 501 }, () => ({ elapsedSeconds: 1 })),
    // Più lunghi dell'allenamento (45 minuti): due lap da mezz'ora non ci stanno.
    [{ elapsedSeconds: 1800 }, { elapsedSeconds: 1800 }]
  ];
  for (const one of bad) {
    const read = validateWorkoutResult({ version: 1, provider: 'HEALTHKIT',
      workouts: [{ ...workout, laps: one }] }, 'HEALTHKIT', workoutWindow);
    assert.deepEqual(read, [workout], JSON.stringify(one).slice(0, 60));
  }
});

// Un invio sta sotto i 64 KiB del server (HealthRequestFilter.MAX_WORKOUT_BYTES) e sotto i cento
// allenamenti: con i lap, cento riepiloghi possono non starci più.
test('gli invii si dividono per numero e per peso, nell\'ordine', () => {
  const many = Array.from({ length: 250 }, (_, i) => ({ externalId: 'w' + i }));
  const byCount = workoutBatches(many);
  assert.deepEqual(byCount.map(b => b.length), [100, 100, 50]);
  assert.deepEqual(byCount.flat(), many);

  const lapsOfAMarathon = Array.from({ length: 43 }, () => ({ elapsedSeconds: 299.9, distanceMeters: 1000 }));
  const heavy = Array.from({ length: 100 }, (_, i) => ({ ...workout, externalId: 'm' + i,
    title: 'Maratona è già finita', laps: lapsOfAMarathon }));
  const byWeight = workoutBatches(heavy);
  assert.ok(byWeight.length > 1, 'cento maratone con i lap non stanno in un invio');
  for (const batch of byWeight) {
    const body = JSON.stringify({ ticket: 'x'.repeat(36), consent: true, provider: 'HEALTH_CONNECT',
      workouts: batch });
    assert.ok(new TextEncoder().encode(body).length <= 65536, 'un invio sta nei 64 KiB');
  }
  assert.deepEqual(byWeight.flat(), heavy);
});

// «I tuoi consensi» (23/10): una lettura spenta non si chiede al telefono, e le calorie stanno dentro ai giorni dei passi.
test('a reading switched off in the consents page is not asked of the phone', () => {
  const all = readsOn(undefined);
  assert.deepEqual([all.steps, all.energy, all.sleep, all.heart, all.workouts, all.any], [true, true, true, true, true, true]);
  const noEnergy = readsOn('energy');
  assert.equal(noEnergy.steps, true);
  assert.equal(noEnergy.energy, false, 'calories off, steps still read');
  const noSteps = readsOn('steps location');
  assert.equal(noSteps.steps, false);
  assert.equal(noSteps.energy, false, 'calories ride the steps: without them there is no day to put them in');
  assert.equal(noSteps.sleep, true);
  assert.equal(readsOn('steps sleep heart workouts').any, false, 'everything off: no read starts');
  assert.equal(readsOn('location').any, true, 'the GPS is not a reading of this script');
});

// Un consenso per lettura (25/10): si legge solo quello che il server dice concesso e acceso.
test('only what the server says is consented and on is asked of the phone', () => {
  const sleepOnly = readsOn('', ['sleep']);
  assert.deepEqual([sleepOnly.steps, sleepOnly.energy, sleepOnly.sleep, sleepOnly.workouts, sleepOnly.any],
    [false, false, true, false, true]);
  const stepsNoEnergy = readsOn('', ['steps', 'workouts']);
  assert.equal(stepsNoEnergy.steps, true);
  assert.equal(stepsNoEnergy.energy, false, 'calories without their consent are not asked');
  assert.equal(readsOn('', ['energy']).energy, false, 'calories ride the steps');
  assert.equal(readsOn('', []).any, false, 'nothing consented: no read starts');
  assert.equal(readsOn('sleep', ['sleep', 'steps']).sleep, false, 'switched off on this page wins over a stale list');
});

// Un foglio solo per i permessi (23/11, Luca: «non è accettabile un processo così lento e macchinoso sopratutto al primo
// accesso»): ogni lettura porta al telefono l'elenco di tutto quello che questa lettura chiederà, e il telefono chiede
// i permessi insieme. Solo quello che è concesso e acceso: una lettura spenta non si chiede nemmeno qui.
test('every read carries the whole list of what this sync will ask, and nothing switched off', () => {
  assert.deepEqual(askedOf(readsOn('', ['steps', 'energy', 'sleep', 'workouts'])), ['steps', 'energy', 'sleep', 'workouts']);
  assert.deepEqual(askedOf(readsOn('sleep', ['steps', 'energy', 'sleep', 'workouts'])), ['steps', 'energy', 'workouts']);
  assert.deepEqual(askedOf(readsOn('', ['sleep'])), ['sleep']);
  assert.deepEqual(askedOf(readsOn('', [])), []);
});

// Una lettura interrotta riparte da dove si era fermata (23/11): Davide è passato ai consensi mentre si leggeva il sonno,
// la pagina nuova ha ricominciato dai passi, e il sonno non è arrivato mai. Prima la lettura finita da più tempo.
test('an interrupted sync starts again from the reading it did not finish', () => {
  assert.deepEqual(readOrder({}), ['steps', 'sleep'], 'never read: the steps first, they are the quick answer');
  assert.deepEqual(readOrder({ steps: 1000 }), ['sleep', 'steps'], 'the steps arrived, the sleep never did');
  assert.deepEqual(readOrder({ steps: 1000, sleep: 2000 }), ['steps', 'sleep']);
  assert.deepEqual(readOrder({ steps: 1000, sleep: 1000 }), ['steps', 'sleep'],
    'both finished in the same sync carry its instant: the next one is the usual order again');
  assert.deepEqual(readOrder({ steps: 3000, sleep: 2000 }), ['sleep', 'steps']);
  assert.deepEqual(readOrder({ steps: 'x', sleep: -5 }), ['steps', 'sleep'], 'what is stored is not believed');
  assert.deepEqual(readOrder(null), ['steps', 'sleep']);
});

// 27/11, Davide: «iPhone ma anche Android deve sincronizzare immediatamente!». La lettura automatica rileggeva gli allenamenti
// solo ogni mezz'ora, e l'allenamento appena arrivato in Salute dal Garmin aspettava il bottone. Ora la lettura breve chiede le
// ultimi 7 giorni (come passi e sonno), dentro la finestra del server.
test('la lettura breve chiede gli allenamenti degli ultimi 7 giorni, dentro la finestra del server', () => {
  const { recentWorkoutWindow, RECENT_WORKOUTS_MS } = require('../../src/main/resources/static/js/health-sync.js');
  const end = '2026-11-27T19:00:00Z';
  const recent = recentWorkoutWindow({ start: '2026-10-28T19:00:00Z', end });
  assert.equal(recent.end, end);
  assert.equal(Date.parse(end) - Date.parse(recent.start), RECENT_WORKOUTS_MS);
  assert.equal(RECENT_WORKOUTS_MS, 7 * 24 * 3600 * 1000, 'i giorni di passi e sonno');
  const short = recentWorkoutWindow({ start: '2026-11-25T10:00:00Z', end });
  assert.equal(short.start, '2026-11-25T10:00:00.000Z', 'mai prima dell\'inizio del server');
  assert.equal(recentWorkoutWindow({ start: 'x', end }), null);
  assert.equal(recentWorkoutWindow({ start: end, end }), null);
  assert.equal(recentWorkoutWindow(null), null);
  assert.ok(validateWorkoutResult({ version: 1, provider: 'HEALTHKIT', workouts: [] }, 'HEALTHKIT', recent),
    'la pagina sa validare quello che arriva dalla finestra breve');
});

// Il battito a riposo e la HRV di ogni giorno (09/12): una lettura sua, spenta e concessa come le altre, chiesta per ultima
// (un'app di prima legge solo i primi quattro nomi), e una risposta che si controlla prima di mandarla.
test('the heart of each day is its own reading, asked last', () => {
  assert.equal(readsOn('', ['heart']).heart, true);
  assert.equal(readsOn('', ['heart']).any, true);
  assert.equal(readsOn('heart', ['heart']).heart, false, 'switched off on this page');
  assert.equal(readsOn('', ['steps']).heart, false, 'not consented');
  assert.deepEqual(askedOf(readsOn('', ['heart', 'steps', 'energy', 'sleep', 'workouts'])),
    ['steps', 'energy', 'sleep', 'workouts', 'heart']);
});

test('a heart answer from the phone is checked before it is sent', () => {
  const days = [{ date: '2026-09-14', restingBpm: 52, hrvMs: 61 }, { date: '2026-09-15', hrvMs: 40 }];
  assert.deepEqual(validateHeartDaysResult({ version: 1, provider: 'HEALTHKIT', days }, 'HEALTHKIT', windows), days);
  assert.deepEqual(validateHeartDaysResult({ version: 1, provider: 'HEALTHKIT', days: [{ date: '2026-09-14' }] },
    'HEALTHKIT', windows), [], 'a day with nothing is not sent');
  for (const bad of [
    { version: 1, provider: 'HEALTH_CONNECT', days },
    { version: 1, provider: 'HEALTHKIT', days: [{ date: '2026-01-01', restingBpm: 50 }] },
    { version: 1, provider: 'HEALTHKIT', days: [{ date: '2026-09-14', restingBpm: 50 }, { date: '2026-09-14', hrvMs: 50 }] },
    { version: 1, provider: 'HEALTHKIT', days: [{ date: '2026-09-14', restingBpm: 131 }] },
    { version: 1, provider: 'HEALTHKIT', days: [{ date: '2026-09-14', restingBpm: 52.5 }] },
    { version: 1, provider: 'HEALTHKIT', days: [{ date: '2026-09-14', hrvMs: 0 }] },
    { version: 1, provider: 'HEALTHKIT', days: [{ date: '2026-09-14', hrvMs: '61' }] }]) {
    assert.throws(() => validateHeartDaysResult(bad, 'HEALTHKIT', windows), /INVALID/, JSON.stringify(bad));
  }
});

// ---------------------------------------------------------------------------
// The heart rate in twelve bands of two hours and the stages of the night (15/12). A list that does not hold is left out whole,
// and the day or the night keeps the rest: a wrong band is not worth a lost resting heart rate.

const bands = [null, { min: 47, max: 55 }, ...Array(10).fill({ min: 50, max: 108 })];

test('the twelve bands travel with the day, and a day with only them is sent', () => {
  assert.deepEqual(validateHeartDaysResult({ version: 1, provider: 'HEALTHKIT',
    days: [{ date: '2026-09-14', restingBpm: 51, bands }] }, 'HEALTHKIT', windows),
  [{ date: '2026-09-14', restingBpm: 51, bands }]);
  assert.deepEqual(validateHeartDaysResult({ version: 1, provider: 'HEALTHKIT',
    days: [{ date: '2026-09-14', bands }] }, 'HEALTHKIT', windows), [{ date: '2026-09-14', bands }]);
});

test('bands that do not hold are left out, and the resting heart rate stays', () => {
  for (const wrong of [bands.slice(1), [{ min: 60, max: 50 }, ...bands.slice(1)], [{ min: 20, max: 50 }, ...bands.slice(1)],
    [{ min: 50, max: 251 }, ...bands.slice(1)], [{ min: 50.5, max: 60 }, ...bands.slice(1)], Array(12).fill(null), 'bands']) {
    assert.deepEqual(validateHeartDaysResult({ version: 1, provider: 'HEALTHKIT',
      days: [{ date: '2026-09-14', restingBpm: 51, bands: wrong }] }, 'HEALTHKIT', windows),
    [{ date: '2026-09-14', restingBpm: 51 }], JSON.stringify(wrong));
  }
});

test('the stages travel with the night, in order, and a list that does not hold is left out with the minutes kept', () => {
  const stages = [{ stage: 'CORE', from: 315, to: 340 }, { stage: 'DEEP', from: 340, to: 385 }, { stage: 'AWAKE', from: 390, to: 395 }];
  assert.deepEqual(validateSleepResult({ version: 1, provider: 'HEALTHKIT',
    nights: [{ date: '2026-09-21', minutes: 75, stages }] }, 'HEALTHKIT', nightWindows),
  [{ date: '2026-09-21', minutes: 75, stages }]);
  for (const wrong of [[{ stage: 'LIGHT', from: 1, to: 2 }], [{ stage: 'REM', from: 10, to: 10 }], [{ stage: 'REM', from: 10, to: 1081 }],
    [{ stage: 'REM', from: 10, to: 20 }, { stage: 'CORE', from: 15, to: 30 }], [{ stage: 'REM', from: -1, to: 20 }],
    Array(241).fill(0).map((_, i) => ({ stage: 'CORE', from: i * 2, to: i * 2 + 1 }))]) {
    assert.deepEqual(validateSleepResult({ version: 1, provider: 'HEALTHKIT',
      nights: [{ date: '2026-09-21', minutes: 75, stages: wrong }] }, 'HEALTHKIT', nightWindows),
    [{ date: '2026-09-21', minutes: 75 }], JSON.stringify(wrong).slice(0, 80));
  }
});
