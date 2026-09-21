import test from 'node:test';
import assert from 'node:assert/strict';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);
const { callbackTarget, authorizationUrl } = require('../../src/main/resources/static/js/native-oauth.js');
const state = 'A'.repeat(43);

test('accepts a bounded Strava callback for the pinned production host', () => {
  const target = callbackTarget(
    `hybrx://hybrx.example.app/connections/strava/callback?code=once&scope=activity%3Aread_all&state=${state}`,
    'https://hybrx.example.app');
  assert.equal(target,
    `https://hybrx.example.app/connections/strava/callback?code=once&scope=activity%3Aread_all&state=${state}`);
});

test('rejects foreign hosts, duplicate parameters and mixed success/error responses', () => {
  assert.throws(() => callbackTarget(
    `hybrx://evil.example/connections/strava/callback?code=x&state=${state}`,
    'https://hybrx.example.app'));
  assert.throws(() => callbackTarget(
    `hybrx://hybrx.example.app/connections/strava/callback?code=x&state=${state}&state=${state}`,
    'https://hybrx.example.app'));
  assert.throws(() => callbackTarget(
    `hybrx://hybrx.example.app/connections/strava/callback?code=x&error=denied&state=${state}`,
    'https://hybrx.example.app'));
});

test('accepts only the Strava mobile authorization endpoint', () => {
  assert.equal(authorizationUrl('https://www.strava.com/oauth/mobile/authorize?client_id=1'),
    'https://www.strava.com/oauth/mobile/authorize?client_id=1');
  assert.throws(() => authorizationUrl('https://www.strava.com.evil.test/oauth/mobile/authorize'));
  assert.throws(() => authorizationUrl('https://www.strava.com/oauth/authorize'));
});
