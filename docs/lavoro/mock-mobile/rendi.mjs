// Rende le schermate del mock in immagini, con il foglio di stile vero dell'applicazione.
//
//   node docs/lavoro/mock-mobile/rendi.mjs            tutte le schermate
//   node docs/lavoro/mock-mobile/rendi.mjs 01 08      solo quelle che cominciano così
//   node docs/lavoro/mock-mobile/rendi.mjs --cartella home-tre-proposte --accento atomic
//                                                     le proposte di una cartella sua, immagini accanto
//   … --larghezza 360                                 alla larghezza del telefono più piccolo («-360» nel nome)
//
// Ogni file in schermi/ è il corpo di una pagina: {{top}} diventa la testata dell'applicazione,
// {{bar}} la barra in basso, {{i:nome}} un'icona di icone.svg. Il resto (testa, fogli di stile, tema)
// lo mette questo script, così le schermate non ripetono trenta volte le stesse righe.
//
// Le immagini vanno in img/, una per tema, a 390 punti di larghezza e densità 2 - il telefono più
// comune, come chiede la skill controllo-ui. Playwright e Chromium sono quelli già installati.
import { createRequire } from 'module';
import http from 'http';
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';

const require = createRequire('/opt/node22/lib/node_modules/');
const { chromium } = require('playwright');

const HERE = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(HERE, '../../..');
const STATIC = path.join(ROOT, 'src/main/resources/static');
const TYPES = { '.css': 'text/css', '.js': 'text/javascript', '.svg': 'image/svg+xml', '.png': 'image/png',
  '.woff2': 'font/woff2', '.html': 'text/html; charset=utf-8', '.jpg': 'image/jpeg', '.webp': 'image/webp' };

const TOP = `<nav class="top"><a class="logo" href="#"><span class="logo-mark" role="img" aria-label="Hybrx"></span></a>
<details class="appearance"><summary><span class="swatch is-current swatch-tiffany"></span>
<svg class="icon-dark" viewBox="0 0 24 24" width="16.5" height="16.5" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><path d="M20 14.5A8.5 8.5 0 0 1 9.5 4a7.5 7.5 0 1 0 10.5 10.5z"/></svg>
<svg class="icon-light" viewBox="0 0 24 24" width="16.5" height="16.5" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><circle cx="12" cy="12" r="4.2"/><path d="M12 3v2M12 19v2M3 12h2M19 12h2M5.6 5.6 7 7M17 17l1.4 1.4M18.4 5.6 17 7M7 17l-1.4 1.4"/></svg></summary></details>
<a class="rbtn" href="#"><svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.8"><circle cx="12" cy="8" r="3.4"/><path d="M4.5 20a7.5 7.5 0 0 1 15 0"/></svg></a></nav>`;

const BAR = `<nav class="bottom-bar">
<a class="bar-icon" href="#"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M3 10.5 12 3l9 7.5"/><path d="M5.5 9.5V20h13V9.5"/></svg></a>
<a class="bar-icon" href="#"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M8 2.2v3M16 2.2v3"/><path d="M21 11.6V7.6a3 3 0 0 0-3-3H6a3 3 0 0 0-3 3v10.2a3 3 0 0 0 3 3h4.6"/><path d="M3 10.2h18"/><circle cx="17.4" cy="17.4" r="4.6"/><path d="M17.4 15.1v2.4h2.1"/></svg></a>
<a class="mic-fab" href="#"><svg class="mic-fab-mic" viewBox="0 0 24 24" width="26" height="26" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><rect x="9" y="2" width="6" height="12" rx="3"/><path d="M5 11a7 7 0 0 0 14 0"/><path d="M12 18v4M8 22h8"/></svg></a>
<a class="bar-icon" href="#"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M20 4.5H4A1.6 1.6 0 0 0 2.4 6.1v9.4A1.6 1.6 0 0 0 4 17.1h3.1v3.4l4-3.4H20a1.6 1.6 0 0 0 1.6-1.6V6.1A1.6 1.6 0 0 0 20 4.5z"/></svg></a>
<label class="bar-icon bar-menu"><svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M4 7h16M4 12h16M4 17h16"/></svg></label>
</nav>`;

// Una proposta a parte (le tre della home, 10/10) sta in una cartella sua con le immagini accanto, e si rende
// solo in scuro: il tema chiaro è uscito dal codice il 03/10, e uno scatto in chiaro mostrerebbe un'app che
// non c'è. L'accento è quello della cattura a cui la proposta risponde.
const args = process.argv.slice(2);
const flag = name => { const i = args.indexOf(name); return i < 0 ? null : args.splice(i, 2)[1]; };
const FOLDER = flag('--cartella');
const ACCENT = flag('--accento') || 'tiffany';
// --larghezza 360: il telefono più piccolo, dove si misura se una riga ci sta (skill controllo-ui).
const WIDTH = Number(flag('--larghezza') || 390);
const SOURCE = FOLDER ? path.join(HERE, FOLDER) : path.join(HERE, 'schermi');
const OUT = FOLDER ? SOURCE : path.join(HERE, 'img');
const THEMES = FOLDER ? [['dark', null]] : [['dark', 'scuro'], ['light', 'chiaro']];

function page(body, theme) {
  const filled = body
    .replaceAll('{{top}}', TOP.replace('swatch-tiffany', `swatch-${ACCENT}`))
    .replaceAll('{{bar}}', BAR)
    .replace(/\{\{i:([a-z0-9-]+)\}\}/g, '<svg class="i" aria-hidden="true"><use href="/mock/icone.svg#i-$1"/></svg>');
  return `<!DOCTYPE html><html lang="it" data-theme="${theme}" data-accent="${ACCENT}"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<link rel="stylesheet" href="/css/app.css"><link rel="stylesheet" href="/css/checkin.css">
<link rel="stylesheet" href="/mock/kit.css"></head><body class="mm">${filled}</body></html>`;
}

const server = http.createServer((req, res) => {
  const url = decodeURIComponent(req.url.split('?')[0]);
  let file;
  if (url.startsWith('/render/')) {
    const [, , theme, name] = url.split('/');
    const body = fs.readFileSync(path.join(SOURCE, name), 'utf8');
    res.writeHead(200, { 'Content-Type': TYPES['.html'] });
    return res.end(page(body, theme));
  }
  file = url.startsWith('/mock/') ? path.join(HERE, url.slice(6)) : path.join(STATIC, url);
  if (!fs.existsSync(file) || fs.statSync(file).isDirectory()) { res.writeHead(404); return res.end(); }
  res.writeHead(200, { 'Content-Type': TYPES[path.extname(file)] || 'application/octet-stream' });
  fs.createReadStream(file).pipe(res);
});
// Una porta libera qualunque: due rendering insieme non devono litigare per la stessa.
await new Promise(ok => server.listen(0, ok));
const PORT = server.address().port;

const only = args;
const screens = fs.readdirSync(SOURCE).filter(f => f.endsWith('.html')).sort()
  .filter(f => only.length === 0 || only.some(o => f.startsWith(o)));
fs.mkdirSync(OUT, { recursive: true });

const browser = await chromium.launch({ executablePath: '/opt/pw-browsers/chromium' });
const p = await browser.newPage({ viewport: { width: WIDTH, height: 844 }, deviceScaleFactor: 2 });
for (const name of screens) {
  for (const [theme, word] of THEMES) {
    await p.setViewportSize({ width: WIDTH, height: 844 });
    await p.goto(`http://localhost:${PORT}/render/${theme}/${name}`, { waitUntil: 'networkidle' });
    await p.evaluate(() => document.fonts.ready);
    // La finestra alta quanto la pagina: la barra in basso è fissa, e in uno scatto "a pagina
    // intera" finirebbe a metà. Così sta in fondo, dove la vede il pollice.
    const h = await p.evaluate(() => Math.max(844, document.querySelector('.mm-phone')?.scrollHeight || 0));
    await p.setViewportSize({ width: WIDTH, height: h });
    await p.waitForTimeout(150);
    const tail = (word ? `-${word}` : '') + (WIDTH === 390 ? '' : `-${WIDTH}`);
    const out = path.join(OUT, name.replace('.html', `${tail}.jpg`));
    await p.screenshot({ path: out, type: 'jpeg', quality: 82 });
  }
  console.log('reso', name);
}
await browser.close();
server.close();
