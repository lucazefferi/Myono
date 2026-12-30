// 30/12, Davide: the dial of «Energia istantanea» climbs from the bottom of the red to its value, red, yellow and green as it
// passes them. The style sheet cannot know when: app.js writes it from the value.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const source = readFileSync(new URL('../../src/main/resources/static/js/app.js', import.meta.url), 'utf8');
const start = source.indexOf('var DIAL_STARTS');
assert.ok(start > 0, 'app.js has paintDials()');
let depth = 0, end = source.indexOf('{', source.indexOf('function paintDials', start));
for (let i = end; i < source.length; i++) {
  if (source[i] === '{') depth++;
  if (source[i] === '}' && --depth === 0) { end = i + 1; break; }
}
const paintDials = new Function('document', source.slice(start, end) + '\nreturn paintDials;')({});

const element = (name, value) => {
  const style = {};
  return { style: { setProperty: (key, to) => { style[key] = to; }, said: style }, getAttribute: () => String(value) };
};
// The share of the climb a time stands for, whatever var() or calc() it is written in.
const share = said => Function('return ' + said.replaceAll('var(--dial-for)', '1').replaceAll('calc', ''))();
const paint = value => {
  const card = element('data-dial', value), ticks = [-120, -60, 0].filter(at => at <= value).map(at => element('data-at', at));
  card.querySelectorAll = () => ticks;
  paintDials({ querySelectorAll: () => [card] });
  return { card: card.style.said, ticks: ticks.map(tick => tick.style.said['--dial-at']).filter(Boolean).map(share) };
};

test('it starts at the bottom of the red, wherever it stops', () => {
  assert.equal(paint(60).card['--dial-from'], '-180deg');
  assert.equal(paint(-90).card['--dial-from'], '-30deg');
});

test('green: red, then yellow, then its own colour before it stops', () => {
  const { card, ticks } = paint(60);
  const red = share(card['--dial-red']), yellow = share(card['--dial-yellow']);
  assert.ok(red > 0 && yellow > 0 && red + yellow < 1, `${red} ${yellow}`);
  assert.equal(ticks[0], 0);
  assert.ok(Math.abs(ticks[1] - red) < .001 && Math.abs(ticks[2] - red - yellow) < .001, 'a colour changes at its tick');
});

test('yellow leaves the red and never turns green; red stays red', () => {
  const yellow = paint(-30).card;
  assert.ok(share(yellow['--dial-red']) < 1 && Math.abs(share(yellow['--dial-red']) + share(yellow['--dial-yellow']) - 1) < .001);
  assert.equal(share(paint(-90).card['--dial-red']), 1);
});

test('at the bottom of the scale nothing moves', () => {
  assert.deepEqual(paint(-120).card, {});
});
