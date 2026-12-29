import test from 'node:test';
import assert from 'node:assert/strict';
import { browserTab } from './browser-tab.mjs';

/*
 * «Che giorni puoi?» (28/12): the words of the page follow what is ticked, all of them written by the server
 * (training/plan-days.html) and chosen by plan-days.js, which runs here on the hooks of that page, in a fake tab.
 */

const DAYS = '/piani/nuovo/giorni';
const WEEK = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'];
const tile = (sport, name, ticked = '') => `<label class="plan-tile"><input type="checkbox" name="sport" value="${sport}" ${ticked}>
  <span class="plan-tile-name"> ${name} </span></label>`;

/** The page of an athlete who runs and goes to the gym, with two cards; a race with a block of its own has no sheet. */
const page = (sheets, lifts = 'data-lifts=""') => `<body data-zone="Europe/Rome"><form id="plan-days" data-steps-keep data-steps-ends="">
  ${WEEK.map((day) => `<input type="checkbox" name="giorni" value="${day}">`).join('')}
  <p data-days-said>${[0, 1, 2, 3, 4, 5, 6, 7].map((n) => `<span data-days="${n}" ${n ? 'hidden' : ''}>giorni: ${n}</span>`).join('')}</p>
  <span data-sports-said data-and=" e " data-mine="Corsa e Palestra">Corsa e Palestra</span>
  ${sheets ? `<p data-cards-line ${lifts}><span data-cards-said data-one="una scelta" data-many="%N% scelte"></span></p>
  <dialog id="cosa-alleni"><button class="orb-x" type="button" data-sheet-close>x</button>
    ${tile('RUNNING', 'Corsa', 'checked')}${tile('STRENGTH', 'Palestra', 'checked')}${tile('OTHER', 'Altro')}
    <input type="text" name="altro"><button class="btn" type="button" data-sheet-close>Fatto</button></dialog>
  <dialog id="mie-schede"><input type="checkbox" name="scheda" value="legs"><input type="checkbox" name="scheda" value="back"></dialog>` : ''}
  </form></body>`;

function open(sheets = true, lifts = undefined) {
  const tab = browserTab({ [DAYS]: page(sheets, lifts), '/piani': '<body data-zone="Europe/Rome"></body>' }, ['steps.js', 'plan-days.js']);
  tab.visit(DAYS);
  return tab;
}

/** What the athlete reads: the counts in view, the sports, and the line of the cards, null where it is not offered. */
function read(tab) {
  const cards = tab.$('[data-cards-line]');
  return [tab.all('[data-days]').filter((one) => !one.hidden).map((one) => one.textContent).join(),
    tab.$('[data-sports-said]').textContent, !cards || cards.hidden ? null : cards.textContent];
}

const is = (value) => `[value="${value}"]`;

/** Without the gym there is no session for a card; with nothing ticked the sports are the profile's, and this one has it. */
test('the page says the days, the sports and the cards that are ticked, at every answer', () => {
  const tab = open();
  for (const [answer, ...words] of [
    [() => {}, 'giorni: 0', 'Corsa e Palestra', ''],
    [() => tab.tick(is('MONDAY'), is('THURSDAY')), 'giorni: 2', 'Corsa e Palestra', ''],
    [() => tab.tick(is('legs')), 'giorni: 2', 'Corsa e Palestra', 'una scelta'],
    [() => tab.tick(is('back')), 'giorni: 2', 'Corsa e Palestra', '2 scelte'],
    [() => tab.tick(is('STRENGTH')), 'giorni: 2', 'Corsa', null],
    [() => tab.tick(is('OTHER')), 'giorni: 2', 'Corsa e Altro', null],
    [() => tab.type('[name="altro"]', ' Padel '), 'giorni: 2', 'Corsa e Padel', null],
    [() => tab.tick(is('RUNNING'), is('OTHER')), 'giorni: 2', 'Corsa e Palestra', '2 scelte']]) {
    answer();
    assert.deepEqual(read(tab), words, String(answer));
  }
});

test('with nothing ticked, the cards are offered only where the profile has the gym', () => {
  const tab = open(true, '');
  tab.tick(is('STRENGTH'));
  assert.equal(read(tab)[2], null);
  tab.tick(is('RUNNING'));
  assert.equal(read(tab)[2], null, 'the sports are the profile\'s, and it only runs');
});

test('the words follow the answers that come back with the page, not the ones the server drew', () => {
  const tab = open();
  tab.tick(is('MONDAY'), is('STRENGTH'));
  tab.visit('/piani');
  tab.visit(DAYS);
  assert.deepEqual(read(tab), ['giorni: 1', 'Corsa', null]);
});

test('a race with a block of its own has only the days to say', () => {
  const tab = open(false);
  tab.tick(is('SUNDAY'));
  assert.deepEqual(read(tab), ['giorni: 1', 'Corsa e Palestra', null]);
});

test('«Vai» on the name of a sport closes the sheet, and does not send the form with the days still to choose', () => {
  const tab = open();
  let closed = 0;
  tab.$('#cosa-alleni .btn').addEventListener('click', () => { closed++; });
  assert.equal(tab.fire('[name="altro"]', 'keydown', { key: 'P' }).defaultPrevented, false);
  assert.equal(closed, 0, 'a letter is a letter');
  assert.equal(tab.fire('[name="altro"]', 'keydown', { key: 'Enter' }).defaultPrevented, true, 'the browser would send the form');
  assert.equal(closed, 1);
  assert.equal(tab.fire(is('MONDAY'), 'keydown', { key: 'Enter' }).defaultPrevented, false, 'elsewhere the key is the browser\'s');
});
