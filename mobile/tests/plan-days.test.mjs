import test from 'node:test';
import assert from 'node:assert/strict';
import { browserTab } from './browser-tab.mjs';

/*
 * «Che giorni puoi?» (28/12): the words of the page follow what is ticked, all of them written by the server
 * (training/plan-days.html) and chosen by plan-days.js, which runs here on the hooks of that page, in a fake tab. And «Quale
 * scheda, che giorno?» (29/12, plan-cards.html and plan-cards.js): a row says the card its field carries.
 */

const DAYS = '/piani/nuovo/giorni';
const CARDS = '/piani/nuovo/schede';
const WEEK = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'];

const days = `<body data-zone="Europe/Rome"><form id="plan-days" data-steps-keep data-steps-ends="">
  ${WEEK.map((day) => `<input type="checkbox" name="giorni" value="${day}">`).join('')}
  <p data-days-said>${[0, 1, 2, 3, 4, 5, 6, 7].map((n) => `<span data-days="${n}" ${n ? 'hidden' : ''}>giorni: ${n}</span>`).join('')}</p>
  </form></body>`;

const told = (when, what) => `<span class="card-day-pic"><i>disegno di ${what}</i></span>
  <span class="card-day-when">${when}</span><span class="card-day-what">${what}</span><span class="card-day-much">dice ${what}</span>`;

/** The page of two days, both left to Myono, for who has the given cards. */
const cards = (...names) => `<body data-zone="Europe/Rome"><form id="plan-cards" data-steps-keep data-steps-ends="">
  ${['MONDAY', 'FRIDAY'].map((day) => `<button class="card-day is-myono" type="button" id="${day}">
    <input type="hidden" name="giorno" data-steps-kept value="${day}:">${told(day, 'Decide Myono')}</button>`).join('')}
  </form><dialog id="quale-scheda"><h2 data-card-day></h2>
  <button class="card-day" type="button" data-card="">${told('', 'Decide Myono')}</button>
  ${names.map((name) => `<button class="card-day" type="button" data-card="${name}">${told('Gambe', 'Scheda ' + name)}</button>`).join('')}
  </dialog></body>`;

function open(path, html, script) {
  const site = { [path]: html, '/piani': '<body data-zone="Europe/Rome"></body>' };
  const tab = browserTab(site, ['steps.js', script]);
  tab.visit(path);
  return Object.assign(tab, { site });
}

const said = (tab) => tab.all('[data-days]').filter((one) => !one.hidden).map((one) => one.textContent).join();

/** What a row says, and what leaves with the form. */
const row = (tab, day) => [tab.$(`#${day} input`).value, tab.$(`#${day} .card-day-what`).textContent,
  tab.$(`#${day} .card-day-pic`).textContent, tab.$(`#${day}`).classList.contains('is-myono')];

const is = (value) => `[value="${value}"]`;

test('the page says the days that are ticked, at every answer', () => {
  const tab = open(DAYS, days, 'plan-days.js');
  assert.equal(said(tab), 'giorni: 0');
  tab.tick(is('MONDAY'), is('THURSDAY'));
  assert.equal(said(tab), 'giorni: 2');
  tab.tick(is('THURSDAY'));
  assert.equal(said(tab), 'giorni: 1');
});

test('the words follow the answers that come back with the page, not the ones the server drew', () => {
  const tab = open(DAYS, days, 'plan-days.js');
  tab.tick(is('MONDAY'));
  tab.visit('/piani');
  tab.visit(DAYS);
  assert.equal(said(tab), 'giorni: 1');
});

test('the card tapped goes on the day it was opened from, and «Decide Myono» takes it off', () => {
  const tab = open(CARDS, cards('legs', 'back'), 'plan-cards.js');
  tab.click('#FRIDAY');
  assert.equal(tab.$('[data-card-day]').textContent, 'FRIDAY');
  tab.click('[data-card="legs"]');
  assert.deepEqual(row(tab, 'FRIDAY'), ['FRIDAY:legs', 'Scheda legs', 'disegno di Scheda legs', false]);
  assert.deepEqual(row(tab, 'MONDAY'), ['MONDAY:', 'Decide Myono', 'disegno di Decide Myono', true]);
  assert.equal(tab.$('#FRIDAY .card-day-when').textContent, 'FRIDAY', 'the row keeps its day');

  tab.click('#FRIDAY');
  assert.equal(tab.$('[data-card="legs"]').getAttribute('aria-pressed'), 'true');
  tab.click('[data-card=""]');
  assert.deepEqual(row(tab, 'FRIDAY'), ['FRIDAY:', 'Decide Myono', 'disegno di Decide Myono', true]);
});

test('the cards chosen come back with the page, and one that is gone leaves the day to Myono', () => {
  const tab = open(CARDS, cards('legs', 'back'), 'plan-cards.js');
  tab.click('#MONDAY');
  tab.click('[data-card="back"]');
  tab.visit('/piani');
  tab.visit(CARDS);
  assert.deepEqual(row(tab, 'MONDAY'), ['MONDAY:back', 'Scheda back', 'disegno di Scheda back', false]);

  tab.site[CARDS] = cards('legs');
  tab.visit('/piani');
  tab.visit(CARDS);
  assert.deepEqual(row(tab, 'MONDAY'), ['MONDAY:', 'Decide Myono', 'disegno di Decide Myono', true]);
});
