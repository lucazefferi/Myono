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

test('iPhone: the tap opens a fixed page of the trusted origin by kind, never an address from the notification', () => {
  // 14/12: flames and new followers ring too. The payload carries only a kind word and, for a flame, the workout id:
  // the id is read as a UUID and the paths are written here, so nothing in the notification can name another site.
  const tap = body(swift, 'public func didReceive(response: UNNotificationResponse)', '\n    }\n');
  assert.match(tap, /getConfig\(\)\.getString\("origin"\)/);
  assert.match(tap, /base\.scheme == "https"/);
  assert.match(tap, /info\["kind"\] as\? String, target: info\["target"\] as\? String/);
  assert.doesNotMatch(tap, /userInfo\["(?!kind|target)/, 'only the kind and the target are read');
  const path = body(swift, 'static func pathOfTap(kind: String?, target: String?) -> String', '\n    }\n}');
  assert.match(path, /UUID\(uuidString: \$0\)/, 'the id is a UUID');
  assert.match(path, /case "flame", "activity":\s*guard let id = id else \{ return "\/notifiche" \}\s*return "\/activities\/" \+ id/);
  assert.match(path, /case "plan":\s*guard let id = id else \{ return "\/notifiche" \}\s*return "\/plans\/" \+ id/);
  assert.match(path, /case "follow", "notices":\s*return "\/notifiche"/);
  assert.match(path, /default:\s*return "\/chat"/);
  assert.match(swift, /willPresent\(notification: UNNotification\)[\s\S]*fromTheCoach && chatOnScreen\(\) \? \[\]/);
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

test('Android: only the coach is silent with the chat on screen, and the tap opens a fixed page of the trusted origin', () => {
  assert.match(service, /if \(kind == "chat" && chatOnScreen\) return/);
  assert.match(service, /putExtra\(OPEN_KIND, kind\)\.putExtra\(OPEN_TARGET, message\.data\["target"\]\?\.take\(36\)/);
  assert.match(service, /PendingIntent\.FLAG_IMMUTABLE/);
  const open = body(kotlin, 'private fun openIfAsked(intent: Intent?)', '/**');
  assert.match(open, /config\.getString\("origin"\)/);
  assert.match(open, /path\(pathOfTap\(kind, target\)\)/);
  assert.match(open, /page\.scheme != "https"/);
  const path = body(kotlin, 'private fun pathOfTap(kind: String, target: String?)', 'override fun');
  assert.match(path, /java\.util\.UUID\.fromString\(it\)/, 'the id is a UUID');
  assert.match(path, /"flame", "activity" -> id\?\.let \{ "\/activities\/\$it" \} \?: "\/notifiche"/);
  assert.match(path, /"plan" -> id\?\.let \{ "\/plans\/\$it" \} \?: "\/notifiche"/);
  assert.match(path, /"follow", "notices" -> "\/notifiche"/);
  assert.match(path, /else -> "\/chat"/);
});

test('Android: the page says the chat is on screen only while the app is in front', () => {
  // 08/12, dal telefono di Luca: scritto al coach e premuto Home, la risposta arrivava alla pagina ancora viva in
  // sottofondo, lo scambio ridiceva «chat» sopra il «non più» di handleOnStop, e la notifica di quella risposta si buttava.
  const shown = body(kotlin, 'fun chatShown(call: PluginCall)', '@PluginMethod');
  assert.match(shown, /lifecycle\.currentState\.isAtLeast\(Lifecycle\.State\.RESUMED\)/);
  assert.match(kotlin, /import androidx\.lifecycle\.Lifecycle/);
  assert.match(kotlin, /override fun handleOnStop\(\) \{ CoachMessagingService\.chatOnScreen = false \}/);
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

/* The page module that registers the phone, run for real with a fake phone, window, document, storage and fetch. */
const phoneModule = (() => {
  const from = page.lastIndexOf('(function () {', page.indexOf("var DONE_KEY = 'myono-push-day'"));
  const to = page.indexOf('\n})();', from);
  assert.ok(from >= 0 && to > from);
  return page.slice(from, to + '\n})();'.length);
})();

function storage() {
  const values = new Map();
  return {
    values,
    getItem: (key) => (values.has(key) ? values.get(key) : null),
    setItem: (key, value) => values.set(key, String(value)),
    removeItem: (key) => values.delete(key),
  };
}

/* Loads a page with the module; the phone's 30 seconds pass in 5 ms. */
async function openAPage(localStorage, { phone, signedIn = true, consentsJustOn = false, switchOn = true,
  path = '/dashboard', visibility = 'visible', quiet = false }) {
  const sent = [];
  const window = {
    Capacitor: { isNativePlatform: () => true, Plugins: { MyonoHealth: phone } },
    localStorage, location: { pathname: path },
    setTimeout: (run, ms) => setTimeout(run, ms >= 30000 ? 5 : ms), clearTimeout, addEventListener() {},
  };
  const section = consentsJustOn ? {
    hidden: true,
    querySelector: (selector) => (selector === '.consent-now' || selector === '[aria-checked="true"]' ? {} : null),
  } : null;
  const document = {
    readyState: 'complete',
    visibilityState: visibility,
    body: { hasAttribute: (name) => name === 'data-zone' && signedIn },
    addEventListener() {},
    querySelector(selector) {
      if (selector === 'meta[name="_csrf"]') return { content: 'token' };
      if (selector === 'meta[name="_csrf_header"]') return { content: 'X-CSRF-TOKEN' };
      if (selector === '[data-push-section]') return section;
      if (selector === '[data-quiet]') return quiet ? {} : null;
      return null;
    },
  };
  const fetch = (url, options = {}) => {
    sent.push({ url, method: options.method || 'GET', body: options.body ? JSON.parse(options.body) : null });
    if (url === '/api/notifiche') return Promise.resolve({ ok: true, status: 200, json: () => Promise.resolve({ on: switchOn }) });
    return Promise.resolve({ ok: true, status: 204 });
  };
  new Function('window', 'document', 'fetch', 'HTMLFormElement', phoneModule)(window, document, fetch, class {});
  await new Promise((resolve) => setTimeout(resolve, 20));
  return sent;
}

const today = new Date().toISOString().slice(0, 10);
const refusing = (code) => ({
  enableNotifications: () => Promise.reject(Object.assign(new Error(code), { code })),
  notificationStatus: () => Promise.resolve({ state: 'granted' }),
});
const giving = {
  enableNotifications: () => Promise.resolve({ platform: 'FCM', token: 't'.repeat(140) }),
  notificationStatus: () => Promise.resolve({ state: 'granted' }),
};

test('page: a refusal on the phone is told to the server, and the day ends only at the second', async () => {
  const memory = storage();
  const first = await openAPage(memory, { phone: refusing('FAILED') });
  assert.deepEqual(first.filter((r) => r.url === '/api/notifiche/rifiuto').map((r) => r.body), [{ code: 'FAILED' }]);
  assert.notEqual(memory.getItem('myono-push-day'), today, 'one refusal does not end the day');
  assert.equal(memory.getItem('myono-push-tries'), `${today}:1`);

  const second = await openAPage(memory, { phone: refusing('UNAVAILABLE') });
  assert.deepEqual(second.filter((r) => r.url === '/api/notifiche/rifiuto').map((r) => r.body), [{ code: 'UNAVAILABLE' }]);
  assert.equal(memory.getItem('myono-push-day'), today, 'the second does');

  assert.deepEqual(await openAPage(memory, { phone: refusing('FAILED') }), [], 'and the day after it, nothing is asked');
});

test('page: the reasons the page finds itself are told too, and a code it does not know is OTHER', async () => {
  const off = { enableNotifications: () => Promise.reject(new Error('x')), notificationStatus: () => Promise.resolve({ state: 'denied' }) };
  const empty = { enableNotifications: () => Promise.resolve({ platform: 'FCM' }), notificationStatus: () => Promise.resolve({ state: 'granted' }) };
  for (const [phone, code] of [[off, 'SETTINGS'], [empty, 'EMPTY'], [refusing('SOMETHING_NEW'), 'OTHER']]) {
    const sent = await openAPage(storage(), { phone });
    assert.deepEqual(sent.filter((r) => r.url === '/api/notifiche/rifiuto').map((r) => r.body), [{ code }], code);
  }
});

test('page: the phone registered ends the day and the tries; the switch off ends it without a word', async () => {
  const memory = storage();
  await openAPage(memory, { phone: refusing('FAILED') });
  const sent = await openAPage(memory, { phone: giving });
  assert.deepEqual(sent.map((r) => r.url), ['/api/notifiche', '/api/notifiche/dispositivo']);
  assert.equal(memory.getItem('myono-push-day'), today);
  assert.equal(memory.getItem('myono-push-tries'), null);

  const off = storage();
  const quiet = await openAPage(off, { phone: refusing('FAILED'), switchOn: false });
  assert.deepEqual(quiet.map((r) => r.url), ['/api/notifiche']);
  assert.equal(off.getItem('myono-push-day'), today);
});

test('page: the setup and the questions of a plan do not ask for the notifications, the page after them does', async () => {
  const memory = storage();
  assert.deepEqual(await openAPage(memory, { phone: giving, quiet: true, path: '/welcome/body' }), []);
  assert.equal(memory.getItem('myono-push-day'), null, 'and the day is not used up');
  assert.deepEqual((await openAPage(memory, { phone: giving })).map((r) => r.url), ['/api/notifiche', '/api/notifiche/dispositivo']);
});

test('page: one round at a time, and the sign-in page clears the day and the tries', async () => {
  const memory = storage();
  const sent = await openAPage(memory, { phone: refusing('FAILED'), consentsJustOn: true });
  assert.equal(sent.filter((r) => r.url === '/api/notifiche').length, 1);
  assert.equal(memory.getItem('myono-push-tries'), `${today}:1`);

  memory.setItem('myono-push-day', today);
  assert.deepEqual(await openAPage(memory, { phone: giving, signedIn: false }), []);
  assert.equal(memory.getItem('myono-push-day'), null);
  assert.equal(memory.getItem('myono-push-tries'), null);
});

test('page: a phone that does not answer is told as TIMEOUT, and it is not a try; the answer that comes later counts', async () => {
  const silent = storage();
  const never = { enableNotifications: () => new Promise(() => {}), notificationStatus: () => Promise.resolve({ state: 'granted' }) };
  const sent = await openAPage(silent, { phone: never });
  assert.deepEqual(sent.filter((r) => r.url === '/api/notifiche/rifiuto').map((r) => r.body), [{ code: 'TIMEOUT' }]);
  assert.equal(silent.getItem('myono-push-tries'), null, 'not a try');
  assert.equal(silent.getItem('myono-push-day'), null);

  const late = storage();
  const slowNo = {
    enableNotifications: () => new Promise((_, no) => setTimeout(() => no(Object.assign(new Error('no'), { code: 'DENIED' })), 15)),
    notificationStatus: () => Promise.resolve({ state: 'granted' }),
  };
  const both = await openAPage(late, { phone: slowNo });
  assert.deepEqual(both.filter((r) => r.url === '/api/notifiche/rifiuto').map((r) => r.body), [{ code: 'TIMEOUT' }, { code: 'DENIED' }]);
  assert.equal(late.getItem('myono-push-tries'), `${today}:1`);

  const apple = await openAPage(storage(), { phone: refusing('TIMEOUT') });
  assert.deepEqual(apple.filter((r) => r.url === '/api/notifiche/rifiuto').map((r) => r.body), [{ code: 'TIMEOUT' }]);
});

test('page: the chat clears the notifications and says it is on screen only while it is seen', async () => {
  const calls = [];
  const phone = {
    ...giving,
    chatShown: (options) => { calls.push(['chatShown', options.on]); return Promise.resolve(); },
    clearNotifications: () => { calls.push(['clear']); return Promise.resolve(); },
  };
  await openAPage(storage(), { phone, path: '/chat' });
  assert.deepEqual(calls, [['chatShown', true], ['clear']]);

  calls.length = 0;
  await openAPage(storage(), { phone, path: '/chat', visibility: 'hidden' });
  assert.deepEqual(calls, [['chatShown', false]], 'a reply swapped in after Home wiped its own notification');
});

test('native: the notifications are cleared only with the app in front', () => {
  const android = body(kotlin, 'fun clearNotifications(call: PluginCall)', '@PluginMethod');
  assert.match(android, /if \(activity\.lifecycle\.currentState\.isAtLeast\(Lifecycle\.State\.RESUMED\)\)\s*\{?\s*androidx\.core\.app\.NotificationManagerCompat\.from\(context\)\.cancelAll\(\)/);
  const ios = body(swift, '@objc func clearNotifications', '@objc func');
  assert.match(ios, /if UIApplication\.shared\.applicationState == \.active \{\s*UNUserNotificationCenter\.current\(\)\.removeAllDeliveredNotifications\(\)/);
});

test('native: the chat stops being on screen as soon as the app is not active', () => {
  assert.match(kotlin, /override fun handleOnPause\(\) \{[^}]*CoachMessagingService\.chatOnScreen = false \}/);
  const ios = body(swift, 'private func chatOnScreen() -> Bool', '\n    }\n');
  assert.match(ios, /^[^\n]*\n\s*guard UIApplication\.shared\.applicationState == \.active else \{ return false \}/);
});

test('Android: a notification wears the one-colour mark, never the launcher icon', () => {
  // 14/12, Luca: «perché non c'è icona app?». Android draws a small icon from its alpha, and the coloured launcher icon was a blob.
  const run = readFileSync('health-plugin/android/src/main/java/app/myono/health/RunTrackingService.kt', 'utf8');
  const mark = readFileSync('health-plugin/android/src/main/res/drawable/ic_stat_myono.xml', 'utf8');
  for (const [name, source] of [['CoachMessagingService', service], ['RunTrackingService', run]]) {
    assert.doesNotMatch(source, /setSmallIcon\(applicationInfo\.icon\)/, name);
    assert.match(source, /setSmallIcon\(R\.drawable\.ic_stat_myono\)/, name);
    assert.match(source, /setColor\(getColor\(R\.color\.myono_notification\)\)/, name);
  }
  assert.match(mark, /<vector/);
  assert.match(mark, /android:fillType="evenOdd"/);
  assert.doesNotMatch(mark, /android:fillColor="#(?!FFFFFFFF)/);
});

test('Android: a social or coach notification shows the coloured app icon beside the text, tinted magenta', () => {
  // 14/12, Luca: «perché non puoi usare l'icona dell'App come iPhone?» and «col magenta non col ciano».
  const colours = readFileSync('health-plugin/android/src/main/res/values/myono_push.xml', 'utf8');
  assert.match(service, /\.setLargeIcon\(appIcon\(\)\)/);
  assert.match(service, /packageManager\.getApplicationIcon\(packageName\)/);
  assert.match(colours, /<color name="myono_notification">#FFFF009F<\/color>/);
});
