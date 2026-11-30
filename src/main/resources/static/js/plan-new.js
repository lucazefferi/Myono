/* ---------------------------------------------------------------------------
 * «Nuovo piano» a passi (30/11, Luca: «deve essere più interattivo e mobile»): training/plan-new.html.
 *
 * Il modulo arriva intero, e senza script si vede tutto: i cinque passi uno sotto l'altro, e il server sceglie da sé
 * cosa leggere (PlanBookController.save). Qui:
 *   - un passo alla volta, con i trattini e «Passo N di M» dai segnaposto del server (%N%, %OF%): un passo lontano si
 *     toglie con una classe (is-away) e inert, MAI con [hidden], che spegne i campi delle parti nascoste;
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
    all(form, '.plan-part input, .plan-part select, .plan-part textarea').forEach(function (field) {
      field.disabled = field.closest('[hidden]') !== null;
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

  /*
   * Le tre domande già risposte (mock B, 30/11; Luca: «procedi con i tre fogli»): una riga della carta apre il foglio della sua
   * domanda. I fogli arrivano aperti, che senza script è un pannello nel flusso con le caselle; qui si chiudono, si scoprono la
   * carta, le scelte da toccare e il «No / Sì», e ogni volta che un foglio si chiude la carta dice quello che c'è scritto.
   * Le scelte non sono campi: scrivono nella casella, che è quella che parte (intent, limitations, dietConditions).
   */
  function intakeSheet(form) {
    var sheets = all(form, '[data-plan-intake-sheet]');
    var card = form.querySelector('[data-plan-intake-card]');
    if (!sheets.length || !card) return;
    sheets.forEach(function (sheet) {
      if (typeof sheet.close === 'function' && sheet.open) sheet.close();
      else sheet.removeAttribute('open');
      all(sheet, '[data-intake-js]').forEach(function (part) { part.hidden = false; });
      all(sheet, '[data-intake-nojs]').forEach(function (part) { part.hidden = true; });
      intakeParts(sheet);
      sheet.addEventListener('close', function () { intakeCard(form, card); });
      sheet.addEventListener('click', function (event) {
        var chip = event.target.closest('[data-intake-chip]');
        if (!chip) return;
        var box = sheet.querySelector('[data-intake-box]');
        box.value = toggleWord(box.value, chip.getAttribute('data-intake-chip'));
        intakeParts(sheet);
      });
      sheet.addEventListener('input', function () { intakeParts(sheet); });
      sheet.addEventListener('change', function (event) {
        if (!event.target.closest('[data-intake-segment]')) return;
        var box = sheet.querySelector('[data-intake-box]');
        var none = sheet.querySelector('[data-intake-none]');
        var nothing = event.target.value === 'no';
        var noneWord = card.getAttribute('data-limits-none') || '';
        // «No, nessuno» degli infortuni si scrive (una casella vuota è una domanda a cui nessuno ha risposto); il «Niente da
        // dichiarare» dell'alimentazione è la sua casella vera. «Sì» toglie la parola, non quello che l'atleta ha scritto.
        if (none) none.checked = nothing;
        else if (nothing) box.value = noneWord;
        else if (box.value.trim() === noneWord) box.value = '';
        intakeParts(sheet);
      });
    });
    card.hidden = false;
    all(form, '[data-plan-intake-help]').forEach(function (help) { help.hidden = false; });
  }

  /* Le scelte accese per quello che c'è nella casella, e il resto del foglio solo con «Sì». */
  function intakeParts(sheet) {
    var box = sheet.querySelector('[data-intake-box]');
    var text = box ? box.value.toLowerCase() : '';
    all(sheet, '[data-intake-chip]').forEach(function (chip) {
      chip.setAttribute('aria-pressed', text.indexOf(chip.getAttribute('data-intake-chip').toLowerCase()) >= 0 ? 'true' : 'false');
    });
    var yes = sheet.querySelector('[data-intake-segment] input[value="yes"]');
    var more = sheet.querySelector('[data-intake-more]');
    if (yes && more) more.hidden = !yes.checked;
  }

  /* Una parola delle scelte: c'è, e si toglie con la sua virgola; non c'è, e va in testa. */
  function toggleWord(text, word) {
    var at = text.toLowerCase().indexOf(word.toLowerCase());
    if (at < 0) return text.trim() ? word + ', ' + text.trim() : word;
    var rest = text.slice(0, at) + text.slice(at + word.length);
    return rest.replace(/^\s*,\s*/, '').replace(/,\s*,/, ',').replace(/,\s*$/, '').trim();
  }

  function intakeCard(form, card) {
    var unsaid = card.getAttribute('data-unsaid') || '';
    function said(name) {
      var field = form.querySelector('[name="' + name + '"]');
      return field && field.value.trim() ? field.value.trim() : '';
    }
    var none = form.querySelector('[data-intake-none]');
    var answers = {
      intent: said('intent') || unsaid,
      limits: said('limitations') || unsaid,
      diet: none && none.checked ? card.getAttribute('data-diet-none') : said('dietConditions') || unsaid
    };
    all(card, '[data-intake-answer]').forEach(function (line) {
      line.textContent = answers[line.getAttribute('data-intake-answer')];
    });
  }

  /* ---------- i passi ---------- */

  function stepsOf(form) {
    return all(form, '[data-plan-step]').filter(function (step) { return !step.hidden; });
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
    var last = i === list.length - 1;
    var next = form.querySelector('[data-plan-next]');
    var back = form.querySelector('[data-plan-back]');
    var submit = form.querySelector('[data-plan-submit]');
    if (next) {
      next.hidden = last;
      var count = parseInt(form.dataset.perWeek || '0', 10);
      var sportStep = list[i] && list[i].getAttribute('data-plan-step') === '2' && count > 0
        && !form.querySelector('[data-plan-sport-part]').hidden;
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
   * fine entro lo stesso tetto, il giorno di una gara nuova. Senza, si arrivava alla palestra e «Visiona proposta del piano»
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

  function goTo(form, a) {
    form.dataset.step = String(a);
    showStep(form, true);
  }

  function next(form) {
    var list = stepsOf(form);
    var i = current(form);
    if (!isValid(form, list[i])) return;
    goTo(form, Math.min(list.length - 1, i + 1));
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
        var name = label.querySelector('.plan-tile-name, .plan-purpose-name');
        return (name || label).textContent.trim();
      }
      var weeksField = step.querySelector('#plan-weeks:not([disabled])');
      if (weeksField && weeksField.value) {
        add((where.getAttribute('data-weeks') || '').replace('%N%', weeksField.value));
        var until = step.querySelector('[data-plan-weeks-until]');
        if (until) add(until.textContent.trim());
      }
      var untilField = step.querySelector('#plan-until:not([disabled])');
      if (untilField && untilField.value) {
        var lang = document.documentElement.lang || undefined;
        var day = new Date(untilField.value + 'T12:00:00');
        add((where.getAttribute('data-until') || '').replace('%D%', isNaN(day) ? untilField.value
          : day.toLocaleDateString(lang, { day: 'numeric', month: 'short' })));
      }
      var source = step.querySelector('[data-plan-gym-source]:checked:not([disabled]), input[type="hidden"][data-plan-gym-source]');
      if (source) add(where.getAttribute(source.value === 'nuove' ? 'data-gym-new' : 'data-gym-mine'));
      var quiet = ['gymSplit', 'gymExperience', 'gymPlace', 'giorniDiFila', 'scheda', 'noDietConditions', 'start', 'giorni'];
      all(step, 'input:checked:not([disabled])').forEach(function (box) {
        if (box.type === 'hidden' || box.matches('[data-plan-duration], [data-plan-gym-source]')) return;
        if (quiet.indexOf(box.name) >= 0) return;
        if (box.name === 'gymFocus' && box.value === 'coach_decides') return;
        var text = labelOf(box);
        if (box.matches('[data-plan-tile-box]')) text += ' ' + timesOf(form, box.value);
        add(text);
      });
      var days = all(step, 'input[name="giorni"]:checked:not([disabled])').filter(function (box) { return box.value; })
        .map(function (box) { var shown = box.parentNode.querySelector('[title]'); return shown ? shown.title : box.value; });
      if (days.length) add(days.join(', '));
      var minutes = step.querySelector('[data-plan-range]:not([disabled])');
      var out = minutes && step.querySelector('[data-plan-range-out]');
      if (out && !minutes.closest('[hidden]')) add(out.textContent.trim());
      return bits.slice(0, 4).join(' · ');
    }
    var rows = list.slice(0, -1).map(function (step, n) {
      var title = step.querySelector('.plan-step-title');
      var shown = title ? all(title, 'span').filter(function (s) { return !s.hidden; })[0] || title : null;
      var a = document.createElement('a');
      a.className = 'plan-summary-row';
      a.href = '#' + step.id;
      a.setAttribute('data-plan-goto', String(n));
      // Come nel mock: la risposta è la riga, la domanda la riga piccola sotto, e il «›» dice che si tocca.
      var answer = document.createElement('span');
      answer.className = 'plan-summary-name';
      answer.textContent = wordsOf(step);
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
      return a;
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
    // Aperte senza script (sono campi senza vincoli), chiuse con lo script: chi corre sa già i suoi numeri.
    all(form, '[data-plan-intake], [data-plan-running]').forEach(function (fold) { fold.open = false; });
    weeksInStep(form, null);
    intakeSheet(form);
    // Il passo da aprire: quello di un rifiuto (PlanBookController.stepOf), se no il primo.
    var open = parseInt(form.getAttribute('data-plan-step-open') || '', 10);
    refresh(form);
    if (open > 0) {
      var list = stepsOf(form);
      var where = list.findIndex(function (p) { return parseInt(p.getAttribute('data-plan-step'), 10) >= open; });
      form.dataset.step = String(where < 0 ? list.length - 1 : where);
    }
    showStep(form, false);

    form.addEventListener('change', function (event) {
      var t = event.target;
      if (t.matches('[data-plan-tile-box]')) keepAlone(form, t);
      if (t.matches('[data-plan-gym-card]')) {
        var part = t.closest('[data-plan-gym]');
        if (part) part.dataset.toccate = '1';
      }
      if (t.matches('[data-plan-range]')) showRange(t);
      refresh(form);
    });
    form.addEventListener('input', function (event) {
      if (event.target.matches('[data-plan-range]')) showRange(event.target);
      if (event.target.matches('#plan-weeks')) { weeksInStep(form, null); untilLine(form); }
      if (event.target.matches('[data-plan-weeks-range]')) { weeksInStep(form, event.target.value); untilLine(form); }
    });
    // Con la tastiera aperta i comandi in fondo scendono nel flusso, o coprono il campo in cui si scrive.
    form.addEventListener('focusin', function (event) {
      if (event.target.matches('input[type="text"], input:not([type]), textarea')) form.classList.add('is-typing');
    });
    form.addEventListener('focusout', function () { form.classList.remove('is-typing'); });
    form.addEventListener('click', function (event) {
      var t = event.target;
      // Il primo passo va avanti da sé, con il dito o il clic: le frecce della tastiera cambiano scelta e basta.
      if (t.matches('[data-plan-purpose]') && event.detail > 0) {
        refresh(form);
        setTimeout(function () { next(form); }, 180);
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
      if (t.closest('[data-plan-back]')) { goTo(form, Math.max(0, current(form) - 1)); return; }
      var row = t.closest('[data-plan-goto]');
      if (row) {
        event.preventDefault();
        goTo(form, parseInt(row.getAttribute('data-plan-goto'), 10) || 0);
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
      if (event.submitter && event.submitter.name === 'conflitto') return;
      var list = stepsOf(form);
      for (var i = 0; i < list.length; i++) {
        if (!isValid(form, list[i])) {
          event.preventDefault();
          goTo(form, i);
          isValid(form, list[i]);
          return;
        }
      }
    });
    all(form, '[type="submit"]').forEach(function (b) { b.formNoValidate = true; });
  }

  function showRange(range) {
    var out = range.parentNode.querySelector('[data-plan-range-out]');
    if (out) out.textContent = (range.getAttribute('data-format') || '%N%').replace('%N%', range.value);
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', setUp);
  else setUp();
})();
