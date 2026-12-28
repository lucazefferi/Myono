/* ---------------------------------------------------------------------------
 * The tabs of the home, a carousel the browser scrolls (14/12 night, Davide: «il carosello fa schifo, non è fluido e non
 * permette di scorrere a dx e sx. Quello della settimana va bene fallo identico»).
 *
 * The server draws every part, one slide each in a track (data-home-track), and writes the open tab on <main>
 * (data-home-tab). The gesture is the browser's: the track scrolls sideways with scroll-snap, like the week strip. This
 * script only:
 * - turns the track on (has-carousel) and puts it on the open tab;
 * - keeps the track as tall as the part in view, so a short part does not leave the height of a long one under it;
 * - follows which part is in view: the lit tab, the address (a reload or the home redrawn stays on it);
 * - scrolls the track to a tab touched in the row, or to a part touched in the bottom bar (Vetro, 22/12: the bar holds the
 *   parts of the home), and lights that cell;
 * - fetches the feed at once where the server did not draw it, and its pages and «Tutti / Seguiti» in place.
 * Without it every tab is a link to the home with that tab open.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  /** How close to a slide the track must be to count as resting on it, as a share of a step. */
  var SNAP = 0.02;
  /** How long after the last scroll the track is taken as still, where the browser does not say «scrollend». */
  var QUIET_MS = 140;
  /** Where the top of a part goes when the page was scrolled past it: under the top bar. */
  var UNDER_THE_BAR = 96;

  /** The slide nearest to a scroll position. */
  function nearest(left, step, count) {
    if (!(step > 0)) return 0;
    return Math.max(0, Math.min(count - 1, Math.round(left / step)));
  }

  /** Whether a scroll position rests on a slide. */
  function resting(left, step) {
    if (!(step > 0)) return true;
    var at = left / step;
    return Math.abs(at - Math.round(at)) < SNAP;
  }

  /**
   * The words of the address that open a sheet or a fold of one tab (DashboardController.homeTab): another tab drops them, or
   * «Indietro» brought back «Pasto» with the keyboard open over Alimentazione (16/12).
   */
  var PICKS_A_TAB = ['pasto', 'obiettivi', 'settimana', 'correggi', 'seduta', 'foglio', 'aggiungi', 'week', 'inserisci', 'dati'];

  /** The address of the home with this tab open, the rest of the query kept. */
  function addressOf(href, tab) {
    var url = new URL(href);
    PICKS_A_TAB.forEach(function (name) { url.searchParams.delete(name); });
    url.searchParams.set('tab', tab);
    url.hash = '';
    return url.pathname + url.search;
  }

  /**
   * True when a link of the bottom bar points at the page already shown, with no query of its own: on the home that is the
   * home icon, which brings the athlete back to «Oggi» (15/12, Luca: «L'icona home non rimanda più alla home page»).
   */
  function pointsHere(href, current) {
    var to = new URL(href, current);
    var here = new URL(current);
    return to.origin === here.origin && to.pathname === here.pathname && !to.search;
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = { nearest: nearest, resting: resting, addressOf: addressOf, pointsHere: pointsHere, SNAP: SNAP };
    return;
  }

  var observer = null;
  var still = window.matchMedia ? window.matchMedia('(prefers-reduced-motion: reduce)') : null;

  function mainOf() {
    var nav = document.querySelector('[data-home-tabs]');
    return nav ? nav.closest('main') : null;
  }

  function slidesOf(track) {
    return Array.prototype.slice.call(track.querySelectorAll(':scope > .home-slide'));
  }

  /** The distance between two slides: a width and a gap. */
  function stepOf(track) {
    var slides = slidesOf(track);
    if (slides.length > 1) return slides[1].offsetLeft - slides[0].offsetLeft;
    return track.clientWidth;
  }

  /** The track as tall as the slides given: the taller one while two are in view. */
  function fit(track, indexes) {
    var slides = slidesOf(track);
    var tall = 0;
    indexes.forEach(function (i) { if (slides[i]) tall = Math.max(tall, slides[i].offsetHeight); });
    if (!tall) return;
    var style = window.getComputedStyle(track);
    var pad = parseFloat(style.paddingTop) + parseFloat(style.paddingBottom);
    track.style.height = (style.boxSizing === 'border-box' ? tall + pad : tall) + 'px';
  }

  function loadFeed(main, track, src) {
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
      })
      .catch(function () {
        // The link in the placeholder stays: it opens the home with the feed drawn by the server.
        delete body.dataset.feedLoading;
      });
  }

  /** Lights the cell of the bottom bar that names this part (Vetro), and puts the others out. */
  function light(tab) {
    document.querySelectorAll('.bottom-bar [data-home-part]').forEach(function (cell) {
      var on = cell.dataset.homePart === tab;
      cell.classList.toggle('is-on', on);
      // The home cell keeps saying «this page»; a part says «here» only while it is the one in view.
      if (!cell.classList.contains('bar-part')) return;
      if (on) cell.setAttribute('aria-current', 'location'); else cell.removeAttribute('aria-current');
    });
  }

  /** Shows a tab as the open one: the page, the row and the bottom bar. */
  function mark(main, tab) {
    main.dataset.homeTab = tab;
    light(tab);
    main.querySelectorAll('.home-tab[data-tab]').forEach(function (a) {
      var on = a.dataset.tab === tab;
      a.classList.toggle('is-on', on);
      if (on) a.setAttribute('aria-current', 'page'); else a.removeAttribute('aria-current');
    });
  }

  /** Makes a tab the open one, in the address too. */
  function open(main, tab) {
    mark(main, tab);
    var before = window.location.href;
    try {
      window.history.replaceState(window.history.state, '', addressOf(window.location.href, tab));
    } catch (e) {
      // The address stays as it was: a reload opens the tab it names.
    }
    // «Indietro» from a page opened here comes back to this tab, not to the address the home arrived with.
    if (typeof window.myonoBackRename === 'function') window.myonoBackRename(before);
  }

  /** The part that holds what the address points at: a sheet the server sent open, an anchor. */
  function tabOfTarget(main) {
    if (window.location.hash.length <= 1) return null;
    var target = null;
    try { target = main.querySelector(window.location.hash); } catch (e) { target = null; }
    var slide = target ? target.closest('.home-slide') : null;
    return slide ? slide.dataset.slide : null;
  }

  /**
   * The tab under a touch that landed on the track over the row of tabs: the track covers the tabs that are not lit, and it
   * takes the finger so that the phone scrolls it. Where two tabs overlap the one on top wins: the lit one, else the one
   * further left.
   */
  function tabUnder(main, track, target, x, y) {
    if (!track.contains(target) || target.closest('[data-panel] a, [data-panel] button, #nutrition a, #nutrition button')) return null;
    var nav = main.querySelector('[data-home-tabs]');
    var row = nav ? nav.getBoundingClientRect() : null;
    if (!row || y < row.top || y > row.bottom) return null;
    var tabs = Array.prototype.slice.call(main.querySelectorAll('.home-tab[data-tab]'));
    var inside = function (a) { var r = a.getBoundingClientRect(); return x >= r.left && x <= r.right; };
    var lit = tabs.filter(function (a) { return a.classList.contains('is-on'); })[0];
    if (lit && inside(lit)) return lit;
    return tabs.filter(inside)[0] || null;
  }

  function start(root, page) {
    var main = mainOf();
    var track = main ? main.querySelector('[data-home-track]') : null;
    if (!track || !page) return;
    var slides = slidesOf(track);
    var names = slides.map(function (slide) { return slide.dataset.slide; });
    var wanted = tabOfTarget(main) || main.dataset.homeTab;
    var at = Math.max(0, names.indexOf(wanted));
    main.classList.add('has-carousel');
    track.scrollLeft = at * stepOf(track);
    // The row too: a home asked for ahead was drawn with «Oggi» lit, and app.js names the part it opens on (23/12).
    if (names[at] !== main.dataset.homeTab) open(main, names[at]);
    else mark(main, names[at]);
    fit(track, [at]);

    var timer = 0;
    // The step is read once and again on a resize: read on every scroll event it forced a style recalculation each time
    // (15/12, «Android lo scorrimento è ancora pessimo»).
    var step = stepOf(track);
    /** Tells app.js which part leaves and which settles in view: the one that leaves is held, the other plays. */
    function announce(from, to) {
      document.dispatchEvent(new CustomEvent('home-part-change', { detail: { from: slides[from], to: slides[to] } }));
    }
    function sliding(on) {
      if (main.classList.contains('is-sliding') !== on) main.classList.toggle('is-sliding', on);
    }
    function settle() {
      window.clearTimeout(timer);
      timer = 0;
      var to = nearest(track.scrollLeft, step, names.length);
      sliding(false);
      fit(track, [to]);
      if (to === at) return;
      announce(at, to);
      at = to;
      open(main, names[to]);
      if (typeof window.myonoTic === 'function') window.myonoTic();
      // From down the page the new part starts at its top, under the bar.
      var top = track.getBoundingClientRect().top;
      if (top < 0) window.scrollTo({ top: window.scrollY + top + parseFloat(window.getComputedStyle(track).paddingTop) - UNDER_THE_BAR, behavior: 'instant' });
      // The modules that measured a part while it was beside the page measure it again.
      window.dispatchEvent(new Event('resize'));
    }

    // 15/12, Luca: «Continua a scattare i fascicoli 2 e 4». The track kept its height while it slides: a scroll-snap box that
    // changes size under the finger is snapped again by WebKit, and the tall parts (the feed, the workouts) jumped back.
    // And the class is written only when it changes: classList.add rewrites the attribute even when the class is there,
    // and every scroll event restyled the whole home.
    page.ascolta(track, 'scroll', function () {
      if (!(step > 0)) step = stepOf(track);
      if (resting(track.scrollLeft, step) && nearest(track.scrollLeft, step, names.length) === at) {
        sliding(false);
        return;
      }
      sliding(true);
      window.clearTimeout(timer);
      timer = window.setTimeout(quiet, QUIET_MS);
    }, { passive: true });
    // Where «scrollend» does not come, a quiet track counts as settled only on a slide: a finger held half way is still
    // sliding, and settling there lit the icon and shrank the track under two parts.
    function quiet() {
      if (resting(track.scrollLeft, step)) settle();
      else timer = window.setTimeout(quiet, QUIET_MS);
    }
    page.ascolta(track, 'scrollend', settle);

    if ('ResizeObserver' in window) {
      if (observer) observer.disconnect();
      var queued = false;
      observer = new ResizeObserver(function () {
        if (queued) return;
        queued = true;
        window.requestAnimationFrame(function () {
          queued = false;
          if (track.isConnected && !main.classList.contains('is-sliding')) fit(track, [at]);
        });
      });
      slides.forEach(function (slide) { observer.observe(slide); });
    }
    page.ascolta(window, 'resize', function () {
      if (main.classList.contains('is-sliding')) return;
      step = stepOf(track);
      track.scrollLeft = at * step;
      fit(track, [at]);
    });

    var lazy = main.querySelector('#feed-body[data-feed-lazy]');
    if (lazy) loadFeed(main, track, lazy.dataset.feedSrc);

    // A part touched in the bottom bar (Vetro) scrolls the track to it, like its tab in the row. In capture: app.js would
    // take the same click as a page to fetch and swap in.
    page.ascolta(document, 'click', function (event) {
      if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
      var target = event.target instanceof Element ? event.target : null;
      var cell = target && target.closest('.bottom-bar .bar-part[data-home-part]');
      var to = cell ? names.indexOf(cell.dataset.homePart) : -1;
      if (to < 0 || !track.isConnected) return;
      event.preventDefault();
      if (window.scrollY > 0) window.scrollTo({ top: 0, left: 0, behavior: 'instant' });
      if (to !== at) track.scrollTo({ left: to * stepOf(track), behavior: still && still.matches ? 'instant' : 'smooth' });
    }, true);

    // The home icon of the bar, on the home, goes back to «Oggi»: app.js scrolls the page to the top and stops there.
    page.ascolta(document, 'click', function (event) {
      var target = event.target instanceof Element ? event.target : null;
      var icon = target && target.closest('.bottom-bar a[href]');
      if (!icon || !track.isConnected || !pointsHere(icon.href, window.location.href)) return;
      var today = Math.max(0, names.indexOf('oggi'));
      if (at === today) return;
      announce(at, today);
      at = today;
      window.clearTimeout(timer);
      sliding(false);
      track.scrollTo({ left: today * stepOf(track), behavior: 'instant' });
      open(main, names[today]);
      fit(track, [today]);
    });

    page.ascolta(document, 'click', function (event) {
      if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
      var target = event.target instanceof Element ? event.target : null;
      if (!target || !main.contains(target)) return;
      var tab = target.closest('.home-tab[data-tab]') || tabUnder(main, track, target, event.clientX, event.clientY);
      if (tab) {
        event.preventDefault();
        var to = names.indexOf(tab.dataset.tab);
        if (to < 0 || to === at) return;
        track.scrollTo({ left: to * stepOf(track), behavior: still && still.matches ? 'instant' : 'smooth' });
        return;
      }
      var link = target.closest('#feed-body a[data-feed-link], #feed-body .pager a[href]');
      if (link) {
        event.preventDefault();
        var url = new URL(link.href);
        var src = '/feed?vista=' + encodeURIComponent(url.searchParams.get('vista') || 'tutti')
          + (url.searchParams.get('pagina') ? '&pagina=' + encodeURIComponent(url.searchParams.get('pagina')) : '');
        try { window.history.replaceState(window.history.state, '', url.pathname + url.search); } catch (e) { /* kept */ }
        loadFeed(main, track, src);
      }
    });
  }

  if (window.myonoPagina) {
    start(document, window.myonoPagina);
    window.myonoPagina.quando(start);
  }
})();

/* ---------------------------------------------------------------------------
 * The guide to the first plan (28/12, fragments/home-notices #guida-piano): finds «Piano» on this screen - a cell of the bar in
 * Vetro, a tab in Bento - and tells the sheet where it is, so that the veil opens there and the words point at it.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";
  if (typeof document !== 'object') return;

  function place() {
    var guide = document.querySelector('dialog[data-plan-guide]');
    if (!guide || !guide.open) return;
    var spot = Array.prototype.find.call(
      document.querySelectorAll('.bottom-bar [data-home-part="piano"], .home-tabs [data-tab="piano"]'),
      function (one) { return one.getClientRects().length > 0; });
    guide.classList.toggle('has-spot', !!spot);
    if (!spot) return;
    var box = spot.getBoundingClientRect();
    guide.style.setProperty('--spot-x', (box.left + box.width / 2) + 'px');
    guide.style.setProperty('--spot-y', (box.top + box.height / 2) + 'px');
    guide.classList.toggle('is-low', box.top > window.innerHeight / 2);
  }

  window.addEventListener('resize', place);
  window.addEventListener('load', place);
  if (window.myonoPagina) window.myonoPagina.quando(place);
  place();
})();
