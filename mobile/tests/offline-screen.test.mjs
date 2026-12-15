import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

/**
 * The offline screen on iPhone (15/12, Luca: «Su phone fa spesso questa schermata, poco fa a Mirko nuovo iscritto»).
 *
 * Capacitor's navigation delegate loads offline.html on every failed navigation, a cancelled one included: a page
 * replaced by the next tap (NSURLErrorCancelled, -999) or stopped by a policy (WebKit 102) said «Connessione non
 * disponibile» with the network working, and each «Riprova» cancelled the one before. Our controller puts a delegate in
 * front of Capacitor's: an interruption is not a failure, and after a real one the app tries again by itself. The Swift
 * is not compiled here (no Xcode): this reads the text that lands in the project, the mobile workflow compiles it.
 */
const prepare = readFileSync(new URL('../scripts/prepare.mjs', import.meta.url), 'utf8');
const literal = prepare.match(/const IOS_BRIDGE = `([\s\S]*?)`;/)?.[1];
const swift = literal === undefined ? '' : new Function('return `' + literal + '`;')();

function body(signature) {
  const start = swift.indexOf(signature);
  assert.ok(start >= 0, signature);
  return swift.slice(start, swift.indexOf('\n    }\n', start));
}

test('the guard stands in front of Capacitor\'s delegate as soon as the bridge is there', () => {
  assert.match(body('override func capacitorDidLoad()'), /guardTheNavigation\(\)/);
  const guardIt = body('private func guardTheNavigation()');
  assert.match(guardIt, /navigationGuard\.inner = inner/);
  assert.match(guardIt, /webView\.navigationDelegate = navigationGuard/);
  // The web view holds its delegate weakly: the controller keeps the guard alive.
  assert.match(swift, /private let navigationGuard = NavigationGuard\(\)/);
  assert.match(swift, /weak var inner: \(NSObject & WKNavigationDelegate\)\?/);
});

test('everything the guard does not answer goes on to Capacitor', () => {
  assert.match(body('override func responds(to aSelector: Selector!) -> Bool'), /inner\?\.responds\(to: aSelector\)/);
  assert.match(body('override func forwardingTarget(for aSelector: Selector!) -> Any?'), /return inner/);
  assert.match(body('func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!)'),
    /inner\?\.webView\?\(webView, didFinish: navigation\)/);
});

test('an interrupted navigation does not show the offline screen, a failed one does', () => {
  const interrupted = body('static func wasInterrupted(_ error: Error) -> Bool');
  assert.match(interrupted, /NSURLErrorDomain && error\.code == NSURLErrorCancelled/);
  assert.match(interrupted, /"WebKitErrorDomain" && error\.code == 102/);
  for (const signature of ['func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error)',
    'func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error)']) {
    const handler = body(signature);
    const skip = handler.indexOf('if Self.wasInterrupted(error) { return }');
    assert.ok(skip >= 0, `${signature}: an interruption stops here`);
    assert.ok(handler.indexOf('inner?.webView?(') > skip, `${signature}: Capacitor shows the screen only after`);
    assert.match(handler, /retryLater\(webView\)/, `${signature}: and the app tries again`);
  }
});

test('after a real failure the app tries the site again by itself, slower each time, only from the offline screen', () => {
  const retry = body('private func retryLater(_ webView: WKWebView)');
  assert.match(retry, /min\(30\.0, 5\.0 \* pow\(2\.0, Double\(attempts\)\)\)/);
  assert.match(retry, /webView\.isLoading \|\| webView\.url\?\.absoluteString != self\.offline\?\.absoluteString/);
  assert.match(retry, /webView\.load\(URLRequest\(url: home\)\)/);
  // A page that arrives puts the count back to the first, short wait.
  assert.match(body('func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!)'), /attempts = 0/);
});
