/*
  Build favicon.ico from the canonical Hybrx ring.

  Modern browsers use favicon.svg. The ICO carries the same drawing at the three sizes still used by
  older clients, so both assets stay visually aligned.
*/
import { chromium } from '/opt/node22/lib/node_modules/playwright/index.mjs';
import { readFileSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const svg = readFileSync(resolve(ROOT, 'src/main/resources/static/favicon.svg'), 'utf8');
const output = resolve(ROOT, 'src/main/resources/static/favicon.ico');
const SIZES = [16, 32, 48];
const browser = await chromium.launch({ executablePath: '/opt/pw-browsers/chromium' });
const pngs = [];
for (const size of SIZES) {
  const page = await (await browser.newContext({
    viewport: { width: size, height: size },
    deviceScaleFactor: 1,
  })).newPage();
  await page.setContent(`<body style="margin:0">${svg
    .replace('<svg ', `<svg width="${size}" height="${size}" `)}</body>`);
  pngs.push(await page.screenshot({ omitBackground: true }));
  await page.close();
}
await browser.close();

const header = Buffer.alloc(6);
header.writeUInt16LE(0, 0);
header.writeUInt16LE(1, 2);
header.writeUInt16LE(SIZES.length, 4);
let offset = 6 + 16 * SIZES.length;
const entries = [];
for (let i = 0; i < SIZES.length; i++) {
  const entry = Buffer.alloc(16);
  entry.writeUInt8(SIZES[i] === 256 ? 0 : SIZES[i], 0);
  entry.writeUInt8(SIZES[i] === 256 ? 0 : SIZES[i], 1);
  entry.writeUInt8(0, 2);
  entry.writeUInt8(0, 3);
  entry.writeUInt16LE(1, 4);
  entry.writeUInt16LE(32, 6);
  entry.writeUInt32LE(pngs[i].length, 8);
  entry.writeUInt32LE(offset, 12);
  offset += pngs[i].length;
  entries.push(entry);
}
writeFileSync(output, Buffer.concat([header, ...entries, ...pngs]));
console.log(`favicon.ico written, ${SIZES.join('/')} px`);
