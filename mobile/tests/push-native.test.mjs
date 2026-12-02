import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

/*
 * Le notifiche dei messaggi del coach nell'app (27/11, DECISIONI 2026-11-28 (2)). Qui non si compila il codice nativo:
 * le regole si tengono sul sorgente, e la build del workflow `mobile` le compila.
 */
const swift = readFileSync('health-plugin/ios/Sources/MyonoHealth/MyonoHealthPlugin.swift', 'utf8');
const kotlin = readFileSync('health-plugin/android/src/main/java/app/myono/health/MyonoHealthPlugin.kt', 'utf8');
const service = readFileSync('health-plugin/android/src/main/java/app/myono/health/CoachMessagingService.kt', 'utf8');
const manifest = readFileSync('health-plugin/android/src/main/AndroidManifest.xml', 'utf8');
const gradle = readFileSync('health-plugin/android/build.gradle', 'utf8');
const prepare = readFileSync('scripts/prepare.mjs', 'utf8');
const pkg = readFileSync('package.json', 'utf8');
const page = readFileSync('../src/main/resources/static/js/app.js', 'utf8');
const workflow = readFileSync('../.github/workflows/mobile.yml', 'utf8');

function body(source, start, end) {
  const from = source.indexOf(start);
  assert.ok(from >= 0, start);
  const to = source.indexOf(end, from + start.length);
  return source.slice(from, to < 0 ? undefined : to);
}

test('iPhone: every notification command answers the trusted page only', () => {
  for (const name of ['notificationStatus', 'enableNotifications', 'clearNotifications']) {
    assert.match(swift, new RegExp(`CAPPluginMethod\\(name: "${name}"`), name);
    assert.match(body(swift, `@objc func ${name}`, '@objc func'), /self\.trusted\(self\.bridge\?\.webView\?\.url\)/, name);
  }
});

test('iPhone: the tap opens the chat of the trusted origin, never an address from the notification', () => {
  const tap = body(swift, 'public func didReceive(response: UNNotificationResponse)', '\n    }\n}');
  assert.match(tap, /getConfig\(\)\.getString\("origin"\)/);
  assert.match(tap, /"\/chat"/);
  assert.doesNotMatch(tap, /userInfo/, 'nothing read from the payload');
  assert.match(swift, /willPresent\(notification: UNNotification\)[\s\S]*chatOnScreen\(\) \? \[\]/);
});

test('iPhone: the push entitlement only with MYONO_IOS_PUSH, and the token forwarded by the AppDelegate', () => {
  assert.match(prepare, /if \(process\.env\.MYONO_IOS_PUSH === 'true'\) entitlements\['aps-environment'\] = 'production';/);
  assert.match(prepare, /didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data[\s\S]*capacitorDidRegisterForRemoteNotifications/);
  assert.match(prepare, /delegate\.includes\('didRegisterForRemoteNotificationsWithDeviceToken'\) \? '' : IOS_PUSH_FORWARDING/);
});

test('iPhone: the TestFlight signature keeps the push entitlement the build asked for', () => {
  // 02/12: la firma di TestFlight riscriveva i permessi a mano, solo Salute e password, e l'app arrivava senza
  // aps-environment: iOS non dava il codice, e nessun iPhone si registrava (GET /api/notifiche sì, POST mai).
  const publish = workflow.slice(workflow.indexOf('publish-testflight:'));
  assert.match(publish, /MYONO_IOS_PUSH: \$\{\{ vars\.MYONO_IOS_PUSH \}\}/, 'the publish job knows if push is on');
  assert.match(publish, /profile Entitlements:aps-environment/, 'the profile is checked for Push Notifications');
  assert.match(publish, /Add :aps-environment string production/, 'the signature asks for it');
  assert.match(publish, /grep -q 'aps-environment' "\$RUNNER_TEMP\/signed\.plist"/, 'and the signed app is checked');
});

test('Android: every notification command answers the trusted page only', () => {
  for (const name of ['notificationStatus', 'enableNotifications', 'clearNotifications', 'chatShown']) {
    assert.match(body(kotlin, `fun ${name}(call: PluginCall)`, '@PluginMethod'), /trustedPage\(\)/, name);
  }
});

test('Android: Firebase only for messages, the permission declared, the service private', () => {
  assert.match(gradle, /com\.google\.firebase:firebase-messaging:\d+\.\d+\.\d+/);
  assert.doesNotMatch(gradle, /firebase-analytics|firebase-bom|google-services/);
  assert.match(manifest, /android\.permission\.POST_NOTIFICATIONS/);
  assert.match(manifest, /firebase_messaging_auto_init_enabled" android:value="false"/);
  assert.match(manifest, /firebase_analytics_collection_deactivated" android:value="true"/);
  assert.match(manifest, /CoachMessagingService" android:exported="false"/);
});

test('Android: the notification is silent with the chat on screen, and the tap opens the chat of the trusted origin', () => {
  assert.match(service, /if \(chatOnScreen\) return/);
  assert.match(service, /putExtra\(OPEN_CHAT, true\)/);
  assert.match(service, /PendingIntent\.FLAG_IMMUTABLE/);
  const open = body(kotlin, 'private fun openChatIfAsked(intent: Intent?)', 'override fun');
  assert.match(open, /config\.getString\("origin"\)/);
  assert.match(open, /path\("\/chat"\)/);
});

test('Android: the Firebase values come from the workflow only, each with its shape, all four or none', () => {
  const firebase = body(prepare, 'async function configureAndroidFirebase(env)', '\n}\n');
  for (const name of ['MYONO_FCM_APP_ID', 'MYONO_FCM_SENDER_ID', 'MYONO_FCM_PROJECT_ID', 'MYONO_FCM_API_KEY']) {
    assert.match(firebase, new RegExp(`env\\.${name}`), name);
  }
  assert.match(firebase, /all four MYONO_FCM_\* values, or none/);
  assert.match(firebase, /has not the expected shape/);
});

test('no third-party notification plugin: S-035, every registered plugin is callable from the page', () => {
  assert.doesNotMatch(pkg, /push-notifications|local-notifications|firebase/);
});

test('the page asks the server first, registers with the session, and gives the token to «Esci»', () => {
  assert.match(page, /fetch\('\/api\/notifiche'/);
  assert.match(page, /fetch\('\/api\/notifiche\/dispositivo'/);
  assert.match(page, /field\.name = 'pushToken'/);
  assert.match(page, /status\.state === 'denied'/);
});

test('page: the day is marked only after the phone is done, and the sign-in page clears it', () => {
  // Revisione del 28/11: segnato prima della richiesta, la pagina d'accesso consumava il giorno e il telefono non si
  // registrava fino a domani; e un altro atleta sullo stesso telefono non si prendeva la riga.
  const register = body(page, 'function registerThePhone(force)', '\n  }\n');
  const firstFetch = register.indexOf('fetch(');
  assert.ok(firstFetch > 0);
  assert.doesNotMatch(register.slice(0, firstFetch), /write\(DONE_KEY, today\(\)\);\s*fetch/, 'not marked before asking');
  assert.match(register, /var done = function \(\) \{ write\(DONE_KEY, today\(\)\)/);
  assert.match(register, /hasAttribute\('data-zone'\)\) \{\s*write\(DONE_KEY, null\);\s*return;/);
  assert.match(register, /response\.ok \|\| response\.status === 409\) done\(\)/);
});
