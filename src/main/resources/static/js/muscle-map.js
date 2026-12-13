/*
 * The large muscle map (13/12, Luca): a tap on a muscle outlines it, on both figures, and writes its name, share and kg under
 * the figure, from what the server put on its path (data-name, data-percent, data-kg). Not a word of its own. One listener
 * on the document, set once, also when the card comes back with HTMX.
 */
(function () {
  'use strict';
  if (window.myonoMuscleMap) {
    return;
  }
  window.myonoMuscleMap = true;

  document.addEventListener('click', function (event) {
    var muscle = event.target.closest && event.target.closest('.muscle-sheet [data-muscle]');
    if (!muscle) {
      return;
    }
    var sheet = muscle.closest('.muscle-sheet');
    var name = muscle.getAttribute('data-muscle');
    sheet.querySelectorAll('[data-mark]').forEach(function (mark) {
      mark.classList.toggle('is-on', mark.getAttribute('data-mark') === name);
    });
    sheet.querySelector('[data-pick-dot]').setAttribute('fill', muscle.getAttribute('fill'));
    sheet.querySelector('[data-pick-name]').textContent = muscle.getAttribute('data-name');
    sheet.querySelector('[data-pick-percent]').textContent = muscle.getAttribute('data-percent');
    sheet.querySelector('[data-pick-kg]').textContent = muscle.getAttribute('data-kg');
  });
})();
