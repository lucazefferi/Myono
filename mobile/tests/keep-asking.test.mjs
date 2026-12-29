import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import { createRequire } from 'node:module';

/**
 * A wait whose question got lost asks again by itself (29/12): «era rimasto bloccato a 71, ho dovuto fare swipe per far ricaricare la
 * pagina», with the plan ready on the server for three minutes.
 */
const file = new URL('../../src/main/resources/static/js/keep-asking.js', import.meta.url);
const { isLost } = createRequire(import.meta.url)('../../src/main/resources/static/js/keep-asking.js');

test('a question is lost after ten seconds, or after three when the athlete comes back to the app', () => {
  assert.equal(isLost(9999, true, false), false);
  assert.equal(isLost(10000, true, false), true);
  assert.equal(isLost(2999, true, true), false);
  assert.equal(isLost(3000, true, true), true);
  assert.equal(isLost(60000, false, false), false, 'nobody is looking');
});

function bench() {
  const heard = {};
  const asked = [];
  let clock = 0, tick = null, question = null;
  const on = (what, fn) => { (heard[what] ??= []).push(fn); };
  const document = { hidden: false, addEventListener: on, querySelector: (s) => { assert.equal(s, '.plan-create-poll[hx-get]'); return question; } };
  const window = { addEventListener: on, setInterval: (fn) => { tick = fn; },
    htmx: { trigger: (el, what) => asked.push(what), ajax: (verb, url, how) => { assert.equal(how.target, question); asked.push(verb + ' ' + url); } } };
  vm.runInNewContext(readFileSync(file, 'utf8'), { window, document, Date: { now: () => clock } });
  return { asked, document,
    page(url) { question = url ? { getAttribute: () => url } : null; },
    wait(s) { for (let i = 0; i < s; i++) { clock += 1000; tick(); } },
    back() { document.hidden = false; heard.visibilitychange.forEach((fn) => fn()); } };
}

test('a chain that goes on is left alone, one that stopped is asked again until it moves', () => {
  const it = bench();
  it.wait(30);
  assert.deepEqual(it.asked, [], 'no wait on this page');
  for (const n of [1, 2, 3, 4, 5, 6, 7]) { it.page('/q?' + n); it.wait(2); }
  assert.deepEqual(it.asked, []);
  it.wait(9);
  assert.deepEqual(it.asked, ['htmx:abort', 'GET /q?7']);
  it.wait(10);
  assert.equal(it.asked.length, 4, 'and again, as long as nothing comes');
});

test('behind another app it waits, and asks as soon as the athlete is back', () => {
  const it = bench();
  it.page('/q');
  it.wait(1);
  it.document.hidden = true;
  it.wait(40);
  assert.deepEqual(it.asked, []);
  it.back();
  assert.deepEqual(it.asked, ['htmx:abort', 'GET /q']);
});
