import { readFileSync } from 'node:fs';
import vm from 'node:vm';

/*
 * A browser's tab just big enough to run the scripts of a page as they are: elements, events that climb to the window,
 * sessionStorage, and a history whose entries can be steps of one page or pages. Every page has a window of its own, and what
 * a script asks of the browser (a link, history.go) happens when the event is over, as in a browser.
 */

const SITE = 'https://myono.test';
const SCRIPTS = new URL('../../src/main/resources/static/js/', import.meta.url);

class Event {
  constructor(type, init) { Object.assign(this, { bubbles: false, defaultPrevented: false, target: null }, init, { type }); }
  preventDefault() { this.defaultPrevented = true; }
}

class Target {
  #listeners = [];

  addEventListener(type, heard, options) { this.#listeners.push({ type, heard, once: options?.once === true }); }

  dispatchEvent(event) {
    event.target ??= this;
    for (let at = this; at; at = event.bubbles ? at.above : null) at.#hear(event);
    return !event.defaultPrevented;
  }

  #hear(event) {
    for (const one of this.#listeners.filter((each) => each.type === event.type)) {
      if (one.once) this.#listeners = this.#listeners.filter((each) => each !== one);
      one.heard.call(this, event);
    }
  }
}

class Element extends Target {
  #checked = false;

  constructor(tag, attributes = {}) {
    super();
    const classes = new Set((attributes.class ?? '').split(' '));
    Object.assign(this, { tag, attributes, above: null, nodes: [], dataset: {}, style: { setProperty() {} },
      value: attributes.value ?? '',
      classList: { contains: (name) => classes.has(name), add: (name) => classes.add(name),
        remove: (...names) => names.forEach((name) => classes.delete(name)),
        toggle: (name, on) => (on ? classes.add(name) : classes.delete(name)) } });
  }

  get parentElement() { return this.above instanceof Element ? this.above : null; }
  get elements() { return this.querySelectorAll('input, button'); }
  get checked() { return this.#checked; }
  /** One radio of a group at a time, as in a browser. */
  set checked(on) {
    let top = this;
    while (on && this.type === 'radio' && top.parentElement) top = top.parentElement;
    if (top !== this) top.querySelectorAll(`[name="${this.name}"]`).forEach((one) => { one.#checked = false; });
    this.#checked = on;
  }
  get name() { return this.getAttribute('name') ?? ''; }
  get type() { return this.getAttribute('type') ?? (this.tag === 'button' ? 'submit' : 'text'); }
  get href() { return new URL(this.getAttribute('href'), SITE).href; }
  get hidden() { return this.hasAttribute('hidden'); }
  set hidden(on) { if (on) this.attributes.hidden = ''; else delete this.attributes.hidden; }
  get textContent() { return this.nodes.map((node) => (node instanceof Element ? node.textContent : node)).join(''); }
  set textContent(words) { this.nodes = [words]; }

  hasAttribute(name) { return name in this.attributes; }
  getAttribute(name) { return this.attributes[name] ?? null; }
  setAttribute(name, value) { this.attributes[name] = String(value); }
  /** A copy with what is inside it, as `cloneNode(true)`. */
  cloneNode() {
    const copy = new Element(this.tag, { ...this.attributes });
    copy.nodes = this.nodes.map((node) => (node instanceof Element ? node.cloneNode() : node));
    copy.nodes.forEach((node) => { if (node instanceof Element) node.above = copy; });
    return copy;
  }
  get childNodes() { return this.nodes.map((node) => (node instanceof Element ? node : { cloneNode: () => node })); }
  replaceChildren(...nodes) { this.nodes = nodes; }
  matches(selector) { return selector.split(',').some((one) => fits(this, one.trim().replace(/\s*>\s*/g, ' >').split(/\s+/))); }
  closest(selector) { return this.matches(selector) ? this : this.parentElement?.closest(selector) ?? null; }
  querySelector(selector) { return this.querySelectorAll(selector)[0] ?? null; }
  querySelectorAll(selector) {
    return this.nodes.filter((node) => node instanceof Element)
      .flatMap((node) => [...(node.matches(selector) ? [node] : []), ...node.querySelectorAll(selector)]);
  }

  click() {
    if (this.dispatchEvent(new Event('click', { bubbles: true, button: 0 }))) this.closest('a[href]')?.follow();
  }
}

/** «form [data-a] >.b[c="d"]:checked», read from its last piece upwards. */
function fits(element, pieces) {
  const child = pieces.at(-1).startsWith('>');
  const parts = pieces.at(-1).slice(child ? 1 : 0).match(/^[a-z][a-z0-9]*|#[\w-]+|\.[\w-]+|\[[\w-]+(?:="[^"]*")?\]|:checked/g) ?? [];
  if (parts.join('').length !== pieces.at(-1).length - (child ? 1 : 0)) throw new Error('selector not read: ' + pieces.join(' '));
  const own = parts.every((part) => {
    if (part === ':checked') return element.checked;
    if (part[0] === '#') return element.getAttribute('id') === part.slice(1);
    if (part[0] === '.') return element.classList.contains(part.slice(1));
    if (part[0] !== '[') return element.tag === part;
    const [, name, value] = /^\[([\w-]+)(?:="(.*)")?\]$/.exec(part);
    return element.hasAttribute(name) && (value === undefined || element.getAttribute(name) === value);
  });
  if (!own || pieces.length === 1) return own;
  for (let up = element.parentElement; up; up = child ? null : up.parentElement) {
    if (fits(up, pieces.slice(0, -1))) return true;
  }
  return false;
}

/** The elements of a page written as HTML, under the document. */
function grow(html, document) {
  let at = document;
  for (const [, close, tag, inside, words] of html.matchAll(/<(\/?)([a-z][a-z0-9]*)((?:\s+[\w-]+(?:="[^"]*")?)*)\s*>|([^<]+)/g)) {
    if (words !== undefined) {
      at.nodes.push(words);
    } else if (close) {
      at = at.above;
    } else {
      const attributes = [...inside.matchAll(/([\w-]+)(?:="([^"]*)")?/g)].map(([, name, value]) => [name, value ?? '']);
      const element = new Element(tag, Object.fromEntries(attributes));
      element.above = at;
      element.checked = 'checked' in element.attributes;
      at.nodes.push(element);
      if (tag !== 'input') at = element;
    }
  }
}

/**
 * @param site the pages by address, as the server writes them; they can change along the way
 * @param scripts the files of static/js every page loads, in the order of the layout
 * @param now the clock of the page, still
 * @param capacitor the bridge of the app, where the tab is the app's
 * @param tellsHistory false for a browser without the Navigation API
 */
export function browserTab(site, scripts, { now = 0, capacitor, tellsHistory = true } = {}) {
  const store = new Map();
  const entries = [];
  let at = -1;
  let keys = 0;
  let asked = null;

  const full = (to) => new URL(to, SITE).href;
  const entry = (to, key) => ({ key, url: full(to), state: null, page: { window: null } });
  const page = () => entries[at].page.window;

  function draw() {
    const window = new Target();
    const document = new Element('document');
    const html = site[tab.path];
    if (html === undefined) throw new Error('no page at ' + tab.path);
    grow(html, document);
    Object.assign(document, { above: window, readyState: 'interactive', body: document.querySelector('body'),
      getElementById: (id) => document.querySelector('#' + id) });
    document.querySelectorAll('a').forEach((link) => { link.follow = () => window.location.assign(link.href); });
    Object.assign(window, { document, innerWidth: 390, Capacitor: capacitor, getComputedStyle: () => ({ touchAction: 'auto' }),
      sessionStorage: { getItem: (key) => store.get(key) ?? null, setItem: (key, value) => store.set(key, String(value)),
        removeItem: (key) => store.delete(key) },
      location: { get href() { return entries[at].url; }, assign: (to) => { asked = () => enter(to); },
        replace: (to) => { asked = () => { leave(); entries[at] = entry(to, entries[at].key); draw(); }; },
        reload: () => { asked = () => { leave(); draw(); }; } },
      history: { get state() { return entries[at].state; }, go: (steps) => { asked = () => move(steps); },
        replaceState: (state) => { entries[at].state = { ...state }; },
        pushState: (state) => {
          entries.splice(++at, Infinity, { ...entries[at - 1], key: 'entry' + ++keys, state: { ...state } });
        } },
      navigation: tellsHistory ? { entries: () => entries.map(({ key }) => ({ key })),
        get currentEntry() { return { key: entries[at].key, index: at }; } } : undefined });
    entries[at].page.window = window;
    const context = vm.createContext({ window, document, URL, Element, Event, CustomEvent: Event, Date: { now: () => now, UTC: Date.UTC } });
    scripts.forEach((name) => vm.runInContext(readFileSync(new URL(name, SCRIPTS), 'utf8'), context));
    document.dispatchEvent(new Event('DOMContentLoaded', { bubbles: true }));
    document.readyState = 'complete';
    window.dispatchEvent(new Event('pageshow', { persisted: false }));
  }

  function leave() { page()?.dispatchEvent(new Event('pagehide')); }

  function enter(to) {
    if (at >= 0) leave();
    entries.splice(++at, Infinity, entry(to, 'entry' + ++keys));
    draw();
  }

  /** Along the history: a step of the same page, a page kept in memory, or a page asked again. */
  function move(steps, inMemory = false) {
    const next = entries[at + steps];
    if (!next) throw new Error('out of the site');
    const same = next.page === entries[at].page;
    if (!same) leave();
    at += steps;
    if (same) page().dispatchEvent(new Event('popstate', { state: next.state }));
    else if (inMemory) page().dispatchEvent(new Event('pageshow', { persisted: true }));
    else draw();
  }

  const does = (gesture) => (...said) => {
    const result = gesture(...said);
    for (let turns = 0; asked; turns++) {
      if (turns > 5) throw new Error('the page goes round in circles');
      const go = asked;
      asked = null;
      go();
    }
    return result;
  };
  const fire = (selector, type, init) => {
    const event = new Event(type, { bubbles: true, ...init });
    tab.$(selector).dispatchEvent(event);
    return event;
  };

  const tab = {
    get path() { return entries[at].url.slice(SITE.length); },
    $: (selector) => page().document.querySelector(selector),
    all: (selector) => page().document.querySelectorAll(selector),
    visit: does(enter),
    /** Closed by the phone in the background, the page is drawn again and was never told that it was going. */
    killed: does(() => draw()),
    reload: does(() => { leave(); draw(); }),
    /** The phone's own «back». */
    back: does(({ inMemory } = {}) => move(-1, inMemory)),
    fire: does(fire),
    click: does((selector) => tab.$(selector).click()),
    type: does((selector, words) => { tab.$(selector).value = words; fire(selector, 'input'); }),
    tick: does((...selectors) => selectors.forEach((selector) => {
      tab.$(selector).checked = !tab.$(selector).checked;
      ['input', 'change'].forEach((type) => fire(selector, type));
    })),
    /** The form sent, and the page the server answers with. */
    submit: does((selector, answer) => { if (!fire(selector, 'submit').defaultPrevented) enter(answer); }),
    /** What the page's other scripts ask of its window. */
    run: does((work) => work(page())),
  };
  return tab;
}
