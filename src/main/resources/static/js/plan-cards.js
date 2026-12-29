/*
 * «Quale scheda, che giorno?» (29/12): one sheet with the athlete's cards for all the days. The row tapped is the one the choice
 * goes to: its field takes the card, «MONDAY:id», and its picture and words are the ones of the choice. Without script every day
 * keeps what the server wrote in it.
 */
(function () {
  "use strict";

  var form = document.getElementById('plan-cards');
  var sheet = document.getElementById('quale-scheda');
  if (!form || !sheet) return;
  var row = null;

  function field(one) { return one.querySelector('input[name="giorno"]'); }

  function cardOf(one) { return field(one).value.split(':')[1] || ''; }

  /** The row as its field says. A card that is on the page no more leaves the day to Myono. */
  function paint(one) {
    var chosen = Array.prototype.filter.call(sheet.querySelectorAll('[data-card]'), function (each) {
      return each.getAttribute('data-card') === cardOf(one);
    })[0];
    if (!chosen && cardOf(one)) {
      field(one).value = field(one).value.split(':')[0] + ':';
      return paint(one);
    }
    one.classList.toggle('is-myono', cardOf(one) === '');
    ['.card-day-pic', '.card-day-what', '.card-day-much'].forEach(function (part) {
      one.querySelector(part).replaceChildren.apply(one.querySelector(part),
        Array.prototype.map.call(chosen.querySelector(part).childNodes, function (node) { return node.cloneNode(true); }));
    });
  }

  function paintAll() { form.querySelectorAll('.card-day').forEach(paint); }

  form.addEventListener('click', function (event) {
    var tapped = event.target.closest('.card-day');
    if (!tapped) return;
    row = tapped;
    sheet.querySelector('[data-card-day]').textContent = row.querySelector('.card-day-when').textContent;
    sheet.querySelectorAll('[data-card]').forEach(function (each) {
      each.setAttribute('aria-pressed', String(each.getAttribute('data-card') === cardOf(row)));
    });
  });

  sheet.addEventListener('click', function (event) {
    var choice = event.target.closest('[data-card]');
    if (!choice || !row) return;
    field(row).value = field(row).value.split(':')[0] + ':' + choice.getAttribute('data-card');
    field(row).dispatchEvent(new Event('change', { bubbles: true }));
  });

  // Also when the answers kept from before are written back (steps.js), or the page returns from the browser's cache.
  form.addEventListener('change', paintAll);
  window.addEventListener('pageshow', paintAll);
})();
