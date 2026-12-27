/*
 * «Il tuo 2026» (/resoconto/anno): one story at a time, and the picture of the year to share.
 *
 * The server writes every word and every number, and without this script the stories are all in the page, one under the
 * other. Here one is shown at a time: tapped on its two sides, swiped, or with the arrow keys. Nothing moves by itself: a
 * story lasts as long as it is read. The picture is drawn on the phone from the numbers of the closing story and goes out
 * through story.js (window.myonoImmagine), the one road an image has out of the app.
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
  var GAP = 24;
  var LOGO_W = 336;
  var LOGO_RATIO = 312 / 1800;
  /** Other apps put their own commands over the first and the last strip of a story: nothing is written there. */
  var TOP = 184;
  var BOTTOM = 1720;
  var MOST_FIGURES = 4;

  /** 1 for the next story, -1 for the one before, 0 for a tap or for a finger that goes down more than sideways. */
  function swipe(dx, dy) {
    if (Math.abs(dx) < SWIPE || Math.abs(dx) < 1.5 * Math.abs(dy)) {
      return 0;
    }
    return dx < 0 ? 1 : -1;
  }

  /** «Il tuo 2026» in two lines: the words, and the year that is drawn large. A title without a year is all words. */
  function titleOf(text) {
    var parts = /^(.*?)\s*(\d{4})$/.exec(text.trim());
    return parts ? { words: parts[1], year: parts[2] } : { words: text.trim(), year: "" };
  }

  /**
   * Where the figures go, from the top of their area: the whole width for one or two, two by two for four, and with three
   * the first one wide, so that no corner stays empty.
   */
  function tilesFor(count) {
    var full = W - 2 * MARGIN;
    var half = (full - GAP) / 2;
    var tall = count === 1 ? 480 : 360;
    var tiles = [];
    var x = 0;
    var y = 0;
    for (var i = 0; i < count; i++) {
      var wide = count <= 2 || (count === 3 && i === 0);
      tiles.push({ x: MARGIN + x, y: y, w: wide ? full : half, h: tall });
      if (wide || x > 0) {
        x = 0;
        y += tall + GAP;
      } else {
        x = half + GAP;
      }
    }
    return tiles;
  }

  if (typeof module === "object" && module.exports) {
    module.exports = { swipe: swipe, titleOf: titleOf, tilesFor: tilesFor, W: W, MARGIN: MARGIN };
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
  var share = root.querySelector("[data-yr-share]");
  var at = 0;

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
    if (share && stories[at].contains(share)) {
      picture().catch(function () {});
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

  /**
   * The colours of the athlete's palette as the browser resolves them: read as written, a token can still be a color-mix(),
   * and a canvas that does not know one keeps the colour of before without a word.
   */
  function palette() {
    var probe = document.createElement("span");
    root.appendChild(probe);
    function token(name) {
      probe.style.color = "var(" + name + ")";
      return window.getComputedStyle(probe).color;
    }
    var colours = {
      ground: token("--bg"), tile: token("--surface"), line: token("--line"),
      ink: token("--ink"), soft: token("--mut"), accent: token("--accent-text"),
      face: window.getComputedStyle(root).fontFamily
    };
    probe.remove();
    return colours;
  }

  function figures() {
    return Array.prototype.slice.call(root.querySelectorAll("[data-yr-figure]"), 0, MOST_FIGURES).map(function (figure) {
      return { label: figure.dataset.label || "", value: figure.dataset.value || "" };
    });
  }

  /** The logo is what says whose picture this is, in somebody else's story: without it there is no picture. */
  function logoReady() {
    return new Promise(function (resolve, reject) {
      var logo = new Image();
      logo.addEventListener("load", function () { resolve(logo); });
      logo.addEventListener("error", reject);
      logo.src = "/img/myono-story.png";
    });
  }

  /** Without the two weights loaded the canvas would write with the system's font, and nothing would say so. */
  function lettersReady() {
    return document.fonts
      ? Promise.all([document.fonts.load("400 48px Jost"), document.fonts.load("500 48px Jost")])
      : Promise.resolve();
  }

  /** Sets the font at `most`, or at the smaller size that fits the room: a year of walking has long numbers. */
  function fit(c, text, weight, most, room, face) {
    c.font = weight + " " + most + "px " + face;
    var size = Math.min(most, Math.floor(most * room / Math.max(1, c.measureText(text).width)));
    c.font = weight + " " + size + "px " + face;
    return size;
  }

  function heightOf(c, text) {
    return c.measureText(text).actualBoundingBoxAscent;
  }

  /** Writes with the ink on the margin: a large «2» starts well after its own origin, and stood in from the line above. */
  function write(c, text, x, y, colour) {
    c.fillStyle = colour;
    c.fillText(text, x + c.measureText(text).actualBoundingBoxLeft, y);
  }

  function drawTile(c, tile, top, figure, colours, alone) {
    var y = top + tile.y;
    var wide = tile.w > W / 2;
    var room = tile.w - 80;
    c.beginPath();
    c.moveTo(tile.x + 40, y);
    c.arcTo(tile.x + tile.w, y, tile.x + tile.w, y + tile.h, 40);
    c.arcTo(tile.x + tile.w, y + tile.h, tile.x, y + tile.h, 40);
    c.arcTo(tile.x, y + tile.h, tile.x, y, 40);
    c.arcTo(tile.x, y, tile.x + tile.w, y, 40);
    c.closePath();
    c.fillStyle = colours.tile;
    c.fill();
    c.strokeStyle = colours.line;
    c.lineWidth = 2;
    c.stroke();

    var labelSize = fit(c, figure.label, 400, alone ? 64 : 48, room, colours.face);
    fit(c, figure.value, 500, alone ? 304 : wide ? 208 : 144, room, colours.face);
    var tall = heightOf(c, figure.value);
    var base = y + (tile.h + tall - labelSize - 24) / 2;
    write(c, figure.value, tile.x + 40, base, colours.ink);
    c.font = "400 " + labelSize + "px " + colours.face;
    write(c, figure.label, tile.x + 40, base + 24 + labelSize, colours.soft);
  }

  /** The ground is painted first and all over: a JPEG has no transparency, and what is left empty comes out black. */
  function draw(logo) {
    var canvas = document.createElement("canvas");
    canvas.width = W;
    canvas.height = H;
    var c = canvas.getContext("2d");
    var colours = palette();
    c.fillStyle = colours.ground;
    c.fillRect(0, 0, W, H);
    c.drawImage(logo, MARGIN, TOP, LOGO_W, LOGO_W * LOGO_RATIO);

    var title = titleOf(root.dataset.yrTitle || "");
    var room = W - 2 * MARGIN;
    var numbers = figures();
    var tiles = tilesFor(numbers.length);
    var last = tiles[tiles.length - 1];
    var tilesTall = last ? last.y + last.h : 0;

    var wordsSize = fit(c, title.words, 500, title.year ? 128 : 200, room, colours.face);
    var wordsTall = heightOf(c, title.words);
    var yearSize = title.year ? fit(c, title.year, 500, 480, room, colours.face) : 0;
    var yearTall = title.year ? heightOf(c, title.year) : 0;
    var under = title.year ? 56 : 0;
    var from = TOP + LOGO_W * LOGO_RATIO;
    var y = from + Math.max(64, (BOTTOM - from - wordsTall - under - yearTall - 88 - tilesTall) / 2);

    y += wordsTall;
    c.font = "500 " + wordsSize + "px " + colours.face;
    write(c, title.words, MARGIN, y, colours.ink);
    if (title.year) {
      y += under + yearTall;
      c.font = "500 " + yearSize + "px " + colours.face;
      write(c, title.year, MARGIN, y, colours.accent);
    }
    tiles.forEach(function (tile, i) {
      drawTile(c, tile, y + 88, numbers[i], colours, tiles.length === 1);
    });
    return canvas;
  }

  function makePicture() {
    return Promise.all([logoReady(), lettersReady()]).then(function (ready) {
      return new Promise(function (resolve, reject) {
        draw(ready[0]).toBlob(function (blob) {
          if (blob) {
            resolve(new File([blob], root.dataset.yrFile || "myono.jpg", { type: "image/jpeg" }));
          } else {
            reject(new Error("no picture"));
          }
        }, "image/jpeg", 0.92);
      });
    });
  }

  var made = null;

  /**
   * Drawn when the closing story arrives and kept: Safari opens its sheet only while the tap is still fresh, and a picture
   * drawn after the tap comes too late. One that failed is drawn again at the next tap.
   */
  function picture() {
    if (!made) {
      made = makePicture();
      made.catch(function () { made = null; });
    }
    return made;
  }

  /** Where nothing can share a picture, a computer, the button saves it and says so (data-yr-save). */
  function shareTheYear() {
    var way = window.myonoImmagine;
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
      if (way.can()) {
        way.share(share, picture);
      } else {
        way.save(share, picture);
      }
    });
  }

  if (stories.length) {
    listen();
    shareTheYear();
    root.classList.add("is-live");
    show(0);
  }
})();
