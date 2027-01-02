// 30/12, the cockpit of «Cosa ho considerato»: a line from each instrument to the place of the body it speaks of. How far away it
// is depends on the phone, so app.js measures it; the images of the drawing are asked for at the opening, not by every home.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const source = readFileSync(new URL('../../src/main/resources/static/js/app.js', import.meta.url), 'utf8');
const from = source.indexOf('(function () {', source.indexOf('The body in the condition sheet'));
const script = source.slice(from, source.indexOf('})();', from) + 5);
const box = (left, top, width, height) => ({ getBoundingClientRect: () => ({ left, top, width, height, right: left + width }) });
const element = (name, attributes) => ({ name, attributes, getAttribute: key => attributes[key] ?? null,
  setAttribute: (key, to) => { attributes[key] = String(to); }, removeAttribute: key => { delete attributes[key]; } });

function page(width, pains = '700,600') {
  let drawn = [], seen;
  const image = element('image', { 'data-href': '/img/corpo/x.png' });
  const links = { ...box(10, 100, width, 400), replaceChildren: (...made) => { drawn = made; } };
  const body = { ...box(150, 120, 100, 300), querySelectorAll: () => 'data-href' in image.attributes ? [image] : [] };
  const tile = (dial, aims) => ({ ...element('li', { 'data-aims': aims }),
    querySelector: what => what === '.condition-dial' ? dial : {} });
  const stage = { offsetWidth: width, querySelector: what => what === '.condition-links' ? links : body,
    querySelectorAll: () => [tile(box(20, 120, 52, 52), '500,50'), tile(box(300, 300, 52, 52), pains)] };
  const document = { createElementNS: (space, name) => element(name, {}), querySelectorAll: () => [stage], body: { addEventListener() {} } };
  const window = { getComputedStyle: () => ({ color: 'red' }), myonoPagina: { quando() {} },
    ResizeObserver: class { constructor(then) { seen = then; } observe() {} disconnect() {} } };
  new Function('window', 'document', script)(window, document);
  seen([{ target: stage }]);
  return { drawn, image: image.attributes };
}

test('a line leaves the side of the instrument that looks at the body and ends on its place', () => {
  const { drawn, image } = page(380);
  assert.deepEqual(drawn.map(one => one.name), ['path', 'circle', 'path', 'circle']);
  assert.equal(drawn[0].attributes.d, 'M64 46H78L190 35', 'from the left one to the right, down to the head');
  assert.equal(drawn[2].attributes.d, 'M288 226H274L210 200', 'from the right one to the left');
  assert.equal(drawn[3].attributes.stroke, 'red', 'the ring has the colour of the word');
  assert.deepEqual(image, { href: '/img/corpo/x.png' });
});

test('every pain has its line, and two close to one another share one that forks beside them', () => {
  const { drawn } = page(380, '200,100 200,700 240,800');
  const pains = drawn.slice(2);
  assert.deepEqual(pains.map(one => one.name), ['path', 'circle', 'path', 'circle', 'circle']);
  assert.equal(pains[0].attributes.d, 'M288 226H274L160 50', 'the one far away has a line of its own');
  assert.equal(pains[2].attributes.d, 'M288 226H274L188 245M188 245L160 230M188 245L164 260', 'the two at the knee fork');
});

test('a closed sheet draws nothing and asks for no image', () => {
  const { drawn, image } = page(0);
  assert.equal(drawn.length, 0);
  assert.deepEqual(image, { 'data-href': '/img/corpo/x.png' });
});
