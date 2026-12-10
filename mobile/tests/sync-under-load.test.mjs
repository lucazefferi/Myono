import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const sync = require('../../src/main/resources/static/js/health-sync.js');

// The sync under load (10/12): a crowd of phones opening at once, after a notification, all read in the same second.
test('the automatic read starts within a few seconds, never all at the same instant', () => {
  assert.equal(sync.autoDelayMs(0), 0);
  assert.ok(sync.autoDelayMs(0.5) > 0);
  assert.ok(sync.autoDelayMs(0.999) < sync.AUTO_SPREAD_MS);
  assert.ok(sync.AUTO_SPREAD_MS <= 8000, 'the read stays near the opening');
  assert.equal(sync.autoDelayMs(Number.NaN), 0);
  assert.equal(sync.autoDelayMs(7), sync.AUTO_SPREAD_MS);
});

test('a busy server is retried after the wait it asked for, spread, and never longer than half a minute', () => {
  assert.equal(sync.busyWaitMs('5', 0), 5000);
  assert.ok(sync.busyWaitMs('5', 0.99) > 5000 && sync.busyWaitMs('5', 0.99) < 5000 + sync.BUSY_SPREAD_MS);
  assert.equal(sync.busyWaitMs(null, 0), 5000);
  assert.equal(sync.busyWaitMs('abc', 0), 5000);
  assert.equal(sync.busyWaitMs('600', 0), 30000);
  assert.ok(sync.BUSY_TRIES >= 1 && sync.BUSY_TRIES <= 3);
});
