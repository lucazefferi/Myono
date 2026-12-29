/*
 * «Obiettivi» (16/12), and «Cosa ti piace fare?» of the setup, which has the same tiles (28/12): a part opens when its tile is
 * ticked («Allenarmi», «Gestire il peso»), the name of «Altro» and the row of how long show only for the disciplines ticked.
 * Without the script everything shows, and the server keeps what the tiles say (GoalsForm.dropTheSwitchedOff).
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
  }

  var form = document.getElementById('goals-form');
  if (!form) {
    return;
  }
  paint(form);
  form.addEventListener('change', function () { paint(form); });
}());
