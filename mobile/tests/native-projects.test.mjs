import test from 'node:test';
import assert from 'node:assert/strict';
import { existsSync, readdirSync, readFileSync } from 'node:fs';
import plist from 'plist';

test('generated iOS project contains root-level read consent and entitlements for both builds',
  { skip: !existsSync('ios/App/App/Info.plist') }, () => {
    const info = plist.parse(readFileSync('ios/App/App/Info.plist', 'utf8'));
    assert.equal(typeof info.NSHealthShareUsageDescription, 'string');
    assert.match(info.NSHealthShareUsageDescription, /workout summaries/);
    // Scan S-129: after the consent the app reads again each time it is opened, and the sentence
    // the athlete agrees to must say so rather than promise that it waits for a button.
    assert.doesNotMatch(info.NSHealthShareUsageDescription, /only after/);
    assert.match(info.NSHealthShareUsageDescription, /every time you open the app/);
    // E quella della scrittura, anche se l'app non scrive mai in Salute: App Store Connect rifiuta un'app con il permesso
    // HealthKit senza tutte e due le frasi (409, prima consegna a TestFlight, 19/10). Deve dire che non scrive.
    assert.equal(typeof info.NSHealthUpdateUsageDescription, 'string');
    assert.match(info.NSHealthUpdateUsageDescription, /never writes/);
    // Sempre in verticale sull'iPhone (09/11); l'iPad gira, o perderebbe le finestre affiancate.
    assert.deepEqual(info.UISupportedInterfaceOrientations, ['UIInterfaceOrientationPortrait']);
    // E l'iPad resta libero (Luca, 09/11: «iPad e desktop ovviamente no»): la sua riga, quella del modello di Capacitor, gira.
    assert.ok((info['UISupportedInterfaceOrientations~ipad'] || []).includes('UIInterfaceOrientationLandscapeLeft'));
    // Uno schema dell'app e i link verificati servivano solo al ritorno da un collegamento esterno, tolto il 19/10: un'app non apre un
    // indirizzo che nessuno le manda.
    assert.equal(info.CFBundleURLTypes, undefined);
    const entitlements = plist.parse(readFileSync('ios/App/App/App.entitlements', 'utf8'));
    assert.equal(entitlements['com.apple.developer.healthkit'], true);
    assert.equal(entitlements['com.apple.developer.healthkit.background-delivery'], undefined);
    // Il sito e l'app si dichiarano a vicenda solo per le password (§92, 22/11): iOS propone di salvare e di riempire
    // quella di www.myono.it dentro l'app. Solo webcredentials: con applinks i link del sito si aprirebbero nell'app.
    const domains = entitlements['com.apple.developer.associated-domains'];
    assert.equal(domains.length, 1);
    assert.match(domains[0], /^webcredentials:[a-z0-9.-]+$/);
    // Apple refuses a submission without a privacy manifest, and a manifest the project does not
    // bundle is a file nobody reads - so both halves are checked, the content and the membership.
    const privacy = plist.parse(readFileSync('ios/App/App/PrivacyInfo.xcprivacy', 'utf8'));
    assert.equal(privacy.NSPrivacyTracking, false);
    // Everything the privacy notice says is collected, not only what the phone reads (scan S-125):
    // the store forms are filled in from this list, word for word.
    assert.deepEqual(privacy.NSPrivacyCollectedDataTypes.map(t => t.NSPrivacyCollectedDataType), [
      'NSPrivacyCollectedDataTypeHealth', 'NSPrivacyCollectedDataTypeFitness',
      'NSPrivacyCollectedDataTypeEmailAddress', 'NSPrivacyCollectedDataTypeName',
      'NSPrivacyCollectedDataTypeUserID', 'NSPrivacyCollectedDataTypePhotosorVideos',
      'NSPrivacyCollectedDataTypeOtherUserContent']);
    assert.ok(privacy.NSPrivacyCollectedDataTypes.every(t => t.NSPrivacyCollectedDataTypeTracking === false));
    const pbx = readFileSync('ios/App/App.xcodeproj/project.pbxproj', 'utf8');
    assert.match(pbx, /PrivacyInfo\.xcprivacy in Resources/);
    assert.equal(info.ITSAppUsesNonExemptEncryption, false);
    // Scan S-095: the pages offer "take a photo" in ten places and dictation on the bar. Without
    // these iOS closes the app at the camera and refuses the microphone on every tap.
    for (const key of ['NSCameraUsageDescription', 'NSMicrophoneUsageDescription',
      'NSSpeechRecognitionUsageDescription', 'NSPhotoLibraryAddUsageDescription']) {
      assert.equal(typeof info[key], 'string', key);
      assert.ok(info[key].length > 20, `${key} says what it is for`);
    }
    // Scan S-035: CapacitorCookies and CapacitorHttp are registered whatever the configuration
    // says, and any script on the page can call them. Our controller registers two plugins under
    // those names with nothing to call; the storyboard names it, and the test below checks that the
    // SceneDelegate - the one that really creates the root controller - does too.
    const storyboard = readFileSync('ios/App/App/Base.lproj/Main.storyboard', 'utf8');
    assert.match(storyboard, /customClass="MyonoBridgeViewController" customModuleProvider="target"/);
    assert.doesNotMatch(storyboard, /customClass="CAPBridgeViewController"/);
    const delegate = readFileSync('ios/App/App/AppDelegate.swift', 'utf8');
    assert.match(delegate, /class MyonoBridgeViewController: CAPBridgeViewController/);
    for (const name of ['CapacitorCookies', 'CapacitorHttp'])
      assert.match(delegate, new RegExp(`let jsName = "${name}"`), `${name} is replaced`);
    assert.match(delegate, /registerPluginInstance\(NoCookies\(\)\)/);
    assert.match(delegate, /registerPluginInstance\(NoHttp\(\)\)/);
    // Scan S-124: the WebView's cookies - remember-me included - stay out of an iPhone backup.
    assert.match(delegate, /isExcludedFromBackup = true/);
    assert.match(delegate, /"WebKit"/);
    assert.match(delegate, /"Cookies"/);
    const project = readFileSync('ios/App/App.xcodeproj/project.pbxproj', 'utf8');
    assert.equal((project.match(/CODE_SIGN_ENTITLEMENTS = App\/App.entitlements/g) || []).length, 2);
    // TestFlight rifiuta un secondo caricamento con lo stesso numero di build (19/10): il modello di
    // Capacitor scrive 1 e 1.0, e il numero lo da' la CI come ad Android (MYONO_VERSION_CODE).
    const build = String(Number(process.env.MYONO_VERSION_CODE || 1));
    const version = (process.env.MYONO_VERSION_NAME || '0.1.0').replace(/[^0-9.]/g, '');
    assert.equal((project.match(/CURRENT_PROJECT_VERSION = (\d+);/g) || []).length, 2);
    assert.ok([...project.matchAll(/CURRENT_PROJECT_VERSION = (\d+);/g)].every(m => m[1] === build),
      `il numero di build e' ${build}, in tutte e due le configurazioni`);
    assert.ok([...project.matchAll(/MARKETING_VERSION = ([^;]+);/g)].every(m => m[1] === version),
      `la versione e' ${version}`);
  });

/**
 * Su iPhone il ponte che si apre è il nostro: lo dice chi crea il controller radice, non lo
 * storyboard.
 *
 * Scritta perché la prova sopra guardava lo storyboard e `AppDelegate.swift`, ed era verde mentre
 * l'app apriva il controller di serie (scan S-035 lato iOS e S-124, riaperte al giro 10): il modello
 * di Capacitor 8 dichiara la scena in `Info.plist` e il suo `SceneDelegate` costruisce una finestra
 * nuova con `CAPBridgeViewController()`, che prende il posto di quella dello storyboard. Così i due
 * plugin muti non si registravano e i cookie restavano nel backup.
 *
 * Quindi si legge la catena intera: quale delegato di scena usa l'app, che cosa mette lui come
 * radice, e che nessun file Swift del progetto costruisca il controller di serie - così un modello
 * nuovo che lo crea da un'altra parte è rosso qui, prima della build.
 */
test('il controller radice su iOS è MyonoBridgeViewController, chiunque lo crei',
  { skip: !existsSync('ios/App/App/SceneDelegate.swift') }, () => {
    const info = plist.parse(readFileSync('ios/App/App/Info.plist', 'utf8'));
    const scenes = info.UIApplicationSceneManifest.UISceneConfigurations
      .UIWindowSceneSessionRoleApplication;
    assert.deepEqual(scenes.map(s => s.UISceneDelegateClassName.split('.').pop()), ['SceneDelegate'],
      'la scena è affidata al SceneDelegate che si legge qui sotto');

    const scene = readFileSync('ios/App/App/SceneDelegate.swift', 'utf8');
    assert.match(scene, /window\?\.rootViewController = MyonoBridgeViewController\(\)/,
      'il SceneDelegate mette come radice il controller nostro');

    const swift = readdirSync('ios/App/App').filter(f => f.endsWith('.swift'));
    assert.ok(swift.includes('AppDelegate.swift') && swift.includes('SceneDelegate.swift'));
    for (const file of swift) {
      const source = readFileSync(`ios/App/App/${file}`, 'utf8');
      assert.doesNotMatch(source, /CAPBridgeViewController\s*\(/,
        `${file} costruisce il controller di serie, che non registra i plugin muti`);
      for (const [assignment] of source.matchAll(/rootViewController\s*=[^\n]*/g))
        assert.match(assignment, /MyonoBridgeViewController\(\)/, `${file}: ${assignment}`);
    }
  });

test('generated Android application cannot back up the session or allow cleartext traffic',
  { skip: !existsSync('android/app/src/main/AndroidManifest.xml') }, () => {
    const manifest = readFileSync('android/app/src/main/AndroidManifest.xml', 'utf8');
    assert.match(manifest, /android:allowBackup="false"/);
    assert.match(manifest, /android:usesCleartextTraffic="false"/);
    // La fotocamera del pasto (07/12): senza il permesso il WebView la nega sempre, e il telefono senza fotocamera resta nello store.
    assert.match(manifest, /<uses-permission android:name="android\.permission\.CAMERA" \/>/);
    assert.match(manifest, /<uses-feature android:name="android\.hardware\.camera" android:required="false" \/>/);
    // Il telefono in verticale, il tablet libero (09/11): lo sceglie l'attivita' all'avvio, dal lato corto dello schermo, e
    // il manifest non blocca niente, o bloccherebbe anche i tablet fino ad Android 15.
    assert.doesNotMatch(manifest, /screenOrientation/);
    // Scan S-035: the cookie-writing bridge Capacitor registers is taken off before any page loads.
    const activity = readFileSync('android/app/src/main/java/app/myono/mobile/MainActivity.java', 'utf8');
    assert.match(activity, /smallestScreenWidthDp >= 600\s*\?\s*ActivityInfo\.SCREEN_ORIENTATION_FULL_USER\s*:\s*ActivityInfo\.SCREEN_ORIENTATION_PORTRAIT/);
    assert.match(activity, /removeJavascriptInterface\("CapacitorCookiesAndroidInterface"\)/);
    // And the two core plugins behind it, callable from the page even when disabled: a plugin
    // registered under the same name replaces each in the bridge's table, and has nothing to call.
    // Registered BEFORE super.onCreate, which is when the bridge reads the list.
    for (const name of ['CapacitorCookies', 'CapacitorHttp'])
      assert.match(activity, new RegExp(`@CapacitorPlugin\\(name = "${name}"\\)`), `${name} is replaced`);
    const created = activity.indexOf('super.onCreate(');
    for (const stub of ['registerPlugin(NoCookies.class)', 'registerPlugin(NoHttp.class)']) {
      assert.ok(activity.indexOf(stub) > 0 && activity.indexOf(stub) < created,
        `${stub} runs before super.onCreate`);
    }
    // allowBackup covers the cloud up to Android 11; from 12 a phone-to-phone transfer ignores it
    // and copied the WebView's cookies, remember-me included (scan S-031). Only these rules stop it.
    assert.match(manifest, /android:dataExtractionRules="@xml\/data_extraction_rules"/);
    const rules = readFileSync('android/app/src/main/res/xml/data_extraction_rules.xml', 'utf8');
    for (const section of ['cloud-backup', 'device-transfer']) {
      const block = rules.split(`<${section}>`)[1]?.split(`</${section}>`)[0] ?? '';
      for (const domain of ['root', 'file', 'database', 'sharedpref', 'device_root'])
        assert.match(block, new RegExp(`<exclude domain="${domain}" />`), `${section} excludes ${domain}`);
    }
    // Nessun indirizzo che apre l'app: lo schema e il link verificato erano il ritorno da un collegamento esterno (19/10).
    assert.doesNotMatch(manifest, /android:scheme="(?!https?")|android:autoVerify/);
    const pluginManifest = readFileSync('health-plugin/android/src/main/AndroidManifest.xml', 'utf8');
    for (const permission of ['READ_EXERCISE', 'READ_DISTANCE', 'READ_HEART_RATE', 'READ_POWER',
      'READ_STEPS_CADENCE', 'READ_CYCLING_PEDALING_CADENCE', 'READ_ELEVATION_GAINED',
      'READ_ACTIVE_CALORIES_BURNED', 'READ_TOTAL_CALORIES_BURNED', 'READ_BASAL_METABOLIC_RATE']) assert.match(pluginManifest, new RegExp(permission));
    assert.doesNotMatch(pluginManifest, /READ_EXERCISE_ROUTES/);
    // The release build must not be able to go out signed with the debug key every Android SDK
    // ships, and it carries the version and the build number the CI gives, as the iPhone's. Since 02/01 the version can be
    // 1.0, the template's own: it is the build number that must not be the template's when the CI names one.
    const gradle = readFileSync('android/app/build.gradle', 'utf8');
    assert.match(gradle, /signingConfig System\.getenv\("MYONO_KEYSTORE_PATH"\)/);
    assert.match(gradle, /storeFile file\(store\)/);
    const name = (process.env.MYONO_VERSION_NAME || '0.1.0').replace(/[^0-9A-Za-z.\-]/g, '');
    assert.ok(gradle.includes(`        versionCode ${Number(process.env.MYONO_VERSION_CODE || 1)}\n        versionName "${name}"`),
      'the version and the build number of the CI');
    const plugins = JSON.parse(readFileSync('android/app/src/main/assets/capacitor.plugins.json', 'utf8'));
    assert.deepEqual(plugins.map(p => p.classpath), ['app.myono.health.MyonoHealthPlugin']);
  });

/**
 * Ogni permesso di lettura che il plugin chiede deve essere dichiarato nel suo manifest.
 *
 * Scritto perché non lo era. `READ_SLEEP` non c'era: il plugin chiedeva il permesso di leggere
 * `SleepSessionRecord`, Health Connect non concede un permesso che l'app non dichiara, quindi la
 * richiesta tornava senza — e la pagina ingoia il fallimento del sonno di proposito, perché il
 * sonno non deve bloccare passi e allenamenti. Cioè: il sonno su Android non ha mai potuto
 * funzionare, e non si vedeva da nessuna parte.
 *
 * L'elenco qui sotto era scritto a mano, ed è la forma di regola che si rompe al caso successivo:
 * un tipo di dato aggiunto al Kotlin non compariva qui e il test restava verde. Adesso i permessi
 * si ricavano dal plugin — è lui a decidere cosa chiede — e il manifest deve contenerli tutti.
 */
test('every read permission the plugin asks for is declared in its manifest', () => {
  const plugin = readFileSync(
    'health-plugin/android/src/main/java/app/myono/health/MyonoHealthPlugin.kt', 'utf8');
  const manifest = readFileSync('health-plugin/android/src/main/AndroidManifest.xml', 'utf8');

  // `SleepSessionRecord` è `READ_SLEEP` e `ExerciseSessionRecord` è `READ_EXERCISE`: la parola
  // "Session" sta nel nome della classe e non in quello del permesso; e `HeartRateVariabilityRmssdRecord`
  // è `READ_HEART_RATE_VARIABILITY`, senza "Rmssd". Per tutti gli altri il nome del permesso è il nome
  // della classe in maiuscolo con gli underscore.
  const required = [...plugin.matchAll(/getReadPermission\((\w+)::class\)/g)]
    .map(match => 'READ_' + match[1]
      .replace(/Record$/, '').replace(/Session$/, '').replace(/Rmssd$/, '')
      .replace(/([a-z0-9])([A-Z])/g, '$1_$2').toUpperCase());

  assert.ok(required.length >= 10, `il plugin chiede solo ${required.length} permessi: sospetto`);
  for (const permission of new Set(required)) {
    assert.match(manifest,
      new RegExp(`android:name="android\\.permission\\.health\\.${permission}"`),
      `il plugin chiede ${permission} e il manifest non lo dichiara: ` +
      'Health Connect non lo concede mai e la lettura fallisce sempre');
  }
  // I percorsi non si chiedono e non si dichiarano: è la riga che tiene fuori il permesso più
  // invasivo, e sta qui perché è un'assenza, che è la cosa che nessun altro controllo vede.
  assert.doesNotMatch(manifest, /READ_EXERCISE_ROUTES/);
});

/**
 * Il pacchetto iOS esce NON firmato, e solo quando qualcuno lo chiede.
 *
 * Due proprietà, e la seconda è quella che conta. La prima: non è firmato, perché firmarlo
 * richiederebbe un certificato Apple e qui non c'è — chi lo installa lo rifirma con il proprio
 * Apple ID. La seconda: si pubblica **solo** su `workflow_dispatch`, come l'APK Android. Una pull
 * request non pubblica niente, altrimenti ogni proposta di modifica sostituirebbe il pacchetto che
 * qualcuno sta provando in quel momento.
 *
 * È un fatto sulla sorgente — cosa dice il workflow — che è l'unico tipo di cosa per cui leggere
 * il testo è lo strumento giusto.
 */
test('the iOS package is built with Xcode 26', () => {
  // App Store Connect accetta solo app costruite con l'SDK di iOS 26 (409, prima consegna a TestFlight, 19/10): il Mac
  // di GitHub sceglie da se' Xcode 16.4. Il job sceglie Xcode 26 prima di ogni xcodebuild, o si ferma e lo dice.
  const workflow = readFileSync('../.github/workflows/mobile.yml', 'utf8');
  const passi = workflow.split('- name: ');
  const scelta = passi.findIndex(p => p.startsWith('Use Xcode 26'));
  assert.ok(scelta > 0, 'il passo che sceglie Xcode 26');
  assert.match(passi[scelta], /xcode-select/);
  const primaBuild = passi.findIndex(p => /xcodebuild -project/.test(p));
  assert.ok(scelta < primaBuild, 'Xcode 26 scelto prima della prima compilazione');
});

test('the iOS package is built unsigned and published only on demand', () => {
  const workflow = readFileSync('../.github/workflows/mobile.yml', 'utf8');

  // Il passo si cerca per nome e non per posizione, e non si conta quanti sono: un conto fissato
  // si rompe il giorno in cui se ne aggiunge uno, cioe' sul cambiamento che dovrebbe lasciar
  // passare. E' la regola di casa sulle costanti che si muovono.
  const passi = workflow.split('- name: ');
  const build = passi.find(p => p.startsWith('iOS device build'));
  assert.ok(build, 'il passo che compila per il dispositivo');
  assert.match(build, /CODE_SIGNING_ALLOWED=NO/);
  assert.match(build, /CODE_SIGNING_REQUIRED=NO/);
  assert.match(build, /-sdk iphoneos/, 'per il dispositivo, non per il simulatore');

  // I job, per nome: il testo da "  nome:" al job dopo. Ricavati dal file, non elencati a mano.
  const jobs = Object.fromEntries(workflow.split(/\njobs:\n/)[1]
    .split(/\n(?=  [a-z][a-z-]*:\n)/)
    // Senza i commenti: quello del job di build dice proprio perche' "contents: write" non c'e',
    // ed e' l'unico posto in cui la parola deve comparire (la trappola dei commenti, CLAUDE.md).
    .map(job => [job.trim().split(':')[0], job.replace(/^\s*#.*$/gm, '')]));

  // Ogni passo che pubblica sta in un job che chiede il dispatch e che puo' scrivere - e solo quei
  // job possono (scan S-020): la build esegue npm e gradle, codice di terzi, con il permesso di
  // sola lettura, cosi' una dipendenza compromessa non trova un token che fa push su main.
  for (const [name, job] of Object.entries(jobs)) {
    const publishes = job.split('- name: ').some(p => /^Publish /.test(p));
    if (publishes) {
      assert.match(job, /if: github\.event_name == 'workflow_dispatch'/,
        `il job «${name}» pubblica anche fuori da una esecuzione manuale`);
      // E solo da main (scan S-122): «Run workflow» su un ramo mai revisionato sostituiva il
      // pacchetto sui telefoni degli atleti.
      assert.match(job, /github\.ref == 'refs\/heads\/main'/,
        `il job «${name}» pubblica da qualunque ramo`);
    } else {
      assert.doesNotMatch(job, /contents: write/,
        `il job «${name}» non pubblica e non deve poter scrivere`);
    }
  }
  assert.ok(Object.values(jobs).some(job => /^Publish /m.test(job.split('- name: ').join('\n'))),
    'almeno un job pubblica');
  assert.match(jobs.native, /persist-credentials: false/);

  // Scan S-030: agli atleti arriva una build firmata, non quella di debug, che si legge via ADB -
  // cookie di sessione compreso. Il debug resta un controllo della build, mai pubblicato.
  assert.doesNotMatch(workflow, /app-debug\.apk|debug-not-for-distribution/);
  assert.match(jobs.native, /assembleRelease/);
  assert.match(jobs['publish-android'], /apksigner" sign/);
  // La chiave entra solo nel job che non esegue codice di terzi (scan S-020).
  assert.match(jobs['publish-android'], /secrets\.MYONO_KEYSTORE_BASE64/);
  assert.doesNotMatch(jobs.native, /secrets\./);
  // Il pacchetto iOS da rifirmare con un Apple ID gratuito non si pubblica piu' (19/10, Luca: «toglilo adesso»): sette
  // giorni e niente Salute, contro i novanta e la Salute di TestFlight. La build senza firma resta: la firma
  // publish-testflight.
  assert.equal(jobs['publish-ios'], undefined, 'il job publish-ios');
  assert.doesNotMatch(workflow, /release create ios-unsigned/);
});

/**
 * TestFlight (19/10, Luca: «GitHub, procedi col job»). La build per il telefono resta quella senza firma del job
 * che esegue npm e Capacitor; firma e caricamento stanno in un job che non esegue niente di terzi - non scarica il
 * repository, non lancia npm - e che e' l'unico a vedere il certificato, il profilo e la chiave di App Store Connect.
 * E' la regola della chiave di Android (scan S-020), letta dal workflow come la prova sopra.
 */
/*
 * Le due spunte (Luca, 22/11: «crea la spunta anche per Android e per iOS»): a mano da main si sceglie la piattaforma.
 * L'APK si pubblica solo con «android», TestFlight solo con «testflight», e una spunta sola compila solo la sua
 * piattaforma; nessuna spunta compila tutte e due e non pubblica niente, come una pull request.
 */
test('each platform is built and published only when its box is ticked', () => {
  const workflow = readFileSync('../.github/workflows/mobile.yml', 'utf8');
  assert.match(workflow, /workflow_dispatch:\s*\n(?:\s*#.*\n)*\s*inputs:[\s\S]*\n\s*android:\s*\n/);
  const jobs = Object.fromEntries(workflow.split(/\njobs:\n/)[1]
    .split(/\n(?=  [a-z][a-z-]*:\n)/)
    .map(job => [job.trim().split(':')[0], job.replace(/^\s*#.*$/gm, '')]));
  assert.match(jobs['publish-android'], /if: github\.event_name == 'workflow_dispatch' && github\.ref == 'refs\/heads\/main' && inputs\.android/);
  const passi = workflow.split('- name: ');
  for (const [nome, spunta] of [['Android release build', 'android'], ['iOS device build', 'testflight'],
      ['Package the unsigned .ipa', 'testflight']]) {
    const passo = passi.find(p => p.startsWith(nome));
    assert.ok(passo, nome);
    assert.match(passo, new RegExp(`&& inputs\\.${spunta}`), `${nome} senza la sua spunta`);
  }
  // La matrice: una spunta sola, una piattaforma; altrimenti tutte e due.
  assert.match(workflow, /inputs\.android && !inputs\.testflight\)\s*\n\s*&& '\[\{"platform":"android"/);
  assert.match(workflow, /!inputs\.android && inputs\.testflight\)\s*\n\s*&& '\[\{"platform":"ios"/);
});

test('TestFlight is signed and uploaded only by a job that runs Apple tools', () => {
  const workflow = readFileSync('../.github/workflows/mobile.yml', 'utf8');
  const jobs = Object.fromEntries(workflow.split(/\njobs:\n/)[1]
    .split(/\n(?=  [a-z][a-z-]*:\n)/)
    .map(job => [job.trim().split(':')[0], job.replace(/^\s*#.*$/gm, '')]));
  const job = jobs['publish-testflight'];
  assert.ok(job, 'il job che carica su TestFlight');

  // Solo a mano, da main, e solo quando lo si chiede: un «Run workflow» qualunque non carica una build.
  assert.match(workflow, /workflow_dispatch:\s*\n\s*inputs:\s*\n\s*testflight:/);
  assert.match(job, /if: github\.event_name == 'workflow_dispatch' && github\.ref == 'refs\/heads\/main' && inputs\.testflight/);
  assert.match(job, /needs: native/);
  assert.match(job, /runs-on: macos-/);

  // Niente di terzi: ne' il repository ne' npm, e nessuna action che non sia di GitHub.
  assert.doesNotMatch(job, /actions\/checkout|npm |npx |pod |gradle/);
  assert.doesNotMatch(job, /contents: write/);
  // I segreti di Apple stanno qui e in nessun altro job.
  for (const name of ['MYONO_IOS_CERT_P12_BASE64', 'MYONO_IOS_PROFILE_BASE64', 'MYONO_ASC_KEY_P8_BASE64'])
    for (const [other, text] of Object.entries(jobs))
      if (other !== 'publish-testflight') assert.doesNotMatch(text, new RegExp(name), `${name} in «${other}»`);

  // Firma con gli strumenti di Apple, con HealthKit dichiarato e controllato dopo la firma: un profilo senza
  // HealthKit firmerebbe lo stesso, e la carta Salute direbbe «non disponibile» senza un errore.
  assert.match(job, /codesign --force --sign/);
  assert.match(job, /com\.apple\.developer\.healthkit/);
  assert.match(job, /codesign --verify --deep --strict/);
  assert.match(job, /xcrun altool --validate-app/);
  assert.match(job, /xcrun altool --upload-app/);
  // Il portachiavi e la chiave non restano sul runner, anche quando un passo fallisce.
  assert.match(job, /if: always\(\)[\s\S]*security delete-keychain/);
  // I link verificati se ne sono andati il 19/10, e la build non chiede il Team ID. Associated Domains e' tornato il
  // 22/11 per le password soltanto (§92): il profilo deve averlo, la firma lo dichiara con webcredentials e la
  // firma fatta lo deve contenere. Un profilo senza firmerebbe lo stesso, e l'iPhone non proporrebbe la password.
  assert.doesNotMatch(jobs.native, /MYONO_IOS_TEAM_ID/);
  assert.match(job, /profile Entitlements:com\.apple\.developer\.associated-domains/);
  assert.match(job, /Add :com\.apple\.developer\.associated-domains:0 string webcredentials:\$host/);
  assert.match(job, /grep -q 'webcredentials:' "\$RUNNER_TEMP\/signed\.plist"/);
  assert.doesNotMatch(job, /applinks:/);
});

/**
 * Le prove di questa cartella girano su ogni pull request verso main, non solo su quelle che toccano l'app (scan
 * S-120): la produzione serve health-sync.js, e mobile.yml parte solo per i suoi percorsi. Fino al 12/11 la CI
 * partiva a ogni push su main; da quel giorno, come in Fedelix, parte solo sulle pull request verso main, che sono
 * l'unica strada per arrivarci - e non parte piu' a ogni push, o i minuti finiscono (24/09, 11/11). Un fatto sul
 * workflow, letto dal workflow, senza i commenti.
 */
test('the CI runs on every pull request to main, never on a push, and it also runs these tests', () => {
  const ci = readFileSync('../.github/workflows/ci.yml', 'utf8').replace(/^\s*#.*$/gm, '');
  assert.match(ci, /\non:\s*\n\s*pull_request:\s*\n\s*branches: \[main\]\s*\n/);
  assert.doesNotMatch(ci, /^\s*push:/m, 'a push must not start the CI: main is reached through a pull request');
  assert.doesNotMatch(ci, /workflow_dispatch|schedule:|pull_request_target/);
  const mobile = ci.split(/\n  (?=[a-z][a-z-]*:\n)/).find(job => /working-directory: mobile/.test(job));
  assert.ok(mobile, 'un job della CI lavora nella cartella mobile');
  assert.match(mobile, /npm ci --ignore-scripts/);
  assert.match(mobile, /npm run native:prepare -- android/);
  assert.match(mobile, /npm test/);
});

/**
 * La CI è quella di Fedelix (13/11, Luca: «Copia il file anche nel nostro repo, ovviamente cambiando i dovuti
 * riferimenti»): accanto ai test, l'immagine costruita dal Dockerfile e passata da Trivy, che blocca le CVE alte e
 * critiche con una correzione; Dependency-Check sulle librerie, con la chiave NVD; Gitleaks su tutta la storia. E nel
 * pom SpotBugs con Find Security Bugs, per ora solo rapporto (Luca: «Prima solo rapporto, poi obbligatorio»).
 * Senza commenti, come la prova qui sopra: un controllo scritto solo in un commento non gira.
 */
test('the CI is Fedelix\'s: the image through Trivy, Dependency-Check, Gitleaks on the whole history, SpotBugs in the pom', () => {
  const ci = readFileSync('../.github/workflows/ci.yml', 'utf8').replace(/^\s*#.*$/gm, '');
  const jobs = ci.split(/\n  (?=[a-z][a-z-]*:\n)/);
  const job = (pattern) => jobs.find(text => pattern.test(text));

  const build = job(/name: Test, SpotBugs, immagine e Trivy/);
  assert.ok(build, 'il lavoro dei test costruisce anche l\'immagine e la passa da Trivy');
  assert.match(build, /mvn -B -C verify/);
  assert.match(build, /docker build -t myono:ci \./);
  assert.match(build, /trivy:[\d.]+@sha256:[0-9a-f]{64}/, 'Trivy fissato per digest');
  assert.match(build, /--exit-code 1/, 'un passo di Trivy blocca');
  assert.match(build, /--ignore-unfixed\s+--ignorefile \/repo\/\.trivyignore\.yaml --exit-code 1 myono:ci/);

  const deps = job(/name: Dependency-Check/);
  assert.ok(deps, 'c\'è il lavoro di Dependency-Check');
  assert.match(deps, /mvn -B -C org\.owasp:dependency-check-maven:check/);
  assert.match(deps, /NVD_API_KEY: \$\{\{ secrets\.NVD_API_KEY \}\}/);

  const leaks = job(/name: Gitleaks/);
  assert.ok(leaks, 'c\'è il lavoro di Gitleaks');
  assert.match(leaks, /fetch-depth: 0/, 'tutta la storia, non l\'ultimo commit');
  assert.match(leaks, /gitleaks:v[\d.]+@sha256:[0-9a-f]{64}/, 'Gitleaks fissato per digest');
  assert.match(leaks, /--gitleaks-ignore-path \/repo\/\.gitleaksignore/);

  for (const file of ['../.trivyignore.yaml', '../.gitleaksignore', '../spotbugs-exclude.xml']) {
    assert.ok(existsSync(file), `${file}: il file delle eccezioni c'è, anche vuoto`);
  }
  const pom = readFileSync('../pom.xml', 'utf8').replace(/<!--[\s\S]*?-->/g, '');
  assert.match(pom, /<artifactId>spotbugs-maven-plugin<\/artifactId>/);
  assert.match(pom, /<artifactId>findsecbugs-plugin<\/artifactId>/);
  assert.match(pom, /<artifactId>dependency-check-maven<\/artifactId>/);
  assert.match(pom, /<artifactId>cyclonedx-maven-plugin<\/artifactId>/);
});

/**
 * E un controllo di sicurezza non si spegne senza che si veda (revisione del 13/11: la prova di sopra restava verde con
 * quattordici modi di romperlo, da un «|| true» a «permissions: write-all»). Nei passi che controllano niente
 * continue-on-error, niente if:, niente «|| true» né «--exit-code 0» sul blocco; Gitleaks legge la storia («git», senza
 * --log-opts) e non ha un .gitleaks.toml suo che ne cambi le regole; il token legge e basta, ogni checkout lascia
 * il token fuori da .git; la chiave NVD va solo a Dependency-Check; Dependency-Check rosso da 7, e mai saltato.
 */
test('the security checks of the CI cannot be switched off quietly', () => {
  const raw = readFileSync('../.github/workflows/ci.yml', 'utf8');
  const ci = raw.replace(/^\s*#.*$/gm, '');
  const jobs = ci.split(/\n  (?=[a-z][a-z-]*:\n)/);
  const job = (pattern) => jobs.find(text => pattern.test(text));
  const steps = (text) => text.split(/\n      - /).slice(1);

  const guarded = [
    ...steps(job(/name: Test, SpotBugs, immagine e Trivy/)).filter(step => /trivy|docker build/.test(step)),
    ...steps(job(/name: Dependency-Check/)),
    ...steps(job(/name: Gitleaks/)),
  ];
  assert.ok(guarded.length >= 6, 'i passi di Trivy, Dependency-Check e Gitleaks');
  // Il Dependency-Check di una PR gira solo quando cambiano le librerie (copia della CI di Fedelix, DECISIONI 2026-11-13):
  // l'unico if ammesso è quello, e il passo che lo decide non si salta, vede il pom e fallisce se il confronto fallisce.
  const onlyWhenLibrariesChange = "if: steps.need.outputs.run == 'true'";
  for (const step of guarded) {
    const unguarded = step.split('\n').filter(line => line.trim() !== onlyWhenLibrariesChange).join('\n');
    assert.doesNotMatch(unguarded, /continue-on-error|^\s*if:|\|\| *true/m, step.split('\n')[0]);
  }
  const gate = steps(job(/name: Dependency-Check/)).find(step => /id: need/.test(step));
  assert.ok(gate, 'il passo che decide se serve il controllo');
  assert.match(gate, /\^\(pom\\\.xml\|/, 'una PR che cambia il pom fa il controllo');
  assert.ok(steps(job(/name: Dependency-Check/)).some(step => step.includes(onlyWhenLibrariesChange)
      && /name: Dependency-Check\n/.test(step + '\n')), 'il controllo vero è dietro il passo che decide');
  // Dal 22/11 una PR di soli documenti salta Dependency-Check (DECISIONI 2026-11-22 (5)): l'unico if ammesso sul lavoro
  // intero è quello, dietro il lavoro «Cosa cambia», che legge i file della PR e fallisce se il confronto fallisce.
  // Gitleaks non si salta mai, nemmeno lì: un segreto si può incollare anche in un documento.
  const onlyWithCode = "if: needs.changes.outputs.code == 'true'";
  const wholeCheck = job(/name: Dependency-Check/).split('\n').filter(line => line.trim() !== onlyWithCode).join('\n');
  assert.doesNotMatch(wholeCheck, /^    if:|continue-on-error/m, 'il lavoro intero non si salta');
  assert.doesNotMatch(job(/name: Gitleaks/), /^    (?:if|needs):|continue-on-error/m, 'Gitleaks non si salta mai');
  const changes = job(/name: Cosa cambia/);
  assert.ok(changes, 'il lavoro che decide se la PR è di soli documenti');
  assert.match(changes, /grep -qvE '\^docs\/\|\\\.md\$'/, 'solo docs/ e i file .md sono documenti');
  assert.doesNotMatch(changes, /continue-on-error|\|\| *true/, 'un confronto che fallisce non salta niente');

  for (const step of guarded.filter(step => /Trivy \(/.test(step))) {
    assert.match(step, /--skip-files \/app\/BOOT-INF\/classes\/META-INF\/sbom\/application\.cdx\.json/,
        'Trivy non legge l\'SBOM, che elenca anche quello che il jar non porta');
  }
  const trivyBlock = guarded.find(step => /Trivy \(blocco\)/.test(step));
  assert.match(trivyBlock, /--exit-code 1/);
  assert.match(trivyBlock, /-v trivy-cache:\/root\/\.cache\/trivy/, 'il blocco riusa il database del rapporto');
  assert.match(trivyBlock, /--skip-db-update --skip-java-db-update/);

  const leaks = job(/name: Gitleaks/);
  // --verbose (Luca, 02/12) stampa le righe trovate, sempre oscurate da --redact: la storia resta quella che si legge.
  assert.match(leaks, / git (?:--verbose )?--redact /, 'Gitleaks legge la storia di git, non la cartella');
  assert.doesNotMatch(leaks, /--log-opts|--exit-code/);
  assert.match(leaks, /-v "\$PWD:\/repo:ro"/, 'Gitleaks legge il repository e non lo scrive');
  assert.ok(!existsSync('../.gitleaks.toml'), 'un .gitleaks.toml nella radice cambierebbe le regole di Gitleaks');

  assert.match(ci, /\npermissions:\n  contents: read\n/);
  assert.doesNotMatch(ci, /write-all|: write\b/);
  const checkouts = ci.match(/actions\/checkout@/g).length;
  const kept = ci.match(/persist-credentials: false/g).length;
  assert.equal(kept, checkouts, 'ogni checkout lascia il token fuori da .git');

  assert.equal(ci.match(/secrets\.NVD_API_KEY/g).length, 1, 'la chiave NVD una volta sola');
  assert.match(job(/name: Dependency-Check/), /secrets\.NVD_API_KEY/);
  assert.match(job(/name: Dependency-Check/), /mvn -B -C org\.owasp:dependency-check-maven:check/, '-C come ogni download (B-12)');

  const pom = readFileSync('../pom.xml', 'utf8').replace(/<!--[\s\S]*?-->/g, '');
  const check = pom.slice(pom.indexOf('<artifactId>dependency-check-maven</artifactId>'));
  const plugin = check.slice(0, check.indexOf('</plugin>'));
  assert.ok(Number(plugin.match(/<failBuildOnCVSS>(\d+(?:\.\d+)?)<\/failBuildOnCVSS>/)[1]) <= 7, 'rosso da 7 in su');
  assert.doesNotMatch(plugin, /<skip>/);
  // Il database dai file statici per anno di NVD, come in Fedelix (14/11): il servizio a pagine è lento e spesso 503.
  assert.match(plugin, /<nvdDatafeedUrl>https:\/\/nvd\.nist\.gov\/feeds\/json\/cve\/2\.0\/nvdcve-2\.0-\{0\}\.json\.gz<\/nvdDatafeedUrl>/,
      'i file per anno di NVD');
});

/**
 * L'icona dell'app su iPhone è la nostra (19/10, Luca: «recupera tu l'icona»; dal 22/10 l'anello, dal 09/11 quella di myono, tools/build-icons.py): il modello di
 * Capacitor ha la sua, che TestFlight prende e la revisione dell'App Store no. Apple la vuole 1024×1024 e senza
 * trasparenza; i byte si leggono dall'intestazione del PNG, non dal nome del file.
 */
test('the iPhone icon is ours: 1024 square, no transparency, in the generated project', () => {
  const png = readFileSync('assets/AppIcon-1024.png');
  assert.equal(png.subarray(1, 4).toString('latin1'), 'PNG');
  assert.equal(png.readUInt32BE(16), 1024, 'larga 1024');
  assert.equal(png.readUInt32BE(20), 1024, 'alta 1024');
  assert.equal(png[25], 2, 'RGB senza canale alfa (tipo 2)');
  const icon = 'ios/App/App/Assets.xcassets/AppIcon.appiconset/AppIcon-512@2x.png';
  if (existsSync(icon)) assert.ok(readFileSync(icon).equals(png), 'il progetto generato ha la nostra icona');
});

/**
 * Anche su Android l'icona è la nostra (22/10): il modello di Capacitor ha la sua, in cinque densità e in tre forme -
 * quadrata, rotonda, e il primo piano dell'icona adattiva, largo 108 dp. Ogni file c'è, è un PNG della misura della sua
 * densità, e il progetto generato, quando c'è, ha questi byte e il fondo scuro al posto del bianco del modello.
 */
test('the Android icon is ours: five densities, three shapes, the dark background', () => {
  const sizes = { mdpi: [48, 108], hdpi: [72, 162], xhdpi: [96, 216], xxhdpi: [144, 324], xxxhdpi: [192, 432] };
  for (const [density, [legacy, foreground]] of Object.entries(sizes)) {
    for (const [name, side] of [['ic_launcher.png', legacy], ['ic_launcher_round.png', legacy],
      ['ic_launcher_foreground.png', foreground]]) {
      const png = readFileSync(`assets/android-icons/mipmap-${density}/${name}`);
      assert.equal(png.subarray(1, 4).toString('latin1'), 'PNG', `${density}/${name} è un PNG`);
      assert.equal(png.readUInt32BE(16), side, `${density}/${name} largo ${side}`);
      assert.equal(png.readUInt32BE(20), side, `${density}/${name} alto ${side}`);
      const generated = `android/app/src/main/res/mipmap-${density}/${name}`;
      if (existsSync(generated)) assert.ok(readFileSync(generated).equals(png), `il progetto ha il nostro ${density}/${name}`);
    }
  }
  const prepare = readFileSync('scripts/prepare.mjs', 'utf8');
  assert.match(prepare, /await configureAndroidIcon\(\);/, 'prepare mette le icone nel progetto Android');
  assert.match(prepare, /<color name="ic_launcher_background">#0B0A10<\/color>/);
});

/**
 * The launch screen is ours on both phones (02/01, for the App Store): Capacitor's template has its own, white with its
 * logo, and every opening showed it. One PNG for each slot of the template, in its size, without transparency; the
 * generated projects, when they are there, carry these bytes.
 */
test('the launch screen is ours on iPhone and on Android, in the sizes of the template', () => {
  const sized = (path, width, height) => {
    const png = readFileSync(path);
    assert.equal(png.subarray(1, 4).toString('latin1'), 'PNG', path);
    assert.equal(png.readUInt32BE(16), width, path + ' width');
    assert.equal(png.readUInt32BE(20), height, path + ' height');
    assert.equal(png[25], 2, path + ' has no alpha');
    return png;
  };
  const ios = sized('assets/splash/ios-2732.png', 2732, 2732);
  const slots = 'ios/App/App/Assets.xcassets/Splash.imageset';
  if (existsSync(slots)) {
    const images = readdirSync(slots).filter(name => name.endsWith('.png'));
    assert.equal(images.length, 3);
    for (const name of images) assert.ok(readFileSync(`${slots}/${name}`).equals(ios), name);
  }
  const android = { 'drawable': [480, 320] };
  for (const [density, short, long] of [['mdpi', 320, 480], ['hdpi', 480, 800], ['xhdpi', 720, 1280],
    ['xxhdpi', 960, 1600], ['xxxhdpi', 1280, 1920]]) {
    android[`drawable-port-${density}`] = [short, long];
    android[`drawable-land-${density}`] = [long, short];
  }
  assert.deepEqual(readdirSync('assets/splash').filter(name => name.startsWith('drawable')).sort(), Object.keys(android).sort());
  for (const [folder, [width, height]] of Object.entries(android)) {
    const png = sized(`assets/splash/${folder}/splash.png`, width, height);
    const generated = `android/app/src/main/res/${folder}/splash.png`;
    if (existsSync(generated)) assert.ok(readFileSync(generated).equals(png), folder);
  }
  if (existsSync('android/app/src/main/res')) {
    const drawn = readdirSync('android/app/src/main/res').filter(name => existsSync(`android/app/src/main/res/${name}/splash.png`));
    assert.deepEqual(drawn.sort(), Object.keys(android).sort(), 'no splash of the template is left');
    assert.match(readFileSync('android/app/src/main/res/values/styles.xml', 'utf8'),
      /<item name="windowSplashScreenBackground">#0F1D38<\/item>/);
  }
  const prepare = readFileSync('scripts/prepare.mjs', 'utf8');
  assert.match(prepare, /await configureAndroidSplash\(\);/);
  assert.match(prepare, /await configureIosSplash\(\);/);
});

/**
 * The store's card (02/01): the app is for the iPhone only, and the version is the one written on App Store Connect,
 * not 0.1.<run> - a build is offered to a version only when the two are the same.
 */
test('the app is for the iPhone only, and its version is the one of the store', () => {
  const prepare = readFileSync('scripts/prepare.mjs', 'utf8');
  assert.match(prepare, /replace\(\/TARGETED_DEVICE_FAMILY = "1,2";\/g, 'TARGETED_DEVICE_FAMILY = 1;'\)/);
  if (existsSync('ios/App/App.xcodeproj/project.pbxproj')) {
    const project = readFileSync('ios/App/App.xcodeproj/project.pbxproj', 'utf8');
    assert.equal(project.match(/TARGETED_DEVICE_FAMILY = 1;/g).length, 2, 'Debug and Release');
    assert.doesNotMatch(project, /TARGETED_DEVICE_FAMILY = "1,2"/);
  }
  const workflow = readFileSync('../.github/workflows/mobile.yml', 'utf8');
  assert.match(workflow, /MYONO_VERSION_NAME: '\d+\.\d+'\n/);
  assert.match(workflow, /MYONO_VERSION_CODE: \$\{\{ github\.run_number \}\}/);
});

/**
 * iPhone e Android mandano le stesse cose, con lo stesso significato (Luca, 20/10: «Deve essere uguale con Android»).
 * Le calorie di un allenamento sono il totale, attive più riposo, su tutti e due: il server ne toglie il riposo dei
 * minuti, e su Android arrivavano le sole attive, quindi la stessa camminata valeva meno con un telefono che con l'altro.
 * E la giornata ha le stesse due chiavi, letto il riposo da tutti e due. Un fatto sul sorgente, letto dal sorgente,
 * senza i commenti.
 */
test('iPhone and Android send the same calories: the day, and the workout total', () => {
  const code = text => text.replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '');
  const swift = code(readFileSync('health-plugin/ios/Sources/MyonoHealth/MyonoHealthPlugin.swift', 'utf8'));
  const kotlin = code(readFileSync('health-plugin/android/src/main/java/app/myono/health/MyonoHealthPlugin.kt', 'utf8'));
  for (const key of ['activeKcal', 'basalKcal']) {
    assert.match(swift, new RegExp(`"${key}"`), `iPhone manda ${key}`);
    assert.match(kotlin, new RegExp(`"${key}"`), `Android manda ${key}`);
  }
  assert.match(swift, /\.basalEnergyBurned/, 'iPhone legge il riposo');
  assert.match(kotlin, /BasalMetabolicRateRecord\.BASAL_CALORIES_TOTAL/, 'Android legge il riposo della giornata');
  // Il totale di un allenamento: su iPhone attive più riposo dalle statistiche, su Android il totale di Health Connect.
  assert.match(swift, /statistics\(for: basalType\)/, 'iPhone somma il riposo all\'allenamento');
  assert.match(kotlin, /TotalCaloriesBurnedRecord\.ENERGY_TOTAL/, 'Android legge il totale dell\'allenamento');
  assert.match(kotlin, /put\("calories",\s*total/, 'Android manda il totale come calorie dell\'allenamento');
});

/**
 * Il permesso delle calorie si chiede con il suo popup di sistema, come passi, sonno e allenamenti (Luca, 20/10 sera:
 * «il permesso di leggere le calorie lo deve mostrare come i pop up dei passi, sonno, ecc»). Una lettura sua su tutti e
 * due i telefoni (readEnergy), che chiede al sistema i due tipi. Il sistema mostra il popup solo la prima volta: chi ha
 * gia' dato passi e sonno vede solo quello delle calorie. Dal 23/11 i tipi di tutta la sincronizzazione si chiedono
 * insieme, alla prima lettura (la prova qui sotto).
 */
test('the calories have their own read and their own system permission, on both phones', () => {
  const code = text => text.replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '');
  const swift = code(readFileSync('health-plugin/ios/Sources/MyonoHealth/MyonoHealthPlugin.swift', 'utf8'));
  const kotlin = code(readFileSync('health-plugin/android/src/main/java/app/myono/health/MyonoHealthPlugin.kt', 'utf8'));
  assert.match(swift, /CAPPluginMethod\(name: "readEnergy"/);
  // E dal 05/12 il battito di un allenamento, con il permesso che gli allenamenti chiedono gia'; dal 09/12 il battito a
  // riposo e la HRV di ogni giorno, con i loro permessi.
  assert.match(swift, /"reads": \["steps", "energy", "sleep", "workouts", "heartRate", "heart", "series"\]/);
  const energyRead = swift.slice(swift.indexOf('func startEnergyRead'), swift.indexOf('func readNextEnergy'));
  assert.match(energyRead, /requestAuthorization\(toShare: \[\], read: asked\)/);
  assert.match(kotlin, /fun readEnergy\(call: PluginCall\)/);
  assert.match(kotlin, /beginRead\(call, ReadKind\.ENERGY, dayEnergyPermissions\)/);
  assert.match(kotlin, /beginRead\(call, ReadKind\.STEPS, stepPermissions\)/);
  assert.match(kotlin, /put\("steps"\); put\("energy"\);/);
  const authorize = kotlin.slice(kotlin.indexOf('private fun authorizeRead'), kotlin.indexOf('private fun continueRead'));
  assert.match(authorize, /notYetAsked\(/, 'Android chiede anche i permessi facoltativi mai chiesti');
});

/**
 * La frase del permesso di Salute si controlla anche dove il progetto iOS non c'è (20/10: la lettura a ogni apertura cambiò
 * la frase, e la prova qui sopra, che gira solo sul Mac, fermò la build 51). Il sorgente della frase è prepare.mjs.
 */
test('the Health permission sentence says the app reads every time it is opened', () => {
  const prepare = readFileSync('scripts/prepare.mjs', 'utf8');
  const sentence = prepare.match(/info\.NSHealthShareUsageDescription = '([^']+)'/);
  assert.ok(sentence, 'prepare.mjs scrive la frase');
  assert.match(sentence[1], /every time you open the app/);
  assert.match(sentence[1], /workout summaries/);
  assert.doesNotMatch(sentence[1], /only after|fifteen minutes/);
});

/**
 * «Salva immagine» della cartolina scrive nelle Foto dall'app (16/11, Luca dall'iPhone: «Non va più né salva immagine né
 * condividi nella card storie»; dal browser sì). Il foglio di condivisione che `navigator.share` apre in WKWebView è dell'app,
 * e la sua «Salva immagine» scrive nella libreria con i permessi dell'app: senza la frase, iOS chiude l'app al tocco. Safari
 * la frase ce l'ha, per questo dal browser funzionava. Solo l'aggiunta: l'app non legge mai le foto della libreria (il
 * selettore dei file non chiede permessi). Dal sorgente, perché gira anche dove il progetto iOS non c'è.
 */
test('the share sheet can save the story card to Photos: the app declares why it adds to the library', () => {
  const prepare = readFileSync('scripts/prepare.mjs', 'utf8');
  const sentence = prepare.match(/info\.NSPhotoLibraryAddUsageDescription = '([^']+)'/);
  assert.ok(sentence, 'prepare.mjs scrive la frase per aggiungere alle Foto');
  assert.match(sentence[1], /share card|story card/i);
  assert.doesNotMatch(prepare, /info\.NSPhotoLibraryUsageDescription = /, 'solo aggiungere: la libreria non si legge');
});

/**
 * I menu e le finestre di iOS nella lingua dell'atleta (04/11, Luca, con «Photo Library», «Take Photo», «Choose Files» in
 * inglese: «Tutti i popup tradotti sempre nella lingua corrente»). Li scrive iOS, nelle lingue che l'app dichiara: l'app
 * dichiarava solo l'inglese. Ora l'italiano c'è, e le frasi dei permessi hanno la loro traduzione, una per ogni frase inglese
 * che prepare.mjs scrive. Dal sorgente, perché gira anche dove il progetto iOS non c'è; e sul progetto quando c'è.
 */
test('iOS declares Italian, and every permission sentence has its Italian one', () => {
  const prepare = readFileSync('scripts/prepare.mjs', 'utf8');
  assert.match(prepare, /info\.CFBundleLocalizations = \['en', 'it'\];/);
  assert.match(prepare, /await configureIosItalian\(\);/);
  const english = [...prepare.matchAll(/info\.(NS\w+UsageDescription) = '/g)].map(m => m[1]).sort();
  const italian = prepare.slice(prepare.indexOf('const IOS_ITALIAN = {'), prepare.indexOf('};', prepare.indexOf('const IOS_ITALIAN = {')));
  const translated = [...italian.matchAll(/^\s+(NS\w+UsageDescription): '/gm)].map(m => m[1]).sort();
  assert.ok(english.length >= 6, 'le frasi inglesi lette');
  assert.deepEqual(translated, english, 'una traduzione per ogni frase, e nessuna in più');
  assert.doesNotMatch(italian, /Myono (uses|reads|turns|never writes)/, 'in italiano, non copiata');
  if (existsSync('ios/App/App.xcodeproj/project.pbxproj')) {
    const project = readFileSync('ios/App/App.xcodeproj/project.pbxproj', 'utf8');
    assert.match(project, /path = "it\.lproj\/InfoPlist\.strings"/);
    assert.match(project, /InfoPlist\.strings in Resources/);
    assert.match(project, /knownRegions = \([^)]*\bit,/s);
    // Solo la riga del file italiano: quella del manifesto della privacy ha un «undefined» della libreria da settimane, e
    // Xcode lo legge (il primo giro di questa prova lo guardava in tutto il progetto, e fermò la build 57).
    const italian = project.split('\n').find(line => line.includes('path = "it.lproj/InfoPlist.strings"'));
    assert.ok(italian, 'il riferimento del file italiano');
    assert.doesNotMatch(italian, /undefined/);
    const info = plist.parse(readFileSync('ios/App/App/Info.plist', 'utf8'));
    assert.deepEqual(info.CFBundleLocalizations, ['en', 'it']);
  }
});

/**
 * Un foglio solo per tutti i permessi di Salute (23/11, Luca: «non è accettabile un processo così lento e macchinoso
 * sopratutto al primo accesso»): erano quattro, uno per lettura, e un cambio di pagina fra l'uno e l'altro perdeva la
 * lettura. Ogni lettura chiede al sistema i suoi tipi insieme a quelli dell'elenco `ask` della pagina, e il sistema li
 * mostra in una schermata sola, la prima volta; poi non chiede più niente.
 */
test('the first read asks for every permission of the sync in one sheet, on both phones', () => {
  const code = text => text.replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '');
  const swift = code(readFileSync('health-plugin/ios/Sources/MyonoHealth/MyonoHealthPlugin.swift', 'utf8'));
  const kotlin = code(readFileSync('health-plugin/android/src/main/java/app/myono/health/MyonoHealthPlugin.kt', 'utf8'));
  const asked = swift.slice(swift.indexOf('func askedTypes'), swift.indexOf('func askedTypes') + 1200);
  for (const one of ['steps', 'energy', 'sleep', 'workouts', 'heart']) assert.match(asked, new RegExp('case "' + one + '"'));
  assert.match(asked, /prefix\(6\)/, 'tutte le letture della pagina, battito compreso');
  assert.match(asked, /getArray\("ask", String\.self\)/);
  for (const [start, end] of [['func startStepRead', 'func readNext('], ['func startEnergyRead', 'func readNextEnergy'],
    ['func startSleepRead', 'func readNextNight'], ['func startWorkoutRead', 'func queryWorkouts'],
    ['func startHeartDayRead', 'func readNextHeartDay']]) {
    const read = swift.slice(swift.indexOf(start), swift.indexOf(end));
    assert.match(read, /askedTypes\(call, own:/, start + ' chiede anche il resto della lettura');
    assert.match(read, /requestAuthorization\(toShare: \[\], read: asked\)/, start);
  }
  const also = kotlin.slice(kotlin.indexOf('private fun alsoAsked'), kotlin.indexOf('private fun alsoAsked') + 1200);
  for (const one of ['steps', 'energy', 'sleep', 'workouts', 'heart']) assert.match(also, new RegExp('"' + one + '" ->'));
  assert.match(also, /take\(6\)/, 'tutte le letture della pagina, battito compreso');
  const begin = kotlin.slice(kotlin.indexOf('private fun beginRead'), kotlin.indexOf('private fun authorizeRead'));
  assert.match(begin, /requested \+ alsoAsked\(call\)/, 'Android chiede in una schermata quello che la lettura chiederà');
});

/*
 * Il battito a riposo e la HRV di ogni giorno (09/12): una lettura sua, con i suoi tipi e i suoi permessi, sui due
 * telefoni. Su iPhone la HRV è SDNN, su Android RMSSD: lo dice il `provider`, e il server le tiene separate.
 */
test('the resting heart rate and the HRV are read by day, with their own permissions, on both phones', () => {
  const code = text => text.replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '');
  const swift = code(readFileSync('health-plugin/ios/Sources/MyonoHealth/MyonoHealthPlugin.swift', 'utf8'));
  const kotlin = code(readFileSync('health-plugin/android/src/main/java/app/myono/health/MyonoHealthPlugin.kt', 'utf8'));
  const manifest = readFileSync('health-plugin/android/src/main/AndroidManifest.xml', 'utf8');
  assert.match(swift, /CAPPluginMethod\(name: "readHeartDays"/);
  assert.match(swift, /\.restingHeartRate/);
  assert.match(swift, /\.heartRateVariabilitySDNN/);
  assert.match(swift, /options: \.discreteAverage/);
  assert.match(swift, /"provider": "HEALTHKIT", "days": rows/);
  assert.match(kotlin, /fun readHeartDays\(call: PluginCall\)/);
  assert.match(kotlin, /beginRead\(call, ReadKind\.HEART_DAYS, heartDayPermissions\)/);
  assert.match(kotlin, /RestingHeartRateRecord\.BPM_AVG/);
  assert.match(kotlin, /HeartRateVariabilityRmssdRecord::class/);
  assert.match(kotlin, /put\("provider", "HEALTH_CONNECT"\)/);
  assert.match(kotlin, /put\("heart"\); put\("series"\) \}\)/);
  for (const one of ['READ_RESTING_HEART_RATE', 'READ_HEART_RATE_VARIABILITY']) {
    assert.match(manifest, new RegExp('android\\.permission\\.health\\.' + one));
  }
  const prepare = readFileSync('scripts/prepare.mjs', 'utf8');
  assert.match(prepare, /il battito a riposo e la variabilità del battito \(HRV\)/);
  assert.match(prepare, /the resting heart rate and heart rate variability \(HRV\)/);
});

// Every series of a workout (13/12, Luca: «tutti quei grafici [...] da Salute o da Health Connect»), from any device: both
// phones read them on the device and send heights and distances only, never a coordinate.
test('both phones read the series of a workout and never hand over a coordinate', () => {
  const swift = readFileSync(new URL('../health-plugin/ios/Sources/MyonoHealth/MyonoHealthPlugin.swift', import.meta.url), 'utf8');
  const kotlin = readFileSync(new URL('../health-plugin/android/src/main/java/app/myono/health/MyonoHealthPlugin.kt',
    import.meta.url), 'utf8');
  assert.match(swift, /CAPPluginMethod\(name: "readWorkoutSeries"/);
  assert.match(kotlin, /fun readWorkoutSeries\(call: PluginCall\)/);
  const between = (text, from, to) => text.slice(text.indexOf(from), text.indexOf(to, text.indexOf(from)));
  const reads = [['swift', between(swift, 'private final class SeriesRead', 'private func seriesResult')
    + between(swift, 'private func seriesResult', '\n    }\n')],
    ['kotlin', between(kotlin, 'private fun readWorkoutSeriesNow', 'private fun brandOf')]];
  assert.ok(reads.every(([, text]) => text.length > 500), 'the series reads are where the test looks');
  for (const [name, source] of reads) {
    for (const key of ['offsets', 'heartRate', 'speed', 'cadence', 'power', 'altitude', 'distance', 'groundContact',
      'verticalOscillation', 'strideLength']) {
      assert.match(source, new RegExp(`"${key}"`), `${name}: ${key}`);
    }
    assert.doesNotMatch(source, /put\("(latitude|longitude|lat|lon)"/, `${name}: no coordinate on the bridge`);
    assert.doesNotMatch(source, /"(latitude|longitude)":/, `${name}: no coordinate on the bridge`);
  }
});

// The heart rate's twelve bands of two hours and the night's stages (15/12): both phones read them, with the same rule (Luca:
// «sempre tutto deve funzionare uguale da iPhone ad Android»), and hand over only the bands and the stretches, never a sample.
test('both phones read the heart rate in two-hour bands and the night in stages, the same way', () => {
  const code = text => text.replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '');
  const swift = code(readFileSync('health-plugin/ios/Sources/MyonoHealth/MyonoHealthPlugin.swift', 'utf8'));
  const kotlin = code(readFileSync('health-plugin/android/src/main/java/app/myono/health/MyonoHealthPlugin.kt', 'utf8'));
  assert.match(swift, /options: \[\.discreteMin, \.discreteMax\]/);
  assert.match(swift, /interval\.hour = 2/);
  assert.match(swift, /row\["bands"\] = bands/);
  assert.match(swift, /row\["stages"\] = stages/);
  assert.match(kotlin, /HeartRateRecord\.BPM_MIN, HeartRateRecord\.BPM_MAX/);
  assert.match(kotlin, /timeRangeSlicer = Duration\.ofHours\(2\)/);
  assert.match(kotlin, /day\.put\("bands", it\)/);
  assert.match(kotlin, /night\.put\("stages", it\)/);
  assert.match(kotlin, /HealthPermission\.getReadPermission\(HeartRateRecord::class\)\n    \)/, 'the heart rate is asked with the day');
  for (const [name, source] of [['swift', swift], ['kotlin', kotlin]]) {
    for (const stage of ['"CORE"', '"AWAKE"', '"REM"', '"DEEP"']) assert.ok(source.includes(stage), name + ' ' + stage);
    assert.match(source, /240/, name + ': at most the server\'s stretches');
    assert.match(source, /1080/, name + ': the window of a night');
  }
});
