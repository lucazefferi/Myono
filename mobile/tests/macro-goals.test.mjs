// 01/01, the redrawn sheet of the food targets: the dial, the shares and the empty boxes follow what is typed. The split of the
// calories is the server's rule (NutritionTargets.forAthlete), and NutritionTargetsTest reads the same cases.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { readFileSync } from 'node:fs';

const { goals, stepped } = createRequire(import.meta.url)('../../src/main/resources/static/js/macro-goals.js');
const { estimate, cases } = JSON.parse(readFileSync(new URL('./fixtures/macro-goals.json', import.meta.url), 'utf8'));
const typed = ([kcal, protein, carbs, fat]) => ({ kcal, protein, carbs, fat });

test('what stands in the boxes is what the server will save', () => {
  assert.ok(cases.length > 8);
  for (const { own, now } of cases) {
    const said = goals(typed(own), estimate);
    assert.deepEqual([said.kcal, said.protein, said.carbs, said.fat], now, `typed ${JSON.stringify(own)}`);
  }
});

test('without a weight nothing is invented', () => {
  const none = { kcal: null, protein: null, carbs: null, fat: null, floorCarbs: 0, floorFat: 0 };
  assert.deepEqual(goals(typed([2500, null, null, null]), none), { protein: null, carbs: null, fat: null, macros: null, kcal: 2500 });
  assert.equal(goals(typed([null, 100, 200, 50]), none).kcal, 1650);
});

test('− and + go to the next round figure, and stop at the ends', () => {
  assert.equal(stepped(112, 5, 0, 500), 115);
  assert.equal(stepped(112, -5, 0, 500), 110);
  assert.equal(stepped(115, 5, 0, 500), 120);
  assert.equal(stepped(2060, -50, 800, 8000), 2050);
  assert.equal(stepped(2, -5, 0, 500), 0);
  assert.equal(stepped(800, -50, 800, 8000), 800);
  assert.equal(stepped(8000, 50, 800, 8000), 8000);
});
