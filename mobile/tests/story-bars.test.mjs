// 19/12, Luca: the muscle bars of the story's spec card end at the highest share rounded up to the next five, not at 100%.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const source = readFileSync(new URL('../../src/main/resources/static/js/story.js', import.meta.url), 'utf8');
const start = source.indexOf('function barScaleTop(most)');
assert.ok(start > 0, 'story.js has barScaleTop()');
let depth = 0, end = source.indexOf('{', start);
for (let i = end; i < source.length; i++) {
  if (source[i] === '{') depth++;
  if (source[i] === '}' && --depth === 0) { end = i + 1; break; }
}
const barScaleTop = new Function(source.slice(start, end) + '\nreturn barScaleTop;')();

test('the scale ends at the highest share rounded up to the next five', () => {
  assert.equal(barScaleTop(24), 25);
  assert.equal(barScaleTop(38), 40);
  assert.equal(barScaleTop(25), 25);
  assert.equal(barScaleTop(61), 65);
});

test('a share of nothing still has a scale', () => {
  assert.equal(barScaleTop(0), 5);
  assert.equal(barScaleTop(2), 5);
});

test('the bars are drawn against that scale, not against 100', () => {
  assert.match(source, /m\.percent \/ scaleTop/);
  assert.doesNotMatch(source, /m\.percent \/ 100/);
});
