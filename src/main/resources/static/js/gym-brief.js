/*
 * Le domande della palestra (fragments/gym-brief :: questions), nel builder delle schede (30/11): la durata a slider, che scrive il suo valore accanto, e la carta delle tre domande con i suoi tre fogli
 * (fragments/intake :: card). Una pagina sola, caricata intera: lo script si prepara una volta, al caricamento. Nomi in inglese.
 */
(function () {
  'use strict';

  function all(root, selector) { return Array.prototype.slice.call(root.querySelectorAll(selector)); }

  /*
   * Le tre domande (30/11; Luca: mock B, «procedi con i tre fogli», e la carta anche la prima volta): una riga della carta apre
   * il foglio della sua domanda. I fogli arrivano aperti, che senza script è un pannello nel flusso con le caselle; qui si
   * chiudono e si scoprono la carta, le scelte da toccare e il «No / Sì».
   *
   * Le scelte e il testo libero sono due cose (revisione UX del 30/11: una scelta accesa perché la sua parola stava nel testo,
   * «Nessun diabete» accendeva «Diabete», e toglierla cancellava la parola dalla frase dell'atleta). Il campo che parte è un
   * nascosto con il nome della casella (intent, limitations, dietConditions): le scelte toccate, in ordine, poi il testo.
   * «No» non cancella niente: manda «Nessuno» (infortuni) o la casella vera «niente da dichiarare» (alimentazione, e il testo
   * non parte), e «Sì» rimette quello che c'era. La X, Escape e il tocco fuori annullano; solo «Salva» tiene.
   */
  function intakeSheet(form) {
    var sheets = all(form, '[data-plan-intake-sheet]');
    var card = form.querySelector('[data-plan-intake-card]');
    if (!sheets.length || !card) return;
    var noneWord = card.getAttribute('data-limits-none') || '';
    sheets.forEach(function (sheet) {
      if (typeof sheet.close === 'function' && sheet.open) sheet.close();
      else sheet.removeAttribute('open');
      all(sheet, '[data-intake-js]').forEach(function (part) { part.hidden = false; });
      all(sheet, '[data-intake-nojs]').forEach(function (part) { part.hidden = true; });
      var box = sheet.querySelector('[data-intake-box]');
      var sent = document.createElement('input');
      sent.type = 'hidden';
      sent.name = box.name;
      sent.setAttribute('data-steps-kept', '');
      box.removeAttribute('name');
      sheet.appendChild(sent);
      sheet.intake = { box: box, sent: sent, noneWord: noneWord, saved: false };
      readInto(sheet, box.value);
      compose(sheet);
      sheet.addEventListener('click', function (event) {
        var chip = event.target.closest('[data-intake-chip]');
        if (chip) {
          chip.setAttribute('aria-pressed', chip.getAttribute('aria-pressed') === 'true' ? 'false' : 'true');
          compose(sheet);
          return;
        }
        if (event.target.closest('[data-intake-save]')) sheet.intake.saved = true;
      });
      sheet.addEventListener('input', function () { compose(sheet); });
      sheet.addEventListener('change', function (event) {
        if (!event.target.closest('[data-intake-segment]')) return;
        var none = sheet.querySelector('[data-intake-none]');
        if (none) none.checked = event.target.value === 'no';
        compose(sheet);
      });
      sheet.addEventListener('close', function () {
        if (!sheet.intake.saved && sheet.intake.before) putBack(sheet, sheet.intake.before);
        sheet.intake.saved = false;
        compose(sheet);
        intakeCard(form, card);
      });
    });
    // L'istantanea all'apertura, prima del gancio di casa che apre il foglio (in cattura): è quello che la X rimette.
    document.addEventListener('click', function (event) {
      var row = event.target.closest && event.target.closest('[data-sheet-open^="plan-intake-"]');
      if (!row) return;
      var sheet = document.getElementById(row.getAttribute('data-sheet-open'));
      if (sheet && sheet.intake) sheet.intake.before = snapshot(sheet);
    }, true);
    card.hidden = false;
    all(form, '[data-plan-intake-help]').forEach(function (help) { help.hidden = false; });
    intakeCard(form, card);
  }

  /* The three answers of a form left halfway (28/12, steps.js): the choices, the words and «No / Sì», from what was sent. */
  document.addEventListener('steps:rows', function (event) {
    var values = event.detail.values;
    var card = event.target.querySelector('[data-plan-intake-card]');
    all(event.target, '[data-plan-intake-sheet]').forEach(function (sheet) {
      var said = sheet.intake && values[sheet.intake.sent.name];
      if (!said) return;
      var none = sheet.querySelector('[data-intake-none]');
      var nothing = none ? (values[none.name] || []).length > 0 : said[0] === sheet.intake.noneWord;
      if (none) none.checked = nothing;
      all(sheet, '[data-intake-segment] input').forEach(function (choice) {
        choice.checked = choice.value === 'no' ? nothing : !nothing && !!said[0];
      });
      readInto(sheet, said[0]);
      compose(sheet);
    });
    if (card) intakeCard(event.target, card);
  });

  /* Il testo salvato diviso in scelte (in testa, separate da virgole, solo se sono scelte esatte) e testo libero. */
  function readInto(sheet, text) {
    var value = (text || '').trim();
    var segment = sheet.querySelector('[data-intake-segment]');
    if (segment && !sheet.querySelector('[data-intake-none]') && value === sheet.intake.noneWord) value = '';
    var chips = all(sheet, '[data-intake-chip]');
    var parts = value ? value.split(/\s*,\s*/) : [];
    var picked = [];
    while (parts.length) {
      var word = parts[0].toLowerCase();
      var chip = chips.filter(function (c) { return c.getAttribute('data-intake-chip').toLowerCase() === word; })[0];
      if (!chip) break;
      picked.push(chip);
      parts.shift();
    }
    chips.forEach(function (c) { c.setAttribute('aria-pressed', picked.indexOf(c) >= 0 ? 'true' : 'false'); });
    sheet.intake.box.value = parts.join(', ');
  }

  /* Quello che parte, e il resto del foglio solo con «Sì»; «Salva» spento finché «No / Sì» non è scelto. */
  function compose(sheet) {
    var state = sheet.intake;
    var picked = all(sheet, '[data-intake-chip][aria-pressed="true"]').map(function (c) { return c.getAttribute('data-intake-chip'); });
    var rest = state.box.value.trim();
    var written = picked.concat(rest ? [rest] : []).join(', ');
    var segment = sheet.querySelector('[data-intake-segment]');
    var yes = segment && segment.querySelector('input[value="yes"]');
    var no = segment && segment.querySelector('input[value="no"]');
    var none = sheet.querySelector('[data-intake-none]');
    if (no && no.checked) state.sent.value = none ? '' : state.noneWord;
    else state.sent.value = written;
    var more = sheet.querySelector('[data-intake-more]');
    if (yes && more) more.hidden = !yes.checked;
    var save = sheet.querySelector('[data-intake-save]');
    if (save) save.disabled = !!segment && !(yes.checked || no.checked);
  }

  function snapshot(sheet) {
    var checked = sheet.querySelector('[data-intake-segment] input:checked');
    var none = sheet.querySelector('[data-intake-none]');
    return {
      chips: all(sheet, '[data-intake-chip]').map(function (c) { return c.getAttribute('aria-pressed'); }),
      rest: sheet.intake.box.value,
      segment: checked ? checked.value : null,
      none: none ? none.checked : null
    };
  }

  function putBack(sheet, before) {
    all(sheet, '[data-intake-chip]').forEach(function (c, n) { c.setAttribute('aria-pressed', before.chips[n]); });
    sheet.intake.box.value = before.rest;
    all(sheet, '[data-intake-segment] input').forEach(function (r) { r.checked = r.value === before.segment; });
    var none = sheet.querySelector('[data-intake-none]');
    if (none && before.none !== null) none.checked = before.none;
  }

  /* La carta: una riga per domanda con quello che parte, «Tocca per rispondere» dove manca, la spunta solo con tutte e tre. */
  function intakeCard(form, card) {
    var unsaid = card.getAttribute('data-unsaid') || '';
    function sent(name) {
      var field = form.querySelector('input[type="hidden"][name="' + name + '"], textarea[name="' + name + '"]');
      return field && field.value.trim() ? field.value.trim() : '';
    }
    var none = form.querySelector('[data-intake-none]');
    var answers = {
      intent: sent('intent'),
      limits: sent('limitations'),
      diet: none && none.checked ? card.getAttribute('data-diet-none') : sent('dietConditions')
    };
    var missing = 0;
    all(card, '[data-intake-answer]').forEach(function (line) {
      var said = answers[line.getAttribute('data-intake-answer')];
      line.textContent = said || unsaid;
      line.classList.toggle('is-missing', !said);
      if (!said) missing++;
    });
    var done = card.querySelector('[data-intake-done]');
    var todo = card.querySelector('[data-intake-todo]');
    if (done) done.hidden = missing > 0;
    if (todo) todo.hidden = missing === 0;
  }

  function fromTheGoal(form, tile) {
    var sheet = form.querySelector('[data-plan-intake-sheet="intent"]');
    var card = form.querySelector('[data-plan-intake-card]');
    if (!sheet || !sheet.intake) return;
    var state = sheet.intake;
    var picked = all(sheet, '[data-intake-chip][aria-pressed="true"]');
    var mine = state.box.value.trim() !== '' || picked.some(function (c) { return c !== state.byTheGoal; });
    if (mine) return;
    if (state.byTheGoal) state.byTheGoal.setAttribute('aria-pressed', 'false');
    state.byTheGoal = null;
    var word = tile.getAttribute('data-intake-word');
    var chip = word ? all(sheet, '[data-intake-chip]').filter(function (c) { return c.getAttribute('data-intake-chip') === word; })[0] : null;
    if (chip) {
      chip.setAttribute('aria-pressed', 'true');
      state.byTheGoal = chip;
    }
    compose(sheet);
    if (card) intakeCard(form, card);
  }

  function showRange(range) {
    var out = range.parentNode.querySelector('[data-plan-range-out]');
    if (out) out.textContent = (range.getAttribute('data-format') || '%N%').replace('%N%', range.value);
  }

  function setUp() {
    all(document, '[data-gym-brief]').forEach(function (brief) {
      if (brief.dataset.gymBriefReady) return;
      brief.dataset.gymBriefReady = '1';
      var form = brief.closest('form') || brief;
      intakeSheet(form);
      all(brief, '[data-plan-range]').forEach(showRange);
      brief.addEventListener('input', function (event) {
        if (event.target.matches('[data-plan-range]')) showRange(event.target);
      });
      // La tessera dell'obiettivo mette la sua parola nella prima delle tre domande, se è vuota o se ci ha messo la sua
      // un'altra tessera (Luca, 30/11: «Tessera precompila»). Quello che l'atleta ha scritto o toccato lì non si tocca.
      brief.addEventListener('change', function (event) {
        if (event.target.name === 'gymFocus') fromTheGoal(form, event.target);
      });
      // «Una sola» scheda nel builder: la divisione non si chiede (app.css, .is-one-card).
      function oneCard() {
        form.classList.toggle('is-one-card', !!form.querySelector('input[name="gymCards"][value="one"]:checked'));
      }
      form.addEventListener('change', function (event) {
        if (event.target.name === 'gymCards') oneCard();
      });
      oneCard();
      // The week of «Quante volte a settimana»: a dumbbell a time, like the one of «Nuovo piano».
      var times = form.querySelector('input[name="gymTimes"]');
      function week() {
        all(form, '[data-gym-times] .np-week > li').forEach(function (day, at) {
          if (at < Number(times.value)) day.setAttribute('data-tint', 'gym'); else day.removeAttribute('data-tint');
        });
      }
      if (times) {
        form.addEventListener('change', week);
        times.addEventListener('input', week);
        window.addEventListener('pageshow', week);
        week();
      }
    });
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', setUp);
  else setUp();
})();
