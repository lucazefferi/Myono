import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
const require = createRequire(import.meta.url);
const signup = require('../../src/main/resources/static/js/signup.js');

/*
 * The sign-up asked one screen at a time (31/12): which screen comes after and before, and when the two addresses are one. The
 * page itself is looked at with a finger (skill controllo-ui).
 */
const ALL = ['promessa', 'sport', 'account', 'telefono', 'condizioni'];
const IN_THE_APP = ['promessa', 'sport', 'account', 'condizioni'];

test('one screen after the other, and the last one sends', () => {
  assert.equal(signup.after(ALL, 'account'), 'telefono');
  assert.equal(signup.after(IN_THE_APP, 'account'), 'condizioni', 'in the app the phone is not asked');
  assert.equal(signup.after(ALL, 'condizioni'), null);
});

test('the arrow goes a screen back, and out of the sign-up from the one it was opened on', () => {
  assert.equal(signup.before(ALL, 'sport', 'promessa'), 'promessa');
  assert.equal(signup.before(ALL, 'sport', 'sport'), null, 'from the landing page: back there');
  assert.equal(signup.before(ALL, 'account', 'account'), 'sport', 'after a refusal the sports can still be changed');
  assert.equal(signup.before(ALL, 'sport', 'account'), null);
});

test('the same address twice, whatever the capitals and the spaces at the ends', () => {
  assert.ok(signup.sameAddress(' Giulia@Example.com', 'giulia@example.com '));
  assert.ok(!signup.sameAddress('giulia@example.com', 'giulia@example.it'));
});
