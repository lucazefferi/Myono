/*
 * «Il tuo 2026» (/resoconto/anno): one story at a time, and the picture of each one to share.
 *
 * The server writes every word and every number, and without this script the stories are all in the page, one under the
 * other. Here one is shown at a time: tapped on its two sides, swiped, or with the arrow keys. Nothing moves by itself: a
 * story lasts as long as it is read. The picture is the story as it stands on the screen, drawn on the phone over its
 * photograph, and goes out through story.js (window.myonoImmagine), the one road an image has out of the app.
 */
(function () {
  "use strict";

  /** How far a finger goes sideways before it is a swipe, and how little it moves to be a tap. */
  var SWIPE = 48;
  var STILL = 12;

  /** The picture, in pixels: the shape of a phone's story. */
  var W = 1080;
  var H = 1920;
  var MARGIN = 72;
  var LOGO_W = 248;
  var LOGO_RATIO = 312 / 1800;
  /** Other apps put their own commands over the first and the last strip of a story: nothing is written there. */
  var TOP = 184;
  var BOTTOM = 1720;
  /** The photograph has at least this much to itself, under the logo or under what stands there. */
  var AIR = 64;
  /** The year of a poster: how far from the edges its figures go, and where their feet stand on the picture. */
  var YEAR = { side: 64, foot: 692, words: 80 };
  /** A poster has one line at its foot, and it stands a little lower to leave the photograph alone. */
  var LOW = 1768;
  /** Where the athlete's own photograph starts on a poster: under the first half of the figures, so that a face is under them. */
  var UNDER_THE_YEAR = 400;
  /** Where the head of who is cut out stands instead: over the lower half of the figures, so that they are still read. */
  var HEAD = 545;
  /** The copy the person is looked for on, and how long the phone may take. */
  var LOOKED_FOR = 720;
  var PATIENCE = 20000;
  var FADE = 240;
  /** How many times larger than its place it can be made, and the longest side it is kept at. */
  var LARGEST = 4;
  var KEPT = 1920;
  /** The story is drawn once it has been looked at for a moment: who runs through them does not wait for eight pictures. */
  var LOOKED_AT = 350;

  /** 1 for the next story, -1 for the one before, 0 for a tap or for a finger that goes down more than sideways. */
  function swipe(dx, dy) {
    if (Math.abs(dx) < SWIPE || Math.abs(dx) < 1.5 * Math.abs(dy)) {
      return 0;
    }
    return dx < 0 ? 1 : -1;
  }

  /**
   * Where a story of this size goes on the picture: on the margins, its body down to the last free line and what it has on top
   * under the logo, both smaller if together they are too tall.
   */
  function placeFor(width, bodyHeight, topHeight, foot) {
    var bottom = foot || BOTTOM;
    var under = TOP + LOGO_W * LOGO_RATIO + AIR;
    var room = bottom - under - (topHeight ? AIR : 0);
    var scale = Math.min((W - 2 * MARGIN) / width, room / (bodyHeight + topHeight));
    return { scale: scale, x: MARGIN, body: bottom - bodyHeight * scale, top: under };
  }

  /**
   * A colour as any canvas reads it. The browser resolves a color-mix() to color(srgb …), and a canvas that does not know it
   * keeps the colour of before without a word.
   */
  function plain(colour) {
    var parts = /^color\(srgb ([^\s]+) ([^\s]+) ([^\s/]+)(?: \/ ([^\s)]+))?\)$/.exec(colour);
    if (!parts) {
      return colour;
    }
    var rgb = parts.slice(1, 4).map(function (part) { return Math.round(Math.max(0, Math.min(1, Number(part))) * 255); });
    return "rgba(" + rgb.join(", ") + ", " + (parts[4] === undefined ? 1 : Number(parts[4])) + ")";
  }

  /** The same colour, seen through. */
  function through(colour, alpha) {
    var parts = /^rgba?\(([^)]+)\)$/.exec(plain(colour));
    return parts ? "rgba(" + parts[1].split(",").slice(0, 3).join(",") + ", " + alpha + ")" : colour;
  }

  function between(low, value, high) {
    return Math.max(low, Math.min(high, value));
  }

  /**
   * Where a photograph of this size goes: over the whole picture from {@code start} down, whatever the finger asks for. Without
   * a pose it stands in the middle, from its own top.
   */
  function photoBox(width, height, pose, start) {
    var fill = Math.max(W / width, (H - start) / height);
    var s = between(1, pose ? pose.s : 1, LARGEST);
    var w = width * fill * s;
    var h = height * fill * s;
    return {
      s: s, w: w, h: h,
      x: between(W - w, pose ? pose.x : (W - w) / 2, 0),
      y: between(H - h, pose ? pose.y : start, start)
    };
  }

  /**
   * Where a photograph is put when somebody has been cut out of it: the head over the figures, in the middle, and as large as it
   * takes to reach the foot. {@code who} says where the head begins and its middle, as shares of the photograph.
   */
  function standing(width, height, who, start) {
    var fill = Math.max(W / width, (H - start) / height);
    var s = between(1, (H - HEAD) / ((1 - who.top) * height * fill), 2);
    return { s: s, x: W / 2 - who.middle * width * fill * s, y: Math.min(start, HEAD - who.top * height * fill * s) };
  }

  /** Where the head of a mask is, from 0 to 1: the first line with enough of a person, and the middle of the lines under it. */
  function headOf(mask, width, height) {
    var enough = Math.max(2, width * 0.02);
    var top = -1;
    var sum = 0;
    var count = 0;
    for (var y = 0; y < height && (top < 0 || y < top + height * 0.08); y++) {
      var line = 0;
      var across = 0;
      for (var x = 0; x < width; x++) {
        if (mask[y * width + x] > 127) {
          line++;
          across += x;
        }
      }
      if (top < 0 && line >= enough) {
        top = y;
      }
      if (top >= 0) {
        count += line;
        sum += across;
      }
    }
    return top < 0 ? null : { top: top / height, middle: (sum / count + 0.5) / width };
  }

  /** The pose after the fingers: what was under the middle of them stays under it, larger or smaller; one only moves it. */
  function posed(from, fingers, now) {
    var s = between(1, from.s * now.apart / fingers.apart, LARGEST);
    var by = s / from.s;
    return { s: s, x: now.x - (fingers.x - from.x) * by, y: now.y - (fingers.y - from.y) * by };
  }

  /**
   * The light of any photograph brought to the one of ours, from how many pixels it has of each of the 256 greys: a snowfield
   * gets darker, or the white words on it are not read.
   */
  function toneOf(counts) {
    var all = counts.reduce(function (sum, n) { return sum + n; }, 0);
    function greyAt(share) {
      var seen = 0;
      for (var grey = 0; grey < 256; grey++) {
        seen += counts[grey];
        if (seen >= all * share) {
          return grey;
        }
      }
      return 255;
    }
    var dark = greyAt(0.02);
    var span = Math.max(48, greyAt(0.98) - dark);
    var middle = between(0.02, (greyAt(0.5) - dark) / span, 0.98);
    var bend = between(1, Math.log(0.36) / Math.log(middle), 4);
    return counts.map(function (n, grey) { return Math.round(Math.pow(between(0, (grey - dark) / span, 1), bend) * 219); });
  }

  if (typeof module === "object" && module.exports) {
    module.exports = { swipe: swipe, placeFor: placeFor, plain: plain, through: through, photoBox: photoBox, posed: posed, standing: standing, headOf: headOf, toneOf: toneOf, W: W, H: H, MARGIN: MARGIN, TOP: TOP, BOTTOM: BOTTOM };
    return;
  }

  var root = document.querySelector("[data-yr]");
  if (!root) {
    return;
  }

  /* ---- one story at a time ---- */

  var stories = Array.prototype.slice.call(root.querySelectorAll("[data-yr-story]"));
  var segments = Array.prototype.slice.call(root.querySelectorAll("[data-yr-seg]"));
  var back = root.querySelector("[data-yr-back]");
  var next = root.querySelector("[data-yr-next]");
  var at = 0;
  var looking = 0;
  var field = root.querySelector("[data-yr-photo-field]");
  var tip = root.querySelector("[data-yr-tip]");

  /** The stories out of sight are inert: they are still in the page, and a screen reader or the Tab key would walk into them. */
  function show(index) {
    at = index;
    stories.forEach(function (story, i) {
      story.classList.toggle("is-on", i === at);
      story.inert = i !== at;
    });
    segments.forEach(function (segment, i) {
      segment.classList.toggle("is-done", i < at);
      segment.classList.toggle("is-current", i === at);
    });
    if (back) {
      back.hidden = at === 0;
    }
    if (next) {
      next.hidden = at === stories.length - 1;
    }
    wakeThePhoto(at + 1);
    if (tip) {
      tip.hidden = true;
    }
    drawSoon();
  }

  /** The picture of the story in view, once nothing has changed for a moment. */
  function drawSoon() {
    clearTimeout(looking);
    looking = setTimeout(function () {
      if (window.myonoImmagine) {
        picture(at).catch(function () {});
      }
    }, LOOKED_AT);
  }

  /** The photograph of the story to come is asked for before it is seen, or the page would turn on an empty ground. */
  function wakeThePhoto(index) {
    if (stories[index]) {
      stories[index].querySelectorAll(".yr-photo, .yr-ahead").forEach(function (photo) { photo.loading = "eager"; });
    }
  }

  /** The focus goes to the title of the new story, which is how a screen reader knows that the story has changed. */
  function go(by) {
    var index = at + by;
    if (index < 0 || index >= stories.length) {
      return;
    }
    show(index);
    if (window.scrollY > 0) {
      window.scrollTo({ top: 0, behavior: "instant" });
    }
    var heading = stories[at].querySelector("h1, h2");
    if (heading) {
      heading.tabIndex = -1;
      heading.focus({ preventScroll: true });
    }
  }

  var finger = null;

  /** The side of the page under the finger: 1 for ahead, -1 for back, 0 for anything else, like the button that shares. */
  function sideOf(target) {
    if (next && next.contains(target)) {
      return 1;
    }
    return back && back.contains(target) ? -1 : 0;
  }

  /**
   * A finger turns the page when it lifts, and its click is stopped. Waiting for the click lost the first tap after a swipe
   * (Chromium drops it, seen with a real finger), and on the last story it would have landed on what the side leaves bare.
   */
  function lifted(event) {
    var end = event.changedTouches[0];
    if (!finger || !end) {
      return;
    }
    if (finger.moved) {
      finger = null;
      event.preventDefault();
      return;
    }
    var dx = end.clientX - finger.x;
    var dy = end.clientY - finger.y;
    var side = Math.max(Math.abs(dx), Math.abs(dy)) <= STILL ? sideOf(event.target) : 0;
    var by = side || swipe(dx, dy);
    finger = null;
    if (!by) {
      return;
    }
    if (event.cancelable) {
      event.preventDefault();
    }
    if (side && typeof window.myonoTic === "function") {
      window.myonoTic();
    }
    go(by);
  }

  /** The clicks are the mouse, the keyboard and a screen reader: a finger has already been answered. */
  function listen() {
    if (back) {
      back.addEventListener("click", function () { go(-1); });
    }
    if (next) {
      next.addEventListener("click", function () { go(1); });
    }
    root.addEventListener("touchstart", function (event) {
      finger = event.touches.length === 1 ? { x: event.touches[0].clientX, y: event.touches[0].clientY, moved: false } : null;
    }, { passive: true });
    root.addEventListener("touchend", lifted);
    root.addEventListener("touchcancel", function () { finger = null; }, { passive: true });
    document.addEventListener("keydown", function (event) {
      if (event.defaultPrevented || event.metaKey || event.ctrlKey || event.altKey || event.shiftKey
          || document.querySelector("dialog[open]")) {
        return;
      }
      if (event.key === "ArrowRight") {
        go(1);
      } else if (event.key === "ArrowLeft") {
        go(-1);
      }
    });
  }

  /* ---- the picture ---- */

  /** The colours of the athlete's palette, as the browser resolves them. */
  function palette() {
    var probe = document.createElement("span");
    root.appendChild(probe);
    function token(name) {
      probe.style.color = "var(" + name + ")";
      return plain(window.getComputedStyle(probe).color);
    }
    var colours = {
      ground: token("--bg"), ink: token("--ink"), accent: token("--accent"), detail: token("--accent-2"),
      face: window.getComputedStyle(root).fontFamily
    };
    probe.remove();
    return colours;
  }

  /** The logo, white: it says whose picture this is, in somebody else's story, and without it there is no picture. */
  function logoReady() {
    return loaded("/img/myono-story.png").then(function (logo) { return window.myonoImmagine.tint(logo, "255, 255, 255"); });
  }

  /** Without the two weights loaded the canvas would write with the system's font, and nothing would say so. */
  function lettersReady() {
    return document.fonts
      ? Promise.all([document.fonts.load("400 48px Jost"), document.fonts.load("500 48px Jost")])
      : Promise.resolve();
  }

  function loaded(address) {
    return new Promise(function (resolve, reject) {
      var image = new Image();
      image.addEventListener("load", function () { resolve(image); });
      image.addEventListener("error", reject);
      image.src = address;
    });
  }

  /** An image inside a drawing travels with it: a drawing loaded as a picture may not ask for a file of its own. */
  function carried(address) {
    return loaded(address).then(function (image) {
      var canvas = document.createElement("canvas");
      canvas.width = image.naturalWidth;
      canvas.height = image.naturalHeight;
      canvas.getContext("2d").drawImage(image, 0, 0);
      return canvas.toDataURL("image/png");
    });
  }

  var DRAWN = ["fill", "stroke", "stroke-width", "stroke-dasharray", "stroke-dashoffset", "opacity"];

  /** A drawing of the page as a picture, with the colours the style sheet gives it here: alone, it has no style sheet. */
  function drawingOf(svg, width, height) {
    var copy = svg.cloneNode(true);
    var from = svg.querySelectorAll("*");
    var to = copy.querySelectorAll("*");
    var waits = [];
    Array.prototype.forEach.call(from, function (shape, i) {
      var style = window.getComputedStyle(shape);
      DRAWN.forEach(function (name) { to[i].setAttribute(name, plain(style.getPropertyValue(name))); });
      if (shape.tagName === "image") {
        waits.push(carried(shape.getAttribute("href")).then(function (data) { to[i].setAttribute("href", data); }));
      }
    });
    copy.setAttribute("xmlns", "http://www.w3.org/2000/svg");
    if (!copy.hasAttribute("viewBox")) {
      copy.setAttribute("viewBox", "0 0 " + width + " " + height);
    }
    copy.setAttribute("width", width * 3);
    copy.setAttribute("height", height * 3);
    return Promise.all(waits).then(function () {
      return loaded("data:image/svg+xml;charset=utf-8," + encodeURIComponent(new XMLSerializer().serializeToString(copy)));
    });
  }

  /** The words of a text where the browser has put them; letter by letter where they are spaced, which no old canvas does. */
  function wordsOf(node, style, corner, words) {
    var spaced = parseFloat(style.letterSpacing) || 0;
    var pieces = spaced ? /\S/gu : /\S+/gu;
    var range = document.createRange();
    var found;
    while ((found = pieces.exec(node.data))) {
      range.setStart(node, found.index);
      range.setEnd(node, found.index + found[0].length);
      var box = range.getClientRects()[0];
      if (box) {
        words.push({
          text: style.textTransform === "uppercase" ? found[0].toUpperCase() : found[0],
          x: box.left - corner.left, y: box.top - corner.top, h: box.height,
          size: parseFloat(style.fontSize), weight: style.fontWeight, colour: plain(style.color)
        });
      }
    }
  }

  /**
   * What a part of a story shows, measured where it stands: its threads, its words and its drawings, from its corner. Null
   * when it is not on the screen, where everything measures zero.
   */
  function measured(body) {
    var corner = body.getBoundingClientRect();
    var seen = { w: corner.width, h: corner.height, boxes: [], words: [], drawings: [] };
    function walk(element) {
      if (element.classList.contains("sr-only") || element.hasAttribute("data-yr-out")) {
        return;
      }
      var style = window.getComputedStyle(element);
      var box = element.getBoundingClientRect();
      var place = { x: box.left - corner.left, y: box.top - corner.top, w: box.width, h: box.height };
      var line = parseFloat(style.borderTopWidth) || 0;
      if (element !== body && place.w > 0) {
        seen.boxes.push(Object.assign({
          fill: plain(style.backgroundColor), line: line, edge: plain(style.borderTopColor)
        }, place));
      }
      if (element.tagName.toLowerCase() === "svg") {
        if (place.w > 0) {
          seen.drawings.push(drawingOf(element, place.w, place.h).then(function (image) {
            return Object.assign({ image: image }, place);
          }));
        }
        return;
      }
      Array.prototype.forEach.call(element.childNodes, function (child) {
        if (child.nodeType === Node.ELEMENT_NODE) {
          walk(child);
        } else if (child.nodeType === Node.TEXT_NODE) {
          wordsOf(child, style, corner, seen.words);
        }
      });
    }
    if (!corner.width) {
      return null;
    }
    walk(body);
    return seen;
  }

  function shade(c, from, to, stops) {
    var dark = c.createLinearGradient(0, from, 0, to);
    stops.forEach(function (stop) { dark.addColorStop(stop[0], stop[1]); });
    c.fillStyle = dark;
    c.fillRect(0, from, W, to - from);
  }

  /** What the photograph is lit with, over everything it has on: the detail from the left, the accent from the right. */
  function tint(c, colours) {
    var light = c.createLinearGradient(0, 0, W, 0);
    light.addColorStop(0, colours.detail);
    light.addColorStop(1, colours.accent);
    c.globalAlpha = 0.62;
    c.globalCompositeOperation = "color";
    c.fillStyle = light;
    c.fillRect(0, 0, W, H);
    c.globalCompositeOperation = "source-over";
    c.globalAlpha = 1;
  }

  /** «Il mio 2026», the figures as wide as the picture whatever the year is. */
  function drawYear(c, year, colours) {
    var figures = year.querySelector("b").textContent;
    c.fillStyle = colours.ink;
    if ("letterSpacing" in c) {
      c.letterSpacing = "-24px";
    }
    c.font = "500 400px " + colours.face;
    var size = 400 * (W - 2 * YEAR.side) / c.measureText(figures).width;
    c.font = "500 " + size + "px " + colours.face;
    c.fillText(figures, YEAR.side - 16, YEAR.foot);
    if ("letterSpacing" in c) {
      c.letterSpacing = "0px";
    }
    c.font = "500 " + YEAR.words + "px " + colours.face;
    c.fillText(year.querySelector("span").textContent, MARGIN, YEAR.foot - size * 0.7 - 28);
  }

  /** The photograph as .yr-scene has it, dark at the top for the logo, under the words, and behind what stands on top. */
  function drawScene(c, scene, colours, body, top) {
    if (scene.photo) {
      c.globalCompositeOperation = "screen";
      c.drawImage(scene.photo, 0, 0, W, H);
      c.globalCompositeOperation = "source-over";
    }
    if (scene.year && scene.own) {
      shade(c, 200, YEAR.foot + 90, [[0, through(colours.ground, 0)], [0.4, through(colours.ground, 0.4)], [0.7, through(colours.ground, 0.4)],
        [1, through(colours.ground, 0)]]);
    }
    if (scene.year) {
      drawYear(c, scene.year, colours);
    }
    if (scene.ahead) {
      c.drawImage(scene.ahead, 0, 0, W, H);
    }
    tint(c, colours);
    var ground = colours.ground;
    shade(c, 0, 280, [[0, through(ground, 0.8)], [1, through(ground, 0)]]);
    if (top) {
      shade(c, top.y - 130, top.y + top.h + 130, [[0, through(ground, 0)], [0.25, through(ground, 0.64)],
        [0.75, through(ground, 0.64)], [1, through(ground, 0)]]);
    }
    var over = scene.year ? 150 : 340;
    shade(c, body - over, H, [[0, through(ground, 0)], [(over + 20) / (H - body + over), through(ground, 0.72)], [0.75, through(ground, 0.92)], [1, ground]]);
  }

  function drawWord(c, word, place, colours) {
    c.font = word.weight + " " + word.size * place.scale + "px " + colours.face;
    c.fillStyle = word.colour;
    var line = c.measureText(word.text);
    var up = line.fontBoundingBoxAscent / (line.fontBoundingBoxAscent + line.fontBoundingBoxDescent);
    c.fillText(word.text, place.x + word.x * place.scale, place.y + (word.y + word.h * up) * place.scale);
  }

  /** The words, the boxes and the drawings of one part of the story, from the corner it has on the picture. */
  function drawPart(c, part, place, colours) {
    var s = place.scale;
    part.boxes.forEach(function (box) {
      var x = place.x + box.x * s;
      var y = place.y + box.y * s;
      c.fillStyle = box.fill;
      c.fillRect(x, y, box.w * s, box.h * s);
      if (box.line) {
        c.fillStyle = box.edge;
        c.fillRect(x, y, box.w * s, box.line * s);
      }
    });
    part.drawings.forEach(function (one) {
      c.drawImage(one.image, place.x + one.x * s, place.y + one.y * s, one.w * s, one.h * s);
    });
    part.words.forEach(function (word) { drawWord(c, word, place, colours); });
  }

  /** The ground is painted first and all over: a JPEG has no transparency, and what is left empty comes out black. */
  function draw(logo, scene, body, top, colours) {
    var canvas = document.createElement("canvas");
    canvas.width = W;
    canvas.height = H;
    var c = canvas.getContext("2d");
    c.fillStyle = colours.ground;
    c.fillRect(0, 0, W, H);
    var place = placeFor(body.w, body.h, top ? top.h : 0, scene.year && LOW);
    drawScene(c, scene, colours, place.body, top && { y: place.top, h: top.h * place.scale });
    c.drawImage(logo, W - MARGIN - LOGO_W, TOP, LOGO_W, LOGO_W * LOGO_RATIO);

    if (!scene.year) {
      c.font = "500 40px " + colours.face;
      c.fillStyle = colours.ink;
      c.fillText(root.dataset.yrTitle || "", MARGIN, TOP + LOGO_W * LOGO_RATIO / 2 + 14);
    }

    if (top) {
      drawPart(c, top, { x: place.x, y: place.top, scale: place.scale }, colours);
    }
    drawPart(c, body, { x: place.x, y: place.body, scale: place.scale }, colours);
    return canvas;
  }

  /** The photograph once it is there; a story without it is still worth sharing. */
  function ready(photo) {
    if (!photo) {
      return Promise.resolve(null);
    }
    if (!photo.decode) {
      return Promise.resolve(photo);
    }
    photo.loading = "eager";
    return photo.decode().then(function () { return photo; }, function () { return null; });
  }

  /** What a story has behind its words: the photograph, and on a poster the year and who stands in front of it. */
  function sceneOf(story) {
    return Promise.all([ready(story.querySelector(".yr-photo:not([hidden])")), ready(story.querySelector(".yr-ahead:not([hidden])"))]).then(function (photos) {
      return { photo: photos[0], ahead: photos[1], year: story.querySelector(".yr-year"), own: story.classList.contains("is-own") };
    });
  }

  /** The part with its drawings ready. */
  function drawn(part) {
    return part && Promise.all(part.drawings).then(function (drawings) { return Object.assign(part, { drawings: drawings }); });
  }

  function makePicture(index) {
    var story = stories[index];
    return Promise.all([logoReady(), lettersReady(), sceneOf(story)]).then(function (whatItNeeds) {
      var parts = [".yr-body", ".yr-top"].map(function (name) {
        var part = story.querySelector(name);
        return part && measured(part);
      });
      if (!parts[0]) {
        throw new Error("the story is not on the screen");
      }
      return Promise.all(parts.map(drawn)).then(function (whole) {
        return new Promise(function (resolve, reject) {
          draw(whatItNeeds[0], whatItNeeds[2], whole[0], whole[1], palette()).toBlob(function (blob) {
            if (blob) {
              var name = (root.dataset.yrFile || "myono.jpg").replace(".jpg", "-" + (index + 1) + ".jpg");
              resolve(new File([blob], name, { type: "image/jpeg" }));
            } else {
              reject(new Error("no picture"));
            }
          }, "image/jpeg", 0.95);
        });
      });
    });
  }

  var made = [];

  /**
   * Drawn while the story is looked at and kept: Safari opens its sheet only while the tap is still fresh, and a picture drawn
   * after the tap comes too late. One that failed is drawn again at the next tap.
   */
  function picture(index) {
    if (!made[index]) {
      var mine = makePicture(index);
      made[index] = mine;
      mine.catch(function () {
        if (made[index] === mine) {
          made[index] = null;
        }
      });
    }
    return made[index];
  }

  /** Where nothing can share a picture, a computer, the button saves it and says so (data-yr-save). */
  function shareTheStories() {
    var way = window.myonoImmagine;
    stories.forEach(function (story, index) {
      var share = story.querySelector("[data-yr-share]");
      if (!share) {
        return;
      }
      share.hidden = !way;
      if (!way) {
        return;
      }
      if (!way.can() && share.dataset.yrSave) {
        way.rename(share, share.dataset.yrSave);
      }
      share.addEventListener("click", function () {
        var make = function () { return picture(index); };
        if (way.can()) {
          way.share(share, make);
        } else {
          way.save(share, make);
        }
      });
    });
  }

  /* ---- the athlete's own photograph ---- */

  /** One per story: the photograph in grey, and where it stands. It never leaves the phone, and goes with the page. */
  var own = [];
  var pickedFor = 0;
  var hold = null;

  /** Read as a data: address, the only one the page may load an image from (see story.js). */
  function readPhoto(file) {
    return new Promise(function (resolve, reject) {
      var reader = new FileReader();
      reader.addEventListener("load", function () { resolve(reader.result); });
      reader.addEventListener("error", reject);
      reader.readAsDataURL(file);
    }).then(loaded);
  }

  /** The photograph in grey and with our light: the colours are the ones every story is lit with. */
  function greyed(image) {
    var by = Math.min(1, KEPT / Math.max(image.naturalWidth, image.naturalHeight));
    var canvas = document.createElement("canvas");
    canvas.width = Math.max(1, Math.round(image.naturalWidth * by));
    canvas.height = Math.max(1, Math.round(image.naturalHeight * by));
    var c = canvas.getContext("2d");
    c.fillStyle = "#fff";
    c.fillRect(0, 0, canvas.width, canvas.height);
    c.drawImage(image, 0, 0, canvas.width, canvas.height);
    var pixels = c.getImageData(0, 0, canvas.width, canvas.height);
    var data = pixels.data;
    var counts = new Array(256).fill(0);
    var i;
    for (i = 0; i < data.length; i += 4) {
      data[i] = Math.round(0.299 * data[i] + 0.587 * data[i + 1] + 0.114 * data[i + 2]);
      counts[data[i]]++;
    }
    var tone = toneOf(counts);
    for (i = 0; i < data.length; i += 4) {
      data[i] = data[i + 1] = data[i + 2] = tone[data[i]];
    }
    c.putImageData(pixels, 0, 0);
    return canvas;
  }

  /** The photograph in its place on the canvas of the story; from a poster's year it comes out of the light of the others. */
  function paintOwn(index) {
    var mine = own[index];
    var canvas = stories[index].querySelector("[data-yr-own]");
    var c = canvas.getContext("2d");
    mine.pose = photoBox(mine.image.width, mine.image.height, mine.pose, mine.start);
    c.clearRect(0, 0, W, H);
    c.drawImage(mine.image, mine.pose.x, mine.pose.y, mine.pose.w, mine.pose.h);
    if (mine.pose.y > 0) {
      c.globalCompositeOperation = "destination-out";
      var fade = c.createLinearGradient(0, mine.pose.y, 0, mine.pose.y + FADE);
      fade.addColorStop(0, "#000");
      fade.addColorStop(1, "rgba(0, 0, 0, 0)");
      c.fillStyle = fade;
      c.fillRect(0, mine.pose.y, W, FADE);
    }
    c.globalCompositeOperation = "destination-over";
    var light = c.createRadialGradient(W / 2, 900, 0, W / 2, 900, 900);
    light.addColorStop(0, "#4a4a4a");
    light.addColorStop(1, "#0a0a0a");
    c.fillStyle = light;
    c.fillRect(0, 0, W, H);
    c.globalCompositeOperation = "source-over";
    if (mine.person) {
      var ahead = personCanvas(index).getContext("2d");
      ahead.clearRect(0, 0, W, H);
      ahead.drawImage(mine.person, mine.pose.x, mine.pose.y, mine.pose.w, mine.pose.h);
    }
  }

  /** The photograph of the athlete in the place of ours, or ours again. */
  function showOwn(index, isOwn) {
    var story = stories[index];
    story.querySelectorAll(".yr-scene > img").forEach(function (photo) { photo.hidden = isOwn; });
    story.querySelector("[data-yr-own]").hidden = !isOwn;
    story.querySelector("[data-yr-drop]").hidden = !isOwn;
    story.classList.toggle("is-own", isOwn);
    made[index] = null;
    if (index === at) {
      tip.hidden = !isOwn;
      drawSoon();
    }
  }

  function putOwn(index, image) {
    var person = personCanvas(index);
    var mine = { image: greyed(image), pose: null, start: person ? UNDER_THE_YEAR : 0, person: null, touched: false };
    own[index] = mine;
    if (person) {
      person.hidden = true;
      personIn(image).then(function (found) { putAhead(index, mine, found); });
    }
    paintOwn(index);
    showOwn(index, true);
  }

  /** Our photograph again. The focus was on the bin, which goes with the other one. */
  function removeOwn(index) {
    own[index] = null;
    var person = personCanvas(index);
    if (person) {
      person.hidden = true;
    }
    showOwn(index, false);
    stories[index].querySelector("[data-yr-pick]").focus({ preventScroll: true });
  }

  /* ---- who stands in it, in front of the year ---- */

  /** Only a poster has one: elsewhere there are no figures to stand in front of. */
  function personCanvas(index) {
    return stories[index].querySelector("[data-yr-person]");
  }

  /**
   * Who is in the photograph: the mask and where the head is, or null when there is nobody, or when this phone cannot say. It is
   * counted by a worker (person-cutout.js), on the phone: nothing of the photograph is sent.
   */
  function personIn(image) {
    return new Promise(function (resolve) {
      var by = Math.min(1, LOOKED_FOR / Math.max(image.naturalWidth, image.naturalHeight));
      var canvas = document.createElement("canvas");
      canvas.width = Math.max(1, Math.round(image.naturalWidth * by));
      canvas.height = Math.max(1, Math.round(image.naturalHeight * by));
      var c = canvas.getContext("2d");
      c.drawImage(image, 0, 0, canvas.width, canvas.height);
      var pixels = c.getImageData(0, 0, canvas.width, canvas.height);
      var worker = new Worker(root.dataset.yrCutout);
      var tooLong = setTimeout(function () { answer(null); }, PATIENCE);
      function answer(mask) {
        clearTimeout(tooLong);
        worker.terminate();
        var head = mask && headOf(mask, canvas.width, canvas.height);
        if (!head) {
          resolve(null);
          return;
        }
        for (var i = 0; i < mask.length; i++) {
          pixels.data[i * 4 + 3] = mask[i];
        }
        c.putImageData(pixels, 0, 0);
        resolve({ mask: canvas, head: head });
      }
      worker.addEventListener("message", function (event) { answer(event.data); });
      worker.addEventListener("error", function () { answer(null); });
      worker.postMessage({ network: root.dataset.yrNetwork, pixels: pixels.data, width: canvas.width, height: canvas.height });
    }).catch(function () { return null; });
  }

  /**
   * The person alone, as the photograph shows on the ground of the page, and then the photograph where the head is over the
   * figures, unless the athlete has already moved it. A photograph replaced or thrown away in the meantime is left alone.
   */
  function putAhead(index, mine, found) {
    if (!found || own[index] !== mine) {
      return;
    }
    var person = document.createElement("canvas");
    person.width = mine.image.width;
    person.height = mine.image.height;
    var c = person.getContext("2d");
    c.fillStyle = palette().ground;
    c.fillRect(0, 0, person.width, person.height);
    c.globalCompositeOperation = "screen";
    c.drawImage(mine.image, 0, 0);
    c.globalCompositeOperation = "destination-in";
    c.drawImage(found.mask, 0, 0, person.width, person.height);
    mine.person = person;
    if (!mine.touched) {
      mine.pose = standing(person.width, person.height, found.head, mine.start);
    }
    paintOwn(index);
    personCanvas(index).hidden = false;
    made[index] = null;
    if (index === at) {
      drawSoon();
    }
  }

  /* ---- the fingers ---- */

  /** One finger or two in the pixels of the picture: the scene covers the screen from its top, its sides may be out of it. */
  function fingersOf(touches) {
    var scene = stories[at].querySelector(".yr-scene").getBoundingClientRect();
    var shown = Math.max(scene.width / W, scene.height / H);
    var left = scene.left + (scene.width - W * shown) / 2;
    var a = touches[0];
    var b = touches[touches.length - 1];
    return {
      count: touches.length,
      x: ((a.clientX + b.clientX) / 2 - left) / shown,
      y: ((a.clientY + b.clientY) / 2 - scene.top) / shown,
      apart: Math.max(1, Math.hypot(a.clientX - b.clientX, a.clientY - b.clientY))
    };
  }

  /** Whether one finger moves the photograph: not on a command, and only once it has gone further than a tap does. */
  function oneMoves(event) {
    if (hold) {
      return true;
    }
    var touch = event.touches[0];
    if (!finger || (event.target.closest("a, button") && !sideOf(event.target))) {
      return false;
    }
    event.preventDefault();
    finger.moved = Math.hypot(touch.clientX - finger.x, touch.clientY - finger.y) > STILL;
    return finger.moved;
  }

  /**
   * Behind the athlete's own photograph one finger moves it and two make it larger (28/12, Luca): there the stories are turned
   * by a tap on the sides. A finger more or less starts again from where the photograph is, or it would jump.
   */
  function moveOwn(event) {
    if (!own[at] || event.touches.length > 2 || (event.touches.length === 1 && !oneMoves(event))) {
      return;
    }
    event.preventDefault();
    var fingers = fingersOf(event.touches);
    if (!hold || hold.fingers.count !== fingers.count) {
      hold = { fingers: fingers, pose: own[at].pose, waiting: hold !== null && hold.waiting };
      tip.hidden = true;
      return;
    }
    own[at].pose = posed(hold.pose, hold.fingers, fingers);
    own[at].touched = true;
    if (!hold.waiting) {
      hold.waiting = true;
      var index = at;
      requestAnimationFrame(function () {
        if (hold) {
          hold.waiting = false;
        }
        if (own[index]) {
          paintOwn(index);
          made[index] = null;
          drawSoon();
        }
      });
    }
  }

  function letGo(event) {
    if (!event.touches.length) {
      hold = null;
    }
  }

  function photographs() {
    var asked = null;
    var listening = false;
    root.querySelectorAll("[data-yr-pick]").forEach(function (button) {
      button.addEventListener("click", function () {
        asked = button;
        pickedFor = at;
        field.click();
      });
    });
    root.querySelectorAll("[data-yr-drop]").forEach(function (button) {
      button.addEventListener("click", function () { removeOwn(at); });
    });
    field.addEventListener("change", function () {
      var file = field.files[0];
      var index = pickedFor;
      var button = asked;
      if (!file) {
        return;
      }
      readPhoto(file).then(function (image) {
        putOwn(index, image);
        if (!listening) {
          listening = true;
          root.classList.add("has-own");
          root.addEventListener("touchmove", moveOwn, { passive: false });
          root.addEventListener("touchend", letGo, { passive: true });
          root.addEventListener("touchcancel", letGo, { passive: true });
        }
      }).catch(function () { refused(button); });
      field.value = "";
    });
  }

  /** A photograph this phone cannot read: the button says so for a moment. */
  function refused(button) {
    var words = button.querySelector("span:last-child");
    var before = button.dataset.yrWords || words.textContent;
    button.dataset.yrWords = before;
    words.textContent = button.dataset.yrFailed;
    setTimeout(function () { words.textContent = before; }, 3000);
  }

  /* ---- the song ---- */

  /**
   * It starts with the stories, or at the first touch where a page may not play before one, and stops with the page. The
   * button tells what is heard, not what was asked. "ambient" is the iPhone's: under the athlete's own music, and silent with
   * the switch at the side of the phone.
   */
  function sing() {
    var song = root.querySelector("[data-yr-song]");
    var button = root.querySelector("[data-yr-sound]");
    if (!song || !button) {
      return;
    }
    var wanted = true;
    function session(type) {
      if (navigator.audioSession) {
        navigator.audioSession.type = type;
      }
    }
    function start() {
      if (wanted && song.paused && !document.hidden) {
        session("ambient");
        song.play().catch(function () {});
      }
    }
    function stop() {
      song.pause();
      session("auto");
    }
    function touched(event) {
      if (!button.contains(event.target)) {
        start();
      }
    }
    ["play", "pause"].forEach(function (name) {
      song.addEventListener(name, function () { button.setAttribute("aria-pressed", String(!song.paused)); });
    });
    button.addEventListener("click", function () {
      wanted = song.paused;
      if (wanted) {
        start();
      } else {
        stop();
      }
    });
    root.addEventListener("touchend", touched, { passive: true });
    root.addEventListener("click", touched);
    root.querySelector(".yr-close").addEventListener("click", function () { wanted = false; stop(); });
    document.addEventListener("visibilitychange", function () {
      if (document.hidden) {
        stop();
      } else if (root.isConnected) {
        start();
      }
    });
    window.addEventListener("pagehide", stop);
    button.hidden = false;
    start();
  }

  if (stories.length) {
    listen();
    sing();
    photographs();
    shareTheStories();
    root.classList.add("is-live");
    show(0);
  }
})();
