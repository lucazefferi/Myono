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
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var CHIAVE = 'hybrxIndietro';
  /** Quante pagine si ricordano: abbastanza per tornare indietro a lungo, non tutte quelle di un pomeriggio. */
  var TETTO = 30;
  /** Quanto deve scorrere il dito, di lato, perche' sia un gesto e non un tocco. */
  var CORSA = 60;
  /** I bordi dello schermo, dove il telefono ha il suo gesto «indietro». */
  var BORDO = 24;

  /** L'indirizzo di una pagina come si ricorda: percorso e parametri, senza l'ancora e senza quelli dei fogli. */
  function chiave(href, togli) {
    var url = new URL(href, 'https://hybrx.invalid');
    (togli || []).forEach(function (nome) { url.searchParams.delete(nome); });
    return url.pathname + url.search;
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
   * Il gesto di un dito: «next» verso sinistra, «prev» verso destra, o nullo per un tocco, uno scorrimento in giu' (piu'
   * in verticale che di lato) o un gesto partito da un bordo.
   */
  function gesto(dx, dy, x0, larghezza) {
    if (Math.abs(dx) < CORSA || Math.abs(dx) < 1.5 * Math.abs(dy)) return null;
    if (x0 < BORDO || x0 > larghezza - BORDO) return null;
    return dx < 0 ? 'next' : 'prev';
  }

  /** La pagina vista prima di questa, o nullo: allora «Indietro» segue il suo collegamento. */
  function precedente(pila, pagina) {
    var n = pila.length;
    return n >= 2 && pila[n - 1] === pagina ? pila[n - 2] : null;
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = { chiave: chiave, arriva: arriva, precedente: precedente, sostituisci: sostituisci, gesto: gesto,
      TETTO: TETTO };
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
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', registra);
  } else {
    registra();
  }
  // Home, Calendario e Chat cambiano senza ricaricare: anche quelle sono pagine del flusso.
  if (window.hybrxPagina) {
    window.hybrxPagina.quando(registra);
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

  document.addEventListener('click', function (event) {
    var link = event.target instanceof Element ? event.target.closest('a.back-link') : null;
    if (!link || event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey) {
      return;
    }
    var prima = precedente(leggi(), qui());
    if (prima) {
      event.preventDefault();
      window.location.assign(prima);
    }
  });
})();
