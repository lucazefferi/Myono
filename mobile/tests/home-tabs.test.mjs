import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
const require = createRequire(import.meta.url);
const tabs = require('../../src/main/resources/static/js/home-tabs.js');

// The tabs of the home as a carousel the browser scrolls (Davide, 14/12 night: «Quello della settimana va bene fallo
// identico»): the pure rules of home-tabs.js, which only follows where the track rests.

const STEP = 374;

test('the slide in view is the nearest to the scroll position, never past the ends', () => {
  assert.equal(tabs.nearest(0, STEP, 5), 0);
  assert.equal(tabs.nearest(STEP * 0.49, STEP, 5), 0);
  assert.equal(tabs.nearest(STEP * 0.51, STEP, 5), 1);
  assert.equal(tabs.nearest(STEP * 7, STEP, 5), 4);
  assert.equal(tabs.nearest(-30, STEP, 5), 0);
  assert.equal(tabs.nearest(120, 0, 5), 0, 'a track not laid out yet is on the first');
});

test('the track rests on a slide only within a hair of it', () => {
  assert.equal(tabs.resting(STEP * 2, STEP), true);
  assert.equal(tabs.resting(STEP * 2 + 3, STEP), true);
  assert.equal(tabs.resting(STEP * 2 + 40, STEP), false);
});

test('while it slides, the two slides in view', () => {
  assert.deepEqual(tabs.between(STEP * 1.3, STEP, 5), [1, 2]);
  assert.deepEqual(tabs.between(STEP * 4, STEP, 5), [4, 4]);
  assert.deepEqual(tabs.between(0, STEP, 5), [0, 1]);
});

test('the address keeps the rest of the query and drops the anchor', () => {
  assert.equal(tabs.addressOf('https://myono.app/dashboard?vista=seguiti#sezione-oggi', 'feed'),
    '/dashboard?vista=seguiti&tab=feed');
  assert.equal(tabs.addressOf('https://myono.app/dashboard?tab=feed', 'oggi'), '/dashboard?tab=oggi');
});

test('the home icon of the bar points at the home it is on, a link with a query does not', () => {
  assert.equal(tabs.pointsHere('/dashboard', 'https://myono.app/dashboard?tab=alimentazione'), true);
  assert.equal(tabs.pointsHere('https://myono.app/dashboard', 'https://myono.app/dashboard'), true);
  assert.equal(tabs.pointsHere('/planned', 'https://myono.app/dashboard?tab=feed'), false);
  assert.equal(tabs.pointsHere('/dashboard?pasto', 'https://myono.app/dashboard'), false);
});
