import { mkdir, writeFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { resolve } from 'node:path';

/** The token appended to the WebView's User-Agent; the server reads it (NativeAppAdvice). */
export const NATIVE_MARKER = 'HybrxApp/1';

/**
 * The oldest Android System WebView the container opens our origin in (scan S-123).
 *
 * Capacitor accepts one from version 60. Without the document-start script the bridge injects itself
 * into the HTML stream and fetches our pages through HttpURLConnection, so the server's CSP,
 * Permissions-Policy and Referrer-Policy are lost; without the message listener it becomes a
 * JavaScript interface every frame can see. Both are checked by feature at runtime, and the exact
 * first version that has both is not written down anywhere we could read: 120 (late 2023) is well
 * past both. A phone below it has had no WebView update in years; it gets the offline page, which
 * says to update the WebView, instead of our origin without its protections.
 */
export const MIN_WEBVIEW_VERSION = 120;

/** URL and app identity are build inputs, never arguments accepted from a web page or deep link. */
export function configuration(env) {
  const url = new URL(env.HYBRX_APP_URL || '');
  if (url.protocol !== 'https:' || url.username || url.password || url.search || url.hash ||
      url.pathname !== '/' || url.port || !url.hostname.includes('.') ||
      url.hostname === 'localhost' || /^\d+(\.\d+){3}$/.test(url.hostname)) {
    throw new Error('HYBRX_APP_URL must be a public HTTPS origin with no path, credentials, query or fragment');
  }
  const appId = env.HYBRX_APP_ID || 'app.hybrx.mobile';
  if (!/^[a-z][a-z0-9]*(\.[a-z][a-z0-9]*){2,}$/.test(appId)) throw new Error('Invalid HYBRX_APP_ID');
  return {
    appId, appName: 'Hybrx', webDir: 'www', loggingBehavior: 'none',
    includePlugins: ['@capacitor/app', '@capacitor/browser', '@hybrx/health'],
    server: { url: url.origin, cleartext: false, allowNavigation: [], errorPath: 'offline.html' },
    // How the server knows it is drawing for the container. The same pages are served to both, and
    // the sections that need the phone's health store say "available in the app" to a browser
    // rather than offering buttons that reach no bridge. The number is the bridge contract, not
    // the app version: raise it when the pages must be able to tell an old container from a new
    // one. It decides what is drawn and never what is allowed - anybody can send this string, and
    // all it buys them is a button with nothing behind it.
    appendUserAgent: NATIVE_MARKER,
    android: { allowMixedContent: false, webContentsDebuggingEnabled: false,
      appendUserAgent: NATIVE_MARKER, minWebViewVersion: MIN_WEBVIEW_VERSION },
    ios: { webContentsDebuggingEnabled: false, preferredContentMode: 'mobile',
      appendUserAgent: NATIVE_MARKER },
    plugins: { HybrxHealth: { origin: url.origin }, CapacitorHttp: { enabled: false } }
  };
}

export async function configure(env = process.env) {
  const config = configuration(env);
  await mkdir('www', { recursive: true });
  await writeFile('capacitor.config.json', JSON.stringify(config, null, 2) + '\n');
  const html = `<!doctype html>
<html lang="it"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'self'; base-uri 'none'; form-action 'none'">
<title>Hybrx</title><link rel="stylesheet" href="offline.css"></head>
<body><main><h1>Hybrx</h1><p>Connessione non disponibile. Controlla la rete e riprova.</p>
<p>Se la rete funziona, aggiorna il telefono (su Android: «Android System WebView» dal Play Store).</p>
<p lang="en">Connection unavailable. Check your network and try again.</p>
<p lang="en">If the network works, update your phone (on Android: "Android System WebView" from the Play Store).</p>
<a href="${config.server.url}">Riprova / Retry</a></main></body></html>\n`;
  await writeFile('www/index.html', html);
  await writeFile('www/offline.html', html);
  await writeFile('www/offline.css', 'body{margin:0;background:#102238;color:#f5f7fa;font:18px system-ui}main{max-width:32rem;margin:20vh auto;padding:24px}a{display:inline-block;padding:14px 20px;background:#bce6fa;color:#102238;border-radius:12px}\n');
  return config;
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) await configure();
