/* ---------------------------------------------------------------------------
 * «Imposta i miei obiettivi» moves while it is typed (01/01, the mock Davide approved).
 *
 * Four numbers, each typed or moved with − and +. AN EMPTY BOX STILL MEANS «WORK IT OUT»: what stands in it is the placeholder,
 * and this script keeps it at the figure the server will use, with the dial, the shares and the sentence under them. The rule is
 * NutritionTargets.forAthlete, written here a second time so that a tap answers at once and without a network;
 * mobile/tests/fixtures/macro-goals.json is read by both tests, and keeps the two in step.
 * ------------------------------------------------------------------------- */
(function () {
  'use strict';

  /** NutritionTargets.KCAL_APART: closer than this the macros and the calories agree. */
  var APART = 100;
  /** The ticks of the dial and of a small instrument, and the dashes of one: MacroSplit.TICKS and RingTicks. */
  var DIAL = 72, SMALL = 36, TICK = '1.8 3 ';

  /** The figures in force for what is typed. `own` and `est` hold kcal, protein, carbs, fat; est also floorCarbs, floorFat. */
  function goals(own, est) {
    var protein = own.protein !== null ? own.protein : est.protein;
    var carbs = own.carbs, fat = own.fat;
    if (own.kcal !== null && est.kcal !== null && (carbs === null || fat === null)) {
      var left = own.kcal - protein * 4 - (carbs || 0) * 4 - (fat || 0) * 9;
      var both = est.carbs * 4 + est.fat * 9;
      var share = carbs !== null ? 0 : fat !== null ? 1 : both <= 0 ? 0.5 : est.carbs * 4 / both;
      if (carbs === null) carbs = Math.max(est.floorCarbs, Math.round(left * share / 4));
      if (fat === null) fat = Math.max(est.floorFat, Math.round(left * (1 - share) / 9));
    } else {
      if (carbs === null) carbs = est.carbs;
      if (fat === null) fat = est.fat;
    }
    var macros = protein === null || carbs === null || fat === null ? null : protein * 4 + carbs * 4 + fat * 9;
    return { protein: protein, carbs: carbs, fat: fat, macros: macros,
      kcal: own.kcal !== null ? own.kcal : macros !== null && anyTyped(own) ? macros : est.kcal !== null ? est.kcal : macros };
  }

  function anyTyped(own) {
    return own.protein !== null || own.carbs !== null || own.fat !== null;
  }

  /** The next round figure that way: from 112 by five, 115 or 110, and never past the ends of the box. */
  function stepped(value, by, min, max) {
    var size = Math.abs(by);
    var next = (by > 0 ? Math.floor(value / size) + 1 : Math.ceil(value / size) - 1) * size;
    return Math.max(min, Math.min(max, next));
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = { goals: goals, stepped: stepped, APART: APART };
    return;
  }

  var MACROS = ['protein', 'carbs', 'fat'];

  function number(text) {
    var value = parseInt(text, 10);
    return isNaN(value) ? null : value;
  }

  function box(form, name) {
    return form.querySelector('[data-goal="' + name + '"]');
  }

  function paint(form) {
    var own = {}, est = {};
    ['kcal'].concat(MACROS).forEach(function (name) {
      own[name] = number(box(form, name).value);
      est[name] = number(form.getAttribute('data-' + name));
    });
    est.floorCarbs = number(form.getAttribute('data-floor-carbs')) || 0;
    est.floorFat = number(form.getAttribute('data-floor-fat')) || 0;
    var now = goals(own, est);
    ['kcal'].concat(MACROS).forEach(function (name) {
      box(form, name).placeholder = now[name] === null ? '' : now[name];
    });

    var whole = MACROS.reduce(function (sum, name) { return sum + worth(now, name); }, 0);
    var before = 0;
    MACROS.forEach(function (name) {
      var kcal = worth(now, name);
      var from = mark(before, whole, DIAL), ticks = mark(before + kcal, whole, DIAL) - from;
      before += kcal;
      form.querySelector('[data-arc="' + name + '"]').setAttribute('stroke-dasharray',
        '0 ' + (from * 4.8).toFixed(1) + ' ' + TICK.repeat(Math.max(0, ticks)) + '0 400');
      var lit = kcal <= 0 ? 0 : Math.max(1, Math.round(kcal / whole * SMALL));
      form.querySelector('[data-lit="' + name + '"]').setAttribute('stroke-dasharray', TICK.repeat(lit) + '0 200');
      var share = form.querySelector('[data-share="' + name + '"]');
      share.textContent = share.getAttribute('data-says').replace('#', whole ? Math.round(kcal * 100 / whole) : 0);
    });

    var says = form.querySelector('[data-goal-says]');
    var apart = now.macros !== null && now.kcal !== null && Math.abs(now.kcal - now.macros) > APART;
    says.hidden = now.macros === null;
    says.classList.toggle('is-apart', apart);
    var words = says.getAttribute(apart ? 'data-apart' : 'data-adds').replace('#', now.macros);
    if (says.textContent !== words) says.textContent = words;
  }

  function worth(now, name) {
    return Math.max(0, now[name] || 0) * (name === 'fat' ? 9 : 4);
  }

  function mark(kcal, whole, ticks) {
    return whole ? Math.round(kcal * ticks / whole) : 0;
  }

  document.addEventListener('input', function (event) {
    var form = event.target.matches && event.target.matches('[data-goal]') && event.target.closest('[data-macro-goals]');
    if (form) paint(form);
  });

  document.addEventListener('click', function (event) {
    var button = event.target.closest && event.target.closest('[data-goal-step]');
    var form = button && button.closest('[data-macro-goals]');
    if (!form) return;
    var input = document.getElementById(button.getAttribute('data-goal-for'));
    var from = number(input.value);
    if (from === null) from = number(input.placeholder) || 0;
    input.value = stepped(from, parseInt(button.getAttribute('data-goal-step'), 10), Number(input.min), Number(input.max));
    paint(form);
  });

  // A refused form comes back with what was typed, and the server drew the dial of what is in force.
  function paintAll() {
    document.querySelectorAll('[data-macro-goals]').forEach(paint);
  }
  paintAll();
  document.body.addEventListener('htmx:afterSettle', paintAll);
})();
