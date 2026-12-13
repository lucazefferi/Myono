/*
 * The bubble of a day in the plan's proposal (12/12, Luca: «Toccando icone appare fumetto che dice cosa è previsto quel
 * giorno»). The server writes one hidden bubble per day with the plan's sessions, under each month; a tap (or Enter) on a
 * day shows its bubble and marks the day, a second tap or a tap elsewhere closes it. One bubble on screen at a time.
 *
 * The months and the weeks are two carousels (carousel.js): a bubble belongs to its month, and closes when the month changes.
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

  document.addEventListener('carousel-change', close);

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
