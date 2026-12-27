import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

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
const kotlin = readFileSync('health-plugin/android/src/main/java/app/myono/health/MyonoHealthPlugin.kt', 'utf8');
const swift = readFileSync('health-plugin/ios/Sources/MyonoHealth/MyonoHealthPlugin.swift', 'utf8');
const track = readFileSync('health-plugin/android/src/main/java/app/myono/health/RunTrack.kt', 'utf8');
const service = readFileSync('health-plugin/android/src/main/java/app/myono/health/RunTrackingService.kt', 'utf8');
const tracker = readFileSync('health-plugin/ios/Sources/MyonoHealth/RunTracker.swift', 'utf8');

test('Android asks for the location while in use, follows a run with a foreground service, and does not need a GPS', () => {
  assert.match(pluginManifest, /android:name="android\.permission\.ACCESS_FINE_LOCATION"/);
  assert.match(pluginManifest, /android:name="android\.permission\.ACCESS_COARSE_LOCATION"/);
  assert.doesNotMatch(pluginManifest, /ACCESS_BACKGROUND_LOCATION/);
  assert.match(pluginManifest, /android:name="android\.permission\.FOREGROUND_SERVICE_LOCATION"/);
  assert.match(pluginManifest,
    /<service android:name="app\.myono\.health\.RunTrackingService" android:exported="false"\s+android:foregroundServiceType="location"/);
  assert.match(pluginManifest, /android:name="android\.hardware\.location\.gps" android:required="false"/);
});

// Il nome di prima era rimasto sulla notifica dopo il cambio di nome del 09/11: il testo sta nel Kotlin, e
// ProductNameTest, che guarda i testi del server, non lo vede. Che non torni lo guarda TheOldNameIsGoneTest, che dal 22/11
// legge anche il progetto mobile; qui, che la notifica dica Myono.
test('the notification of a run carries the name of the app', () => {
  const said = [...service.matchAll(/"([^"]*)"/g)].map(m => m[1]);
  assert.ok(said.includes('Myono · Corsa in corso'));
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
  const kotlin = readFileSync(new URL('../health-plugin/android/src/main/java/app/myono/health/MyonoHealthPlugin.kt',
      import.meta.url), 'utf8');
  const body = kotlin.split('fun haptic(call: PluginCall)')[1].split('@PluginMethod')[0];
  assert.match(body, /trustedPage\(\)/);
  for (const style of ['tap', 'pause', 'resume', 'target']) {
    assert.match(body, new RegExp(`"${style}" ->`), style);
  }
  assert.match(body, /else -> \{ call\.reject/);
  assert.doesNotMatch(body, /getInt|getDouble|getFloat|getLong/, 'no duration or rhythm comes from the page');
});

/*
 * 27/11, Davide: «ancora non fa salvare né condividere storie dalla versione app mobile». Nell'app la cartolina passava da
 * navigator.share di WKWebView, che dopo la composizione (asincrona) non aveva piu' il tocco e rifiutava in silenzio; su
 * Android la WebView non ha navigator.share e un <a download> non scarica. Ora lo fa il telefono, con shareImage: solo la
 * pagina fidata, solo un JPEG con un tetto, «save» o «share» e nient'altro dalla pagina.
 */
test('the story card is saved and shared by the phone, for the trusted page only, and only a bounded JPEG', () => {
  const kotlin = readFileSync(new URL('../health-plugin/android/src/main/java/app/myono/health/MyonoHealthPlugin.kt',
      import.meta.url), 'utf8');
  assert.match(swift, /CAPPluginMethod\(name: "shareImage"/);
  const ios = swift.split('@objc func shareImage')[1].split('@objc func')[0];
  assert.match(ios, /self\.trusted\(/);
  assert.match(ios, /mode == "save" \|\| mode == "share"/);
  assert.match(ios, /0xFF, 0xD8, 0xFF/, 'a JPEG, by its first bytes');
  assert.match(ios, /data\.count <= 12_000_000/);
  assert.match(ios, /requestAuthorization\(for: \.addOnly\)/, 'adds to Photos, never reads them');
  assert.match(ios, /popoverPresentationController\?\.sourceView/, 'on iPad the sheet needs a place to start from');
  const android = kotlin.split('fun shareImage(call: PluginCall)')[1].split('@PluginMethod')[0];
  assert.match(android, /trustedPage\(\)/);
  assert.match(android, /mode != "save" && mode != "share"/);
  assert.match(android, /0xD8\.toByte\(\)/);
  assert.match(android, /bytes\.size > 12_000_000/);
  assert.match(android, /MediaStore\.Images/);
});

test('the story page asks the phone first, and an app without the command falls back to the browser', () => {
  const story = readFileSync(new URL('../../src/main/resources/static/js/story.js', import.meta.url), 'utf8');
  assert.match(story, /plugin\.shareImage\(\{ mode: mode, data: data \}\)/);
  assert.match(story, /if \(code === "UNIMPLEMENTED"\) \{/);
  assert.match(story, /code === "UNAVAILABLE" \? "storyUnavailable"/, "Android 9 says so instead of staying mute");
  assert.match(story, /button\.dataset\.storyBusy/, "one tap at a time");
  assert.match(story, /shareFromThePhone\("save"/);
  assert.match(story, /shareFromThePhone\("share"/);
});

/*
 * «Il tuo 2026» (27/12): a page without the story sheet shares its own picture through story.js. The script runs for real
 * here, with a pretend phone: the picture that arrives is the one `make` drew, and the button never stays mute.
 */
function storyWithoutItsSheet(capacitor, navigator = {}) {
  const window = { Capacitor: capacitor };
  class FileReader {
    readAsDataURL(blob) {
      blob.arrayBuffer().then((bytes) => {
        this.result = 'data:image/jpeg;base64,' + Buffer.from(bytes).toString('base64');
        this.onload();
      });
    }
  }
  vm.runInNewContext(readFileSync(new URL('../../src/main/resources/static/js/story.js', import.meta.url), 'utf8'), {
    window, navigator, document: { getElementById: () => null }, File, Blob, FileReader,
    Node: { COMMENT_NODE: 8 }, SVGElement: class {}, setTimeout: () => 0, clearTimeout: () => {},
  });
  return window.myonoImmagine;
}

function shareButton() {
  const words = { nodeType: 3, textContent: 'Condividi' };
  return { childNodes: [words], dataset: { storyFailed: 'Non riuscito' }, words };
}

const phone = (shareImage) => ({ isNativePlatform: () => true, Plugins: { MyonoHealth: { shareImage } } });
const settled = () => new Promise((resolve) => setTimeout(resolve, 20));
const yearPicture = () => Promise.resolve(new File(['year'], 'myono-2026.jpg', { type: 'image/jpeg' }));

test('the picture of another page goes to the phone through story.js, without the story sheet', async () => {
  const sent = [];
  const way = storyWithoutItsSheet(phone(async (call) => { sent.push(call); return { done: true }; }));
  const button = shareButton();
  assert.equal(way.can(), true);
  way.share(button, yearPicture);
  await settled();
  assert.equal(sent.length, 1);
  assert.equal(sent[0].mode, 'share');
  assert.equal(Buffer.from(sent[0].data, 'base64').toString(), 'year');
  assert.equal(button.words.textContent, 'Condividi');
  assert.equal(button.dataset.storyBusy, undefined, 'the next tap works');
});

test('an app without the command shares from the page, and says so where the page cannot', async () => {
  const old = phone(() => Promise.reject({ code: 'UNIMPLEMENTED' }));
  const shared = [];
  storyWithoutItsSheet(old, { share: async (what) => { shared.push(what.files[0].name); } }).share(shareButton(), yearPicture);
  const mute = shareButton();
  storyWithoutItsSheet(old).share(mute, yearPicture);
  await settled();
  assert.deepEqual(shared, ['myono-2026.jpg']);
  assert.equal(mute.words.textContent, 'Non riuscito');
});

test('a picture the phone did not keep, or that was never drawn, is said on the button', async () => {
  const refused = shareButton();
  storyWithoutItsSheet(phone(() => Promise.reject({ code: 'FAILED' }))).share(refused, yearPicture);
  const undrawn = shareButton();
  storyWithoutItsSheet(undefined, { share: async () => {} }).share(undrawn, () => Promise.reject(new Error('no logo')));
  await settled();
  assert.equal(refused.words.textContent, 'Non riuscito');
  assert.equal(undrawn.words.textContent, 'Non riuscito');
});

/*
 * 05/12, Luca: «basta mettere video sullo sfondo anziché foto». La cartolina con un video sotto esce come video, e il telefono
 * lo salva o lo condivide con shareVideo: la stessa porta di shareImage - la pagina fidata, «save» o «share» e nient'altro - ma
 * solo un video riconosciuto dai suoi byte, con un tetto, e su iPhone un file temporaneo che si cancella.
 */
test('the story video is saved and shared by the phone, for the trusted page only, and only a bounded video', () => {
  const kotlin = readFileSync(new URL('../health-plugin/android/src/main/java/app/myono/health/MyonoHealthPlugin.kt',
      import.meta.url), 'utf8');
  assert.match(swift, /CAPPluginMethod\(name: "shareVideo"/);
  const ios = swift.split('@objc func shareVideo')[1].split('@objc func')[0];
  assert.match(ios, /self\.trusted\(/);
  assert.match(ios, /mode == "save" \|\| mode == "share"/);
  assert.match(ios, /Data\("ftyp"\.utf8\)/, 'an MP4, by its bytes');
  assert.match(ios, /data\.count <= 40_000_000/);
  assert.match(ios, /requestAuthorization\(for: \.addOnly\)/, 'adds to Photos, never reads them');
  assert.match(ios, /creationRequestForAssetFromVideo/);
  assert.equal((ios.match(/forget\(\)/g) || []).length >= 4, true, 'the temporary file goes on every road');
  assert.match(ios, /popoverPresentationController\?\.sourceView/);
  const android = kotlin.split('fun shareVideo(call: PluginCall)')[1].split('@PluginMethod')[0];
  assert.match(android, /trustedPage\(\)/);
  assert.match(android, /mode != "save" && mode != "share"/);
  assert.match(android, /bytes\.size > 40_000_000 \|\| \(!mp4 && !webm\)/);
  assert.match(android, /MediaStore\.Video/);
});

test('a story with a video asks the phone to compose it, and an older app falls back to the recording', () => {
  const story = readFileSync(new URL('../../src/main/resources/static/js/story.js', import.meta.url), 'utf8');
  assert.match(story, /fatto = videoFromThePhone\(plugin, mode\)\.catch\(/);
  assert.match(story, /if \(code !== "UNIMPLEMENTED" && code !== "VIDEO" && code !== "MONTAGE_FAILED"\) \{/,
    'an app without the montage, a video the phone cannot read and a montage that fails all record in the page');
  assert.match(story, /return plugin\.shareVideo\(\{ mode: mode, data: data \}\);/);
  assert.match(story, /plugin\.videoChunk\(\{ id: id, offset: offset, data: data \}\)/);
  assert.match(story, /plugin\.composeVideo\(\{ id: id, mode: mode, overlay: overlay,/);
  assert.match(story, /if \(code === "UNIMPLEMENTED"\) \{/);
  assert.match(story, /var VIDEO_MAX_S = 15;/);
});

/*
 * 05/12, Luca sul video salvato dall'iPhone: «Fa pena come fps». La registrazione nella pagina usciva a 17,5 fotogrammi al
 * secondo; nell'app il video lo monta il telefono (videoChunk, composeVideo). Le stesse porte di shareVideo - la pagina fidata,
 * «save» o «share» - con un nome che e' un UUID, pezzi in ordine e con un tetto, la cartolina che e' un PNG da 1080 per 1920, e
 * il video di partenza cancellato su ogni strada.
 */
test('the story video is composed by the phone, for the trusted page only, from bounded pieces in order', () => {
  const kotlin = readFileSync(new URL('../health-plugin/android/src/main/java/app/myono/health/MyonoHealthPlugin.kt',
      import.meta.url), 'utf8');
  for (const name of ['videoChunk', 'composeVideo']) {
    assert.match(swift, new RegExp(`CAPPluginMethod\\(name: "${name}"`));
  }
  const chunk = swift.split('@objc func videoChunk')[1].split('@objc func')[0];
  assert.match(chunk, /self\.trusted\(/);
  assert.match(chunk, /UUID\(uuidString: id\) != nil/);
  assert.match(chunk, /data\.count <= 8_400_000/);
  assert.match(chunk, /current\.size == offset/, 'pieces in order');
  assert.match(chunk, /current\.size \+ data\.count <= 1_000_000_000/);
  const compose = swift.split('@objc func composeVideo')[1].split('@objc func')[0];
  assert.match(compose, /self\.trusted\(/);
  assert.match(compose, /mode == "save" \|\| mode == "share"/);
  assert.match(compose, /picture\.width == 1080, picture\.height == 1920/);
  assert.ok((compose.match(/forgetSource\(\)/g) || []).length >= 3, 'the source goes on every road');
  assert.match(compose, /AVAssetExportPresetHighestQuality/);
  assert.match(compose, /self\.handOver\(out, mode, call\)/);
  const androidChunk = kotlin.split('fun videoChunk(call: PluginCall)')[1].split('@PluginMethod')[0];
  assert.match(androidChunk, /trustedPage\(\)/);
  assert.match(androidChunk, /UUID\.fromString\(id\)/);
  assert.match(androidChunk, /bytes\.size > 8_400_000/);
  assert.match(androidChunk, /current\.third != offset/, 'pieces in order');
  const androidCompose = kotlin.split('fun composeVideo(call: PluginCall)')[1].split('@PluginMethod')[0];
  assert.match(androidCompose, /trustedPage\(\)/);
  assert.match(androidCompose, /mode != "save" && mode != "share"/);
  assert.match(androidCompose, /card\.width != 1080 \|\| card\.height != 1920/);
  assert.match(androidCompose, /arrived\.second\.delete\(\)/);
  assert.match(androidCompose, /out\.delete\(\)/);
  assert.match(androidCompose, /Transformer\.Builder\(context\)/);
});
