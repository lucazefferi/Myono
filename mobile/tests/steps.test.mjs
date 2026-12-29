import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { browserTab } from './browser-tab.mjs';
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

/*
 * The whole file on a page (29/12): with every listener taken away the functions above stayed green, the line that keeps one
 * athlete's answers from the next one included.
 */
const DAYS = '/piani/nuovo/giorni';
const CARDS = '/plans/new';
const ZONE = '<body data-zone="Europe/Rome">';
const days = ({ version = 'a1', token = 'one', friday = '' } = {}) => `${ZONE}
  <form data-steps-keep data-steps-ends="" data-steps-version="${version}">
    <input type="hidden" name="_csrf" value="${token}"><input type="hidden" name="picked" data-steps-kept>
    <input type="checkbox" name="giorni" value="FRIDAY" ${friday}><input type="text" name="altro">
  </form></body>`;
const cards = ({ name = '', fresh = '' } = {}) => `${ZONE}<button data-steps-restart hidden>Ricomincia da capo</button>
  <form ${fresh}><input type="text" name="name" value="${name}"></form></body>`;

const FRIDAY = '[value="FRIDAY"]';
const SPORT = '[name="altro"]';
const NAME = '[name="name"]';

/** A tab on the days page, with «Padel» typed and Friday ticked. */
function answered() {
  const site = { '/piani': ZONE + '</body>', '/login': '<body></body>', [DAYS]: days(), [CARDS]: cards() };
  const tab = browserTab(site, ['steps.js'], { now: NOW });
  tab.visit('/piani');
  tab.visit(DAYS);
  tab.type(SPORT, 'Padel');
  tab.tick(FRIDAY);
  return { site, tab };
}
const said = (tab) => [tab.$(SPORT).value, tab.$(FRIDAY).checked];

/** As app.js opens a form of steps: on the step it is told, with an entry for each one before. */
const open = (tab, own = 0) => tab.run(({ myonoSteps, document }) => {
  const step = myonoSteps.open(document.querySelector('form'), own);
  myonoSteps.lay(Array.from({ length: step }, (_, n) => n + 1));
  return step;
});
const at = (tab) => tab.run(({ myonoSteps }) => myonoSteps.at());

test('what is typed and not sent is there again, and so is what a script changed without saying it', () => {
  const { tab } = answered();
  tab.killed();
  assert.deepEqual(said(tab), ['Padel', true], 'kept at every change: the phone closes the app without a word');
  tab.$(FRIDAY).checked = false;
  tab.visit('/piani');
  tab.back();
  assert.deepEqual(said(tab), ['Padel', false], 'kept once more as the page is left');
});

test('a hidden field of the page is not an answer, or an old token refuses the send; one that says so is', () => {
  const { site, tab } = answered();
  tab.$('[name="picked"]').value = 'squat';
  site[DAYS] = days({ token: 'two' });
  tab.reload();
  assert.equal(tab.$('[name="_csrf"]').value, 'two');
  assert.equal(tab.$('[name="picked"]').value, 'squat');
});

test('sent, the answers are over when another page arrives; refused, or held back by the page, they go on', () => {
  for (const [what, send, left] of [
    ['sent', (tab) => tab.submit('form', '/piani'), ['', false]],
    ['refused: its own page again', (tab) => { tab.submit('form', DAYS); tab.visit('/piani'); }, ['Padel', true]],
    ['held back by the page', (tab) => {
      tab.$('form').addEventListener('submit', (event) => event.preventDefault());
      tab.submit('form', '/piani');
      tab.visit('/piani');
    }, ['Padel', true]]]) {
    const { tab } = answered();
    send(tab);
    tab.visit(DAYS);
    assert.deepEqual(said(tab), left, what);
  }
});

test('a page without an athlete forgets everything: whoever signs in next in the same tab finds nothing', () => {
  const { tab } = answered();
  tab.visit('/login');
  tab.visit(DAYS);
  assert.deepEqual(said(tab), ['', false]);
});

test('a page the server drew with other answers keeps its own, also when the browser had it in memory', () => {
  const { site, tab } = answered();
  tab.visit('/piani');
  site[DAYS] = days({ version: 'b2' });
  tab.visit(DAYS);
  assert.deepEqual(said(tab), ['', false], 'the ones kept are from another version');

  tab.submit('form', '/piani');
  site[DAYS] = days({ version: 'c3', friday: 'checked' });
  tab.back({ inMemory: true });
  assert.deepEqual(said(tab), ['', true], 'the day added under the proposal: the page is asked again');

  tab.visit(CARDS);
  site[CARDS] = cards({ name: 'drawn again' });
  tab.visit('/piani');
  tab.back({ inMemory: true });
  assert.equal(tab.$(NAME).value, '', 'a form without a version stays as it was');
});

test('a form the server has just written wins over the answers, on the step the server asks for', () => {
  for (const [fresh, step, name] of [['data-steps-fresh="true"', 3, 'Dalla foto'], ['', 2, 'Gambe']]) {
    const { site, tab } = answered();
    tab.visit(CARDS);
    open(tab);
    tab.type(NAME, 'Gambe');
    tab.run(({ myonoSteps }) => myonoSteps.forward(2));
    site[CARDS] = cards({ name: 'Dalla foto', fresh });
    tab.reload();
    assert.equal(open(tab, 3), step, fresh);
    assert.equal(tab.$(NAME).value, name, fresh);
  }
});

test('every step is an entry: the phone and the page go back one, and a form reopened has them all under it', () => {
  const { tab } = answered();
  tab.visit(CARDS);
  assert.equal(open(tab), 1);
  tab.type(NAME, 'Gambe');
  tab.run(({ myonoSteps }) => { myonoSteps.forward(2); myonoSteps.forward(3); });
  tab.back();
  assert.deepEqual([tab.path, at(tab)], [CARDS, 2], 'the phone');
  assert.equal(tab.run(({ myonoSteps }) => myonoSteps.back(1)), true);
  assert.deepEqual([tab.path, at(tab)], [CARDS, 1], 'the page');
  assert.equal(tab.run(({ myonoSteps }) => myonoSteps.back(1)), false, 'the first step: «Indietro» leaves the page');

  tab.run(({ myonoSteps }) => myonoSteps.forward(2));
  tab.visit('/piani');
  tab.visit(CARDS);
  assert.deepEqual([open(tab), tab.$(NAME).value], [2, 'Gambe'], 'where it was left');
  tab.back();
  assert.deepEqual([tab.path, at(tab)], [CARDS, 1], 'the step before, not the page before');
});

test('«Ricomincia da capo» is there where answers were given back, and leaves neither them nor the steps walked', () => {
  const { tab } = answered();
  const command = '[data-steps-restart]';
  tab.visit(CARDS);
  open(tab);
  assert.equal(tab.$(command).hidden, true, 'nothing was given back');
  tab.type(NAME, 'Gambe');
  tab.run(({ myonoSteps }) => { myonoSteps.forward(2); myonoSteps.forward(3); });
  tab.reload();
  assert.deepEqual([open(tab), tab.$(NAME).value, tab.$(command).hidden], [3, 'Gambe', false]);
  tab.click(command);
  assert.deepEqual([open(tab), tab.$(NAME).value, tab.$(command).hidden], [1, '', true]);
  tab.back();
  assert.equal(tab.path, DAYS, 'the page it was opened from: no step is left under the first');
});

test('«Ricomincia da capo» is there also where a form is opened again half way, until the next step', () => {
  const { tab } = answered();
  tab.visit(CARDS);
  open(tab);
  tab.type(NAME, 'Gambe');
  tab.run(({ myonoSteps }) => myonoSteps.forward(2));
  tab.visit('/piani');
  tab.visit(CARDS);
  assert.deepEqual([open(tab), tab.$('[data-steps-restart]').hidden], [2, false]);
  tab.run(({ myonoSteps }) => myonoSteps.forward(3));
  assert.equal(tab.$('[data-steps-restart]').hidden, true, 'the answers are good');
});

test('a page of one form refused by the server shows what the server wrote', () => {
  const { site, tab } = answered();
  site[DAYS] = days().replace('data-steps-keep', 'data-steps-keep data-steps-fresh').replace('name="altro"', 'name="altro" value="Pade"');
  tab.reload();
  assert.equal(tab.$(SPORT).value, 'Pade');
});
