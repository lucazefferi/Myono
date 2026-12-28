import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import { readFileSync } from 'node:fs';
const require = createRequire(import.meta.url);
const cutout = require('../../src/main/resources/static/js/person-cutout.js');

// Who stands in the athlete's photograph, cut out on the phone (28/12): person-cutout.js and its network.

const file = readFileSync(new URL('../../src/main/resources/static/js/person-network.bin', import.meta.url));
const net = cutout.read(file.buffer.slice(file.byteOffset, file.byteOffset + file.length));

test('sixteen bits are read as the number they are', () => {
  assert.equal(cutout.half(0x3c00), 1);
  assert.equal(cutout.half(0xc000), -2);
  assert.equal(cutout.half(0x3555).toFixed(4), '0.3333');
  assert.equal(cutout.half(0x0001), Math.pow(2, -24));
});

test('every step of the network is one the script knows, and it answers with a share for each point', () => {
  const answer = cutout.run(net, new Float32Array(cutout.SIDE * cutout.SIDE * 3).fill(0.5));
  assert.equal(answer.length, cutout.SIDE * cutout.SIDE);
  assert.ok(answer.every((sure) => sure >= 0 && sure <= 1));
});

test('in a picture of one colour there is nobody', () => {
  assert.equal(cutout.cutout(net, new Uint8ClampedArray(120 * 90 * 4).fill(128), 120, 90), null);
});

test('the mean around a point counts only what is inside the picture', () => {
  const flat = cutout.blurred(new Float32Array(12).fill(7), 3, 4, 2);
  assert.ok(flat.every((value) => Math.abs(value - 7) < 1e-5));
  assert.deepEqual([...cutout.blurred(Float32Array.from([0, 3, 6]), 1, 3, 1)], [1.5, 3, 4.5]);
});

test('a few points are nobody; who is there is found with some air, inside the picture', () => {
  const mask = new Float32Array(100 * 100);
  mask[5050] = 1;
  assert.equal(cutout.whereabouts(mask, 100, 100), null);
  for (let y = 40; y < 100; y++) mask.fill(1, y * 100 + 30, y * 100 + 60);
  assert.deepEqual(cutout.whereabouts(mask, 100, 100), { left: 22, top: 32, right: 68, bottom: 100 });
});
