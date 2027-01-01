import test from 'node:test';
import assert from 'node:assert/strict';
import { browserTab } from './browser-tab.mjs';

/*
 * «Quale scheda, che giorno?» (29/12, plan-cards.html and plan-cards.js): a row says the card its field carries, all of them
 * written by the server, in a fake tab.
 */

const CARDS = '/piani/nuovo/schede';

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

/** What a row says, and what leaves with the form. */
const row = (tab, day) => [tab.$(`#${day} input`).value, tab.$(`#${day} .card-day-what`).textContent,
  tab.$(`#${day} .card-day-pic`).textContent, tab.$(`#${day}`).classList.contains('is-myono')];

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
