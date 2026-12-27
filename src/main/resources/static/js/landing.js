/* The landing: the card of the opening answers the two questions under it, by itself until somebody touches it, the pieces of the app
   come in from the right in front of their athletes, and on a phone the button to sign up stays at hand between one invitation and the next.

   What the card answers is counted by the server with the rules of the app (LandingTryout) and waits in the page: here it only
   travels from one answer to the other. Without this file the page is whole, and the card stands on its first answer. Whoever
   asked for less movement gets the answers at once, only when they touch, and nothing else moves. */
(function () {
  'use strict';

  var calm = window.matchMedia('(prefers-reduced-motion: reduce)');
  document.documentElement.classList.add('lp-js');
  var box = document.querySelector('.lp-try');
  if (box) { letItAnswer(box); }
  if (!calm.matches) { bringThemIn(); }
  keepTheDoorAtHand();

  function letItAnswer(box) {
    var TRAVEL = 900, SWAP = 140;   // ms: the ring to its number, the words that leave before the new ones
    var answers = [].map.call(box.querySelectorAll('.lp-try__answers li'), function (line) { return line.dataset; });
    var first = answers[0];
    var dial = box.querySelector('.vetro-dial');
    var arc = dial.querySelector('.vetro-dial-arc');
    var knob = dial.querySelector('.vetro-dial-knob');
    var number = dial.querySelector('.vetro-dial-score b');
    var ticks = [].slice.call(dial.querySelectorAll('.vetro-dial-ticks line'));
    var colours = ticks.map(function (tick) { return tick.getAttribute('class'); });
    var whole = parseFloat(arc.getAttribute('stroke-dasharray'));
    var state = box.querySelector('.gauge-state');
    var today = box.querySelector('.vetro-today');
    var says = box.querySelector('.lp-try__says');
    var chosen = { night: first.night, calves: first.calves };
    var shown = +first.score, from = shown, to = shown, startedAt = 0, moving = false;

    function paint(value) {
      shown = value;
      arc.style.strokeDashoffset = whole * (1 - value / 100);
      knob.setAttribute('transform', 'rotate(' + value * 3.6 + ' 80 80)');
      number.textContent = Math.round(value);
      ticks.forEach(function (tick, at) {
        tick.setAttribute('class', at * 100 < value * ticks.length ? colours[at] : 'is-off');
      });
    }

    function travel(score) {
      if (calm.matches) { paint(score); return; }
      from = shown;
      to = score;
      startedAt = 0;
      if (!moving) { moving = true; requestAnimationFrame(step); }
    }

    function step(now) {
      startedAt = startedAt || now;
      var k = Math.min(1, (now - startedAt) / TRAVEL);
      paint(from + (to - from) * (1 - Math.pow(1 - k, 3)));
      if (k < 1) { requestAnimationFrame(step); return; }
      moving = false;
      dial.classList.remove('is-landed');
      void dial.offsetWidth;   // the ring of light starts again even when it has just run
      dial.classList.add('is-landed');
    }

    /* The words change only when they say something else: out, then the new ones in. */
    function swap(place, words, write) {
      if (place.dataset.said === words) { return; }
      place.dataset.said = words;
      if (calm.matches) { write(); return; }
      place.classList.add('is-swapping');
      setTimeout(function () { write(); place.classList.remove('is-swapping'); }, SWAP);
    }

    function answer() {
      var now = answers.find(function (one) { return one.night === chosen.night && one.calves === chosen.calves; });
      state.className = 'gauge-state is-' + now.band;
      state.querySelector('b').textContent = now.state;
      box.classList.toggle('is-hurt', now.calves !== first.calves);
      travel(+now.score);
      swap(today, now.session, function () {
        today.querySelector('b').textContent = now.session;
        today.querySelector('small').textContent = now.minutes;
        today.classList.toggle('is-resting', now.rest === 'true');
      });
      swap(says, now.says, function () { says.querySelector('span').textContent = now.says; });
    }

    function choose(button) {
      chosen.night = button.dataset.night || chosen.night;
      chosen.calves = button.dataset.calves || chosen.calves;
      [].forEach.call(button.parentElement.children, function (one) { one.setAttribute('aria-pressed', one === button); });
      answer();
    }

    today.dataset.said = first.session;
    says.dataset.said = first.says;
    var stopPlaying = calm.matches || !window.IntersectionObserver ? function () {} : playAlone();
    box.addEventListener('click', function (event) {
      var button = event.target.closest('button');
      if (!button) { return; }
      stopPlaying();
      choose(button);
    });

    /* Whoever does not touch sees it too (Luca, 27/12): the calves first, because they change the session and light up the
       silhouette, then the night, one choice at a time and with the mark of a finger on it. Only while the card is on the screen,
       and in silence for who listens to the page. The first touch stops it for good: from there on the card is theirs. */
    function playAlone() {
      var STEP = 3200;   // ms: the ring arrives, and there is the time to read what Myono says
      var turns = [], at = 0, timer = 0, inSight = false;
      [].slice.call(box.querySelectorAll('.lp-try__row > div')).reverse().forEach(function (row) {
        turns.push(row.children[1], row.children[2], row.children[0]);
      });

      function wait() {
        clearTimeout(timer);
        if (inSight && !document.hidden) { timer = setTimeout(turn, STEP); }
      }
      function turn() {
        var button = turns[at];
        at = (at + 1) % turns.length;
        says.setAttribute('aria-live', 'off');
        button.classList.add('is-tapped');
        choose(button);
        wait();
      }

      var watch = new IntersectionObserver(function (seen) {
        inSight = seen[seen.length - 1].intersectionRatio >= .5;
        wait();
      }, { threshold: .5 });
      watch.observe(dial);
      document.addEventListener('visibilitychange', wait);
      // The beat of the button (app.css) ends first: the class leaves with the mark.
      box.addEventListener('animationend', function (event) {
        if (event.animationName === 'lp-tap') { event.target.classList.remove('is-tapped'); }
      });
      return function () {
        inSight = false;
        watch.disconnect();
        clearTimeout(timer);
        says.removeAttribute('aria-live');
      };
    }

    // The ring fills up from zero only where nobody has seen it yet: on a slow line it is already full, and would jump back.
    if (!calm.matches && !performance.getEntriesByType('paint').length) {
      paint(0);
      travel(+first.score);
    }
  }

  /* From the right, each as it is scrolled to: the road is the one of the stylesheet, which does the same where this file is
     not there. Only transforms and opacity move, and a value is written again only when it has changed. */
  function bringThemIn() {
    var pieces = [].slice.call(document.querySelectorAll('.lp-scene__app, .lp-sports, .lp-steps, .lp-limits, .lp-cards'));
    var road = parseFloat(getComputedStyle(document.body).getPropertyValue('--lp-arrivo')) || 0;
    var width = 0, height = 0, tops = [], written = [], queued = false;

    function measure() {
      width = window.innerWidth;
      height = window.innerHeight;
      tops = pieces.map(function (piece) { return piece.getBoundingClientRect().top + window.scrollY; });
      ask();
    }
    function ask() { if (!queued) { queued = true; requestAnimationFrame(place); } }
    function place() {
      queued = false;
      pieces.forEach(function (piece, at) {
        var k = Math.min(1, Math.max(0, (height - (tops[at] - window.scrollY)) / (.34 * height)));
        var left = Math.pow(1 - k, 3).toFixed(3);
        if (written[at] === left) { return; }
        written[at] = left;
        piece.style.opacity = k < 1 ? 1 - left : '';
        piece.style.transform = k < 1 ? 'translate3d(' + (road * left).toFixed(1) + 'px,0,0)' : '';
      });
    }

    window.addEventListener('scroll', ask, { passive: true });
    // On the iPhone the height changes a little when the bar of the browser comes and goes: that is not a new page.
    window.addEventListener('resize', function () {
      if (window.innerWidth !== width || Math.abs(window.innerHeight - height) > 150) { measure(); }
    });
    window.addEventListener('load', measure);
    if (document.fonts && document.fonts.ready) { document.fonts.ready.then(measure); }
    measure();
  }

  /* The button at the foot of a phone: there only where no other way to sign up, or to install, is on the screen. */
  function keepTheDoorAtHand() {
    var door = document.querySelector('.lp-bar');
    if (!door || !window.IntersectionObserver) { return; }
    var onScreen = new Set();
    var watch = new IntersectionObserver(function (seen) {
      seen.forEach(function (one) { onScreen[one.isIntersecting ? 'add' : 'delete'](one.target); });
      door.classList.toggle('is-here', !onScreen.size);
    });
    [].forEach.call(document.querySelectorAll('.lp-try, main .btn, .lp-install, .lp-footer'), function (one) { watch.observe(one); });
  }
})();
