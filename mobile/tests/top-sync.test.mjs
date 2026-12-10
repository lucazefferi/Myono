import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

// The sync button at the top of the app (10/12) runs health-sync.js for real here, on a fake page and a fake phone: the
// review found a tap that read and never redrew the Home, and a tap that did nothing for ever when the phone did not answer.
const SOURCE = readFileSync(new URL('../../src/main/resources/static/js/health-sync.js', import.meta.url), 'utf8');
const TODAY = '2026-12-10';

function page({ path = '/dashboard', off = '', consented = 'true', phone = 'ok', readBlock = false, flag = null } = {}) {
  const top = {
    classes: new Set(),
    attributes: {},
    classList: { toggle(name, on) { if (on) top.classes.add(name); else top.classes.delete(name); } },
    setAttribute(name, value) { top.attributes[name] = value; },
  };
  const card = {
    // Read seconds ago: the automatic read on opening is not due, so every read here is the tap's.
    dataset: { consented, off, lastRead: String(Date.now() - 5000) },
    isConnected: true,
    querySelector: () => null,
    setAttribute() {},
  };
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
    readSteps: () => Promise.resolve({ version: 1, provider: 'HEALTHKIT', days: [{ date: TODAY, steps: 4200 }] }),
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
    setTimeout, clearTimeout, setInterval: () => 0, AbortController, Date, Promise, Number, JSON, String, Array, Set,
    Error, Object, Math, RegExp,
  };
  window.window = window;
  window.globalThis = window;
  vm.runInNewContext(SOURCE, window);
  return { window, top, redraws, went, session };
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
