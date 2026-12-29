/* ---------------------------------------------------------------------------
 * While somebody writes a meal the whole of «Alimentazione» stands between the header and the keys (29/12).
 *
 * Davide, with a video from an iPhone: «Deve sempre aprire con box testo sopra tastiera [...] la schermata completa deve stare in
 * una inquadratura». The first answer lifted the box above the keys with `position: fixed` over a page that still scrolled: it
 * covered the rings, left a hole where it had been, and past the foot of the folder it was gone (`clip-path` cuts what is fixed
 * inside it). Now nothing is lifted: the FRAME - calories, rings, box - is made as tall as what the keys leave, everything under
 * it goes, and the page has nothing to scroll. The box is the last piece of the frame, so it stands just above «Fatto», which
 * stands just above the keys (app.js, «Fatto» sopra la tastiera).
 *
 * IT ALWAYS FITS. `data-writing-meal` on the root says how much gives way (app.css, WRITING A MEAL), one step at a time until the
 * frame is no taller than the room: 0 the figures closer together, 1 the title too, 2 the rings as a line of figures, 3 no rings.
 *
 * TWO KINDS OF KEYBOARD. In a browser it covers the page, and only the visual viewport says so; in the apps it shortens the page
 * itself. Where the keys begin covers both.
 *
 * BEFORE THE KEYBOARD IS UP the frame is already as short as it will be, more or less: a phone that sees the field at the foot of
 * the screen scrolls the page on its own to show it. Only under a finger: a page that opens on the field by itself may get no
 * keyboard, and there it waits for the keys.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  /** «Fatto», 44 points, with eight above and eight below, and eight more under the box. */
  var ABOVE_THE_KEYS = 68;
  /** A viewport shorter than the screen by this much has a keyboard under it: the measure of «Fatto». */
  var KEYBOARD_MIN = 120;
  /** How much of the screen a keyboard takes, until the one of this phone has said so: 36-40% on the phones measured. */
  var KEYBOARD_SHARE = 0.38;
  /** A keyboard not up by then is not coming: a real one is attached, and the page goes back. */
  var NOT_COMING_MS = 1200;
  /** The frame waits this long before going back: a tap on its own arrow takes the focus first, and the arrow must still be there. */
  var LEAVING_MS = 250;
  /** The last step of what gives way. */
  var TIGHTEST = 3;

  function hasKeyboard(screen, view) {
    return view.height < screen - KEYBOARD_MIN;
  }

  /** Where the keys begin, from the top of the page. `page` is the height of the page's own viewport, `rising` until it is left,
   *  `last` how tall the keyboard was the last time. */
  function keysTop(screen, view, page, rising, last) {
    return Math.round(rising && !hasKeyboard(screen, view) ? screen - (last || screen * KEYBOARD_SHARE)
        : Math.min(page, view.offsetTop + view.height));
  }

  /** Whether the page goes back. `focused` and `left` are when the field was entered and left; left is null while writing. */
  function goesBack(now, focused, left, keyboard) {
    if (left === null) return !keyboard && now - focused >= NOT_COMING_MS;
    return now - left >= (keyboard ? NOT_COMING_MS : LEAVING_MS);
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = { keysTop: keysTop, goesBack: goesBack, hasKeyboard: hasKeyboard };
    return;
  }

  var view = window.visualViewport;
  if (!view || !window.matchMedia || !window.matchMedia('(pointer: coarse)').matches) return;

  var FIELD = '.nutrition-frame [name="meal"]';
  var WRITING = 'data-writing-meal';
  var root = document.documentElement;
  var screen = root.clientHeight;
  var width = window.innerWidth;
  var frame = null;
  var focused = 0;
  var left = null;
  var before = 0;
  var last = 0;

  function touched() {
    return !navigator.userActivation || navigator.userActivation.isActive;
  }

  function writing() {
    var field = document.activeElement;
    return field && field.matches && field.matches(FIELD) ? field : null;
  }

  function scrollTo(top) {
    if (window.scrollY !== top) window.scrollTo({ top: top, left: 0, behavior: 'instant' });
  }

  /** The height of the screen is taken when nobody is writing anywhere, and again when the phone is turned. */
  function measure() {
    if (window.innerWidth !== width) {
      width = window.innerWidth;
      screen = 0;
    }
    if (!hasKeyboard(screen, view)) screen = Math.max(screen, root.clientHeight);
  }

  function begin(field) {
    frame = field.closest('.nutrition-frame');
    before = window.scrollY;
  }

  function end() {
    root.removeAttribute(WRITING);
    frame.style.removeProperty('--writing');
    if (frame.isConnected) scrollTo(before);
    frame = null;
  }

  /** One step of what gives way after the other, until the frame fits above the keys; then as tall as the room. */
  function fit(keys) {
    var room = 0;
    for (var step = 0; step <= TIGHTEST; step++) {
      frame.style.removeProperty('--writing');
      root.setAttribute(WRITING, String(step));
      scrollTo(0);
      room = Math.round(keys - ABOVE_THE_KEYS - frame.getBoundingClientRect().top);
      if (frame.offsetHeight <= room) break;
    }
    frame.style.setProperty('--writing', room + 'px');
  }

  function follow() {
    measure();
    // A meal sent redraws the card: the frame it had is gone with it.
    if (frame && !frame.isConnected) end();
    var field = writing();
    var keyboard = hasKeyboard(screen, view);
    if (!frame && field && keyboard) begin(field);
    if (!frame) return;
    if (goesBack(Date.now(), focused, left, keyboard)) {
      end();
      return;
    }
    var keys = keysTop(screen, view, root.clientHeight, left === null, last);
    if (keyboard) last = screen - keys;
    fit(keys);
  }

  document.addEventListener('focusin', function (event) {
    if (!event.target.matches || !event.target.matches(FIELD)) return;
    left = null;
    focused = Date.now();
    if (!frame && touched()) begin(event.target);
    follow();
    window.setTimeout(follow, NOT_COMING_MS + 20);
  });

  document.addEventListener('focusout', function (event) {
    if (!frame || !frame.contains(event.target)) return;
    left = Date.now();
    window.setTimeout(follow, LEAVING_MS + 20);
    window.setTimeout(follow, NOT_COMING_MS + 20);
  });

  // A line more in the box: what is over it gives way.
  document.addEventListener('input', function (event) {
    if (frame && event.target.matches && event.target.matches(FIELD)) window.setTimeout(follow, 0);
  });

  view.addEventListener('resize', follow);
  view.addEventListener('scroll', follow);
  window.addEventListener('resize', follow);
})();
