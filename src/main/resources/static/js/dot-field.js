/*
  The light under the dots (fragments/dot-field.html), in the ring of the condition and in the «+»: one small bitmap,
  drawn thirty times a second and stretched by the browser under a mask of dots that never moves (app.css, «the
  field of dots»). Two waves run on a plane that bends on itself, so the edge between the two colours is a curve that keeps
  changing shape, and the light is gone before the rim. Until 23/12 they were three lights moved by the stylesheet, one of them a
  slanted band: «ha una riga dritta tra i colori, deve essere curvilinea che cambia durante il movimento. Più organica», and
  «ci sono dei tagli netti» (Luca).
*/
(function () {
  'use strict';

  var SIDE = 24;       // the bitmap, in pixels a side: the light is soft, and the browser stretches it
  var EVERY = 33;      // ms between two drawings
  var LONGEST = 100;   // a page that was busy does not make the light jump
  var root = document.documentElement;
  var still = window.matchMedia('(prefers-reduced-motion: reduce)');
  var lights = document.getElementsByClassName('dot-light');
  var known = new WeakMap();
  var PLACE = new Float32Array(SIDE), RIM = new Float32Array(SIDE * SIDE);
  var bendAcross = new Float32Array(SIDE), bendDown = new Float32Array(SIDE);
  var clock = 7, last = 0, drawnAt = -EVERY;

  for (var k = 0; k < SIDE; k++) { PLACE[k] = (k + .5) / SIDE * 2 - 1; }
  for (var at = 0; at < RIM.length; at++) {
    RIM[at] = 1 - ease((Math.hypot(PLACE[at % SIDE], PLACE[Math.floor(at / SIDE)]) - .7) / .3);
  }

  function ease(x) {
    var k = Math.min(1, Math.max(0, x));
    return k * k * (3 - 2 * k);
  }

  var seen = new IntersectionObserver(function (entries) {
    entries.forEach(function (entry) { known.get(entry.target).seen = entry.isIntersecting; });
  });

  /* A colour of the palette, whatever way it is written, as three numbers. */
  function channels(ctx, colour) {
    ctx.fillStyle = colour;
    ctx.fillRect(0, 0, 1, 1);
    return ctx.getImageData(0, 0, 1, 1).data;
  }

  function stateOf(canvas) {
    var state = known.get(canvas);
    if (!state) {
      canvas.width = canvas.height = SIDE;
      var ctx = canvas.getContext('2d', { willReadFrequently: true });
      state = { ctx: ctx, image: ctx.createImageData(SIDE, SIDE), seen: true, accent: null };
      known.set(canvas, state);
      seen.observe(canvas);
    }
    if (state.accent !== root.dataset.accent) {
      var look = getComputedStyle(canvas);
      state.accent = root.dataset.accent;
      state.from = channels(state.ctx, look.color);
      state.to = channels(state.ctx, look.borderTopColor);
    }
    return state;
  }

  function draw(state, t) {
    var data = state.image.data, a = state.from, b = state.to;
    var turn = .9 * Math.sin(t * .13) + .7 * Math.sin(t * .083 + 2);
    var c = Math.cos(turn), s = Math.sin(turn);
    for (var k = 0; k < SIDE; k++) {
      var z = PLACE[k];
      bendAcross[k] = .40 * Math.sin(2.1 * z + t * .61) + .20 * Math.sin(3.9 * z - t * .47 + 1.7);
      bendDown[k] = .40 * Math.sin(2.4 * z - t * .53 + .8) + .20 * Math.sin(3.5 * z + t * .41 + 4.1);
    }
    for (var row = 0, i = 0, p = 0; row < SIDE; row++) {
      for (var col = 0; col < SIDE; col++, i++, p += 4) {
        var u = PLACE[col] + bendAcross[row], v = PLACE[row] + bendDown[col];
        var along = u * c + v * s, across = v * c - u * s;
        var mix = ease(.5 + .75 * Math.sin(2 * along + .8 * Math.sin(1.9 * across + t * .37) + t * .45));
        var glow = .5 + .5 * Math.sin(1.9 * across + 1.1 * Math.sin(1.6 * along - t * .29) - t * .58 + 1);
        var fold = 1 - Math.abs(Math.sin(1.3 * along - 1.2 * across + .9 * Math.sin(1.7 * v + t * .33) + t * .27));
        data[p] = a[0] + (b[0] - a[0]) * mix;
        data[p + 1] = a[1] + (b[1] - a[1]) * mix;
        data[p + 2] = a[2] + (b[2] - a[2]) * mix;
        data[p + 3] = 255 * RIM[i] * Math.min(1, .28 + .52 * glow + .46 * fold * fold);
      }
    }
    state.ctx.putImageData(state.image, 0, 0);
  }

  function step(now) {
    clock += Math.min(now - last, LONGEST) / 1000;
    last = now;
    if (now - drawnAt >= EVERY - 4) {
      drawnAt = now;
      for (var i = 0; i < lights.length; i++) {
        var state = stateOf(lights[i]);
        if (state.seen) { draw(state, clock); }
      }
    }
    if (!still.matches) { requestAnimationFrame(step); }
  }

  if (root.dataset.style === 'galassia') {
    requestAnimationFrame(step);
    // With reduced motion there is no loop, and a page that arrives brings a canvas nobody has drawn.
    document.addEventListener('htmx:afterSettle', function () { if (still.matches) { requestAnimationFrame(step); } });
  }
})();
