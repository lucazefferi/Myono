/*
 * «Il tuo piano» (01/01, training/plan-proposal). The weeks and the months are two tracks that snap, the swipe being the browser's
 * own: this keeps the heading and the bars on the one in view, and a tap on a bar goes to its week. A tap on a day opens what its
 * session is: the gym cards in their carousel, on the card of that day, and every other session in a sheet.
 */
(function () {
  "use strict";

  var page = document.querySelector('[data-plan-page]');
  if (!page) return;

  /** A track of whole screens: says which one is in view, and goes to one. */
  function track(box, paint) {
    var slides = Array.prototype.slice.call(box.children);
    var shown = -1;
    function at() { return Math.max(0, Math.min(slides.length - 1, Math.round(box.scrollLeft / Math.max(1, box.clientWidth)))); }
    function check() {
      if (!box.clientWidth) return;
      var now = at();
      if (now !== shown) { shown = now; paint(slides[now], now, slides.length); }
    }
    box.addEventListener('scroll', check, { passive: true });
    window.addEventListener('resize', check);
    check();
    return {
      check: check,
      at: at,
      go: function (i, still) { box.scrollTo({ left: i * box.clientWidth, behavior: still ? 'auto' : 'smooth' }); }
    };
  }

  var bars = Array.prototype.slice.call(page.querySelectorAll('[data-pp-bar]'));
  var title = page.querySelector('[data-pp-week]');
  var dates = page.querySelector('[data-pp-dates]');
  var light = page.querySelector('[data-pp-light]');
  var weeksBox = page.querySelector('[data-pp-weeks]');
  var weeks = weeksBox && track(weeksBox, function (slide, now) {
    title.textContent = slide.getAttribute('data-title');
    dates.textContent = slide.getAttribute('data-dates');
    light.hidden = !slide.hasAttribute('data-lighter');
    bars.forEach(function (bar, i) {
      if (i === now) bar.setAttribute('aria-current', 'true'); else bar.removeAttribute('aria-current');
    });
  });

  var monthsBox = page.querySelector('[data-pp-months]');
  var previous = page.querySelector('[data-pp-step="-1"]');
  var next = page.querySelector('[data-pp-step="1"]');
  var chosen = page.querySelector('[data-pp-chosen]');

  function choose(cell) {
    if (!cell) return;
    page.querySelectorAll('[data-pp-day][aria-pressed="true"]').forEach(function (one) { one.setAttribute('aria-pressed', 'false'); });
    cell.setAttribute('aria-pressed', 'true');
    chosen.textContent = '';
    page.querySelectorAll('[data-pp-row="' + cell.getAttribute('data-pp-day') + '"]').forEach(function (row) {
      chosen.appendChild(row.cloneNode(true));
    });
  }

  var months = monthsBox && track(monthsBox, function (slide, now, many) {
    page.querySelector('[data-pp-month]').textContent = slide.getAttribute('data-title');
    page.querySelector('[data-pp-month-weeks]').textContent = slide.getAttribute('data-weeks');
    previous.disabled = now === 0;
    next.disabled = now === many - 1;
    choose(slide.querySelector('[data-pp-day]'));
  });

  document.addEventListener('change', function (event) {
    if (event.target.name !== 'vista') return;
    // A track with no width has nothing to say until it is shown.
    if (weeks) weeks.check();
    if (months) months.check();
  });

  function open(dialog) {
    if (dialog && !dialog.open) dialog.showModal();
  }

  page.addEventListener('click', function (event) {
    var bar = event.target.closest('[data-pp-bar]');
    if (bar) { weeks.go(bars.indexOf(bar)); return; }
    var step = event.target.closest('[data-pp-step]');
    if (step) { months.go(months.at() + Number(step.getAttribute('data-pp-step'))); return; }
    var day = event.target.closest('[data-pp-day]');
    if (day) { choose(day); return; }
    var card = event.target.closest('[data-pp-card]');
    if (card) {
      var carousel = document.querySelector('#pp-schede [data-gym-cards]');
      var at = Number(card.getAttribute('data-pp-card'));
      var when = carousel.querySelector('[data-gc-card="' + at + '"] [data-gc-day]');
      if (when) when.textContent = card.getAttribute('data-day');
      open(document.getElementById('pp-schede'));
      carousel.dispatchEvent(new CustomEvent('gym-cards-show', { detail: at }));
      return;
    }
    var row = event.target.closest('[data-pp-open]');
    if (row) {
      var sheet = document.getElementById('pp-seduta');
      var what = sheet.querySelector('[data-pp-what]');
      what.textContent = '';
      what.appendChild(document.getElementById(row.getAttribute('data-pp-open')).content.cloneNode(true));
      sheet.querySelector('h2').textContent = row.getAttribute('data-title');
      sheet.querySelector('[data-pp-when]').textContent = row.getAttribute('data-when');
      open(sheet);
    }
  });
})();
