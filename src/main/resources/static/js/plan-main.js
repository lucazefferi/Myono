/*
 * The pages of «Nuovo piano» with a number or a sentence to touch (01/01). «Qual è lo sport principale?»: − and +, and the week
 * of the sport chosen, which the server wrote on its tile (data-weeks). «Da quanto ti alleni?»: − and + for the kilometres. «Che
 * risultato vuoi?»: a chip writes its sentence in the box. Without it the number is typed.
 */
(function () {
  "use strict";

  document.querySelectorAll('[data-np-dial]').forEach(function (dial) {
    var number = dial.querySelector('input');
    function within(value) {
      return Math.max(Number(number.min), Math.min(Number(number.max), value));
    }
    dial.addEventListener('click', function (event) {
      var step = event.target.closest('[data-step]');
      if (!step) return;
      number.value = within((Number(number.value) || Number(number.min)) + Number(step.getAttribute('data-step')));
      number.dispatchEvent(new Event('change', { bubbles: true }));
    });
    number.addEventListener('blur', function () {
      number.value = within(Number(number.value) || Number(number.min));
      number.dispatchEvent(new Event('change', { bubbles: true }));
    });
  });

  var main = document.getElementById('plan-main');
  if (main) {
    var draw = function () {
      var chosen = main.querySelector('input[name="principale"]:checked');
      var number = main.querySelector('input[name="sedute"]');
      if (!chosen) return;
      var week = chosen.getAttribute('data-weeks').split(';').map(function (one) { return one.split('='); })
        .filter(function (one) { return one[0] === number.value; })[0];
      var days = [];
      var times = {};
      (week ? week[1].split(',') : []).forEach(function (part) {
        var pair = part.split(':');
        times[pair[0]] = Number(pair[1]);
        var said = main.querySelector('.np-sum > [data-sport="' + pair[0] + '"]');
        if (said) said.parentNode.appendChild(said);
        for (var i = 0; i < times[pair[0]]; i++) days.push(pair[0]);
      });
      main.querySelectorAll('.np-sum > [data-sport]').forEach(function (one) {
        var many = times[one.getAttribute('data-sport')];
        one.hidden = !many;
        one.querySelector('b').textContent = many || '';
      });
      main.querySelectorAll('.np-week > li').forEach(function (day, at) {
        var sport = days[at];
        var said = sport && main.querySelector('.np-sum > [data-sport="' + sport + '"]');
        day.replaceChildren();
        if (!said) {
          day.removeAttribute('data-tint');
          return;
        }
        day.setAttribute('data-tint', said.getAttribute('data-tint'));
        day.appendChild(said.firstElementChild.cloneNode(true));
      });
    };
    main.addEventListener('change', draw);
    main.addEventListener('input', draw);
    // The answers kept from before come back after this script (steps.js), and the page can return from the browser's cache.
    window.addEventListener('pageshow', draw);
    document.addEventListener('DOMContentLoaded', draw);
    draw();
  }

  document.addEventListener('click', function (event) {
    var chip = event.target.closest('#plan-words [data-say]');
    if (!chip) return;
    var box = document.querySelector('#plan-words textarea');
    var words = chip.getAttribute('data-say');
    if (box.value.indexOf(words) < 0) {
      box.value = (box.value.trim() ? box.value.trim().replace(/[.,]$/, '') + ', ' : '') + words;
      box.dispatchEvent(new Event('input', { bubbles: true }));
    }
  });
})();
