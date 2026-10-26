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
