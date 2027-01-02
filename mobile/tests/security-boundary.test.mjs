import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

const androidPath = new URL('../health-plugin/android/src/main/java/app/myono/health/MyonoHealthPlugin.kt', import.meta.url);
const iosPath = new URL('../health-plugin/ios/Sources/MyonoHealth/MyonoHealthPlugin.swift', import.meta.url);

/*
 * I permessi si chiedono con i popup di sistema, una volta, e solo per quello che non e' mai stato chiesto (20/10, Davide
 * e Luca: «Non deve apparire un pop-up ogni volta che importiamo un dato. Una volta che l'utente ha consentito, i pop-up
 * rimangono in vigore per sempre. [...] deve apparire solo ed esclusivamente il pop-up relativo a quei dati»). Fino ad
 * allora ogni lettura - anche quella automatica all'apertura - mostrava prima una conferma nostra, «Conferma accesso ai
 * dati salute»: quattro popup a ogni sincronizzazione. Quella conferma e' tolta; restano l'origine della pagina, il
 * consenso tenuto dal server e il permesso del sistema, che HealthKit chiede solo per i tipi mai chiesti e che su
 * Android si chiede solo per i permessi mai chiesti.
 */
test('a read asks the system only for what was never asked, and shows no confirmation of ours', async () => {
  const [android, ios] = await Promise.all([
    readFile(androidPath, 'utf8'), readFile(iosPath, 'utf8')
  ]);
  const code = text => text.replace(/\/\*[\s\S]*?\*\//g, '').replace(/^\s*\/\/.*$/gm, '');
  assert.doesNotMatch(code(ios), /Conferma accesso ai dati salute/);
  assert.doesNotMatch(code(ios), /UIAlertController/);
  assert.doesNotMatch(code(android), /Conferma accesso ai dati salute/);
  assert.doesNotMatch(code(android), /AlertDialog/);
  // L'origine resta il primo cancello, su tutti e due.
  assert.match(ios, /guard trusted\(bridge\?\.webView\?\.url\) else \{ call\.reject\("Origin refused", "ORIGIN"\)/);
  assert.match(android, /if \(!trustedPage\(\)\) \{ call\.reject\("Origin refused", "ORIGIN"\)/);
  // Android: la schermata di Health Connect solo per i permessi mai chiesti, anche quelli necessari.
  const kotlin = code(android);
  const authorize = kotlin.slice(kotlin.indexOf('private fun authorizeRead'), kotlin.indexOf('private fun continueRead'));
  assert.match(authorize, /val ask = notYetAsked\(requested - granted\)/);
});

test('Android consumes Health Connect pages and both platforms signal truncation', async () => {
  const [android, ios] = await Promise.all([
    readFile(androidPath, 'utf8'), readFile(iosPath, 'utf8')
  ]);
  assert.match(android, /pageToken = response\.pageToken/);
  assert.match(android, /while \(pageToken != null && sessions\.size < MAX_WORKOUTS\)/);
  assert.match(android, /put\("truncated", result\.truncated\)/);
  // Calcolato prima della lettura dei lap, che arriva dopo in una catena di statistiche.
  assert.match(ios, /let truncated = all\.count > 500/);
  assert.match(ios, /"truncated": truncated/);
});

// Scan S-033: i link mailto: (informativa, termini, piè di pagina) venivano ingoiati in silenzio, e
// sono il canale per esercitare i diritti GDPR. Aprono l'app della posta, solo da una pagina nostra,
// e la WebView non li carica mai.
test('mailto links open the mail app from a trusted page, and are never loaded in the WebView', async () => {
  const [android, ios] = await Promise.all([
    readFile(androidPath, 'utf8'), readFile(iosPath, 'utf8')
  ]);
  assert.match(android, /url\.scheme == "mailto" && trustedPage\(\)[\s\S]{0,120}Intent\.ACTION_SENDTO/);
  assert.match(ios, /url\.scheme == "https" \|\| url\.scheme == "mailto",\s*trusted\(bridge\?\.webView\?\.url\)/);
});

// 02/01, Luca: «il turnstile sull'app iPhone non compare», and the sign-up was refused with no token. iOS asks the plugin
// about frames too (Android only about the page), and it refused every document that was not ours: Cloudflare's frame as
// well. The host is the one the server's CSP opens, and nothing else: the two are read together.
test('on iPhone the frame of Cloudflare\'s check loads inside a page, never as the page, and no other host does', async () => {
  const [ios, policy] = await Promise.all([
    readFile(iosPath, 'utf8'),
    readFile(new URL('../../src/main/java/app/myono/config/PageContentSecurity.java', import.meta.url), 'utf8')
  ]);
  const host = policy.match(/TURNSTILE = "https:\/\/([^"]+)"/)[1];
  assert.ok(ios.includes('url.scheme == "https" && url.host == "' + host + '"'), 'the host of the CSP');
  const decision = ios.split('override public func shouldOverrideLoad')[1].split('\n    }\n')[0];
  assert.match(decision, /if action\.targetFrame\?\.isMainFrame == false, isTheCheck\(url\) \|\| url\.scheme == "about" \{ return false \}/);
  // One foreign host in the whole decision, and the page itself still goes to the browser or is refused.
  assert.equal(ios.match(/url\.host == "(?!localhost")/g).length, 1);
  assert.match(decision, /return true\s*$/);
});

// I lap dal telefono (25/09): i due plugin li mandano con i nomi che la pagina legge
// (validateWorkoutResult, cleanLaps). Un nome cambiato da una parte sola non fa errori: i lap
// spariscono e basta, e la pagina resta senza tabella. Qui non si compila il codice nativo, quindi il
// contratto si tiene sul sorgente.
test('i due plugin mandano i lap con i nomi che la pagina legge', async () => {
  const [android, ios, page] = await Promise.all([
    readFile(androidPath, 'utf8'), readFile(iosPath, 'utf8'),
    readFile(new URL('../../src/main/resources/static/js/health-sync.js', import.meta.url), 'utf8')
  ]);
  assert.match(page, /cleanLaps\(workout\.laps,/);
  for (const key of ['elapsedSeconds', 'distanceMeters']) {
    assert.match(page, new RegExp('lap\\.' + key + '\\b'));
  }
  assert.match(android, /row\.put\("laps", it\)/);
  assert.match(android, /put\("elapsedSeconds", seconds\)/);
  assert.match(android, /row\.put\("distanceMeters", it\)/);
  assert.match(ios, /rows\[row\]\["laps"\] = measured\[row\]/);
  assert.match(ios, /\["elapsedSeconds": interval\.duration\]/);
  assert.match(ios, /\["distanceMeters"\] = meters/);
  // E al più 500, come il server (ActivityLap.MOST_LAPS).
  assert.match(android, /const val MAX_LAPS = 500/);
  assert.match(ios, /if kept\.count == 500 \{ break \}/);
});
