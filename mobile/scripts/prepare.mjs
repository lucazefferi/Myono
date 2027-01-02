import { access, mkdir, readdir, readFile, writeFile } from 'node:fs/promises';
import { spawnSync } from 'node:child_process';
import { configure } from './configure.mjs';
import plist from 'plist';
import { createRequire } from 'node:module';

const require = createRequire(import.meta.url);

/** Generated platform projects are reproducible; all custom native code lives in health-plugin. */
const config = await configure();
const selected = process.argv.slice(2);
const platforms = selected.length ? selected : ['android', 'ios'];
if (platforms.some(p => !['android', 'ios'].includes(p))) throw new Error('Expected android or ios');
function cap(...args) {
  const result = spawnSync(process.execPath, ['node_modules/@capacitor/cli/bin/capacitor', ...args], { stdio: 'inherit' });
  if (result.status !== 0) throw new Error(`Capacitor ${args.join(' ')} failed`);
}
async function exists(path) { try { await access(path); return true; } catch { return false; } }
async function replace(path, before, after) {
  const source = await readFile(path, 'utf8');
  if (source.includes(after)) return;
  if (!source.includes(before)) throw new Error(`Native template changed: ${path}`);
  await writeFile(path, source.replace(before, after));
}
// Scan S-031. allowBackup="false" stops the cloud backup up to Android 11; from Android 12 a
// device-to-device transfer ignores it and copies the app's data - the WebView's cookies with it,
// remember-me included, so a new phone would open already signed in to somebody's health data.
// Only dataExtractionRules governs that transfer, and these exclude every domain from both.
const DATA_EXTRACTION_RULES = `<?xml version="1.0" encoding="utf-8"?>
<data-extraction-rules>
    <cloud-backup>
${['root', 'file', 'database', 'sharedpref', 'external', 'device_root', 'device_file',
  'device_database', 'device_sharedpref'].map(d => `        <exclude domain="${d}" />`).join('\n')}
    </cloud-backup>
    <device-transfer>
${['root', 'file', 'database', 'sharedpref', 'external', 'device_root', 'device_file',
  'device_database', 'device_sharedpref'].map(d => `        <exclude domain="${d}" />`).join('\n')}
    </device-transfer>
</data-extraction-rules>
`;
async function configureAndroidDataExtraction(manifestPath) {
  await mkdir('android/app/src/main/res/xml', { recursive: true });
  await writeFile('android/app/src/main/res/xml/data_extraction_rules.xml', DATA_EXTRACTION_RULES);
  await replace(manifestPath, 'android:allowBackup="false" android:usesCleartextTraffic="false"',
    'android:allowBackup="false" android:usesCleartextTraffic="false" android:dataExtractionRules="@xml/data_extraction_rules"');
}
// Scan S-035. Capacitor registers two core plugins whatever the configuration says, and any script
// on the page can call them: CapacitorCookies writes cookies - HttpOnly ones included - and adds a
// JavaScript interface that does the same; CapacitorHttp makes native requests with the WebView's
// cookies and hands every header back, Set-Cookie included. Nothing of ours uses either. Kept, an
// XSS on our origin would become a session fixation - the phone's health data landing in the
// attacker's account - or a stolen session. A plugin registered under the same name replaces the
// core one in the bridge's table (Bridge.registerAllPlugins: core first, ours after) and has no
// method to call; the interface goes as soon as the bridge exists, before the first page commits.
const MAIN_ACTIVITY = `package app.myono.mobile;

import android.content.pm.ActivityInfo;
import android.os.Bundle;
import com.getcapacitor.BridgeActivity;
import com.getcapacitor.Plugin;
import com.getcapacitor.annotation.CapacitorPlugin;

public class MainActivity extends BridgeActivity {

    /** Scan S-035: CapacitorCookies, with nothing a page could call. */
    @CapacitorPlugin(name = "CapacitorCookies")
    public static class NoCookies extends Plugin {}

    /** Scan S-035: CapacitorHttp, with nothing a page could call. */
    @CapacitorPlugin(name = "CapacitorHttp")
    public static class NoHttp extends Plugin {}

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Il telefono sempre in verticale; il tablet (600 dp e oltre sul lato corto) gira con il dispositivo, come l'iPad, e
        // rispetta il blocco della rotazione del sistema (Luca, 09/11: «Tablet libero anche prima e orientamento in base
        // [al] device»). Qui e non nel manifest, che non distingue il telefono dal tablet.
        setRequestedOrientation(getResources().getConfiguration().smallestScreenWidthDp >= 600
                ? ActivityInfo.SCREEN_ORIENTATION_FULL_USER
                : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        // Before super.onCreate, which is when the bridge reads this list.
        registerPlugin(NoCookies.class);
        registerPlugin(NoHttp.class);
        super.onCreate(savedInstanceState);
        // Scan S-035: no page of ours may write HttpOnly cookies through a JavaScript interface.
        getBridge().getWebView().removeJavascriptInterface("CapacitorCookiesAndroidInterface");
    }
}
`;
/**
 * L'icona dell'app su Android al posto di quella di Capacitor (22/10, Luca: «sostituisci [...] l'immagine dell'app con
 * questa»): le cinque densità, ognuna con l'icona quadrata, quella rotonda e il primo piano dell'icona adattiva, fatte da
 * tools/build-icons.py dall'icona ufficiale di myono (dal 09/11; prima l'anello). Il fondo dell'icona adattiva è un nero
 * vicino a quello della tessera, nel file
 * che il modello di Capacitor ha già (lì è bianco): il primo piano ha il suo fondo pieno, e un bordo bianco non resta.
 */
async function configureAndroidIcon() {
  for (const density of ['mdpi', 'hdpi', 'xhdpi', 'xxhdpi', 'xxxhdpi']) {
    for (const name of ['ic_launcher.png', 'ic_launcher_round.png', 'ic_launcher_foreground.png']) {
      await writeFile(`android/app/src/main/res/mipmap-${density}/${name}`,
        await readFile(`assets/android-icons/mipmap-${density}/${name}`));
    }
  }
  await writeFile('android/app/src/main/res/values/ic_launcher_background.xml',
    '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n    <color name="ic_launcher_background">#0B0A10</color>\n</resources>\n');
}

/**
 * Our launch screen over Capacitor's (02/01): the template's is white with Capacitor's logo, and every opening of the app
 * showed it - App Review takes no template. The page's background with the word, made by tools/build-icons.py in the
 * sizes of the template; on Android the system's own splash takes the same background.
 */
const SPLASH_BACKGROUND = '#0F1D38';
async function configureAndroidSplash() {
  for (const folder of (await readdir('assets/splash')).filter(name => name.startsWith('drawable'))) {
    await writeFile(`android/app/src/main/res/${folder}/splash.png`, await readFile(`assets/splash/${folder}/splash.png`));
  }
  await replace('android/app/src/main/res/values/styles.xml',
    '<item name="android:background">@drawable/splash</item>',
    `<item name="android:background">@drawable/splash</item>\n        <item name="windowSplashScreenBackground">${SPLASH_BACKGROUND}</item>`);
}
async function configureIosSplash() {
  const folder = 'ios/App/App/Assets.xcassets/Splash.imageset';
  const ours = await readFile('assets/splash/ios-2732.png');
  const slots = JSON.parse(await readFile(`${folder}/Contents.json`, 'utf8')).images.map(image => image.filename);
  if (slots.length !== 3 || slots.some(name => !name)) throw new Error(`Native template changed: ${folder}`);
  for (const name of slots) await writeFile(`${folder}/${name}`, ours);
}

async function configureAndroidMainActivity() {
  const path = 'android/app/src/main/java/app/myono/mobile/MainActivity.java';
  const current = await readFile(path, 'utf8');
  if (!current.includes('class MainActivity extends BridgeActivity')) {
    throw new Error(`Native template changed: ${path}`);
  }
  await writeFile(path, MAIN_ACTIVITY);
}
/**
 * The release build: a version somebody chose, and a signature that is not the debug one.
 *
 * Capacitor generates versionCode 1 / versionName "1.0" and no signing config, so `assembleRelease`
 * produces an unsigned artifact and `assembleDebug` one signed with a debug keystore Gradle makes on
 * each machine that has none - a different key per machine, or one shared by everybody who uses the
 * same runner image. Either is fine for a build check and neither is something to hand to a tester:
 * a debug build is debuggable, which means its WebView storage, session cookie included, can be read
 * over ADB (scan S-030).
 *
 * The keystore stays out of the repository and out of the generated project: it arrives through the
 * environment at build time. Without it the release build is simply unsigned, which fails loudly at
 * upload instead of quietly shipping a debug key.
 */
async function configureAndroidRelease(path, env) {
  await replace(path, '        versionCode 1\n        versionName "1.0"',
    `        versionCode ${Number(env.MYONO_VERSION_CODE || 1)}\n` +
    `        versionName "${(env.MYONO_VERSION_NAME || '0.1.0').replace(/[^0-9A-Za-z.\-]/g, '')}"`);
  await replace(path, `    buildTypes {
        release {
            minifyEnabled false`, `    signingConfigs {
        release {
            // Read at build time, never stored here. Absent means an unsigned release, on purpose.
            def store = System.getenv("MYONO_KEYSTORE_PATH")
            if (store) {
                storeFile file(store)
                storePassword System.getenv("MYONO_KEYSTORE_PASSWORD")
                keyAlias System.getenv("MYONO_KEY_ALIAS")
                keyPassword System.getenv("MYONO_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            signingConfig System.getenv("MYONO_KEYSTORE_PATH") ? signingConfigs.release : null
            minifyEnabled false`);
}

/**
 * Apple's privacy manifest, which a submission is rejected without.
 *
 * It states what the app collects and why it touches the APIs Apple asks a reason for: everything
 * the privacy notice says the account holds - health and fitness data, the email and the name, the
 * account id, photos, and what the athlete writes to the coach (scan S-125: it listed health and
 * fitness alone, and the store forms are filled in from this list) - linked to the account, never
 * used for tracking, which is what the notice says and what the server does. The list of accessed
 * APIs is the one this container really uses: the WebView's user defaults. Check it against the
 * built binary before a submission rather than trusting this line, because the answer changes when
 * a plugin is added.
 *
 * Written into the project as a resource, not only onto disk: a manifest Xcode does not bundle is
 * a file nobody reads.
 */
async function configureIosPrivacyManifest() {
  const manifest = {
    NSPrivacyTracking: false,
    NSPrivacyTrackingDomains: [],
    NSPrivacyCollectedDataTypes: ['Health', 'Fitness', 'EmailAddress', 'Name', 'UserID',
      'PhotosorVideos', 'OtherUserContent'].map(type => ({
      NSPrivacyCollectedDataType: `NSPrivacyCollectedDataType${type}`,
      NSPrivacyCollectedDataTypeLinked: true,
      NSPrivacyCollectedDataTypeTracking: false,
      NSPrivacyCollectedDataTypePurposes: ['NSPrivacyCollectedDataTypePurposeAppFunctionality']
    })),
    NSPrivacyAccessedAPITypes: [{
      NSPrivacyAccessedAPIType: 'NSPrivacyAccessedAPICategoryUserDefaults',
      NSPrivacyAccessedAPITypeReasons: ['CA92.1']
    }]
  };
  await writeFile('ios/App/App/PrivacyInfo.xcprivacy', plist.build(manifest) + '\n');

  const projectPath = 'ios/App/App.xcodeproj/project.pbxproj';
  const project = require('xcode').project(projectPath);
  project.parseSync();
  if (project.hasFile('PrivacyInfo.xcprivacy')) return;
  // The group the file is listed under, and the target that bundles it - both by name, and both
  // asserted, because a resource added to neither is a file Xcode copies nowhere.
  const groups = project.hash.project.objects.PBXGroup;
  const group = Object.entries(groups)
    .find(([key, value]) => !key.endsWith('_comment') && value
      && (value.name === 'App' || value.path === 'App'));
  if (!group) throw new Error(`Native template changed: ${projectPath}`);
  // Added by hand rather than through addResourceFile, which assumes a group literally called
  // "Resources" and throws on a template that has none - Capacitor's has none. These are the four
  // sections the library itself writes: the build file, the reference, the copy phase, the group.
  const PbxFile = require('xcode/lib/pbxFile');
  // Relative to the group, which carries path = App - the same shape as Info.plist beside it.
  // Written "App/..." it would resolve to App/App/PrivacyInfo.xcprivacy and be copied from nowhere.
  const file = new PbxFile('PrivacyInfo.xcprivacy', { lastKnownFileType: 'text.plist.xml' });
  file.target = project.getFirstTarget().uuid;
  file.uuid = project.generateUuid();
  file.fileRef = project.generateUuid();
  project.addToPbxBuildFileSection(file);
  project.addToPbxFileReferenceSection(file);
  project.addToPbxResourcesBuildPhase(file);
  project.addToPbxGroup(file, group[0]);
  await writeFile(projectPath, project.writeSync());
}

/**
 * Le frasi dei permessi in italiano (04/11): l'Info.plist le ha in inglese, e iOS mostra quelle di it.lproj/InfoPlist.strings
 * a un telefono in italiano. Le stesse cose dette in inglese sopra, una per una: la frase è quella a cui l'atleta e App Review
 * tengono l'app, e le due lingue non devono dire due cose diverse (native-projects.test.mjs le confronta per chiave).
 */
const IOS_ITALIAN = {
  NSHealthShareUsageDescription: 'Myono legge i passi di ogni giorno e le calorie attive e a riposo, quanto hai dormito ogni notte, il battito a riposo e la variabilità del battito (HRV) di ogni giorno e i riepiloghi degli allenamenti, come durata, distanza, frequenza cardiaca, potenza, cadenza, dislivello e calorie, con l\'andamento del battito durante l\'allenamento, e li manda al tuo account, dove il coach AI li usa per i suoi consigli. Dopo che l\'hai permesso nell\'app, li rilegge ogni volta che apri l\'app e quando lo chiedi; mai in sottofondo o ad app chiusa.',
  NSHealthUpdateUsageDescription: 'Myono non scrive mai niente in Salute: legge solo i dati descritti sopra, dopo che l\'hai permesso.',
  NSCameraUsageDescription: 'Myono usa la fotocamera solo quando scegli di scattare una foto: un pasto da stimare, una scheda di palestra o una dieta da trascrivere, o la tua foto del profilo. Le foto si leggono e si buttano; si tiene solo la foto del profilo.',
  NSPhotoLibraryAddUsageDescription: 'Myono aggiunge un\'immagine alle tue Foto solo quando scegli Salva immagine per la cartolina di un allenamento. Non legge mai la tua libreria di foto.',
  NSMicrophoneUsageDescription: 'Myono usa il microfono solo mentre detti un messaggio al coach o parli con lui nella chat vocale: da quando tocchi il microfono o apri la chat vocale a quando mandi il messaggio o tocchi Termina. Myono riceve solo il testo.',
  NSSpeechRecognitionUsageDescription: 'Myono trasforma la tua voce in testo mentre detti un messaggio al coach o parli con lui nella chat vocale.',
  NSLocationWhenInUseUsageDescription: 'Myono usa la tua posizione per misurare distanza e passo mentre corri: da quando tocchi Avvia a quando metti in pausa, fermi o salvi, anche a schermo bloccato o con un\'altra app aperta, e iOS mostra che è in uso. La posizione resta sul telefono e non viene mandata a Myono né salvata; quando tocchi Salva si salvano solo i totali.'
};

/**
 * Scrive it.lproj/InfoPlist.strings e lo mette nel progetto come gruppo di lingue, con l'italiano fra le regioni note. A mano,
 * come il manifesto della privacy: addLocalizationVariantGroup della libreria cerca un gruppo «Resources», che il modello di
 * Capacitor non ha. Le quattro sezioni sono quelle che la libreria scrive per un gruppo di lingue: il gruppo nel gruppo App, il
 * file di compilazione e la fase delle risorse per il gruppo, il riferimento del file dentro al gruppo.
 */
async function configureIosItalian() {
  const quoted = value => '"' + value.replace(/\\/g, '\\\\').replace(/"/g, '\\"') + '"';
  const strings = Object.entries(IOS_ITALIAN).map(([key, value]) => `${quoted(key)} = ${quoted(value)};`).join('\n') + '\n';
  await mkdir('ios/App/App/it.lproj', { recursive: true });
  await writeFile('ios/App/App/it.lproj/InfoPlist.strings', strings);

  const projectPath = 'ios/App/App.xcodeproj/project.pbxproj';
  const project = require('xcode').project(projectPath);
  project.parseSync();
  project.addKnownRegion('it');
  if (!project.hasFile('it.lproj/InfoPlist.strings')) {
    const groups = project.hash.project.objects.PBXGroup;
    const group = Object.entries(groups)
      .find(([key, value]) => !key.endsWith('_comment') && value
        && (value.name === 'App' || value.path === 'App'));
    if (!group) throw new Error(`Native template changed: ${projectPath}`);
    const variant = project.pbxCreateVariantGroup('InfoPlist.strings');
    project.addToPbxGroup(variant, group[0]);
    const bundled = { uuid: project.generateUuid(), fileRef: variant, basename: 'InfoPlist.strings', group: 'Resources' };
    project.addToPbxBuildFileSection(bundled);
    project.addToPbxResourcesBuildPhase(bundled);
    const PbxFile = require('xcode/lib/pbxFile');
    const file = new PbxFile('it.lproj/InfoPlist.strings', { lastKnownFileType: 'text.plist.strings' });
    file.basename = 'it';
    file.uuid = project.generateUuid();
    file.fileRef = project.generateUuid();
    project.addToPbxFileReferenceSection(file);
    // Il riferimento senza i campi che la libreria lascia vuoti: scritti, sarebbero un «undefined» nel progetto.
    const reference = project.pbxFileReferenceSection()[file.fileRef];
    Object.keys(reference).filter(key => reference[key] === undefined).forEach(key => delete reference[key]);
    project.addToPbxVariantGroup(file, variant);
  }
  await writeFile(projectPath, project.writeSync());
}

/**
 * The iOS side of scan S-035, and scan S-124.
 *
 * S-035: CapacitorCookies and CapacitorHttp are registered on iOS too, whatever the configuration
 * says, and callable from any script on the page. A plugin instance registered under the same
 * jsName replaces the core one (CapacitorBridge.registerPluginInstance) and has no method to call;
 * capacitorDidLoad runs after the bridge exists and before the web view loads anything.
 *
 * S-124: the WebView's cookies - the 30-day remember-me among them - live under Library, and an
 * iCloud or local backup carried them, so a restore on another iPhone opened already signed in.
 * The two folders WebKit keeps them in are excluded before the first page loads.
 *
 * Appended to the template's AppDelegate.swift, which Xcode already compiles, rather than written as
 * a file of its own that would have to be added to the project. Not compiled here - there is no
 * Xcode on this side - so the mobile workflow's iOS build is where a mistake in it shows first.
 *
 * Who opens it: both places that can create the root controller name it. Capacitor 8's
 * SceneDelegate builds a new window with `CAPBridgeViewController()` and that window replaces the
 * one UIKit made from the storyboard - so pointing the storyboard at ours, which is all this did
 * until 03/10, left the stock bridge on screen and both fixes switched off (scan round 10). The
 * line in SceneDelegate is the one that wins, and it is replaced by text: if a Capacitor update
 * rewrites it, `replace` stops the build instead of letting the stock controller back in. Deleting
 * the programmatic window and leaving the storyboard would have meant rewriting the template's
 * logic and betting on the path Capacitor 8 moved away from. The storyboard stays pointed at ours
 * too, so a template that goes back to it opens ours as well; native-projects.test.mjs fails if
 * any Swift file of the project builds the stock controller.
 */
const IOS_BRIDGE = `
// ---- Myono: generated by mobile/scripts/prepare.mjs, do not edit here ----

import WebKit

/// Scan S-035: CapacitorCookies, with nothing a page could call.
@objc(MyonoNoCookies)
final class NoCookies: CAPPlugin, CAPBridgedPlugin {
    let identifier = "MyonoNoCookies"
    let jsName = "CapacitorCookies"
    let pluginMethods: [CAPPluginMethod] = []
}

/// Scan S-035: CapacitorHttp, with nothing a page could call.
@objc(MyonoNoHttp)
final class NoHttp: CAPPlugin, CAPBridgedPlugin {
    let identifier = "MyonoNoHttp"
    let jsName = "CapacitorHttp"
    let pluginMethods: [CAPPluginMethod] = []
}

/// The offline screen only when the network is really gone (15/12, Luca: «Su phone fa spesso questa schermata»).
/// Capacitor loads offline.html on every failed navigation, a cancelled one included: a page replaced by the next tap,
/// or stopped by a policy, said «Connessione non disponibile» with the network working, and each «Riprova» cancelled the
/// one before. This delegate stands in front of Capacitor's, passes everything else on, and after a real failure loads
/// the site again by itself.
final class NavigationGuard: NSObject, WKNavigationDelegate {
    weak var inner: (NSObject & WKNavigationDelegate)?
    var home: URL?
    var offline: URL?
    private var retry: Timer?
    private var attempts = 0

    override func responds(to aSelector: Selector!) -> Bool {
        return super.responds(to: aSelector) || (inner?.responds(to: aSelector) ?? false)
    }

    override func forwardingTarget(for aSelector: Selector!) -> Any? {
        if let inner = inner, inner.responds(to: aSelector) {
            return inner
        }
        return super.forwardingTarget(for: aSelector)
    }

    /// A navigation the next one replaced, or one a policy stopped: not a network failure.
    static func wasInterrupted(_ error: Error) -> Bool {
        let error = error as NSError
        if error.domain == NSURLErrorDomain && error.code == NSURLErrorCancelled { return true }
        return error.domain == "WebKitErrorDomain" && error.code == 102
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        if webView.url?.absoluteString != offline?.absoluteString {
            attempts = 0
            retry?.invalidate()
            retry = nil
        }
        inner?.webView?(webView, didFinish: navigation)
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        if Self.wasInterrupted(error) { return }
        inner?.webView?(webView, didFail: navigation, withError: error)
        retryLater(webView)
    }

    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        if Self.wasInterrupted(error) { return }
        inner?.webView?(webView, didFailProvisionalNavigation: navigation, withError: error)
        retryLater(webView)
    }

    /// 5, 10, 20, then every 30 seconds, and only while the offline screen is what is shown.
    private func retryLater(_ webView: WKWebView) {
        guard let home = home else { return }
        retry?.invalidate()
        let wait = min(30.0, 5.0 * pow(2.0, Double(attempts)))
        attempts += 1
        retry = Timer.scheduledTimer(withTimeInterval: wait, repeats: false) { [weak self, weak webView] _ in
            guard let self = self, let webView = webView else { return }
            self.retry = nil
            if webView.isLoading || webView.url?.absoluteString != self.offline?.absoluteString { return }
            webView.load(URLRequest(url: home))
        }
    }
}

class MyonoBridgeViewController: CAPBridgeViewController {
    private let navigationGuard = NavigationGuard()

    override func capacitorDidLoad() {
        super.capacitorDidLoad()
        bridge?.registerPluginInstance(NoCookies())
        bridge?.registerPluginInstance(NoHttp())
        takeTheKeyboard()
        guardTheNavigation()
        // Scan S-124: the session stays out of an iPhone backup.
        let library = FileManager.default.urls(for: .libraryDirectory, in: .userDomainMask)[0]
        for folder in ["WebKit", "Cookies"] {
            var url = library.appendingPathComponent(folder, isDirectory: true)
            try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
            var values = URLResourceValues()
            values.isExcludedFromBackup = true
            try? url.setResourceValues(values)
        }
    }

    /// Capacitor's delegate stays the one that does the work; the guard only decides which failures reach it.
    private func guardTheNavigation() {
        guard let webView = webView,
              let inner = webView.navigationDelegate as? (NSObject & WKNavigationDelegate) else { return }
        navigationGuard.inner = inner
        navigationGuard.home = bridge?.config.serverURL
        navigationGuard.offline = bridge?.config.errorPathURL
        webView.navigationDelegate = navigationGuard
    }

    // ---- La tastiera (27/11) ----
    // Luca, con due catture del monitor nutrizionale: aprendo «Registra un pasto» la barra in alto spariva, la pagina
    // passava sotto l'ora e la batteria, e sopra la tastiera c'era una barra nera con ˄ ˅ ✓. WebKit, alla tastiera,
    // non accorcia la pagina: la sposta in su, e la barra in alto, appiccicata alla cima, esce dallo schermo con lei.
    // La barra nera e' quella che iOS mette sopra ogni modulo (campo prima, campo dopo, Fine).
    // Qui la WebView si accorcia sopra la tastiera, come fa il modulo della tastiera di Capacitor in «native», e la
    // barra di iOS non c'e'. Non quel modulo: ogni plugin registrato lo chiama qualunque script della pagina (S-035).
    // La barra in basso la tastiera la copre (src/main/resources/CLAUDE.md): con la pagina accorciata finirebbe sopra
    // la tastiera, quindi la pagina riceve «keyboard-open» e il foglio di stile la nasconde finche' e' aperta.

    private func takeTheKeyboard() {
        guard let webView = webView else { return }
        let center = NotificationCenter.default
        // Le risposte di WebKit alla tastiera: senza, sposterebbe la pagina anche sopra a una WebView accorciata.
        for name in [UIResponder.keyboardWillShowNotification, UIResponder.keyboardWillHideNotification,
                     UIResponder.keyboardWillChangeFrameNotification, UIResponder.keyboardDidChangeFrameNotification] {
            center.removeObserver(webView, name: name, object: nil)
        }
        center.addObserver(self, selector: #selector(keyboardWillChange(_:)),
                           name: UIResponder.keyboardWillChangeFrameNotification, object: nil)
        center.addObserver(self, selector: #selector(keyboardWillHide(_:)),
                           name: UIResponder.keyboardWillHideNotification, object: nil)
        hideTheFormBar(webView)
    }

    @objc private func keyboardWillChange(_ note: Notification) {
        guard let webView = webView, let window = view.window,
              let end = (note.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? NSValue)?.cgRectValue
        else { return }
        let keyboard = window.convert(end, from: nil)
        hideTheFormBar(webView)
        fit(webView, above: max(0, window.bounds.maxY - keyboard.minY))
    }

    @objc private func keyboardWillHide(_ note: Notification) {
        guard let webView = webView else { return }
        fit(webView, above: 0)
    }

    /// La WebView alta quanto la finestra meno la tastiera, e la pagina che lo sa.
    private func fit(_ webView: WKWebView, above keyboard: CGFloat) {
        guard let window = view.window else { return }
        var frame = window.bounds
        frame.size.height -= keyboard
        if webView.frame != frame { webView.frame = frame }
        let open = keyboard > 0 ? "true" : "false"
        webView.evaluateJavaScript("document.documentElement.classList.toggle('keyboard-open', \\(open))",
                                   completionHandler: nil)
    }

    /// Senza la barra ˄ ˅ ✓: la vista di WebKit che riceve la tastiera diventa una sua sottoclasse senza
    /// inputAccessoryView. Una volta per classe; la vista gia' cambiata resta com'e'.
    private func hideTheFormBar(_ webView: WKWebView) {
        guard let content = webView.scrollView.subviews.first(where: {
            NSStringFromClass(type(of: $0)).hasPrefix("WKContent")
        }) else { return }
        let base: AnyClass = type(of: content)
        let name = NSStringFromClass(base)
        if name.hasSuffix("_MyonoNoFormBar") { return }
        let ours = name + "_MyonoNoFormBar"
        var subclass: AnyClass? = NSClassFromString(ours)
        if subclass == nil, let made = objc_allocateClassPair(base, ours, 0) {
            let selector = #selector(getter: UIResponder.inputAccessoryView)
            let none: @convention(block) (AnyObject) -> UIView? = { _ in nil }
            if let method = class_getInstanceMethod(base, selector) {
                class_addMethod(made, selector, imp_implementationWithBlock(none), method_getTypeEncoding(method))
            }
            objc_registerClassPair(made)
            subclass = made
        }
        if let subclass = subclass { object_setClass(content, subclass) }
    }
}
`;
/**
 * Il codice delle notifiche che Apple dà all'app (27/11): l'AppDelegate lo riceve e lo passa a chi l'ha chiesto, il
 * plugin (enableNotifications), con le notifiche di Capacitor. Nessun plugin di notifiche di terzi (S-035).
 */
const IOS_PUSH_FORWARDING = `
// ---- Myono: the device token for notifications, generated by mobile/scripts/prepare.mjs ----
extension AppDelegate {
    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        NotificationCenter.default.post(name: .capacitorDidRegisterForRemoteNotifications, object: deviceToken)
    }

    func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: Error) {
        NotificationCenter.default.post(name: .capacitorDidFailToRegisterForRemoteNotifications, object: error)
    }
}
`;
/**
 * Firebase per le notifiche su Android (27/11), senza google-services.json e senza il suo plugin Gradle: i quattro valori
 * che Firebase legge all'avvio, scritti come risorse. Non sono segreti (stanno in ogni APK); li mette Luca nelle Variables
 * del repository (MYONO_FCM_*). Mancano, e il file non c'è: Firebase non parte, e l'app risponde che le notifiche non sono
 * disponibili. Ogni valore ha la sua forma, o la build si ferma: niente finisce nell'XML che non sia quella forma.
 */
async function configureAndroidFirebase(env) {
  const values = {
    google_app_id: [env.MYONO_FCM_APP_ID, /^1:\d{6,20}:android:[0-9a-f]{8,40}$/],
    gcm_defaultSenderId: [env.MYONO_FCM_SENDER_ID, /^\d{6,20}$/],
    project_id: [env.MYONO_FCM_PROJECT_ID, /^[a-z0-9-]{4,40}$/],
    google_api_key: [env.MYONO_FCM_API_KEY, /^AIza[0-9A-Za-z_-]{35}$/],
  };
  const given = Object.values(values).filter(([value]) => value);
  if (given.length === 0) return;
  if (given.length !== 4) throw new Error('Firebase: set all four MYONO_FCM_* values, or none');
  const lines = Object.entries(values).map(([name, [value, shape]]) => {
    if (!shape.test(value)) throw new Error(`Firebase: ${name} has not the expected shape`);
    return `    <string name="${name}" translatable="false">${value}</string>`;
  });
  await writeFile('android/app/src/main/res/values/firebase.xml',
    `<?xml version="1.0" encoding="utf-8"?>\n<resources>\n${lines.join('\n')}\n</resources>\n`);
}

async function configureIosBridge() {
  const delegatePath = 'ios/App/App/AppDelegate.swift';
  const delegate = await readFile(delegatePath, 'utf8');
  if (!delegate.includes('import Capacitor')) throw new Error(`Native template changed: ${delegatePath}`);
  if (!delegate.includes('class MyonoBridgeViewController')) {
    // Il codice di Apple per le notifiche (27/11): il modello dell'AppDelegate di Capacitor non lo passa al plugin, e la
    // documentazione chiede di aggiungere i due metodi. Solo se il modello non li ha già.
    const push = delegate.includes('didRegisterForRemoteNotificationsWithDeviceToken') ? '' : IOS_PUSH_FORWARDING;
    await writeFile(delegatePath, delegate + IOS_BRIDGE + push);
  }
  await replace('ios/App/App/SceneDelegate.swift',
    'window?.rootViewController = CAPBridgeViewController()',
    'window?.rootViewController = MyonoBridgeViewController()');
  await replace('ios/App/App/Base.lproj/Main.storyboard',
    'customClass="CAPBridgeViewController" customModule="Capacitor"',
    'customClass="MyonoBridgeViewController" customModuleProvider="target"');
}

for (const platform of platforms) {
  if (!await exists(platform)) cap('add', platform);
  if (platform === 'android') {
    await replace('android/variables.gradle', 'minSdkVersion = 24', 'minSdkVersion = 28');
    await replace('android/app/src/main/AndroidManifest.xml', 'android:allowBackup="true"', 'android:allowBackup="false" android:usesCleartextTraffic="false"');
    await configureAndroidDataExtraction('android/app/src/main/AndroidManifest.xml');
    // La fotocamera del pasto (07/12): la pagina la chiede con getUserMedia, e il WebView di Capacitor la passa al telefono
    // chiedendo il permesso CAMERA (BridgeWebChromeClient.onPermissionRequest), che senza questa riga Android nega sempre.
    // required="false": un telefono senza fotocamera resta nello store, e lì il foglio dice che non c'è e offre Galleria e File.
    // Il WebView non controlla da quale pagina arriva la richiesta, ma nell'app ne apre una sola origine (allowNavigation
    // vuoto) e le sue pagine permettono la fotocamera solo a sé stesse (Permissions-Policy camera=(self), mai durante la
    // corsa): è quello che il browser del telefono fa già con il sito. MODIFY_AUDIO_SETTINGS resta fuori (il microfono alla
    // pagina, DECISIONI 2026-11-25 (3)).
    await replace('android/app/src/main/AndroidManifest.xml',
      '<uses-permission android:name="android.permission.INTERNET" />',
      '<uses-permission android:name="android.permission.INTERNET" />\n    <uses-permission android:name="android.permission.CAMERA" />\n'
        + '    <uses-feature android:name="android.hardware.camera" android:required="false" />');
    // Il telefono in verticale e il tablet libero li sceglie l'attivita' all'avvio (MAIN_ACTIVITY), non il manifest.
    await configureAndroidMainActivity();
    await configureAndroidIcon();
    await configureAndroidSplash();
    await configureAndroidRelease('android/app/build.gradle', process.env);
    await configureAndroidFirebase(process.env);
  } else {
    const plistPath = 'ios/App/App/Info.plist';
    const info = plist.parse(await readFile(plistPath, 'utf8'));
    // What the app reads, all of it: the sleep was read and not named here (scan S-032), and this is
    // the sentence both the athlete and App Review hold the app to. And when: it said "only after you
    // select the specific synchronisation action", and after the consent the app reads by itself
    // each time it is opened - the privacy notice says so, this did not (scan S-129).
    info.NSHealthShareUsageDescription = 'Myono reads daily steps and the active and resting calories of each day, how long you slept each night, the resting heart rate and heart rate variability (HRV) of each day, and workout summaries such as duration, distance, heart rate, power, cadence, elevation and calories, with the heart rate over the workout, and sends them to your account, where the AI coach uses them for its advice. Once you have allowed it in the app, it reads again every time you open the app and whenever you ask; never in the background or while the app is closed.';
    // And the writing one, although the app never writes to Health: App Store Connect refuses an app with the HealthKit
    // entitlement without both sentences (409 on the first TestFlight upload, 19/10). It says what is true: nothing.
    info.NSHealthUpdateUsageDescription = 'Myono never writes anything to Apple Health: it only reads the data described above, after you allow it.';
    // Scan S-095: the pages offer "take a photo" for meals, schedules, the diet sheet and the
    // profile, and dictation on the bar. Without these iOS closes the app at the camera and refuses
    // the microphone on every tap - and App Review rejects the build.
    info.NSCameraUsageDescription = 'Myono uses the camera only when you choose to take a photo: a meal to estimate, a gym schedule or a diet sheet to transcribe, or your profile picture. Photos are read and discarded; only the profile picture is kept.';
    // «Salva immagine» della cartolina (16/11, Luca: «Non va più né salva immagine né condividi nella card storie», dal
    // browser sì). Il foglio che navigator.share apre in WKWebView è dell'app, e la sua «Salva immagine» scrive nelle Foto
    // con i permessi dell'app: senza questa frase iOS chiude l'app al tocco. Solo aggiungere: la libreria non si legge mai,
    // il selettore delle foto non chiede permessi (native-projects.test.mjs).
    info.NSPhotoLibraryAddUsageDescription = 'Myono adds a picture to your Photos only when you choose Save Image for the share card of a workout. It never reads your photo library.';
    // Dal 25/11 anche la chat vocale (in prova): lì il microfono resta aperto fino a «Termina», non per una frase sola,
    // e la frase di prima («until you tap send») non lo diceva. App Review tiene l'app alla frase.
    info.NSMicrophoneUsageDescription = 'Myono uses the microphone only while you dictate a message to the coach or talk to it in the voice chat: from when you tap the microphone or open the voice chat until you send the message or tap End. Myono receives only the text.';
    info.NSSpeechRecognitionUsageDescription = 'Myono turns your voice into text while you dictate a message to the coach or talk to it in the voice chat.';
    // La corsa dal vivo (10/10): la posizione «mentre la usi», mai «sempre» - niente NSLocationAlways*
    // (mobile/tests/run-native.test.mjs). Dal lotto 5 (15/10) una corsa partita continua a schermo spento e con un'altra
    // app davanti: la modalita' in sottofondo `location`, e la sola (RunTracker, con la barra blu di iOS). Resta sul
    // telefono: la frase lo dice, perche' e' quella a cui l'atleta e App Review tengono l'app.
    info.NSLocationWhenInUseUsageDescription = 'Myono uses your location to measure distance and pace while you run: from when you tap Start until you pause, stop or save, also with the screen locked or another app open, and iOS shows that it is in use. Your location stays on your phone and is not sent to Myono or stored; only the totals are saved when you tap Save.';
    info.UIBackgroundModes = ['location'];
    // No encryption of ours beyond HTTPS, stated once here so every upload is not met with the
    // export-compliance questionnaire and answered by hand - which is how the wrong answer gets
    // given eventually.
    info.ITSAppUsesNonExemptEncryption = false;
    // Le lingue dell'app (04/11, Luca, con il menu della foto in inglese: «Tutti i popup tradotti sempre nella lingua
    // corrente»): «Photo Library», «Take Photo», «Choose Files» li scrive iOS, nella lingua che l'app dichiara di avere, e
    // l'app dichiarava solo l'inglese. Con l'italiano, su un telefono in italiano i menu e le finestre di sistema sono in
    // italiano; le frasi dei permessi qui sopra lo sono da it.lproj (configureIosItalian).
    info.CFBundleLocalizations = ['en', 'it'];
    // Sempre in verticale sull'iPhone, come su Android (09/11). L'iPad resta libero di girare: un'app per iPad che non gira
    // deve chiedere lo schermo intero (UIRequiresFullScreen) e rinunciare alle finestre affiancate, e non e' stato chiesto.
    info.UISupportedInterfaceOrientations = ['UIInterfaceOrientationPortrait'];
    await writeFile(plistPath, plist.build(info) + '\n');
    await configureIosItalian();
    // Associated Domains for the passwords only (§92, 22/11): with webcredentials iOS offers to save and fill the
    // password of the site the app opens, which it does not do inside an app the site has not named. Not applinks:
    // that would open the site's links in the app. The site's half is /.well-known/apple-app-site-association.
    const entitlements = {
      'com.apple.developer.healthkit': true,
      'com.apple.developer.associated-domains': [`webcredentials:${new URL(config.server.url).host}`],
    };
    // Le notifiche dei messaggi del coach (27/11): il permesso nella firma solo quando il profilo di distribuzione lo ha
    // (MYONO_IOS_PUSH=true, una variabile del workflow che Luca accende dopo averlo rifatto nel portale Apple). Senza il
    // profilo nuovo, un permesso nella firma che il profilo non ha fa fallire la build.
    if (process.env.MYONO_IOS_PUSH === 'true') entitlements['aps-environment'] = 'production';
    await writeFile('ios/App/App/App.entitlements', plist.build(entitlements) + '\n');
    await configureIosPrivacyManifest();
    await configureIosBridge();
    await replace('ios/App/App.xcodeproj/project.pbxproj', 'CODE_SIGN_STYLE = Automatic;', 'CODE_SIGN_STYLE = Automatic;\n\t\t\t\tCODE_SIGN_ENTITLEMENTS = App/App.entitlements;');
    // Both Debug and Release configurations need the entitlement; the replacement above touches one.
    let project = await readFile('ios/App/App.xcodeproj/project.pbxproj', 'utf8');
    project = project.replace(/CODE_SIGN_STYLE = Automatic;(?!\s*CODE_SIGN_ENTITLEMENTS)/g,
      'CODE_SIGN_STYLE = Automatic;\n\t\t\t\tCODE_SIGN_ENTITLEMENTS = App/App.entitlements;');
    // The build number and the version, as Android's (configureAndroidRelease): the template says 1 and 1.0, and
    // TestFlight refuses a second upload with a build number it already has (19/10). Apple wants the version as
    // up to three integers, so only digits and dots survive.
    const build = Number(process.env.MYONO_VERSION_CODE || 1);
    if (!Number.isInteger(build) || build < 1) throw new Error('Invalid MYONO_VERSION_CODE');
    const version = (process.env.MYONO_VERSION_NAME || '0.1.0').replace(/[^0-9.]/g, '');
    project = project.replace(/CURRENT_PROJECT_VERSION = [^;]+;/g, `CURRENT_PROJECT_VERSION = ${build};`)
      .replace(/MARKETING_VERSION = [^;]+;/g, `MARKETING_VERSION = ${version};`);
    // iPhone only (02/01, Luca, for the App Store): with the iPad declared Apple asks for its screenshots and reviews the
    // app there, where the page is the phone's, stretched. An iPad still runs it, as an iPhone app. The iPad can be added
    // in a later version and never taken away again, so it is added the day the pages are made for it.
    if (!/TARGETED_DEVICE_FAMILY = (1|"1,2");/.test(project)) throw new Error('Native template changed: the device family');
    project = project.replace(/TARGETED_DEVICE_FAMILY = "1,2";/g, 'TARGETED_DEVICE_FAMILY = 1;');
    await writeFile('ios/App/App.xcodeproj/project.pbxproj', project);
    await configureIosSplash();
    // Our icon over Capacitor's, in the one slot of its asset catalog (a single 1024 universal image): TestFlight
    // takes the template's logo, App Review does not. Made by tools/build-icons.py from myono's official icon (09/11).
    await writeFile('ios/App/App/Assets.xcassets/AppIcon.appiconset/AppIcon-512@2x.png',
      await readFile('assets/AppIcon-1024.png'));
  }
  cap('sync', platform);
}
console.log(`Prepared ${platforms.join(', ')} for ${config.server.url}. Native builds and device checks are still required.`);
