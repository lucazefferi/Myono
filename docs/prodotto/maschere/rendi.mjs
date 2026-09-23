import { chromium } from '/opt/node22/lib/node_modules/playwright/index.mjs';
import fs from 'node:fs';

// Le discipline: i dati sono di esempio, le colonne sono quelle che il server sceglie.
const DISCIPLINE = {
  palestra: { hr: null, pb: null,
    stats: [['Tempo','1:23:02'], ['Serie','19'], ['Tonnellaggio','7.082 kg']] },
  corsa: { hr: '163 bpm', pb: 'Nuovo record personale (PB)',
    stats: [['Distanza','10,0 km'], ['Tempo','41:12'], ['Passo medio','4:07/km']] },
  // il caso piu' largo che esista: una maratona lenta, per vedere se la riga sta nei margini
  maratona: { hr: '151 bpm', pb: null,
    stats: [['Distanza','42,2 km'], ['Tempo','4:32:45'], ['Passo medio','6:28/km']] }
};
// Quali combinazioni rendere: [disciplina, carattere, inchiostro]
// [disciplina, carattere, inchiostro scritte, inchiostro marchio (facoltativo: gradiente)]
const COMBO = (process.env.COMBO || [
  'palestra,pulito,bianco', 'palestra,pennello,gradiente', 'palestra,pennello,bianco',
  'palestra,pulito,gradiente', 'palestra,pennello,nero', 'corsa,pennello,gradiente',
  'corsa,pulito,bianco'].join(';')).split(';').map(r => r.split(','));
const FOTO = process.env.FOTO || null;   // una foto di prova, solo per guardare: non si salva altrove

const b = await chromium.launch({ executablePath: '/opt/pw-browsers/chromium-1194/chrome-linux/chrome' });
const p = await b.newPage({ viewport: { width: 1200, height: 900 } });
p.on('pageerror', e => console.log('ERRORE', String(e)));
await p.goto('http://localhost:8791/banco.html');

for (const [disc, font, ink, logoInk = 'gradiente'] of COMBO) {
  const m = DISCIPLINE[disc];
  await p.evaluate(({ m, font, ink, logoInk }) => {
    const sheet = document.querySelector('[data-story]');
    if (m.hr) { sheet.dataset.hr = m.hr; } else { delete sheet.dataset.hr; }
    if (m.pb) { sheet.dataset.pb = m.pb; } else { delete sheet.dataset.pb; }
    document.getElementById('facts').innerHTML = m.stats.map(s =>
      '<li data-story-stat data-label="' + s[0] + '" data-value="' + s[1] + '"></li>').join('');
    document.querySelector('[data-story-font][value="' + font + '"]').checked = true;
    document.querySelector('[data-story-ink][value="' + ink + '"]').checked = true;
    document.querySelector('[data-story-logo-ink][value="' + logoInk + '"]').checked = true;
    const ev = new Event('htmx:afterSwap');
    Object.defineProperty(ev, 'target', { value: document.getElementById('story-slot') });
    document.body.dispatchEvent(ev);
  }, { m, font, ink, logoInk });
  await p.waitForTimeout(900);
  if (FOTO) {
    await p.setInputFiles('[data-story-photo]', FOTO);
    await p.waitForTimeout(900);
  }
  const dati = await p.evaluate(() => document.querySelector('[data-story-canvas]').toDataURL('image/png'));
  // i bordi dell'inchiostro nella fascia dei numeri: devono stare dentro al margine di 60
  const bordi = await p.evaluate(() => {
    const c = document.querySelector('[data-story-canvas]').getContext('2d');
    const d = c.getImageData(0, 1500, 1080, 200).data;
    let min = 1080, max = 0;
    for (let y = 0; y < 200; y++) for (let x = 0; x < 1080; x++) {
      const i = (y * 1080 + x) * 4, r = d[i], g = d[i+1], b = d[i+2];
      const acceso = Math.max(r,g,b) > 200 && (Math.max(r,g,b) - Math.min(r,g,b) > 90 || Math.min(r,g,b) > 200);
      if (acceso) { if (x < min) min = x; if (x > max) max = x; }
    }
    return [min, max];
  });
  console.log('   riga dei numeri da', bordi[0], 'a', bordi[1]);
  const nome = `maschera-${disc}-${font}-${ink}${logoInk === 'gradiente' ? '' : '-logo-' + logoInk}${FOTO ? '-foto' : ''}.png`;
  fs.writeFileSync(nome, Buffer.from(dati.split(',')[1], 'base64'));
  console.log('scritta', nome);
}
await b.close();
