import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
const require = createRequire(import.meta.url);
const indietro = require('../../src/main/resources/static/js/indietro.js');

/*
 * «Indietro» porta alla pagina di prima (26/10, Luca: «se aprendo un valore premi indietro, anziché riportarmi al
 * riepilogativo di tutte le voci di quel referto mi rimanda all'elenco di tutti i referti, no! [...] indietro porta sempre
 * alla pagina precedente nella logica del flusso»). Le funzioni pure di indietro.js: la pila delle pagine della scheda.
 */

test('a page reached from another goes back to it, not to its fixed parent', () => {
  let pila = [];
  pila = indietro.arriva(pila, '/analisi');
  pila = indietro.arriva(pila, '/analisi/referto/r1');
  pila = indietro.arriva(pila, '/analisi/hemoglobin');
  assert.equal(indietro.precedente(pila, '/analisi/hemoglobin'), '/analisi/referto/r1');
});

test('going back pops the page, so back again goes one more step, never round in a circle', () => {
  let pila = ['/dashboard', '/analisi', '/analisi/referto/r1', '/analisi/hemoglobin'];
  pila = indietro.arriva(pila, '/analisi/referto/r1');
  assert.deepEqual(pila, ['/dashboard', '/analisi', '/analisi/referto/r1']);
  assert.equal(indietro.precedente(pila, '/analisi/referto/r1'), '/analisi');
  pila = indietro.arriva(pila, '/analisi');
  assert.equal(indietro.precedente(pila, '/analisi'), '/dashboard');
});

test('the same page again - a reload, a save that comes back to it - is not a step', () => {
  let pila = ['/analisi', '/analisi/referto/r1'];
  pila = indietro.arriva(pila, '/analisi/referto/r1');
  assert.deepEqual(pila, ['/analisi', '/analisi/referto/r1']);
  assert.equal(indietro.precedente(pila, '/analisi/referto/r1'), '/analisi');
});

test('with nothing before - a bookmark, a notification - there is no previous page, and the link keeps its parent', () => {
  assert.equal(indietro.precedente([], '/weight'), null);
  assert.equal(indietro.precedente(['/weight'], '/weight'), null);
  assert.equal(indietro.precedente(['/a', '/b'], '/c'), null, 'a page that is not on top is not where we are');
});

test('the address loses the hash and the parameter that opened a sheet, so going back does not open it again', () => {
  assert.equal(indietro.chiave('https://x/analisi/referto/r1?modifica=true#modifica', ['modifica']),
    '/analisi/referto/r1');
  assert.equal(indietro.chiave('https://x/allenamento?sport=running&nuova=1', ['nuova']), '/allenamento?sport=running');
  assert.equal(indietro.chiave('https://x/sessions?page=2', []), '/sessions?page=2');
});

test('the pile has a ceiling: an afternoon of browsing does not grow it without end', () => {
  let pila = [];
  for (let i = 0; i < 100; i++) pila = indietro.arriva(pila, '/p' + i);
  assert.equal(pila.length, indietro.TETTO);
  assert.equal(pila[pila.length - 1], '/p99');
});

/*
 * Lo scorrimento fra gli esami (26/10, Luca: «scorrendo la pagina a dx e sx si passa da un valore al
 * successivo/precedente»): il gesto, e la pila che non ne fa un passo.
 */

test('a horizontal swipe goes to the next test leftwards and to the previous one rightwards', () => {
  assert.equal(indietro.gesto(-120, 10, 200, 390), 'next');
  assert.equal(indietro.gesto(120, -15, 200, 390), 'prev');
});

test('a short, slanted or edge swipe is the page scrolling or the phone going back, not a step', () => {
  assert.equal(indietro.gesto(-40, 0, 200, 390), null, 'too short');
  assert.equal(indietro.gesto(-90, 80, 200, 390), null, 'more down than across: scrolling');
  assert.equal(indietro.gesto(120, 0, 10, 390), null, 'from the left edge: the phone goes back');
  assert.equal(indietro.gesto(-120, 0, 382, 390), null, 'from the right edge');
});

test('swiping replaces the page in the pile: after ten tests, back goes to the entry', () => {
  let pila = ['/analisi', '/analisi/referto/r1', '/analisi/ferritin'];
  for (const esame of ['/analisi/hemoglobin', '/analisi/hematocrit', '/analisi/red-cells']) {
    pila = indietro.arriva(indietro.sostituisci(pila, pila[pila.length - 1]), esame);
  }
  assert.deepEqual(pila, ['/analisi', '/analisi/referto/r1', '/analisi/red-cells']);
  assert.equal(indietro.precedente(pila, '/analisi/red-cells'), '/analisi/referto/r1');
  assert.deepEqual(indietro.sostituisci(['/a', '/b'], '/c'), ['/a', '/b'], 'a page not on top is not removed');
});

/*
 * Dal bordo sinistro verso destra si torna indietro (06/11, Luca: «Implementiamo anche la funzione di trascinare bordo
 * dello schermo verso dx per tornare indietro»): quanto del gesto è fatto, e quando non è quel gesto.
 */
test('from the left edge to the right is the way back, filled at 80 points', () => {
  assert.equal(indietro.dalBordo(8, 40, 4), 0.5);
  assert.equal(indietro.dalBordo(8, 80, 10), 1);
  assert.equal(indietro.dalBordo(8, 200, 10), 1, 'never more than full');
});

test('not from the middle, not to the left, and not when the page is scrolling', () => {
  assert.equal(indietro.dalBordo(40, 120, 0), null, 'started away from the edge');
  assert.equal(indietro.dalBordo(8, -30, 0), null, 'towards the left');
  assert.equal(indietro.dalBordo(8, 60, 50), null, 'more down than across');
});

/*
 * «Indietro» dalla proposta di un piano (16/12, Luca: «se quando arrivo alla proposta finale faccio indietro mi riporta
 * all'inizio, invece indietro deve sempre riportarti allo step prima salvato»): la pagina sotto nella pila era il modulo
 * aperto da capo, e la pila vinceva sul collegamento che lo riapre all'ultimo passo.
 */
test('a link that knows its way back takes the place of the page below, and the one before stays', () => {
  const pila = ['/piani', '/piani/nuovo', '/piani/proposta'];
  const dopo = indietro.tornaA(pila, '/piani/proposta', '/piani/nuovo?riprendi=');
  assert.deepEqual(dopo, ['/piani', '/piani/nuovo?riprendi=']);
  assert.deepEqual(indietro.arriva(dopo, '/piani/nuovo?riprendi='), dopo, 'arriving there is not a step');
  assert.equal(indietro.precedente(dopo, '/piani/nuovo?riprendi='), '/piani', 'and back from the form goes to the plans');
});

test('with nothing below, the link is followed and the pile is left as it is', () => {
  assert.deepEqual(indietro.tornaA(['/piani/proposta'], '/piani/proposta', '/piani/nuovo?riprendi='), ['/piani/proposta']);
});

test('a page that changes its address in place takes the top of the stack with it', () => {
  assert.deepEqual(indietro.rinomina(['/planned', '/dashboard?pasto'], '/dashboard?pasto', '/dashboard?tab=allenamenti'),
    ['/planned', '/dashboard?tab=allenamenti']);
  assert.deepEqual(indietro.rinomina(['/planned', '/sessions/3'], '/dashboard?pasto', '/dashboard?tab=feed'),
    ['/planned', '/sessions/3'], 'only the page on top');
  assert.deepEqual(indietro.rinomina([], '/dashboard', '/dashboard?tab=feed'), []);
});

/* Security audit, 25/12: an address starting with two slashes is another site when it is followed as a link. */
test('the way back is always an address of this site', () => {
  for (const [address, kept] of [['//example.org/x', '/example.org/x'], ['///example.org/x', '/example.org/x'],
    ['/\\example.org/x', '/example.org/x'], ['/', '/'], ['/chat?da=//x', '/chat?da=//x']]) {
    assert.equal(indietro.chiave('https://myono.test' + address), kept);
  }
});

test('back is one entry of the browser history only when the page below is the one to go to', () => {
  const entries = [{ key: 'a' }, { key: 'b' }, { key: 'c' }];
  const names = { a: '/piani', b: '/piani/nuovo' };
  assert.equal(indietro.pageBelow(entries, 2, names), '/piani/nuovo');
  assert.equal(indietro.pageBelow(entries, 1, names), '/piani');
  assert.equal(indietro.pageBelow(entries, 0, names), null, 'nothing below');
  assert.equal(indietro.pageBelow([{ key: 'z' }, { key: 'c' }], 1, names), null, 'an entry nobody named: a step inside a page');
});

test('the names follow the history: this page is written, the entries that are gone are dropped', () => {
  assert.deepEqual(indietro.named([{ key: 'a' }, { key: 'c' }], 1, { a: '/piani', b: '/piani/nuovo' }, '/chat'), { a: '/piani', c: '/chat' });
});
