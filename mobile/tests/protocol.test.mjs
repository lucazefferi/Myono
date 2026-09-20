import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
const require = createRequire(import.meta.url);
const { validateResult, validateWorkoutResult, withTimeout } =
  require('../../src/main/resources/static/js/health-sync.js');
const windows = [{ date: '2026-09-14' }, { date: '2026-09-15' }];

test('missing HealthKit read access is not turned into a zero step count', () => {
  assert.deepEqual(validateResult({ version: 1, provider: 'HEALTHKIT', days: [] }, 'HEALTHKIT', windows), []);
});

test('accepts zero when the platform actually returned it, stripping unexpected fields', () => {
  assert.deepEqual(validateResult({ version: 1, provider: 'HEALTH_CONNECT',
    days: [{ date: '2026-09-14', steps: 0, userId: 'injected' }] }, 'HEALTH_CONNECT', windows),
  [{ date: '2026-09-14', steps: 0 }]);
});

test('rejects mismatched versions/providers, duplicate days, unrequested dates and invalid counts', () => {
  const good = { version: 1, provider: 'HEALTHKIT', days: [{ date: '2026-09-14', steps: 1234 }] };
  const bad = [null, { ...good, version: 2 }, { ...good, provider: 'HEALTH_CONNECT' },
    { ...good, days: [...good.days, ...good.days] },
    ...[-1, 200001, 1.5, '1234', null, NaN].map(steps => ({ ...good, days: [{ date: '2026-09-14', steps }] })),
    { ...good, days: [{ date: '2020-01-01', steps: 1234 }] }];
  for (const value of bad) assert.throws(() => validateResult(value, 'HEALTHKIT', windows));
});

test('a hung native bridge releases the UI through a bounded timeout', async () => {
  await assert.rejects(withTimeout(new Promise(() => {}), 10), /TIMEOUT/);
  assert.equal(await withTimeout(Promise.resolve('ok'), 100), 'ok');
});

const workoutWindow = { start: '2026-08-16T12:00:00Z', end: '2026-09-15T12:00:00Z' };
const workout = {
  externalId: 'e5c66a8d-3aa2-4e96-924f-065e6c21d741',
  title: 'Lunch run', originalAppId: 'com.example.watch',
  startTime: '2026-09-14T10:00:00Z', endTime: '2026-09-14T10:45:00Z',
  sportType: 'RUNNING', movingTimeSeconds: 2600, distanceMeters: 10000.5,
  averageHeartRate: 150, maxHeartRate: 178, averagePowerWatts: 275,
  maxPowerWatts: 510, averageCadenceSpm: 172.4, elevationGainMeters: 85.2,
  calories: 680, providerModifiedAt: '2026-09-14T11:00:00Z'
};

test('accepts a bounded workout summary and strips unrecognised native fields', () => {
  const input = { version: 1, provider: 'HEALTHKIT', workouts: [{ ...workout, route: [[1, 2]], userId: 'x' }] };
  assert.deepEqual(validateWorkoutResult(input, 'HEALTHKIT', workoutWindow), [workout]);
});

test('rejects unsafe, duplicate, contradictory and out-of-window workouts', () => {
  const good = { version: 1, provider: 'HEALTH_CONNECT', workouts: [workout] };
  const bad = [
    { ...good, version: 2 }, { ...good, provider: 'HEALTHKIT' },
    { ...good, workouts: [workout, workout] },
    { ...good, workouts: [{ ...workout, externalId: '../escape' }] },
    { ...good, workouts: [{ ...workout, startTime: '2020-01-01T00:00:00Z' }] },
    { ...good, workouts: [{ ...workout, movingTimeSeconds: 999999 }] },
    { ...good, workouts: [{ ...workout, averageHeartRate: 190, maxHeartRate: 180 }] },
    { ...good, workouts: [{ ...workout, distanceMeters: '10000.5' }] },
    { ...good, workouts: [{ ...workout, calories: 1.5 }] },
    { ...good, truncated: true },
    { ...good, workouts: [{ ...workout, providerModifiedAt: '2030-01-01T00:00:00Z' }] }
  ];
  for (const value of bad) assert.throws(() =>
    validateWorkoutResult(value, 'HEALTH_CONNECT', workoutWindow));
});
