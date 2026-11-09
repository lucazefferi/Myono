// I disegni di partenza di myono, resi in PNG con Chromium dai file ufficiali (docs/lavoro/logo-myono/ufficiale).
//
// Luca, 09/11, all'avvio del rebranding: «per la web app utilizza la favicon. Per l'app mobile utilizza il logo per
// l'app che abbiamo». L'icona ufficiale (icona-rosa.svg) è una tessera con gli angoli tondi e trasparenti, che è
// quello che il telefono fa da sé: iOS e Android mettono la loro maschera, e un'icona con gli angoli già tagliati
// avrebbe gli spigoli neri sotto la maschera. Quindi qui la stessa icona, ma a tutta tela, in due inquadrature:
// - PIENA, la «o» al 65% del lato come nel file: iPhone, le icone del sito, Android prima della 8;
// - LARGA, la «o» al 47%: l'icona maskable del sito e il primo piano di Android, che tengono sicuro solo un
//   cerchio di 61-80% al centro.
// La favicon segue la tavolozza (Luca, 09/11: «fai anche le varianti di colore per le varie palette»): quattro sono
// ufficiali, e la quinta, tiffany, è la rosa con i colori di tiffany - l'accento, il dettaglio e l'alone a metà fra i due,
// come nelle altre - resa qui in tools/art/favicon-tiffany-32.png (la scheda del browser chiede solo quella).
// E il marchio della cartolina: la parola ufficiale (myono-rosa.svg) ritagliata al suo inchiostro, 1800 di larghezza.
//
//     node tools/render-myono.mjs && python3 tools/build-icons.py
import { readFile, writeFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import { createRequire } from 'node:module';

// Playwright è installato per tutta la macchina, non nel progetto: l'import di un modulo ES non lo vede, require sì.
const { chromium } = createRequire(import.meta.url)('playwright');

const ROOT = join(dirname(fileURLToPath(import.meta.url)), '..');
const UFFICIALE = join(ROOT, 'docs/lavoro/logo-myono/ufficiale');

/** L'icona a tutta tela: niente angoli tondi, niente filo di luce sul bordo, la «o» scalata attorno al centro. */
function fullBleed(svg, scale) {
  const dx = (512 - 72.5 * scale).toFixed(2);
  const dy = (512 - 173 * scale).toFixed(2);
  return svg
    .replace('<clipPath id="gic"><rect width="1024" height="1024" rx="230"/>', '<clipPath id="gic"><rect width="1024" height="1024"/>')
    .replace('<rect width="1024" height="1024" rx="230" fill="url(#git)"/>', '<rect width="1024" height="1024" fill="url(#git)"/>')
    .replace(/<rect x="4" y="4" width="1016" height="1016" rx="226"[^>]*\/>/, '')
    .replaceAll('translate(178.5 -283.8) scale(4.6)', `translate(${dx} ${dy}) scale(${scale})`);
}

/**
 * La parola ritagliata al suo inchiostro, con due unità d'aria per lato: il viewBox ufficiale ha venti di margine, e
 * l'angolo retto in alto a sinistra della «m» toccherebbe il bordo (gli angoli del PNG restano trasparenti, e la
 * cartolina conta su un file ritagliato: TheMaskAlwaysCarriesTheLogoTest).
 */
function tightWord(svg) {
  return svg.replace('viewBox="321.75 93 930.5 191"', 'viewBox="339.75 111 894.5 155"');
}

const icona = await readFile(join(UFFICIALE, 'icona-rosa.svg'), 'utf8');
const parola = await readFile(join(UFFICIALE, 'myono-rosa.svg'), 'utf8');
const piena = fullBleed(icona, 4.6);
const larga = fullBleed(icona, 3.3);
for (const [nome, svg] of [['piena', piena], ['larga', larga]]) {
  if (svg === icona || !svg.includes('<rect width="1024" height="1024" fill="url(#git)"/>')) {
    throw new Error(`icona ${nome}: il file ufficiale non ha più la forma attesa`);
  }
}
const word = tightWord(parola);
if (word === parola) throw new Error('parola: il viewBox ufficiale è cambiato');

/** La favicon rosa nei colori di tiffany (#14c8bf, #ff8a7a; l'alone è il colore a metà, come nelle quattro ufficiali). */
function tiffany(svg) {
  const out = svg.replaceAll('#ff009f', '#14c8bf').replaceAll('#39cdfe', '#ff8a7a').replaceAll('#9c66ce', '#8aa99d');
  if (out === svg) throw new Error('favicon rosa: i colori non sono più quelli attesi');
  return out;
}

const browser = await chromium.launch();
const page = await browser.newPage({ deviceScaleFactor: 1 });
async function render(svg, w, h, out) {
  await page.setViewportSize({ width: w, height: h });
  const sized = svg.replace('<svg ', `<svg width="${w}" height="${h}" `);
  await page.setContent(`<html><body style="margin:0;background:transparent">${sized}</body></html>`);
  await page.screenshot({ path: out, omitBackground: true, clip: { x: 0, y: 0, width: w, height: h } });
  console.log(`${out.replace(ROOT + '/', '')}: ${w}x${h}`);
}
await render(piena, 2048, 2048, join(ROOT, 'tools/art/myono-icona-piena.png'));
await render(larga, 2048, 2048, join(ROOT, 'tools/art/myono-icona-larga.png'));
await render(word, 1800, Math.round(1800 * 155 / 894.5), join(ROOT, 'src/main/resources/static/img/myono-story.png'));
for (const size of [32]) {
  const rosa = await readFile(join(UFFICIALE, `favicon-rosa-${size}.svg`), 'utf8');
  await render(tiffany(rosa), size, size, join(ROOT, `tools/art/favicon-tiffany-${size}.png`));
}
await browser.close();
