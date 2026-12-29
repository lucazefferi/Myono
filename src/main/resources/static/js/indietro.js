/* ---------------------------------------------------------------------------
 * «Indietro» porta alla pagina di prima (26/10).
 *
 * Luca: «se aprendo un valore premi indietro, anziché riportarmi al riepilogativo di tutte le voci di quel referto mi
 * rimanda all'elenco di tutti i referti, no! Anche in altre zone dell'App se premo indietro mi rimanda a due o tre pagine
 * prima anziché a quella precedente: indietro porta sempre alla pagina precedente nella logica del flusso».
 *
 * Fino a qui «Indietro» era un collegamento al padre della pagina, fisso nel template (fragments/back-link.html): la
 * pagina di un esame tornava sempre a /analisi, un'attività a /sessions, il peso alla home, da qualunque parte ci si
 * arrivasse. Il collegamento resta, ed e' la strada di chi arriva da un segnalibro, da una notifica o senza script; con lo
 * script, «Indietro» porta alla pagina vista prima in questa scheda, se c'e'.
 *
 * NON history.back(): la storia del browser ha anche le pagine dopo un invio (la stessa pagina, con il foglio che si
 * riapre) e, fra Home, Calendario e Chat, le pagine che cambiano senza ricaricare. Qui c'e' una pila nostra, in
 * sessionStorage (una per scheda, persa alla chiusura): ogni pagina che arriva si mette in cima, la stessa pagina di nuovo
 * (un salvataggio che torna li', un ricaricamento) non e' un passo, e una pagina che e' quella sotto la cima - «Indietro»,
 * o il tasto indietro del telefono - toglie la cima invece di aggiungersi, cosi' non si gira in tondo. L'indirizzo perde
 * l'ancora e il parametro che ha aperto un foglio (data-sheet-autoopen-drop): tornando, il foglio non si riapre.
 *
 * E LO SCORRIMENTO FRA GLI ESAMI (26/10, Luca: «scorrendo la pagina a dx e sx si passa da un valore al
 * successivo/precedente»). Sulla pagina di un esame il dito che scorre di lato tocca il collegamento dell'esame dopo
 * (verso sinistra) o di quello prima (verso destra), [data-lab-step]: un gesto e due collegamenti, la stessa strada.
 * Scorrere non e' un passo per «Indietro» (data-back-replaces): l'esame lascia il posto al prossimo nella pila, e dopo
 * dieci esami «Indietro» torna alla voce. Su quella pagina niente si trascina e niente scorre di lato, quindi il gesto
 * non litiga con un altro (src/main/resources/static/CLAUDE.md, «Due gesti su un dito solo»); e non parte dai bordi,
 * dove il telefono ha il suo «indietro».
 *
 * E DAL BORDO SINISTRO, VERSO DESTRA, SI TORNA INDIETRO (06/11, Luca: «Implementiamo anche la funzione di trascinare
 * bordo dello schermo verso dx per tornare indietro»). Dove porta lo decide «Indietro»: il collegamento della pagina se
 * c'e', che segue la pila; senza, la pagina sotto la cima della pila; senza nemmeno quella, il gesto non parte. Solo
 * nell'app su iPhone: la vista web di iOS non ha il gesto del sistema, Android lo ha già (il tasto indietro del telefono
 * torna nella storia), e nel browser il gesto è del browser - due sarebbero due passi indietro. Il segno (.edge-back, nel
 * layout) esce dal bordo seguendo il dito; non parte in un foglio aperto, su un elemento che si trascina (touch-action:
 * none) o sulla barra in basso, che ha il suo gesto. Ascolti passivi: lo scorrimento della pagina non si ferma mai.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var CHIAVE = 'myonoIndietro';
  /** «Indietro» of a page: the link of the inner pages, and the arrow of the pages that ask one thing at a time. */
  var INDIETRO = 'a.back-link, a[data-back]';
  /** Quante pagine si ricordano: abbastanza per tornare indietro a lungo, non tutte quelle di un pomeriggio. */
  var TETTO = 30;
  /** Quanto deve scorrere il dito, di lato, perche' sia un gesto e non un tocco. */
  var CORSA = 60;
  /** I bordi dello schermo, dove il telefono ha il suo gesto «indietro». */
  var BORDO = 24;

  /**
   * A page's address as the stack keeps it: path and parameters, without the anchor and without the sheets' own ones. One
   * slash at the start, always: «//example.org» followed as a link is another site.
   */
  function chiave(href, togli) {
    var url = new URL(href, 'https://myono.invalid');
    (togli || []).forEach(function (nome) { url.searchParams.delete(nome); });
    return url.pathname.replace(/^\/+/, '/') + url.search;
  }

  /** La pila dopo l'arrivo su una pagina. */
  function arriva(pila, pagina) {
    var nuova = pila.slice();
    var n = nuova.length;
    if (n && nuova[n - 1] === pagina) {
      return nuova;
    }
    if (n >= 2 && nuova[n - 2] === pagina) {
      nuova.pop();
      return nuova;
    }
    nuova.push(pagina);
    return nuova.length > TETTO ? nuova.slice(nuova.length - TETTO) : nuova;
  }

  /** La pila prima di un passo che sostituisce questa pagina invece di aggiungersi: lo scorrimento fra gli esami. */
  function sostituisci(pila, pagina) {
    return pila.length && pila[pila.length - 1] === pagina ? pila.slice(0, -1) : pila.slice();
  }

  /**
   * The stack before a link that goes back to a page as it should be reopened (16/12, «Indietro» from a plan's proposal,
   * which reopened the form at step 1: the page below on the stack is the form as first opened). The stack goes down to that
   * page, which takes the link's address, so the arrival is not a step and the one before stays where it was. A page the
   * athlete has not been on (28/12: «Che giorni puoi?» opened from the calendar) takes the place of this one only: written
   * over the page below, the arrow never came back to the calendar.
   */
  function tornaA(pila, pagina, destinazione) {
    var top = pila.length - 1;
    if (top < 0 || pila[top] !== pagina) {
      return pila.slice();
    }
    var path = destinazione.split('?')[0];
    var at = top - 1;
    while (at >= 0 && pila[at].split('?')[0] !== path) at--;
    return pila.slice(0, at < 0 ? top : at).concat(destinazione);
  }

  /**
   * Il gesto di un dito: «next» verso sinistra, «prev» verso destra, o nullo per un tocco, uno scorrimento in giu' (piu'
   * in verticale che di lato) o un gesto partito da un bordo.
   */
  function gesto(dx, dy, x0, larghezza) {
    if (Math.abs(dx) < CORSA || Math.abs(dx) < 1.5 * Math.abs(dy)) return null;
    if (x0 < BORDO || x0 > larghezza - BORDO) return null;
    return dx < 0 ? 'next' : 'prev';
  }

  /** Da quanto vicino al bordo sinistro parte il gesto «indietro»: il pollice lo prende di sbieco. */
  var BORDO_INDIETRO = 24;
  /** Quanto deve scorrere il dito verso destra perché, lasciato, torni indietro. */
  var CORSA_INDIETRO = 80;

  /**
   * Quanto del gesto «indietro» è fatto, da 0 a 1, o nullo se non è quel gesto: partito oltre il bordo sinistro, o più
   * in verticale che di lato (allora è la pagina che scorre). A 1, lasciato, si torna indietro.
   */
  function dalBordo(x0, dx, dy) {
    if (x0 > BORDO_INDIETRO || dx <= 0 || dx < 1.5 * Math.abs(dy)) return null;
    return Math.min(1, dx / CORSA_INDIETRO);
  }

  /** La pagina vista prima di questa, o nullo: allora «Indietro» segue il suo collegamento. */
  function precedente(pila, pagina) {
    var n = pila.length;
    return n >= 2 && pila[n - 1] === pagina ? pila[n - 2] : null;
  }

  /**
   * How many entries down that page is in the browser's history, by the names kept for them; 0 when it is not there. Only the
   * entries of the page in view are passed over: a form sent and come back to is two of the same page.
   */
  function entriesDown(entries, index, names, page) {
    var here = entries[index] && names[entries[index].key];
    for (var at = index - 1; at >= 0; at--) {
      var name = Object.prototype.hasOwnProperty.call(names, entries[at].key) ? names[entries[at].key] : null;
      if (name === page) return index - at;
      if (name === null || name !== here) return 0;
    }
    return 0;
  }

  /** The names of the entries still in the history, with this page's. */
  function named(entries, index, names, page) {
    var kept = {};
    entries.forEach(function (entry, at) {
      if (at === index) kept[entry.key] = page;
      else if (Object.prototype.hasOwnProperty.call(names, entry.key)) kept[entry.key] = names[entry.key];
    });
    return kept;
  }

  /** The stack after the page in view changed its address in place (a tab of the home): the top follows it. */
  function rinomina(pila, prima, dopo) {
    var n = pila.length;
    if (!n || pila[n - 1] !== prima) {
      return pila.slice();
    }
    var nuova = pila.slice();
    nuova[n - 1] = dopo;
    return nuova;
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = { chiave: chiave, arriva: arriva, precedente: precedente, sostituisci: sostituisci, gesto: gesto,
      dalBordo: dalBordo, tornaA: tornaA, rinomina: rinomina, entriesDown: entriesDown, named: named, TETTO: TETTO };
    return;
  }

  function leggi() {
    try {
      var salvata = JSON.parse(window.sessionStorage.getItem(CHIAVE) || '[]');
      return Array.isArray(salvata) ? salvata.filter(function (p) { return typeof p === 'string'; }) : [];
    } catch (e) {
      return [];
    }
  }

  function scrivi(pila) {
    try {
      window.sessionStorage.setItem(CHIAVE, JSON.stringify(pila));
    } catch (e) {
      // Senza sessionStorage (una finestra privata, la memoria piena) «Indietro» segue il suo collegamento.
    }
  }

  /** I parametri che aprono un foglio su questa pagina: li dice il server, sul foglio. */
  function deiFogli() {
    return Array.prototype.map.call(document.querySelectorAll('[data-sheet-autoopen-drop]'), function (foglio) {
      return foglio.getAttribute('data-sheet-autoopen-drop');
    });
  }

  function qui() {
    return chiave(window.location.href, deiFogli());
  }

  function registra() {
    scrivi(arriva(leggi(), qui()));
    nameThisEntry();
  }

  /** The browser's history as it tells it: the keys of the entries, and no address. */
  function browserHistory() {
    var navigation = window.navigation;
    return navigation && navigation.currentEntry ? { entries: navigation.entries(), index: navigation.currentEntry.index } : null;
  }

  function entryNames() {
    try {
      return JSON.parse(window.sessionStorage.getItem(CHIAVE + 'Entries') || '{}') || {};
    } catch (e) {
      return {};
    }
  }

  function nameThisEntry() {
    var at = browserHistory();
    if (!at) return;
    try {
      window.sessionStorage.setItem(CHIAVE + 'Entries', JSON.stringify(named(at.entries, at.index, entryNames(), qui())));
    } catch (e) {
      // Without it going back is a new entry, as in a browser that does not tell its history.
    }
  }

  // 16/12, Luca: back from a workout opened in «Attività recenti» landed on Alimentazione, the tab of the address the home
  // had arrived with. A page that rewrites its own address calls this with the address of before.
  window.myonoBackRename = function (prima) {
    scrivi(rinomina(leggi(), chiave(prima, deiFogli()), qui()));
    nameThisEntry();
  };

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', registra);
  } else {
    registra();
  }
  // A page the browser kept in memory comes back without loading: it is an arrival all the same.
  window.addEventListener('pageshow', function (event) {
    if (event.persisted) registra();
  });
  // Home, Calendario e Chat cambiano senza ricaricare: anche quelle sono pagine del flusso.
  if (window.myonoPagina) {
    window.myonoPagina.quando(registra);
  }

  // Un collegamento che sostituisce la pagina (l'esame prima e quello dopo): la pagina esce dalla pila prima di partire,
  // e quella nuova ne prende il posto, qui e nella storia del browser. Dice anche da che lato entrera' la pagina nuova.
  document.addEventListener('click', function (event) {
    var passo = event.target instanceof Element ? event.target.closest('a[data-back-replaces]') : null;
    if (!passo || event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey) {
      return;
    }
    scrivi(sostituisci(leggi(), qui()));
    var lato = passo.getAttribute('data-lab-step');
    try {
      if (lato) window.sessionStorage.setItem(CHIAVE + 'Lato', lato === 'next' ? 'right' : 'left');
    } catch (e) {
      // Senza, la pagina arriva senza scorrere: niente di rotto.
    }
    // E anche nella storia del browser: il gesto «indietro» del telefono, dopo dieci esami, torna alla voce.
    event.preventDefault();
    window.location.replace(passo.href);
  });

  // La pagina arrivata con un passo entra dal suo lato, con l'animazione delle pagine della barra (app.css).
  function entraDalLato() {
    var lato = null;
    try {
      lato = window.sessionStorage.getItem(CHIAVE + 'Lato');
      window.sessionStorage.removeItem(CHIAVE + 'Lato');
    } catch (e) {
      return;
    }
    var main = document.querySelector('main.app-shell');
    if (!lato || !main) return;
    main.setAttribute('data-arrive-from', lato);
    main.classList.add('is-arriving');
    var fine = function () {
      main.classList.remove('is-arriving');
      main.removeAttribute('data-arrive-from');
    };
    main.addEventListener('animationend', fine, { once: true });
    window.setTimeout(fine, 700);
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', entraDalLato);
  } else {
    entraDalLato();
  }

  // Il dito che scorre di lato tocca il passo di quel lato, se la pagina ne ha uno.
  var inizio = null;
  document.addEventListener('touchstart', function (event) {
    var dito = event.touches && event.touches.length === 1 ? event.touches[0] : null;
    inizio = dito && document.querySelector('[data-lab-step]') && !document.querySelector('dialog[open]')
      ? { x: dito.clientX, y: dito.clientY } : null;
  }, { passive: true });
  document.addEventListener('touchend', function (event) {
    var dito = event.changedTouches && event.changedTouches[0];
    if (!inizio || !dito) return;
    var verso = gesto(dito.clientX - inizio.x, dito.clientY - inizio.y, inizio.x, window.innerWidth);
    inizio = null;
    var passo = verso ? document.querySelector('[data-lab-step="' + verso + '"]') : null;
    if (passo) passo.click();
  }, { passive: true });

  // Dal bordo sinistro verso destra: si torna dove porta «Indietro» (06/11). Solo nell'app su iPhone (in testa al file).
  function suIPhone() {
    var capacitor = window.Capacitor;
    return !!(capacitor && typeof capacitor.isNativePlatform === 'function' && capacitor.isNativePlatform()
      && typeof capacitor.getPlatform === 'function' && capacitor.getPlatform() === 'ios');
  }

  /** Dove si torna: il collegamento «Indietro» della pagina, o la pagina sotto la cima della pila, o niente. */
  function versoDove() {
    var link = document.querySelector(INDIETRO);
    if (link) return function () { link.click(); };
    // The first screen of the setup: there is nothing before it, and the page below is the sign-in.
    if (document.querySelector('[data-back-ends]')) return null;
    var prima = precedente(leggi(), qui());
    return prima ? function () { goBackTo(prima); } : null;
  }

  /** Un elemento che il dito trascina (touch-action: none: le sedute dell'agenda, il microfono) ha già il suo gesto. */
  function siTrascina(elemento) {
    for (var el = elemento, n = 0; el instanceof Element && n < 8; el = el.parentElement, n++) {
      if (window.getComputedStyle(el).touchAction === 'none') return true;
    }
    return false;
  }

  var bordo = null;
  var segnoIndietro = null;
  function lasciaIlBordo() {
    if (segnoIndietro) {
      segnoIndietro.classList.remove('is-pulling', 'is-ready');
      segnoIndietro.style.setProperty('--corsa', '0');
    }
    bordo = null;
  }
  document.addEventListener('touchstart', function (event) {
    bordo = null;
    var dito = event.touches && event.touches.length === 1 ? event.touches[0] : null;
    if (!dito || dito.clientX > BORDO_INDIETRO || !suIPhone()) return;
    var target = event.target instanceof Element ? event.target : null;
    // On the home the edges change tab (home-tabs.js, 14/12): there the edge is the carousel, not «back».
    // In the stories of the year (year-recap.js, 27/12) it is the story before: answered here too, it would leave the page.
    if (document.querySelector('dialog[open]') || (target && target.closest('.bottom-bar, .actions-bar'))
        || siTrascina(target) || document.querySelector('[data-home-tabs], [data-yr]')) return;
    var vai = versoDove();
    segnoIndietro = segnoIndietro || document.querySelector('.edge-back');
    if (!vai || !segnoIndietro) return;
    bordo = { x: dito.clientX, y: dito.clientY, vai: vai, corsa: 0 };
    segnoIndietro.style.setProperty('--dove', dito.clientY + 'px');
  }, { passive: true });
  document.addEventListener('touchmove', function (event) {
    var dito = event.touches && event.touches[0];
    if (!bordo || !dito) return;
    if (event.touches.length > 1) { lasciaIlBordo(); return; }
    var corsa = dalBordo(bordo.x, dito.clientX - bordo.x, dito.clientY - bordo.y);
    if (corsa === null) {
      // Il dito è andato più in giù che di lato: è la pagina che scorre. Il segno rientra, il gesto è finito.
      if (Math.abs(dito.clientY - bordo.y) > 12) lasciaIlBordo();
      return;
    }
    if (corsa >= 1 && bordo.corsa < 1 && typeof window.myonoTic === 'function') window.myonoTic();
    bordo.corsa = corsa;
    segnoIndietro.classList.add('is-pulling');
    segnoIndietro.classList.toggle('is-ready', corsa >= 1);
    segnoIndietro.style.setProperty('--corsa', String(corsa));
  }, { passive: true });
  document.addEventListener('touchend', function () {
    var vai = bordo && bordo.corsa >= 1 ? bordo.vai : null;
    lasciaIlBordo();
    if (vai) vai();
  }, { passive: true });
  document.addEventListener('touchcancel', lasciaIlBordo, { passive: true });

  /**
   * To the page of before: through the browser's history where it is below, or Android's «back» after the arrow brought up
   * again the page just left (28/12). Where the browser does not tell what is below, a new entry as always.
   */
  function goBackTo(page, href) {
    var at = browserHistory();
    var down = at ? entriesDown(at.entries, at.index, entryNames(), page) : 0;
    if (down) {
      window.history.go(-down);
    } else {
      window.location.assign(href || page);
    }
  }

  document.addEventListener('click', function (event) {
    var link = event.target instanceof Element ? event.target.closest(INDIETRO + ', a[data-back-exact]') : null;
    if (!link || event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey) {
      return;
    }
    // A link that knows the way back better than the stack (data-back-exact) is followed as written.
    if (link.hasAttribute('data-back-exact')) {
      event.preventDefault();
      scrivi(tornaA(leggi(), qui(), chiave(link.href)));
      goBackTo(chiave(link.href), link.href);
      return;
    }
    var prima = precedente(leggi(), qui());
    if (prima) {
      event.preventDefault();
      goBackTo(prima);
    }
  });
})();
