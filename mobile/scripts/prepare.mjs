import { access, readFile, writeFile } from 'node:fs/promises';
import { spawnSync } from 'node:child_process';
import { configure } from './configure.mjs';
import plist from 'plist';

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
for (const platform of platforms) {
  if (!await exists(platform)) cap('add', platform);
  if (platform === 'android') {
    await replace('android/variables.gradle', 'minSdkVersion = 24', 'minSdkVersion = 28');
    await replace('android/app/src/main/AndroidManifest.xml', 'android:allowBackup="true"', 'android:allowBackup="false" android:usesCleartextTraffic="false"');
    const host = new URL(config.server.url).hostname;
    const launcher = `            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>`;
    const oauth = `${launcher}

            <intent-filter>
                <action android:name="android.intent.action.VIEW" />
                <category android:name="android.intent.category.DEFAULT" />
                <category android:name="android.intent.category.BROWSABLE" />
                <data android:scheme="hybrx" android:host="${host}"
                      android:path="/connections/strava/callback" />
            </intent-filter>`;
    await replace('android/app/src/main/AndroidManifest.xml', launcher, oauth);
  } else {
    const plistPath = 'ios/App/App/Info.plist';
    const info = plist.parse(await readFile(plistPath, 'utf8'));
    info.NSHealthShareUsageDescription = 'Hybrx reads daily steps and workout summaries such as duration, distance, heart rate, power, cadence, elevation and calories. Data is sent to your account only after you select the specific synchronisation action.';
    info.CFBundleURLTypes = [{
      CFBundleURLName: config.appId,
      CFBundleURLSchemes: ['hybrx']
    }];
    await writeFile(plistPath, plist.build(info) + '\n');
    await writeFile('ios/App/App/App.entitlements', `<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict><key>com.apple.developer.healthkit</key><true/></dict></plist>\n`);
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
