import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
const require = createRequire(import.meta.url);
const tabs = require('../../src/main/resources/static/js/home-tabs.js');

// The tabs of the home (Luca, 14/12: «metti scorrimento a dx e sx di bordo schermo che fa scorrere le schede come
// carosello»): the pure rules of home-tabs.js.

const ORDER = ['oggi', 'feed', 'piano', 'allenamenti', 'alimentazione'];

test('a swipe to the left goes forward, to the right back, and stops at the ends', () => {
  assert.equal(tabs.nextTab(ORDER, 'oggi', -80), 'feed');
  assert.equal(tabs.nextTab(ORDER, 'feed', 80), 'oggi');
  assert.equal(tabs.nextTab(ORDER, 'oggi', 80), null);
  assert.equal(tabs.nextTab(ORDER, 'alimentazione', -80), null);
  assert.equal(tabs.nextTab(ORDER, 'nessuna', -80), null);
});

test('only a sideways swipe that starts on an edge and travels far enough changes tab', () => {
  const width = 390;
  assert.equal(tabs.isSwipe(10, width, 90, 10), true, 'from the left edge, to the right');
  assert.equal(tabs.isSwipe(380, width, -90, 10), true, 'from the right edge, to the left');
  assert.equal(tabs.isSwipe(200, width, 120, 0), false, 'from the middle: the page and the carousels keep it');
  assert.equal(tabs.isSwipe(10, width, -90, 0), false, 'from the left edge, but towards it');
  assert.equal(tabs.isSwipe(10, width, tabs.TRAVEL - 1, 0), false, 'too short');
  assert.equal(tabs.isSwipe(10, width, 90, 80), false, 'more up than sideways: a scroll');
});

test('the address keeps the rest of the query and drops the anchor', () => {
  assert.equal(tabs.addressOf('https://myono.app/dashboard?vista=seguiti#sezione-oggi', 'feed'),
    '/dashboard?vista=seguiti&tab=feed');
  assert.equal(tabs.addressOf('https://myono.app/dashboard?tab=feed', 'oggi'), '/dashboard?tab=oggi');
});
