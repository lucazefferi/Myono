// Rende il mock di «Inizia un allenamento» (23/10) con il foglio di stile vero dell'applicazione.
//   node docs/lavoro/mock-mobile/inizia/rendi.mjs
// Ogni schermo-*.html è il corpo della pagina: {{top}} la testata, {{bar}} la barra in basso, {{i:nome}} un'icona di
// fragments/icons.html, letta da lì e non copiata. Le immagini a 360 punti (il telefono più piccolo), densità 2,
// tavolozza neon: quella delle catture di Luca.
import { createRequire } from 'module';
import http from 'http';
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';

const require = createRequire('/opt/node22/lib/node_modules/');
const { chromium } = require('playwright');

const HERE = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(HERE, '../../../..');
const STATIC = path.join(ROOT, 'src/main/resources/static');
const TYPES = { '.css': 'text/css', '.js': 'text/javascript', '.svg': 'image/svg+xml', '.png': 'image/png',
  '.woff2': 'font/woff2', '.html': 'text/html; charset=utf-8', '.jpg': 'image/jpeg', '.webp': 'image/webp' };

const ICONS = {};
const src = fs.readFileSync(path.join(ROOT, 'src/main/resources/templates/fragments/icons.html'), 'utf8');
for (const m of src.matchAll(/<svg th:case="'([a-z0-9-]+)'"([\s\S]*?)<\/svg>/g)) {
  ICONS[m[1]] = ('<svg' + m[2] + '</svg>').replace(/\s*th:[a-z-]+="[^"]*"/g, '').replace(/<!--\/\*[\s\S]*?\*\/-->/g, '');
}

const TOP = `<nav class="top"><a class="logo" href="#"><span class="logo-mark" role="img" aria-label="Hybrx"></span><span class="beta-tag">Beta</span></a>
<details class="appearance"><summary><span class="swatch is-current swatch-neon"></span></summary></details>
<a class="rbtn" href="#"><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.8"><circle cx="12" cy="8" r="3.4"/><path d="M4.5 20a7.5 7.5 0 0 1 15 0"/></svg></a></nav>`;

const BAR = `<nav class="bottom-bar">
<a class="bar-icon" href="#">${ICONS.home}</a>
<a class="bar-icon" href="#">${ICONS.calendar}</a>
<a class="mic-fab" href="#"><svg class="mic-fab-mic" viewBox="0 0 24 24" width="26" height="26" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="2" width="6" height="12" rx="3"/><path d="M5 11a7 7 0 0 0 14 0"/><path d="M12 18v4M8 22h8"/></svg></a>
<a class="bar-icon" href="#">${ICONS.chat}</a>
<label class="bar-icon bar-menu"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"><path d="M4 7h16M4 12h16M4 17h16"/></svg></label>
</nav>`;

function page(body) {
  const filled = body.replaceAll('{{top}}', TOP).replaceAll('{{bar}}', BAR)
    .replace(/\{\{i:([a-z0-9-]+)\}\}/g, (_, n) => ICONS[n] ?? `[${n}?]`);
  return `<!DOCTYPE html><html lang="it" data-theme="dark" data-accent="neon"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<link rel="stylesheet" href="/css/app.css"><link rel="stylesheet" href="/css/live.css">
<link rel="stylesheet" href="/mock/mock.css"></head><body class="mm">${filled}</body></html>`;
}

const server = http.createServer((req, res) => {
  const url = decodeURIComponent(req.url.split('?')[0]);
  if (url.startsWith('/render/')) {
    res.writeHead(200, { 'Content-Type': TYPES['.html'] });
    return res.end(page(fs.readFileSync(path.join(HERE, url.slice(8)), 'utf8')));
  }
  const file = url.startsWith('/mock/') ? path.join(HERE, url.slice(6)) : path.join(STATIC, url);
  if (!fs.existsSync(file) || fs.statSync(file).isDirectory()) { res.writeHead(404); return res.end(); }
  res.writeHead(200, { 'Content-Type': TYPES[path.extname(file)] || 'application/octet-stream' });
  fs.createReadStream(file).pipe(res);
});
await new Promise(ok => server.listen(0, ok));
const PORT = server.address().port;

const browser = await chromium.launch({ executablePath: '/opt/pw-browsers/chromium' });
const p = await browser.newPage({ viewport: { width: 360, height: 780 }, deviceScaleFactor: 2 });
for (const name of fs.readdirSync(HERE).filter(f => /^schermo-.*\.html$/.test(f)).sort()) {
  await p.setViewportSize({ width: 360, height: 780 });
  await p.goto(`http://localhost:${PORT}/render/${name}`, { waitUntil: 'networkidle' });
  await p.evaluate(() => document.fonts.ready);
  // Alta quanto la pagina: la barra in basso è fissa, e così sta in fondo.
  const h = await p.evaluate(() => Math.max(780, document.documentElement.scrollHeight));
  await p.setViewportSize({ width: 360, height: h });
  await p.waitForTimeout(200);
  await p.screenshot({ path: path.join(HERE, name.replace('.html', '.jpg')), type: 'jpeg', quality: 85 });
  console.log('reso', name, h);
}
await browser.close();
server.close();
