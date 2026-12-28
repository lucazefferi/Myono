/*
 * «Obiettivi» (16/12), and the setup's two questions that ask the same things (28/12): a part opens when its tile is ticked
 * («Allenarmi», «Gestire il peso»), the name of «Altro» and the row of how long show only for the disciplines ticked, and in
 * the setup the target weight shows only for a goal that has one. Without the script everything shows, and the server keeps
 * what the tiles say (GoalsForm.dropTheSwitchedOff, wantsWeightTarget).
 */
(function () {
  'use strict';

  function paint(form) {
    form.querySelectorAll('[data-goals-part]').forEach(function (part) {
      var box = form.querySelector('[data-goals-switch="' + part.dataset.goalsPart + '"]');
      part.hidden = !!box && !box.checked;
    });
    form.querySelectorAll('[data-goals-for]').forEach(function (row) {
      var box = form.querySelector('[data-goals-sport="' + row.dataset.goalsFor + '"]');
      row.hidden = !!box && !box.checked;
    });
    var years = form.querySelector('[data-goals-years]');
    if (years) {
      years.hidden = !years.querySelector('[data-goals-for]:not([hidden])');
    }
    var target = form.querySelector('[data-goals-target]');
    if (target) {
      // The rule of GoalsForm.wantsWeightTarget: a goal that carries a number, and never beside «maintain».
      target.hidden = !form.querySelector('[data-goal-target="yes"]:checked')
          || !!form.querySelector('[data-goal-target="never"]:checked');
    }
  }

  var form = document.getElementById('goals-form');
  if (!form) {
    return;
  }
  paint(form);
  form.addEventListener('change', function () { paint(form); });
}());
