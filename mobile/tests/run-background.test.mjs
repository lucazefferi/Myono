import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
const require = createRequire(import.meta.url);
const run = require('../../src/main/resources/static/js/run.js');

/*
 * Lotto 5 (15/10): il GPS della corsa a schermo spento e con un'altra app davanti. Luca: «il gps e il timer delle corse
 * deve funzionare in background anche quando telefono bloccato o altre app avviate come la musica». Il pezzo nativo
 * tiene i punti; gpsSource (run.js) se li fa dare e li passa a onFix in ordine, una volta sola, con il loro istante. Qui
 * con un telefono finto: il pezzo nativo vero non si compila in questa macchina.
 */

const KEY = '0b0b0b0b-0000-4000-8000-000000000001';
const VERONA = { lat: 45.4384, lon: 10.9916 };

/** Un telefono finto: i punti che ha, numerati, e quello che gli si chiede. */
function fakePhone(points) {
  const asked = [];
  const phone = {
    following: true,
    fresh: false,
    refuseStart: false,
    startRunTracking: (o) => { asked.push(['start', o]); return phone.refuseStart ? Promise.reject(new Error('PERMISSION')) : Promise.resolve({ tracking: true, fresh: phone.fresh }); },
    stopRunTracking: (o) => { asked.push(['stop', o]); return Promise.resolve(); },
    runFixes: (o) => {
      asked.push(['fixes', o]);
      if (o.peek) return Promise.resolve({ active: phone.following, fixes: [], more: false });
      const newer = points.filter(p => p.seq > o.after);
      return Promise.resolve({ active: phone.following, fixes: newer.slice(0, 2), more: newer.length > 2 });
    }
  };
  return { phone, asked };
}

function point(seq, meters, t) {
  return { seq, t, lat: VERONA.lat + meters / 111195, lon: VERONA.lon, acc: 5, spd: 3.2 };
}

const settle = () => new Promise(resolve => setTimeout(resolve, 20));

// Ogni sorgente aperta da una prova si ferma alla fine, anche se la prova fallisce: il suo timer terrebbe viva la corsa.
const opened = [];
function source(...args) {
  const gps = run.gpsSource(...args);
  opened.push(gps);
  return gps;
}

function withPhone(phone, body) {
  const before = globalThis.Capacitor;
  const geolocation = globalThis.navigator && globalThis.navigator.geolocation;
  globalThis.Capacitor = phone ? { Plugins: { MyonoHealth: phone } } : undefined;
  let watched = 0;
  Object.defineProperty(globalThis, 'navigator', { configurable: true, value: {
    geolocation: { watchPosition: () => { watched += 1; return 7; }, clearWatch: () => {} } } });
  return Promise.resolve().then(() => body(() => watched)).finally(() => {
    opened.splice(0).forEach(gps => gps.stop(false));
    globalThis.Capacitor = before;
    Object.defineProperty(globalThis, 'navigator', { configurable: true, value: { geolocation } });
  });
}

test('the points kept by the phone arrive in order, once, with their own time, and the last one is remembered', () =>
  withPhone(null, async () => {
    const points = [point(1, 0, 1000), point(2, 10, 4000), point(3, 20, 7000), point(4, 30, 10000), point(5, 40, 13000)];
    const { phone } = fakePhone(points);
    globalThis.Capacitor = { Plugins: { MyonoHealth: phone } };
    const seen = [];
    let remembered = 0;
    const gps = source((position, quiet) => seen.push([position.timestamp, position.coords.accuracy, quiet]),
      () => {}, seq => { remembered = seq; });
    assert.equal(gps.run(KEY, 0), 'phone');
    await settle();
    assert.deepEqual(seen.map(s => s[0]), [1000, 4000, 7000, 10000, 13000], 'all of them, in order, with their time');
    assert.equal(seen[0][2], true, 'the first of a delivery is drawn with the others');
    assert.equal(seen[1][2], false, 'the last of a delivery draws the page');
    assert.equal(remembered, 5);
    gps.pull();
    await settle();
    assert.equal(seen.length, 5, 'a point is never counted twice');
    gps.stop(false);
  }));

test('a page reopened goes on from the last point it counted; a recording started again goes on from the first', () =>
  withPhone(null, async () => {
    const points = [point(1, 0, 1000), point(2, 10, 4000), point(3, 20, 7000)];
    const { phone } = fakePhone(points);
    globalThis.Capacitor = { Plugins: { MyonoHealth: phone } };
    const seen = [];
    let gps = source(position => seen.push(position.timestamp), () => {}, () => {});
    gps.run(KEY, 2);
    await settle();
    assert.deepEqual(seen, [7000]);
    gps.stop(false);

    seen.length = 0;
    phone.fresh = true;
    gps = source(position => seen.push(position.timestamp), () => {}, () => {});
    gps.run(KEY, 2);
    await settle();
    assert.deepEqual(seen, [1000, 4000, 7000], 'the app was closed: the phone started counting again from 1');
    gps.stop(false);
  }));

test('without the native piece, or when it refuses, it is the page GPS as before', () =>
  withPhone(null, async (watched) => {
    let gps = source(() => {}, () => {}, () => {});
    assert.equal(gps.run(KEY, 0), 'page');
    assert.equal(watched(), 1);
    gps.stop(false);

    const { phone } = fakePhone([]);
    phone.refuseStart = true;
    globalThis.Capacitor = { Plugins: { MyonoHealth: phone } };
    gps = source(() => {}, () => {}, () => {});
    assert.equal(gps.run(KEY, 0), 'phone');
    await settle();
    assert.equal(watched(), 2, 'the permission refused: back to the page GPS');
    gps.stop(false);
  }));

test('before start it is always the page GPS, which asks for the permission', () =>
  withPhone(null, async (watched) => {
    const { phone, asked } = fakePhone([]);
    globalThis.Capacitor = { Plugins: { MyonoHealth: phone } };
    const gps = source(() => {}, () => {}, () => {});
    assert.equal(gps.ready(), true);
    assert.equal(watched(), 1);
    assert.equal(asked.length, 0, 'the phone is not asked anything before START');
    gps.stop(false);
  }));

test('leaving the page keeps the phone going; stop forgets only when the run is over', () =>
  withPhone(null, async () => {
    const { phone, asked } = fakePhone([]);
    globalThis.Capacitor = { Plugins: { MyonoHealth: phone } };
    const gps = source(() => {}, () => {}, () => {});
    gps.run(KEY, 0);
    await settle();
    gps.leave();
    assert.equal(asked.filter(a => a[0] === 'stop').length, 0, 'pagehide does not stop the phone');
    gps.stop(false);
    gps.stop(true);
    assert.deepEqual(asked.filter(a => a[0] === 'stop').map(a => a[1]),
      [{ key: KEY, forget: false }, { key: KEY, forget: true }]);
  }));

/*
 * Security audit, 25/12: a run reopened in pause and deleted left the phone's GPS on, because this page had never started it
 * and did not know which run to stop.
 */
test('a page that never started the phone stops it by the key of its run', () =>
  withPhone(null, async () => {
    const { phone, asked } = fakePhone([]);
    globalThis.Capacitor = { Plugins: { MyonoHealth: phone } };
    source(() => {}, () => {}, () => {}).stop(true, KEY);
    assert.deepEqual(asked, [['stop', { key: KEY, forget: true }]]);

    asked.length = 0;
    source(() => {}, () => {}, () => {}).stop(false);
    assert.deepEqual(asked, [], 'without a key there is no run to stop');
  }));

test('a closed page asks whether the phone still follows its run', () =>
  withPhone(null, async () => {
    const { phone } = fakePhone([]);
    globalThis.Capacitor = { Plugins: { MyonoHealth: phone } };
    const gps = source(() => {}, () => {}, () => {});
    const answers = [];
    gps.following(KEY, yes => answers.push(yes));
    phone.following = false;
    gps.following(KEY, yes => answers.push(yes));
    await settle();
    assert.deepEqual(answers, [true, false]);
    globalThis.Capacitor = undefined;
    gps.following(KEY, yes => answers.push(yes));
    assert.deepEqual(answers, [true, false, false], 'without the native piece: no');
  }));

test('the copy on the phone keeps the last point counted, never a position', () => {
  assert.equal(run.DRAFT_KEYS.includes('phoneSeq'), true);
  assert.equal(run.DRAFT_KEYS.some(key => /lat|lon|coord|position/i.test(key)), false);
});

// «I tuoi consensi» (23/10): con il GPS spento la pagina porta data-gps-off, e la sorgente non chiede niente a nessuno -
// ne' al GPS della pagina ne' al telefono. Si corre a tempo.
test('a GPS switched off in the consents page asks neither the page nor the phone for a position', () =>
  withPhone(null, async (watched) => {
    const { phone, asked } = fakePhone([point(1, 0, 1000)]);
    globalThis.Capacitor = { Plugins: { MyonoHealth: phone } };
    const document = globalThis.document;
    globalThis.document = { querySelector: (selector) => selector === '[data-gps-off]' ? {} : null };
    try {
      const gps = source(() => {}, () => {}, () => {});
      assert.equal(gps.off, true);
      assert.equal(gps.ready(), false, 'the page GPS is not watched before the start');
      assert.equal(gps.run(KEY, 0), 'none', 'nor the phone once the run starts');
      await settle();
      assert.equal(watched(), 0);
      assert.deepEqual(asked, [['stop', { key: KEY, forget: true }]],
        'a run started before the switch: the phone is told to stop following it');
    } finally {
      globalThis.document = document;
    }
  }));
