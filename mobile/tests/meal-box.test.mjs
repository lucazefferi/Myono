import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import { createRequire } from 'node:module';

/**
 * Writing a meal (29/12). Davide, with a video of «Alimentazione» on an iPhone: «Deve sempre aprire con box testo sopra tastiera
 * [...] la schermata completa deve stare in una inquadratura». The box lifted over a scrolling page covered the rings and was cut
 * by the folder; now the whole frame takes the height the keys leave. Here the script runs on a bench with the two kinds of
 * keyboard: the one that covers the page (a browser) and the one that shortens it (the apps).
 */
const file = new URL('../../src/main/resources/static/js/meal-box.js', import.meta.url);
const { keysTop, goesBack, hasKeyboard } = createRequire(import.meta.url)('../../src/main/resources/static/js/meal-box.js');

test('where the keys begin, whichever way the keyboard comes', () => {
  assert.equal(keysTop(844, { offsetTop: 0, height: 508 }, 844, true), 508, 'it covers the page');
  assert.equal(keysTop(844, { offsetTop: 0, height: 508 }, 508, true), 508, 'it shortens the page');
  assert.equal(keysTop(844, { offsetTop: 40, height: 508 }, 844, true), 548, 'and the page is pushed up under it');
  assert.equal(keysTop(844, { offsetTop: 0, height: 844 }, 844, true), Math.round(844 * 0.62), 'not up yet: about where it will be');
  assert.equal(keysTop(844, { offsetTop: 0, height: 844 }, 844, true, 310), 534, 'or where it was the last time');
  assert.equal(keysTop(844, { offsetTop: 0, height: 844 }, 844, false, 310), 844, 'left, and gone');
});

test('when the page goes back: left, or no keyboard came', () => {
  assert.equal(hasKeyboard(844, { height: 700 }), true);
  assert.equal(hasKeyboard(844, { height: 760 }), false, 'the bars of a browser are not a keyboard');
  assert.equal(goesBack(1000, 0, null, false), false);
  assert.equal(goesBack(1200, 0, null, false), true, 'a real keyboard is attached');
  assert.equal(goesBack(9000, 0, null, true), false, 'as long as somebody writes');
  assert.equal(goesBack(9100, 0, 9000, false), false, 'its own arrow must still be there under the finger');
  assert.equal(goesBack(9250, 0, 9000, false), true);
  assert.equal(goesBack(9250, 0, 9000, true), false, 'left with the keys still up: it waits for them to go');
  assert.equal(goesBack(10200, 0, 9000, true), true, 'and not for ever');
});

/** A page 844 high whose frame starts at 140, or at 60 without its title, and needs `needs[step]` points. */
function bench({ touched = true, coarse = true, needs = [300, 260, 220, 160] } = {}) {
  const heard = {};
  const on = (what, fn) => { (heard[what] ??= []).push(fn); };
  let step = null;
  const root = { clientHeight: 844, setAttribute: (k, v) => { assert.equal(k, 'data-writing-meal'); step = Number(v); },
    removeAttribute: () => { step = null; } };
  const frame = { isConnected: true, contains: (e) => e === field, get offsetHeight() { return needs[step]; },
    getBoundingClientRect: () => ({ top: (step === 0 ? 140 : 60) - window.scrollY }),
    style: { setProperty(k, v) { this[k] = v; }, removeProperty(k) { delete this[k]; } } };
  const field = { matches: (s) => s === '.nutrition-frame [name="meal"]', closest: () => frame };
  const view = { height: 844, offsetTop: 0, addEventListener: (what, fn) => on('view ' + what, fn) };
  const timers = [];
  let clock = 5000;
  const window = { visualViewport: view, innerWidth: 390, scrollY: 0, matchMedia: () => ({ matches: coarse }),
    addEventListener: on, setTimeout: (fn, ms) => timers.push({ at: clock + ms, fn }),
    scrollTo: ({ top }) => { window.scrollY = top; } };
  const document = { documentElement: root, activeElement: null, addEventListener: on };
  vm.runInNewContext(readFileSync(file, 'utf8'), { window, document, Math, String, Date: { now: () => clock },
    navigator: { userActivation: { isActive: touched } } });
  const tell = (what, event = {}) => (heard[what] ?? []).forEach((fn) => fn(event));
  return { frame, window, needs, step: () => step, room: () => frame.style['--writing'],
    focus() { document.activeElement = field; tell('focusin', { target: field }); },
    blur() { document.activeElement = null; tell('focusout', { target: field }); },
    writes() { tell('input', { target: field }); this.wait(0); },
    keys(height, shortens) { view.height = 844 - height; root.clientHeight = shortens ? 844 - height : 844; tell('view resize'); },
    wait(ms) { clock += ms; timers.splice(0).forEach((t) => (t.at <= clock ? t.fn() : timers.push(t))); } };
}

for (const shortens of [false, true]) {
  test(`writing, the frame takes what the keys leave, and gives it back (${shortens ? 'the app' : 'a browser'})`, () => {
    const it = bench();
    it.window.scrollY = 90;
    it.focus();
    assert.notEqual(it.step(), null, 'before the keyboard, or the phone scrolls the page to the field');
    assert.equal(it.window.scrollY, 0, 'the page starts from its top');
    it.keys(320, shortens);
    assert.equal(it.step(), 0);
    assert.equal(it.room(), 844 - 320 - 68 - 140 + 'px', 'down to «Fatto», whichever keyboard it is');
    it.window.scrollY = 240;
    it.keys(321, shortens);
    assert.equal(it.window.scrollY, 0, 'the page the phone pushed goes back');
    it.wait(2000);
    assert.equal(it.step(), 0, 'as long as somebody writes');
    it.blur();
    it.keys(0, shortens);
    it.wait(300);
    assert.equal(it.step(), null);
    assert.ok(!('--writing' in it.frame.style));
    assert.equal(it.window.scrollY, 90, 'where it was');
  });
}

test('what does not fit gives way a step at a time, and a line more in the box asks again', () => {
  const it = bench({ needs: [330, 260, 220, 160] });
  it.focus();
  it.keys(320, true);
  assert.equal(it.step(), 1, '330 points do not fit in 316: the title goes');
  it.needs.splice(0, 4, 500, 480, 390, 200);
  it.writes();
  assert.equal(it.step(), 2);
  it.needs.splice(0, 4, 900, 900, 900, 900);
  it.writes();
  assert.equal(it.step(), 3, 'and there it stops');
});

test('no keyboard comes: the page goes back', () => {
  const it = bench();
  it.focus();
  it.wait(1300);
  assert.equal(it.step(), null);
});

test('a page that opens on the field without a finger waits for the keys', () => {
  const it = bench({ touched: false });
  it.focus();
  assert.equal(it.step(), null, 'no keyboard may come at all');
  it.keys(320, true);
  assert.equal(it.step(), 0);
});

test('with a mouse nothing moves', () => {
  const it = bench({ coarse: false });
  it.focus();
  assert.equal(it.step(), null);
});

test('a meal sent redraws the card: the frame it had is let go', () => {
  const it = bench();
  it.focus();
  it.keys(320, true);
  it.frame.isConnected = false;
  it.blur();
  it.keys(0, true);
  assert.equal(it.step(), null);
  it.frame.isConnected = true;
  it.wait(1300);
  it.focus();
  assert.equal(it.step(), 0, 'and the next tap works');
});
