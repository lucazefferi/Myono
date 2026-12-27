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
  var LOGO_W = 336;
  var LOGO_RATIO = 312 / 1800;
  /** Other apps put their own commands over the first and the last strip of a story: nothing is written there. */
  var TOP = 184;
  var BOTTOM = 1720;
  /** The photograph has at least this much to itself, under the logo or under what stands there. */
  var AIR = 64;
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
  function placeFor(width, bodyHeight, topHeight) {
    var under = TOP + LOGO_W * LOGO_RATIO + AIR;
    var room = BOTTOM - under - (topHeight ? AIR : 0);
    var scale = Math.min((W - 2 * MARGIN) / width, room / (bodyHeight + topHeight));
    return { scale: scale, x: MARGIN, body: BOTTOM - bodyHeight * scale, top: under };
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

  if (typeof module === "object" && module.exports) {
    module.exports = { swipe: swipe, placeFor: placeFor, plain: plain, through: through, W: W, MARGIN: MARGIN, TOP: TOP, BOTTOM: BOTTOM };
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
    clearTimeout(looking);
    looking = setTimeout(function () {
      if (window.myonoImmagine) {
        picture(at).catch(function () {});
      }
    }, LOOKED_AT);
  }

  /** The photograph of the story to come is asked for before it is seen, or the page would turn on an empty ground. */
  function wakeThePhoto(index) {
    var photo = stories[index] && stories[index].querySelector(".yr-photo");
    if (photo) {
      photo.loading = "eager";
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
      finger = event.touches.length === 1 ? { x: event.touches[0].clientX, y: event.touches[0].clientY } : null;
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

  /** The logo is what says whose picture this is, in somebody else's story: without it there is no picture. */
  function logoReady() {
    return loaded("/img/myono-story.png");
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

  /** The photograph as .yr-scene has it, dark at the top for the logo, under the words, and behind what stands on top. */
  function drawScene(c, photo, colours, body, top) {
    if (photo) {
      c.globalAlpha = 0.9;
      c.drawImage(photo, 0, 0, W, H);
      var tint = c.createLinearGradient(0, 0, W, 0);
      tint.addColorStop(0, colours.detail);
      tint.addColorStop(1, colours.accent);
      c.globalAlpha = 0.5;
      c.globalCompositeOperation = "color";
      c.fillStyle = tint;
      c.fillRect(0, 0, W, H);
      c.globalCompositeOperation = "source-over";
      c.globalAlpha = 1;
    }
    var ground = colours.ground;
    shade(c, 0, 400, [[0, through(ground, 0.8)], [1, through(ground, 0)]]);
    if (top) {
      shade(c, top.y - 130, top.y + top.h + 130, [[0, through(ground, 0)], [0.25, through(ground, 0.64)],
        [0.75, through(ground, 0.64)], [1, through(ground, 0)]]);
    }
    shade(c, body - 340, H, [[0, through(ground, 0)], [360 / (H - body + 340), through(ground, 0.72)], [0.75, through(ground, 0.92)], [1, ground]]);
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
  function draw(logo, photo, body, top, colours) {
    var canvas = document.createElement("canvas");
    canvas.width = W;
    canvas.height = H;
    var c = canvas.getContext("2d");
    c.fillStyle = colours.ground;
    c.fillRect(0, 0, W, H);
    var place = placeFor(body.w, body.h, top ? top.h : 0);
    drawScene(c, photo, colours, place.body, top && { y: place.top, h: top.h * place.scale });
    c.drawImage(logo, MARGIN, TOP, LOGO_W, LOGO_W * LOGO_RATIO);

    c.font = "500 40px " + colours.face;
    c.fillStyle = colours.ink;
    c.textAlign = "right";
    c.fillText(root.dataset.yrTitle || "", W - MARGIN, TOP + LOGO_W * LOGO_RATIO / 2 + 14);
    c.textAlign = "left";

    if (top) {
      drawPart(c, top, { x: place.x, y: place.top, scale: place.scale }, colours);
    }
    drawPart(c, body, { x: place.x, y: place.body, scale: place.scale }, colours);
    return canvas;
  }

  /** The photograph once it is there; a story without it is still worth sharing. */
  function photoOf(story) {
    var photo = story.querySelector(".yr-photo");
    if (!photo) {
      return Promise.resolve(null);
    }
    photo.loading = "eager";
    return photo.decode().then(function () { return photo; }, function () { return null; });
  }

  /** The part with its drawings ready. */
  function drawn(part) {
    return part && Promise.all(part.drawings).then(function (drawings) { return Object.assign(part, { drawings: drawings }); });
  }

  function makePicture(index) {
    var story = stories[index];
    return Promise.all([logoReady(), lettersReady(), photoOf(story)]).then(function (ready) {
      var parts = [".yr-body", ".yr-top"].map(function (name) {
        var part = story.querySelector(name);
        return part && measured(part);
      });
      if (!parts[0]) {
        throw new Error("the story is not on the screen");
      }
      return Promise.all(parts.map(drawn)).then(function (whole) {
        return new Promise(function (resolve, reject) {
          draw(ready[0], ready[2], whole[0], whole[1], palette()).toBlob(function (blob) {
            if (blob) {
              var name = (root.dataset.yrFile || "myono.jpg").replace(".jpg", "-" + (index + 1) + ".jpg");
              resolve(new File([blob], name, { type: "image/jpeg" }));
            } else {
              reject(new Error("no picture"));
            }
          }, "image/jpeg", 0.92);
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
      made[index] = makePicture(index);
      made[index].catch(function () { made[index] = null; });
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

  if (stories.length) {
    listen();
    shareTheStories();
    root.classList.add("is-live");
    show(0);
  }
})();
