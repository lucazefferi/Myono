import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

const androidPath = new URL('../health-plugin/android/src/main/java/app/hybrx/health/HybrxHealthPlugin.kt', import.meta.url);
const iosPath = new URL('../health-plugin/ios/Sources/HybrxHealth/HybrxHealthPlugin.swift', import.meta.url);

test('every native health read is gated by a platform confirmation', async () => {
  const [android, ios] = await Promise.all([
    readFile(androidPath, 'utf8'), readFile(iosPath, 'utf8')
  ]);
  assert.match(android, /AlertDialog\.Builder\(activity\)/);
  assert.match(android, /setPositiveButton\("Continua"\)/);
  assert.match(android, /authorizeRead\(call, kind, requested\)/);
  assert.match(ios, /UIAlertController\(title: "Conferma accesso ai dati salute"/);
  assert.match(ios, /UIAlertAction\(title: "Continua"/);
  assert.match(ios, /confirmed\(\)/);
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
