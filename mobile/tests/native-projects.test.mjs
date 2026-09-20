import test from 'node:test';
import assert from 'node:assert/strict';
import { existsSync, readFileSync } from 'node:fs';
import plist from 'plist';

test('generated iOS project contains root-level read consent and entitlements for both builds',
  { skip: !existsSync('ios/App/App/Info.plist') }, () => {
    const info = plist.parse(readFileSync('ios/App/App/Info.plist', 'utf8'));
    assert.equal(typeof info.NSHealthShareUsageDescription, 'string');
    assert.match(info.NSHealthShareUsageDescription, /workout summaries/);
    assert.equal(info.NSHealthUpdateUsageDescription, undefined);
    assert.deepEqual(info.CFBundleURLTypes, [{
      CFBundleURLName: 'app.hybrx.mobile',
      CFBundleURLSchemes: ['hybrx']
    }]);
    const entitlements = plist.parse(readFileSync('ios/App/App/App.entitlements', 'utf8'));
    assert.equal(entitlements['com.apple.developer.healthkit'], true);
    assert.equal(entitlements['com.apple.developer.healthkit.background-delivery'], undefined);
    const project = readFileSync('ios/App/App.xcodeproj/project.pbxproj', 'utf8');
    assert.equal((project.match(/CODE_SIGN_ENTITLEMENTS = App\/App.entitlements/g) || []).length, 2);
  });

test('generated Android application cannot back up the session or allow cleartext traffic',
  { skip: !existsSync('android/app/src/main/AndroidManifest.xml') }, () => {
    const manifest = readFileSync('android/app/src/main/AndroidManifest.xml', 'utf8');
    assert.match(manifest, /android:allowBackup="false"/);
    assert.match(manifest, /android:usesCleartextTraffic="false"/);
    const config = JSON.parse(readFileSync('capacitor.config.json', 'utf8'));
    const callbackHost = new URL(config.server.url).hostname.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    assert.equal((manifest.match(/android:scheme="hybrx"/g) || []).length, 1);
    assert.match(manifest, new RegExp(`android:host="${callbackHost}"`));
    assert.match(manifest, /android:path="\/connections\/strava\/callback"/);
    const pluginManifest = readFileSync('health-plugin/android/src/main/AndroidManifest.xml', 'utf8');
    for (const permission of ['READ_EXERCISE', 'READ_DISTANCE', 'READ_HEART_RATE', 'READ_POWER',
      'READ_STEPS_CADENCE', 'READ_CYCLING_PEDALING_CADENCE', 'READ_ELEVATION_GAINED',
      'READ_ACTIVE_CALORIES_BURNED']) assert.match(pluginManifest, new RegExp(permission));
    assert.doesNotMatch(pluginManifest, /READ_EXERCISE_ROUTES/);
    const plugins = JSON.parse(readFileSync('android/app/src/main/assets/capacitor.plugins.json', 'utf8'));
    assert.deepEqual(plugins.map(p => p.classpath), [
      'com.capacitorjs.plugins.app.AppPlugin',
      'com.capacitorjs.plugins.browser.BrowserPlugin',
      'app.hybrx.health.HybrxHealthPlugin'
    ]);
  });
