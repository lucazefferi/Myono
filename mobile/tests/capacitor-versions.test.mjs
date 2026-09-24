import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const parts = version => version.split('.').map(Number);
const compare = (a, b) => {
  const [x, y] = [parts(a), parts(b)];
  for (let i = 0; i < 3; i++) if (x[i] !== y[i]) return x[i] - y[i];
  return 0;
};

/**
 * One Capacitor, and the app is the one that names it (scan S-094).
 *
 * The container's package.json says which Capacitor it is built with, exactly, and its core,
 * platforms and CLI move together - Dependabot opens one grouped pull request for them. The health
 * plugin says which ones it works with, the way Capacitor's own plugins do: a floor and the same
 * major. Pinned exactly in the plugin as well, a Capacitor fix needed the same number in four files,
 * and the grouped pull request would have failed on the peer dependency. iOS still builds one
 * Capacitor: the Swift package Capacitor generates for the app pins the exact version installed.
 */
test('the health plugin accepts the Capacitor the app is built with, and only its major', () => {
  const app = JSON.parse(readFileSync('package.json', 'utf8'));
  const plugin = JSON.parse(readFileSync('health-plugin/package.json', 'utf8'));
  const swift = readFileSync('health-plugin/Package.swift', 'utf8');

  const core = app.dependencies['@capacitor/core'];
  assert.match(core, /^\d+\.\d+\.\d+$/, 'the app pins Capacitor exactly');
  for (const name of ['@capacitor/android', '@capacitor/ios', '@capacitor/cli']) {
    assert.equal(app.dependencies[name] ?? app.devDependencies[name], core, `${name} is another Capacitor`);
  }

  const peer = plugin.peerDependencies['@capacitor/core'].match(/^\^(\d+\.\d+\.\d+)$/)?.[1];
  const swiftFloor = swift.match(/capacitor-swift-pm\.git", from: "(\d+\.\d+\.\d+)"\)/)?.[1];
  assert.ok(peer, 'the plugin takes @capacitor/core from a floor within one major');
  assert.ok(swiftFloor, 'the plugin takes capacitor-swift-pm from a floor, not an exact version');
  for (const floor of [peer, swiftFloor]) {
    assert.equal(parts(floor)[0], parts(core)[0], `the plugin's ${floor} is another major`);
    assert.ok(compare(floor, core) <= 0, `the plugin's floor ${floor} is above the app's ${core}`);
  }
});
