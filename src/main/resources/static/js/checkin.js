/* Daily check-up interactions. Server-side validation remains authoritative. */
(function () {
  'use strict';
  function openDialog(dialog) {
    if (typeof dialog.showModal === 'function') { if (!dialog.open) dialog.showModal(); }
    else dialog.setAttribute('open', '');
    // Aperto, la casella di «Come stai oggi?» si misura: chiusa misurava zero.
    var box = dialog.querySelector('.checkin-say-form textarea');
    if (box && window.myonoAdattaCasella) window.myonoAdattaCasella(box);
  }
  function closeDialog(dialog) {
    if (typeof dialog.close === 'function') dialog.close();
    else dialog.removeAttribute('open');
  }
  function initialise(card) {
    var dialog = card.querySelector('[data-checkin-dialog]');
    var form = card.querySelector('[data-checkin-form]');
    if (!dialog || !form) return;
    var metrics = Array.prototype.slice.call(form.querySelectorAll('[data-checkin-metric]'));
    // Il salva e l'avanzamento stanno fuori dal modulo dei cinque valori dal 03/11: il salva lo manda per attributo
    // (form="checkin-five"), e accanto c'e' il modulo di «Come stai oggi?».
    var submit = dialog.querySelector('[data-checkin-submit]');
    var progress = dialog.querySelector('.checkin-progress');
    var progressCount = dialog.querySelector('[data-checkin-progress-count]');
    var progressBars = progress ? Array.prototype.slice.call(progress.querySelectorAll('.checkin-progress-bars span')) : [];
    var domsAreas = form.querySelector('[data-checkin-doms-areas]');
    function selectedDoms() { return form.querySelector('[data-checkin-doms-level]:checked'); }
    function syncDomsAreas() {
      if (!domsAreas) return;
      var selected = selectedDoms();
      var enabled = Boolean(selected && Number(selected.value) > 1);
      domsAreas.hidden = !enabled;
      domsAreas.setAttribute('aria-disabled', String(!enabled));
      domsAreas.querySelectorAll('input[type="checkbox"]').forEach(function (input) {
        input.disabled = !enabled;
        if (!enabled) input.checked = false;
      });
    }
    function syncCompletion() {
      var complete = metrics.filter(function (metric) {
        return Boolean(metric.querySelector('input[type="radio"]:checked'));
      }).length;
      if (submit) submit.disabled = complete !== metrics.length;
      if (progress) progress.setAttribute('aria-valuenow', String(complete));
      if (progressCount) progressCount.textContent = complete + '/' + metrics.length;
      progressBars.forEach(function (bar, index) { bar.classList.toggle('is-done', index < complete); });
    }
    // Le porte su tutta la pagina e non solo dentro alla carta: sulla home sono due, la pastiglia
    // sotto l'anello (che porta il foglio) e la riga in «Oggi», fuori da lei. Una carta sola per
    // pagina, quindi nessuna porta apre il foglio sbagliato. Sono collegamenti veri a
    // /check-up?compila=true, per chi non ha lo script - le due della home e «Inizia il check-up»
    // su /check-up: qui il collegamento si ferma e il foglio si apre sul posto.
    document.querySelectorAll('[data-checkin-open]').forEach(function (door) {
      door.addEventListener('click', function (event) {
        event.preventDefault();
        openDialog(dialog);
      });
    });
    card.querySelectorAll('[data-checkin-close]').forEach(function (button) {
      button.addEventListener('click', function () { closeDialog(dialog); });
    });
    form.addEventListener('change', function (event) {
      if (event.target && event.target.matches('input[type="radio"]')) {
        var face = event.target.nextElementSibling;
        if (face) { face.classList.remove('is-touched'); void face.offsetWidth; face.classList.add('is-touched'); }
      }
      syncDomsAreas();
      syncCompletion();
    });
    /* Una volta sola. Tre tocchi sul salva a 150 ms erano tre POST (taglio 7, D9 a): ognuno con le
       considerazioni pagava una lettura, e consumava uno dei dodici salvataggi dell'ora. Il segno sul
       modulo ferma gli invii dopo il primo, senza spegnere il bottone prima che il modulo parta (la
       regola del salva). E «Indietro» lo toglie: una pagina tornata dalla cache ha ancora il segno, e il
       salva resterebbe fermo su «Salvataggio…» per sempre (critica della pagina, E9). */
    var label = submit ? submit.querySelector('[data-checkin-save-label]') : null;
    var restingLabel = label ? label.textContent : '';
    form.addEventListener('submit', function (event) {
      if (form.dataset.sent === '1') { event.preventDefault(); return; }
      syncCompletion();
      if (!submit || submit.disabled) { event.preventDefault(); return; }
      form.dataset.sent = '1';
      submit.classList.add('is-saving');
      submit.setAttribute('aria-busy', 'true');
      if (label && submit.dataset.savingLabel) label.textContent = submit.dataset.savingLabel;
    });
    window.addEventListener('pageshow', function (event) {
      if (!event.persisted) return;
      delete form.dataset.sent;
      if (!submit) return;
      submit.classList.remove('is-saving');
      submit.removeAttribute('aria-busy');
      if (label) label.textContent = restingLabel;
    });
    // L'avanzamento e' dello script: il server lo manda nascosto, perche' senza script restava «0/5».
    if (progress) progress.hidden = false;
    syncDomsAreas();
    syncCompletion();
    if (dialog.dataset.openOnError === 'true') openDialog(dialog);
  }
  /* «Come stai oggi?» (03/11): la casella si svuota solo di quello che e' partito, e solo quando il giro e' arrivato nella
     chat. Un rifiuto arriva nel posto della frase (HX-Retarget) e la casella resta com'era; quello scritto nell'attesa
     non si tocca (src/main/resources/static/CLAUDE.md, «Una pulizia dopo una richiesta tocca solo quello che la richiesta ha portato via»).
     Ascolti sul documento, una volta sola: il foglio della home arriva anche senza ricaricare. */
  var sentWords = null;
  document.addEventListener('htmx:beforeRequest', function (event) {
    var form = event.target;
    if (!form || !form.matches || !form.matches('[data-checkin-say]')) return;
    var box = form.querySelector('textarea');
    sentWords = box ? box.value : null;
  });
  document.addEventListener('htmx:afterSwap', function (event) {
    var target = event.detail && event.detail.target;
    if (!target || target.id !== 'checkin-say-thread' || sentWords === null) return;
    // La frase di un rifiuto di prima non vale piu'.
    var error = document.getElementById('checkin-say-error');
    if (error) error.textContent = '';
    var box = document.querySelector('.checkin-say-form textarea');
    if (box && box.value.indexOf(sentWords) === 0) {
      box.value = box.value.slice(sentWords.length).replace(/^\s+/, '');
      if (window.myonoAdattaCasella) window.myonoAdattaCasella(box);
    }
    sentWords = null;
  });
  // Un rifiuto: niente si toglie.
  document.addEventListener('htmx:afterSwap', function (event) {
    var target = event.detail && event.detail.target;
    if (target && target.id === 'checkin-say-error') sentWords = null;
  });

  function initialiseTrendSeries(series) {
    var output = series.querySelector('[data-checkin-trend-output]');
    if (!output) return;
    var outputDate = output.querySelector('[data-checkin-trend-output-date]');
    var outputValue = output.querySelector('[data-checkin-trend-output-value]');
    var outputDetail = output.querySelector('[data-checkin-trend-output-detail]');
    var points = Array.prototype.slice.call(
      series.querySelectorAll('[data-checkin-trend-point]')
    );

    function select(point) {
      var index = point.getAttribute('data-point-index');
      var copy = series.querySelector(
        '[data-checkin-trend-copy][data-point-index="' + index + '"]'
      );
      if (!copy) return;
      var copyDate = copy.querySelector('[data-copy-date]');
      var copyValue = copy.querySelector('[data-copy-value]');
      var copyDetail = copy.querySelector('[data-copy-detail]');

      points.forEach(function (candidate) {
        var selected = candidate === point;
        candidate.classList.toggle('is-selected', selected);
        candidate.setAttribute('aria-pressed', String(selected));
      });
      if (outputDate && copyDate) outputDate.textContent = copyDate.textContent;
      if (outputValue && copyValue) outputValue.textContent = copyValue.textContent;
      if (outputDetail) {
        var detail = copyDetail ? copyDetail.textContent.trim() : '';
        outputDetail.textContent = detail;
        outputDetail.hidden = detail.length === 0;
      }
    }

    points.forEach(function (point) {
      point.addEventListener('click', function () { select(point); });
      point.addEventListener('keydown', function (event) {
        if (event.key === 'Enter' || event.key === ' ') {
          event.preventDefault();
          select(point);
        }
      });
    });
  }

  function start() {
    document.querySelectorAll('[data-checkin-card]').forEach(initialise);
    document.querySelectorAll('[data-checkin-trend-series]').forEach(initialiseTrendSeries);
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start); else start();
  // Anche sulla Home arrivata senza ricaricare (app.js, myonoPagina): le carte del check-up sono nel contenuto nuovo.
  if (window.myonoPagina) window.myonoPagina.quando(start);
})();
