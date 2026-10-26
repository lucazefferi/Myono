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
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var CHIAVE = 'hybrxIndietro';
  /** Quante pagine si ricordano: abbastanza per tornare indietro a lungo, non tutte quelle di un pomeriggio. */
  var TETTO = 30;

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

  /** La pagina vista prima di questa, o nullo: allora «Indietro» segue il suo collegamento. */
  function precedente(pila, pagina) {
    var n = pila.length;
    return n >= 2 && pila[n - 1] === pagina ? pila[n - 2] : null;
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = { chiave: chiave, arriva: arriva, precedente: precedente, TETTO: TETTO };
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
