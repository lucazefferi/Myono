import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

/*
 * A workout open while Myono is released reloads itself at the next save, instead of taking the new card in the style sheet of
 * before (29/12, Davide), and never over something a reload would lose. The module of app.js runs for real.
 */
const source = readFileSync(new URL('../../src/main/resources/static/js/app.js', import.meta.url), 'utf8');
const start = source.indexOf('(function () {', source.indexOf('* A workout open while Myono is released.'));
const module = source.slice(start, source.indexOf('\n})();', start) + 6);
const OLD = '/css/app-1.css /js/app-1.js';
const NEW = '/css/app-2.css /js/app-2.js';

function field(value, defaultValue, saves) {
  return { value, defaultValue, hasAttribute: name => name === 'hx-post' && saves, contains: () => false };
}

function workout({ running = true, dialog = false, flying = [], fields = [], waiting = false, memory = new Map() } = {}) {
  let listen; let reloads = 0;
  const files = { link: { getAttribute: () => '/css/app-1.css' }, script: { getAttribute: () => '/js/app-1.js' } };
  const document = {
    activeElement: null,
    addEventListener: (name, does) => { assert.equal(name, 'htmx:beforeSwap'); listen = does; },
    getElementById: () => null,
    querySelector: selector => (selector.startsWith('link') ? files.link : selector.startsWith('script') ? files.script
      : selector === 'dialog[open]' ? (dialog || null) : running ? {} : null),
    querySelectorAll: selector => (selector === '.htmx-request' ? flying : fields)
  };
  const window = {
    location: { href: 'https://example.test/sessions/1', reload: () => { reloads += 1; } },
    myonoTicksWaiting: () => waiting,
    sessionStorage: { getItem: key => memory.get(key) ?? null, setItem: (key, value) => memory.set(key, value) }
  };
  new Function('window', 'document', module)(window, document);
  const form = { contains: one => one === form.inside };
  return {
    form, document,
    /** The answer to a save comes back: whether the card is taken in, and how many reloads so far. */
    answer(theirs, { verb = 'post', path = '/sessions/1/exercises/2/save', status = 200 } = {}) {
      // As htmx fires it: `elt` is the card the answer goes to, which holds every field; who asked is in requestConfig.
      const card = { contains: () => true };
      const detail = { elt: card, shouldSwap: true, requestConfig: { elt: form, verb, path },
        xhr: { status, getResponseHeader: () => theirs } };
      listen({ detail });
      return [detail.shouldSwap, reloads];
    }
  };
}

test('the answer of another release reloads the workout instead of entering the page', () => {
  assert.deepEqual(workout().answer(NEW), [false, 1]);
});

test('the same release, a page that is not a running workout, a server that says nothing: the card enters', () => {
  assert.deepEqual(workout().answer(OLD), [true, 0]);
  assert.deepEqual(workout().answer(null), [true, 0]);
  assert.deepEqual(workout({ running: false }).answer(NEW), [true, 0]);
});

test('«Termina», something only read and an error are shown, not reloaded', () => {
  assert.deepEqual(workout().answer(NEW, { path: '/sessions/1/finish' }), [true, 0]);
  assert.deepEqual(workout().answer(NEW, { verb: 'get' }), [true, 0]);
  assert.deepEqual(workout().answer(NEW, { status: 500 }), [true, 0]);
});

test('nothing a reload would lose is lost: a sheet, another request, a tick that waits, a text not sent', () => {
  assert.deepEqual(workout({ dialog: {} }).answer(NEW), [true, 0]);
  assert.deepEqual(workout({ flying: [{ contains: () => false }] }).answer(NEW), [true, 0]);
  assert.deepEqual(workout({ waiting: true }).answer(NEW), [true, 0]);
  assert.deepEqual(workout({ fields: [field('ginocchio', '', false)] }).answer(NEW), [true, 0]);
  const writing = workout({ fields: [field('62,5', '60', true)] });
  assert.deepEqual(writing.answer(NEW), [false, 1], 'a field that saves itself was sent when it was left');
  const still = workout({ fields: [field('60', '60', true)] });
  still.document.activeElement = still.document.querySelectorAll('input')[0];
  assert.deepEqual(still.answer(NEW), [true, 0], 'the one the finger is in keeps its keyboard');
});

test('what is inside the form that just came back is saved', () => {
  const note = field('ginocchio', '', false);
  const page = workout({ fields: [note] });
  page.form.inside = note;
  assert.deepEqual(page.answer(NEW), [false, 1]);
});

test('once per release, or a page kept by a cache would reload for ever', () => {
  const memory = new Map();
  assert.deepEqual(workout({ memory }).answer(NEW), [false, 1]);
  assert.deepEqual(workout({ memory }).answer(NEW), [true, 0]);
  assert.deepEqual(workout({ memory }).answer('/css/app-3.css /js/app-3.js'), [false, 1]);
});
