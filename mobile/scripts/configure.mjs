import { mkdir, writeFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { resolve } from 'node:path';

/** The token appended to the WebView's User-Agent; the server reads it (NativeAppAdvice). */
export const NATIVE_MARKER = 'HybrxApp/1';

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
      appendUserAgent: NATIVE_MARKER },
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
<p lang="en">Connection unavailable. Check your network and try again.</p>
<a href="${config.server.url}">Riprova / Retry</a></main></body></html>\n`;
  await writeFile('www/index.html', html);
  await writeFile('www/offline.html', html);
  await writeFile('www/offline.css', 'body{margin:0;background:#102238;color:#f5f7fa;font:18px system-ui}main{max-width:32rem;margin:20vh auto;padding:24px}a{display:inline-block;padding:14px 20px;background:#bce6fa;color:#102238;border-radius:12px}\n');
  return config;
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) await configure();
