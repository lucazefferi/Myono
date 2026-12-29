import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

/*
 * The ticks of a workout as the finger finds them (29/12, Davide, with a video of an exercise done one leg at a time): painted at
 * the tap and not half a second later, the rest told only when the set is done, a second tap in flight kept and not lost, and
 * everything back as it was when the request fails. The module of app.js runs for real, on a page of a few objects.
 */
const source = readFileSync(new URL('../../src/main/resources/static/js/app.js', import.meta.url), 'utf8');
const start = source.indexOf('(function () {', source.indexOf('* A tick answers the finger, not the network.'));
const module = source.slice(start, source.indexOf('\n})();', start) + 6);

function element(classes, attributes = {}) {
  const names = new Set(classes);
  return {
    isConnected: true,
    attributes,
    classList: {
      add: name => names.add(name), remove: name => names.delete(name), contains: name => names.has(name),
      toggle: (name, on) => (on ? names.add(name) : names.delete(name))
    },
    getAttribute: name => (name === 'class' ? [...names].join(' ') : attributes[name] ?? null),
    setAttribute(name, value) {
      if (name === 'class') { names.clear(); value.split(' ').filter(Boolean).forEach(one => names.add(one)); } else attributes[name] = value;
    },
    hasAttribute: name => name in attributes,
    removeAttribute: name => delete attributes[name]
  };
}

/** A page with one exercise: `pressed` is the state of each tick, `halved` for one side at a time. */
function page(pressed, halved) {
  const listeners = {};
  const told = [];
  const sent = [];
  const fire = (name, event) => (listeners[name] || []).forEach(listen => listen(event));
  const world = { told, sent, ticks: [] };
  function card(states) {
    world.ticks.forEach(tick => { tick.isConnected = false; });
    const form = element(['session-exercise-form']);
    form.matches = selector => selector === 'form';
    form.querySelector = () => world.ticks.find(tick => tick.hasAttribute('data-tick-waited')) || null;
    form.requestSubmit = tick => world.submit(tick, false);
    world.form = form;
    world.ticks = states.map((state, n) => {
      const full = state === 'true' ? 2 : (state === 'mixed' ? 1 : 0);
      const halves = halved ? [0, 1].map(half => element(half < full ? ['plan-tick-half', 'is-full'] : ['plan-tick-half'])) : [];
      return Object.assign(element(['plan-tick'], { 'aria-pressed': state }), {
        name: 'toggle', value: `set-${n}`, form, halves, previousElementSibling: null,
        matches: () => true, closest: () => null, querySelectorAll: () => halves,
        dispatchEvent: event => told.push(event.detail.outcome)
      });
    });
  }
  // htmx names the button of a tap by itself; the one of a script it does not know.
  world.submit = (tick, tapped = true) => {
    let stopped = false;
    fire('submit', { submitter: tick, preventDefault() {}, stopImmediatePropagation() { stopped = true; } });
    if (stopped) return;
    const parameters = {};
    fire('htmx:configRequest', { detail: { elt: tick.form, parameters } });
    tick.form.classList.add('htmx-request');
    sent.push(tapped ? tick.value : parameters.toggle);
  };
  world.back = states => { card(states); fire('htmx:afterSwap', {}); fire('htmx:afterSettle', {}); };
  world.fails = () => {
    world.form.classList.remove('htmx-request');
    fire('htmx:afterRequest', { detail: { elt: world.form, successful: false } });
  };
  /** «Aggiungi serie» is on its way: the same form, and no tick. */
  world.adds = () => world.form.classList.add('htmx-request');
  world.pressed = () => world.ticks.map(tick => tick.getAttribute('aria-pressed'));
  const document = {
    addEventListener: (name, listen) => (listeners[name] ||= []).push(listen),
    querySelectorAll: () => world.ticks
  };
  const CustomEvent = class { constructor(name, options) { this.type = name; this.detail = options.detail; } };
  new Function('document', 'window', 'CustomEvent', module)(document, { setTimeout() {} }, CustomEvent);
  card(pressed);
  return world;
}

test('one side at a time: the first half says half, the second says done', () => {
  const world = page(['false', 'false'], true);
  world.submit(world.ticks[0]);
  assert.deepEqual(world.pressed(), ['mixed', 'false'], 'painted before the answer');
  assert.deepEqual(world.ticks[0].halves.map(half => half.classList.contains('is-full')), [true, false]);
  world.back(['mixed', 'false']);
  world.submit(world.ticks[0]);
  assert.deepEqual(world.pressed(), ['true', 'false']);
  assert.deepEqual(world.told, ['half', 'done'], 'the rest starts on done');
});

test('left and right tapped in a row: the second waits for the card, with its own name', () => {
  const world = page(['false', 'false'], true);
  world.submit(world.ticks[0]);
  world.submit(world.ticks[0]);
  assert.deepEqual(world.sent, ['set-0'], 'one request in flight');
  assert.deepEqual(world.pressed(), ['true', 'false']);
  world.back(['mixed', 'false']);
  assert.deepEqual(world.pressed(), ['true', 'false'], 'the new card does not take the second half away');
  assert.deepEqual(world.sent, ['set-0', 'set-0']);
  assert.deepEqual(world.told, ['half', 'done'], 'told once');
  assert.equal(world.ticks[0].hasAttribute('data-tick-waited'), false);
});

test('a double tap on a whole tick does not take it off; a later tap does', () => {
  const world = page(['false'], false);
  world.submit(world.ticks[0]);
  world.submit(world.ticks[0]);
  world.back(['true']);
  assert.deepEqual(world.sent, ['set-0']);
  assert.deepEqual(world.pressed(), ['true']);
  world.submit(world.ticks[0]);
  assert.deepEqual(world.pressed(), ['false']);
  assert.deepEqual(world.told, ['done', 'undone']);
});

test('a request that fails puts the ticks back, the waiting one too', () => {
  const world = page(['mixed', 'false'], true);
  world.submit(world.ticks[0]);
  world.submit(world.ticks[1]);
  assert.deepEqual(world.pressed(), ['true', 'mixed']);
  world.fails();
  assert.deepEqual(world.pressed(), ['mixed', 'false']);
  assert.deepEqual(world.ticks[0].halves.map(half => half.classList.contains('is-full')), [true, false]);
  assert.equal(world.form.classList.contains('is-ticking'), false);
});

test('a tick that waits for another button of the form goes back too, when that one fails', () => {
  const world = page(['false', 'false'], false);
  world.adds();
  world.submit(world.ticks[0]);
  assert.deepEqual(world.pressed(), ['true', 'false']);
  world.fails();
  assert.deepEqual(world.pressed(), ['false', 'false']);
  world.submit(world.ticks[1]);
  assert.deepEqual(world.sent, ['set-1'], 'nothing left waiting');
});
