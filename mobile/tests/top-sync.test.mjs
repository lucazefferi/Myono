import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);

// The sync button at the top of the app (10/12) runs health-sync.js for real here, on a fake page and a fake phone: the
// review found a tap that read and never redrew the Home, and a tap that did nothing for ever when the phone did not answer.
const SOURCE = readFileSync(new URL('../../src/main/resources/static/js/health-sync.js', import.meta.url), 'utf8');
const TODAY = '2026-12-10';

function page({ path = '/dashboard', off = '', consented = 'true', phone = 'ok', readBlock = false, flag = null,
  clock = null } = {}) {
  const ring = { style: {}, getBoundingClientRect: () => ({}) };
  const top = {
    classes: new Set(),
    attributes: {},
    style: { setProperty(name, value) { top.style[name] = value; } },
    classList: { toggle(name, on) { if (on) top.classes.add(name); else top.classes.delete(name); } },
    setAttribute(name, value) { top.attributes[name] = value; },
    querySelector: (selector) => (selector === '.top-sync-ring circle' ? ring : null),
  };
  // Read seconds ago: the automatic read on opening is not due, so every read here is the tap's.
  const newCard = () => ({
    dataset: { consented, off, lastRead: String(Date.now() - 5000) },
    isConnected: true,
    querySelector: () => null,
    setAttribute() {},
  });
  let card = newCard();
  const meta = { _csrf: { content: 'token' }, _csrf_header: { content: 'X-CSRF' } };
  const redraws = [];
  const went = [];
  const session = new Map(flag ? [['myono-sync-top', String(flag)]] : []);
  let answer;
  const status = phone === 'silent' ? new Promise(() => {})
    : phone === 'refuses' ? Promise.reject(new Error('BROKEN'))
      : Promise.resolve({ version: 1, available: true, provider: 'HEALTHKIT', reads: ['steps'] });
  status.catch(() => {});
  const native = phone === 'none' ? undefined : {
    status: () => status,
    readSteps: () => (phone === 'breaks' ? Promise.reject(new Error('BROKEN'))
      : Promise.resolve({ version: 1, provider: 'HEALTHKIT', days: [{ date: TODAY, steps: 4200 }] })),
  };
  const window = {
    document: {
      hidden: false,
      addEventListener() {},
      querySelector(selector) {
        if (selector === '[data-health-sync-root]') return card;
        if (selector === '[data-health-read]') return readBlock ? {} : null;
        if (selector === 'meta[name="_csrf"]') return meta._csrf;
        if (selector === 'meta[name="_csrf_header"]') return meta._csrf_header;
        return null;
      },
      querySelectorAll: (selector) => (selector === '[data-health-sync-top]' ? [top] : []),
    },
    location: {
      pathname: path,
      set href(value) { went.push(value); },
    },
    sessionStorage: {
      getItem: (key) => (session.has(key) ? session.get(key) : null),
      setItem: (key, value) => session.set(key, value),
      removeItem: (key) => session.delete(key),
    },
    localStorage: { getItem: () => null, setItem() {} },
    Capacitor: native ? { Plugins: { MyonoHealth: native } } : undefined,
    myonoRidisegnaQui: () => redraws.push(Date.now()),
    fetch: async (url) => {
      if (url === '/api/health/context') {
        return { status: 200, ok: true, type: 'basic',
          json: async () => ({ version: 1, ticket: 't', windows: [{ date: TODAY }], reads: ['steps'] }) };
      }
      return { status: 204, ok: true, type: 'basic', json: async () => null };
    },
    setTimeout: clock ? clock.setTimeout : setTimeout, clearTimeout: clock ? clock.clearTimeout : clearTimeout,
    setInterval: () => 0, getComputedStyle: () => ({ strokeDashoffset: '57' }), AbortController, Date, Promise, Number, JSON, String, Array, Set,
    Error, Object, Math, RegExp,
  };
  window.window = window;
  window.globalThis = window;
  vm.runInNewContext(SOURCE, window);
  // The Home arriving without a reload: a new <main> with a new card, app.js calling myonoHealthSync, and the script tag
  // in the new <main> loaded again when the one of the first page went with its <main>.
  const arrive = ({ loadsAgain }) => {
    card.isConnected = false;
    card = newCard();
    window.myonoHealthSync();
    if (loadsAgain) vm.runInContext(SOURCE, window);
  };
  return { window, top, ring, redraws, went, session, arrive };
}

// A clock the test moves by hand: the button's timers wait for it, the read's own never fire.
function handClock() {
  const pending = new Map();
  let next = 1;
  return {
    pending,
    setTimeout(work, ms) { pending.set(next, { work, ms }); return next++; },
    clearTimeout(id) { pending.delete(id); },
    // Runs the one timer waiting for exactly this long, and says it was there.
    fire(ms) {
      for (const [id, timer] of pending) {
        if (timer.ms === ms) { pending.delete(id); timer.work(); return true; }
      }
      return false;
    },
  };
}

const settle = () => new Promise((done) => setTimeout(done, 20));

test('a tap on the Home reads and redraws the Home with what arrived', async () => {
  const { window, redraws } = page();
  await settle();
  assert.equal(window.myonoHealthSyncNow(), true);
  await settle();
  assert.equal(redraws.length, 1, 'the Home has no read block: it is drawn again');
});

test('on Sincronizzazioni the read block is swapped, not the page redrawn', async () => {
  const { window, redraws } = page({ path: '/connections', readBlock: true });
  await settle();
  assert.equal(window.myonoHealthSyncNow(), true);
  await settle();
  assert.equal(redraws.length, 0);
});

test('a tap made on another page reads on the Home when the phone answers, and redraws it', async () => {
  const { redraws, session } = page({ flag: Date.now() });
  await settle();
  assert.equal(session.has('myono-sync-top'), false, 'the flag is used once');
  assert.equal(redraws.length, 1);
});

test('the flag is read only on the Home', async () => {
  const { redraws, session } = page({ path: '/connections', readBlock: true, flag: Date.now() });
  await settle();
  assert.equal(session.has('myono-sync-top'), true);
  assert.equal(redraws.length, 0);
});

test('every reading off: the tap says there is nothing here, so it goes where readings are switched on', async () => {
  const { window } = page({ off: 'steps sleep heart workouts' });
  await settle();
  assert.equal(window.myonoHealthSyncNow(), false);
});

test('before the phone answers the button turns at once', async () => {
  const { window, top } = page({ phone: 'silent' });
  await settle();
  assert.equal(window.myonoHealthSyncNow(), true);
  assert.equal(top.classes.has('is-syncing'), true);
});

for (const phone of ['none', 'refuses']) {
  test(`a phone that cannot be read (${phone}): the tap is not swallowed for ever`, async () => {
    const { window } = page({ phone });
    await settle();
    assert.equal(window.myonoHealthSyncNow(), false);
  });
}

test('a tap from another page landing on a phone that refuses goes to Sincronizzazioni', async () => {
  const { went, top } = page({ phone: 'refuses', flag: Date.now() });
  await settle();
  assert.deepEqual(went, ['/connections#salute']);
  assert.equal(top.classes.has('is-syncing'), false);
});

test('the ring closes for as long again as the read lasted, never in a flash and never for minutes', () => {
  const { topCloseMs } = require('../../src/main/resources/static/js/health-sync.js');
  assert.equal(topCloseMs(1500), 1500);
  assert.equal(topCloseMs(40), 600);
  assert.equal(topCloseMs(90000), 6000);
  assert.equal(topCloseMs(Number.NaN), 600);
});

test('a read that worked: the arrows keep turning while the ring closes, then the tick shows for five seconds', async () => {
  const clock = handClock();
  const { window, top, ring } = page({ clock });
  await settle();
  window.myonoHealthSyncNow();
  await settle();
  assert.equal(top.classes.has('is-syncing'), true, 'still turning after the read');
  assert.equal(top.classes.has('is-closing'), true);
  assert.equal(ring.style.strokeDashoffset, '0', 'the ring closes from where the fill got to');
  assert.equal(top.attributes['aria-busy'], 'false', 'the read itself is over');
  assert.equal(clock.fire(Number.parseInt(top.style['--sync-close'], 10)), true);
  assert.equal(top.classes.has('is-syncing'), false);
  assert.equal(top.classes.has('is-done'), true);
  assert.equal(clock.fire(5000), true);
  assert.equal(top.classes.has('is-done'), false);
  assert.equal(top.classes.has('is-fading'), true, 'the tick and the ring fade, they do not vanish');
  assert.equal(clock.fire(240), true);
  assert.equal(top.classes.has('is-fading'), false);
  assert.equal(clock.pending.size, 0, 'nothing left waiting');
});

test('a read that failed stops at once, with no tick', async () => {
  const clock = handClock();
  const { window, top } = page({ clock, phone: 'breaks' });
  await settle();
  window.myonoHealthSyncNow();
  await settle();
  assert.equal(top.classes.has('is-syncing'), false);
  assert.equal(top.classes.has('is-closing'), false);
  assert.equal(top.classes.has('is-done'), false);
});

test('a new read during the tick starts the ring again and drops the old timers', async () => {
  const clock = handClock();
  const { window, top } = page({ clock });
  await settle();
  window.myonoHealthSyncNow();
  await settle();
  clock.fire(Number.parseInt(top.style['--sync-close'], 10));
  assert.equal(top.classes.has('is-done'), true);
  window.myonoHealthSyncNow();
  assert.equal(top.classes.has('is-done'), false);
  assert.equal(top.classes.has('is-syncing'), true);
  assert.equal(clock.fire(5000), false, 'the old tick does not put the button out under the new read');
});

test('the Home arrived again and the script loaded a second time: a tap still reads there', async () => {
  const { window, redraws, went, arrive } = page();
  await settle();
  arrive({ loadsAgain: true });
  await settle();
  assert.equal(window.myonoHealthSyncNow(), true, 'it does not send the tap to Sincronizzazioni');
  await settle();
  assert.equal(redraws.length, 1, 'the read ran and the Home was drawn again');
  assert.deepEqual(went, []);
});
