import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
const require = createRequire(import.meta.url);
const catalogo = require('../../src/main/resources/static/js/catalogo.js');

/*
 * Il catalogo con i filtri (25/11, Luca: «Filtri adesso»). Le funzioni pure di catalogo.js: la ricerca, i filtri che si
 * sommano dentro una tendina e restringono fra tendine, e i numeri accanto alle voci, che contano gli altri filtri.
 */

const riga = (zone, tool, kind, chiavi) => ({ zone, tool: [tool], kind: [kind], chiavi });
const RIGHE = [
  riga(['CHEST'], 'DUMBBELL', 'COMPOUND', ['panca piana con manubri', 'dumbbell bench press', 'panca']),
  riga(['CHEST'], 'MACHINE', 'ISOLATION', ['pectoral machine', 'butterfly']),
  riga(['LEGS'], 'MACHINE', 'ISOLATION', ['leg extension']),
  riga(['LEGS', 'GLUTES'], 'MACHINE', 'COMPOUND', ['pressa', 'leg press']),
  riga(['LEGS', 'GLUTES'], 'BARBELL', 'COMPOUND', ['squat con bilanciere', 'barbell squat', 'squat']),
  riga(['CHEST'], 'KETTLEBELL', 'COMPOUND', ['floor press con kettlebell', 'kettlebell floor press']),
];
const nessuno = () => ({ zone: [], tool: [], kind: [] });

test('the search is the one of the name menu: a name that starts so, or every word at the start of a word', () => {
  assert.equal(catalogo.trova(['panca piana con manubri'], 'panca'), true);
  assert.equal(catalogo.trova(['panca piana con manubri'], 'pia man'), true);
  assert.equal(catalogo.trova(['dumbbell bench press'], 'Bench'), true, 'the other language, and the case, do not matter');
  assert.equal(catalogo.trova(['panca piana con manubri'], 'iana'), false, 'not from the middle of a word');
  assert.equal(catalogo.trova(['squat con bilanciere'], 'squàt'), true, 'without accents, like ExerciseCatalog.normalize');
  assert.equal(catalogo.trova(['squat'], '   '), true, 'nothing written: everything');
});

test('inside one filter the entries add up, across filters they narrow', () => {
  const petto = { ...nessuno(), zone: ['CHEST'] };
  assert.deepEqual(catalogo.visibili(RIGHE, petto, ''), [true, true, false, false, false, true]);
  const pettoOGambe = { ...nessuno(), zone: ['CHEST', 'LEGS'] };
  assert.equal(catalogo.visibili(RIGHE, pettoOGambe, '').filter(Boolean).length, 6);
  const pettoEManubri = { ...nessuno(), zone: ['CHEST'], tool: ['DUMBBELL', 'KETTLEBELL'] };
  assert.deepEqual(catalogo.visibili(RIGHE, pettoEManubri, ''), [true, false, false, false, false, true]);
});

test('isolation machines are Machines with Isolation, the others Machines with Compound', () => {
  const isolanti = { ...nessuno(), tool: ['MACHINE'], kind: ['ISOLATION'] };
  assert.deepEqual(catalogo.visibili(RIGHE, isolanti, ''), [false, true, true, false, false, false]);
  const nonIsolanti = { ...nessuno(), tool: ['MACHINE'], kind: ['COMPOUND'] };
  assert.deepEqual(catalogo.visibili(RIGHE, nonIsolanti, ''), [false, false, false, true, false, false]);
});

test('the number beside an entry counts the other filters and the search, never its own', () => {
  const macchine = { ...nessuno(), tool: ['MACHINE'] };
  assert.deepEqual(catalogo.conti(RIGHE, macchine, '', 'tool'),
    { DUMBBELL: 1, MACHINE: 3, BARBELL: 1, KETTLEBELL: 1 }, 'choosing Machines does not put the others to zero');
  assert.deepEqual(catalogo.conti(RIGHE, macchine, '', 'kind'), { ISOLATION: 2, COMPOUND: 1 });
  assert.deepEqual(catalogo.conti(RIGHE, macchine, '', 'zone'), { CHEST: 1, LEGS: 2, GLUTES: 1 },
    'an exercise with two areas counts in both');
  assert.deepEqual(catalogo.conti(RIGHE, nessuno(), 'squat', 'tool'), { BARBELL: 1 });
});

test('a sentence of the server keeps its words: only the placeholder changes', () => {
  assert.equal(catalogo.frase('Aggiungi %N% esercizi', 3), 'Aggiungi 3 esercizi');
  assert.equal(catalogo.frase('Aggiungi «%s» come esercizio tuo', 'Pippo'), 'Aggiungi «Pippo» come esercizio tuo');
  assert.equal(catalogo.normalizza('  Panca piana - con Bilanciere '), 'panca piana con bilanciere');
});
