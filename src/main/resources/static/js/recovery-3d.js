/*
 * The recovery silhouette in 3D (23/12, Luca: «il 2d è di default e voglio sopra un comando 3d per vedere questa e appare 2d
 * per tornare alla versione piatta»). The flat one stays the page's own; this one is asked for, drawn when its file has
 * arrived, and given up without a word where WebGL 2 is missing: the command goes away and the flat one stays.
 *
 * It knows no anatomy and decides nothing. The server says what is loaded, hatched and marked (.recovery-3d, its <i>); the
 * body's file (tools/body-3d.py) says which cells of the model each muscle is and where each place is on the skin. Here is
 * only the drawing: WebGL written by hand, because one mesh and one small texture do not need a library.
 *
 * One listener on the document, so the home that arrives without reloading is covered by itself.
 */
(function () {
  'use strict';

  var PLAIN = 255, HATCH = 170, DOTS = 85;   // what a cell's alpha says to the shader
  var BASE = [123, 125, 134];
  var LENS = 1 / Math.tan(11 * Math.PI / 180);   // a long lens: the body is not bent by the eye being close
  var SPOT = .046;   // a spot, as a share of the body's height: what the flat silhouette draws
  var SWEEP = 1800;   // the radar of a spot, in ms: the flat silhouette's (recovery-radar)
  var REACH = '2.6';   // how far the radar goes, in spots: the square each spot is drawn in
  var bodies = {};   // address -> the promise of its file
  var live = null;   // the one body being drawn; a home that arrives again starts its own

  var BODY_VERTEX = '#version 300 es\n'
    + 'in vec3 a_at; in vec3 a_normal; in float a_shade; in float a_cell;\n'
    + 'uniform vec3 u_low; uniform vec3 u_size; uniform vec2 u_turn; uniform vec4 u_lens; uniform float u_middle;\n'
    + 'out vec3 v_at; out vec3 v_face; out vec3 v_normal; out float v_shade; flat out int v_cell;\n'
    + 'void main() {\n'
    + '  vec3 p = u_low + a_at * u_size;\n'
    + '  vec3 c = p - vec3(0., u_lens.z, u_middle);\n'
    + '  vec3 r = vec3(c.x * u_turn.x + c.z * u_turn.y, c.y, c.z * u_turn.x - c.x * u_turn.y);\n'
    + '  float far = u_lens.w - r.z;\n'
    + '  v_at = p; v_face = a_normal; v_shade = a_shade; v_cell = int(a_cell + .5);\n'
    + '  v_normal = vec3(a_normal.x * u_turn.x + a_normal.z * u_turn.y, a_normal.y, a_normal.z * u_turn.x - a_normal.x * u_turn.y);\n'
    + '  gl_Position = vec4(r.x * u_lens.x, r.y * u_lens.y, (far - u_lens.w) * far, far);\n'
    + '}';

  // Hatching and dots are drawn in the body's own space, so they stay on the skin while it turns.
  var BODY_FRAGMENT = '#version 300 es\n'
    + 'precision highp float;\n'
    + 'in vec3 v_at; in vec3 v_face; in vec3 v_normal; in float v_shade; flat in int v_cell;\n'
    + 'uniform sampler2D u_palette; uniform vec3 u_danger; uniform float u_shadeMin;\n'
    + 'out vec4 colour;\n'
    + 'void main() {\n'
    + '  vec4 cell = texelFetch(u_palette, ivec2(v_cell, 0), 0);\n'
    + '  vec3 c = cell.rgb;\n'
    + '  if (cell.a < .5) {\n'
    + '    vec3 w = abs(v_face);\n'
    + '    vec2 q = (w.z >= w.x && w.z >= w.y ? v_at.xy : (w.x >= w.y ? v_at.zy : v_at.xz)) / .02;\n'
    + '    float d = min(length(fract(q) - .25), length(fract(q) - .75));\n'
    + '    c = mix(c, vec3(1.), .6 * (1. - smoothstep(.19, .19 + fwidth(d) * 1.5, d)));\n'
    + '  } else if (cell.a < .8) {\n'
    + '    float along = (v_at.y * .914 + (v_at.x + v_at.z) * .407) / .024;\n'
    + '    float line = 1. - smoothstep(.2, .2 + fwidth(along) * 1.2, abs(fract(along) - .5));\n'
    + '    c = mix(mix(c, vec3(.08, .055, .07), .62), u_danger, line);\n'
    + '  }\n'
    + '  vec3 n = normalize(gl_FrontFacing ? v_normal : -v_normal);\n'
    + '  float light = .5 + .16 * n.y + .62 * max(dot(n, vec3(.35, .51, .79)), 0.);\n'
    + '  vec3 lit = c * (u_shadeMin + (1. - u_shadeMin) * v_shade) * light + pow(1. - abs(n.z), 3.) * .1;\n'
    + '  colour = vec4(lit, 1.);\n'
    + '}';

  // A spot is nearer the eye than the skin it sits on by a hand's breadth, so a hollow does not cut it and a limb still hides
  // it. One on the face turned away goes out: past the edge of a thin limb it showed as a second spot.
  var SPOT_VERTEX = '#version 300 es\n'
    + 'in vec4 a_at; in float a_injury;\n'
    + 'uniform vec2 u_turn; uniform vec4 u_lens; uniform float u_middle; uniform float u_px;\n'
    + 'out float v_injury; out float v_shown;\n'
    + 'void main() {\n'
    + '  vec3 c = a_at.xyz - vec3(0., u_lens.z, u_middle);\n'
    + '  vec3 r = vec3(c.x * u_turn.x + c.z * u_turn.y, c.y, c.z * u_turn.x - c.x * u_turn.y);\n'
    + '  float far = u_lens.w - r.z;\n'
    + '  v_injury = a_injury;\n'
    + '  v_shown = smoothstep(-.3, -.05, a_at.w * u_turn.x);\n'
    + '  gl_Position = vec4(r.x * u_lens.x, r.y * u_lens.y, (far - .03 - u_lens.w) * far, far);\n'
    + '  gl_PointSize = u_px * ' + REACH + ';\n'
    + '}';

  // The flat silhouette's two signs (.recovery-pain, .recovery-injury): a pain is white with a red rim, an injury is red with
  // a white edge, so no palette hides it (23/12, Luca: «i pallini degli infortuni rossi su certe palette spariscono»). Around
  // each one two white rings go out and fade, half a sweep apart: the same radar; u_sweep below zero is no radar.
  var SPOT_FRAGMENT = '#version 300 es\n'
    + 'precision highp float;\n'
    + 'in float v_injury; in float v_shown; uniform vec3 u_danger; uniform float u_px; uniform float u_sweep;\n'
    + 'out vec4 colour;\n'
    + 'void main() {\n'
    + '  float d = length(gl_PointCoord * 2. - 1.) * ' + REACH + ';\n'
    + '  float edge = 2.5 / u_px;\n'
    + '  float rim = v_injury > .5 ? .906 : 1.;\n'
    + '  vec3 c = v_injury > .5 ? (d > .72 ? vec3(1.) : u_danger) : (d > .625 ? u_danger : vec3(1.));\n'
    + '  float spot = 1. - smoothstep(rim - edge, rim, d);\n'
    + '  float ring = 0.;\n'
    + '  for (int i = 0; i < 2; i++) {\n'
    + '    float t = min(fract(u_sweep + float(i) * .5) / .8, 1.);\n'
    + '    float grown = mix(1., 2.7, t);\n'
    + '    float line = 1. - smoothstep(.125 * grown, .125 * grown + edge, abs(d - .8125 * grown));\n'
    + '    ring = max(ring, u_sweep < 0. ? 0. : .95 * (1. - t) * line);\n'
    + '  }\n'
    + '  float shown = v_shown * max(spot, ring);\n'
    + '  if (shown < .004) discard;\n'
    + '  colour = vec4(mix(vec3(1.), c, spot), shown);\n'
    + '}';

  function read(buffer) {
    var view = new DataView(buffer);
    if (view.getUint32(0, true) !== 0x4433594d) throw new Error('not a body');
    var length = view.getUint32(4, true);
    var head = JSON.parse(new TextDecoder().decode(new Uint8Array(buffer, 8, length)));
    var at = 8 + length;
    var pad = function (bytes) { return bytes + (4 - bytes % 4) % 4; };
    var body = { head: head };
    body.positions = new Uint16Array(buffer, at, head.vertices * 3);
    at += pad(head.vertices * 6);
    body.lit = new Uint8Array(buffer, at, head.vertices * 4);
    at += head.vertices * 4;
    body.cells = new Uint16Array(buffer, at, head.vertices);
    at += pad(head.vertices * 2);
    body.indices = new Uint16Array(buffer, at, head.indices);
    return body;
  }

  function fetched(address) {
    if (!bodies[address]) {
      bodies[address] = fetch(address).then(function (answer) {
        if (!answer.ok) throw new Error('no body');
        return answer.arrayBuffer();
      }).then(read);
      bodies[address].catch(function () { delete bodies[address]; });
    }
    return bodies[address];
  }

  function program(gl, vertex, fragment) {
    var made = gl.createProgram();
    [[gl.VERTEX_SHADER, vertex], [gl.FRAGMENT_SHADER, fragment]].forEach(function (pair) {
      var shader = gl.createShader(pair[0]);
      gl.shaderSource(shader, pair[1]);
      gl.compileShader(shader);
      gl.attachShader(made, shader);
    });
    gl.linkProgram(made);
    if (!gl.getProgramParameter(made, gl.LINK_STATUS)) throw new Error('no shader');
    return made;
  }

  // Any colour the style sheet can write, as three numbers: the canvas reads it for us. A colour the canvas cannot read
  // leaves the ink that was there, and the fallback is given.
  function inkOf(written, fallback) {
    var ink = document.createElement('canvas').getContext('2d');
    if (!ink || !written) return fallback;
    ink.fillStyle = '#010203';
    ink.fillStyle = written;
    if (ink.fillStyle === '#010203') return fallback;
    ink.fillRect(0, 0, 1, 1);
    var pixel = ink.getImageData(0, 0, 1, 1).data;
    return pixel[3] ? [pixel[0], pixel[1], pixel[2]] : fallback;
  }

  function colourOf(stage, token, fallback) {
    return inkOf(getComputedStyle(stage).getPropertyValue(token).trim(), fallback);
  }

  // The scale of the load, from the detail colour to the accent, mixed as the style sheet mixes it for the flat silhouette
  // (.recovery-load.is-load-N); the plain colour between the two where the canvas cannot read that mix.
  function scaleOf(stage) {
    var style = getComputedStyle(stage), accent = colourOf(stage, '--accent', [255, 92, 35]);
    var detail = colourOf(stage, '--accent-2', accent), mixed = {};
    return function (share) {
      if (!mixed[share]) {
        var plain = [0, 1, 2].map(function (i) { return detail[i] + (accent[i] - detail[i]) * share / 100; });
        mixed[share] = inkOf('color-mix(in oklab, ' + style.getPropertyValue('--accent').trim() + ' ' + share + '%, '
            + style.getPropertyValue('--accent-2').trim() + ')', plain);
      }
      return mixed[share];
    };
  }

  function sidesOf(entry, side) {
    if (side === 'RIGHT') return ['right'];
    if (side === 'LEFT') return ['left'];
    return side === 'NONE' && entry.mid ? ['mid'] : ['right', 'left', 'mid'];
  }

  // The palette: one pixel a cell, the colour the muscle has and, in its alpha, whether it is hatched or dotted.
  function palette(stage, head) {
    var colourAt = scaleOf(stage);
    var pixels = new Uint8Array(head.cells * 4);
    for (var cell = 0; cell < head.cells; cell++) pixels.set([BASE[0], BASE[1], BASE[2], PLAIN], cell * 4);
    var strength = {};
    stage.querySelectorAll('[data-muscle]').forEach(function (load) {
      var muscle = head.muscles[load.dataset.muscle] || {};
      var share = parseInt(load.dataset.accent, 10) || 0;
      ['right', 'left', 'mid'].forEach(function (side) {
        (muscle[side] || []).forEach(function (at) {
          if (!(at in strength) || share > strength[at]) {
            strength[at] = share;
            for (var i = 0; i < 3; i++) pixels[at * 4 + i] = colourAt(share)[i];
          }
          if (load.dataset.doms === 'true') pixels[at * 4 + 3] = DOTS;
        });
      });
    });
    stage.querySelectorAll('[data-hatch]').forEach(function (zone) {
      var muscle = head.muscles[zone.dataset.hatch] || {};
      sidesOf({}, zone.dataset.side).forEach(function (side) {
        (muscle[side] || []).forEach(function (at) { pixels[at * 4 + 3] = HATCH; });
      });
    });
    return pixels;
  }

  // Each spot as x, y, z, the face it is on and whether it is an injury; the injuries last, so they lie over a pain.
  function spots(stage, head) {
    var out = [];
    [false, true].forEach(function (injury) {
      stage.querySelectorAll('[data-spot]').forEach(function (sore) {
        var place = head.places[sore.dataset.spot];
        if (!place || (sore.dataset.injury === 'true') !== injury) return;
        sidesOf(place, sore.dataset.side).forEach(function (side) {
          (side === 'mid' && sore.dataset.side !== 'NONE' ? [] : place[side] || []).forEach(function (at) {
            out.push(at[0], at[1], at[2], at[3], injury ? 1 : 0);
          });
        });
      });
    });
    return new Float32Array(out);
  }

  function start(stage, body) {
    var canvas = document.createElement('canvas');
    var gl = canvas.getContext('webgl2', { antialias: true, alpha: true, premultipliedAlpha: false });
    if (!gl) throw new Error('no webgl2');
    var head = body.head;
    var shape = program(gl, BODY_VERTEX, BODY_FRAGMENT);
    var marks = program(gl, SPOT_VERTEX, SPOT_FRAGMENT);
    var size = [head.high[0] - head.low[0], head.high[1] - head.low[1], head.high[2] - head.low[2]];
    var danger = [1, .36, .36];

    // The colours are read again each time the body is shown: the palette can change while the home stays.
    function paint() {
      danger = colourOf(stage, '--danger', [255, 92, 92]).map(function (v) { return v / 255; });
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, head.cells, 1, 0, gl.RGBA, gl.UNSIGNED_BYTE, palette(stage, head));
    }
    function feed(target, data, usage) {
      var buffer = gl.createBuffer();
      gl.bindBuffer(target, buffer);
      gl.bufferData(target, data, usage || gl.STATIC_DRAW);
      return buffer;
    }
    function point(made, name, width, type, normalized, stride, offset) {
      var at = gl.getAttribLocation(made, name);
      gl.enableVertexAttribArray(at);
      gl.vertexAttribPointer(at, width, type, normalized, stride, offset);
    }

    var drawn = gl.createVertexArray();
    gl.bindVertexArray(drawn);
    feed(gl.ARRAY_BUFFER, body.positions);
    point(shape, 'a_at', 3, gl.UNSIGNED_SHORT, true, 0, 0);
    feed(gl.ARRAY_BUFFER, body.lit);
    point(shape, 'a_normal', 3, gl.BYTE, true, 4, 0);
    point(shape, 'a_shade', 1, gl.UNSIGNED_BYTE, true, 4, 3);
    feed(gl.ARRAY_BUFFER, body.cells);
    point(shape, 'a_cell', 1, gl.UNSIGNED_SHORT, false, 0, 0);
    feed(gl.ELEMENT_ARRAY_BUFFER, body.indices);

    var marked = spots(stage, head);
    var dotted = gl.createVertexArray();
    gl.bindVertexArray(dotted);
    feed(gl.ARRAY_BUFFER, marked);
    point(marks, 'a_at', 4, gl.FLOAT, false, 20, 0);
    point(marks, 'a_injury', 1, gl.FLOAT, false, 20, 16);
    gl.bindVertexArray(null);

    gl.bindTexture(gl.TEXTURE_2D, gl.createTexture());
    paint();
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
    gl.enable(gl.DEPTH_TEST);
    gl.depthFunc(gl.LEQUAL);
    gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA);

    var scene = { stage: stage, canvas: canvas, gl: gl, angle: -.6, target: 0, held: null, touch: null, moved: 0, asked: false,
        sweep: -1, sweeping: false, seen: true };
    scene.paint = function () { paint(); ask(); radar(); };
    var still = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    if (still) scene.angle = 0;

    function lens(made, eye) {
      gl.uniform2f(gl.getUniformLocation(made, 'u_turn'), Math.cos(scene.angle), Math.sin(scene.angle));
      gl.uniform4f(gl.getUniformLocation(made, 'u_lens'), LENS / scene.aspect, LENS, (head.low[1] + head.high[1]) / 2, eye);
      gl.uniform1f(gl.getUniformLocation(made, 'u_middle'), (head.low[2] + head.high[2]) / 2);
    }

    // The eye stands back until the whole body is in, however narrow the card is and whichever way the body faces.
    function draw() {
      scene.asked = false;
      if (!canvas.isConnected) return;
      var eye = Math.max(size[1] / 2 * LENS / .93, size[0] / 2 * LENS / scene.aspect / .96);
      gl.viewport(0, 0, canvas.width, canvas.height);
      gl.clearColor(0, 0, 0, 0);
      gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
      gl.useProgram(shape);
      lens(shape, eye);
      gl.uniform3fv(gl.getUniformLocation(shape, 'u_low'), head.low);
      gl.uniform3fv(gl.getUniformLocation(shape, 'u_size'), size);
      gl.uniform3fv(gl.getUniformLocation(shape, 'u_danger'), danger);
      gl.uniform1f(gl.getUniformLocation(shape, 'u_shadeMin'), head.shadeMin);
      gl.disable(gl.BLEND);
      gl.bindVertexArray(drawn);
      gl.drawElements(gl.TRIANGLES, head.indices, gl.UNSIGNED_SHORT, 0);
      if (marked.length) {
        gl.useProgram(marks);
        lens(marks, eye);
        gl.uniform3fv(gl.getUniformLocation(marks, 'u_danger'), danger);
        gl.uniform1f(gl.getUniformLocation(marks, 'u_px'), Math.max(8, SPOT * canvas.height * .93));
        gl.uniform1f(gl.getUniformLocation(marks, 'u_sweep'), scene.sweep);
        gl.enable(gl.BLEND);
        gl.bindVertexArray(dotted);
        gl.drawArrays(gl.POINTS, 0, marked.length / 5);
      }
      gl.bindVertexArray(null);
    }

    function ask() {
      if (scene.asked) return;
      scene.asked = true;
      requestAnimationFrame(step);
    }

    // It comes to face you by itself; after that it turns with the finger and stops with it.
    function step() {
      if (scene.target !== null) {
        var gap = scene.target - scene.angle;
        scene.angle = Math.abs(gap) < .004 ? scene.target : scene.angle + gap * .14;
        if (scene.angle === scene.target) scene.target = null;
      }
      draw();
      if (scene.target !== null) ask();
    }

    // The radar of the spots: the body is drawn again only while it is the one shown and on the screen, and never where
    // motion is asked to be reduced. It stops by itself, and showing the body again starts it.
    function sweep(now) {
      scene.sweeping = false;
      var card = stage.closest('.recovery');
      if (scene.stopped || !scene.seen || !card || card.getAttribute('data-view') !== '3d') return;
      scene.sweep = (now % SWEEP) / SWEEP;
      draw();
      radar();
    }

    function radar() {
      if (still || !marked.length || scene.sweeping) return;
      scene.sweeping = true;
      requestAnimationFrame(sweep);
    }

    function fit() {
      var ratio = Math.min(window.devicePixelRatio || 1, 2);
      var width = stage.clientWidth, height = stage.clientHeight;
      if (!width || !height) return;
      canvas.width = Math.round(width * ratio);
      canvas.height = Math.round(height * ratio);
      scene.aspect = width / height;
      ask();
    }

    function hold(x) {
      scene.x = x;
      scene.moved = 0;
      scene.target = null;
    }

    function turn(x) {
      var by = x - scene.x;
      scene.x = x;
      scene.moved += Math.abs(by);
      scene.angle += by * .011;
      ask();
    }

    function touchOf(event) {
      for (var i = 0; i < event.changedTouches.length; i++) {
        if (event.changedTouches[i].identifier === scene.touch) return event.changedTouches[i];
      }
      return null;
    }

    /*
     * A finger is followed with touch events, from the first move to the lift (23/12, Luca's recording on the iPhone: the body
     * turned for a moment and let go). The likely cause, not measured on a phone: with pointer events WebKit takes the
     * gesture back for the page's scroll and sends pointercancel. A first move to the side is a turn, and preventDefault from
     * that move on keeps the page still under it; a first move up or down is the page's, and the body does not turn.
     */
    canvas.addEventListener('touchstart', function (event) {
      if (scene.touch !== null || event.changedTouches.length !== 1) return;
      var touch = event.changedTouches[0];
      scene.touch = touch.identifier;
      scene.y = touch.clientY;
      scene.turning = null;
      hold(touch.clientX);
    }, { passive: true });
    canvas.addEventListener('touchmove', function (event) {
      var touch = touchOf(event);
      if (!touch) return;
      if (scene.turning === null) {
        scene.turning = Math.abs(touch.clientY - scene.y) <= Math.abs(touch.clientX - scene.x) * 1.5;
      }
      if (!scene.turning) return;
      if (event.cancelable) event.preventDefault();
      turn(touch.clientX);
    }, { passive: false });
    ['touchend', 'touchcancel'].forEach(function (name) {
      canvas.addEventListener(name, function (event) {
        if (touchOf(event)) scene.touch = null;
      }, { passive: true });
    });

    // The mouse, and a pen: a finger's pointer events are left to the touch events above.
    canvas.addEventListener('pointerdown', function (event) {
      if (event.pointerType === 'touch') return;
      scene.held = event.pointerId;
      hold(event.clientX);
      canvas.setPointerCapture(event.pointerId);
    });
    canvas.addEventListener('pointermove', function (event) {
      if (scene.held === event.pointerId) turn(event.clientX);
    });
    ['pointerup', 'pointercancel'].forEach(function (name) {
      canvas.addEventListener(name, function (event) {
        if (scene.held === event.pointerId) scene.held = null;
      });
    });
    // The click that ends a turn is not a tap: it would open the list of the muscles.
    canvas.addEventListener('click', function (event) {
      if (scene.moved > 6) event.stopPropagation();
    });
    canvas.addEventListener('webglcontextlost', function () { if (!scene.stopped) fall(stage); });

    scene.watch = new ResizeObserver(fit);
    scene.watch.observe(stage);
    scene.sight = new IntersectionObserver(function (entries) {
      scene.seen = entries[entries.length - 1].isIntersecting;
      if (scene.seen) radar();
    });
    scene.sight.observe(canvas);
    scene.stop = function () {
      scene.stopped = true;
      scene.watch.disconnect();
      scene.sight.disconnect();
      var lose = gl.getExtension('WEBGL_lose_context');
      if (lose) lose.loseContext();
      canvas.remove();
    };
    stage.appendChild(canvas);
    fit();
    radar();
    draw();
    return scene;
  }

  // Back to the flat silhouette, and the command goes: here the body in 3D cannot be drawn.
  function fall(stage) {
    var card = stage.closest('.recovery');
    if (live && live.stage === stage) live = null;
    if (!card) return;
    card.removeAttribute('data-view');
    card.querySelectorAll('[data-recovery-3d]').forEach(function (command) { command.hidden = true; });
  }

  function show(card, command) {
    var stage = card.querySelector('.recovery-3d');
    if (!stage || command.getAttribute('aria-busy') === 'true') return;
    if (live && live.stage === stage) {
      card.setAttribute('data-view', '3d');
      command.setAttribute('aria-pressed', 'true');
      live.paint();
      return;
    }
    command.setAttribute('aria-busy', 'true');
    fetched(stage.dataset.body).then(function (body) {
      if (!stage.isConnected) return;
      if (live) live.stop();
      card.setAttribute('data-view', '3d');
      live = start(stage, body);
      command.setAttribute('aria-pressed', 'true');
    }).catch(function () {
      fall(stage);
    }).then(function () {
      command.removeAttribute('aria-busy');
    });
  }

  document.addEventListener('click', function (event) {
    var command = event.target instanceof Element ? event.target.closest('[data-recovery-3d]') : null;
    var card = command && command.closest('.recovery');
    if (!card) return;
    if (card.getAttribute('data-view') === '3d') {
      card.removeAttribute('data-view');
      command.setAttribute('aria-pressed', 'false');
    } else {
      show(card, command);
    }
  });
})();
