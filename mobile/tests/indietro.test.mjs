import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { browserTab } from './browser-tab.mjs';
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

test('a page never opened takes the place of the one in view only, and the arrow comes back to where it was opened from', () => {
  // «Che giorni puoi?» opened from the calendar with its race: the arrow went round between two questions, for ever.
  let pila = ['/dashboard', '/programma', '/piani/nuovo/giorni'];
  pila = indietro.arriva(indietro.tornaA(pila, '/piani/nuovo/giorni', '/piani/nuovo/gara'), '/piani/nuovo/gara');
  assert.deepEqual(pila, ['/dashboard', '/programma', '/piani/nuovo/gara']);
  pila = indietro.arriva(indietro.tornaA(pila, '/piani/nuovo/gara', '/piani/nuovo'), '/piani/nuovo');
  assert.deepEqual(pila, ['/dashboard', '/programma', '/piani/nuovo']);
  assert.equal(indietro.precedente(pila, '/piani/nuovo'), '/programma');

  assert.deepEqual(indietro.tornaA(['/piani/proposta'], '/piani/proposta', '/piani/nuovo?riprendi='), ['/piani/nuovo?riprendi='],
    'with nothing below too');
  assert.deepEqual(indietro.tornaA(['/chat'], '/piani/proposta', '/piani/nuovo'), ['/chat'], 'a stack that does not know this page stays');
});

test('a link back to a page further down goes down to it: the ones in between were after it', () => {
  // «Va bene, si parte» refused brings to the race: its arrow is «Perché ti alleni?», not the days it was sent from.
  const pila = ['/piani', '/piani/nuovo', '/piani/nuovo/gara', '/piani/nuovo/giorni', '/piani/proposta', '/piani/nuovo/gara'];
  assert.deepEqual(indietro.tornaA(pila, '/piani/nuovo/gara', '/piani/nuovo'), ['/piani', '/piani/nuovo']);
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

test('back goes through the browser history down to the page to go to, over the entries of the page in view only', () => {
  const entries = [{ key: 'a' }, { key: 'b' }, { key: 'c' }];
  const names = { a: '/piani', b: '/piani/nuovo' };
  assert.equal(indietro.entriesDown(entries, 2, names, '/piani/nuovo'), 1);
  assert.equal(indietro.entriesDown(entries, 1, names, '/piani'), 1);
  assert.equal(indietro.entriesDown(entries, 0, names, '/piani'), 0, 'nothing below');
  assert.equal(indietro.entriesDown([{ key: 'z' }, { key: 'c' }], 1, names, '/piani'), 0, 'an entry nobody named: a step inside a page');
  assert.equal(indietro.entriesDown(entries, 2, names, '/piani'), 0, 'another page is in between: the athlete was there after it');
  // «Cambia qualcosa» comes back to the proposal: two entries of the same page.
  const changed = [{ key: 'a' }, { key: 'b' }, { key: 'c' }, { key: 'd' }];
  const twice = { a: '/piani', b: '/piani/nuovo/giorni', c: '/piani/proposta', d: '/piani/proposta' };
  assert.equal(indietro.entriesDown(changed, 3, twice, '/piani/nuovo/giorni'), 2);
});

test('the names follow the history: this page is written, the entries that are gone are dropped', () => {
  assert.deepEqual(indietro.named([{ key: 'a' }, { key: 'c' }], 1, { a: '/piani', b: '/piani/nuovo' }, '/chat'), { a: '/piani', c: '/chat' });
});

/*
 * The whole file on its pages (29/12): the functions above were right while the arrow brought up again, with Android's «back»,
 * the page just left, and the edge of the iPhone led from the first screen of the setup to the sign-in.
 */
const ARROW = '.arrow';
const arrow = (inside) => `<body><div class="edge-back"></div><main class="app-shell">${inside}</main></body>`;
/** An inner page, whose link is a fixed parent; the first question of a path, opened from anywhere; a question after another. */
const inner = arrow('<a class="back-link arrow" href="/analisi">Indietro</a>');
const first = arrow('<a class="arrow" data-back href="/piani">Indietro</a>');
const after = (before) => arrow(`<a class="arrow" data-back data-back-exact="true" href="${before}">Indietro</a>`);
const PAGES = { '/dashboard': arrow(''), '/programma': arrow(''), '/piani': arrow(''), '/login': arrow(''), '/analisi': inner,
  '/analisi/referto/r1': inner, '/analisi/ferritin': inner, '/piani/nuovo': first, '/piani/nuovo/giorni': after('/piani/nuovo'),
  '/welcome/body': arrow('<div class="onboarding" data-back-ends="true"></div>'), '/welcome/sports': after('/welcome/body') };

function walked(pages, options) {
  const tab = browserTab(PAGES, ['indietro.js'], options);
  pages.forEach((page) => tab.visit(page));
  return tab;
}

test('after the arrow the phone goes on back, and does not bring up again the page just left', () => {
  for (const [pages, before, andBefore] of [
    [['/dashboard', '/analisi/referto/r1', '/analisi/ferritin'], '/analisi/referto/r1', '/dashboard'],
    [['/piani', '/piani/nuovo', '/piani/nuovo/giorni'], '/piani/nuovo', '/piani']]) {
    const tab = walked(pages);
    tab.click(ARROW);
    assert.equal(tab.path, before);
    tab.back();
    assert.equal(tab.path, andBefore);
  }
});

test('the arrow of a question is the question before, and that one leads to where the path was opened from', () => {
  const tab = walked(['/programma', '/piani/nuovo/giorni']);
  tab.click(ARROW);
  assert.equal(tab.path, '/piani/nuovo', 'never opened: as the link says, not the page below');
  tab.click(ARROW);
  assert.equal(tab.path, '/programma', 'and not round between the two questions');
});

test('the arrow goes back where the browser does not tell its history, from a page it had in memory, and from a bookmark', () => {
  const exams = ['/dashboard', '/analisi/referto/r1', '/analisi/ferritin'];
  const untold = walked(exams, { tellsHistory: false });
  untold.click(ARROW);
  assert.equal(untold.path, '/analisi/referto/r1');

  const remembered = walked(exams);
  remembered.back({ inMemory: true });
  remembered.click(ARROW);
  assert.equal(remembered.path, '/dashboard');

  const bookmark = walked(['/analisi/ferritin']);
  bookmark.click(ARROW);
  assert.equal(bookmark.path, '/analisi', 'nothing before: its own link');
});

test('from the edge the iPhone goes where the arrow goes, and nowhere from the first screen of the setup', () => {
  const phone = (platform) => ({ capacitor: { isNativePlatform: () => true, getPlatform: () => platform } });
  for (const [what, pages, platform, reach, lands] of [
    ['the arrow of the page', ['/programma', '/piani/nuovo/giorni'], 'ios', 140, '/piani/nuovo'],
    ['without an arrow, the page before', ['/dashboard', '/programma'], 'ios', 140, '/dashboard'],
    ['the first screen of the setup, not the sign-in', ['/login', '/welcome/body'], 'ios', 140, '/welcome/body'],
    ['let go too early', ['/dashboard', '/programma'], 'ios', 60, '/programma'],
    ['Android has its own', ['/dashboard', '/programma'], 'android', 140, '/programma']]) {
    const tab = walked(pages, phone(platform));
    tab.fire('main', 'touchstart', { touches: [{ clientX: 6, clientY: 300 }] });
    tab.fire('main', 'touchmove', { touches: [{ clientX: reach, clientY: 304 }] });
    tab.fire('main', 'touchend', { changedTouches: [{ clientX: reach, clientY: 304 }] });
    assert.equal(tab.path, lands, what);
  }
});
