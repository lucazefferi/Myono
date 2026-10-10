import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
const require = createRequire(import.meta.url);
const run = require('../../src/main/resources/static/js/run.js');

/*
 * La corsa dal vivo (lotto 1 dei moduli in esecuzione, 10/10): le funzioni pure di run.js. La prima regola - la
 * posizione non lascia il telefono - e' provata qui sulle due uscite che ha: la copia nella memoria del browser e il
 * corpo del salvataggio.
 */

const VERONA = { lat: 45.4384, lon: 10.9916 };
/** Un punto a `meters` metri a nord di Verona, al tempo t, con la precisione data. */
function north(meters, t, accuracy = 5) {
  return { lat: VERONA.lat + meters / 111195, lon: VERONA.lon, accuracy, t };
}

test('the distance between two points is the great circle, to the metre', () => {
  assert.equal(Math.round(run.metersBetween(VERONA, north(1000, 0))), 1000);
  assert.equal(run.metersBetween(VERONA, VERONA), 0);
});

test('a fix worse than 50 metres is dropped, as OpenTracks and Apple do, in every sport', () => {
  const start = { anchor: north(0, 0), jumps: 0 };
  for (const sport of ['RUNNING', 'TRAIL', 'CYCLING']) {
    assert.equal(run.step(start, north(80, 10000, 60), run.RULES[sport]).add, 0, sport + ': 60 m is not a position');
    assert.equal(run.step(start, north(80, 10000, 45), run.RULES[sport]).add > 0, true,
      sport + ': 45 m in a city street is still a position');
  }
});

test('the first good fix anchors, and the jitter of standing still is not distance', () => {
  const first = run.step({ anchor: null, jumps: 0 }, north(0, 0), run.RULES.RUNNING);
  assert.equal(first.add, 0);
  assert.deepEqual(first.anchor, north(0, 0));
  const shaking = run.step({ anchor: first.anchor, jumps: 0 }, north(6, 3000), run.RULES.RUNNING);
  assert.equal(shaking.add, 0);
  assert.deepEqual(shaking.anchor, first.anchor, 'small steps add up from the same anchor');
  const moved = run.step({ anchor: first.anchor, jumps: 0 }, north(30, 9000), run.RULES.RUNNING);
  assert.equal(Math.round(moved.add), 30);
});

test('a jump faster than any athlete is dropped, and three in a row move the anchor', () => {
  let track = { anchor: north(0, 0), jumps: 0 };
  for (let i = 1; i <= 2; i++) {
    const next = run.step(track, north(5000, i * 1000), run.RULES.RUNNING);
    assert.equal(next.add, 0);
    assert.deepEqual(next.anchor, north(0, 0));
    track = { anchor: next.anchor, jumps: next.jumps };
  }
  const third = run.step(track, north(5000, 3000), run.RULES.RUNNING);
  assert.equal(third.add, 0);
  assert.deepEqual(third.anchor, north(5000, 3000), 'the anchor was the wrong one');
});

test('after a gap the stretch counts as a straight line when it is possible, and says how long it was', () => {
  const track = { anchor: north(0, 0), jumps: 0 };
  const plausible = run.step(track, north(600, 180000), run.RULES.RUNNING);
  assert.equal(Math.round(plausible.add), 600);
  assert.equal(plausible.gapMs, 180000);
  const impossible = run.step(track, north(20000, 120000), run.RULES.RUNNING);
  assert.equal(impossible.add, 0);
  assert.deepEqual(impossible.anchor, north(20000, 120000));
});

test('the clock counts moving time from instants, never from ticks', () => {
  const paused = { phase: 'paused', movingMs: 120000, segmentStart: null };
  assert.equal(run.movingMs(paused, 999999999), 120000);
  const running = { phase: 'running', movingMs: 120000, segmentStart: 1000 };
  assert.equal(run.movingMs(running, 61000), 180000);
  assert.equal(run.clockLabel(180000), '03:00');
  assert.equal(run.clockLabel(3725000), '1:02:05');
});

test('a pace is minutes and seconds per kilometre, and there is none without distance', () => {
  assert.equal(run.paceLabel(1000, 301000), '5:01');
  assert.equal(run.paceLabel(10, 60000), null);
  assert.equal(run.paceLabel(100, 400000), null, 'past an hour a kilometre is not a pace');
  assert.equal(Math.round(run.kmPerHour(10000, 1500000) * 10) / 10, 24);
});

test('the ring fills towards the target, or every kilometre', () => {
  assert.equal(run.ringShare({ targetM: 8000, targetS: 0, meters: 4000, movingMs: 0, phase: 'paused' }, 0), 0.5);
  assert.equal(run.ringShare({ targetM: 0, targetS: 600, meters: 0, movingMs: 300000, phase: 'paused' }, 0), 0.5);
  assert.equal(run.ringShare({ targetM: 0, targetS: 0, meters: 2250, movingMs: 0, phase: 'paused' }, 0), 0.25);
  assert.equal(run.targetReached({ targetM: 8000, targetS: 0, meters: 8010, movingMs: 0, phase: 'paused' }, 0), true);
});

test('the copy on the phone holds numbers only: a position put on the run never reaches it', () => {
  const draft = run.draftOf({ v: 1, owner: 'o', key: 'k', sport: 'RUNNING', phase: 'running', startedAt: 1,
    meters: 10, lat: 45.4, lon: 10.9, anchor: VERONA, coords: { latitude: 1 } });
  assert.deepEqual(Object.keys(draft).filter(key => !run.DRAFT_KEYS.includes(key)), []);
  assert.equal(JSON.stringify(draft).includes('45.4'), false);
});

test('a copy of another athlete, an old one or a broken one is forgotten, not resumed', () => {
  const now = 10 * 3600 * 1000;
  const good = JSON.stringify({ v: 1, owner: 'mine', key: 'k', sport: 'RUNNING', phase: 'paused', startedAt: now - 1000,
    movingMs: 500, pauses: 1, meters: 10, lastSeen: now - 900 });
  assert.equal(run.readDraft(good, 'mine', now).forget, false);
  assert.equal(run.readDraft(good, 'mine', now).draft.meters, 10);
  assert.equal(run.readDraft(good, 'someone-else', now).forget, true);
  assert.equal(run.readDraft(good, 'mine', now + run.DRAFT_LIFE_MS).forget, true);
  assert.equal(run.readDraft('{not json', 'mine', now).forget, true);
  assert.equal(run.readDraft(JSON.stringify({ v: 1, owner: 'mine', sport: 'SWIMMING' }), 'mine', now).forget, true);
});

test('a run left "running" and not seen for minutes resumes paused at the last moment it was seen', () => {
  const draft = { v: 1, owner: 'o', key: 'k', sport: 'RUNNING', phase: 'running', startedAt: 0, movingMs: 0,
    segmentStart: 0, pauses: 0, meters: 3000, lastSeen: 1800000 };
  const later = run.resume(draft, 1800000 + 2 * 3600000);
  assert.equal(later.phase, 'paused');
  assert.equal(later.movingMs, 1800000, 'thirty minutes, not two and a half hours');
  assert.equal(later.resumedAt, 1800000);
  assert.equal(later.pauses, 1);
  const reloaded = run.resume(draft, 1800000 + 5000);
  assert.equal(reloaded.phase, 'running', 'a page reloaded a few seconds later carries on');
});

test('STOP ends the run at the moment of the pause, also for a run resumed the next day', () => {
  const draft = { v: 1, owner: 'o', key: 'k', sport: 'RUNNING', phase: 'running', startedAt: 0, movingMs: 0,
    segmentStart: 0, pauses: 0, meters: 3000, lastSeen: 1800000 };
  const nextDay = run.resume(draft, 1800000 + 20 * 3600000);
  assert.equal(nextDay.pausedAt, 1800000);
  assert.equal(run.endOf(nextDay, 1800000 + 20 * 3600000), 1800000, 'thirty minutes, not twenty hours and a half');
  assert.equal(run.endOf({ phase: 'paused', pausedAt: 600000 }, 660000), 600000);
  assert.equal(run.endOf({ phase: 'paused', pausedAt: null }, 660000), 660000);
  assert.equal(run.DRAFT_KEYS.includes('pausedAt'), true, 'the pause survives a reload');
});

test('a page reloaded is not another tab, and a paused tab is still a live one', () => {
  const now = 5000000;
  const left = { tab: null, phase: 'running', lastSeen: now - 1000 };
  assert.equal(run.anotherTabHasIt(left, 'new-tab', now), false, 'the page that left wrote no tab');
  const paused = { tab: 'first', phase: 'paused', lastSeen: now - 3000 };
  assert.equal(run.anotherTabHasIt(paused, 'second', now), true);
  assert.equal(run.anotherTabHasIt(paused, 'first', now), false);
  assert.equal(run.anotherTabHasIt({ ...paused, lastSeen: now - run.OTHER_TAB_FRESH_MS }, 'second', now), false);
  assert.equal(run.anotherTabHasIt(null, 'second', now), false);
});

test('a tab that finds the copy written by another tab after its own last write gives it up', () => {
  const mine = { tab: 'first', lastSeen: 1000 };
  assert.equal(run.takenOver({ tab: 'second', lastSeen: 2000 }, mine), true);
  assert.equal(run.takenOver({ tab: 'second', lastSeen: 1000 }, mine), false, 'the copy it resumed from');
  assert.equal(run.takenOver({ tab: 'first', lastSeen: 2000 }, mine), false);
  assert.equal(run.takenOver({ tab: null, lastSeen: 2000 }, mine), false);
  assert.equal(run.takenOver(null, mine), false);
});

test('the ring says how much of the target is done, from the run and not from the page', () => {
  const towards8 = { targetM: 8000, targetS: 0, meters: 6428, movingMs: 0, phase: 'paused' };
  assert.equal(run.targetText(towards8, 'it'), '8 km');
  assert.equal(run.doneText(towards8, 0, 'it'), '6,42');
  assert.equal(run.targetText({ ...towards8, targetM: 8500 }, 'it'), '8,5 km');
  const towards45 = { targetM: 0, targetS: 2700, meters: 0, movingMs: 1950000, phase: 'paused' };
  assert.equal(run.targetText(towards45, 'it'), '45 min');
  assert.equal(run.doneText(towards45, 0, 'it'), '32');
  assert.equal(run.targetText({ targetM: 0, targetS: 0 }, 'it'), null);
  assert.equal(run.doneText({ targetM: 0, targetS: 0, meters: 10 }, 0, 'it'), null);
});

test('the save carries the server\'s keys only, whole numbers, and no distance without GPS', () => {
  const finished = { key: 'k', sport: 'TRAIL', startedAt: 1000.4, stoppedAt: 3601000.6, movingMs: 3000400,
    pauses: 2, meters: 8021.6, owner: 'impronta', lat: 45, anchor: VERONA };
  const body = run.saveBody(finished, 3605000, false);
  assert.deepEqual(Object.keys(body), run.SAVE_KEYS);
  assert.deepEqual(body, { key: 'k', sport: 'TRAIL', startedAt: 1000, stoppedAt: 3601001, movingSeconds: 3000,
    distanceMeters: 8022, pauses: 2, sentAt: 3605000, owner: 'impronta' });
  assert.equal(run.saveBody({ ...finished, movingMs: 3000900 }, 0, false).movingSeconds, 3000,
    'the server truncates the duration: rounded up, the moving time could pass it');
  assert.equal(run.saveBody({ ...finished, meters: 0 }, 0, false).distanceMeters, null);
  assert.equal(run.saveBody(finished, 0, true).distanceMeters, null);
});

test('only a session of ours counts as saved', () => {
  assert.equal(run.savedRedirect({ redirect: '/sessions/0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b' }),
    '/sessions/0190a1b2-c3d4-7e5f-8a9b-0c1d2e3f4a5b');
  assert.equal(run.savedRedirect({ redirect: 'https://elsewhere.example/sessions/x' }), null);
  assert.equal(run.savedRedirect({ redirect: '/login' }), null);
  assert.equal(run.savedRedirect(null), null);
});
