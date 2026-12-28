import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
const require = createRequire(import.meta.url);
const steps = require('../../src/main/resources/static/js/steps.js');

/*
 * The forms asked one step at a time keep their answers (28/12, Davide from the testers: «deve rimandare alla sezione
 * precedente con salvato già quello che aveva scritto prima l'utente»). The pure functions of steps.js: which form an address
 * is, what is kept of it, what is given back, and when it is forgotten.
 */

const text = (name, value) => ({ name, type: 'text', value });
const tick = (name, value, checked, type = 'checkbox') => ({ name, type, value, checked });
const NOW = 1_800_000_000_000;

test('a form is its page and its parameters, not how the page was reached', () => {
  assert.equal(steps.address('https://www.myono.it/piani/nuovo?riprendi=1#piano'), '/piani/nuovo');
  assert.equal(steps.address('/plans/new?sport=STRENGTH&strada=coach'), '/plans/new?sport=STRENGTH');
  assert.notEqual(steps.address('/plans/new?sport=RUNNING&scritta=1#blocchi'), steps.address('/plans/new?sport=RUNNING'),
    'a card written by Myono is a page of its own: the questions keep their answers');
});

test('what was answered comes back: the texts, the ticks, and more boxes with the same name in their order', () => {
  const said = [text('name', 'Gambe'), tick('days', 'MONDAY', true), tick('days', 'FRIDAY', false),
    tick('focus', 'STRENGTH', true, 'radio'), text('picked', 'a'), text('picked', 'b')];
  const kept = steps.collect(said);
  assert.deepEqual(kept, { name: ['Gambe'], days: ['MONDAY'], focus: ['STRENGTH'], picked: ['a', 'b'] });

  const fresh = [text('name', ''), tick('days', 'MONDAY', false), tick('days', 'FRIDAY', true),
    tick('focus', 'STRENGTH', false, 'radio'), text('picked', ''), text('picked', ''), text('weeks', '8')];
  const changed = steps.give(fresh, kept);
  assert.deepEqual(fresh.map((one) => ('checked' in one ? one.checked : one.value)),
    ['Gambe', true, false, true, 'a', 'b', '8'], 'a box nobody had answered keeps what the page says');
  assert.equal(changed.length, 6, 'only the changed ones are told to the page');
  assert.equal(steps.give(fresh, kept).length, 0, 'given twice, nothing moves');
});

test('nothing ticked is an answer too: the page does not tick it again', () => {
  const kept = steps.collect([tick('days', 'MONDAY', false)]);
  const fresh = [tick('days', 'MONDAY', true)];
  steps.give(fresh, kept);
  assert.equal(fresh[0].checked, false);
});

test('the rows of a list are counted from their names, with the sets of each', () => {
  const values = { 'exercises[0].name': ['Squat'], 'exercises[0].sets[0].reps': ['8'], 'exercises[0].sets[2].reps': ['6'],
    'exercises[2].name': ['Affondi'], 'blocks[0].kind': ['WORK'] };
  assert.deepEqual(steps.rows(values, 'exercises'), [3, 0, 0]);
  assert.deepEqual(steps.rows(values, 'blocks'), [0]);
  assert.deepEqual(steps.rows({}, 'exercises'), []);
});

test('the newest answers of a form replace the ones before, and a form too long is not kept', () => {
  let all = steps.put([], '/piani/nuovo', { a: ['1'] }, 2, NOW);
  all = steps.put(all, '/piani/nuovo', { a: ['2'] }, 3, NOW + 1);
  assert.equal(all.length, 1);
  assert.deepEqual(steps.find(all, '/piani/nuovo', NOW + 2), { key: '/piani/nuovo', values: { a: ['2'] }, step: 3, at: NOW + 1 });
  assert.equal(steps.find(all, '/plans/new', NOW + 2), null, 'another form has its own');
  assert.equal(steps.put(all, '/piani/nuovo', { a: ['x'.repeat(steps.LONGEST)] }, 4, NOW).length, 0);
  for (let n = 0; n < steps.MOST + 3; n++) all = steps.put(all, '/form/' + n, {}, 1, NOW);
  assert.equal(all.length, steps.MOST, 'the oldest leave');
});

test('a day later nothing comes back', () => {
  const all = steps.put([], '/piani/nuovo', { a: ['1'] }, 2, NOW);
  assert.notEqual(steps.find(all, '/piani/nuovo', NOW + steps.A_DAY - 1), null);
  assert.equal(steps.find(all, '/piani/nuovo', NOW + steps.A_DAY), null);
});

test('a form sent is over when another page arrives, and goes on when its own page comes back with a refusal', () => {
  let all = steps.put([], '/plans/new?sport=RUNNING', { a: ['1'] }, 3, NOW);
  all = steps.put(all, '/plans/new?sport=RUNNING&scritta=1', { b: ['1'] }, 2, NOW);
  all = steps.put(all, '/piani/nuovo', { c: ['1'] }, 5, NOW);
  const sent = steps.end(all, '/plans/new');
  assert.deepEqual(steps.arrive(sent, '/plans/42', NOW).map((one) => one.key), ['/piani/nuovo'],
    'the card is created: its questions are over, whatever their parameters, and the plan being written is not');
  const refused = steps.arrive(sent, '/plans/new?sport=RUNNING&scritta=1', NOW);
  assert.equal(refused.length, 3);
  assert.equal(steps.arrive(refused, '/plans/42', NOW).length, 3, 'and after a refusal they are not over any more');
});

test('answers kept over a page the server has written again since are not given back', () => {
  const kept = steps.put([], '/piani/nuovo/giorni', { giorni: ['MONDAY'] }, 1, NOW, 'a1');
  assert.deepEqual(steps.find(kept, '/piani/nuovo/giorni', NOW, 'a1').values, { giorni: ['MONDAY'] });
  assert.equal(steps.find(kept, '/piani/nuovo/giorni', NOW, 'b2'), null, 'a day added under the proposal is in the page, not in here');
  const plain = steps.put([], '/welcome/body', { name: ['Davide'] }, 1, NOW, null);
  assert.ok(steps.find(plain, '/welcome/body', NOW, undefined), 'a form without a version has only its answers');
});
