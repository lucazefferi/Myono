import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { readFileSync } from 'node:fs';
const require = createRequire(import.meta.url);
const recap = require('../../src/main/resources/static/js/year-recap.js');

// «Il tuo 2026» (27/12): the pure rules of year-recap.js, the swipe between the stories and the shape of the picture.

test('a finger going left asks for the next story, going right for the one before', () => {
  assert.equal(recap.swipe(-120, 10), 1);
  assert.equal(recap.swipe(120, -10), -1);
});

test('a tap, a short move and a finger going down are not a swipe', () => {
  assert.equal(recap.swipe(0, 0), 0);
  assert.equal(recap.swipe(-47, 0), 0);
  assert.equal(recap.swipe(-60, 200), 0);
  assert.equal(recap.swipe(100, 90), 0);
});

test('a story fills the width of the picture, its body ends on the last free line', () => {
  const place = recap.placeFor(342, 400, 0);
  assert.equal(place.x, recap.MARGIN);
  assert.ok(Math.abs(place.scale * 342 - (recap.W - 2 * recap.MARGIN)) < 0.001);
  assert.ok(Math.abs(place.body + 400 * place.scale - recap.BOTTOM) < 0.001);
});

test('a tall story gets smaller instead of climbing over the logo, and what stands on top never meets the body', () => {
  for (const [body, top] of [[900, 0], [314, 152], [500, 200]]) {
    const place = recap.placeFor(312, body, top);
    assert.ok(place.top > recap.TOP);
    assert.ok(place.body >= place.top + top * place.scale - 0.001, `${body} and ${top}: they overlap`);
  }
});

test('a colour mixed by the browser is written as every canvas reads it', () => {
  assert.equal(recap.plain('color(srgb 1 0 0.5 / 0.25)'), 'rgba(255, 0, 128, 0.25)');
  assert.equal(recap.plain('color(srgb 0.2 0.4 1)'), 'rgba(51, 102, 255, 1)');
  assert.equal(recap.plain('rgb(15, 29, 56)'), 'rgb(15, 29, 56)');
  assert.equal(recap.through('rgb(15, 29, 56)', 0.5), 'rgba(15, 29, 56, 0.5)');
  assert.equal(recap.through('color(srgb 0 0 0)', 0), 'rgba(0, 0, 0, 0)');
});

test('from the left edge a finger goes to the story before, and does not leave the page as well', () => {
  const back = readFileSync(new URL('../../src/main/resources/static/js/indietro.js', import.meta.url), 'utf8');
  const edge = back.slice(back.indexOf('dito.clientX > BORDO_INDIETRO'));
  assert.match(edge.slice(0, edge.indexOf('versoDove()')), /querySelector\('\[data-home-tabs\], \[data-yr\]'\)\) return;/);
});
