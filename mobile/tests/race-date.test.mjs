import test from 'node:test';
import assert from 'node:assert/strict';
import { browserTab } from './browser-tab.mjs';

/*
 * «Quando e dove?» (29/12): the race's card at the top follows what is written under it. The hooks are the ones of
 * training/plan-race-date.html and of the card it draws (week-strip :: raceCard, TheNewPlanPagesRenderTest); the script is the
 * real one, in a fake tab.
 */

const WHEN = '/piani/nuovo/gara/quando';

const page = `<body data-zone="Europe/Rome"><form id="race-date" data-steps-keep data-steps-ends="">
  <div data-race-preview data-today="2026-12-29" data-months="GEN FEB MAR APR MAG GIU LUG AGO SET OTT NOV DIC" data-unnamed="Gara trail"
       data-tomorrow="domani" data-ahead="fra %N% giorni">
    <span class="next-planned-when" hidden></span>
    <h3 class="next-planned-title"><span class="race-card-day"><b>?</b><span></span></span><span>Gara trail</span></h3>
    <span class="race-card-name" hidden>Gara trail</span><span class="race-card-place" hidden></span>
  </div>
  <input type="date" name="giorno"><span data-race-unset hidden>Scegli il giorno</span>
  <input type="radio" name="fra" value="giorno" checked><input type="radio" name="fra" value="3" data-day="2027-04-04">
  <input type="text" name="nome"><input type="text" name="luogo"></form></body>`;

function open() {
  const tab = browserTab({ [WHEN]: page, '/piani': '<body data-zone="Europe/Rome"></body>' }, ['steps.js', 'race-date.js']);
  tab.visit(WHEN);
  return tab;
}

/** The card as it is read: the day, the month, how far it is, the name, the place; what is hidden is not read. */
const card = (tab) => ['.race-card-day b', '.race-card-day span', '.next-planned-when', '.race-card-name', '.race-card-place']
  .map((piece) => tab.$(piece)).map((piece) => (piece.hidden ? '' : piece.textContent));

const unset = (tab) => !tab.$('[data-race-unset]').hidden;

test('the card says the day, the name and the place as they are written', () => {
  const tab = open();
  assert.deepEqual(card(tab), ['?', '', '', '', ''], 'the title already says «Gara trail»');
  assert.equal(unset(tab), true);
  tab.type('[name="giorno"]', '2027-04-11');
  tab.type('[name="nome"]', ' Trail dei tre rifugi ');
  tab.type('[name="luogo"]', 'Bobbio');
  assert.deepEqual(card(tab), ['11', 'APR', 'fra 103 giorni', 'Trail dei tre rifugi', 'Bobbio']);
  assert.equal(unset(tab), false);
  tab.type('[name="giorno"]', '2026-12-30');
  assert.equal(card(tab)[2], 'domani');
});

test('the day and «Fra 3 mesi» are one answer: the last one touched', () => {
  const tab = open();
  tab.type('[name="giorno"]', '2027-02-07');
  tab.tick('[value="3"]');
  assert.deepEqual([tab.$('[name="giorno"]').value, ...card(tab).slice(0, 3)], ['', '4', 'APR', 'fra 96 giorni']);
  tab.type('[name="giorno"]', '2027-02-07');
  assert.deepEqual([tab.$('[value="giorno"]').checked, ...card(tab).slice(0, 3)], [true, '7', 'FEB', 'fra 40 giorni']);
});

test('the card follows the answers that come back with the page', () => {
  const tab = open();
  tab.type('[name="giorno"]', '2027-04-11');
  tab.type('[name="luogo"]', 'Bobbio');
  tab.visit('/piani');
  tab.visit(WHEN);
  assert.deepEqual(card(tab), ['11', 'APR', 'fra 103 giorni', '', 'Bobbio']);
});
