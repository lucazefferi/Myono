import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

/*
 * The number of the plan lights up over a box only when the value left the plan, and ten repetitions of «10-15» have not (29/12,
 * Davide). The same cases as PlannedRangeTest.java: the server asks the same question when it draws the card.
 */
const source = readFileSync(new URL('../../src/main/resources/static/js/app.js', import.meta.url), 'utf8');
const from = source.indexOf('  function uguali(scritto, piano) {');
const same = new Function(`${source.slice(from, source.indexOf('\n  }\n', from) + 4)}; return uguali;`)();

test('what is inside the range is the plan followed', () => {
  for (const [planned, done, holds] of [['10-15', '10', true], ['10-15', '15', true], ['10 - 15', '12', true],
    ['10-15', '10-15', true], ['10-15', '9', false], ['10-15', '16', false], ['8', '8', true], ['8', '10', false],
    ['10-15', '10+2', false], ['60', '60,0', true], ['62,5', '62.5', true], ['90-120', '120', true], ['90-120', '121', false]]) {
    assert.equal(same(done, planned), holds, `${done} of ${planned}`);
  }
});
