import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
const require = createRequire(import.meta.url);
const tabs = require('../../src/main/resources/static/js/home-tabs.js');

// The tabs of the home as a carousel (Luca, 14/12: «scorrere come un carosello [...] tocco anche non da bordo schermo»):
// the pure rules of home-tabs.js.

const WIDTH = 358;

test('a movement is nothing until it passes the slop, then sideways only when clearly sideways', () => {
  assert.equal(tabs.intentOf(tabs.SLOP - 1, 3), null);
  assert.equal(tabs.intentOf(-40, 10), 'x');
  assert.equal(tabs.intentOf(30, 28), 'y', 'a diagonal is a scroll: the page keeps it');
  assert.equal(tabs.intentOf(2, 40), 'y');
});

test('the cards settle on the next past a quarter of the width, or on a flick, and never past the ends', () => {
  assert.equal(tabs.settleTo(0, 5, -WIDTH * tabs.SHARE - 1, WIDTH, 0), 1);
  assert.equal(tabs.settleTo(1, 5, WIDTH * tabs.SHARE + 1, WIDTH, 0), 0);
  assert.equal(tabs.settleTo(2, 5, -30, WIDTH, 0), 2, 'short and slow: back where it was');
  assert.equal(tabs.settleTo(2, 5, -30, WIDTH, -tabs.FLICK - 0.1), 3, 'short but quick');
  assert.equal(tabs.settleTo(2, 5, 30, WIDTH, -tabs.FLICK - 0.1), 2, 'a flick the other way of the drag does nothing');
  assert.equal(tabs.settleTo(0, 5, WIDTH, WIDTH, 1), 0);
  assert.equal(tabs.settleTo(4, 5, -WIDTH, WIDTH, -1), 4);
});

test('past the first and the last the cards follow a third of the finger', () => {
  assert.equal(tabs.resisted(90, 0, 5), 30);
  assert.equal(tabs.resisted(-90, 4, 5), -30);
  assert.equal(tabs.resisted(-90, 0, 5), -90);
  assert.equal(tabs.resisted(90, 2, 5), 90);
});

test('the address keeps the rest of the query and drops the anchor', () => {
  assert.equal(tabs.addressOf('https://myono.app/dashboard?vista=seguiti#sezione-oggi', 'feed'),
    '/dashboard?vista=seguiti&tab=feed');
  assert.equal(tabs.addressOf('https://myono.app/dashboard?tab=feed', 'oggi'), '/dashboard?tab=oggi');
});
