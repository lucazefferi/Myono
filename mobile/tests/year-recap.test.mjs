import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { readFileSync } from 'node:fs';
const require = createRequire(import.meta.url);
const recap = require('../../src/main/resources/static/js/year-recap.js');

// «Il tuo 2026» (27/12): the pure rules of year-recap.js, the swipe between the stories and the shape of the picture.

test('a finger going left asks for the next story, going right for the one before', () => {
  assert.equal(recap.swipe(-120, 10), 1);
  assert.equal(recap.swipe(120, -10), -1);
});

test('a tap, a short move and a finger going down are not a swipe', () => {
  assert.equal(recap.swipe(0, 0), 0);
  assert.equal(recap.swipe(-47, 0), 0);
  assert.equal(recap.swipe(-60, 200), 0);
  assert.equal(recap.swipe(100, 90), 0);
});

test('a story fills the width of the picture, its body ends on the last free line', () => {
  const place = recap.placeFor(342, 400, 0);
  assert.equal(place.x, recap.MARGIN);
  assert.ok(Math.abs(place.scale * 342 - (recap.W - 2 * recap.MARGIN)) < 0.001);
  assert.ok(Math.abs(place.body + 400 * place.scale - recap.BOTTOM) < 0.001);
});

test('a tall story gets smaller instead of climbing over the logo, and what stands on top never meets the body', () => {
  for (const [body, top] of [[900, 0], [314, 152], [500, 200]]) {
    const place = recap.placeFor(312, body, top);
    assert.ok(place.top > recap.TOP);
    assert.ok(place.body >= place.top + top * place.scale - 0.001, `${body} and ${top}: they overlap`);
  }
});

// 28/12, Luca, with three posts cut above and below: «formato verticale leggibile anche nei post».
test('a post keeps the middle of the picture, four by five at the least: the logo and the last line are in it', () => {
  const cut = (recap.H - recap.W * 5 / 4) / 2;
  assert.ok(recap.TOP >= cut + 24, `the logo starts at ${recap.TOP}`);
  assert.ok(recap.BOTTOM <= recap.H - cut - 24, `the last line ends at ${recap.BOTTOM}`);
});

test("the athlete's photograph covers the picture from where it starts, whatever its shape and wherever the fingers take it", () => {
  for (const start of [0, 400]) {
    for (const [w, h] of [[1440, 1920], [1920, 1080], [1080, 1920], [900, 900], [600, 1900]]) {
      for (const pose of [null, { s: 1, x: 5000, y: 5000 }, { s: 3, x: -9000, y: -9000 }, { s: 0.1, x: 0, y: 0 }, { s: 99, x: 0, y: 0 }]) {
        const box = recap.photoBox(w, h, pose, start);
        const where = `${w}x${h} from ${start}`;
        assert.ok(box.x <= 0.001 && box.x + box.w >= recap.W - 0.001, `${where}: a side is bare`);
        assert.ok(box.y <= start + 0.001 && box.y + box.h >= recap.H - 0.001, `${where}: the foot is bare`);
        assert.ok(Math.abs(box.w / box.h - w / h) < 0.001, `${where}: it is stretched`);
        assert.ok(box.s >= 1 && box.s <= 4);
      }
    }
  }
});

test('two fingers keep what is between them, and do not go past the largest', () => {
  const from = { s: 1, x: -100, y: 0 };
  const now = recap.posed(from, { x: 500, y: 800, apart: 100 }, { x: 520, y: 760, apart: 200 });
  assert.equal(now.s, 2);
  assert.equal(now.x + (500 + 100) * 2, 520);
  assert.equal(now.y + 800 * 2, 760);
  assert.equal(recap.posed(from, { x: 0, y: 0, apart: 10 }, { x: 0, y: 0, apart: 900 }).s, 4);
});

test('one finger moves the photograph and leaves it as large as it is', () => {
  const now = recap.posed({ s: 1.5, x: -100, y: 40 }, { x: 500, y: 800, apart: 1 }, { x: 460, y: 830, apart: 1 });
  assert.deepEqual(now, { s: 1.5, x: -140, y: 70 });
});

test('who is cut out stands with the head over the figures, in the middle, and reaches the foot', () => {
  for (const [w, h] of [[1440, 1920], [1920, 1080], [1080, 1920]]) {
    for (const who of [{ top: 0.05, middle: 0.5 }, { top: 0.3, middle: 0.3 }, { top: 0.5, middle: 0.6 }]) {
      const box = recap.photoBox(w, h, recap.standing(w, h, who, 400), 400);
      const head = box.y + who.top * box.h;
      assert.ok(head > 400 && head < 640, `${w}x${h}, ${who.top}: the head is at ${head}`);
      assert.ok(box.y + box.h >= recap.H - 0.001);
    }
  }
});

test('the head is the first line with enough of a person, and its middle is not the one of the arms', () => {
  const mask = new Uint8ClampedArray(100 * 200);
  mask[3 * 100 + 90] = 255;
  for (let y = 40; y < 80; y++) mask.fill(255, y * 100 + 20, y * 100 + 40);
  for (let y = 80; y < 200; y++) mask.fill(255, y * 100, y * 100 + 100);
  assert.deepEqual(recap.headOf(mask, 100, 200), { top: 0.2, middle: 0.3 });
  assert.equal(recap.headOf(new Uint8ClampedArray(100), 10, 10), null);
});

test('a photograph full of light gets as dark as ours, and a dark one is not made darker', () => {
  const counts = (from, to) => Array.from({ length: 256 }, (_, grey) => (grey >= from && grey <= to ? 10 : 0));
  const snow = counts(0, 255).map((n, grey) => (grey > 200 ? 200 : n));
  const tone = recap.toneOf(snow);
  assert.ok(tone[225] < 135, `the sky stays at ${tone[225]}`);
  assert.ok(Math.max(...tone) <= 219);
  tone.forEach((value, grey) => assert.ok(grey === 0 || value >= tone[grey - 1], 'the greys change places'));
  assert.ok(recap.toneOf(counts(0, 80))[40] >= 40);
  assert.ok(recap.toneOf(counts(128, 128)).every(Number.isFinite), 'one colour alone');
});

test('a colour mixed by the browser is written as every canvas reads it', () => {
  assert.equal(recap.plain('color(srgb 1 0 0.5 / 0.25)'), 'rgba(255, 0, 128, 0.25)');
  assert.equal(recap.plain('color(srgb 0.2 0.4 1)'), 'rgba(51, 102, 255, 1)');
  assert.equal(recap.plain('rgb(15, 29, 56)'), 'rgb(15, 29, 56)');
  assert.equal(recap.through('rgb(15, 29, 56)', 0.5), 'rgba(15, 29, 56, 0.5)');
  assert.equal(recap.through('color(srgb 0 0 0)', 0), 'rgba(0, 0, 0, 0)');
});

test('from the left edge a finger goes to the story before, and does not leave the page as well', () => {
  const back = readFileSync(new URL('../../src/main/resources/static/js/indietro.js', import.meta.url), 'utf8');
  const edge = back.slice(back.indexOf('dito.clientX > BORDO_INDIETRO'));
  assert.match(edge.slice(0, edge.indexOf('versoDove()')), /querySelector\('\[data-home-tabs\], \[data-yr\]'\)\) return;/);
});
