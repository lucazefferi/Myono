/*
  The .ico, from the same drawing.

  Modern browsers take favicon.svg; the .ico is what the rest ask for, and it was still a flat pink
  ring while the SVG beside it had been redrawn. An ICO may carry PNGs directly, so this renders the
  SVG at the three sizes that matter and packs them - no raster editor, no second drawing to keep in
  step with the first.
*/
import { chromium } from '/opt/node22/lib/node_modules/playwright/index.mjs';
import { readFileSync, writeFileSync } from 'node:fs';

const svg = readFileSync('/home/user/Koraei/src/main/resources/static/favicon.svg', 'utf8');
const SIZES = [16, 32, 48];
const b = await chromium.launch({ executablePath: '/opt/pw-browsers/chromium' });
const pngs = [];
for (const size of SIZES) {
  const p = await (await b.newContext({ viewport: { width: size, height: size },
    deviceScaleFactor: 1 })).newPage();
  await p.setContent(`<body style="margin:0">${svg
    .replace('<svg ', `<svg width="${size}" height="${size}" `)}</body>`);
  pngs.push(await p.screenshot({ omitBackground: true }));
  await p.close();
}
await b.close();

// ICONDIR (6 bytes) + one ICONDIRENTRY (16) per image, then the PNG payloads.
const header = Buffer.alloc(6);
header.writeUInt16LE(0, 0);            // reserved
header.writeUInt16LE(1, 2);            // 1 = icon
header.writeUInt16LE(SIZES.length, 4);
let offset = 6 + 16 * SIZES.length;
const entries = [];
for (let i = 0; i < SIZES.length; i++) {
  const e = Buffer.alloc(16);
  e.writeUInt8(SIZES[i] === 256 ? 0 : SIZES[i], 0);   // width, 0 means 256
  e.writeUInt8(SIZES[i] === 256 ? 0 : SIZES[i], 1);   // height
  e.writeUInt8(0, 2);                  // palette colours
  e.writeUInt8(0, 3);                  // reserved
  e.writeUInt16LE(1, 4);               // colour planes
  e.writeUInt16LE(32, 6);              // bits per pixel
  e.writeUInt32LE(pngs[i].length, 8);
  e.writeUInt32LE(offset, 12);
  offset += pngs[i].length;
  entries.push(e);
}
writeFileSync('/home/user/Koraei/src/main/resources/static/favicon.ico',
  Buffer.concat([header, ...entries, ...pngs]));
console.log('favicon.ico written,', SIZES.join('/'), 'px');
