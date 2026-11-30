/*
 * Le domande della palestra (fragments/gym-brief :: questions), in «Nuovo piano» e nel builder delle schede (30/11, Luca: «Devono
 * essere uguali»): la durata a slider, che scrive il suo valore accanto, e la carta delle tre domande con i suoi tre fogli
 * (fragments/intake :: card). Una pagina sola, caricata intera: lo script si prepara una volta, al caricamento. Nomi in inglese.
 */
(function () {
  'use strict';

  function all(root, selector) { return Array.prototype.slice.call(root.querySelectorAll(selector)); }

  /*
   * Le tre domande (30/11; Luca: mock B, «procedi con i tre fogli», e la carta anche la prima volta): una riga della carta apre
   * il foglio della sua domanda. I fogli arrivano aperti, che senza script è un pannello nel flusso con le caselle; qui si chiudono, si scoprono la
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
    });
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', setUp);
  else setUp();
})();
