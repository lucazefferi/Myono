import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';
import { createRequire } from 'node:module';

/**
 * The box of the meal above the keyboard (29/12). Davide, with a video of «Alimentazione» on an iPhone: «Deve sempre aprire con box
 * testo sopra tastiera». The page was scrolled to bring the box up, and the box ended behind the keys. Here the script runs on a
 * bench with the two kinds of keyboard: the one that covers the page (a browser) and the one that shortens it (the apps).
 */
const file = new URL('../../src/main/resources/static/js/meal-box.js', import.meta.url);
const { lift, goesBack, hasKeyboard } = createRequire(import.meta.url)('../../src/main/resources/static/js/meal-box.js');

test('where the box stands: sixty points above the keys, whichever way the keyboard comes', () => {
  assert.equal(lift(844, { offsetTop: 0, height: 508 }, 844, true), 844 - 508 + 60, 'it covers the page');
  assert.equal(lift(844, { offsetTop: 0, height: 508 }, 508, true), 60, 'it shortens the page');
  assert.equal(lift(844, { offsetTop: 40, height: 508 }, 844, true), 844 - 548 + 60, 'and the page is pushed up under it');
  assert.equal(lift(844, { offsetTop: 0, height: 844 }, 844, true), Math.round(844 * 0.4) + 60, 'not up yet: about where it will be');
  assert.equal(lift(844, { offsetTop: 0, height: 844 }, 844, false), 60, 'going down: with the keys');
});

test('when the box goes back: left, or no keyboard came', () => {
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

/** A page with the box in its slot: 844 high, the slot from 700 to 760. */
function bench({ touched = true, coarse = true } = {}) {
  const heard = {};
  const on = (what, fn) => { (heard[what] ??= []).push(fn); };
  const style = () => ({ setProperty(k, v) { this[k] = v; }, removeProperty(k) { delete this[k]; } });
  const classes = new Set();
  const frame = { style: style() };
  const slot = { style: style(), offsetHeight: 60, parentElement: frame, getBoundingClientRect: () => ({ left: 32, width: 326 }) };
  const box = { style: style(), parentElement: slot, isConnected: true, contains: (e) => e === field,
    classList: { add: (c) => classes.add(c), remove: (c) => classes.delete(c) } };
  const field = { matches: (s) => s === '.meal-slot [name="meal"]', closest: () => box };
  const page = { clientHeight: 844 };
  const view = { height: 844, offsetTop: 0, addEventListener: (what, fn) => on('view ' + what, fn) };
  const timers = [];
  let clock = 5000;
  const window = { visualViewport: view, innerWidth: 390, scrollY: 0, matchMedia: () => ({ matches: coarse }),
    addEventListener: on, setTimeout: (fn, ms) => timers.push({ at: clock + ms, fn }),
    scrollTo: ({ top }) => { window.scrollY = top; } };
  const document = { documentElement: page, activeElement: null, addEventListener: on };
  vm.runInNewContext(readFileSync(file, 'utf8'), { window, document, Math, Date: { now: () => clock },
    navigator: { userActivation: { isActive: touched } } });
  const tell = (what, event = {}) => (heard[what] ?? []).forEach((fn) => fn(event));
  return { frame, slot, box, window, raised: () => classes.has('is-raised'), foot: () => box.style['--raised-foot'],
    focus() { document.activeElement = field; tell('focusin', { target: field }); },
    blur() { document.activeElement = null; tell('focusout', { target: field }); },
    keys(height, shortens) { view.height = 844 - height; page.clientHeight = shortens ? 844 - height : 844; tell('view resize'); },
    wait(ms) { clock += ms; timers.splice(0).forEach((t) => (t.at <= clock ? t.fn() : timers.push(t))); } };
}

for (const shortens of [false, true]) {
  test(`a tap raises the box, and closing the keyboard puts it back (${shortens ? 'the app' : 'a browser'})`, () => {
    const it = bench();
    it.focus();
    assert.ok(it.raised(), 'before the keyboard, or the phone scrolls the page to the field');
    assert.equal(it.slot.style.height, '60px', 'its place stays, and nothing under it moves');
    assert.equal(it.frame.style['--screen'], '844px', 'the figures keep the height of the whole screen');
    it.keys(320, shortens);
    assert.equal(it.foot(), shortens ? '60px' : '380px');
    it.window.scrollY = 240;
    it.keys(321, shortens);
    assert.equal(it.window.scrollY, 0, 'the page the phone pushed goes back');
    it.wait(2000);
    assert.ok(it.raised(), 'as long as somebody writes');
    it.blur();
    it.keys(0, shortens);
    it.wait(300);
    assert.ok(!it.raised());
    assert.equal(it.slot.style.height, '');
    assert.ok(!('--screen' in it.frame.style));
  });
}

test('no keyboard comes: the box goes back to its place', () => {
  const it = bench();
  it.focus();
  it.wait(1300);
  assert.ok(!it.raised());
});

test('a page that opens on the field without a finger waits for the keys', () => {
  const it = bench({ touched: false });
  it.focus();
  assert.ok(!it.raised(), 'no keyboard may come at all');
  it.keys(320, true);
  assert.ok(it.raised());
});

test('with a mouse nothing moves', () => {
  const it = bench({ coarse: false });
  it.focus();
  assert.ok(!it.raised());
});

test('a meal sent redraws the card: the box it held is let go', () => {
  const it = bench();
  it.focus();
  it.keys(320, true);
  it.box.isConnected = false;
  it.blur();
  it.keys(0, true);
  it.wait(1300);
  it.focus();
  assert.ok(it.raised(), 'and the next tap works');
});
