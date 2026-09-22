import { chromium } from '/opt/node22/lib/node_modules/playwright/index.mjs';
import fs from 'node:fs';

const maschere = [
  { nome: 'palestra', hr: null, pb: null,
    stats: [['Tempo','1:23:02'], ['Serie','19'], ['Tonnellaggio','7.082 kg']] },
  { nome: 'corsa', hr: '152 bpm', pb: null,
    stats: [['Distanza','10,0 km'], ['Tempo','48:23'], ['Passo medio','4:50/km']] },
  { nome: 'corsa-record', hr: '163 bpm', pb: 'Nuovo record personale (PB)',
    stats: [['Distanza','10,0 km'], ['Tempo','41:12'], ['Passo medio','4:07/km']] }
];

const b = await chromium.launch({ executablePath: '/opt/pw-browsers/chromium-1194/chrome-linux/chrome' });
const p = await b.newPage({ viewport: { width: 1200, height: 900 } });
p.on('pageerror', e => console.log('ERRORE', String(e)));
await p.goto('http://localhost:8791/banco.html');

for (const m of maschere) {
  const dati = await p.evaluate(async (m) => {
    const sheet = document.querySelector('[data-story]');
    if (m.hr) { sheet.dataset.hr = m.hr; } else { delete sheet.dataset.hr; }
    if (m.pb) { sheet.dataset.pb = m.pb; } else { delete sheet.dataset.pb; }
    document.getElementById('facts').innerHTML = m.stats.map(function (s) {
      return '<li data-story-stat data-label="' + s[0] + '" data-value="' + s[1] + '"></li>';
    }).join('');
    // e' il gancio vero: lo stesso evento con cui HTMX consegna il foglio
    document.body.dispatchEvent(new CustomEvent('htmx:afterSwap'));
    const ev = new Event('htmx:afterSwap');
    Object.defineProperty(ev, 'target', { value: document.getElementById('story-slot') });
    document.body.dispatchEvent(ev);
    await new Promise(r => setTimeout(r, 1200));
    return document.querySelector('[data-story-canvas]').toDataURL('image/png');
  }, m);
  fs.writeFileSync(`maschera-${m.nome}.png`, Buffer.from(dati.split(',')[1], 'base64'));
  console.log('scritta', m.nome);
}
await b.close();
