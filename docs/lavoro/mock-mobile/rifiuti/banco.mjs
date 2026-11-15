// Banco dei rifiuti che si vedono (15/11, DECISIONI 2026-11-15 (2)): htmx e app.js veri, il markup vero del tracker
// (tracker.html, il <main> reso da TrackerPages), un server finto che risponde 429 o 422 quando gli si chiede.
//
//   node docs/lavoro/mock-mobile/rifiuti/banco.mjs                    contro l'app.js di adesso
//   node docs/lavoro/mock-mobile/rifiuti/banco.mjs /tmp/app-prima.js  contro un'altra versione (va rosso senza il modulo)
//   SCATTI=1 node docs/lavoro/mock-mobile/rifiuti/banco.mjs           e le catture, Bento e Galassia (in /tmp)
//
// Un controllo per riga, OK o ROSSO. Playwright e Chromium sono quelli già installati (skill controllo-ui).
import { createRequire } from 'module';
import http from 'http';
import fs from 'fs';
import path from 'path';
const require = createRequire('/opt/node22/lib/node_modules/');
const { chromium } = require('playwright');

import { fileURLToPath } from 'url';
const HERE = path.dirname(fileURLToPath(import.meta.url));
const STATIC = path.resolve(HERE, '../../../../src/main/resources/static');
const SHOTS = '/tmp';
const APP = process.argv[2] || path.join(STATIC, 'js/app.js');
const tracker = fs.readFileSync(path.join(HERE, 'tracker.html'), 'utf8');
const metas = `
<meta name="myono-busy-save" content="Non salvato: troppe richieste insieme. Riprovo da solo fra %S% secondi.">
<meta name="myono-busy-save-stop" content="Non salvato: troppe richieste insieme.">
<meta name="myono-busy-coach" content="Myono è occupato in questo momento.">
<meta name="myono-busy-form" content="Troppe richieste in questo momento. Riprova tra qualche secondo: quello che hai scritto è qui.">
<meta name="myono-busy-retry" content="Riprova">`;
const altri = `<main class="app-shell">
<div class="box-comment" id="comment-overall" hx-post="/dashboard/comment/overall?auto=true" hx-trigger="load delay:50ms" hx-swap="outerHTML">
  <p class="muted box-comment-wait">Myono sta guardando…</p></div>
<form id="pasto-form" hx-post="/nutrition" hx-target="#pasto-error" hx-swap="innerHTML">
  <textarea name="text">Pasta al pomodoro</textarea>
  <div id="pasto-error"></div>
  <button type="submit" data-sheet-save data-saving-label="Salvataggio…"><span data-sheet-save-label>Registra</span></button>
</form>
<div id="say-row"><form id="small-form" hx-post="/small" hx-target="#small-out" hx-swap="beforeend" style="display:flex">
  <input name="q" value="Come va?"><button type="submit">Invia</button></form><div id="small-out"></div></div></main>`;
let refuse = { save: 0, box: 0, form: 0, small: 0 };
let answer422 = 0;
let slowBox = 0;
const seen = [];
const server = http.createServer((req, res) => {
  const url = decodeURIComponent(req.url.split('?')[0]);
  if (url === '/') {
    res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
    return res.end(`<!DOCTYPE html><html lang="it" data-theme="dark" data-accent="pink"><head><meta charset="utf-8">
<meta name="htmx-config" content='{"includeIndicatorStyles":false,"allowEval":false,"historyCacheSize":0}'>${metas}
<link rel="stylesheet" href="/css/app.css"></head><body>${tracker}${altri}
<script src="/vendor/htmx.min.js"></script><script src="/app-sotto-prova.js"></script></body></html>`);
  }
  if (req.method === 'POST') {
    let body = '';
    req.on('data', c => body += c);
    return req.on('end', () => {
      seen.push(url + ' ' + decodeURIComponent(body).replace(/\+/g,' '));
      const kind = url.includes('/save') ? 'save' : url.includes('/comment/') ? 'box' : url.includes('/small') ? 'small' : 'form';
      if (kind === 'save' && answer422 > 0 && refuse[kind] === 0) {
        answer422--;
        res.writeHead(422, { 'Content-Type': 'text/html' });
        return res.end('');
      }
      if (refuse[kind] > 0) {
        refuse[kind]--;
        res.writeHead(429, { 'Retry-After': '1', 'Content-Type': 'text/html' });
        return res.end('<p>troppe</p>');
      }
      if (kind === 'box') {
        return setTimeout(() => {
          res.writeHead(200, { 'Content-Type': 'text/html' });
          res.end('<div class="box-comment" id="comment-overall"><div class="ai-feedback">Ecco il parere.</div></div>');
        }, slowBox);
      }
      res.writeHead(200, { 'Content-Type': 'text/html' });
      return res.end(kind === 'form' ? '<p>ok</p>' : '');
    });
  }
  const file = url === '/app-sotto-prova.js' ? APP : path.join(STATIC, url);
  if (!fs.existsSync(file) || fs.statSync(file).isDirectory()) { res.writeHead(404); return res.end(); }
  res.writeHead(200, { 'Content-Type': file.endsWith('.js') ? 'text/javascript' : file.endsWith('.css') ? 'text/css' : 'application/octet-stream' });
  fs.createReadStream(file).pipe(res);
});
await new Promise(ok => server.listen(0, ok));
const PORT = server.address().port;
const browser = await chromium.launch({ executablePath: '/opt/pw-browsers/chromium' });
const p = await browser.newPage({ viewport: { width: 390, height: 900 }, deviceScaleFactor: 2 });
const errors = [];
p.on('pageerror', e => errors.push(e.message));
const results = [];
function check(name, ok, info) { results.push((ok ? 'OK   ' : 'ROSSO') + ' ' + name + (info ? '  [' + info + ']' : '')); }

// Il riquadro del coach: rifiutato al caricamento.
refuse = { save: 0, box: 1, form: 0 };
await p.goto(`http://localhost:${PORT}/`);
await p.waitForTimeout(800);
let box = await p.locator('#comment-overall').innerText();
check('B: il riquadro dice «occupato»', box.includes('Myono è occupato'), box.replace(/\s+/g, ' ').slice(0, 80));
check('B: niente più «sta guardando»', !box.includes('sta guardando'));
const retry = p.locator('#comment-overall button');
check('B: c\'è «Riprova»', await retry.count() === 1);
if (await retry.count()) { await retry.click(); await p.waitForTimeout(500); }
box = await p.locator('#comment-overall').innerText();
check('B: «Riprova» riporta il parere', box.includes('Ecco il parere'), box.slice(0, 60));

// Il tracker: un carico cambiato e lasciato, rifiutato quattro volte (tre ripartenze da sole, poi il bottone).
refuse = { save: 4, box: 0, form: 0 };
const kg = p.locator('input.session-box[name^="weight-"]').nth(1);
await kg.fill('67,5');
await kg.blur();
await p.waitForTimeout(400);
let frase = await p.locator('form[data-autosave] [data-busy-live]').innerText().catch(() => '');
check('A: la frase con i secondi', frase.includes('Riprovo da solo fra 2 secondi'), frase);
check('A: il valore resta', await kg.inputValue() === '67,5');
check('A: la casella è segnata', await kg.getAttribute('aria-invalid') === 'true');
await p.waitForTimeout(7000);
frase = await p.locator('form[data-autosave] [data-busy-live]').innerText().catch(() => '');
const saves = seen.filter(s => s.includes('/save')).length;
check('A: tre ripartenze da sole, poi si ferma', saves === 4, 'richieste ' + saves);
check('A: al terzo fallito «Riprova»', frase.includes('Non salvato') && frase.includes('Riprova') && !frase.includes('fra'), frase.replace(/\s+/g, ' '));
await p.locator('form[data-autosave] [data-busy-live] button').click().catch(() => {});
await p.waitForTimeout(500);
const after = await p.locator('form[data-autosave] [data-busy-live]').count();
check('A: «Riprova» salva e la frase se ne va', after === 0 && seen.filter(s => s.includes('/save')).length === 5);
check('A: il segno se ne va', await kg.getAttribute('aria-invalid') !== 'true');
check('A: la richiesta ripartita porta il valore scritto', seen.filter(s => s.includes('/save')).slice(-1)[0].includes('=67,5'));

// La spunta di una serie: il bottone manda l'id della serie, e la richiesta ripartita lo porta ancora.
refuse = { save: 1, box: 0, form: 0 };
const tick = p.locator('button.plan-tick').nth(1);
const tickId = await tick.getAttribute('value');
const before = seen.filter(s => s.includes('/save')).length;
await tick.click();
await p.waitForTimeout(2800);
const ticks = seen.filter(s => s.includes('/save')).slice(before);
check('A: la spunta rifiutata riparte da sola con il suo id', ticks.length === 2 && ticks.every(s => s.includes('toggle=' + tickId)), ticks.length + ' richieste');

// La revisione: un campo rifiutato, poi un altro corretto e salvato. La ripartenza in attesa non manda più niente: il
// salvataggio riuscito ha portato tutto il modulo, con i valori di adesso.
await p.goto(`http://localhost:${PORT}/`); await p.waitForTimeout(400);
refuse = { save: 1, box: 0, form: 0, small: 0 };
let n0 = seen.filter(s => s.includes('/save')).length;
const k1 = p.locator('input.session-box[name^="weight-"]').nth(0);
const k2 = p.locator('input.session-box[name^="weight-"]').nth(2);
await k1.fill('63'); await k1.blur(); await p.waitForTimeout(300);
await k2.fill('60'); await k2.blur(); await p.waitForTimeout(3000);
let dopo = seen.filter(s => s.includes('/save')).slice(n0);
check('R1: dopo un salvataggio riuscito la ripartenza vecchia non parte', dopo.length === 2, dopo.length + ' richieste');
check('R1: il salvataggio riuscito porta i due valori nuovi', dopo.length >= 2 && dopo[1].includes('=63') && dopo[1].includes('=60'));
check('R1: la frase se ne va', await p.locator('form.session-exercise-form [data-busy-live]').count() === 0);

// La ripartenza prende un 422: la frase dei secondi non resta.
refuse = { save: 1, box: 0, form: 0, small: 0 }; answer422 = 1;
const k3 = p.locator('input.session-box[name^="weight-"]').nth(1);
await k3.fill('66'); await k3.blur(); await p.waitForTimeout(2800);
check('R2: dopo un 422 la frase dei secondi se ne va', await p.locator('form.session-exercise-form [data-busy-live]').count() === 0);
check('R2: e il segno', await k3.getAttribute('aria-invalid') !== 'true' || await k3.getAttribute('data-busy-field') === null);

// Un modulo senza posto dei rifiuti: la frase va dopo il modulo, non dentro, e se ne va al primo invio riuscito.
refuse = { save: 0, box: 0, form: 0, small: 1 };
await p.locator('#small-form button').click(); await p.waitForTimeout(300);
check('R3: la frase sta dopo il modulo', await p.evaluate(() => { const n = document.querySelector('#small-form').nextElementSibling; return !!n && n.hasAttribute('data-busy-live'); }));
check('R3: e non dentro', await p.locator('#small-form [data-busy-live]').count() === 0);
await p.locator('#small-form button').click(); await p.waitForTimeout(300);
check('R3: al primo invio riuscito se ne va', await p.locator('[data-busy-live]').count() === 0);

// «Riprova» del riquadro rimette l'attesa finché la risposta non arriva.
refuse = { save: 0, box: 1, form: 0, small: 0 }; slowBox = 800;
await p.goto(`http://localhost:${PORT}/`); await p.waitForTimeout(500);
await p.locator('#comment-overall button').click(); await p.waitForTimeout(200);
check('R4: dopo «Riprova» il riquadro dice che sta guardando', (await p.locator('#comment-overall').innerText()).includes('sta guardando'));
await p.waitForTimeout(1000); slowBox = 0;
check('R4: poi il parere', (await p.locator('#comment-overall').innerText()).includes('Ecco il parere'));

// Un modulo: rifiutato una volta.
refuse = { save: 0, box: 0, form: 1 };
await p.locator('#pasto-form button').click();
await p.waitForTimeout(400);
const err = await p.locator('#pasto-error').innerText();
check('C: la frase nel posto dei rifiuti', err.includes('quello che hai scritto è qui'), err);
check('C: il testo resta', (await p.locator('#pasto-form textarea').inputValue()) === 'Pasta al pomodoro');
check('C: il salva torna a riposo', !(await p.locator('#pasto-form button').getAttribute('class') || '').includes('is-saving'));

check('nessun errore di pagina', errors.length === 0, errors.join(' | ').slice(0, 200));
if (process.env.SCATTI) {
  for (const style of ['bento', 'galassia']) {
    refuse = { save: 1, box: 1, form: 1 };
    await p.goto(`http://localhost:${PORT}/`);
    await p.evaluate(s => { if (s === 'galassia') document.documentElement.setAttribute('data-style', 'galassia'); }, style);
    await p.waitForTimeout(600);
    const k = p.locator('input.session-box[name^="weight-"]').nth(1);
    await k.fill(style === 'bento' ? '70' : '72,5'); await k.blur();
    await p.locator('#pasto-form button').click();
    await p.waitForTimeout(600);
    await p.locator('form.session-exercise-form').screenshot({ path: `${SHOTS}/rifiuti-vero-a-${style}.png` });
    await p.locator('#comment-overall').screenshot({ path: `${SHOTS}/rifiuti-vero-b-${style}.png` });
    await p.locator('#pasto-form').screenshot({ path: `${SHOTS}/rifiuti-vero-c-${style}.png` });
    await p.waitForTimeout(2600);
  }
}
console.log(results.join('\n')); console.log(seen.filter(s => s.includes('/save')).map(s => (s.match(/weight-[^=]*=[^&]*/g) || []).join(' ')).join('\n'));
await browser.close();
server.close();
