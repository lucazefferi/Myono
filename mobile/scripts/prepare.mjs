import { access, mkdir, readFile, writeFile } from 'node:fs/promises';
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
// Scan S-035. Capacitor's CapacitorCookies plugin registers a JavaScript interface on the WebView
// that writes cookies - HttpOnly ones included - and it is registered even with the plugin
// disabled. Nothing of ours uses it; kept, an XSS on our origin would become a session fixation,
// with the phone's health data landing in the attacker's account. Removed as soon as the bridge
// exists, which is before the first page commits, so no document of ours ever sees it.
const MAIN_ACTIVITY = `package app.hybrx.mobile;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Scan S-035: no page of ours may write HttpOnly cookies through a JavaScript interface.
        getBridge().getWebView().removeJavascriptInterface("CapacitorCookiesAndroidInterface");
    }
}
`;
async function configureAndroidMainActivity() {
  const path = 'android/app/src/main/java/app/hybrx/mobile/MainActivity.java';
  const current = await readFile(path, 'utf8');
  if (!current.includes('class MainActivity extends BridgeActivity')) {
    throw new Error(`Native template changed: ${path}`);
  }
  await writeFile(path, MAIN_ACTIVITY);
}
async function configureAndroidOauth(path, host) {
  let manifest = await readFile(path, 'utf8');
  const launcher = `            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>`;
  if (!manifest.includes(launcher)) throw new Error(`Native template changed: ${path}`);

  // The native folders are reused between builds. Remove the previously generated
  // callback before inserting the callback for this build so a former host cannot
  // remain registered as an accepted deep-link target.
  const generatedOauth = /\n\s*<intent-filter>\s*\n\s*<action android:name="android\.intent\.action\.VIEW" \/>\s*\n\s*<category android:name="android\.intent\.category\.DEFAULT" \/>\s*\n\s*<category android:name="android\.intent\.category\.BROWSABLE" \/>\s*\n\s*<data android:scheme="hybrx" android:host="[^"]+"\s*\n\s*android:path="\/connections\/strava\/callback" \/>\s*\n\s*<\/intent-filter>/g;
  manifest = manifest.replace(generatedOauth, '');
  const oauth = `${launcher}

            <intent-filter>
                <action android:name="android.intent.action.VIEW" />
                <category android:name="android.intent.category.DEFAULT" />
                <category android:name="android.intent.category.BROWSABLE" />
                <data android:scheme="hybrx" android:host="${host}"
                      android:path="/connections/strava/callback" />
            </intent-filter>`;
  await writeFile(path, manifest.replace(launcher, oauth));
}
/**
 * The release build: a version somebody chose, and a signature that is not the debug one.
 *
 * Capacitor generates versionCode 1 / versionName "1.0" and no signing config, so `assembleRelease`
 * produces an unsigned artifact and `assembleDebug` one signed with the keystore every Android SDK
 * ships - the same key on every machine in the world. Either is fine for a build check and neither
 * is something to hand to a tester: a debug build is debuggable, which means its WebView storage,
 * session cookie included, can be read over ADB.
 *
 * The keystore stays out of the repository and out of the generated project: it arrives through the
 * environment at build time. Without it the release build is simply unsigned, which fails loudly at
 * upload instead of quietly shipping a debug key.
 */
async function configureAndroidRelease(path, env) {
  await replace(path, '        versionCode 1\n        versionName "1.0"',
    `        versionCode ${Number(env.HYBRX_VERSION_CODE || 1)}\n` +
    `        versionName "${(env.HYBRX_VERSION_NAME || '0.1.0').replace(/[^0-9A-Za-z.\-]/g, '')}"`);
  await replace(path, `    buildTypes {
        release {
            minifyEnabled false`, `    signingConfigs {
        release {
            // Read at build time, never stored here. Absent means an unsigned release, on purpose.
            def store = System.getenv("HYBRX_KEYSTORE_PATH")
            if (store) {
                storeFile file(store)
                storePassword System.getenv("HYBRX_KEYSTORE_PASSWORD")
                keyAlias System.getenv("HYBRX_KEY_ALIAS")
                keyPassword System.getenv("HYBRX_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            signingConfig System.getenv("HYBRX_KEYSTORE_PATH") ? signingConfigs.release : null
            minifyEnabled false`);
}

/**
 * The verified https return for OAuth, when the app's signing fingerprint is known.
 *
 * A custom scheme is first come, first served: any app that registers `hybrx://` receives the
 * authorization code Strava sends back. Redeeming it still needs our client secret and the session
 * that started the flow, so the damage is bounded - but an App Link is verified by Android against
 * /.well-known/assetlinks.json on the origin, and cannot be claimed by anybody else.
 *
 * The scheme stays as the fallback: verification needs the network and can fail, and a return leg
 * that never arrives is an athlete stuck on a Strava page.
 */
async function configureAndroidAppLinks(path, host, fingerprint) {
  if (!fingerprint) return;
  let manifest = await readFile(path, 'utf8');
  const verified = `\n            <intent-filter android:autoVerify="true">
                <action android:name="android.intent.action.VIEW" />
                <category android:name="android.intent.category.DEFAULT" />
                <category android:name="android.intent.category.BROWSABLE" />
                <data android:scheme="https" android:host="${host}"
                      android:path="/connections/strava/callback" />
            </intent-filter>`;
  if (manifest.includes(verified)) return;
  const anchor = '<data android:scheme="hybrx" android:host="' + host + '"';
  const close = manifest.indexOf('</intent-filter>', manifest.indexOf(anchor));
  if (close < 0) throw new Error(`Native template changed: ${path}`);
  const at = close + '</intent-filter>'.length;
  await writeFile(path, manifest.slice(0, at) + verified + manifest.slice(at));
}

/**
 * Apple's privacy manifest, which a submission is rejected without.
 *
 * It states what the app collects and why it touches the APIs Apple asks a reason for. Health and
 * fitness data, linked to the account, never used for tracking - which is what the notice says and
 * what the server does. The list of accessed APIs is the one this container really uses: the
 * WebView's user defaults. Check it against the built binary before a submission rather than
 * trusting this line, because the answer changes when a plugin is added.
 *
 * Written into the project as a resource, not only onto disk: a manifest Xcode does not bundle is
 * a file nobody reads.
 */
async function configureIosPrivacyManifest() {
  const manifest = {
    NSPrivacyTracking: false,
    NSPrivacyTrackingDomains: [],
    NSPrivacyCollectedDataTypes: [{
      NSPrivacyCollectedDataType: 'NSPrivacyCollectedDataTypeHealth',
      NSPrivacyCollectedDataTypeLinked: true,
      NSPrivacyCollectedDataTypeTracking: false,
      NSPrivacyCollectedDataTypePurposes: ['NSPrivacyCollectedDataTypePurposeAppFunctionality']
    }, {
      NSPrivacyCollectedDataType: 'NSPrivacyCollectedDataTypeFitness',
      NSPrivacyCollectedDataTypeLinked: true,
      NSPrivacyCollectedDataTypeTracking: false,
      NSPrivacyCollectedDataTypePurposes: ['NSPrivacyCollectedDataTypePurposeAppFunctionality']
    }],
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

for (const platform of platforms) {
  if (!await exists(platform)) cap('add', platform);
  if (platform === 'android') {
    await replace('android/variables.gradle', 'minSdkVersion = 24', 'minSdkVersion = 28');
    await replace('android/app/src/main/AndroidManifest.xml', 'android:allowBackup="true"', 'android:allowBackup="false" android:usesCleartextTraffic="false"');
    await configureAndroidDataExtraction('android/app/src/main/AndroidManifest.xml');
    await configureAndroidMainActivity();
    const host = new URL(config.server.url).hostname;
    await configureAndroidOauth('android/app/src/main/AndroidManifest.xml', host);
    await configureAndroidAppLinks('android/app/src/main/AndroidManifest.xml', host,
      process.env.HYBRX_ANDROID_FINGERPRINT);
    await configureAndroidRelease('android/app/build.gradle', process.env);
  } else {
    const plistPath = 'ios/App/App/Info.plist';
    const info = plist.parse(await readFile(plistPath, 'utf8'));
    // What the app reads, all of it: the sleep was read and not named here (scan S-032), and this is
    // the sentence both the athlete and App Review hold the app to.
    info.NSHealthShareUsageDescription = 'Hybrx reads daily steps, how long you slept each night, and workout summaries such as duration, distance, heart rate, power, cadence, elevation and calories. Data is sent to your account only after you select the specific synchronisation action.';
    info.CFBundleURLTypes = [{
      CFBundleURLName: config.appId,
      CFBundleURLSchemes: ['hybrx']
    }];
    // No encryption of ours beyond HTTPS, stated once here so every upload is not met with the
    // export-compliance questionnaire and answered by hand - which is how the wrong answer gets
    // given eventually.
    info.ITSAppUsesNonExemptEncryption = false;
    await writeFile(plistPath, plist.build(info) + '\n');
    // The associated domain is what turns the OAuth return into a Universal Link instead of a
    // custom scheme any app can claim. Only when a team is configured, because without the
    // matching apple-app-site-association on the origin the entitlement verifies nothing.
    const entitlements = { 'com.apple.developer.healthkit': true };
    if (process.env.HYBRX_IOS_TEAM_ID) {
      entitlements['com.apple.developer.associated-domains'] =
        [`applinks:${new URL(config.server.url).hostname}`];
    }
    await writeFile('ios/App/App/App.entitlements', plist.build(entitlements) + '\n');
    await configureIosPrivacyManifest();
    await replace('ios/App/App.xcodeproj/project.pbxproj', 'CODE_SIGN_STYLE = Automatic;', 'CODE_SIGN_STYLE = Automatic;\n\t\t\t\tCODE_SIGN_ENTITLEMENTS = App/App.entitlements;');
    // Both Debug and Release configurations need the entitlement; the replacement above touches one.
    let project = await readFile('ios/App/App.xcodeproj/project.pbxproj', 'utf8');
    project = project.replace(/CODE_SIGN_STYLE = Automatic;(?!\s*CODE_SIGN_ENTITLEMENTS)/g,
      'CODE_SIGN_STYLE = Automatic;\n\t\t\t\tCODE_SIGN_ENTITLEMENTS = App/App.entitlements;');
    await writeFile('ios/App/App.xcodeproj/project.pbxproj', project);
  }
  cap('sync', platform);
}
console.log(`Prepared ${platforms.join(', ')} for ${config.server.url}. Native builds and device checks are still required.`);
