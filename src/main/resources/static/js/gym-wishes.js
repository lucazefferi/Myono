/*
 * «Come vuoi le schede?» (01/01, fragments/gym-wishes). A tap on the big figure chooses a muscle, or takes it back: when it falls
 * beside one, the nearest is taken, because a biceps is narrower than a finger. The boxes of the form are the answer, and every
 * figure and name is drawn from them. The slider writes the minutes, and «Scegli tu, Myono» empties them.
 */
(function () {
  "use strict";

  /** How far from a muscle a tap still counts, in points of the screen. */
  var REACH = 36;

  function muscleAt(svg, x, y) {
    for (var far = 0; far <= REACH; far += 4) {
      for (var turn = 0; turn < (far ? 16 : 1); turn++) {
        var angle = turn * Math.PI / 8;
        var hit = document.elementFromPoint(x + far * Math.cos(angle), y + far * Math.sin(angle));
        if (hit && svg.contains(hit) && hit.hasAttribute('data-muscle')) return hit.getAttribute('data-muscle');
      }
    }
    return null;
  }

  document.querySelectorAll('[data-gym-wishes]').forEach(function (page) {
    if (page.hasAttribute('data-gw-ready')) return;
    page.setAttribute('data-gw-ready', '');
    var boxes = Array.prototype.slice.call(page.querySelectorAll('input[name="gymMuscles"]'));
    var length = page.querySelector('[data-gw-length]');
    var slider = length.querySelector('input[type="range"]');
    var minutes = length.querySelector('input[name="gymMinutes"]');
    var choose = length.querySelector('.gw-myono');

    function draw() {
      boxes.forEach(function (box) {
        page.querySelectorAll('use[data-muscle="' + box.value + '"]').forEach(function (part) {
          part.classList.toggle('is-on', box.checked);
        });
        page.querySelector('.gw-muscles .gw-names > [data-muscle="' + box.value + '"]').hidden = !box.checked;
      });
      var auto = !minutes.value;
      if (!auto) slider.value = minutes.value;
      choose.setAttribute('aria-pressed', String(auto));
      length.classList.toggle('is-auto', auto);
      length.style.setProperty('--at', (slider.value - slider.min) / (slider.max - slider.min));
      length.querySelectorAll('[data-minutes]').forEach(function (one) {
        var now = one.getAttribute('data-minutes') === slider.value;
        if (one.closest('.gw-ticks')) one.classList.toggle('is-now', now && !auto);
        else one.hidden = !now;
      });
      var split = page.querySelector('input[name="gymSplit"]:checked');
      if (split) {
        page.querySelector('[data-gw-split]').textContent = split.getAttribute('data-name');
        page.querySelector('.gw-star').hidden = split.value !== '';
      }
    }

    page.querySelector('.gw-figures.is-big').addEventListener('click', function (event) {
      var svg = event.target.closest('svg');
      var muscle = svg && muscleAt(svg, event.clientX, event.clientY);
      var box = muscle && boxes.filter(function (one) { return one.value === muscle; })[0];
      if (!box) return;
      box.checked = !box.checked;
      box.dispatchEvent(new Event('change', { bubbles: true }));
    });
    slider.addEventListener('input', function () {
      minutes.value = slider.value;
      draw();
    });
    slider.addEventListener('change', function () { minutes.dispatchEvent(new Event('change', { bubbles: true })); });
    choose.addEventListener('click', function () {
      minutes.value = minutes.value ? '' : slider.value;
      minutes.dispatchEvent(new Event('change', { bubbles: true }));
    });
    page.addEventListener('change', draw);
    // A tap on a split is the answer: the sheet closes by itself.
    page.querySelector('.gw-splits').addEventListener('click', function (event) {
      if (event.target.closest('label') && event.target.matches('input')) {
        var sheet = event.target.closest('dialog');
        window.setTimeout(function () { sheet.querySelector('[data-sheet-close]').click(); }, 120);
      }
    });
    window.addEventListener('pageshow', draw);
    document.addEventListener('DOMContentLoaded', draw);
    draw();
  });
})();
