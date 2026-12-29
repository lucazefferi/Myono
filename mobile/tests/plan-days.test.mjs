import test from 'node:test';
import assert from 'node:assert/strict';
import { browserTab } from './browser-tab.mjs';

/*
 * «Che giorni puoi?» (28/12): the words of the page follow what is ticked, all of them written by the server
 * (training/plan-days.html) and chosen by plan-days.js, which runs here on the hooks of that page, in a fake tab.
 */

const DAYS = '/piani/nuovo/giorni';
const WEEK = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'];

/** The page of who has two gym cards; a plan without the gym, or a race with a block of its own, has no line for them. */
const page = (cards) => `<body data-zone="Europe/Rome"><form id="plan-days" data-steps-keep data-steps-ends="">
  ${WEEK.map((day) => `<input type="checkbox" name="giorni" value="${day}">`).join('')}
  <p data-days-said>${[0, 1, 2, 3, 4, 5, 6, 7].map((n) => `<span data-days="${n}" ${n ? 'hidden' : ''}>giorni: ${n}</span>`).join('')}</p>
  ${cards ? `<p data-cards-line><span data-cards-said data-one="una scelta" data-many="%N% scelte"></span></p>
  <dialog id="mie-schede"><input type="checkbox" name="scheda" value="legs"><input type="checkbox" name="scheda" value="back"></dialog>` : ''}
  </form></body>`;

function open(cards = true) {
  const tab = browserTab({ [DAYS]: page(cards), '/piani': '<body data-zone="Europe/Rome"></body>' }, ['steps.js', 'plan-days.js']);
  tab.visit(DAYS);
  return tab;
}

/** What the athlete reads: the counts in view, and the line of the cards, null where it is not offered. */
function read(tab) {
  const cards = tab.$('[data-cards-said]');
  return [tab.all('[data-days]').filter((one) => !one.hidden).map((one) => one.textContent).join(), !cards ? null : cards.textContent];
}

const is = (value) => `[value="${value}"]`;

test('the page says the days and the cards that are ticked, at every answer', () => {
  const tab = open();
  for (const [answer, ...words] of [
    [() => {}, 'giorni: 0', ''],
    [() => tab.tick(is('MONDAY'), is('THURSDAY')), 'giorni: 2', ''],
    [() => tab.tick(is('legs')), 'giorni: 2', 'una scelta'],
    [() => tab.tick(is('back')), 'giorni: 2', '2 scelte'],
    [() => tab.tick(is('THURSDAY')), 'giorni: 1', '2 scelte']]) {
    answer();
    assert.deepEqual(read(tab), words, String(answer));
  }
});

test('the words follow the answers that come back with the page, not the ones the server drew', () => {
  const tab = open();
  tab.tick(is('MONDAY'), is('legs'));
  tab.visit('/piani');
  tab.visit(DAYS);
  assert.deepEqual(read(tab), ['giorni: 1', 'una scelta']);
});

test('a plan without the gym has only the days to say', () => {
  const tab = open(false);
  tab.tick(is('SUNDAY'));
  assert.deepEqual(read(tab), ['giorni: 1', null]);
});
