import test from 'node:test';
import assert from 'node:assert/strict';
import { configuration, NATIVE_MARKER, MIN_WEBVIEW_VERSION } from '../scripts/configure.mjs';
import { createRequire } from 'node:module';
const require = createRequire(import.meta.url);

test('only an exact HTTPS origin can be built into the app', () => {
  for (const url of ['', 'http://myono.example.com', 'https://myono.example.com/path',
    'https://user:secret@myono.example.com', 'https://myono.example.com?url=evil',
    'https://myono.example.com#fragment', 'https://myono.example.com:8443',
    'javascript:alert(1)', 'https://localhost', 'https://127.0.0.1']) {
    assert.throws(() => configuration({ MYONO_APP_URL: url }), undefined, url);
  }
  const config = configuration({ MYONO_APP_URL: 'https://myono.example.com/' });
  assert.equal(config.server.url, 'https://myono.example.com');
  assert.equal(config.plugins.MyonoHealth.origin, config.server.url);
  assert.deepEqual(config.server.allowNavigation, []);
  assert.equal(config.server.cleartext, false);
  assert.equal(config.loggingBehavior, 'none');
  assert.deepEqual(config.includePlugins, ['@myono/health']);
});

test('the container tells the server it is the container', () => {
  // The server draws "available in the app" for anything else, so a marker that goes missing on one
  // platform is a phone that is shown a page telling it to open the app it is already inside.
  const config = configuration({ MYONO_APP_URL: 'https://myono.example.com' });
  assert.match(NATIVE_MARKER, /^MyonoApp\/\d+$/);
  for (const value of [config.appendUserAgent, config.android.appendUserAgent,
    config.ios.appendUserAgent]) {
    assert.equal(value, NATIVE_MARKER);
  }
});

/**
 * Scan S-123: Capacitor accepts a WebView from version 60, and on one without the document-start
 * script and the message listener the bridge injects itself into the HTML stream - the page loses
 * the server's CSP - and becomes a JavaScript interface every frame can see. Below the floor the
 * container shows its own page and never opens our origin.
 */
test('an old WebView gets the offline page, not our origin', () => {
  const config = configuration({ MYONO_APP_URL: 'https://myono.example.com' });
  assert.equal(config.android.minWebViewVersion, MIN_WEBVIEW_VERSION);
  assert.ok(MIN_WEBVIEW_VERSION >= 100, 'well above Capacitor\'s default of 60');
  assert.equal(config.server.errorPath, 'offline.html', 'what an old WebView is shown instead');
});

test('an invalid application identity cannot enter generated native project files', () => {
  assert.throws(() => configuration({ MYONO_APP_URL: 'https://myono.example.com', MYONO_APP_ID: 'x;echo bad' }));
});

test('the patched xcode dependency still generates valid project identifiers', () => {
  const project = require('xcode').project('unused.pbxproj');
  project.hash = { project: { objects: {} } };
  assert.match(project.generateUuid(), /^[A-F0-9]{24}$/);
});
