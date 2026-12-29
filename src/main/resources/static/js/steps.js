/* ---------------------------------------------------------------------------
 * The forms asked one step at a time: «Nuovo piano», «Crea scheda», the setup (28/12).
 *
 * Davide, from the testers: «premendo indietro si viene rimandati all'inizio e non alla sezione precedente. Invece deve
 * rimandare alla sezione precedente con salvato già quello che aveva scritto prima l'utente». Every form had its own answer or
 * none: the plan gave the answers back only after a reload or the phone's «back», the schedules left the page from any step
 * and kept nothing, the setup lost what was typed and not sent. The two rules, once for all of them:
 *
 *   - A STEP IS AN ENTRY of the browser's history ({myonoStep, myonoDepth}: which step, and how many of ours are under it).
 *     The arrow, «Indietro» of the page, the phone's gesture and its button all go back one entry, which is the step before.
 *   - THE ANSWERS ARE KEPT at every change, by the page's address, and given back however the page is reached, on the step it
 *     was left at. What the server wrote itself (a refusal, the return from a proposal) wins over them: a plain form says
 *     which answers it was drawn with (data-steps-version), and the ones kept from another version are not given back. Not by
 *     the browser either, which refills the fields of an entry come back to: such a form says autocomplete="off".
 *
 * In sessionStorage: this tab only, a day at most, never sent anywhere. Signing out clears it (Clear-Site-Data), and so does
 * any page without an athlete, so whoever signs in next finds nothing. A form with data-steps-ends (the path whose answers it
 * ends, empty for its own page) is over once it is sent and another page arrives; the same page again is a refusal, and the
 * answers stay.
 * ------------------------------------------------------------------------- */
(function () {
  'use strict';

  var STORE = 'myonoSteps';
  /** How many forms are remembered at a time, and for how long. */
  var MOST = 8;
  var A_DAY = 24 * 60 * 60 * 1000;
  /** The characters of one form's answers: beyond, they are not kept (a pasted page is not an answer). */
  var LONGEST = 60000;
  /** Parameters that say how the page was reached, not which form it is. */
  var PASSING = ['riprendi', 'cambia', 'strada'];

  /** The form's name in the store: the page's path and parameters, without the passing ones. */
  function address(href) {
    var url = new URL(href, 'https://myono.invalid');
    PASSING.forEach(function (name) { url.searchParams.delete(name); });
    return url.pathname + url.search;
  }

  function pathOf(key) { return key.split('?')[0]; }

  function isTick(field) { return field.type === 'checkbox' || field.type === 'radio'; }

  /** The answers by field name: the values ticked, or the values written, in the page's order. */
  function collect(fields) {
    var values = {};
    fields.forEach(function (field) {
      var list = values[field.name] || (values[field.name] = []);
      if (!isTick(field) || field.checked) list.push(field.value);
    });
    return values;
  }

  /** Writes the answers back in the fields, and says which ones changed. A field the answers do not name keeps its value. */
  function give(fields, values) {
    var seen = {};
    return fields.filter(function (field) {
      if (!Object.prototype.hasOwnProperty.call(values, field.name)) return false;
      var said = values[field.name];
      if (isTick(field)) {
        var ticked = said.indexOf(field.value) >= 0;
        if (field.checked === ticked) return false;
        field.checked = ticked;
        return true;
      }
      var n = seen[field.name] || 0;
      seen[field.name] = n + 1;
      if (n >= said.length || field.value === said[n]) return false;
      field.value = said[n];
      return true;
    });
  }

  /** The rows a list had, and the sets of each: «exercises[1].sets[2].reps» is a second row with three sets. */
  function rows(values, list) {
    var counts = [];
    var name = new RegExp('^' + list + '\\[(\\d+)\\]\\.(?:sets\\[(\\d+)\\]\\.)?');
    Object.keys(values).forEach(function (key) {
      var found = name.exec(key);
      if (!found) return;
      var row = parseInt(found[1], 10);
      while (counts.length <= row) counts.push(0);
      if (found[2] !== undefined) counts[row] = Math.max(counts[row], parseInt(found[2], 10) + 1);
    });
    return counts;
  }

  /** The store with a form's answers in it: the newest last, the oldest out when they are too many. */
  function put(all, key, values, step, now, version) {
    var next = all.filter(function (one) { return one.key !== key; });
    if (JSON.stringify(values).length <= LONGEST) {
      var one = { key: key, values: values, step: step, at: now };
      if (version) one.version = version;
      next.push(one);
    }
    return next.slice(-MOST);
  }

  /** What was answered in this form, or null: nothing, older than a day, or over answers the server has changed since. */
  function find(all, key, now, version) {
    var one = all.filter(function (each) { return each.key === key; })[0];
    return one && one.values && now - one.at < A_DAY && (one.version || null) === (version || null) ? one : null;
  }

  function versionOf(form) { return form.getAttribute('data-steps-version'); }

  /** A form of that path was sent: whatever its parameters, its answers are over when another page arrives. */
  function end(all, path) {
    return all.map(function (one) { return pathOf(one.key) === pathOf(path) ? Object.assign({}, one, { sent: true }) : one; });
  }

  /** What is left when a page arrives. The page of the form that was sent is a refusal: its answers go on. */
  function arrive(all, key, now) {
    return all.filter(function (one) { return now - one.at < A_DAY && (!one.sent || pathOf(one.key) === pathOf(key)); })
      .map(function (one) { return Object.assign({}, one, { sent: false }); });
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = { address: address, collect: collect, give: give, rows: rows, put: put, find: find, end: end,
      arrive: arrive, MOST: MOST, A_DAY: A_DAY, LONGEST: LONGEST };
    return;
  }

  function read() {
    try {
      var all = JSON.parse(window.sessionStorage.getItem(STORE) || '[]');
      return Array.isArray(all) ? all.filter(function (one) { return one && typeof one.key === 'string'; }) : [];
    } catch (e) { return []; }
  }

  function write(all) {
    try {
      window.sessionStorage.setItem(STORE, JSON.stringify(all));
    } catch (e) { /* no storage (a private window, a full one): the form still works, it just does not come back */ }
  }

  function here() { return address(window.location.href); }

  /** The athlete's answers: named fields, not a file; a hidden one only if it says that it is one. */
  function fieldsOf(form) {
    return Array.prototype.filter.call(form.elements, function (field) {
      return field.name && field.matches('input, select, textarea') && !/^(file|submit|button)$/.test(field.type)
        && (field.type !== 'hidden' || field.matches('[data-steps-kept], [data-catalog-id]'));
    });
  }

  /* ---------- the answers ---------- */

  /** Keeps the form as it is now, on the step it is at. Not while its answers are being written back, or forgotten. */
  function keep(form, step) {
    if (!form.dataset.stepsBusy) write(put(read(), here(), collect(fieldsOf(form)), step || 1, Date.now(), versionOf(form)));
  }

  /** The page's own scripts follow a field written from here. Not «input» on a catalogue name: it would open its menu. */
  function tell(field) {
    if (!field.matches('[data-catalog-field]')) field.dispatchEvent(new Event('input', { bubbles: true }));
    field.dispatchEvent(new Event('change', { bubbles: true }));
  }

  /**
   * The rows first (steps:rows, laid by the page's scripts), then the fields. Twice, because a field that changes can empty
   * others: «Distanza | Tempo» of a block clears its measures, a tile unticks another.
   */
  function restore(form, values) {
    form.dataset.stepsBusy = '1';
    form.dispatchEvent(new CustomEvent('steps:rows', { bubbles: true,
      detail: { exercises: rows(values, 'exercises'), blocks: rows(values, 'blocks'), values: values } }));
    give(fieldsOf(form), values).forEach(tell);
    give(fieldsOf(form), values).forEach(tell);
    delete form.dataset.stepsBusy;
  }

  /** The form in view, whose answers are kept once more as the page is left: a row taken away is not a field that changes. */
  var opened = null;

  /** The answers kept, given back again: part of the form has just arrived from the server. */
  function again(form) {
    var before = find(read(), here(), Date.now(), versionOf(form));
    if (before) restore(form, before.values);
  }

  /**
   * The step a form opens on, with its answers given back; own is the step the server asks for, if it wrote the form itself.
   * A page already walked (an entry of ours: reloaded, or come back to) has the newest answers in the store, newer than the
   * server's; any other page starts again from where it was left. data-steps-fresh: the server has just read or written this
   * form, and it wins even there - Safari keeps the entry when a page sends you back to its own address.
   */
  function open(form, own) {
    opened = form;
    var fresh = form.hasAttribute('data-steps-fresh');
    var walked = fresh ? null : at();
    var before = !fresh && (walked !== null || !own) ? find(read(), here(), Date.now(), versionOf(form)) : null;
    if (!before) return own || 1;
    restore(form, before.values);
    offerRestart(form);
    return walked !== null ? walked : before.step;
  }

  /* ---------- the history ---------- */

  function entry() {
    var state = window.history.state;
    return state && typeof state.myonoStep === 'number' && typeof state.myonoDepth === 'number' ? state : null;
  }

  function mark(step, depth, push) {
    try {
      var state = { myonoStep: step, myonoDepth: depth };
      if (push) window.history.pushState(state, '');
      else window.history.replaceState(state, '');
    } catch (e) { /* a history that cannot be written leaves the page's own commands, which still work */ }
  }

  /** The step of the entry in view, or null on a page that has none yet. */
  function at() { var now = entry(); return now ? now.myonoStep : null; }

  /** Forward: a new entry. The step taken says that the answers given back are good: «Ricomincia da capo» goes. */
  function forward(step) {
    var now = entry();
    if (command) command.hidden = true;
    mark(step, now ? now.myonoDepth + 1 : 1, true);
  }

  /** The same entry, on another step: a jump the history has no entry for. */
  function stay(step) { var now = entry(); mark(step, now ? now.myonoDepth : 0, false); }

  /** Back by some steps through the history; false when there are not so many of ours under this one. */
  function back(steps) {
    var now = entry();
    if (!now || now.myonoDepth < steps) return false;
    window.history.go(-steps);
    return true;
  }

  /** The steps up to the one that opens: an entry each, so «Indietro» walks them. A page already walked has its own. */
  function lay(steps) {
    if (entry()) { stay(steps[steps.length - 1]); return; }
    steps.forEach(function (step, n) { mark(step, n, n > 0); });
  }

  /**
   * «Ricomincia da capo»: the answers are forgotten and the page starts again as the server draws it. Back to the first entry
   * before that, or the steps already walked would still be under it.
   */
  function restart(form) {
    form.dataset.stepsBusy = '1';
    write(read().filter(function (one) { return one.key !== here(); }));
    function again() { window.location.replace(here()); }
    var now = entry();
    if (!now || now.myonoDepth === 0) { again(); return; }
    window.addEventListener('popstate', again, { once: true });
    window.history.go(-now.myonoDepth);
  }

  /** The command «Ricomincia da capo», where answers were given back: until the next step, which says that they are good. */
  var command = null;

  function offerRestart(form) {
    if (command) return;
    command = document.querySelector('[data-steps-restart]');
    if (!command) return;
    command.hidden = false;
    command.addEventListener('click', function () { restart(form); });
  }

  window.myonoSteps = { open: open, again: again, keep: keep, at: at, forward: forward, stay: stay, back: back, lay: lay };

  /* ---------- the pages ---------- */

  // A page with one plain form (the setup, «Altro»): what is typed and not sent comes back with the page.
  function plainForms() {
    document.querySelectorAll('form[data-steps-keep]').forEach(function (form) {
      open(form, 0);
      ['input', 'change'].forEach(function (type) {
        form.addEventListener(type, function () { keep(form, 1); });
      });
    });
  }

  // On the window, after every listener that can stop a send: a form the validation held back was not sent.
  window.addEventListener('submit', function (event) {
    var form = event.target;
    if (event.defaultPrevented || !form.hasAttribute('data-steps-ends')) return;
    write(end(read(), form.getAttribute('data-steps-ends') || here()));
    if (form === opened) opened = null;
  });

  window.addEventListener('pagehide', function () { if (opened) keep(opened, at()); });

  // A page the browser kept whole in memory is drawn with the answers of then: asked again.
  window.addEventListener('pageshow', function (event) {
    if (event.persisted && document.querySelector('form[data-steps-version]')) window.location.reload();
  });

  function onPage() {
    write(document.body.hasAttribute('data-zone') ? arrive(read(), here(), Date.now()) : []);
    plainForms();
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', onPage);
  else onPage();
})();
