import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
const require = createRequire(import.meta.url);
const pieghe = require('../../src/main/resources/static/js/pieghe.js');

// A fold opens from anywhere on its face (Luca, 10/12: «deve bastare toccarla per aprirla, non deve essere necessario
// toccare solamente la V, in tutte»). The rules of pieghe.js, on a fake DOM just big enough for them.

function el(tagName, { attrs = {}, classes = [], top = 0, height = 20, children = [], open = false } = {}) {
  const node = {
    tagName, open, parentElement: null, children, isContentEditable: false,
    classList: { contains: (name) => classes.includes(name) },
    hasAttribute: (name) => name in attrs,
    getAttribute: (name) => (name in attrs ? attrs[name] : null),
    getBoundingClientRect: () => ({ top, bottom: top + height, width: height ? 100 : 0, height }),
    contains(other) {
      for (let n = other; n; n = n.parentElement) if (n === node) return true;
      return false;
    },
    clicked: 0,
    click() { node.clicked++; },
    querySelectorAll(selector) {
      const found = [];
      const walk = (n) => n.children.forEach((child) => { if (child.matches(selector)) found.push(child); walk(child); });
      walk(node);
      return found;
    },
    querySelector(selector) { return node.querySelectorAll(selector)[0] || null; },
    matches(selector) {
      if (selector === 'summary') return tagName === 'SUMMARY';
      const attr = /^\[([a-z-]+)\]$/.exec(selector);
      if (attr) return attr[1] in attrs;
      const cls = /^\.([a-z-]+)$/.exec(selector);
      return cls ? classes.includes(cls[1]) : false;
    },
  };
  children.forEach((child) => { child.parentElement = node; });
  return node;
}

// A <details> tile: the head at 0-40, the content from 60 down.
function tile({ open = false, classes = ['card'] } = {}) {
  const title = el('SPAN', { top: 10 });
  const summary = el('SUMMARY', { top: 0, height: 40, children: [title] });
  const row = el('DIV', { top: 60, height: 30 });
  const body = el('DIV', { top: 60, height: 120, children: [row] });
  const details = el('DETAILS', { open, classes, top: -24, height: 220, children: [summary, body] });
  return { details, summary, title, body, row };
}

test('closed, a tap on the padding of the tile opens it, as the V does', () => {
  const { details, summary } = tile();
  assert.equal(pieghe.foldToggle(details, -10), summary);
});

test('open, the padding beside the head closes it, and the padding beside the content does nothing', () => {
  const { details, summary } = tile({ open: true });
  assert.equal(pieghe.foldToggle(details, 20), summary, 'the band of the head');
  assert.equal(pieghe.foldToggle(details, 100), null, 'beside a set or a row: not a fold away');
});

test('the summary and what is inside it are the browser\'s: nothing is clicked twice', () => {
  const { title, summary } = tile();
  assert.equal(pieghe.foldToggle(summary, 10), null);
  assert.equal(pieghe.foldToggle(title, 10), null);
});

test('the «?» keeps its bubble', () => {
  const { details } = tile({ classes: ['explain'] });
  assert.equal(pieghe.foldToggle(details, -10), null);
});

test('a card around the fold opens it from its head, and from its padding', () => {
  const head = el('DIV', { top: 0, height: 40, children: [el('SPAN', { top: 4 })] });
  const v = el('SUMMARY', { top: 0, height: 44 });
  const fold = el('DETAILS', { top: 56, height: 0, children: [v] });
  const card = el('ARTICLE', { attrs: { 'data-fold-face': 'summary' }, top: -16, height: 90, children: [head, fold] });
  assert.equal(pieghe.foldToggle(head.children[0], 10), v);
  assert.equal(pieghe.foldToggle(card, 70), v);
});

test('a link, a button, a field or a grip on the face stays itself', () => {
  for (const tag of ['A', 'BUTTON', 'INPUT', 'LABEL']) {
    const control = el(tag, { top: 10 });
    const v = el('SUMMARY', { top: 0, height: 44 });
    el('DIV', { attrs: { 'data-fold-face': 'summary' }, children: [control, el('DETAILS', { children: [v] })] });
    assert.equal(pieghe.foldToggle(control, 10), null, tag);
  }
  const grip = el('SPAN', { attrs: { 'data-row-grip': '' }, top: 10 });
  const v = el('SUMMARY', { top: 0, height: 44 });
  el('DIV', { attrs: { 'data-fold-face': 'summary' }, children: [grip, el('DETAILS', { children: [v] })] });
  assert.equal(pieghe.foldToggle(grip, 10), null);
});

test('a bar opened by its button: closed from all of it, open only above what it shows', () => {
  const button = el('BUTTON', { attrs: { 'data-meal-past-toggle': '', 'aria-expanded': 'false' }, top: 0, height: 44 });
  const choice = el('FIELDSET', { classes: ['meal-past-choice'], top: 60, height: 80 });
  const bar = el('DIV', { attrs: { 'data-fold-face': '[data-meal-past-toggle]', 'data-fold-body': '.meal-past-choice' },
    top: 0, height: 44, children: [button, choice] });
  assert.equal(pieghe.foldToggle(bar, 20), button, 'the side band of the closed bar');
  button.getAttribute = (name) => (name === 'aria-expanded' ? 'true' : null);
  assert.equal(pieghe.foldToggle(bar, 20), button, 'open, the band of the button closes it');
  assert.equal(pieghe.foldToggle(bar, 100), null, 'open, beside the choice nothing happens');
});

test('a text that opens from a «read all» below it: anywhere opens it, and open only the summary closes it', () => {
  const text = el('DIV', { classes: ['ai-feedback-body'], top: 0, height: 200 });
  const word = el('SPAN', { top: 40 });
  text.children.push(word); word.parentElement = text;
  const more = el('SUMMARY', { top: 210, height: 24 });
  const fold = el('DETAILS', { top: 210, height: 24, children: [more] });
  const when = el('SPAN', { top: 212 });
  const box = el('DIV', { attrs: { 'data-fold-face': 'summary', 'data-fold-body': '.ai-feedback-body' },
    top: 0, height: 240, children: [text, fold, when] });
  assert.equal(pieghe.foldToggle(word, 40), more, 'closed, the text opens it');
  fold.open = true;
  assert.equal(pieghe.foldToggle(word, 40), null, 'open, a tap on the text to read or copy it leaves it open');
  assert.equal(pieghe.foldToggle(when, 212), null, 'open, the hour beside «read all» leaves it open');
  assert.equal(pieghe.foldToggle(box, 120), null);
});

test('a face that names no toggle does nothing', () => {
  const v = el('SUMMARY', { top: 0, height: 44 });
  const span = el('SPAN', { top: 4 });
  el('DIV', { attrs: { 'data-fold-face': '' }, children: [span, el('DETAILS', { children: [v] })] });
  assert.equal(pieghe.foldToggle(span, 10), null);
});

test('outside any fold nothing is clicked', () => {
  const span = el('SPAN');
  el('DIV', { children: [span] });
  assert.equal(pieghe.foldToggle(span, 10), null);
  assert.equal(pieghe.foldToggle(null, 10), null);
});
