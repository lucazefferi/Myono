/*
 * A carousel (12/12, the plan's proposal; 13/12 also the large muscle map): a track that snaps a slide at a time, the swipe
 * being the browser's own. The script only keeps the head, the arrows and the dots on the slide in view, from the words each
 * slide carries (data-title, data-count), and tells the box when the slide changes ('carousel-change'), so that what
 * belongs to one slide can close. Loaded by every page that has one; a box is set up once, also when HTMX brings it.
 */
(function () {
  'use strict';

  function carousel(box) {
    if (box.hasAttribute('data-carousel-ready')) {
      return;
    }
    box.setAttribute('data-carousel-ready', '');
    var track = box.querySelector('[data-carousel-track]');
    var slides = Array.prototype.slice.call(track.children);
    var dots = box.querySelectorAll('.plan-carousel-dots > span');
    var title = box.querySelector('[data-carousel-title]');
    var count = box.querySelector('[data-carousel-count]');
    var prev = box.querySelector('[data-carousel-prev]');
    var next = box.querySelector('[data-carousel-next]');
    var shown = 0;

    function at() {
      return Math.max(0, Math.min(slides.length - 1, Math.round(track.scrollLeft / Math.max(1, track.clientWidth))));
    }

    function paint() {
      var i = at();
      if (i !== shown) {
        box.dispatchEvent(new CustomEvent('carousel-change', { bubbles: true }));
      }
      shown = i;
      title.textContent = slides[i].getAttribute('data-title');
      count.textContent = slides[i].getAttribute('data-count');
      prev.classList.toggle('is-off', i === 0);
      next.classList.toggle('is-off', i === slides.length - 1);
      Array.prototype.forEach.call(dots, function (dot, k) {
        dot.classList.toggle('is-on', k === i);
      });
    }

    function go(step) {
      var i = Math.max(0, Math.min(slides.length - 1, at() + step));
      track.scrollTo({ left: i * track.clientWidth, behavior: 'smooth' });
    }

    track.addEventListener('scroll', paint, { passive: true });
    prev.addEventListener('click', function () { go(-1); });
    next.addEventListener('click', function () { go(1); });
    paint();
  }

  function scan(root) {
    (root.querySelectorAll ? root : document).querySelectorAll('[data-carousel]').forEach(carousel);
  }

  scan(document);
  document.addEventListener('htmx:load', function (event) { scan(event.target); });
})();
