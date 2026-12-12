/*
 * The bubble of a day in the plan's proposal (12/12, Luca: «Toccando icone appare fumetto che dice cosa è previsto quel
 * giorno»). The server writes one hidden bubble per day with the plan's sessions, under each month; a tap (or Enter) on a
 * day shows its bubble and marks the day, a second tap or a tap elsewhere closes it. One bubble on screen at a time.
 *
 * And the two carousels (12/12, Luca: «un solo blocco per ognuno, scorribile come carosello»): the months and the weeks are a
 * track that snaps a slide at a time. The script only keeps the head, the arrows and the dots on the slide in view, from the
 * words each slide carries (data-title, data-count); the swipe is the browser's own.
 */
(function () {
  'use strict';

  function close() {
    document.querySelectorAll('.plan-day-tip.is-open').forEach(function (tip) {
      tip.classList.remove('is-open');
      tip.hidden = true;
    });
    document.querySelectorAll('[data-proposal-day].is-asked').forEach(function (cell) {
      cell.classList.remove('is-asked');
      cell.setAttribute('aria-expanded', 'false');
    });
  }

  function open(cell) {
    var month = cell.closest('.agenda-month');
    var tip = month && month.querySelector('[data-tip-day="' + cell.getAttribute('data-proposal-day') + '"]');
    if (!tip) {
      return;
    }
    var wasOpen = cell.classList.contains('is-asked');
    close();
    if (wasOpen) {
      return;
    }
    cell.classList.add('is-asked');
    cell.setAttribute('aria-expanded', 'true');
    tip.hidden = false;
    tip.classList.add('is-open');
    // Under the grid, as wide as the card: the bottom of the month may be off screen on a small phone.
    var box = tip.getBoundingClientRect();
    if (box.bottom > window.innerHeight) {
      tip.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
    }
  }

  function carousel(box) {
    var track = box.querySelector('[data-carousel-track]');
    var slides = Array.prototype.slice.call(track.children);
    var dots = box.querySelectorAll('.plan-carousel-dots > span');
    var title = box.querySelector('[data-carousel-title]');
    var count = box.querySelector('[data-carousel-count]');
    var prev = box.querySelector('[data-carousel-prev]');
    var next = box.querySelector('[data-carousel-next]');
    var shown = 0;

    function at() {
      return Math.max(0, Math.min(slides.length - 1, Math.round(track.scrollLeft / Math.max(1, track.clientWidth))));
    }

    function paint() {
      var i = at();
      if (i !== shown) {
        close();
      }
      shown = i;
      title.textContent = slides[i].getAttribute('data-title');
      count.textContent = slides[i].getAttribute('data-count');
      prev.classList.toggle('is-off', i === 0);
      next.classList.toggle('is-off', i === slides.length - 1);
      Array.prototype.forEach.call(dots, function (dot, k) {
        dot.classList.toggle('is-on', k === i);
      });
    }

    function go(step) {
      var i = Math.max(0, Math.min(slides.length - 1, at() + step));
      track.scrollTo({ left: i * track.clientWidth, behavior: 'smooth' });
    }

    track.addEventListener('scroll', paint, { passive: true });
    prev.addEventListener('click', function () { go(-1); });
    next.addEventListener('click', function () { go(1); });
    paint();
  }

  document.querySelectorAll('[data-carousel]').forEach(carousel);

  document.addEventListener('click', function (event) {
    var cell = event.target.closest('[data-proposal-day]');
    if (cell) {
      open(cell);
    } else if (!event.target.closest('.plan-day-tip')) {
      close();
    }
  });

  document.addEventListener('keydown', function (event) {
    var cell = event.target.closest && event.target.closest('[data-proposal-day]');
    if (cell && (event.key === 'Enter' || event.key === ' ')) {
      event.preventDefault();
      open(cell);
    } else if (event.key === 'Escape') {
      close();
    }
  });
})();
