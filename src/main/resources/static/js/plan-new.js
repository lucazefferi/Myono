/* ---------------------------------------------------------------------------
 * «Nuovo piano» a passi (30/11, Luca: «deve essere più interattivo e mobile»): training/plan-new.html.
 *
 * Il modulo arriva intero, e senza script si vede tutto: i passi uno sotto l'altro, e il server sceglie da sé cosa leggere
 * (PlanBookController.save). Qui:
 *   - un passo alla volta, una domanda per passo (12/12), con i trattini e «Passo N di M» dai segnaposto del server (%N%,
 *     %OF%): un passo lontano si toglie con una classe (is-away) e inert, MAI con [hidden], che spegne i campi delle parti
 *     nascoste;
 *   - ogni passo è una voce della storia del browser: «Indietro», la freccia, il gesto del telefono e «Indietro» della pagina
 *     tornano al passo prima, mai all'inizio; e le risposte si tengono in sessionStorage, così una pagina tornata indietro
 *     o ricaricata riparte com'era (Luca, 12/12: «ogni step va salvato quando concluso così non si perde nulla»);
 *   - un passo con una scelta sola (data-plan-step-auto) va avanti al tocco;
 *   - le parti che le scelte non chiedono si nascondono e i loro campi si spengono (disabled): un campo spento non ferma
 *     l'invio e non parte, quindi una data scritta a metà in una parte nascosta non ferma «Visiona proposta del piano»;
 *   - le tessere degli sport, con le volte a settimana sotto (− e +), quelli che il piano misto non incastra da soli;
 *   - il numero grande delle settimane con − e +, e fino a quando; lo slider della durata della palestra;
 *   - il riepilogo, composto dalle parole che il server ha scritto sulle scelte: nessuna frase scritta qui.
 * La validazione è per passo, con la frase della casa sotto al campo (myonoShowInvalid), e l'invio porta al primo passo
 * sbagliato invece di fermarsi su un campo che non si vede.
 * ------------------------------------------------------------------------ */
(function () {
  'use strict';

  /* Le discipline in cui il passo sul chilometro serve: quelle che corrono (PlanWriter). */
  var RUNS = ['RUNNING', 'TRAIL', 'HYROX', 'OCR'];

  function all(root, selector) { return Array.prototype.slice.call(root.querySelectorAll(selector)); }

  function checkedValue(form, selector) {
    var one = form.querySelector(selector + ':checked');
    return one ? one.value : '';
  }

  /* Le tessere spuntate, nell'ordine della pagina. */
  function sports(form) {
    return all(form, '[data-plan-tile-box]').filter(function (b) { return b.checked && !b.disabled; })
      .map(function (b) { return b.value; });
  }

  function timesOf(form, one) {
    var field = form.querySelector('[name="volte_' + (one === 'ALTRO' ? 'OTHER' : one) + '"]');
    return field ? parseInt(field.value, 10) || 0 : 0;
  }

  /* ---------- le parti ---------- */

  function refresh(form) {
    var purpose = checkedValue(form, '[data-plan-purpose]');
    var goal = form.querySelector('[data-plan-goal]:checked');
    var countedRace = purpose === 'RACE' && goal !== null && goal.value !== '';
    all(form, '[data-plan-for]').forEach(function (p) { p.hidden = p.getAttribute('data-plan-for') !== purpose; });
    all(form, '[data-plan-unless]').forEach(function (p) { p.hidden = p.getAttribute('data-plan-unless') === purpose; });
    // La gara nuova: senza gare segnate c'è solo lei, altrimenti la chiede «Una gara nuova».
    var newRace = !form.querySelector('input[type="radio"][name="gara"]')
      || form.querySelector('input[name="gara"][value="nuova"]:checked') !== null;
    all(form, '[data-plan-race-new]').forEach(function (p) { p.hidden = purpose !== 'RACE' || !newRace; });
    all(form, '[data-plan-sport-part]').forEach(function (p) { p.hidden = purpose === '' || countedRace; });
    all(form, '[data-plan-goal-days]').forEach(function (p) { p.hidden = !countedRace; });
    var chosen = purpose === '' || countedRace ? [] : sports(form);
    all(form, '[data-plan-tile]').forEach(function (cell) {
      var box = cell.querySelector('[data-plan-tile-box]');
      var times = cell.querySelector('[data-plan-times]');
      if (times) times.hidden = !(box && box.checked);
    });
    all(form, '[data-plan-other-sport]').forEach(function (p) { p.hidden = chosen.indexOf('ALTRO') < 0; });
    sumTimes(form, chosen);
    var hasGym = !countedRace && chosen.indexOf('STRENGTH') >= 0;
    gym(form, hasGym, chosen.length > 1);
    all(form, '[data-plan-running]').forEach(function (p) {
      p.hidden = !(countedRace || chosen.some(function (one) { return RUNS.indexOf(one) >= 0; }));
    });
    var duration = form.querySelector('[data-plan-duration]:checked');
    all(form, '[data-plan-duration-for]').forEach(function (p) {
      p.hidden = duration !== null && p.getAttribute('data-plan-duration-for') !== duration.value;
    });
    // Un campo in una parte nascosta non parte. Dentro a un foglio delle tre domande, però, quello che lo script nasconde
    // (la casella «niente da dichiarare» senza script, le caselle di «Sì») è un modo di mostrare il foglio, non una parte che
    // la scelta toglie: il foglio si guarda dal suo posto in su (revisione del 30/11: spenti, non partivano, e il salvataggio
    // cancellava le risposte già date).
    all(form, '.plan-part input, .plan-part select, .plan-part textarea').forEach(function (field) {
      var from = field.closest('[data-plan-intake-sheet]') || field;
      field.disabled = from.closest('[hidden]') !== null;
    });
    untilLine(form);
    showStep(form, false);
  }

  /* Il totale delle volte a settimana, e i limiti di ogni tessera: sette da sola, cinque in un piano di più. */
  function sumTimes(form, chosen) {
    var tiles = form.querySelector('.plan-tiles');
    var total = form.querySelector('[data-mix-total]');
    if (!tiles) return;
    var mixed = chosen.length > 1;
    var most = parseInt(tiles.getAttribute(mixed ? 'data-most-mix' : 'data-most-alone'), 10) || 7;
    var sum = 0;
    chosen.forEach(function (one) {
      var field = form.querySelector('[name="volte_' + (one === 'ALTRO' ? 'OTHER' : one) + '"]');
      if (!field) return;
      var n = Math.max(1, Math.min(most, parseInt(field.value, 10) || 1));
      field.value = String(n);
      sum += n;
    });
    form.dataset.perWeek = String(sum);
    if (!total) return;
    var tooMany = sum > (parseInt(total.getAttribute('data-mix-most'), 10) || 7);
    total.hidden = !(mixed && tooMany);
    total.classList.toggle('is-too-many', tooMany);
    total.textContent = (total.getAttribute('data-mix-too-many') || '').replace('%N%', String(sum));
  }

  /* Uno sport che il piano misto non incastra si sceglie da solo: toccandolo gli altri si tolgono, e viceversa. */
  function keepAlone(form, touched) {
    if (!touched.checked) return;
    var mine = touched.closest('[data-plan-tile]');
    var mixable = mine && mine.hasAttribute('data-mixable');
    all(form, '[data-plan-tile]').forEach(function (cell) {
      if (cell === mine) return;
      var box = cell.querySelector('[data-plan-tile-box]');
      if (box && box.checked && (!mixable || !cell.hasAttribute('data-mixable'))) box.checked = false;
    });
  }

  /*
   * La palestra del piano (02/11, DA-FARE §65): con «Uso le mie» le righe delle schede, spuntate le prime quante le
   * palestre a settimana finché l'atleta non le tocca; con «Nuove» le domande del builder. La riga del conto la compone
   * qui dai pezzi che il server lascia sul markup.
   */
  function gym(form, hasGym, mixed) {
    var part = form.querySelector('[data-plan-gym]');
    all(form, '[data-plan-alike]').forEach(function (p) { p.hidden = !hasGym; });
    if (!part) return;
    part.hidden = !hasGym;
    if (!hasGym) return;
    var source = part.querySelector('[data-plan-gym-source]:checked, input[type="hidden"][data-plan-gym-source]');
    var own = !source || source.value === 'mie';
    var list = part.querySelector('[data-plan-gym-mine]');
    if (list) list.hidden = !own;
    var brief = part.querySelector('[data-plan-gym-brief]');
    if (brief) brief.hidden = own;
    var times = timesOf(form, 'STRENGTH');
    var boxes = all(part, '[data-plan-gym-card]');
    if (!part.dataset.toccate && String(times) !== part.dataset.times) {
      boxes.forEach(function (c, i) { c.checked = i < times; });
    }
    part.dataset.times = String(times);
    var ticked = boxes.filter(function (c) { return c.checked; });
    all(part, '[data-plan-gym-unread]').forEach(function (row) {
      row.hidden = !ticked.some(function (c) { return c.value === row.getAttribute('data-plan-gym-unread'); });
    });
    countLine(part.querySelector('[data-plan-gym-count]'), own ? ticked.length : -1, times);
  }

  /* «3 palestre a settimana: 2 sono le tue schede, 1 la scrive Myono.» Le mie a -1 vuol dire «Nuove». */
  function countLine(row, own, times) {
    if (!row) return;
    function piece(name, n) {
      return (row.getAttribute('data-' + name + (n === 1 ? '-one' : '-many')) || '').replace('%N%', String(n));
    }
    var head = piece('week', times);
    var rest;
    if (own < 0) {
      head = piece('new-head', times);
      rest = row.getAttribute('data-new');
    } else if (own === 0) {
      rest = row.getAttribute('data-none');
    } else if (own < times) {
      rest = piece('mine', own) + ', ' + piece('coach', times - own);
    } else if (own === times) {
      rest = row.getAttribute('data-all');
    } else {
      head = (row.getAttribute('data-rotate-head') || '').replace('%K%', String(own)).replace('%G%', piece('sessions', times));
      rest = row.getAttribute(own > 2 * times ? 'data-too-many' : 'data-rotate');
    }
    var strong = document.createElement('strong');
    strong.textContent = head;
    row.replaceChildren(strong, document.createTextNode(': ' + (rest || '') + '.'));
    row.hidden = times === 0;
  }

  /* Il numero grande delle settimane: dentro i limiti, e fino a quando, nella lingua della pagina. */
  function untilLine(form) {
    var big = form.querySelector('.plan-big');
    var field = form.querySelector('#plan-weeks');
    var untilText = form.querySelector('[data-plan-weeks-until]');
    if (!big || !field || !untilText) return;
    var n = parseInt(field.value, 10);
    if (!(n > 0)) { untilText.textContent = ''; return; }
    var day = new Date();
    // La domenica della settimana n, da questa; con «Parti da lunedì» il piano comincia la prossima (come il server).
    var later = form.querySelector('input[name="start"][value="next"]:checked:not([disabled])') ? 7 : 0;
    day.setDate(day.getDate() + n * 7 + later - ((day.getDay() + 6) % 7) - 1);
    var lang = document.documentElement.lang || undefined;
    var date = day.toLocaleDateString(lang, { day: 'numeric', month: 'short' });
    untilText.textContent = (big.getAttribute('data-until') || '').replace('%D%', date);
  }

  /*
   * La casella delle settimane e lo slider dicono lo stesso numero: la casella è quella che parte, lo slider la scrive.
   * Con un valore dallo slider si scrive la casella; senza, lo slider segue la casella.
   */
  function weeksInStep(form, fromRange) {
    var box = form.querySelector('#plan-weeks');
    var range = form.querySelector('[data-plan-weeks-range]');
    if (!box || !range) return;
    if (fromRange !== null) box.value = fromRange;
    else if (parseInt(box.value, 10) > 0) range.value = box.value;
  }

  /* ---------- i passi ---------- */

  /* I passi che le scelte chiedono: un passo dentro una parte nascosta (la palestra, le sue domande) non c'è. */
  function stepsOf(form) {
    return all(form, '[data-plan-step]').filter(function (step) { return step.closest('[hidden]') === null; });
  }

  function numberOf(step) { return parseInt(step.getAttribute('data-plan-step'), 10) || 0; }

  /* L'indice del passo con quel numero, o del primo prima di lui che c'è ancora. */
  function indexOfNumber(form, number) {
    var at = 0;
    stepsOf(form).forEach(function (step, n) { if (numberOf(step) <= number) at = n; });
    return at;
  }

  function current(form) {
    var i = parseInt(form.dataset.step || '0', 10) || 0;
    return Math.max(0, Math.min(stepsOf(form).length - 1, i));
  }

  function showStep(form, scrollUp) {
    var list = stepsOf(form);
    var i = current(form);
    form.dataset.step = String(i);
    list.forEach(function (step, n) {
      var away = n !== i;
      step.classList.toggle('is-away', away);
      if (away) step.setAttribute('inert', ''); else step.removeAttribute('inert');
    });
    var head = document.querySelector('[data-plan-steps-head]');
    if (head) {
      head.hidden = false;
      var dashes = head.querySelector('.plan-steps-dashes');
      dashes.replaceChildren.apply(dashes, list.map(function (_, n) {
        var t = document.createElement('span');
        if (n <= i) t.className = 'is-on';
        return t;
      }));
      head.querySelector('.plan-steps-count').textContent = (head.getAttribute('data-step-label') || '')
        .replace('%N%', String(i + 1)).replace('%OF%', String(list.length));
    }
    var arrow = document.querySelector('[data-plan-steps-back]');
    if (arrow) arrow.hidden = i === 0;
    // Dal secondo passo «Indietro» è la freccia: quello della pagina, che esce, si nasconde, o sono due (04/12).
    var leave = document.querySelector('main > .back-link');
    if (leave) leave.hidden = i > 0;
    var last = i === list.length - 1;
    var next = form.querySelector('[data-plan-next]');
    var back = form.querySelector('[data-plan-back]');
    var submit = form.querySelector('[data-plan-submit]');
    if (next) {
      next.hidden = last;
      var count = parseInt(form.dataset.perWeek || '0', 10);
      var sportStep = list[i] && list[i].hasAttribute('data-plan-sport-part') && count > 0;
      next.textContent = sportStep ? (next.getAttribute('data-count') || '').replace('%N%', String(count))
        : next.dataset.word;
    }
    if (back) back.hidden = i === 0;
    if (submit) submit.hidden = !last;
    if (last) summary(form, list);
    if (scrollUp) window.scrollTo({ top: 0, behavior: 'instant' });
  }

  /*
   * I controlli del server che la pagina fa prima di andare avanti (Luca, 30/11: «Se non completo alcune cose nello step
   * precedente, che sono cose obbligatorie, non posso andare nello step successivo»): le settimane da 1 al tetto, il giorno di
   * fine entro lo stesso tetto, il giorno di una gara nuova, i secondi di un passo fino a 59. Senza, si arrivava alla palestra e «Visiona proposta del piano»
   * riportava al passo 3. Le frasi sono quelle del server (data-plan-said), e il server rifiuta comunque.
   */
  function failsItsCheck(form, field) {
    var kind = field.getAttribute('data-plan-check');
    var value = (field.value || '').trim();
    var big = form.querySelector('.plan-big');
    var most = parseInt(big && big.getAttribute('data-most'), 10) || 52;
    var today = new Date();
    today.setHours(0, 0, 0, 0);
    function dayOf(text) { var day = new Date(text + 'T00:00:00'); return isNaN(day) ? null : day; }
    if (kind === 'weeks') {
      var n = parseInt(value, 10);
      return !/^[0-9]{1,2}$/.test(value) || n < 1 || n > most;
    }
    // The seconds of a pace (23/12, a tester's «5:90»): sixty and more is not a time.
    if (kind === 'seconds') {
      return value !== '' && (!/^[0-9]{1,2}$/.test(value) || parseInt(value, 10) > 59);
    }
    if (kind === 'until') {
      var until = dayOf(value);
      var last = new Date(today.getTime());
      last.setDate(last.getDate() + most * 7);
      return until === null || until < today || until > last;
    }
    if (kind === 'race-day') {
      var chips = form.querySelectorAll('input[name="gara"]:not([disabled])');
      var isNew = chips.length === 0 || form.querySelector('input[name="gara"][value="nuova"]:checked:not([disabled])');
      if (!isNew) return false;
      var race = dayOf(value);
      return race === null || race < today;
    }
    return false;
  }

  /* Un passo è a posto quando i suoi campi accesi lo sono, e quando ha quello che chiede: uno sport, un giorno. */
  function isValid(form, step) {
    if (typeof window.myonoClearInvalid === 'function') window.myonoClearInvalid(form);
    var need = all(step, '[data-plan-need]').filter(function (group) {
      return !group.closest('[hidden]') && !group.querySelector('input:checked:not([disabled])');
    })[0];
    var fields = all(step, 'input, select, textarea').filter(function (c) { return !c.disabled; });
    fields.forEach(function (c) { c.setCustomValidity(''); });
    var unchecked = fields.filter(function (c) {
      return c.hasAttribute('data-plan-check') && !c.closest('[hidden]') && failsItsCheck(form, c);
    })[0];
    if (unchecked) {
      unchecked.setCustomValidity(unchecked.getAttribute('data-plan-said') || '');
      fields = [unchecked].concat(fields);
    }
    // Un piano di più sport oltre i sette a settimana: la riga lo dice già, e «Avanti» si ferma lì invece del rifiuto.
    var total = step.querySelector('[data-mix-total].is-too-many:not([hidden])');
    if (!need && total) {
      var box = step.querySelector('[data-plan-tile-box]:checked');
      if (box) {
        box.setCustomValidity(total.textContent);
        fields = [box].concat(fields);
      }
    }
    if (need) {
      // Il primo campo che si può mostrare: il valore vuoto nascosto dei giorni viene prima, e un campo nascosto non si
      // valida - la frase non usciva, e «Avanti» andava oltre fino al rifiuto del server.
      var first = need.querySelector('input:not([type="hidden"]):not([disabled])');
      if (first) {
        first.setCustomValidity(need.getAttribute('data-plan-need'));
        fields = [first].concat(fields);
      }
    }
    for (var n = 0; n < fields.length; n++) {
      if (!fields[n].checkValidity()) {
        if (typeof window.myonoShowInvalid === 'function') window.myonoShowInvalid(fields[n]);
        fields[n].setCustomValidity('');
        return false;
      }
    }
    return true;
  }

  /*
   * La storia del browser, un passo per voce (12/12, Luca: «se torno indietro devo sempre essere mandato allo step precedente
   * non all'inizio della funzionalità, ovunque sempre»). Ogni voce dice il numero del passo e quante voci ha sotto di sé
   * (depth): avanti si aggiunge una voce, indietro si torna a quella prima, e un salto dal riepilogo torna indietro di
   * quante voci servono, così dopo il passo saltato «Indietro» porta al passo prima di lui e non al riepilogo.
   */
  function stateOf() {
    var state = window.history.state;
    return state && typeof state.planStep === 'number' ? state : null;
  }

  function remember(form, how) {
    var step = stepsOf(form)[current(form)];
    var state = stateOf();
    var depth = state ? state.planDepth : 0;
    var entry = { planStep: step ? numberOf(step) : 1, planDepth: how === 'push' ? depth + 1 : depth };
    try {
      if (how === 'push') window.history.pushState(entry, '');
      else window.history.replaceState(entry, '');
    } catch (e) { /* una storia che non si scrive lascia i passi com'erano: i comandi della pagina funzionano lo stesso */ }
  }

  function goTo(form, a, how) {
    form.dataset.step = String(a);
    showStep(form, true);
    remember(form, how || 'replace');
    keep(form);
  }

  /* Indietro di un passo: la voce prima nella storia, che è il passo prima; senza voci, il passo prima e basta. */
  function back(form) {
    var i = current(form);
    if (i === 0) return false;
    var state = stateOf();
    if (state && state.planDepth > 0) window.history.back();
    else goTo(form, i - 1, 'replace');
    return true;
  }

  /* Un salto all'indietro (una riga del riepilogo, l'invio che torna al primo passo sbagliato): le voci in mezzo si tolgono. */
  function backTo(form, a) {
    var i = current(form);
    var state = stateOf();
    var steps = i - a;
    if (steps > 0 && state && state.planDepth >= steps) window.history.go(-steps);
    else goTo(form, a, 'replace');
  }

  function next(form) {
    var list = stepsOf(form);
    var i = current(form);
    if (!isValid(form, list[i])) return;
    if (i >= list.length - 1) return;
    goTo(form, i + 1, 'push');
  }

  /*
   * Le risposte in sessionStorage, a ogni passo e a ogni scelta: una pagina tornata con il gesto del telefono, o ricaricata,
   * le rimette. Non quelle che il server ha già rimesso (un rifiuto, «riprendi» dalla proposta: il passo da aprire c'è), e
   * non le tre domande, che sono un foglio loro e si salvano altrove. Solo per questa scheda del browser, e mai al server.
   */
  var KEPT = 'myonoNewPlan';

  function keep(form) {
    var values = {};
    all(form, 'input[name], select[name], textarea[name]').forEach(function (field) {
      if (field.type === 'hidden' || field.type === 'file' || field.closest('[data-plan-intake-sheet]')) return;
      var list = values[field.name] || (values[field.name] = []);
      if (field.type === 'checkbox' || field.type === 'radio') {
        if (field.checked) list.push(field.value);
      } else {
        list.push(field.value);
      }
    });
    try {
      window.sessionStorage.setItem(KEPT, JSON.stringify({ values: values, step: stepsOf(form)[current(form)]
        ? numberOf(stepsOf(form)[current(form)]) : 1 }));
    } catch (e) { /* senza sessionStorage si perde solo il ritorno: il modulo resta quello della pagina */ }
  }

  function keptFor(form) {
    if (form.hasAttribute('data-plan-step-open')) return null;
    var nav = window.performance && typeof window.performance.getEntriesByType === 'function'
      ? window.performance.getEntriesByType('navigation')[0] : null;
    if (!nav || (nav.type !== 'back_forward' && nav.type !== 'reload')) return null;
    try {
      var kept = JSON.parse(window.sessionStorage.getItem(KEPT) || 'null');
      return kept && kept.values ? kept : null;
    } catch (e) { return null; }
  }

  function putBack(form, kept) {
    var counters = {};
    all(form, 'input[name], select[name], textarea[name]').forEach(function (field) {
      if (field.type === 'hidden' || field.type === 'file' || field.closest('[data-plan-intake-sheet]')) return;
      if (!Object.prototype.hasOwnProperty.call(kept.values, field.name)) return;
      var said = kept.values[field.name];
      if (field.type === 'checkbox' || field.type === 'radio') {
        field.checked = said.indexOf(field.value) >= 0;
      } else {
        var n = counters[field.name] || 0;
        counters[field.name] = n + 1;
        if (n < said.length) field.value = said[n];
      }
    });
    all(form, '[data-plan-range]').forEach(function (range) {
      range.dispatchEvent(new Event('input', { bubbles: true }));
    });
  }

  /* Il riepilogo: una riga per passo, con le parole delle scelte, che riporta al passo. */
  function summary(form, list) {
    var where = form.querySelector('[data-plan-summary]');
    if (!where) return;
    var help = form.querySelector('[data-plan-summary-help]');
    if (help) help.hidden = false;
    where.hidden = false;
    // Le scelte di un passo dette come frasi, non come etichette in fila: «8 settimane · fino al 24 gen · lun, mar, gio»,
    // «Schede scritte da Myono · Forza · 60'». Le domande di contorno (la divisione, il luogo, i giorni di fila) restano
    // nel loro passo: in una riga non ci stanno, e la riga porta lì.
    function wordsOf(step) {
      var bits = [];
      function add(text) { if (text && bits.indexOf(text) < 0) bits.push(text); }
      function labelOf(box) {
        var label = box.closest('label');
        if (!label) return '';
        var name = label.querySelector('.plan-tile-name, .plan-purpose-name, .record-what');
        return (name || label).textContent.trim();
      }
      function dayOf(value) {
        var lang = document.documentElement.lang || undefined;
        var day = new Date(value + 'T12:00:00');
        return isNaN(day) ? value : day.toLocaleDateString(lang, { day: 'numeric', month: 'short' });
      }
      var weeksField = step.querySelector('#plan-weeks:not([disabled])');
      var byWeeks = step.querySelector('[data-plan-duration][value="settimane"]:checked');
      if (weeksField && weeksField.value && byWeeks) {
        add((where.getAttribute('data-weeks') || '').replace('%N%', weeksField.value));
        var until = step.querySelector('[data-plan-weeks-until]');
        if (until) add(until.textContent.trim());
      }
      var untilField = step.querySelector('#plan-until:not([disabled])');
      if (untilField && untilField.value && !byWeeks) {
        add((where.getAttribute('data-until') || '').replace('%D%', dayOf(untilField.value)));
      }
      var source = step.querySelector('[data-plan-gym-source]:checked:not([disabled]), input[type="hidden"][data-plan-gym-source]');
      if (source) add(where.getAttribute(source.value === 'nuove' ? 'data-gym-new' : 'data-gym-mine'));
      all(step, 'input:checked:not([disabled])').forEach(function (box) {
        // Le scelte dei fogli delle tre domande («No / Sì», form="plan-intake-local") non sono risposte del piano.
        if (box.type === 'hidden' || box.matches('[data-plan-duration], [data-plan-gym-source], [form]')) return;
        if (box.name === 'giorni' || box.name === 'noDietConditions') return;
        if (box.name === 'gymFocus' && box.value === 'coach_decides') return;
        var text = labelOf(box);
        if (box.matches('[data-plan-tile-box]')) text += ' ' + timesOf(form, box.value);
        add(text);
      });
      var days = all(step, 'input[name="giorni"]:checked:not([disabled])').filter(function (box) { return box.value; })
        .map(function (box) { var shown = box.parentNode.querySelector('[title]'); return shown ? shown.title : box.value; });
      if (days.length) add(days.join(', '));
      all(step, 'select:not([disabled])').forEach(function (menu) {
        var picked = menu.options[menu.selectedIndex];
        if (picked) add(picked.textContent.trim());
      });
      all(step, '.programme-pace').forEach(function (pace) {
        var parts = all(pace, 'input:not([disabled])').map(function (f) { return f.value.trim(); });
        if (parts.length === 2 && parts[0] && parts[1]) add(parts[0] + ':' + parts[1]);
      });
      all(step, 'input[type="text"]:not([disabled]), input[type="date"]:not([disabled]), textarea:not([disabled])')
        .forEach(function (field) {
          if (field.closest('.programme-pace, .plan-times, .plan-big, [data-plan-duration-for]') || field.closest('[form]')) return;
          var value = field.value.trim();
          if (!value || field.closest('[data-plan-intake-sheet]')) return;
          add(field.type === 'date' ? dayOf(value) : value.length > 40 ? value.slice(0, 39) + '…' : value);
        });
      var minutes = step.querySelector('[data-plan-range]:not([disabled])');
      var out = minutes && step.querySelector('[data-plan-range-out]');
      if (out && !minutes.closest('[hidden]')) add(out.textContent.trim());
      return bits.slice(0, 4).join(' · ');
    }
    // Una riga per ogni passo che ha una risposta: quelli lasciati vuoti (il nome, la nota, la corsa) non si dicono.
    var rows = [];
    list.slice(0, -1).forEach(function (step, n) {
      var said = wordsOf(step);
      if (!said) return;
      var title = step.querySelector('.plan-step-title');
      var shown = title ? all(title, 'span').filter(function (s) { return !s.hidden; })[0] || title : null;
      var a = document.createElement('a');
      a.className = 'plan-summary-row';
      a.href = '#' + step.id;
      a.setAttribute('data-plan-goto', String(n));
      // Come nel mock: la risposta è la riga, la domanda la riga piccola sotto, e il «›» dice che si tocca.
      var answer = document.createElement('span');
      answer.className = 'plan-summary-name';
      answer.textContent = said;
      var asked = document.createElement('span');
      asked.className = 'plan-summary-what';
      asked.textContent = shown ? shown.textContent.trim() : '';
      var words = document.createElement('span');
      words.className = 'plan-summary-words';
      words.replaceChildren(answer, asked);
      var go = document.createElement('span');
      go.className = 'plan-summary-go';
      go.setAttribute('aria-hidden', 'true');
      go.textContent = '›';
      a.replaceChildren(words, go);
      rows.push(a);
    });
    where.replaceChildren.apply(where, rows);
  }

  /* ---------- la pagina ---------- */

  function setUp() {
    var form = document.querySelector('form[data-plan-steps]');
    if (!form || form.dataset.planReady) return;
    form.dataset.planReady = '1';
    form.classList.add('is-stepped');
    // La testata della pagina lascia il posto a quella dei passi (il mock: la barra e il passo, poi la domanda).
    var page = form.closest('main');
    if (page) page.classList.add('is-stepped-page');
    all(form, '[data-plan-weeks-range-part]').forEach(function (p) { p.hidden = false; });
    var nextButton = form.querySelector('[data-plan-next]');
    if (nextButton) nextButton.dataset.word = nextButton.textContent;
    all(form, '[data-plan-times-minus], [data-plan-times-plus], [data-plan-weeks-minus], [data-plan-weeks-plus]')
      .forEach(function (b) { b.hidden = false; });
    // Il passo da aprire: quello di un rifiuto o del ritorno dalla proposta (PlanBookController.stepOf, LAST_STEP); se no
    // quello della voce della storia o delle risposte tenute (una pagina tornata indietro o ricaricata); se no il primo.
    var kept = keptFor(form);
    if (kept) putBack(form, kept);
    weeksInStep(form, null);
    var open = parseInt(form.getAttribute('data-plan-step-open') || '', 10);
    var state = stateOf();
    if (!(open > 0) && state) open = state.planStep;
    else if (!(open > 0) && kept) open = kept.step;
    refresh(form);
    if (open > 0) {
      var list = stepsOf(form);
      var where = list.findIndex(function (p) { return numberOf(p) >= open; });
      form.dataset.step = String(where < 0 ? list.length - 1 : where);
    }
    showStep(form, false);
    // La storia: se la pagina si apre su un passo che non è il primo senza voci sue (un rifiuto, il ritorno dalla proposta),
    // ne mette una per ogni passo prima, così «Indietro» li ripercorre uno a uno.
    if (!state) {
      var at = current(form);
      var first = stepsOf(form)[0];
      try {
        window.history.replaceState({ planStep: first ? numberOf(first) : 1, planDepth: 0 }, '');
        stepsOf(form).slice(1, at + 1).forEach(function (step, n) {
          window.history.pushState({ planStep: numberOf(step), planDepth: n + 1 }, '');
        });
      } catch (e) { /* senza storia restano i comandi della pagina */ }
    }
    keep(form);
    window.addEventListener('popstate', function () {
      var entry = stateOf();
      if (!entry) return;
      form.dataset.step = String(indexOfNumber(form, entry.planStep));
      showStep(form, true);
      keep(form);
    });
    // «Indietro» della pagina (e il gesto dal bordo su iPhone, che lo tocca: indietro.js) da un passo che non è il primo
    // torna al passo prima, non a «Piani».
    var leaveLink = document.querySelector('a.back-link');
    if (leaveLink) {
      leaveLink.addEventListener('click', function (event) {
        if (back(form)) event.preventDefault();
      });
    }

    form.addEventListener('change', function (event) {
      var t = event.target;
      if (t.matches('[data-plan-tile-box]')) keepAlone(form, t);
      if (t.matches('[data-plan-gym-card]')) {
        var part = t.closest('[data-plan-gym]');
        if (part) part.dataset.toccate = '1';
      }
      refresh(form);
      keep(form);
    });
    form.addEventListener('input', function (event) {
      // La frase di un controllo di «Avanti» resta sul campo fino al tocco dopo: chi lo corregge non la deve trascinare.
      if (event.target.hasAttribute('data-plan-check')) event.target.setCustomValidity('');
      if (event.target.matches('#plan-weeks')) { weeksInStep(form, null); untilLine(form); }
      if (event.target.matches('[data-plan-weeks-range]')) { weeksInStep(form, event.target.value); untilLine(form); }
    });
    // Con la tastiera aperta i comandi in fondo scendono nel flusso, o coprono il campo in cui si scrive.
    form.addEventListener('focusin', function (event) {
      if (event.target.matches('input[type="text"], input:not([type]), textarea')) form.classList.add('is-typing');
    });
    form.addEventListener('focusout', function () { form.classList.remove('is-typing'); });
    // La freccia in cima (04/12) fa quello che fa «Indietro»: sta fuori dal modulo, nella testata dei passi.
    var arrow = document.querySelector('[data-plan-steps-back]');
    if (arrow) {
      arrow.addEventListener('click', function () { back(form); });
    }

    form.addEventListener('click', function (event) {
      var t = event.target;
      // Un passo con una scelta sola va avanti al tocco (12/12, Luca: «toccando uno deve mandare immediatamente allo step
      // dopo»), anche sulla scelta che era già accesa. Il tocco arriva sull'etichetta: il clic che lei gira alla casella, e
      // quello della tastiera (spazio), non contano, e le frecce cambiano scelta e basta.
      var choice = t.closest('label');
      var radio = choice && choice.querySelector('input[type="radio"]');
      if (radio && choice.closest('[data-plan-step-auto]') && (t !== radio || event.detail > 0)) {
        var from = current(form);
        setTimeout(function () {
          refresh(form);
          if (current(form) === from && radio.checked) next(form);
        }, 180);
        return;
      }
      var step = t.closest('[data-plan-times-minus], [data-plan-times-plus]');
      if (step) {
        var field = step.parentNode.querySelector('.plan-times-n');
        field.value = String((parseInt(field.value, 10) || 0) + (step.hasAttribute('data-plan-times-plus') ? 1 : -1));
        refresh(form);
        return;
      }
      var weekStep = t.closest('[data-plan-weeks-minus], [data-plan-weeks-plus]');
      if (weekStep) {
        var big = weekStep.closest('.plan-big');
        var weeksInput = form.querySelector('#plan-weeks');
        var most = parseInt(big.getAttribute('data-most'), 10) || 52;
        var n = (parseInt(weeksInput.value, 10) || 8) + (weekStep.hasAttribute('data-plan-weeks-plus') ? 1 : -1);
        weeksInput.value = String(Math.max(1, Math.min(most, n)));
        weeksInStep(form, null);
        untilLine(form);
        return;
      }
      if (t.closest('[data-plan-next]')) { next(form); return; }
      if (t.closest('[data-plan-back]')) { back(form); return; }
      var row = t.closest('[data-plan-goto]');
      if (row) {
        event.preventDefault();
        backTo(form, parseInt(row.getAttribute('data-plan-goto'), 10) || 0);
      }
    });
    // Invio in un campo va avanti di un passo: «Visiona proposta del piano» c'è solo all'ultimo.
    form.addEventListener('keydown', function (event) {
      // Invio va avanti solo da un campo in cui si scrive: su un collegamento («Annulla»), una piega o una scelta fa il suo.
      if (event.key !== 'Enter' || !event.target.matches('input[type="text"], input:not([type])')) return;
      var list = stepsOf(form);
      if (current(form) < list.length - 1) {
        event.preventDefault();
        next(form);
      }
    });
    // L'invio: ogni passo a posto, o si torna al primo sbagliato. Il browser non valida da sé un passo che non si vede.
    form.addEventListener('submit', function (event) {
      if (!(event.submitter && event.submitter.name === 'conflitto')) {
        var list = stepsOf(form);
        for (var i = 0; i < list.length; i++) {
          if (!isValid(form, list[i])) {
            event.preventDefault();
            backTo(form, i);
            setTimeout(function () { isValid(form, stepsOf(form)[current(form)]); }, 60);
            return;
          }
        }
      }
      showWait(event);
    });
    // Back from the proposal with the browser's own back, the page can come from the cache with the wait still on.
    window.addEventListener('pageshow', function () {
      var wait = document.getElementById('plan-wait');
      if (wait) wait.classList.remove('is-on');
    });
    all(form, '[type="submit"]').forEach(function (b) { b.formNoValidate = true; });
  }

  /*
   * The wait of the cards, for the plan too (16/12, Luca: «devo vedere l'animazione di creazione uguale a quella quando si
   * creano le schede, anche per il piano»). Only once the send really leaves: a later listener that stops it (the
   * validation of the house, myonoRefuses) leaves the form where it is, so it is asked after every listener has run.
   */
  function showWait(event) {
    var wait = document.getElementById('plan-wait');
    if (!wait) return;
    setTimeout(function () {
      if (!event.defaultPrevented) wait.classList.add('is-on');
    }, 0);
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', setUp);
  else setUp();
})();
