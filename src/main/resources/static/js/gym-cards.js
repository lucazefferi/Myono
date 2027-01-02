/*
 * «Le tue schede» (01/01, fragments/gym-cards): the swipe is the browser's own, this keeps the counter on the card in view and
 * opens the carousel on a card: a tap on a card of the shelf, or on its day of the week (data-pp-card), opens the sheet there. Set
 * up once, also when HTMX brings it.
 */
(function () {
  "use strict";

  function setUp(box) {
    if (box.hasAttribute('data-gc-ready')) return;
    box.setAttribute('data-gc-ready', '');
    var track = box.querySelector('[data-gc-track]');
    var cards = Array.prototype.slice.call(track.children);
    var dots = box.querySelectorAll('.gc-dots > i');
    var now = box.querySelector('[data-gc-now]');

    function inView() {
      var middle = track.scrollLeft + track.clientWidth / 2;
      var nearest = 0;
      cards.forEach(function (card, i) {
        var best = cards[nearest];
        if (Math.abs(card.offsetLeft + card.offsetWidth / 2 - middle) < Math.abs(best.offsetLeft + best.offsetWidth / 2 - middle)) nearest = i;
      });
      return nearest;
    }

    function paint() {
      var at = inView();
      cards.forEach(function (card, i) { card.classList.toggle('is-off', i !== at); });
      dots.forEach(function (dot, i) { dot.classList.toggle('is-on', i === at); });
      if (now) now.textContent = at + 1;
    }

    function show(at) {
      var card = cards[at];
      if (card) track.scrollLeft = card.offsetLeft - (track.clientWidth - card.offsetWidth) / 2;
      paint();
    }

    track.addEventListener('scroll', paint, { passive: true });
    box.addEventListener('gym-cards-show', function (event) { show(event.detail); });
    show(Number(box.getAttribute('data-gc-at')) || 0);
  }

  function scan(root) {
    (root && root.querySelectorAll ? root : document).querySelectorAll('[data-gym-cards]').forEach(setUp);
  }

  scan(document);
  // HTMX runs the script again with every proposal it brings: the listeners of the page are one.
  if (window.myonoGymCards) return;
  window.myonoGymCards = true;
  document.addEventListener('click', function (event) {
    var card = event.target.closest('[data-pp-card]');
    var sheet = card && document.getElementById('pp-schede');
    // A tap the page has already answered: the week at the edge of «Il tuo piano».
    if (!sheet || sheet.open || event.defaultPrevented) return;
    var at = Number(card.getAttribute('data-pp-card'));
    var when = sheet.querySelector('[data-gc-card="' + at + '"] [data-gc-day]');
    if (when) when.textContent = card.getAttribute('data-day');
    sheet.showModal();
    sheet.querySelector('[data-gym-cards]').dispatchEvent(new CustomEvent('gym-cards-show', { detail: at }));
  });
  document.addEventListener('htmx:load', function (event) { scan(event.target); });
})();
