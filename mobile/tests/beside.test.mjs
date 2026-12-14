// 15/12, Luca: «le animazioni partono solo per il fascicolo visionato». A figure in a part of the home carousel that is
// beside the screen waits; one on the screen, or not drawn at all, does not.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const source = readFileSync(new URL('../../src/main/resources/static/js/app.js', import.meta.url), 'utf8');
const start = source.indexOf('function beside(element)');
assert.ok(start > 0, 'app.js has beside()');
let depth = 0, end = source.indexOf('{', start);
for (let i = end; i < source.length; i++) {
  if (source[i] === '{') depth++;
  if (source[i] === '}' && --depth === 0) { end = i + 1; break; }
}
const beside = new Function('window', source.slice(start, end) + '\nreturn beside;')({ innerWidth: 390 });
const at = (left, width) => ({ getBoundingClientRect: () => ({ left, right: left + width, width }) });

test('a figure on the screen does not wait', () => {
  assert.equal(beside(at(16, 300)), false);
});

test('a figure in the next or the previous part waits', () => {
  assert.equal(beside(at(390 + 16, 300)), true);
  assert.equal(beside(at(-374 + 16, 300)), true);
});

test('a figure half way in, while the parts slide, does not wait', () => {
  assert.equal(beside(at(200, 300)), false);
});

test('a figure not drawn is left to the other rules', () => {
  assert.equal(beside(at(0, 0)), false);
});
