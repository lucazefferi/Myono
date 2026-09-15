import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
const require = createRequire(import.meta.url);
const { validateResult, withTimeout } = require('../../src/main/resources/static/js/health-sync.js');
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
