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

test('the year of the title stands on a line of its own, in both languages', () => {
  assert.deepEqual(recap.titleOf('Il tuo 2026'), { words: 'Il tuo', year: '2026' });
  assert.deepEqual(recap.titleOf(' Your 2027 '), { words: 'Your', year: '2027' });
  assert.deepEqual(recap.titleOf('Il tuo anno'), { words: 'Il tuo anno', year: '' });
});

test('one to four figures fill their area: every row reaches both margins', () => {
  const left = recap.MARGIN;
  const right = recap.W - recap.MARGIN;
  for (const count of [1, 2, 3, 4]) {
    const tiles = recap.tilesFor(count);
    assert.equal(tiles.length, count);
    const rows = Map.groupBy(tiles, (tile) => tile.y);
    for (const row of rows.values()) {
      assert.equal(row[0].x, left, `${count} figures: the row starts on the margin`);
      const last = row[row.length - 1];
      assert.equal(last.x + last.w, right, `${count} figures: the row ends on the margin`);
    }
  }
});

test('no tile lies over another, and nothing is drawn without figures', () => {
  assert.deepEqual(recap.tilesFor(0), []);
  for (const count of [2, 3, 4]) {
    const tiles = recap.tilesFor(count);
    tiles.forEach((a, i) => tiles.slice(i + 1).forEach((b) => {
      const apart = a.x + a.w < b.x || b.x + b.w < a.x || a.y + a.h < b.y || b.y + b.h < a.y;
      assert.ok(apart, `${count} figures: two tiles overlap`);
    }));
  }
});

test('from the left edge a finger goes to the story before, and does not leave the page as well', () => {
  const back = readFileSync(new URL('../../src/main/resources/static/js/indietro.js', import.meta.url), 'utf8');
  const edge = back.slice(back.indexOf('dito.clientX > BORDO_INDIETRO'));
  assert.match(edge.slice(0, edge.indexOf('versoDove()')), /querySelector\('\[data-home-tabs\], \[data-yr\]'\)\) return;/);
});
