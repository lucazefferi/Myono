// The pieces of the app shown on the landing, cut from its real screens: Vetro, pink, 402 wide, 3x, with nothing behind them.
//
// The landing of November went on showing an app that was no longer there. When a piece changes in the app, it is cut again:
//
//     node tools/landing-pieces.mjs <state.json> <folder> week,live,chat,phone,schedule,food,home
//     python3 tools/landing-pictures.py pieces <folder>
//
// It needs the app on localhost:8080 and the signed-in state of a test athlete (Playwright's storageState), never a real one,
// with a day worth showing: a check-up, three meals, a plan, a question in the chat. SCHEDULE and SESSION are the ids of the
// schedule and of the open workout to show. The second command turns the PNGs into static/img/landing/app-*.webp: their real size
// goes in the <img> of landing.html, and its alt says what one reads in it.
import { createRequire } from 'node:module';

// Playwright is installed for the whole machine, not in the project: an ES import does not see it, require does.
const { chromium } = createRequire(import.meta.url)('playwright');

const [state, folder, names] = process.argv.slice(2);
const APP = 'http://localhost:8080';
const browser = await chromium.launch();
const phone = { storageState: state, locale: 'it-IT', hasTouch: true, isMobile: true, bypassCSP: true };
const pieces = await browser.newContext({ ...phone, viewport: { width: 402, height: 1400 }, deviceScaleFactor: 3 });
pieces.setDefaultTimeout(20000);
// The rest that has been running for a while: the clock of the page moves on, not the script.
await pieces.addInitScript(() => {
  const Real = Date;
  window.later = 0;
  window.Date = class extends Real {
    constructor(...when) { if (when.length) { super(...when); } else { super(Real.now() + window.later); } }
    static now() { return Real.now() + window.later; }
  };
});

async function open(path) {
  const page = await pieces.newPage();
  await page.goto(APP + path, { waitUntil: 'domcontentloaded' });
  await page.waitForTimeout(1500);
  return page;
}

/** Only the chosen elements are painted: the page, the sheet that holds them and everything else are not. */
async function cut(page, name, selector, { first = 99, pad = 2, still = false } = {}) {
  await page.addStyleTag({ content: 'html, body { background: transparent !important; }'
    + ' html *, html *::before, html *::after { visibility: hidden !important; } dialog::backdrop { background: none !important; }'
    + ' .piece, .piece *, .piece::before, .piece::after, .piece *::before, .piece *::after { visibility: visible !important; }'
    + ' .piece [hidden] { display: none !important; } .rest-timer { box-shadow: none !important; }' });
  const box = await page.evaluate(([chosen, many, stay]) => {
    const all = [...document.querySelectorAll(chosen)].filter(one => one.getClientRects().length).slice(0, many);
    all.forEach(one => one.classList.add('piece'));
    if (all[0] && !stay) { all[0].scrollIntoView({ block: 'center' }); }
    const boxes = all.map(one => one.getBoundingClientRect());
    return boxes.length && { left: Math.min(...boxes.map(b => b.left)), top: Math.min(...boxes.map(b => b.top)),
      right: Math.max(...boxes.map(b => b.right)), bottom: Math.max(...boxes.map(b => b.bottom)) };
  }, [selector, first, still]);
  if (!box) { throw new Error(`nothing for ${selector}`); }
  await page.waitForTimeout(300);
  const x = Math.max(0, box.left - pad), y = Math.max(0, box.top - pad);
  await page.screenshot({ path: `${folder}/${name}.png`, omitBackground: true,
    clip: { x, y, width: Math.min(402 - x, box.right - x + pad), height: box.bottom - y + pad } });
}

const cuts = {
  async week() {
    const page = await open('/planned?ripianifica&settimana=1');
    await page.fill('dialog[open] textarea', 'Giovedì e domenica non posso.');
    await page.locator('dialog[open] button.btn-primary:visible').first().click();
    await page.waitForSelector('.replan-preview');
    await page.waitForTimeout(1800);
    await cut(page, 'week', 'dialog[open] .replan-preview');
  },
  async live() {
    const page = await open('/sessions/' + process.env.SESSION);
    await page.setViewportSize({ width: 402, height: 874 });
    await page.locator('.session-exercise.is-current .plan-tick:not(.is-done)').first().click();
    await page.waitForTimeout(1500);
    await page.evaluate(() => { window.later = 46000; });
    await page.waitForTimeout(1300);
    await page.evaluate(() => {
      const sets = document.querySelector('.session-exercise.is-current .session-grid').getBoundingClientRect();
      scrollBy(0, sets.bottom + 16 - document.querySelector('.rest-timer').getBoundingClientRect().top);
    });
    await page.waitForTimeout(500);
    await cut(page, 'live', '.session-exercise.is-current .session-grid, .rest-timer', { pad: 4, still: true });
  },
  async chat() { await cut(await open('/chat'), 'chat', '#thread .bubble', { first: 2 }); },
  async phone() { await cut(await open('/dashboard'), 'phone', '.vetro-tiles'); },
  async schedule() { await cut(await open('/plans/' + process.env.SCHEDULE), 'schedule', '.plan-create-exercise-list.is-glance'); },
  async food() { await cut(await open('/dashboard?tab=alimentazione'), 'food', '.nutrition-today > .nutrition-head, #macro-oggi'); },
  /** The whole screen inside the drawn phone of the plans, with the room of its notch. */
  async home() {
    const context = await browser.newContext({ ...phone, viewport: { width: 390, height: 845 }, deviceScaleFactor: 2 });
    const page = await context.newPage();
    await page.goto(APP + '/dashboard', { waitUntil: 'domcontentloaded' });
    await page.addStyleTag({ content: ':root { --safe-top: 47px !important; }' });
    await page.waitForTimeout(3500);
    await page.screenshot({ path: `${folder}/home.png` });
  },
};

const failed = [];
await Promise.all(names.split(',').map(name => cuts[name]().catch(error => failed.push(`${name}: ${error.message.split('\n')[0]}`))));
await browser.close();
if (failed.length) { console.error(failed.join('\n')); process.exitCode = 1; }
