/* ---------------------------------------------------------------------------
 * The box of the meal stands above the keyboard while somebody writes in it, and nothing else on the page moves (29/12).
 *
 * Davide, with a video of «Alimentazione» on an iPhone: «Deve sempre aprire con box testo sopra tastiera». Until then the PAGE
 * was scrolled to bring the box up: it jumped back to the figures, the box ended behind the keys, and it showed only once
 * something was typed. Now the box leaves its place (`.meal-slot`, which keeps its height) and stands just above «Fatto», which
 * stands just above the keys (app.js, «Fatto» sopra la tastiera); when the keyboard goes it is back above the bar.
 *
 * TWO KINDS OF KEYBOARD. In a browser it covers the page, and only the visual viewport says so; in the apps it shortens the page
 * itself. The distance from the foot of the page covers both. The frame is as tall as the screen (app.css, ONE VIEW): it is told
 * the height the screen had, or it would shrink with the page while somebody writes.
 *
 * BEFORE THE KEYBOARD IS UP the box is already where it will be, more or less: a phone that sees the field at the foot of the
 * screen scrolls the page on its own to show it. Only under a finger: a page that opens on the field by itself may get no keyboard,
 * and the box would go up and down for nothing. There it waits for the keys.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  /** «Fatto», 44 points, with eight above and eight below. */
  var ABOVE_THE_KEYS = 60;
  /** A viewport shorter than the screen by this much has a keyboard under it: the measure of «Fatto». */
  var KEYBOARD_MIN = 120;
  /** How much of the screen a keyboard takes, until it says so itself: 36-40% on the phones measured. */
  var KEYBOARD_SHARE = 0.4;
  /** A keyboard not up by then is not coming: a real one is attached, and the box goes back. */
  var NOT_COMING_MS = 1200;
  /** The box waits this long before going back: a tap on its own arrow takes the focus first, and the arrow must still be there. */
  var LEAVING_MS = 250;
  /** For how long the page is kept where it was while the keyboard comes up. */
  var STILL_MS = 1000;

  function hasKeyboard(screen, view) {
    return view.height < screen - KEYBOARD_MIN;
  }

  /** How far from the foot of the page the box stands. `page` is the height of the page's own viewport, `rising` until it is left. */
  function lift(screen, view, page, rising) {
    var keys = rising && !hasKeyboard(screen, view) ? page - screen * KEYBOARD_SHARE : view.offsetTop + view.height;
    return Math.max(ABOVE_THE_KEYS, Math.round(page - keys + ABOVE_THE_KEYS));
  }

  /** Whether the box goes back to its place. `focused` and `left` are when it was entered and left; left is null while writing. */
  function goesBack(now, focused, left, keyboard) {
    if (left === null) return !keyboard && now - focused >= NOT_COMING_MS;
    return now - left >= (keyboard ? NOT_COMING_MS : LEAVING_MS);
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = { lift: lift, goesBack: goesBack, hasKeyboard: hasKeyboard };
    return;
  }

  var view = window.visualViewport;
  if (!view || !window.matchMedia || !window.matchMedia('(pointer: coarse)').matches) return;

  var FIELD = '.meal-slot [name="meal"]';
  var root = document.documentElement;
  var screen = root.clientHeight;
  var width = window.innerWidth;
  var box = null;
  var focused = 0;
  var left = null;
  var stay = 0;

  function touched() {
    return !navigator.userActivation || navigator.userActivation.isActive;
  }

  function writing() {
    var field = document.activeElement;
    return field && field.matches && field.matches(FIELD) ? field : null;
  }

  /** The height of the screen is taken when nobody is writing anywhere, and again when the phone is turned. */
  function measure() {
    if (window.innerWidth !== width) {
      width = window.innerWidth;
      screen = 0;
    }
    if (!hasKeyboard(screen, view)) screen = Math.max(screen, root.clientHeight);
  }

  function raise(field) {
    box = field.closest('.meal-log');
    var slot = box.parentElement;
    slot.style.height = slot.offsetHeight + 'px';
    slot.parentElement.style.setProperty('--screen', screen + 'px');
    stay = window.scrollY;
    box.classList.add('is-raised');
  }

  function putBack() {
    var slot = box.parentElement;
    box.classList.remove('is-raised');
    slot.style.height = '';
    slot.parentElement.style.removeProperty('--screen');
    box = null;
  }

  function follow() {
    measure();
    // A meal sent redraws the card: the box it held is gone with it.
    if (box && !box.isConnected) box = null;
    var field = writing();
    var keyboard = hasKeyboard(screen, view);
    if (!box && field && keyboard) raise(field);
    if (!box) return;
    if (goesBack(Date.now(), focused, left, keyboard)) {
      putBack();
      return;
    }
    var place = box.parentElement.getBoundingClientRect();
    box.style.setProperty('--raised-left', place.left + 'px');
    box.style.setProperty('--raised-width', place.width + 'px');
    box.style.setProperty('--raised-foot', lift(screen, view, root.clientHeight, left === null) + 'px');
    if (field && Date.now() - focused < STILL_MS && window.scrollY !== stay) {
      window.scrollTo({ top: stay, left: 0, behavior: 'instant' });
    }
  }

  document.addEventListener('focusin', function (event) {
    if (!event.target.matches || !event.target.matches(FIELD)) return;
    left = null;
    focused = Date.now();
    if (!box && touched()) raise(event.target);
    follow();
    window.setTimeout(follow, NOT_COMING_MS + 20);
  });

  document.addEventListener('focusout', function (event) {
    if (!box || !box.contains(event.target)) return;
    left = Date.now();
    window.setTimeout(follow, LEAVING_MS + 20);
    window.setTimeout(follow, NOT_COMING_MS + 20);
  });

  view.addEventListener('resize', follow);
  view.addEventListener('scroll', follow);
  window.addEventListener('resize', follow);
})();
