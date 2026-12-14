/* ---------------------------------------------------------------------------
 * The tabs of the home, a carousel (14/12, Luca: «Mock ok implementa tutto», then «Le pagine devono essere tutte già
 * caricate e scorrere come un carosello [...] si devono vedere contemporaneamente le schede mentre scorrono e tocco anche
 * non da bordo schermo»).
 *
 * The server draws every part and writes the open tab on <main> (data-home-tab); the stylesheet cuts each card to its tab.
 * This script:
 * - puts the parts side by side (has-carousel): the open one in the page, the others beside it at its top;
 * - lets a finger anywhere on a card drag them all sideways, and settles on the nearest when it lifts;
 * - slides to a tab touched in the row, and keeps the tab in the address, so a reload or the home redrawn stays on it;
 * - sizes the frame (the line and the shadow) of each part, since its height is the content's;
 * - fetches the feed at once where the server did not draw it, and its pages and «Tutti / Seguiti» in place.
 * Without it every tab is a link to the home with that tab open.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  /** How far a finger moves before the gesture is a drag or a scroll. */
  var SLOP = 10;
  /** The share of the width a drag must pass to change tab when the finger lifts slowly. */
  var SHARE = 0.25;
  /** The speed, in points per millisecond, that changes tab however short the drag. */
  var FLICK = 0.35;
  /** The points between two cards side by side. */
  var GAP = 16;
  /** Where a part that slides in starts when the page is scrolled past the row: under the top bar. */
  var UNDER_THE_BAR = 96;

  /** What a movement of dx and dy is: 'x' a drag of the cards, 'y' a scroll of the page, null not yet. */
  function intentOf(dx, dy) {
    var ax = Math.abs(dx);
    var ay = Math.abs(dy);
    if (ax < SLOP && ay < SLOP) return null;
    return ax > 1.2 * ay ? 'x' : 'y';
  }

  /** The tab the cards settle on when the finger lifts: the next past a quarter or on a flick, never past the ends. */
  function settleTo(at, count, dx, width, speed) {
    var to = at;
    if (dx < 0 && (dx <= -width * SHARE || speed <= -FLICK)) to = at + 1;
    else if (dx > 0 && (dx >= width * SHARE || speed >= FLICK)) to = at - 1;
    return Math.max(0, Math.min(count - 1, to));
  }

  /** The drag as the cards follow it: a third of it past the first and the last, where there is nothing to show. */
  function resisted(dx, at, count) {
    if ((at === 0 && dx > 0) || (at === count - 1 && dx < 0)) return dx / 3;
    return dx;
  }

  /** The address of the home with this tab open, the rest of the query kept. */
  function addressOf(href, tab) {
    var url = new URL(href);
    url.searchParams.set('tab', tab);
    url.hash = '';
    return url.pathname + url.search;
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = { intentOf: intentOf, settleTo: settleTo, resisted: resisted, addressOf: addressOf,
      SLOP: SLOP, SHARE: SHARE, FLICK: FLICK };
    return;
  }

  /** Where a gesture is someone else's: a carousel, a chart under the finger, a field, a row to drag. */
  var NOT_OURS = '[data-carousel], [data-chart-touch], .stories, input, textarea, select, [contenteditable], '
    + '[data-row-grip], .agenda-item, dialog';

  var observer = null;
  var still = window.matchMedia ? window.matchMedia('(prefers-reduced-motion: reduce)') : null;

  function mainOf() {
    var nav = document.querySelector('[data-home-tabs]');
    return nav ? nav.closest('main') : null;
  }

  function tabNames(main) {
    return Array.prototype.map.call(main.querySelectorAll('.home-tab[data-tab]'), function (a) { return a.dataset.tab; });
  }

  /** The part of a tab: a child of <main>. */
  function paneOf(main, tab) {
    if (tab === 'alimentazione') return main.querySelector(':scope > #nutrition');
    return main.querySelector(':scope > [data-panel="' + tab + '"]');
  }

  /** The card of a tab: the part itself, or the food's card inside its container. */
  function sheetOf(main, tab) {
    if (tab === 'alimentazione') return main.querySelector(':scope > #nutrition > .nutrition-today');
    return paneOf(main, tab);
  }

  function frameOf(main, tab) {
    return main.querySelector(':scope > .home-tab-frame[data-for="' + tab + '"]');
  }

  /** Lays the parts side by side around the open one, and sizes the frames. Offsets are not moved by a transform. */
  function layout(main) {
    var names = tabNames(main);
    var open = main.dataset.homeTab;
    var at = names.indexOf(open);
    var pane = paneOf(main, open);
    if (at < 0 || !pane) return;
    main.style.setProperty('--tab-i', String(at));
    names.forEach(function (tab, i) {
      var part = paneOf(main, tab);
      var frame = frameOf(main, tab);
      var sheet = sheetOf(main, tab);
      if (part) {
        part.style.setProperty('--pane-i', String(i));
        part.classList.toggle('is-open', tab === open);
      }
      if (frame) {
        frame.style.setProperty('--pane-i', String(i));
        frame.classList.toggle('is-open', tab === open);
        if (sheet) frame.style.height = sheet.offsetHeight + 'px';
      }
    });
    main.style.setProperty('--pane-top', pane.offsetTop + 'px');
    main.style.setProperty('--pane-left', pane.offsetLeft + 'px');
    main.style.setProperty('--pane-width', pane.offsetWidth + 'px');
  }

  /** Where the parts beside the open one stand while they slide: at its top, or under the bar if the page is scrolled past it. */
  function placeTheSides(main) {
    var top = main.querySelector(':scope > .is-open');
    if (!top) return 0;
    var visible = UNDER_THE_BAR - main.getBoundingClientRect().top;
    var shift = Math.max(0, visible - top.offsetTop);
    main.style.setProperty('--side-top', (top.offsetTop + shift) + 'px');
    return shift;
  }

  function watch(main) {
    if (!('ResizeObserver' in window)) return;
    if (observer) observer.disconnect();
    var queued = false;
    observer = new ResizeObserver(function () {
      if (queued) return;
      queued = true;
      window.requestAnimationFrame(function () {
        queued = false;
        if (main.isConnected && !main.classList.contains('is-sliding')) layout(main);
      });
    });
    tabNames(main).forEach(function (tab) {
      var sheet = sheetOf(main, tab);
      if (sheet) observer.observe(sheet);
    });
  }

  function loadFeed(main, src) {
    var body = main.querySelector('#feed-body');
    if (!body || body.dataset.feedLoading) return;
    body.dataset.feedLoading = 'true';
    window.fetch(src, { credentials: 'same-origin', headers: { 'HX-Request': 'true' } })
      .then(function (answer) {
        if (!answer.ok) throw new Error('feed ' + answer.status);
        return answer.text();
      })
      .then(function (html) {
        var holder = document.createElement('div');
        holder.innerHTML = html.trim();
        var fresh = holder.querySelector('#feed-body');
        if (!fresh || !body.isConnected) return;
        body.replaceWith(fresh);
        if (window.htmx) window.htmx.process(fresh);
        layout(main);
      })
      .catch(function () {
        // The link in the placeholder stays: it opens the home with the feed drawn by the server.
        delete body.dataset.feedLoading;
      });
  }

  /** Makes a tab the open one: the row, the address, the part in the page. */
  function open(main, tab) {
    main.dataset.homeTab = tab;
    main.querySelectorAll('.home-tab[data-tab]').forEach(function (a) {
      var on = a.dataset.tab === tab;
      a.classList.toggle('is-on', on);
      if (on) a.setAttribute('aria-current', 'page'); else a.removeAttribute('aria-current');
    });
    try {
      window.history.replaceState(window.history.state, '', addressOf(window.location.href, tab));
    } catch (e) {
      // The address stays as it was: a reload opens the tab it names.
    }
    layout(main);
    // The modules that measured a part while it was beside the page measure it again.
    window.dispatchEvent(new Event('resize'));
  }

  /** Slides the cards to a tab and opens it; shift is how far below the part's top the sides were shown. */
  function slideTo(main, tab, shift) {
    var names = tabNames(main);
    var to = names.indexOf(tab);
    if (to < 0) return;
    var done = false;
    function finish() {
      if (done) return;
      done = true;
      var changed = tab !== main.dataset.homeTab;
      if (changed) open(main, tab);
      main.classList.remove('is-settling', 'is-sliding');
      main.style.setProperty('--drag', '0px');
      main.style.removeProperty('--side-top');
      if (changed && shift > 0) {
        var pane = paneOf(main, tab);
        if (pane) window.scrollTo({ top: window.scrollY + pane.getBoundingClientRect().top - UNDER_THE_BAR, behavior: 'instant' });
      }
    }
    if (still && still.matches) {
      main.style.setProperty('--tab-i', String(to));
      finish();
      return;
    }
    main.classList.add('is-sliding', 'is-settling');
    main.style.setProperty('--tab-i', String(to));
    main.style.setProperty('--drag', '0px');
    var target = paneOf(main, tab);
    if (target) {
      target.addEventListener('transitionend', function ended(event) {
        if (event.target !== target || event.propertyName !== 'transform') return;
        target.removeEventListener('transitionend', ended);
        finish();
      });
    }
    window.setTimeout(finish, 420);
  }

  /** The part that holds what the address points at, or a sheet the server sent open. */
  function tabOfTarget(main) {
    var target = null;
    if (window.location.hash.length > 1) {
      try { target = main.querySelector(window.location.hash); } catch (e) { target = null; }
    }
    if (!target) return null;
    if (target.closest('#nutrition')) return 'alimentazione';
    var part = target.closest('[data-panel]');
    return part ? part.dataset.panel : null;
  }

  /** Whether something between the finger and the card scrolls sideways itself. */
  function scrollsSideways(from, pane) {
    for (var el = from; el && el !== pane; el = el.parentElement) {
      var style = window.getComputedStyle(el);
      if ((style.overflowX === 'auto' || style.overflowX === 'scroll') && el.scrollWidth > el.clientWidth) return true;
    }
    return false;
  }

  /** After a drag the click that follows the lift is eaten; the next touch or a moment disarms it. */
  function swallowNextClick() {
    function eat(event) {
      event.preventDefault();
      event.stopPropagation();
      disarm();
    }
    function disarm() {
      document.removeEventListener('click', eat, true);
      document.removeEventListener('pointerdown', disarm, true);
    }
    document.addEventListener('click', eat, true);
    document.addEventListener('pointerdown', disarm, true);
    window.setTimeout(disarm, 400);
  }

  function start(root, page) {
    var main = mainOf();
    if (!main || !page) return;
    main.classList.add('has-carousel');
    var wanted = tabOfTarget(main);
    if (wanted && wanted !== main.dataset.homeTab) open(main, wanted);
    layout(main);
    watch(main);
    var lazy = main.querySelector('#feed-body[data-feed-lazy]');
    if (lazy) loadFeed(main, lazy.dataset.feedSrc);
    page.ascolta(window, 'resize', function () { if (!main.classList.contains('is-sliding')) layout(main); });
    if (document.fonts && document.fonts.ready) document.fonts.ready.then(function () { if (main.isConnected) layout(main); });

    page.ascolta(document, 'click', function (event) {
      if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
      var target = event.target instanceof Element ? event.target : null;
      if (!target || !main.contains(target)) return;
      var tab = target.closest('.home-tab[data-tab]');
      if (tab) {
        event.preventDefault();
        if (tab.dataset.tab !== main.dataset.homeTab && !main.classList.contains('is-settling')) {
          slideTo(main, tab.dataset.tab, 0);
        }
        return;
      }
      var link = target.closest('#feed-body a[data-feed-link], #feed-body .pager a[href]');
      if (link) {
        event.preventDefault();
        var url = new URL(link.href);
        var src = '/feed?vista=' + encodeURIComponent(url.searchParams.get('vista') || 'tutti')
          + (url.searchParams.get('pagina') ? '&pagina=' + encodeURIComponent(url.searchParams.get('pagina')) : '');
        try { window.history.replaceState(window.history.state, '', url.pathname + url.search); } catch (e) { /* kept */ }
        loadFeed(main, src);
      }
    });

    var finger = null;
    page.ascolta(document, 'pointerdown', function (event) {
      finger = null;
      if (event.pointerType === 'mouse' || !event.isPrimary || main.classList.contains('is-settling')) return;
      if (document.querySelector('dialog[open]')) return;
      var target = event.target instanceof Element ? event.target : null;
      var pane = target && main.contains(target) ? target.closest('.has-carousel > [data-panel], .has-carousel > #nutrition') : null;
      if (!pane || target.closest(NOT_OURS) || scrollsSideways(target, pane)) return;
      finger = { id: event.pointerId, x: event.clientX, y: event.clientY, pane: pane, dragging: false,
        at: tabNames(main).indexOf(main.dataset.homeTab), count: tabNames(main).length, width: pane.offsetWidth,
        shift: 0, samples: [{ x: event.clientX, t: event.timeStamp }] };
    });
    page.ascolta(document, 'pointermove', function (event) {
      if (!finger || event.pointerId !== finger.id) return;
      var dx = event.clientX - finger.x;
      var dy = event.clientY - finger.y;
      if (!finger.dragging) {
        var intent = intentOf(dx, dy);
        if (!intent) return;
        if (intent === 'y') { finger = null; return; }
        finger.dragging = true;
        finger.shift = placeTheSides(main);
        main.classList.add('is-sliding');
        try { finger.pane.setPointerCapture(event.pointerId); } catch (e) { /* the moves still come to the document */ }
      }
      main.style.setProperty('--drag', resisted(dx, finger.at, finger.count) + 'px');
      finger.samples.push({ x: event.clientX, t: event.timeStamp });
      while (finger.samples.length > 2 && event.timeStamp - finger.samples[0].t > 100) finger.samples.shift();
    });
    page.ascolta(document, 'pointerup', function (event) {
      if (!finger || event.pointerId !== finger.id) return;
      var gesture = finger;
      finger = null;
      if (!gesture.dragging) return;
      swallowNextClick();
      var first = gesture.samples[0];
      var elapsed = Math.max(1, event.timeStamp - first.t);
      var speed = (event.clientX - first.x) / elapsed;
      var names = tabNames(main);
      var to = settleTo(gesture.at, gesture.count, event.clientX - gesture.x, gesture.width, speed);
      if (to !== gesture.at && typeof window.myonoTic === 'function') window.myonoTic();
      slideTo(main, names[to], gesture.shift);
    });
    page.ascolta(document, 'pointercancel', function (event) {
      if (!finger || event.pointerId !== finger.id) return;
      var gesture = finger;
      finger = null;
      if (gesture.dragging) slideTo(main, main.dataset.homeTab, 0);
    });
    page.ascolta(document, 'htmx:afterSwap', function () { if (main.isConnected) { layout(main); watch(main); } });
  }

  if (window.myonoPagina) {
    start(document, window.myonoPagina);
    window.myonoPagina.quando(start);
  }
})();
