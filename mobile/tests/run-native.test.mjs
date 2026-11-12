import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

/*
 * La corsa dal vivo nell'app (lotto 1 dei moduli in esecuzione, 10/10). La posizione si chiede «mentre la usi», e lo
 * schermo resta acceso con il pezzo nativo (la WebView di Android non ha il Wake Lock, quella di iPhone solo da iOS
 * 18.4). Dal lotto 5 (15/10) una corsa partita continua a schermo spento e con un'altra app davanti: un servizio in primo
 * piano su Android, la modalita' in sottofondo `location` su iPhone - mai «sempre», mai ACCESS_BACKGROUND_LOCATION.
 * Letti dai sorgenti, che sono il fatto: i progetti generati qui non ci sono, e il codice nativo qui non si compila.
 */
const pluginManifest = readFileSync('health-plugin/android/src/main/AndroidManifest.xml', 'utf8')
  .replace(/<!--[\s\S]*?-->/g, '');
const prepare = readFileSync('scripts/prepare.mjs', 'utf8').replace(/^\s*\/\/.*$/gm, '');
const kotlin = readFileSync('health-plugin/android/src/main/java/app/hybrx/health/HybrxHealthPlugin.kt', 'utf8');
const swift = readFileSync('health-plugin/ios/Sources/HybrxHealth/HybrxHealthPlugin.swift', 'utf8');
const track = readFileSync('health-plugin/android/src/main/java/app/hybrx/health/RunTrack.kt', 'utf8');
const service = readFileSync('health-plugin/android/src/main/java/app/hybrx/health/RunTrackingService.kt', 'utf8');
const tracker = readFileSync('health-plugin/ios/Sources/HybrxHealth/RunTracker.swift', 'utf8');

test('Android asks for the location while in use, follows a run with a foreground service, and does not need a GPS', () => {
  assert.match(pluginManifest, /android:name="android\.permission\.ACCESS_FINE_LOCATION"/);
  assert.match(pluginManifest, /android:name="android\.permission\.ACCESS_COARSE_LOCATION"/);
  assert.doesNotMatch(pluginManifest, /ACCESS_BACKGROUND_LOCATION/);
  assert.match(pluginManifest, /android:name="android\.permission\.FOREGROUND_SERVICE_LOCATION"/);
  assert.match(pluginManifest,
    /<service android:name="app\.hybrx\.health\.RunTrackingService" android:exported="false"\s+android:foregroundServiceType="location"/);
  assert.match(pluginManifest, /android:name="android\.hardware\.location\.gps" android:required="false"/);
});

// «Hybrx · Corsa in corso» e' rimasto sulla notifica dopo il cambio di nome del 09/11: il testo sta nel Kotlin, e
// ProductNameTest, che guarda i testi del server, non lo vede. Si leggono le stringhe, non i nomi delle classi.
test('the notification of a run carries the name of the app, not the old one', () => {
  const said = [...service.matchAll(/"([^"]*)"/g)].map(m => m[1]);
  assert.ok(said.includes('Myono · Corsa in corso'));
  assert.deepEqual(said.filter(text => /\bHybrx\b/.test(text)), []);
});

test('iOS says what the location is for, asks only while in use, and keeps a run going with the location mode alone', () => {
  assert.match(prepare, /info\.NSLocationWhenInUseUsageDescription = '[^']{60,}'/);
  assert.match(prepare, /not sent to Myono or stored/);
  assert.match(prepare, /screen locked or another app open/);
  assert.doesNotMatch(prepare, /NSLocationAlways/);
  assert.match(prepare, /info\.UIBackgroundModes = \['location'\];/);
  assert.doesNotMatch(tracker, /requestAlwaysAuthorization|requestWhenInUseAuthorization/, 'it never asks: the page did');
  assert.match(tracker, /showsBackgroundLocationIndicator = true/);
});

/*
 * Il lotto 5 (15/10): il GPS di una corsa partita, a schermo spento. Tre comandi per lato, solo per la pagina fidata e
 * con una chiave che e' un UUID; i punti in memoria, mai su disco ne' in rete, con un tetto e uno spegnimento da solo.
 */
test('both bridges follow a run only for the trusted page, with a key that is a UUID', () => {
  for (const name of ['startRunTracking', 'stopRunTracking', 'runFixes']) {
    const body = kotlin.split('fun ' + name + '(')[1].split('@PluginMethod')[0];
    assert.match(body, /trustedPage\(\)/, name);
    assert.match(body, /RunTrack\.validKey\(key\)/, name);
    assert.match(swift, new RegExp('CAPPluginMethod\\(name: "' + name + '"'));
    const ios = swift.split('@objc func ' + name)[1].split('@objc func')[0];
    assert.match(ios, /self\.trusted\(/, name);
    assert.match(ios, /RunTracker\.validKey\(key\)/, name);
  }
  assert.match(kotlin.split('fun startRunTracking(')[1].split('@PluginMethod')[0], /canTrack\(context\)/);
  assert.match(swift.split('@objc func startRunTracking')[1].split('@objc func')[0], /RunTracker\.shared\.allowed/);
});

test('the points of a run stay in memory: no file, no network, a ceiling and a time limit', () => {
  for (const source of [track, service, tracker]) {
    assert.doesNotMatch(source, /java\.net|URLSession|HttpURLConnection|FileOutputStream|openFileOutput|FileManager|UserDefaults|SharedPreferences/);
  }
  assert.match(track, /const val MOST_FIXES = 50_000/);
  assert.match(tracker, /static let mostFixes = 50_000/);
  assert.match(track, /LONGEST_MS = 12L \* 3600 \* 1000/);
  assert.match(tracker, /static let longest: TimeInterval = 12 \* 3600/);
  // Chiuso dal sistema, il servizio non riparte da solo: un GPS che si riaccende senza nessuno no.
  assert.match(service, /return START_NOT_STICKY/);
  assert.doesNotMatch(service, /START_STICKY\b(?!_)/);
});

test('the two bridges send the points with the names the page reads', () => {
  const page = readFileSync('../src/main/resources/static/js/run.js', 'utf8');
  for (const name of ['seq', 't', 'lat', 'lon', 'acc', 'spd']) {
    assert.match(page, new RegExp('fix\\.' + name + '\\b'), name);
    assert.match(kotlin, new RegExp('put\\("' + name + '"'), name);
    assert.match(swift, new RegExp('"' + name + '"'), name);
  }
  for (const name of ['active', 'fixes', 'more', 'fresh']) {
    assert.match(kotlin, new RegExp('put\\("' + name + '"'), name);
    assert.match(swift, new RegExp('"' + name + '"'), name);
  }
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
  assert.match(body, /case "tap": times = 0/, 'the light tick of every tap, since 02/11');
  assert.match(body, /default: call\.reject/);
  assert.doesNotMatch(body, /getInt|getDouble|getFloat/, 'no duration or rhythm comes from the page');
});

/*
 * 02/11, Luca: «implementa tutte le vibrazioni nelle app che avevamo messo (ora non va)». Su Android il tic passava da
 * navigator.vibrate(8), che su molti telefoni non muove il motore: ora c'e' il comando haptic anche li', con gli stessi
 * stili dell'iPhone, solo per la pagina fidata e senza una durata dalla pagina.
 */
test('Android vibrates through haptic too, for the trusted page only, with the same closed list of styles', () => {
  const kotlin = readFileSync(new URL('../health-plugin/android/src/main/java/app/hybrx/health/HybrxHealthPlugin.kt',
      import.meta.url), 'utf8');
  const body = kotlin.split('fun haptic(call: PluginCall)')[1].split('@PluginMethod')[0];
  assert.match(body, /trustedPage\(\)/);
  for (const style of ['tap', 'pause', 'resume', 'target']) {
    assert.match(body, new RegExp(`"${style}" ->`), style);
  }
  assert.match(body, /else -> \{ call\.reject/);
  assert.doesNotMatch(body, /getInt|getDouble|getFloat|getLong/, 'no duration or rhythm comes from the page');
});
