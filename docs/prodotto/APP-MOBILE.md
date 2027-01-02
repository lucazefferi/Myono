# Capacitor mobile-health pilot

Status: step and workout-summary implementations are together behind `app.health.enabled`, **on in production since
19/10** (`application-prod.properties`; the Railway variable `HEALTH_SYNC_ENABLED` until 23/10) for the TestFlight testers (DECISIONI 2026-10-19 (11)), before the signed-device matrix below.
Automated Java, Android and iOS builds are required, while signed-device validation and store review
remain release gates.
The web application stays Spring/Thymeleaf/HTMX. Capacitor loads its HTTPS origin; no templates are
bundled or rewritten and no frontend build is introduced.

## Prepare native projects

Use Node 22+, Java 21 and the Android SDK for Android; macOS and the Xcode version required by
Capacitor 8 for iOS. Native project directories are generated, not committed. Customisations
belong in `mobile/scripts/prepare.mjs` and `mobile/health-plugin`, never only in a generated file.
Capacitor's version is named once, exactly, in `mobile/package.json`: core, platforms and CLI move
together, as one Dependabot pull request, and the health plugin accepts a floor of the same major,
the way Capacitor's own plugins do (scan S-094, `tests/capacitor-versions.test.mjs`). iOS still
builds a single Capacitor, because the Swift package Capacitor generates for the app pins the
installed version exactly.

```sh
cd mobile
npm ci --ignore-scripts
export MYONO_APP_URL=https://your-owned-staging.example.com
export MYONO_APP_ID=com.yourcompany.myono
npm run native:prepare
npm test
# Open just the platform being tested:
npx cap open android
npx cap open ios
```

The origin and application ID above are examples: choose owned values before signing. Configuration
rejects HTTP, credentials, IP addresses, localhost, paths, query strings and custom ports. The exact
origin is compiled into the bridge configuration. Changing it requires rebuilding. Android requires
API 28+ and an available Health Connect provider; iOS requires HealthKit availability. Follow
Capacitor's platform minimums when choosing Xcode and deployment targets.

For staging only, set `app.health.enabled=true` (in production it is `application-prod.properties`), then restart. This exposes both step and workout
controls so the complete device matrix must be run before production activation. V87 creates
`health_daily_steps`, V88 creates the normalized `activity_sources`, V89 closes the
activity/provider uniqueness invariant, V90 creates the shared health API budget and V91 adds its
foreign key and `health_consents`, independently of the flag.
Sign iOS with an App ID provisioned for HealthKit; select your team in Xcode. No signing
credentials, keystores, provisioning profiles or generated configuration belong in the repository.

## Release build and signing

**The debug build the mobile workflow compiles is a build check, and goes nowhere** (scan S-030). A
debug build is debuggable — its WebView storage, session cookie included, can be read over ADB — and
it is signed with a debug keystore Gradle makes on whichever machine builds it: a different key on
every machine, or one shared by everybody who uses the same runner image. *(Until 2026-09-24 this
file said "the keystore every Android SDK ships, the same one on every machine in the world": that
is not how Gradle works, and the debug APK was what the pilot athletes installed.)*

When a reading succeeds and finds no workouts at all, the card says so and explains the one thing
nobody guesses: the app that records them keeps them to itself until it is allowed to write
*Exercise* into Health Connect, which on Android 14 and later is a screen inside system settings
rather than an app with an icon. Two quick links sit in that block, one per permission, in the order they have to be given: the
first calls `requestWorkoutAccess()`, which asks the OS for the workout read permission and nothing
else — no data crosses the bridge, so there is no in-app confirmation before it, the system dialog
is the confirmation — and synchronises immediately on a yes. The second opens Health Connect, where
the *other* permission lives: writing belongs to the app that records the workouts and Android lets
nobody grant it on its behalf. The bridge's `openHealthSettings()` opens it directly
(`HEALTH_HOME_SETTINGS`, falling back to the pre-14 `ACTION_HEALTH_CONNECT_SETTINGS`); the button
appears only when the bridge has that method and hides itself if the screen cannot be opened, so the
written instructions underneath are always the floor. It exists because *"lo user medio non sa
collegare Health a Health Connect"* — and the spelled-out route is four screens deep.

The card was laid out like the card of the external workout service that sat below it until 2026-10-19, when that
connection left the application: both answered the same question — is this source alive? Heading inside an
`explain` disclosure with the `?`, the state as a chip beside it (green when the last reading is
from the athlete's own today, amber when older, unlit when there has never been one, decided with
`AthleteTimeFormat.isOn` rather than by comparing formatted dates, because between midnight and
02:00 in Rome the UTC day is still yesterday and a reading just made would have shown amber), then
the facts as muted lines, then both commands on one row — synchronising keeps the accent, erasing is
quiet and sits at the far end. The sync command is bordered rather than filled: the card already
carries a state, and the fill brings the wide glow with it.

**The pilot APK is built as a signed release** (since 2026-09-24, scan S-030; not yet published:
the release on GitHub is still the debug one of 2026-09-21, see `OPERAZIONI.md` §9bis). A manual run of the
workflow **from `main`** (`workflow_dispatch`; never a pull request, never another branch - scan
S-122) builds the release APK *unsigned* in the build job and signs it in `publish-android` with
`zipalign` and `apksigner` from the runner's Android SDK, then attaches it to the fixed prerelease
`android-pilot` and removes the old `android-debug` one. The link is
`https://github.com/<owner>/<repo>/releases/download/android-pilot/myono-pilot.apk` — on a private
repository it still asks the browser to be signed in to GitHub. It needs four repository secrets,
names only here: `MYONO_KEYSTORE_BASE64` (the keystore, base64), `MYONO_KEYSTORE_PASSWORD`,
`MYONO_KEY_ALIAS`, `MYONO_KEY_PASSWORD`. Without them the publishing job stops and says so: the
pilot is published signed or not at all. **Whoever has the old debug pilot uninstalls it first** —
the signature is different, and Android does not install an app over one signed with another key.
The version code is the run number, so each pilot installs over the one before.

**Only the publishing jobs (`publish-android`, `publish-testflight`) can write** (scan S-020): the
build job runs npm, Gradle and the Capacitor plugins - third-party code - with `contents: read`,
without the token in `.git/config` and **without the signing key**, and hands its files to the
publishing jobs as artifacts, which they fetch with `gh`. A compromised build dependency finds
neither a token that can push to `main` nor the key the athletes' app is signed with.

**The container's own tests run on every pull request to `main`**, in `ci.yml` (scan S-120; on every push until
2026-11-12, when the CI moved to pull requests only and a pull request became the only way onto `main`):
`mobile.yml` starts only on a pull request that touches the app or by hand, so the checks on `health-sync.js` -
which production serves - and on the generated native projects never ran on what shipped. The CI
job generates the Android project and runs `npm test`; it needs no Android SDK.

What the prepare script writes into the generated projects, all of it reaching the app at the next
build:

- **Android**: data-extraction rules that keep the WebView's cookies out of a phone-to-phone
  transfer (S-031); a `MainActivity` that removes the cookie-writing JavaScript interface Capacitor
  registers even with its plugin off, and registers **two plugins named `CapacitorCookies` and
  `CapacitorHttp` with no methods**, which replace the core ones in the bridge's table (S-035: both
  are registered whatever the configuration says, and any script on the page could call them - one
  writes cookies, `HttpOnly` included, the other makes native requests with the session and hands
  back every header, `Set-Cookie` included); and **a minimum Android System WebView of 120** (S-123):
  below it Capacitor falls back to injecting its bridge into the HTML stream, and the pages lose the
  server's CSP. An older WebView gets the offline page, which says to update it.
- **iOS**: the same two replacement plugins, registered by `MyonoBridgeViewController` (appended to
  the template's `AppDelegate.swift`, and made the root controller both in the template's
  `SceneDelegate.swift` - which builds the window itself and is the one that wins - and in the
  storyboard; until 2026-10-03 only the storyboard named it, and the stock controller opened
  instead), which also **keeps the
  WebView's cookies out of iCloud and local backups** (S-124: a restore on another iPhone opened
  already signed in); and the usage strings for the **camera, the microphone and speech
  recognition** (S-095): the pages offer "take a photo" in ten places and dictation on the bar, and
  without them iOS closes the app at the camera and App Review rejects the build. Since 2026-11-25 the
  microphone and speech sentences also name the **voice chat** of the coach's chat (a trial, `DECISIONI.md`
  2026-11-25), where the microphone stays open until «Termina» and not for one sentence: they reach the
  phones with the next build, and until then the installed app still says "only while you dictate" - one of
  the reasons the trial starts for the admins alone.
- **The voice of the phone, in the Android app** (2026-11-25, `DECISIONI.md` 2026-11-25 (3)). The Android WebView has
  no speech recognition of its own, so the voice chat - and the dictation of the chat - were hidden there. Since this
  build the native plugin listens and reads with the **system** recogniser and voice (`Voice.kt`: `SpeechRecognizer`,
  `TextToSpeech`), through five methods for the trusted page only (`voiceStart`, `voicePoll`, `voiceStop`, `speak`,
  `speakStop`), and the page reaches them through `static/js/native-voice.js`, which gives the microphone module of `app.js` the
  same two things a browser gives. The app declares `RECORD_AUDIO` (not required to install) and Android asks for the
  microphone the first time it is used. Only text reaches the page and Myono's server; the audio goes to the phone's own
  recogniser, which may process it on its vendor's servers, as keyboard dictation does - the privacy notice has to say it
  that way. `MODIFY_AUDIO_SETTINGS` is deliberately **not** declared: with it the WebView would hand the raw microphone to a
  page (`getUserMedia`) with no origin check. **It needs a new Android build** (the `mobile`
  workflow from `main`): an app installed before has none of the five methods and keeps the button hidden. Nothing changes
  on iPhone, where the WebView does the listening and the reading itself. Tests: `mobile/tests/native-voice.test.mjs`.
- **La fotocamera del pasto, nell'app Android** (07/12, `DECISIONI.md` 2026-12-07 (5)). Sulla home la macchina fotografica
  del pasto apre la fotocamera nella pagina (`getUserMedia`), e il WebView di Capacitor la passa al telefono chiedendo il
  permesso `CAMERA` (`BridgeWebChromeClient.onPermissionRequest`): il manifest lo dichiara, con
  `android.hardware.camera` non richiesta. Il WebView non guarda l'origine della richiesta, ma nell'app ne carica una sola
  (`allowNavigation` vuoto) e le pagine si danno la fotocamera solo a sé stesse (`Permissions-Policy: camera=(self)`, mai
  nelle pagine della corsa). **Serve un'app Android nuova** (il workflow `mobile` da `main`): con quella di prima il foglio dice
  «Fotocamera non disponibile» e restano Galleria e File. Sull'iPhone niente da fare: il WebView di Capacitor 8 concede la
  richiesta (`WebViewDelegationHandler`) dopo la domanda del telefono, che ha già la frase della fotocamera.
- On both, `mailto:` links open the mail app instead of being swallowed (S-033) - the privacy
  notice's channel for the GDPR rights.

**None of the native code above has been compiled on this side** (no Android SDK, no Xcode, and
the CI without minutes on 2026-09-24): the node tests check what the script generates, and the
mobile workflow's two builds are where a compile error shows first.

A release build takes its version and its key from the environment, so neither is in the repository
and neither is a number somebody forgets to change:

```sh
cd mobile
export MYONO_APP_URL=https://www.your-origin.example
export MYONO_VERSION_CODE=2            # monotonic, Play rejects a repeat
export MYONO_VERSION_NAME=0.2.0
export MYONO_KEYSTORE_PATH=/secure/path/myono-release.jks
export MYONO_KEYSTORE_PASSWORD=…       # from a secret store, never a shell history
export MYONO_KEY_ALIAS=myono
export MYONO_KEY_PASSWORD=…
npm run native:prepare -- android
cd android && ./gradlew :app:bundleRelease
```

With `MYONO_KEYSTORE_PATH` unset the release build is simply **unsigned**: it fails at upload
rather than quietly shipping a debug key. Keep the keystore and its passwords wherever the rest of
the deployment's secrets live; losing it means the listing can never be updated again.

On iOS, `npm run native:prepare -- ios` writes `PrivacyInfo.xcprivacy` **and adds it to the Xcode
target** — Apple rejects a submission without one, and a manifest the project does not bundle is a
file nobody reads. It declares everything the privacy notice says the account holds — health and
fitness data, email address, name, user id, photos, and what the athlete writes to the coach (scan
S-125: it said health and fitness alone) — linked to the account, never used for tracking, plus the
one required-reason API this container uses. The store forms are filled in from this list. Check that list against the built
binary before each submission: it changes when a plugin is added. `ITSAppUsesNonExemptEncryption`
is declared false in `Info.plist` so the export-compliance question is answered once, in code,
rather than by hand at every upload.

## Testing on an iPhone without paying Apple

There is no iOS equivalent of the Android pilot APK: **every app that runs on an iPhone is signed**,
and only Apple issues the certificate. That is a policy wall, not a technical one, and it has exactly
two ways around it.

**The free one, for everything except Apple Health: add the site to the Home screen.** Safari →
`www.myono.it` → Share → *Add to Home Screen*. The manifest declares `display: standalone` and the
three `apple-mobile-web-app-*` meta tags are on every page, so it opens full screen with its own
icon and starts at `/dashboard`. Everything works except the health bridge, which does not exist in
Safari — and the card says *available in the app* rather than leaving a dead button. **For most
testing this is the answer**, and it costs nothing and expires never.

**Until 19/10 there was a free route for the container itself**: the workflow published the unsigned package to an
`ios-unsigned` prerelease, to re-sign with a free Apple ID (Sideloadly, AltStore). It lasted seven days and could not
have HealthKit. With TestFlight it was redundant, and Luca had it removed (*«toglilo adesso»*, DECISIONI 2026-10-19
(12)); the unsigned package is still built, as the input of `publish-testflight`.

**What actually closes the iOS gate is the Developer Program** (99 €/year): a real certificate, a
profile with HealthKit enabled, and TestFlight — which is not the App Store, just an emailed
invitation. Since 2026-10-19 the mobile workflow uploads to TestFlight: the next section.

## TestFlight (2026-10-19)

Asked by Luca once the Developer Program was paid for and his Mac turned out too old for the current
Xcode: *«GitHub, procedi col job»*. Nobody here needs a Mac — the workflow's `macos-15` runner is the
Mac.

**Two boxes since 22/11** (DECISIONI 2026-11-22 (11)): *Run workflow* from `main` has **android** (build, sign and publish
the pilot APK) and **testflight** (build, sign and upload to TestFlight). One box builds and publishes only that platform;
both do both; none builds and checks both, like a pull request, and publishes nothing.
A third field since 05/12, **nome**: the name this run gets in the list of runs (Luca: «rinominalo workflow storie»), so a
build is found by what it is for; empty, the run is called «Mobile validation», and so is every pull request's.

**How it works.** Running the `mobile` workflow by hand from `main` with **testflight** ticked builds
the same unsigned Release package, in the `native` job, **with Xcode 26** (the runner picks 16.4 by itself, and
App Store Connect refuses anything not built with the iOS 26 SDK: 409 on the first upload, 19/10); then
`publish-testflight` signs it and uploads it to App Store Connect, and TestFlight sends it to the
testers a few minutes later. The signing job does not check out the repository and runs no npm, no
Capacitor, no third-party action: only `security`, `codesign`, `altool` and `gh`. It is the only job
that sees the certificate, the profile and the App Store Connect key — the rule of the Android
keystore (scan S-020), and `mobile/tests/native-projects.test.mjs` reads it from the workflow.

**The status bar is the site's to leave free** (20/10): the container draws the page under the clock and the battery,
and the site gives the room back (`viewport-fit=cover`, `--safe-top` in `app.css`, DECISIONI 2026-10-20 (1)). A fix
there needs no new build.

**Two sentences for Health, although the app only reads.** `NSHealthShareUsageDescription` says what it reads;
`NSHealthUpdateUsageDescription` says it never writes. App Store Connect refuses an app with the HealthKit entitlement
without both (the other 409 of the first upload).

**A sentence for adding to Photos, and none for reading them** (16/11). The share card opens the phone's share sheet with
`navigator.share`, and inside the app that sheet belongs to the app: its «Salva immagine» writes to the photo library with
the app's permissions, and without `NSPhotoLibraryAddUsageDescription` iOS closes the app at the tap. Safari has its own,
which is why the same page saved from the browser. Only the add key: the app never reads the library (the photo picker
asks for nothing). Builds up to 55 do not have it, and nothing on the site can give it to them (DECISIONI 2026-11-16 (1)).

**Manual signing, on purpose.** Xcode's automatic signing would need no certificate made by hand,
but it wants an App Store Connect key with the **Admin** role inside the build, which is the job that
runs third-party code. Here the certificate and the profile are made once in the browser, and the key
only uploads: the **App Manager** role is enough.

**What the job checks before it signs**, each with its own sentence in the log: every secret is set;
the build is `app.myono.mobile` with a numeric build number; the profile is for
`TEAMID.app.myono.mobile`, carries **HealthKit** and **Associated Domains** (since 22/11, §92), and is an App Store one
(no device list). A profile without HealthKit signs without complaint, and the app would reach the
testers with the health card saying the data is unavailable — so after signing the job also reads
the entitlements back from the signed app: HealthKit, and `webcredentials:` with the host of the site the app opens, read
from the `capacitor.config.json` inside it. The keychain and the key are deleted from the runner even
when a step fails.

**The build number** is the workflow's run number (`MYONO_VERSION_CODE`, as on Android), written by
`npm run native:prepare -- ios` into the project: TestFlight refuses a second upload with a number
it already has, and Capacitor's template says 1.

**Not run yet.** The job was written on 2026-10-19 without a Mac and with the GitHub Actions minutes
exhausted: its first run is its test. What it can get wrong is in the log, step by step.

> **Dal 22/11 l'identificativo è `app.myono.mobile`** (ramo `mobile-myono`, DECISIONI 2026-11-22 (12)): per Apple e Google è
> un'app nuova, non un aggiornamento della build 55 (`app.‹nome-di-prima›.mobile`). I passi qui sotto valgono con i nomi nuovi; quello
> che si riusa e quello che si rifà è nella sezione «L'app nuova, dalla beta all'App Store e al Play Store».

### What Luca does, once

At [developer.apple.com](https://developer.apple.com/account) and App Store Connect, in a browser:

1. **The Team ID**: *Membership details*, ten characters.
2. **The App ID**: *Certificates, Identifiers & Profiles* → *Identifiers* → **+** → *App IDs* →
   *App*, explicit Bundle ID `app.myono.mobile`, the **HealthKit** and **Associated Domains** capabilities. Associated
   Domains served the return from the external connection until 2026-10-19; since 22/11 it is there for the passwords only
   (`webcredentials`, «No deep links» below, DECISIONI 2026-11-22 (13)), and the TestFlight job stops without it.
3. **The distribution certificate.** The request (CSR) is made on any Mac, however old: *Keychain
   Access* → *Certificate Assistant* → *Request a Certificate From a Certificate Authority*, saved to
   disk. Or with `openssl`:
   ```text
   openssl req -new -newkey rsa:2048 -nodes -keyout myono-dist.key -out myono-dist.csr \
     -subj "/CN=Myono Distribution/C=IT"
   ```
   Then *Certificates* → **+** → *Apple Distribution*, upload the CSR, download the `.cer`. Turn it
   into a `.p12` with a password: from Keychain Access, double-click the `.cer` and export the
   identity as `.p12`; or with `openssl` (`-legacy`, because the macOS keychain does not read the
   newer default):
   ```text
   openssl x509 -inform der -in distribution.cer -out myono-dist.pem
   openssl pkcs12 -export -legacy -inkey myono-dist.key -in myono-dist.pem -out myono-dist.p12
   ```
4. **The App Store profile**: *Profiles* → **+** → *Distribution* → *App Store Connect*, the App ID
   above, the certificate above. Made **after** HealthKit and Associated Domains are enabled on the App ID, or it lacks them.
5. **The app** in App Store Connect: *My Apps* → **+** → *New App*, iOS, name Myono, Bundle ID
   `app.myono.mobile`, any SKU.
6. **The upload key**: *Users and Access* → *Integrations* → *App Store Connect API* → **+**, role
   **App Manager**. The `.p8` downloads once; note the *Key ID* and the *Issuer ID*.
7. **In GitHub**, *Settings* → *Secrets and variables* → *Actions*. A **variable**
   `MYONO_IOS_TEAM_ID` (the Team ID is not a secret: it is in every signed app), and these
   **secrets**, names only here:
   `MYONO_IOS_CERT_P12_BASE64` (`base64 -i myono-dist.p12`), `MYONO_IOS_CERT_PASSWORD`,
   `MYONO_IOS_PROFILE_BASE64` (`base64 -i Myono_App_Store.mobileprovision`), `MYONO_ASC_KEY_ID`,
   `MYONO_ASC_ISSUER_ID`, `MYONO_ASC_KEY_P8_BASE64` (`base64 -i AuthKey_XXXXXXXXXX.p8`).
   Keep the originals wherever the other secrets live. Unlike the Android keystore, losing them is
   recoverable — revoke and make new ones — but the certificate and the profile **expire after a
   year**, and so does the upload until they are renewed.
8. **Run it**: *Actions* → *Mobile validation* → *Run workflow*, branch `main`, tick
   **testflight** (and **android** too if the APK must be republished).
9. **The testers**: App Store Connect → the app → *TestFlight*. Internal testers (up to 100, members
   of the team) need no review; external ones (up to 10,000, by email or public link) wait for Apple's
   Beta App Review on the first build, which asks for a demo account the reviewer can sign in with.
   **For now internal testers only** (Luca, 23/10: *«Per ora solo interni»*): no demo account, no review. The day
   external testers are wanted, the account is made first - fake data, invited like any other - and its login goes
   into App Store Connect's *Test Information*.
   The export-compliance question is already answered in `Info.plist`. **Each build lasts 90 days.**
10. **On the server**, Luca's call: `app.health.enabled=true` in `application-prod.properties` opens the health import to
    the testers' phones (`OPERAZIONI.md` §6.3; done on 19/10).

**The icon** is myono's official app icon since 09/11 (DECISIONI 2026-11-09 (3); the ring Luca delivered on 22/10 before
that), the same one the site puts on a home screen, and the app is called «Myono» (`appName`). `node tools/render-myono.mjs`
renders it full-bleed from `docs/lavoro/logo-myono/ufficiale/icona-rosa.svg`, and `python3 tools/build-icons.py` writes: for iPhone `mobile/assets/AppIcon-1024.png`
(1024×1024, no transparency), which `npm run native:prepare -- ios` puts in the asset catalog over Capacitor's logo; for
Android `mobile/assets/android-icons/`, five densities of the square, the round and the adaptive foreground, which
`npm run native:prepare -- android` copies over the template's, with the adaptive background set to the tile's dark
ground (`configureAndroidIcon`). Before 22/10 Android still had Capacitor's icon.

## L'app nuova, dalla beta all'App Store e al Play Store (22/11)

Chiesto da Luca il 22/11, con il ramo `mobile-myono`: *«come rigenerare tutti i certificati e poi come caricare su TestFlight
[...] e poi come finalmente fare la beta per esterni che poi ci servirà per essere approvati su Apple Store, e poi [...] i
passaggi che dovrò fare per Android per andare su Play Store»*. Sono i passi di Luca, su account che ha solo lui; i nomi
dei segreti sono quelli del workflow `mobile`, i valori non passano mai da una chat.

### iPhone: l'app nuova e TestFlight

> **Fatti il 22/11**, da Claude nel browser con l'accesso di Luca: l'App ID `app.myono.mobile` (Myono) con HealthKit e
> Associated Domains; il profilo «Myono App Store» con il certificato del 19/10 (scadono tutti e due il 19/10/2027); la
> scheda «Myono» su App Store Connect (SKU `myono-ios`, italiano); la chiave «Myono» (App Manager), con il `.p8` scaricato
> da Luca; la variabile `MYONO_IOS_TEAM_ID` su GitHub. Il passo 1 non è servito: la scheda della build 55 porta
> il nome di prima, e il nome «Myono» era libero. **Restano a Luca i sei segreti `MYONO_*` dell'iPhone** (passo 7): i valori non
> passano da Claude.

1. **Il nome «Myono» su App Store Connect.** Il nome di un'app è unico in tutto l'App Store, e la scheda della build 55
   (`app.‹nome-di-prima›.mobile`) lo tiene già. Prima di creare quella nuova si rinomina la vecchia (*App Information* → *Name*, per
   esempio «Myono vecchia»); una scheda mai mandata in revisione si può anche togliere (*App Information* → *Remove App*),
   ma solo quando i tester sono passati alla nuova.
2. **L'App ID** `app.myono.mobile`, con le capacità **HealthKit** e **Associated Domains** (passo 2 di «What Luca does,
   once»; Associated Domains per le password, §92).
3. **Il certificato di distribuzione** è della squadra, non dell'app: se quello del 19/10 non è scaduto (dura un anno) si
   riusa il suo `.p12`; altrimenti se ne fa uno nuovo (passo 3).
4. **Il profilo App Store** si rifà per forza: è legato all'App ID. Fatto **dopo** aver acceso le due capacità (passo 4).
5. **La scheda nuova** in App Store Connect: *New App*, iOS, nome Myono, Bundle ID `app.myono.mobile` (passo 5).
6. **La chiave di App Store Connect è nuova**, chiamata «Myono» (*Users and Access* → *Integrations* → *App Store Connect
   API* → *Team Keys* → **+**, ruolo **App Manager**; passo 6 di «What Luca does, once»): il `.p8` si scarica una volta sola,
   e si annotano *Key ID* e *Issuer ID*. Quella del 19/10 andrebbe ancora, perché è della squadra e non dell'app, ma porta il
   nome di prima, e il nome di prima non deve comparire in niente di nuovo (Luca, 22/11). La vecchia si revoca con la pulizia
   della build 55 (`DA-FARE.md` §89), insieme al resto del nome di prima, e non prima.
7. **I segreti su GitHub con il nome nuovo**: GitHub non rinomina un segreto e non ne mostra il valore, quindi si
   ricreano incollando di nuovo i file. La variabile `MYONO_IOS_TEAM_ID`; i segreti `MYONO_IOS_CERT_P12_BASE64`,
   `MYONO_IOS_CERT_PASSWORD`, `MYONO_IOS_PROFILE_BASE64` (il profilo nuovo), `MYONO_ASC_KEY_ID`, `MYONO_ASC_ISSUER_ID`,
   `MYONO_ASC_KEY_P8_BASE64` (la chiave nuova del passo 6). Per Android `MYONO_KEYSTORE_BASE64`, `MYONO_KEYSTORE_PASSWORD`,
   `MYONO_KEY_ALIAS` (`myono`) e `MYONO_KEY_PASSWORD`. Quelli `‹NOME_DI_PRIMA›_*` e la variabile `‹NOME_DI_PRIMA›_IOS_TEAM_ID` li ha cancellati
   Luca il 22/11, prima della pulizia del §89: da quel giorno il workflow `mobile` di `main`, che li legge, non pubblica
   finché `mobile-myono` non è unito. I file da cui erano fatti restano a Luca, se mai servissero.
8. **La build**: il ramo `mobile-myono` unito a `main`, poi *Actions* → *Mobile validation* → *Run workflow* da `main`
   con **testflight** spuntato, e **android** per l'APK del pilota (una spunta sola costruisce solo quella piattaforma;
   servono i minuti di GitHub Actions: la build iPhone costa dieci volte).
9. **I tester interni** si invitano di nuovo nella scheda nuova (*TestFlight* → *Internal Testing*). Ognuno installa l'app
   nuova, accede, dà di nuovo i permessi di Salute, e **cancella la vecchia a mano**: un identificativo nuovo non arriva
   come aggiornamento. **La build 55 smette di funzionare con l'unione del ramo** (Luca, 22/11: *«di perdere l'app vecchia non
   mi frega»*): sul ramo il server non riconosce più il marcatore, il plugin, i cookie e il dominio di prima (DECISIONI
   2026-11-22 (14)), quindi si unisce quando si può lanciare subito la build nuova.
10. **Dopo**: via `www.‹nome-di-prima›.it` da Railway e dai DNS di Aruba, la scheda, l'App ID e la chiave vecchi su Apple, e si
    può accendere l'obbligo di passare da Cloudflare (`OPERAZIONI.md` §10ter, passo 8).

### iPhone: la beta per esterni (TestFlight External Testing)

La beta esterna è il passo prima dell'App Store: fino a 10.000 tester con un invito per email o un link pubblico, e la
**Beta App Review** di Apple sulla prima build (di solito uno o due giorni; le build dopo, della stessa versione, spesso
passano da sole).

1. **Un account dimostrativo** per chi fa la revisione: un atleta finto (dati inventati, nessuna persona vera), attivato a
   mano come i tester, con qualche allenamento così le pagine non sono vuote. La sua email e la password vanno in
   App Store Connect, non in una chat.
2. **Le informazioni del test** (*TestFlight* → *Test Information*): cosa provare, l'email per i commenti, l'indirizzo
   dell'informativa (`https://www.myono.it/privacy-policy`), e l'account dimostrativo in *Beta App Review Information*.
3. **Un gruppo esterno** (*External Testing* → **+**), la build, e *Submit for Review*. Approvata, si invita per email o si
   accende il link pubblico.

### iPhone: la revisione per l'App Store

Si prepara nella scheda *App Store* della stessa app, con la build già passata da TestFlight:
- **le schermate**: iPhone da 6,9" (1320 × 2868). Dal 02/01 l'app è solo per iPhone (`TARGETED_DEVICE_FAMILY = 1`,
  `prepare.mjs`), quindi quelle dell'iPad non servono: un iPad la apre come app per iPhone;
- **la versione**: quella della scheda, scritta a mano in `mobile.yml` (`MYONO_VERSION_NAME`, 1.0 dal 02/01; prima
  `0.1.<run>`). Una build si sceglie per una versione solo se coincidono, e pubblicata la 1.0 Apple non ne prende altre:
  la scheda dopo (1.1) cambia quella riga. Il numero di build è quello del run;
- **la descrizione**, le parole chiave, la categoria (*Salute e fitness*), l'indirizzo di assistenza
  (`https://www.myono.it/assistenza`, pubblica dal 02/01) e quello dell'informativa;
- **la privacy dell'app** (*App Privacy*): i dati raccolti e perché - salute e fitness (letti da Salute: passi, calorie
  attive e a riposo, sonno, battito a riposo e HRV dal 09/12, allenamenti), dati di contatto (l'email), contenuti dell'utente
  (le foto, lette e buttate) -, legati all'account, per le funzioni dell'app, mai per pubblicità né per tracciare;
- **la classificazione per età**, il prezzo (gratuito), e l'account dimostrativo con una nota che dice cosa fa
  l'integrazione con Salute.

**Fatto il 02/01 per la revisione** (DECISIONI 2027-01-02 (2)-(5)): senza accesso l'app apre la sua schermata e non la
vetrina; l'iscrizione chiede un sì a parte per OpenAI; dentro l'app nessuna frase dice «beta» e nessuna nomina Android; il
percorso dei tester è spento; la schermata di avvio è la nostra e non quella di Capacitor (`mobile/assets/splash`, anche su
Android). **Resta aperto, per decisione di Luca**: i piani dentro l'app («Prova Pro», «è nel piano Pro», la pagina con
«l'abbonamento arriva presto»).

**Le regole di Apple che ci riguardano, da guardare prima di mandarla:**
- **niente acquisti fuori dall'App Store**: un'app che mostra piani a pagamento (il Pro; fino al 24/11 anche il Premium) con un prezzo e un modo di
  pagare che non è l'acquisto nell'app viene rifiutata (3.1.1). Oggi i pagamenti non ci sono (sono segnaposto); il giorno che
  ci saranno, sull'iPhone passano dagli acquisti di Apple o non si mostrano;
- **non un sito in una cornice** (4.2): un'app che carica il sito deve dare qualcosa in più, e qui sono la lettura di Salute
  e la corsa con il GPS in sottofondo; si dice nelle note per la revisione;
- **la cancellazione dell'account dall'app** (5.1.1): c'è, in «Privacy»;
- **i dati di Salute** non vanno a pubblicità né a terzi che non servono il servizio, e l'informativa lo dice (5.1.3);
- **consigli di salute**: il coach dà indicazioni di allenamento e alimentazione, non diagnosi; la descrizione non deve
  promettere risultati medici.

### Android: il Play Store

1. **L'account sviluppatore Google Play** (25 $ una volta, con la verifica dell'identità). **Un account personale nuovo deve
   fare un test chiuso con almeno 12 tester per 14 giorni di fila** prima di poter chiedere la pubblicazione: si conta dal
   primo giorno, quindi conviene partire presto.
2. **L'app nella Play Console**: *Crea app*, nome Myono, gratuita; il nome del pacchetto `app.myono.mobile` si fissa con il
   primo caricamento e non cambia più.
3. **La chiave**: una chiave di caricamento (`keytool -genkeypair -v -keystore myono-upload.jks -alias myono -keyalg RSA
   -keysize 2048 -validity 10000`), tenuta dove stanno gli altri segreti; con la *Firma dell'app di Google Play* (accesa di
   default) Google tiene la chiave vera, e una chiave di caricamento persa si rifà. Su GitHub i segreti `MYONO_KEYSTORE_BASE64`,
   `MYONO_KEYSTORE_PASSWORD`, `MYONO_KEY_ALIAS`, `MYONO_KEY_PASSWORD`.
4. **Il formato**: il Play Store vuole un `.aab` (Android App Bundle), e oggi il workflow fa solo l'`.apk` del pilota. Il
   lavoro che costruisce e firma l'`.aab` è di Claude, quando si arriva qui (`DA-FARE.md` §89).
5. **La scheda del negozio**: descrizione, icona 512 × 512, immagine in evidenza 1024 × 500, schermate del telefono,
   l'indirizzo dell'informativa.
6. **I moduli della Play Console**: la classificazione dei contenuti; il pubblico (adulti); la **sicurezza dei dati** (le
   stesse risposte della privacy di Apple); l'accesso all'app (l'account dimostrativo); la **dichiarazione dei permessi di
   Health Connect** (ogni permesso di lettura chiesto, con il perché: senza approvazione l'app non può leggerli - passi,
   calorie attive e totali e metabolismo basale, sonno, allenamenti con distanza, battito, potenza, cadenza e dislivello, e dal 09/12 battito a
   riposo e variabilità del battito, `READ_RESTING_HEART_RATE` e `READ_HEART_RATE_VARIABILITY`: il perché è lo stesso, il
   coach li usa per i consigli); il
   **servizio in primo piano per la posizione** (la corsa), con un breve video che lo mostra; e la dichiarazione delle app
   di salute.
7. **I test**: *Test interno* (fino a 100 persone, subito), poi *Test chiuso* con i 12 tester per 14 giorni, poi la richiesta
   di accesso alla *Produzione* e la revisione di Google (qualche giorno).

## No deep links

Until 2026-10-19 the app had verified links (Android App Links, iOS Associated Domains) and the
app's own URL scheme, with `@capacitor/app` and `@capacitor/browser`: they carried the external workout
service's authorization back into the app. That connection left the application (`docs/DECISIONI.md`, 2026-10-19 (9)),
and they went with it, together with `native-oauth.js` and the server's `/.well-known/assetlinks.json`
and `/apple-app-site-association`. The only plugin the app carries is `@myono/health`; a new deep link
needs its own decision.

**The passwords are not links** (22/11, `DA-FARE.md` §92, DECISIONI 2026-11-22 (13)). iOS offers to save and fill a site's
password inside an app only when each names the other: the app asks for Associated Domains with
`webcredentials:www.myono.it` (the host of `MYONO_APP_URL`, in `prepare.mjs` and in the TestFlight signature), and the
server answers `/.well-known/apple-app-site-association` with `{"webcredentials":{"apps":["X83GFRVSRX.app.myono.mobile"]}}`
(`AppAssociationController`, `app.mobile.apple-app-id`), public and without a redirect. No `applinks`: the site's links
still open in the browser. Android's half, `/.well-known/assetlinks.json`, waits for the signing key (§64).

The new mobile workflow installs the locked npm tree, audits it, generates each platform, runs JS
tests, compiles Android with lint and compiles iOS for the simulator without signing. The existing
Java workflow must also pass. Generation alone does not validate Swift/Kotlin compilation or
HealthKit/Health Connect behaviour. The `xcode` tooling dependency uses an explicit `uuid` 11.1.1
override to remove the vulnerable legacy version; its UUID generation is covered by a test. Since
2026-11-02 `glob` 14.0.3 and `minimatch` 11.0.4 are overridden too: `@capacitor/cli` 8.5.2 pulls them through `rimraf`
6.1.3 at versions with two moderate advisories (GHSA-3g3m-2fjr-6pw4, GHSA-g3hv-75wg-m249), and `npm audit` stopped the
workflow before any build; `npm audit fix --force` would have downgraded the CLI to 4.8.2. Checked: the audit is clean, the
JS tests pass and `rimraf` still deletes by pattern. When the locked `rimraf` moves to a glob without advisories the two overrides go.
**2026-12-01**: the same stop again (run 128), on two new advisories: `glob` up to 14.0.5 (GHSA-qxr8-q827-836c, moderate)
and `cross-spawn` 7.0.0-7.0.6 (GHSA-ghv9-86vm-4v8m, critical, command injection on Windows only), which `@capacitor/cli`
pulls through `@ionic/utils-subprocess`. Overrides moved to `glob` 14.0.6 and `cross-spawn` 7.1.2 (same repository and
maintainer as before; 7.1.2 is three days old, accepted because the advisory is critical and the build runs on Linux and
macOS anyway). Checked: audit clean, the 194 JS tests pass.
**2026-12-02**: stopped again (run of 0.1.131, iOS job), on new high advisories for `minimatch` 7.4.0-11.0.7 (three,
among them GHSA-cf2h-pxjq-68xw) and `tar` up to 8.0.1 (about twenty, symlink escapes and PAX parsing, among them
GHSA-mhqm-9wj8-w7r4). `minimatch` moved to 11.0.10. `tar` has no fixed 7.x, so the override is **`tar` 8.0.5, a major
version above the `^7.5.3` that `@capacitor/cli` 8.5.2 asks for**: the CLI only calls `tar.extract({ file, cwd })` (its
templates in `util/template.js`, the SPM template in `util/spm.js`), which 8.x keeps, and 8.x needs Node 22, which both
workflows use. Checked: audit clean, the five templates the CLI ships extract with 8.0.5, `native:prepare` generates
Android and iOS, the 194 JS tests pass. When `@capacitor/cli` itself moves to `tar` 8 the override goes.
**2026-12-30**: stopped again (PR #508, Android job), on new advisories for `tar` up to 8.2.0 (high, among them
GHSA-2h56-6pjq-xv8m and GHSA-qxp6-2fh7-hvwj) and `minimatch` 11.0.0-11.0.24 (moderate). Overrides moved to `tar` 8.2.3 and
`minimatch` 11.0.31. Checked the same way: audit clean, the five CLI templates extract, `native:prepare` generates Android
and iOS, the 368 JS tests pass.
**2026-12-31**: stopped again (PR #516, both jobs), on new moderate advisories for `glob` 9.2.0-15.0.13 (among them
GHSA-c2rc-mfgr-7g6v and GHSA-w4g8-mp59-hhc3), which have no fix in 14.x. The override moved to **`glob` 15.0.20, two majors
above the `^13.0.3` of `rimraf` 6.1.3**; `rimraf` 6.1.7 asks for glob 15 itself. Checked: audit clean, `rimraf` still deletes by
pattern, `native:prepare` generates Android and iOS, the 373 JS tests pass. Third-
party workflow actions use full commit SHAs (annotated with their release tag) rather than mutable
tags.

## User flow and data contracts

Connections shows the card only when the main flag is enabled. The native app exposes a read-only
bridge version 1. `status()` checks availability without prompting and **declares what this bridge
can do**: `reads` lists the readings it supports and `canOpenSettings` says whether it can open the
store's own screen. The page used to ask the object which methods it had, which answers "does a
function with this name exist" rather than "can this phone read sleep" — two different questions
from the day the two stores stopped doing the same things. A container older than the field does not
send it and the page falls back to method presence, which is why it is an extra field and not a
change.

The card's wording follows the store, not the server. The server cannot know which phone is looking
at the page — the User-Agent says whether it is the container, not what is inside it — so it sends
both versions and the script picks once the bridge has identified itself. "Open Health Connect" on an
iPhone points at a screen that does not exist, and a wrong instruction costs more than a missing one
because it gets followed. `readSteps({windows})` and
`readWorkouts({window})` are driven by **one command**: the card carries a single row and a single
button, which reads steps first and then workouts against the same ticket. The card reports the two
readings separately — `Steps: 7 · Workouts: 0`, or `Workouts: not read (CODE)`, and for the
`UPDATE` code the method names the bridge actually exposes, which is the one question the server's
request log cannot answer because the failing call never leaves the device; a workout that started
inside the window but has not ended yet is counted, not imported, and shown as
`Workouts: 2 (not finished yet: 1)` — because a single
outcome said "updated" over zero workouts and gave the athlete no way to tell "the phone had none"
from "we never asked": reported as *"gli allenamenti non vengono presi"*, and answering it needed the
server's request log. A workouts failure no longer discards the steps result. **Until 2026-10-20 every read
also presented a confirmation of ours** («Conferma accesso ai dati salute») before touching the health
store, so an already granted OS permission could not be exercised silently by later JavaScript from the
trusted origin. It is gone, by decision (Davide and Luca, 20/10: *«Non deve apparire un pop-up ogni volta
che importiamo un dato. Una volta che l'utente ha consentito, i pop-up rimangono in vigore per sempre»*):
with the reading on opening it was four prompts at every sync. What asks now is the system - the Health
sheet, the Health Connect screen - once per data type, and again only for a type never asked. The price,
written down: JavaScript running on the trusted origin can read what the athlete has already granted
without a prompt; the gates left are the origin check in the plugin, the consent kept by the server and
the OS permission.

**The heart rate of a workout, and the brand of the app that recorded it (2026-12-05, Luca: «Battito e grafici da Salute
strada A», «Etichetta myono+salute o myono+garmin, myono+suunto ecc»).** Each workout row may carry `brand`, a key from a
closed list (`garmin`, `suunto`, `polar`, `coros`, `wahoo`, `apple_watch`, `strava`, `zwift`) that the plugin derives from the
recording app's bundle id or package; the id itself never crosses the bridge (scan S-164). The server answers a batch with
`series`, the ids of the workouts still without a measured series, newest first, three at most; the page then calls
`readHeartRate({start, end})` for each, one at a time like every other read, and posts the result to `/api/health/series`.
The plugin returns averages over five seconds or more, at most 3,600 points (`HKStatisticsCollectionQuery` with
`.discreteAverage` on iPhone, `HeartRateRecord` pages summed per step on Android), from every app that wrote heart rate in
the workout's time span. `status` lists `heartRate` among the reads; an app built before does not, and the page asks nothing.
No new permission: heart rate was already among the workout types.

> **[13/12/2026]** Every series, not only the heart rate (Luca: «tutti quei grafici [...] da Salute o da Health Connect»,
> from any device). `readWorkoutSeries({start, end, ask, externalId})` returns `offsets` and nine parallel lists that may hold
> nulls - `heartRate`, `speed` (m/s), `cadence` (both feet, or rpm on a bike), `power`, `altitude`, `distance` (cumulative),
> `groundContact`, `verticalOscillation` (mm), `strideLength` (m) - with the same five-second step and 3,600 points. Every
> source is read; where several wrote the same type, the app that recorded the workout wins. The height comes from the
> workout's route, read on the device: no coordinate crosses the bridge. `status` lists `series`; the page falls back to
> `readHeartRate` on an older app, and posts what it found even when it is nothing, so the server logs it. Android asks
> `READ_SPEED` once; the route permission needs connect-client 1.2, so on Android the height rarely comes yet.
> DECISIONI 2026-12-13 (5).

> **[23/11/2026]** One sheet, not four: each read carries the list of everything this sync will ask (`ask`, only what is
> consented and switched on), and the plugin asks the system for its own types together with those (`askedTypes` on iOS,
> `alsoAsked` on Android), so the first read opens one Health sheet or one Health Connect screen with everything. And steps
> and sleep are read in the order of `readOrder`, the one finished longest ago first, from instants kept on the phone
> (`localStorage`, `myono-health-done`; a read the phone stopped because the page changed is not marked): a sync interrupted
> by a page change starts again from what it did not finish; and each reading redraws the Home as soon as it is on the
> server, steps first, without waiting for the sleep. On Davide's first sign-in the four sheets came one at a time,
> a page change stopped the read between them, and the sleep never arrived. DECISIONI 2026-11-23.

Browser users can inspect or erase
existing imports, but cannot read a phone's health store: the page says so instead of showing them a
button, and says it from the server rather than after a script has run.

Consent is a single explicit answer covering both readings, recorded when it is given rather than
when data arrives: the first tap opens a confirmation that names both, and `POST /api/health/consent`
writes `health_consents` for both scopes without reading anything. A checkbox that only enables a button
is evidence of nothing, and article 7(1) asks the controller to be able to demonstrate consent.

> **[25/10/2026]** Superseded: there is one consent per reading now (steps, calories, sleep, workouts), each given from its
> switch in «I tuoi consensi» with its own dialogue (`POST /consensi/{lettura}/consenso`); the calories have their own
> scope (V175) and their yes also covers the steps. `POST /api/health/consent` is gone, «Sincronizza» asks nothing and
> reads only what is consented and switched on - `POST /api/health/context` lists it in `reads`, and answers
> `409 CONSENT` when there is nothing. DECISIONI 2026-10-25 (6).

**The kept consent is the gate of every read** (taglio 9, D6, 27/09/2026). The uploads still assert
`consent: true` in the body, and that assertion is no longer believed: `POST /api/health/context`
answers `409 {"code":"CONSENT"}` unless the three consents are there, to the text of today, and each
upload's first statement updates its scope's row (`HealthConsentRepository.readUnderConsent`,
`UPDATE … WHERE text_version >= TEXT_VERSION`) - no row, the same 409 and nothing written. Until then
an upload *wrote* the consent when it was missing (an upsert), so the home left open in the app, back
in the foreground after the athlete had withdrawn on another device, read the phone and gave the
consent back; and the quick link that grants the phone's permission started a read without the
confirmation. The script reads the 409's body before anything else: `CONSENT` means «ask again»
(the page stops believing it was agreed, the next tap opens the confirmation, the reading on opening
does not start), anything else is a stale read. A page drawn before this release reads every 409 as
`SESSION`: it says the session expired and writes nothing. **Whoever erases takes the consents first**
(`PhoneImports.eraseAll`, and «Ricomincia da zero» with `health_consents` at the head of its list): an
upload in flight holds its consent's row, so the erasure waits for it and then takes what it wrote.
The other way round, a `DELETE` of the steps did not see an upload not yet committed, and its rows
stayed under a consent withdrawn.

**The consent remembers which text it answered** (`health_consents.text_version`, V112;
`HealthConsentRepository.TEXT_VERSION`). Version 1 said steps and sleep did not reach the AI coach,
and they did (scan S-130); version 2 says they do, and names the provider; version 3 (2026-10-20) names the
active and resting calories of each day. **Version 2 still counts** (`STILL_VALID_FROM`): version 3 only added a
data type, and a new data type is asked with its own system permission, not with the whole consent again. A consent given to a
version older than that (version 1) is not a consent to this one: the card asks again (inside the app its status line says so; the
home says nothing - two attempts there were removed on 2026-10-20, Luca: «Deve sparire il messaggio»), the
automatic reading on opening waits for the answer, and until then steps and sleep stay out of the coach's prompt - the query that
reads them for the coach checks the version itself. The first date stays beside the new answer
(`renewed_at`): it is the consent the earlier reads were made under. The version is raised by whoever
changes what the athlete agrees to, not for a comma.

The reading also starts on its own when the application is opened. That lives on the home page, not
on Connections — nobody opens the app to visit Connections — as a hidden root plus the same script.
It runs only inside the container, only when consent is already recorded, and only when the most
recent read (`health_consents.last_read_at`, V92) is older than a minute - that is, every time the app is opened
(since 2026-10-20, Davide and Luca: «La lettura ovviamente deve farla ogni volta che un utente apre l'app»; it was
fifteen minutes, and the minute is only the margin against two reads of the same opening and the server's twelve
requests a minute); it also re-checks on
`visibilitychange`, which is what returning from the background looks like to a WebView. The manual
button ignores the window. **And the Home shows what it read** (07/11, Luca: *«refreshare l'app per vedere i dati
aggiornati»*): an automatic read that brought steps, sleep or workouts asks `window.myonoRidisegnaQui()` (`app.js`) to
fetch the page again and swap it in place, like a command that stays on the page - no animation, the scroll where it was,
and never over a sheet, a field being typed in or a request in flight (`myonoLavoroInCorso`, the pull-to-refresh check:
it retries every two seconds for a minute). The redrawn Home carries the new last read, so it does not read again. **Nothing is read while the application is closed**: no `WorkManager`, no
`BGTaskScheduler`, no silent notification, no polling.

### Steps

1. `POST /api/health/context` uses the existing session and CSRF protection. It creates a ten-minute
   ticket bound to the account/session and seven calendar-day windows in the profile time zone.
2. Native code requests step-read access and reads at most seven platform aggregates. Since the evening of 2026-10-20
   the day's calories are a read of their own (`readEnergy`), with their own system permission like steps and sleep
   and the same windows; the page joins them to the step days before posting. No raw
   sample crosses the bridge. HealthKit does not disclose read denial, so an absent aggregate stays
   absent and is never converted to a successful zero.
3. `POST /api/health/steps` accepts at most seven unique ticket dates and strict integers from 0 to
   200,000. The server owns tenant, zone, periods and observation time. Batch upsert is idempotent by
   `(user_id, provider, day)` and rejects older observations; Apple and Google rows are never summed.
   **Since 2026-10-20 each day can carry the day's calories** (V168): `activeKcal` (0-20,000) and `basalKcal`
   (0-10,000), the platform's own sums over the same window (iOS `activeEnergyBurned` / `basalEnergyBurned`, Android
   `ActiveCaloriesBurnedRecord` / `BasalMetabolicRateRecord`). They are asked for with the steps but are not needed to
   read them: denied, or sent by an older app, they are absent - null, never zero - and a reading without them leaves
   the ones already stored. They are asked like steps and sleep: the system's sheet for the two types, the first time only. The home's «Bruciate» tile and the food monitor use them (`docs/DECISIONI.md`
   2026-10-20 (2)).
4. Nothing in the API reads the history back. Connections is drawn by the server - a tile with the last day,
   and the last fourteen rows of each reading in «I dati letti» - and after a successful read the page script
   asks `GET /connections/phone-fragment` for the block of what was read and swaps it in. The two `GET`s
   (`/steps`, `/sleep`) and `DELETE /api/health/imports` are gone since 27/09/2026 (T9-D7, Luca: *«Ok togli le
   api salute»*): after taglio 9 no page called them, and no native code ever had; they answer 405 and 404.
   Erasure is the page's form - see **Erasure** below.

Steps are shown on Connections and, since 2026-09-21, as a tile on the home — the most recent
imported day, with its source named and its date when it is not today. Since 2026-09-26 (mock 01)
the tile sits in «I tuoi numeri», the section straight after the readiness card, in a single grid
that renders whenever there is any figure to show. It used to be a fragment included twice - inside
the load grid, and again on its own when that grid was absent - because the load grid only rendered
with training data (`summary.hasData()`), and steps come from the phone, not from training: drawing
the tile only inside it hid it from exactly the athlete who had just imported steps and had no
workouts yet. One grid with a condition on each tile keeps that closed. Since 2026-09-21 they also
reach the coach (`RecoveryFacts`: the last full day and the average of the week), and so the model provider; they do
not feed readiness or training load, and they are never added to the training-spend figure beside
them. Until 2026-09-24 this page, the privacy policy and the consent question all said they did not
reach the coach (scan S-130): the texts now say they do, and a consent given to the old text is asked
again - see the consent paragraph above.

### Sleep

1. The same context returns seven **night** windows, which are not the step windows: a night runs
   from 18:00 the evening before to 12:00 and is labelled with the day the athlete woke up. Read
   inside a calendar day instead, every ordinary night would be split at midnight — three hours
   yesterday and four today, and neither row is anybody's sleep. Eighteen hours is under the 26-hour
   ceiling the native reader accepts, so the same window parser reads them.
2. `readSleep({windows})` asks Health Connect for `SLEEP_DURATION_TOTAL` per window: **one number
   per night**, never samples. Since 2026-12-15 the night also carries its **stages**, read on both phones with one rule:
   every minute of the window takes the strongest stage written on it (deep and REM over awake, awake over core, core over a
   sleep with no stage), awake at the two ends is dropped, and the night goes as at most 240 stretches of minutes from the
   window's start (`AWAKE`, `REM`, `CORE`, `DEEP`; Health Connect's light and sleeping are `CORE`). A list that does not hold
   is left out by the page, and the night keeps its minutes. `POST /api/health/sleep` takes at most seven nights
   of 0–1200 minutes, upserted by `(user_id, provider, day)` like steps.
3. Sleep is shown — on Connections (a tile with the twelve-month average, the last fourteen nights in
   «I dati letti»; the table went with taglio 9), a tile on the home — and, like steps, it reaches the
   coach since 2026-09-21 (the last night and the average of the week), and so the model provider. It
   does not feed readiness or training load: the daily check-in already asks the athlete how they
   slept, measured and declared are two answers to one question, and a score that added them could no
   longer say which it was reporting. The coach is told the same.
4. **The permission has to be declared, or none of this runs.** `READ_SLEEP` was missing from the
   plugin's `AndroidManifest.xml`: Health Connect never grants a permission an app has not declared,
   so the request came back without it, every `readSleep` ended in `PERMISSION`, and the page
   swallows that on purpose — sleep must not block steps and workouts. Nothing failed anywhere
   visible; the nights table was simply always empty, which looks exactly like a phone that records
   no sleep. The test now derives the required permissions from the plugin source instead of listing
   them, so a record type added to the Kotlin cannot go undeclared again.
5. **iOS does the same three things by hand**, because HealthKit has no aggregate for sleep: it
   returns one category sample per stretch. The reader keeps only the `asleep*` values (`inBed` is
   lying in bed reading and `awake` is having woken up — summing them inflates every night), merges
   overlapping stretches before adding them up (a watch and a phone writing the same night would
   otherwise count it twice: seven hours or fourteen), and clips each stretch to the window so a
   long sleep is not attributed whole to two nights.

### Resting heart rate and HRV (2026-12-09)

1. `readHeartDays({windows, ask})` uses the step windows (calendar days) and returns, per day, the platform's average of
   each value: iOS `restingHeartRate` and `heartRateVariabilitySDNN` with a `.discreteAverage` statistics query per window
   (`errorNoData` is an empty day, not a failure); Android the `RestingHeartRateRecord.BPM_AVG` aggregate and the mean of the
   `HeartRateVariabilityRmssdRecord` records, which have no aggregate, read a page at a time up to 5,000 per day. No sample
   crosses the bridge. A value outside 25-130 bpm or 1-300 ms is dropped on the phone; a day with neither is not sent.
2. **The two HRVs are not one measure**: HealthKit's is SDNN, Health Connect's RMSSD. `provider` says which, and the server
   keeps them apart (`health_heart_days`, V278, one row per day and provider).
3. `POST /api/health/heart` takes at most seven unique ticket dates, integers only, under the heart consent (`heart`) and its
   switch; the latest reading wins without erasing a value it did not carry. The values reach the coach (`RecoveryFacts`,
   each with the athlete's own average) and not readiness. Android declares `READ_RESTING_HEART_RATE` and
   `READ_HEART_RATE_VARIABILITY`; the Play Console Health Connect declaration must list both. Older apps do not have the
   method: the page reads `reads` from `status` and skips it (`docs/DECISIONI.md` 2026-12-09 (5)).
4. **Since 2026-12-15 the day also carries twelve bands of two hours from its midnight**, the lowest and highest heart rate of
   each (iOS a `HKStatisticsCollectionQuery` with `.discreteMin` and `.discreteMax`, Android `aggregateGroupByDuration` with
   `BPM_MIN` and `BPM_MAX`), an empty place where nothing was read, 25-250 bpm. The heart rate (`heartRate`, `READ_HEART_RATE`)
   is asked with the day. The home's «Battito» and `/salute/battito` draw the last twenty-four hours from them (V292); without
   a new app the tile says «—» (`docs/DECISIONI.md` 2026-12-15 (15)).

**Every reading works the same on iPhone and on Android** (Luca, 15/12: *«sempre tutto deve funzionare uguale da iPhone ad
Android»*): a new reading of the phone is written on both, with the same rule and the same shape to the page, or says where and
why not. `native-projects.test.mjs` holds each pair.

### Workouts

1. The same context also returns an absolute 30-day workout window. **A session is imported only
   once it has ended**: start and end both inside the window, enforced identically by the native
   reader, the browser validator and the server. One still running would arrive with half its
   duration and distance and would then have to be corrected; it comes whole at the next reading.
   Sessions that started inside the window but have not ended are counted and reported to the
   athlete rather than dropped in silence — the reader queries one day past the window end purely so
   that they can be counted, since what is never read cannot be reported. The native boundary
   revalidates that range and reads at most 500 sessions in the foreground. Android consumes Health Connect
   page tokens; iOS asks for one sentinel row beyond the cap. A further page fails closed as
   `truncated` instead of silently presenting an incomplete import as success.
   **The automatic read asks for the last 7 days**, like steps and sleep (27/11, `recentWorkoutWindow` in `health-sync.js`): the whole 30 days at
   most every half hour (`FULL_EVERY_MS`, it can take minutes), and in between - every opening, every return to the
   foreground, every five minutes with the Home open - the last seven days, inside the server's window. Until
   then the reads in between skipped workouts, and a Garmin session that had just reached Apple Health waited for the button.
   Both native readers already accept any window inside the 31 days, so no new app is needed.
2. HealthKit requests workout, energy, distance, heart-rate, step/stroke and supported running or
   cycling metric types. Health Connect requests exercise plus summary metric types. Neither platform
   requests routes, write or background permissions, and the health reads ask for no location. Optional
   denials result in missing fields rather than fabricated zeros. (Since 2026-10-10 the app declares the
   foreground location for a different feature, the live run: see «The live run» below.)
3. Each result contains the provider record ID, start/end, normalized sport and
   the available summary metrics: active duration, distance, average/max heart rate, average/max
   power, cadence, elevation and calories - and, since 2026-09-25, the laps (point 7). On iOS 15 the deprecated workout totals still provide
   distance/calories; associated statistics require iOS 16+, and cycling power/cadence iOS 17+. Since 2026-10-20 the
   calories on iOS 16+ are the workout's active plus resting statistics: `totalEnergyBurned` arrived empty on recent
   iPhones, and workouts from Apple Health had no calories. Android sends the same total, from `TotalCaloriesBurnedRecord`
   (permission `READ_TOTAL_CALORIES_BURNED`), with the active calories as a fallback: it sent the active ones only, and the
   server took the resting minutes off them, so the same walk counted less than on an iPhone. The two plugins also show
   the same sentence before each read (`mobile/tests/native-projects.test.mjs` keeps both in step).
4. JavaScript validates provider/version, uniqueness, the ticket window, duration and every
   type/range, then copies only known fields. Since 2026-09-24 the plugins no longer read the source
   application or the modification time, and the page drops them if an older plugin still sends
   them: the server kept them for nothing (scan S-164), and which app or watch an athlete uses is
   data not to ask for. (A yes/no «already in the phone's day», `inThePhoneDay`, lived for one day on 2026-11-20 and was removed with V244: `DECISIONI.md` 2026-11-21.) It sends groups of at most 100;
   `POST /api/health/workouts` repeats strict validation under a 64 KiB per-request cap. The server
   derives tenant, pace and TRIMP, normalizes sport/cadence and enters the same provider-neutral
   activity path used by `.FIT` files.
5. Re-reading the bounded window is intentionally idempotent by `(user_id, provider, external_id)`;
   replayed ids publish no business event, while a real merge publishes only `ActivityChangedEvent`.
   **A replayed id is not skipped whole since 2026-09-24**: its values fill what the stored
   observation lacked - the power and cadence read only after a permission granted later, or written
   by the watch app minutes after the session - and never rewrite what it had, on the observation
   and on the workout alike (`ActivityService.fillGaps`, the merge's own rule). One query reads the
   batch's stored observations; an id sent again unchanged, nearly every sync, writes nothing, and
   one that filled a gap publishes `ActivityChangedEvent`. Asked for as *«quando ci sono o si
   ricevono dopo si fa il solito merge dei dati»*, *«anche da kit e health»*.
   Import and erase take a PostgreSQL transaction advisory lock for the account/provider, and the
   database also enforces one provider observation per canonical activity. No background cursor or
   native cache exists. Imported workouts become ordinary activities, so they appear with the
   athlete's other activities and not among the steps on Connections; the page says so («Allenamenti dal
   telefono», a row to `/sessions`), because a table headed "recent daily totals" was read as "everything that
   was imported" (the tables went with taglio 9).

   **A Garmin workout waits for Garmin Connect** (30/11): the watch uploads to Garmin's servers, and the workout reaches
   Apple Health or Health Connect only when the Garmin Connect app on the phone downloads it and writes it there - until it
   is opened, often. Strava sees it at once because it gets it from Garmin's servers; Garmin gives no API to anybody, so
   that road does not exist for us (root `CLAUDE.md`). In the app, under the last session and on Connections, one line says
   so: «Usi un Garmin? Apri Garmin Connect e aspetta che si aggiorni: così l'allenamento arriva a Myono.»
   (`phone.garminHint`), without naming Health (Luca: *«non deve menzionare salute»*).

6. **One phone is many apps, and one run written by two of them is one workout** (since
   2026-09-25). Health Connect and HealthKit are shared stores: Garmin Connect and another fitness app can
   both write the same run, and the reader hands over both, under the same provider. Asked as
   *«Va a prenderli tutti? Quindi poi duplica gli allenamenti?»* - it did: a source was never its own
   duplicate, which is right for two different services and wrong here. For these two providers only, two sessions
   are one workout when sport, start (twenty minutes), duration and distance agree as for any merge
   **and they overlap for at least 80% of the shorter one** - start and end, so two real runs on one
   day, which never overlap, stay two. Which app wrote a session is still not read (point 4): the
   times are enough. The second session gets **no observation of its own** - the database keeps one
   per provider per workout, and erasure and rebuilding rely on it - it fills what the workout lacked
   (power, cadence; never the calories it already has) and nothing else. It is not "already seen",
   so every sync matches it again, and when it brings nothing new it writes nothing and publishes no
   event. Erasure removes the phone's observations and rebuilds from the rest, so nothing of it stays
   (`DuplicateWorkoutMerge`, `OnePhoneTwoAppsIsOneWorkoutIT`; the reasoning in `docs/DECISIONI.md`,
   2026-09-25 (25)). **Since 2026-11-20** the overlap is no longer needed within the hour: the same discipline starting
   less than an hour apart is one workout, always (`docs/DECISIONI.md`, 2026-11-20 (3)). Duplicates stored before that date are not touched: `OPERAZIONI.md`,
   «Duplicate workouts».

7. **The laps, since 2026-09-25.** Asked as *«I lap servono assolutamente anche con healthkit e
   connect»*. Each workout carries `laps: [{elapsedSeconds, distanceMeters?}]`, in order, at most 500
   (as `ActivityLap.MOST_LAPS` on the server):
   - **Android** reads `ExerciseSessionRecord.laps`, which needs no permission of its own. A lap's
     distance is its `length`; when the app did not write one, the distance recorded by the same app
     during the lap, from **one** read of the session's `DistanceRecord`s apportioned by overlap -
     never one query per lap. If that read fails the laps arrive without distance.
   - **iOS** reads the workout's `.lap` events, or its `.segment` events when there are none. An app
     that writes laps as instant markers gets laps rebuilt between one marker and the next. Each
     lap's distance is an `HKStatisticsQuery` on the samples associated with the workout, one at a
     time like the steps, at most 600 per reading; beyond, or when an app does not associate its
     samples with the workout, the lap has no distance.
   - **The page** (`health-sync.js`) keeps the two fields and drops a lap list that does not add up
     - over 500, a non-numeric or zero time, a negative distance, or longer than the workout - while
     keeping the workout. It sends by weight as well as count: a request stays under 60,000 bytes and
     100 workouts, because 64 KiB is the server's cap and a hundred workouts with laps may not fit.
   - **The server** checks the same bounds, writes the laps of a workout that has none (the first
     source wins, as for the `.FIT`) with one query for the whole batch, and records their
     source (V121). Erasure removes the phone's laps from a workout that stays because another source saw it.
   **The native half has never been compiled** (25/09): this container has no Android SDK and no
   Swift, and the mobile CI was not running. The Kotlin was syntax-checked with the Kotlin compiler;
   the Swift was not checked at all. Compile both and try one watch per platform before a pilot build
   (`OPERAZIONI.md` §9bis).

**Erasure is one command.** `POST /connections/phone/erase`, the page's form (it was `DELETE /api/health/imports`
until 27/09/2026, T9-D7), withdraws the three consents first, then
removes the step rows, the nights and every workout observation from both phone providers, rebuilds
shared canonical activities from the sources that remain, and drops the ticket - **in one transaction**
(`PhoneImports.eraseAll`, taglio 9, D10: it was three, and a failure of the third left the nights and
their consent behind a withdrawal done by half). It used to be two endpoints, and the workout one
took the provider in its path — which only the native bridge knows, so erasure was reachable only
from the device that had granted consent. That is the opposite of withdrawal being as easy as
consent. **Since 27/09/2026 the page erases with a form** (`POST /connections/phone/erase`, CSRF, five a
minute per athlete), in a sheet the server can also send open (`/connections?elimina-dati`): the button
was a `fetch(DELETE)` that did nothing without a script. The row shows whenever there is anything to
erase or withdraw - a consent of any text, steps, nights or phone workouts - and it showed only with a
consent to the text of today, so data read before V91 or under the text of before could not be erased
from the page (D5). Unlike the rest of this section, **the erasure works with the pilot off**: erasing
reads nothing, and withdrawing an article 9 consent must not depend on an operator's switch
(`ErasingThePhoneDataWorksWithoutAScriptTest`). The API that erased too, behind the flag, is gone (T9-D7):
nothing called it.

The native plugin keeps pending results in memory only and JS has no persistent health cache.
Withdrawing OS permissions prevents future reads but does not erase imports. Account reset/deletion
also erases them. The consent confirmation is a foreground UI prerequisite, not device attestation or
proof of provenance; these values must not support rewards or medical decisions.

## Security and bounded work

This is a control mapping to OWASP Top 10:2025, not certification or a substitute for review of the
whole application and native app (including MASVS). Existing authentication and CSP remain in use.

| Risk | Implemented control and remaining boundary |
| --- | --- |
| A01 Access control | Current account inside every SQL query; account-bound read ticket; CSRF on all writes; no user ID accepted from a client. The path the request filter matches on is the path within the application, not `getServletPath()`, so the body limit and the budget cannot stop applying silently. |
| A02 Misconfiguration | Feature off by default; exact HTTPS origin; no wildcard navigation, cleartext, mixed content, WebView debugging or Android backup. Release signing comes from the environment and its absence leaves the build unsigned rather than debug-signed. Production headers must still be checked on the real deployment. |
| A03 Supply chain | Exact Capacitor versions, npm lockfile/audit and scoped UUID override; native build/lint workflow. CI and dependency updates remain required. |
| A04 Cryptography | HTTPS with normal OS certificate verification, existing server session cookie; no embedded credentials or native token store. Database/backups encryption is an operator responsibility. |
| A05 Injection | Parameterised SQL, bean/domain validation and text-only DOM updates; external scripts/styles respect the existing CSP. |
| A06 Insecure design | Read-only, separate explicit actions, the system permission once per data type (the per-read confirmation of ours is gone since 2026-10-20, by decision), bounded windows/counts, no routes/background worker; the live run's location stays on the phone and is asked in the foreground only. A compromised trusted origin can reuse an existing OS grant without a prompt since 2026-10-20 (accepted: see «Every read» above); it cannot widen it, and the server still requires the recorded consent. |
| A07 Authentication | Existing Spring session and CSRF, account-bound ticket and navigation cancellation. The OAuth return is a verified App Link where the signing fingerprint is published, and a custom scheme otherwise; the code it carries is useless without the client secret and the session that started the flow. Actual login/logout/expiry on both WebViews is a release gate. |
| A08 Integrity | Versioned native contract, server-owned windows, uniqueness and newer-observation upsert. This is not device attestation; these counts must not support rewards or medical decisions. |
| A09 Logging | No health payloads, tickets or tokens are logged; malformed JSON has a bounded generic error. Existing infrastructure must exclude request bodies; alert on aggregate error/rate-limit counts without payloads. |
| A10 Exceptional conditions | 4 KiB steps and 64 KiB workouts limits even without Content-Length, generic failures, one pending native read, native/HTTP timeouts and cancellation on navigation/destruction. |

Each account has a PostgreSQL-backed budget shared by all replicas: six workout requests and twelve
other health requests per minute. Old minute buckets are dropped by a nightly job rather than during
the check, which used to put a write in front of every health request. An account keeps at most
5,000 workout summaries per phone provider — roughly seven years of training twice a day, which a
30-day window cannot produce, so the ceiling only ever answers a client that is not the app; the
page says so in words rather than reporting an error. Steps contain at
most seven rows and use one JDBC batch; history uses a tenant/date index and LIMIT 14. Each workout
upload contains at most 100 summaries. HealthKit performs one bounded workout query and reads
associated statistics; Health Connect pages sessions and performs one multi-metric aggregate per
accepted session with at most six in flight, under a 150-second work timeout and 180-second bridge
deadline. Uploads remain batches of 100. The canonical activity remains the fast read projection.
No polling, automatic retry or background sync is added: the only unattended read is the
foreground one described above, and it is bounded by one *attempt* per minute per device (fifteen until 2026-10-20) —
counted whether or not it succeeds, so a denied permission cannot make every return to the
foreground read again. These are resource bounds, not measured
latency claims; measure staging before raising them.

## The live run (2026-10-10)

The live run (`docs/prodotto/ALLENAMENTI-IN-ESECUZIONE.md`) is a web page, `/allenamento/corsa` (and, since 12/10, the live intervals at `/allenamento/ripetute`), that reads the browser's
GPS while the screen is on and sends the server only totals. Inside the app two native pieces make it work:

- **The location permission, «while in use» only.** Android declares `ACCESS_FINE_LOCATION` and
  `ACCESS_COARSE_LOCATION` in the plugin's manifest (the WebView passes a position only when the app declares them), with
  `android.hardware.location.gps` not required, so Play does not hide the app from phones without a GPS. iOS gets
  `NSLocationWhenInUseUsageDescription` from `prepare.mjs`. No `ACCESS_BACKGROUND_LOCATION`, no `NSLocationAlways*`:
  `mobile/tests/run-native.test.mjs` refuses them. The page asks for the permission (the GPS of «ready», before START);
  the native piece never asks.
- **The GPS of a run with the screen locked or another app in front** (lot 5, 15/10; Luca: «il gps e il timer delle
  corse deve funzionare in background anche quando telefono bloccato o altre app avviate come la musica»). From START to
  PAUSE, STOP, Save or Delete the page hands the GPS to the app: `MyonoHealth.startRunTracking({key})`,
  `stopRunTracking({key, forget})`, `runFixes({key, after, peek})`. Android runs `RunTrackingService`, a foreground service
  of type `location` (`FOREGROUND_SERVICE_LOCATION`) with the «Myono · Corsa in corso» notification, framework APIs only;
  iOS runs `RunTracker` with `UIBackgroundModes = [location]`, `allowsBackgroundLocationUpdates`, the blue indicator and,
  from iOS 17, a `CLBackgroundActivitySession`. Both keep the points in memory, numbered (`RunTrack`, `RunTracker`): at
  most 50,000, never on disk or on the network, gone with Delete/Save (since 25/12 also from a page reopened in pause, which had not started the phone itself, or with the GPS
  switched off in the consents) or with the app, and the GPS stops by itself after twelve hours. The page (`run.js` `gpsSource`, used by the run and by the intervals) takes them every second while in
  front, and all of them when it comes back or is reopened, and counts them with the same rules as the browser's GPS: the
  real distance, not the straight line across the gap. A page reopened after the system closed it goes on if the app still
  follows its run, and pauses at the last moment seen only if the app was closed too. Trusted page only, a key that is a
  UUID, and the permission already given. Without the native piece (the browser, an app built before 15/10) it is the
  page's GPS as before. `mobile/tests/run-native.test.mjs` and `run-background.test.mjs` hold the boundary and the
  behaviour; the Kotlin was compiled here against Android 14's classes, the Swift was not (no compiler): the `mobile`
  workflow compiles both before a release.
- **Keeping the screen on** (`MyonoHealth.keepScreenOn({on})`): the Android WebView has no Screen Wake Lock and WKWebView
  only from iOS 18.4, and a page whose screen goes off stops with its GPS. `FLAG_KEEP_SCREEN_ON` on the window on
  Android, `isIdleTimerDisabled` on iOS; the trusted page only, and released on every navigation away. It is not a
  permission and keeps nothing running behind.

- **Vibrating** (lotto 1b, 10/10: one buzz on PAUSE, two on RESUME, three when the session's target is reached, so a tap in
  a pocket is felt). Android declares `android.permission.VIBRATE` in the plugin's manifest: a normal permission, granted on
  install without asking, and without it the WebView silently ignored `navigator.vibrate` - no buzz at all in the app, not
  even the tap tick. WKWebView has no `navigator.vibrate`, so iOS gets `MyonoHealth.haptic({style})`: the style comes from a
  closed list (`pause`, `resume`, `target`), never a duration or a rhythm from the page, and only for the trusted page
  (`UIImpactFeedbackGenerator`). `mobile/tests/run-native.test.mjs` holds both.

**Store disclosures.** The location is not collected: it never leaves the phone, and only the totals of a run the
athlete saves reach the account, as a workout like any other (already declared as fitness data). So
`PrivacyInfo.xcprivacy` and Play's Data Safety form do not gain a location type; the usage string and the privacy notice
(version 1.19, which says the GPS follows the run with the screen locked) say why. **Since lot 5 two stores ask more**:
Play requires the foreground-service declaration for `FOREGROUND_SERVICE_LOCATION` (what the service does, a short video
of a run with the notification), and App Review asks why `UIBackgroundModes` has `location` (a fitness tracker recording a
run the athlete started, with the indicator on). Check this answer again on the signed release, against the stores' current wording.

**Builds already installed** do not have the permission or the screen command: the page says the location is denied
(and to allow it, which on an old build cannot be done) and that the screen may turn off. A new build is needed
(`OPERAZIONI.md`, V158).

## No scroll indicator (2026-12-14)

The page shows no scrollbar anywhere (Davide: *«La barra laterale dello scorrimento deve sparire ovunque»*). Inside a box the
stylesheet hides it; the page's own indicator is the phone's, and the home plugin turns it off at load
(`showsVerticalScrollIndicator` and `showsHorizontalScrollIndicator` on the WKWebView's scroll view,
`isVerticalScrollBarEnabled` and `isHorizontalScrollBarEnabled` on the Android WebView). It needs a new build of the app
(`docs/DECISIONI.md` 2026-12-14 (9)).

## Pull to refresh (2026-10-22)

Inside the app a page already at the top reloads when pulled down: a circle comes down under the top bar, its arc
fills as the finger pulls, and released full the page reloads while the circle spins (Luca, 22/10: *«come sulle pagine
web»*). WKWebView and the Android WebView have no gesture of their own, which is why it is ours; a phone's browser has
one, so the script arms only when `Capacitor.isNativePlatform()` answers true. The circle is written by the layout only
where the top bar is, so the live run, full screen, cannot be reloaded halfway. It stays out of the way of a finger
that already has a job: an open sheet, the drawer, a field, a container scrolled away from its top, anything with
`touch-action: none` (the agenda's drag), a sideways gesture. The listeners are passive and never stop a scroll
(`app.js`, «Tirare giu' per aggiornare»; `PullToRefreshTest`; `docs/DECISIONI.md` 2026-10-22 (1)).

## The keyboard on iPhone (2026-11-27)

With the keyboard open, WebKit used to move the whole page up instead of making it shorter: the sticky top bar left the
screen with it, the content slid under the clock and the battery, and iOS put its form bar (˄ ˅ ✓) above the keys. The
app's own controller (`MyonoBridgeViewController`, appended by `scripts/prepare.mjs`) now makes the WebView shorter above
the keyboard, removes WebKit's own keyboard observers (or it would move the page anyway), hides the form bar, and writes
`keyboard-open` on the page's root so the stylesheet hides the two bottom bars while the keyboard covers them. No
`@capacitor/keyboard`: every registered plugin is callable from the page (S-035). Safari and Android are unchanged
(`tests/keyboard.test.mjs`; `docs/DECISIONI.md` 2026-11-27 (3)).

## Saving and sharing the share card (2026-11-27)

In the app «Salva l'immagine» and «Condividi» under the share card go through the plugin's own `shareImage`, not through
WKWebView's `navigator.share`, which needs the tap to be still "alive" and had lost it while the page composed the image: the
promise was refused and nothing happened. The page hands the phone the card as a JPEG (base64) and `mode`, `save` or `share`,
nothing else. iPhone: `save` adds it to Photos with the add-only permission (`PHPhotoLibrary`, `.addOnly`, the
`NSPhotoLibraryAddUsageDescription` sentence), `share` opens iOS's sheet (with a source point for the iPad). Android: the image
goes to Pictures/Myono through `MediaStore` (Android 10 and later, no permission), and `share` opens Android's chooser with it.
Trusted page only, a JPEG by its first bytes, at most 12 MB. An app built before answers `UNIMPLEMENTED` and the page falls
back to the browser's way (`tests/run-native.test.mjs`; `docs/DECISIONI.md` 2026-11-27 (6)).

**A video under the card (2026-12-05).** When the athlete picks a video as the card's background, «Salva il video» and
«Condividi» go through `shareVideo`, the twin of `shareImage`: the page records the card (at most 15 seconds, no audio) and
hands the phone the clip in base64 with `mode`. Trusted page only, a video by its bytes (MP4, `ftyp` after the first four
bytes; on Android WebM too), at most 40 MB. iPhone: written to a temporary file, then `creationRequestForAssetFromVideo` with
the add-only permission, or iOS's sheet with the file; the file is deleted on every road. Android: Movies/Myono through
`MediaStore`, then the chooser. An app built before answers `UNIMPLEMENTED`, and the button says to update the app
(«Aggiorna l'app per salvare il video») instead of recording a second time (`tests/run-native.test.mjs`; `docs/DECISIONI.md`
2026-12-05 (2)).

**The phone composes the video (2026-12-05).** The page's recording came out at 17.5 frames a second on an iPhone, in jerks,
and Instagram made it worse. In the app the phone now composes it: `videoChunk` receives the picked video as it is, in base64
pieces of 4 MB (at most 8 MB each, in order: `offset` is how much has arrived, 0 starts a new video and drops the previous
one; the name is a UUID; at most 1 GB in all), into a temporary file. `composeVideo` then takes the card without the video as a
1080×1920 PNG (`overlay`, transparent where the video shows), the video's rectangle on the card (`x`, `y`, `w`, `h`, in card
points from the top left), the background colour (`#rrggbb`, iPhone only) and `seconds` (at most 15 from the page), and
exports the video's own frames, quality and audio under the card, in H.264. iPhone: `AVAssetExportSession` with a Core Image
video composition (the frame turned upright from the track's transform, BT.709 colours, so an HDR clip comes out in everyone's
colours). Android: Media3 Transformer (`media3-transformer`, `media3-effect`, 1.8.0) with `Presentation`, a
`MatrixTransformation` into the rectangle and a `BitmapOverlay`, an HDR clip tone-mapped to SDR (`Composition`); where a moved
video does not reach, Android leaves black. Android 9 answers `UNAVAILABLE` already to the first piece. Then the same «save» and
«share» as `shareVideo`; the source is deleted on every road, the output once saved or shared (on iPhone a shared output stays
in the app's temporary folder until the next video, as with `shareVideo`), and the first piece of a new video sweeps the
`myono-*` files left behind. Trusted page only. **It needs the new app**: an app built before answers `UNIMPLEMENTED` to
`videoChunk`, and the page falls back to its own recording and `shareVideo`; it does the same when the phone cannot read the
video (`VIDEO`) or the montage fails (`FAILED`). Every piece has 30 seconds and the montage 5 minutes, then the button says
«riprova» (`TIMEOUT`); a closed sheet or another file stops the sending (`tests/run-native.test.mjs`; `docs/DECISIONI.md`
2026-12-05 (9)).

## Le notifiche del coach (2026-11-28)

Ogni messaggio del coach nella chat (risposte comprese) arriva sul telefono come notifica: titolo «Myono», sotto il testo fino a
tre righe. Il server la manda dopo il commit, senza SDK: ad Apple (APNs, HTTP/2, JWT ES256) per l'iPhone, a Firebase Cloud
Messaging (API v1) per Android, che è il modo di avere il tempo reale; Apple e Google non chiamano mai Myono.

- **Il plugin** (il nostro solo, S-035): `notificationStatus`, `enableNotifications` (chiede il permesso e dà il codice del
  telefono), `clearNotifications`, e su Android `chatShown({on})`. Tutti rispondono solo alla pagina fidata.
- **La pagina** (`app.js`): con l'interruttore acceso registra il telefono a `POST /api/notifiche/dispositivo` una volta al
  giorno, segnato solo a registrazione finita; la pagina d'accesso cancella il segno, così chi entra registra subito; a «Esci» manda il codice nel modulo, e il server lo cancella, dal 25/12 anche se la sessione era già scaduta. Aperta la chat, toglie le notifiche di Myono, solo con l'app davanti e la pagina vista (09/12: la
  risposta arrivata dopo Home cancellava la sua stessa notifica).
  **Un rifiuto del telefono** (08/12) va al server con il motivo, `POST /api/notifiche/rifiuto`, e il registro lo scrive
  («Push not registered on the phone»); la pagina riprova al prossimo caricamento intero (aprire l'app), e al secondo rifiuto si
  ferma fino a domani. Il telefono zitto per mezzo minuto è solo un avviso (`TIMEOUT`), non un tentativo. Un
  giro alla volta (DECISIONI 2026-12-09 (2)).
- **Quando parte** (08/12): quando il messaggio nasce. I messaggi di Java del coach (`CoachNudges`) nascevano all'apertura
  della Home o della chat, e la notifica con loro; ora li scrive anche il server, ogni dieci minuti dalle 8 alle 22
  dell'atleta e dopo il buongiorno, per chi ha un telefono con le notifiche ed è attivo (`CoachNudgeRound`; DECISIONI 2026-12-08 (2)).
- **Chi tace con la chat aperta è il telefono**: su iPhone il plugin guarda l'indirizzo della WebView, su Android la pagina glielo
  dice, e dall'08/12 il suo «sì» conta solo con l'app davanti: premuto Home dalla chat, la risposta che arrivava in quei secondi
  si buttava. Il tocco apre sempre una pagina fissa del sito fidato, mai un indirizzo della notifica.
- **Flame e follower** (14/12, `SocialPush`): la notifica porta `kind` e `target` accanto all'id. `chat` (o niente, l'app di
  prima) apre `/chat`; `flame` apre `/activities/<id>` solo se `target` è un UUID (`UUID(uuidString:)` su iPhone,
  `UUID.fromString` su Android), altrimenti `/notifiche`; `follow` apre `/notifiche`. Già nella stessa build, per le notifiche
  dell'«allena un tuo amico» che il server non manda ancora: `activity` come `flame`, `plan` apre `/plans/<id>` (o
  `/notifiche`), `notices` apre `/notifiche`. Con la chat aperta tace solo un
  messaggio del coach, e su Android flame e follower stanno nel gruppo `myono-social`, sullo stesso canale. La mappa è in
  `MyonoHealthPlugin.pathOfTap`, nei due plugin (`push-native.test.mjs`).
- **iPhone**: `prepare.mjs` aggiunge ad `AppDelegate.swift` il passaggio del codice di Apple al plugin, e `aps-environment` alle
  entitlements solo con `MYONO_IOS_PUSH=true` (serve il profilo rifatto dopo la capacità Push). **E la firma di TestFlight**
  (`publish-testflight`), che riscrive i permessi, aggiunge `aps-environment` con la stessa variabile e controlla profilo e app
  firmata (02/12: senza, l'app arrivava senza notifiche e nessun iPhone si registrava; DECISIONI 2026-12-02 (3)).
- **Android**: `firebase-messaging` è la sola libreria in più (niente Analytics, raccolta automatica spenta), senza
  `google-services.json`: `prepare.mjs` scrive `res/values/firebase.xml` dai quattro `MYONO_FCM_*` del workflow, tutti o nessuno.
  Il messaggio arriva come dati e la notifica la costruisce `CoachMessagingService`, sul canale «Messaggi di Myono»; dal 13 il
  permesso `POST_NOTIFICATIONS`. Un telefono senza Google Play Services non riceve niente. **L'icona piccola è il segno dell'app
  in un colore solo** (`res/drawable/ic_stat_myono.xml`, nel magenta di Myono, `myono_notification`), anche per «Corsa in corso»:
  fino al 14/12 era l'icona a colori dell'app, che Android disegna dal solo canale alfa, cioè una macchia bianca. L'icona a
  colori dell'app sta accanto al testo, come icona grande (`CoachMessagingService.appIcon`).
- **Provato su Android l'08/12** (un Motorola, con l'app chiusa); le chiavi stanno in `OPERAZIONI.md` §6.3bis. Le prove: `tests/push-native.test.mjs` e,
  nel server, `ApnsSenderTest`, `FcmSenderTest`, `CoachPushTest` (`docs/DECISIONI.md` 2026-11-28 (2)).

## Release gates and known limits

- Keep the flag off until Java tests, native compilation/lint and the device checks below pass.
- **Both CI legs must be green, not just the one you looked at.** The iOS leg was red from the day
  it was added until 2026-09-21 — `MyonoHealthPlugin.swift` did not compile at all — while the
  Android leg passed and the JavaScript tests passed. Nothing else in this repository can say
  whether the Swift half builds.
- On signed iPhone and Android devices verify the live run: the location prompt on the first START page, a denial and
  a revocation (the page says it times only), the screen kept on for a whole run and let go after «Salva», a phone
  call in the middle (the page resumes, and says how long the screen was off), and the precise-location switch off.
- On signed iPhone and Android devices verify login, logout, session expiry, account switching,
  explicit permission grant/denial/revocation, missing provider, no records vs explicit zero,
  DST/time zones, repeated sync, erasure and offline/reconnect behaviour.
- Try untrusted HTTPS links, redirects and non-HTTPS navigation. They must not obtain bridge
  access. External HTTPS pages open in the system browser; native health calls require the exact
  configured web origin and pending results are cancelled when navigating.
- **One foreign frame loads on iPhone, Cloudflare's check** (2027-01-02): iOS asks the plugin about frames too, and with
  every foreign document refused the widget never drew in the app and the sign-up had no token. Only
  `challenges.cloudflare.com`, only inside a page (DECISIONI 2027-01-02 (4)). To verify on a signed iPhone: the widget
  on the last screen of the sign-up, and an account created from the app.
- Capacitor documents `server.url` as intended for live reload, not production. This pilot accepts
  the remote-code/trusted-origin and network-availability tradeoff to reuse server templates.
  The local offline page offers a retry only; there is no offline web application or health upload
  queue. Never broaden the origin allowlist to make an external login work.
  > **[15/12]** On iPhone the offline page appears only when the network really failed: a navigation
  > the next one replaced (NSURLErrorCancelled) or a policy stopped (WebKit 102) no longer shows it,
  > and after a real failure the app loads the site again by itself after 5, 10, 20 and then every
  > 30 seconds, while the offline page is on screen (`NavigationGuard` in `mobile/scripts/prepare.mjs`).
  > Android is unchanged.
- Check store privacy disclosures, Apple HealthKit entitlement and App Review, Android Health
  Connect permissions declaration and privacy-policy activity on the actual signed release.
  Shipping a remote web container does not guarantee acceptance by either store. Play's Data Safety
  form and Apple's privacy questionnaire have to agree with `PrivacyInfo.xcprivacy` and with the
  privacy notice: health and fitness data, linked to the account, app functionality only, no
  tracking, no advertising, deletable in the app.
- **The first screen** (2027-01-02): opened without a session, the app shows its own entrance - the mark, «Crea account» and
  «Accedi» (`auth/entrance.html`) - and not the site's landing, which a browser still gets at the same address. The server
  tells them apart by the same User-Agent marker as below (`LandingController`, DECISIONI 2027-01-02 (3)).
- **The same pages opened in an ordinary browser** show the phone-only sections as *available in the
  app* rather than hiding them or offering controls that reach no bridge. The server decides this
  from the container's User-Agent marker (`MyonoApp/1`, set in `mobile/scripts/configure.mjs`), so
  it is right before the first paint and right with scripts blocked. If the marker is ever dropped
  from one platform, that platform's athletes are told to open the app they are already inside —
  `configuration.test.mjs` asserts it on both.
- Workout readers, permissions and consent UI are implemented. `app.health.enabled` was meant to stay false
  until signed devices verified (Luca turned it on on 19/10 for the TestFlight testers; the checks still have to be run) every available/missing metric, partial permission grants,
  sessions from multiple recording apps, 101–500 sessions, the explicit truncation path,
  replay/update/delete, 150-second
  timeout and account switching. The initial design deliberately re-reads the bounded 30-day window;
  an incremental cursor is an optional later optimisation, not a correctness prerequisite.

References: [Capacitor configuration](https://capacitorjs.com/docs/config),
[Android Health Connect](https://developer.android.com/health-and-fitness/guides/health-connect),
[Apple HealthKit](https://developer.apple.com/documentation/healthkit),
[OWASP Top 10:2025](https://top10.owasp.org/2025/).
