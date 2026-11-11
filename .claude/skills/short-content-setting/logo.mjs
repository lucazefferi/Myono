// Il logo myono rosa-ciano dal SVG del repository a un PNG con trasparenza, largo 2400, per short_content.py.
// Uso: node logo.mjs USCITA.png   (dalla radice del repository; Playwright e Chromium sono gia' nel container)
import { chromium } from '/opt/node22/lib/node_modules/playwright/index.mjs';
import { readFileSync } from 'node:fs';

const svg = readFileSync('docs/lavoro/logo-myono/myono-rosa-ciano.svg', 'utf8');
const b = await chromium.launch();
const p = await b.newPage({ viewport: { width: 2400, height: 600 } });
await p.setContent(`<html><body style="margin:0;background:transparent">${svg.replace('<svg ', '<svg width="2400" ')}</body></html>`);
await p.locator('svg').screenshot({ path: process.argv[2], omitBackground: true });
await b.close();
