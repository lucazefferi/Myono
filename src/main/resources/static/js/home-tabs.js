/* ---------------------------------------------------------------------------
 * The tabs of the home (14/12, Luca: «Mock ok implementa tutto», and «metti scorrimento a dx e sx di bordo schermo che fa
 * scorrere le schede come carosello»).
 *
 * The server writes the open tab on <main> (data-home-tab) and the stylesheet does the rest: which part shows, the shape of
 * the lit tab and of the card under it. This script only:
 * - opens a tab without a new page, and keeps it in the address, so a reload or the home redrawn after a sync stays on it;
 * - moves between tabs with a finger from the edge of the screen, like a carousel;
 * - puts the frame (the line and the shadow of the open part) on the part, since its height is the content's;
 * - fetches the feed the first time its tab opens, and its pages and «Tutti / Seguiti» in place.
 * Without it every tab is a link to the home with that tab open.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  /** How close to the edge of the screen the carousel gesture starts. */
  var EDGE = 44;
  /** How far the finger must travel sideways, more than up or down, to change tab. */
  var TRAVEL = 60;

  /** The tab the finger reaches from the one open, or null at the ends: a swipe to the left goes forward. */
  function nextTab(tabs, open, dx) {
    var at = tabs.indexOf(open);
    if (at < 0) return null;
    var to = dx < 0 ? at + 1 : at - 1;
    return to >= 0 && to < tabs.length ? tabs[to] : null;
  }

  /** Whether a gesture that started at x0 on a screen this wide, and moved dx and dy, is a change of tab. */
  function isSwipe(x0, width, dx, dy) {
    var fromLeft = x0 <= EDGE && dx > 0;
    var fromRight = x0 >= width - EDGE && dx < 0;
    return (fromLeft || fromRight) && Math.abs(dx) >= TRAVEL && Math.abs(dx) >= 1.5 * Math.abs(dy);
  }

  /** The address of the home with this tab open, the rest of the query kept. */
  function addressOf(href, tab) {
    var url = new URL(href);
    url.searchParams.set('tab', tab);
    url.hash = '';
    return url.pathname + url.search;
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = { nextTab: nextTab, isSwipe: isSwipe, addressOf: addressOf, EDGE: EDGE, TRAVEL: TRAVEL };
    return;
  }

  var observer = null;

  function mainOf() {
    var nav = document.querySelector('[data-home-tabs]');
    return nav ? nav.closest('main') : null;
  }

  function tabNames(main) {
    return Array.prototype.map.call(main.querySelectorAll('.home-tab[data-tab]'), function (a) { return a.dataset.tab; });
  }

  /** The element that is the open part's card: the section, or the food's card inside its container. */
  function sheetOf(main, tab) {
    if (tab === 'alimentazione') return main.querySelector(':scope > #nutrition > .nutrition-today');
    return main.querySelector(':scope > [data-panel="' + tab + '"]');
  }

  function placeFrame(main) {
    var frame = main.querySelector(':scope > .home-tab-frame');
    var sheet = sheetOf(main, main.dataset.homeTab);
    if (!frame || !sheet) return;
    var m = main.getBoundingClientRect();
    var r = sheet.getBoundingClientRect();
    frame.style.top = (r.top - m.top) + 'px';
    frame.style.left = (r.left - m.left) + 'px';
    frame.style.width = r.width + 'px';
    frame.style.height = r.height + 'px';
    if (observer) {
      observer.disconnect();
      observer.observe(sheet);
    }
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
        placeFrame(main);
      })
      .catch(function () {
        // The link in the placeholder stays: it opens the home with the feed drawn by the server.
        delete body.dataset.feedLoading;
      });
  }

  function show(main, tab, from) {
    if (!tab || main.dataset.homeTab === tab) return;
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
    var lazy = tab === 'feed' && main.querySelector('#feed-body[data-feed-lazy]');
    if (lazy) loadFeed(main, lazy.dataset.feedSrc);
    var part = tab === 'alimentazione' ? main.querySelector(':scope > #nutrition') : main.querySelector(':scope > [data-panel="' + tab + '"]');
    if (part && from) {
      part.classList.remove('is-tab-arriving-left', 'is-tab-arriving-right');
      void part.offsetWidth;
      part.classList.add(from === 'left' ? 'is-tab-arriving-left' : 'is-tab-arriving-right');
      part.addEventListener('animationend', function done() {
        part.classList.remove('is-tab-arriving-left', 'is-tab-arriving-right');
        part.removeEventListener('animationend', done);
      });
    }
    placeFrame(main);
    var nav = main.querySelector('[data-home-tabs]');
    if (nav && nav.getBoundingClientRect().top < 0) {
      window.scrollTo({ top: window.scrollY + nav.getBoundingClientRect().top - 96, behavior: 'instant' });
    }
    // The modules that measured a part while it had no size measure it again.
    window.dispatchEvent(new Event('resize'));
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

  function start(root, page) {
    var main = mainOf();
    if (!main || !page) return;
    if (!observer && 'ResizeObserver' in window) {
      observer = new ResizeObserver(function () { var m = mainOf(); if (m) placeFrame(m); });
    }
    var wanted = tabOfTarget(main);
    if (wanted && wanted !== main.dataset.homeTab) show(main, wanted, null);
    if (main.dataset.homeTab === 'feed') {
      var lazy = main.querySelector('#feed-body[data-feed-lazy]');
      if (lazy) loadFeed(main, lazy.dataset.feedSrc);
    }
    placeFrame(main);
    page.ascolta(window, 'resize', function () { placeFrame(main); });
    if (document.fonts && document.fonts.ready) document.fonts.ready.then(function () { if (main.isConnected) placeFrame(main); });

    page.ascolta(document, 'click', function (event) {
      if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
      var target = event.target instanceof Element ? event.target : null;
      if (!target || !main.contains(target)) return;
      var tab = target.closest('.home-tab[data-tab]');
      if (tab) {
        event.preventDefault();
        var names = tabNames(main);
        var from = names.indexOf(tab.dataset.tab) > names.indexOf(main.dataset.homeTab) ? 'right' : 'left';
        show(main, tab.dataset.tab, from);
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
    page.ascolta(document, 'touchstart', function (event) {
      finger = null;
      var touch = event.touches && event.touches.length === 1 ? event.touches[0] : null;
      if (!touch || document.querySelector('dialog[open]')) return;
      var target = event.target instanceof Element ? event.target : null;
      if (!target || !main.contains(target) || target.closest('[data-carousel], .stories, input, textarea, select')) return;
      var width = window.innerWidth;
      if (touch.clientX > EDGE && touch.clientX < width - EDGE) return;
      finger = { x: touch.clientX, y: touch.clientY, width: width };
    }, { passive: true });
    page.ascolta(document, 'touchend', function (event) {
      if (!finger) return;
      var touch = event.changedTouches && event.changedTouches[0];
      var start0 = finger;
      finger = null;
      if (!touch) return;
      var dx = touch.clientX - start0.x;
      var dy = touch.clientY - start0.y;
      if (!isSwipe(start0.x, start0.width, dx, dy)) return;
      var to = nextTab(tabNames(main), main.dataset.homeTab, dx);
      if (!to) return;
      if (typeof window.myonoTic === 'function') window.myonoTic();
      show(main, to, dx < 0 ? 'right' : 'left');
    }, { passive: true });
    page.ascolta(document, 'touchcancel', function () { finger = null; }, { passive: true });
    page.ascolta(document, 'htmx:afterSwap', function () { placeFrame(main); });
  }

  if (window.myonoPagina) {
    start(document, window.myonoPagina);
    window.myonoPagina.quando(start);
  }
})();
