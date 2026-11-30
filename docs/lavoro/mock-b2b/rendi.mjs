// Rende i mock B2B: node docs/lavoro/mock-b2b/rendi.mjs. Bento e Galassia; telefono a 390, computer a 1440.
import { createRequire } from 'module';
import http from 'http'; import fs from 'fs'; import path from 'path'; import { fileURLToPath } from 'url';
const require = createRequire('/opt/node22/lib/node_modules/');
const { chromium } = require('playwright');
const HERE = path.dirname(fileURLToPath(import.meta.url));
const STATIC = path.resolve(HERE, '../../../src/main/resources/static');
const SIDE = fs.readFileSync(path.join(HERE, 'side.part'), 'utf8');
const server = http.createServer((req, res) => {
  const url = decodeURIComponent(req.url.split('?')[0]);
  if (url.startsWith('/s/')) {
    const [style, name] = url.slice(3).split('/');
    const body = fs.readFileSync(path.join(HERE, 'schermi', name), 'utf8').replace('{{side}}', SIDE);
    res.writeHead(200, { 'content-type': 'text/html; charset=utf-8' });
    return res.end(`<!doctype html><html lang="it" class="${style}"><head><meta charset="utf-8"><link rel="stylesheet" href="/mock/kit.css"></head><body>${body}</body></html>`);
  }
  const file = url.startsWith('/mock/') ? path.join(HERE, url.slice(6)) : path.join(STATIC, url);
  if (!fs.existsSync(file)) { res.writeHead(404); return res.end(); }
  const ext = path.extname(file);
  res.writeHead(200, { 'content-type': { '.css': 'text/css', '.svg': 'image/svg+xml', '.woff2': 'font/woff2' }[ext] || 'application/octet-stream' });
  res.end(fs.readFileSync(file));
}).listen(0);
const port = server.address().port;
const browser = await chromium.launch({ executablePath: '/opt/pw-browsers/chromium', args: ['--no-sandbox'] });
fs.mkdirSync(path.join(HERE, 'img'), { recursive: true });
for (const name of fs.readdirSync(path.join(HERE, 'schermi')).filter(f => f.endsWith('.html')).sort()) {
  const phone = fs.readFileSync(path.join(HERE, 'schermi', name), 'utf8').startsWith('<!--phone-->');
  for (const style of ['bento', 'galassia']) {
    const page = await browser.newPage({ viewport: phone ? { width: 390, height: 844 } : { width: 1440, height: 900 }, deviceScaleFactor: 2 });
    await page.goto(`http://localhost:${port}/s/${style}/${name}`); await page.evaluate(() => document.fonts.ready);
    await page.screenshot({ path: path.join(HERE, 'img', name.replace('.html', `-${style}.jpg`)), fullPage: true, type: 'jpeg', quality: 82 });
    await page.close();
  }
  console.log(name);
}
await browser.close(); server.close();
