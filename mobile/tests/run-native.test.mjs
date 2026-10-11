import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

/*
 * La corsa dal vivo nell'app (lotto 1 dei moduli in esecuzione, 10/10). La posizione si chiede solo davanti, con la
 * pagina aperta, e lo schermo resta acceso con il pezzo nativo (la WebView di Android non ha il Wake Lock, quella di
 * iPhone solo da iOS 18.4). Letti dai sorgenti, che sono il fatto: i progetti generati qui non ci sono.
 */
const pluginManifest = readFileSync('health-plugin/android/src/main/AndroidManifest.xml', 'utf8')
  .replace(/<!--[\s\S]*?-->/g, '');
const prepare = readFileSync('scripts/prepare.mjs', 'utf8').replace(/^\s*\/\/.*$/gm, '');
const kotlin = readFileSync('health-plugin/android/src/main/java/app/hybrx/health/HybrxHealthPlugin.kt', 'utf8');
const swift = readFileSync('health-plugin/ios/Sources/HybrxHealth/HybrxHealthPlugin.swift', 'utf8');

test('Android asks for the location in the foreground only, and does not need a GPS to install', () => {
  assert.match(pluginManifest, /android:name="android\.permission\.ACCESS_FINE_LOCATION"/);
  assert.match(pluginManifest, /android:name="android\.permission\.ACCESS_COARSE_LOCATION"/);
  assert.doesNotMatch(pluginManifest, /ACCESS_BACKGROUND_LOCATION/);
  assert.doesNotMatch(pluginManifest, /foregroundServiceType="location"|FOREGROUND_SERVICE_LOCATION/);
  assert.match(pluginManifest, /android:name="android\.hardware\.location\.gps" android:required="false"/);
});

test('iOS says what the location is for, and never asks for it in the background', () => {
  assert.match(prepare, /info\.NSLocationWhenInUseUsageDescription = '[^']{60,}'/);
  assert.match(prepare, /not sent to Hybrx or stored/);
  assert.doesNotMatch(prepare, /NSLocationAlways/);
  assert.doesNotMatch(prepare, /UIBackgroundModes/);
});

test('both bridges can keep the screen on, for the trusted page only, and let it go on leaving', () => {
  assert.match(kotlin, /fun keepScreenOn\(call: PluginCall\)/);
  assert.match(kotlin, /FLAG_KEEP_SCREEN_ON/);
  assert.match(kotlin.split('fun keepScreenOn')[1].split('}')[0] + '}', /trustedPage\(\)/);
  assert.match(kotlin.split('override fun shouldOverrideLoad')[1].slice(0, 300), /screenOn\(false\)/);
  assert.match(swift, /CAPPluginMethod\(name: "keepScreenOn"/);
  assert.match(swift, /isIdleTimerDisabled = call\.getBool\("on"\) \?\? false/);
  assert.match(swift.split('func keepScreenOn')[1].slice(0, 400), /self\.trusted\(/);
  assert.match(swift.split('override public func shouldOverrideLoad')[1].slice(0, 500),
    /isIdleTimerDisabled = false/);
});

/*
 * Lotto 1b (10/10): una vibrazione a PAUSA, due a RIPRENDI, tre al bersaglio. Su Android la WebView vibra solo se l'app
 * dichiara VIBRATE (un permesso normale, senza domanda all'atleta): senza, nell'app non vibrava niente, nemmeno il tic
 * dei bottoni. Su iPhone la WebView non ha navigator.vibrate: il comando nativo haptic, solo per la pagina fidata, con
 * lo stile da un elenco chiuso e mai una durata dalla pagina.
 */
test('Android declares VIBRATE, so the WebView vibrates at all', () => {
  assert.match(pluginManifest, /android:name="android\.permission\.VIBRATE"/);
});

test('iOS vibrates through haptic, for the trusted page only, with a closed list of styles', () => {
  assert.match(swift, /CAPPluginMethod\(name: "haptic"/);
  const body = swift.split('@objc func haptic')[1].split('@objc func')[0];
  assert.match(body, /self\.trusted\(/);
  assert.match(body, /case "pause": times = 1/);
  assert.match(body, /case "resume": times = 2/);
  assert.match(body, /case "target": times = 3/);
  assert.match(body, /default: call\.reject/);
  assert.doesNotMatch(body, /getInt|getDouble|getFloat/, 'no duration or rhythm comes from the page');
});
