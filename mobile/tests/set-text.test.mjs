// 15/12, Luca: «sono ancora scattose le animazioni». A counter changes the value of its text node and never replaces it: a node
// inserted at every frame made the browser restyle the whole home, for the :has() rules on the root.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const source = readFileSync(new URL('../../src/main/resources/static/js/app.js', import.meta.url), 'utf8');
const start = source.indexOf('function setText(element, text)');
assert.ok(start > 0, 'app.js has setText()');
let depth = 0, end = source.indexOf('{', start);
for (let i = end; i < source.length; i++) {
  if (source[i] === '{') depth++;
  if (source[i] === '}' && --depth === 0) { end = i + 1; break; }
}
const setText = new Function(source.slice(start, end) + '\nreturn setText;')();

test('a counter with one text node keeps that node and changes its value', () => {
  const node = { nodeType: 3, nodeValue: '0' };
  const element = { firstChild: node, lastChild: node, set textContent(v) { throw new Error('replaced'); } };
  setText(element, '517');
  assert.equal(element.firstChild, node);
  assert.equal(node.nodeValue, '517');
});

test('an element with more than a text node is written whole', () => {
  let written = null;
  const element = { firstChild: { nodeType: 1 }, lastChild: { nodeType: 3 }, set textContent(v) { written = v; } };
  setText(element, '12');
  assert.equal(written, '12');
});
