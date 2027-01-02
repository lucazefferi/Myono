/* ---------------------------------------------------------------------------
 * Il vetro liquido della barra in basso (02/12; la lente `#vetro-liquido` in layout.html, e `#vetro-capsula` per le due capsule di
 * Vetro dal 28/12; le regole in app.css).
 *
 * Un filtro SVG dietro a un elemento (`backdrop-filter: url(...)`) lo disegna solo Chromium - Chrome, Edge, la WebView
 * dell'app Android. WebKit (Safari, l'app iPhone, anche Chrome su iPhone) accetta la regola e non disegna niente, e la
 * barra resterebbe senza vetro: lì resta la sfocatura. Si chiede al nome del motore, una volta: `CSS.supports` dice di sì
 * anche dove il disegno non c'è.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var agent = navigator.userAgent || '';
  var chromium = /(Chrome|Chromium|Edg)\//.test(agent) && !/(CriOS|EdgiOS|FxiOS)/.test(agent);
  if (chromium) document.documentElement.classList.add('has-liquid-glass');
})();


/* ---------------------------------------------------------------------------
 * Le pagine che arrivano senza ricaricare.
 *
 * Dal 01/10 Home, Calendario e Chat si passano dall'una all'altra senza ricaricare la pagina (Luca:
 * «quando si sposta ricarica la pagina, NO! Animazione fluida senza ricaricamenti»): la barra in basso
 * resta la stessa e cambia solo il contenuto (vedi «Le tre pagine della barra», in fondo al file).
 * Questo file pero' e' nato per pagine intere, e molti suoi moduli preparano la pagina UNA volta, al
 * caricamento.
 *
 * Un modulo che lavora sul contenuto di una pagina si registra qui con `quando(inizia)`, e chiama
 * `inizia(document, myonoPagina)` da solo al caricamento come ha sempre fatto. Quando arriva una
 * pagina nuova, `avvia(radice)` toglie prima tutto quello che la pagina di prima aveva acceso con
 * `ascolta` e `ogni` - un ascoltatore sul documento che parla di un elemento ormai buttato via e' un
 * difetto che non si vede - e poi richiama ogni `inizia` sul contenuto nuovo. Un modulo che ascolta
 * solo sul documento e cerca gli elementi quando gli servono, o che si riaggancia gia' a
 * `htmx:afterSwap`, non ha bisogno di registrarsi.
 * ------------------------------------------------------------------------- */
window.myonoPagina = (function () {
  "use strict";

  var inizi = [];
  var pulizie = [];

  function ascolta(dove, evento, fa, opzioni) {
    dove.addEventListener(evento, fa, opzioni);
    pulizie.push(function () { dove.removeEventListener(evento, fa, opzioni); });
  }

  function ogni(fa, ms) {
    var id = window.setInterval(fa, ms);
    pulizie.push(function () { window.clearInterval(id); });
  }

  function quando(inizia) {
    inizi.push(inizia);
  }

  function avvia(radice) {
    pulizie.splice(0).forEach(function (togli) { togli(); });
    inizi.forEach(function (inizia) {
      try {
        inizia(radice, api);
      } catch (e) {
        // Un modulo rotto non ferma gli altri: la pagina e' gia' arrivata, e il resto deve partire.
        if (window.console) window.console.error(e);
      }
    });
  }

  var api = { ascolta: ascolta, ogni: ogni, quando: quando, avvia: avvia };
  return api;
})();

/* ---------------------------------------------------------------------------
 * Lo schermo acceso, finche' serve: una sola strada per tutta l'applicazione.
 *
 * Nata per la corsa dal vivo (lotto 1, 10/10: a schermo spento la pagina si ferma con il suo GPS), e dal 23/10 anche per
 * il microfono: «se io parlo molto a lungo e non tocco il telefono, interviene il blocco schermo, il telefono si blocca e
 * si interrompe il messaggio». Nell'app il pezzo nativo (keepScreenOn: la WebView di Android non ha il Wake Lock, quella
 * di iPhone solo da iOS 18.4); nel browser il Wake Lock, che il browser toglie da solo quando la pagina va dietro.
 * myonoSchermoAcceso(true|false, quandoNonSiPuo): quandoNonSiPuo si chiama se lo schermo puo' spegnersi lo stesso.
 * ------------------------------------------------------------------------- */
window.myonoSchermoAcceso = (function () {
  "use strict";
  var blocco = null;

  function nativo() {
    var capacitor = window.Capacitor;
    var plugin = capacitor && capacitor.Plugins && capacitor.Plugins.MyonoHealth;
    return plugin && typeof plugin.keepScreenOn === 'function' ? plugin : null;
  }

  return function (acceso, quandoNonSiPuo) {
    var nonSiPuo = typeof quandoNonSiPuo === 'function' ? quandoNonSiPuo : function () {};
    var telefono = nativo();
    if (telefono) {
      telefono.keepScreenOn({ on: !!acceso }).catch(function () { if (acceso) nonSiPuo(); });
      return;
    }
    if (acceso) {
      if (blocco) return;
      if (!window.navigator.wakeLock || typeof window.navigator.wakeLock.request !== 'function') {
        nonSiPuo();
        return;
      }
      window.navigator.wakeLock.request('screen').then(function (preso) {
        blocco = preso;
        preso.addEventListener('release', function () { if (blocco === preso) blocco = null; });
      }).catch(nonSiPuo);
    } else if (blocco) {
      blocco.release().catch(function () {});
      blocco = null;
    }
  };
})();

/* ---------------------------------------------------------------------------
 * La scheda si modifica dove si legge.
 *
 * Luca, 05/10: «L'anteprima della scheda deve essere direttamente modificabile». Ogni carta della
 * scheda e' un modulo che si salva da solo a ogni campo lasciato (hx-trigger sul modulo, in fila
 * con hx-sync), e la risposta non ridisegna niente: porta, fuori banda, solo quello che il server
 * ha cambiato e lo schermo non sa. Qui le tre cose che il markup non sa fare.
 *
 *  - UN RIFIUTO SI LEGGE NELLA CARTA. Il server risponde 422 con la frase sola e la ritarga nel
 *    suo posto dentro alla carta: htmx non scambia un 4xx, quindi glielo si dice qui, e solo per i
 *    moduli della scheda. I campi restano come sono, con il valore da correggere.
 *  - UN PASSEGGERO NON SCRIVE SOPRA A UN CAMPO IN USO. Il nome standard del catalogo e il recupero
 *    riempito tornano come campi interi: se intanto ci si sta scrivendo, o se il valore e' cambiato
 *    da quando la richiesta e' partita, il campo resta com'e' - la richiesta dopo, in fila, porta il
 *    valore nuovo, e senza questo controllo avrebbe portato quello vecchio rimesso dal passeggero
 *    (critica dell'architetto, 05/10).
 *  - «SCHEDA SALVATA» dopo ogni salvataggio riuscito che non e' un comando: il segno verde in alto,
 *    lo stesso di ogni salvataggio dell'applicazione (BottomBarAndSavedTest). Una scritta nella
 *    riga sotto «Esercizi» era fuori dallo schermo dal terzo esercizio in giu'.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  // La scheda a blocchi salvata (09/10) e' un modulo solo, che si salva come la carta della palestra.
  var MODULI = 'form[data-plan-line], form[data-plan-title], form[data-plan-blocks]';

  function moduloDi(elt) {
    return elt && elt.closest ? elt.closest(MODULI) : null;
  }

  document.body.addEventListener('htmx:beforeSwap', function (event) {
    var detail = event.detail || {};
    if (detail.xhr && detail.xhr.status === 422 && moduloDi(detail.elt)) {
      detail.shouldSwap = true;
    }
  });

  // Quello che il modulo mandava, preso quando la richiesta parte: in fila ce n'e' una alla volta.
  document.body.addEventListener('htmx:beforeRequest', function (event) {
    var modulo = moduloDi(event.detail && event.detail.elt);
    if (!modulo) return;
    var mandati = {};
    Array.prototype.forEach.call(modulo.elements, function (campo) {
      if (campo.name) mandati[campo.name] = campo.value;
    });
    modulo.planSent = mandati;
  });

  document.body.addEventListener('htmx:oobBeforeSwap', function (event) {
    var detail = event.detail || {};
    var campo = detail.target;
    if (!campo || !campo.matches || !campo.matches('input, textarea')) return;
    var modulo = moduloDi(campo);
    var mandato = modulo && modulo.planSent ? modulo.planSent[campo.name] : undefined;
    if (document.activeElement === campo || (mandato !== undefined && mandato !== campo.value)) {
      detail.shouldSwap = false;
    }
  });

  document.body.addEventListener('htmx:afterRequest', function (event) {
    var detail = event.detail || {};
    var modulo = moduloDi(detail.elt);
    if (!modulo || !detail.successful) return;
    // Un comando della carta ridisegna la carta: si vede da se'.
    if (detail.requestConfig && detail.requestConfig.parameters
        && detail.requestConfig.parameters.command) return;
    // La frase di un rifiuto della scheda a blocchi se ne va al primo salvataggio riuscito.
    var rifiuto = modulo.matches('[data-plan-blocks]') && modulo.querySelector('#plan-blocks-error');
    if (rifiuto) rifiuto.textContent = '';
    var segno = document.querySelector('[data-plan-saved]');
    if (!segno) return;
    segno.hidden = false;
    window.clearTimeout(segno.planTimer);
    segno.planTimer = window.setTimeout(function () { segno.hidden = true; }, 2000);
  });
})();

/* ---------------------------------------------------------------------------
 * La foto di un esercizio (26/10).
 *
 * Toccata la miniatura (fragments/exercise-photo :: thumb) si apre il foglio con le foto grandi, uno per pagina:
 * «la miniatura se cliccata si deve espandere» (Luca). Uno per pagina e non uno per carta, perche' le carte del
 * tracker tornano da sole a ogni spunta e il foglio dentro si chiuderebbe sotto al dito; quindi qui, in cattura e
 * prima dell'apri di casa qui sotto (data-sheet-open), il foglio prende il nome, la spiegazione e le due foto della
 * miniatura toccata. Le parole le ha scritte il server sulla miniatura, e passano come testo. Una miniatura senza
 * data-photo-end ha una posa sola (le illustrazioni della wall ball, del burpee, della corda, 24/11): il foglio la
 * mostra senza «Partenza» e «Arrivo» (is-one-pose), e l'arrivo dell'esercizio di prima se ne va.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  document.addEventListener('click', function (event) {
    var miniatura = event.target.closest && event.target.closest('a[data-photo-start]');
    if (!miniatura) return;
    var foglio = document.getElementById(miniatura.getAttribute('data-sheet-open'));
    // Without the sheet the link would open the bare picture, and in the app there is no way back from it (18/12).
    if (!foglio) { event.preventDefault(); return; }
    foglio.querySelector('[data-photo-name]').textContent = miniatura.getAttribute('data-photo-name') || '';
    foglio.querySelector('[data-photo-cue]').textContent = miniatura.getAttribute('data-photo-cue') || '';
    foglio.querySelector('img[data-photo-start]').src = miniatura.getAttribute('data-photo-start');
    var fine = miniatura.getAttribute('data-photo-end');
    var arrivo = foglio.querySelector('img[data-photo-end]');
    if (fine) arrivo.src = fine; else arrivo.removeAttribute('src');
    foglio.classList.toggle('is-one-pose', !fine);
  }, true);
})();

/* ---------------------------------------------------------------------------
 * La miniatura di una carta in creazione (26/10).
 *
 * Nella creazione guidata il nome di un esercizio si cambia senza passare dal server, finche' non si preme «Crea
 * scheda». Quando il nome sceglie un altro esercizio dal menu, o diventa un nome libero (l'id accanto si svuota),
 * qui si chiede la miniatura nuova (/esercizi/miniatura, la stessa resa del server) e la si mette nel posto
 * data-exercise-thumb della carta, che ricorda in data-exercise-thumb-id l'id della miniatura che c'e' (nessuno: il
 * manubrio): lo stesso id non si richiede. Una
 * risposta arrivata tardi, dopo un altro cambio, non scrive sopra a quella giusta.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  function aggiorna(event) {
    var campo = event.target.closest && event.target.closest('[data-catalog-field]');
    if (!campo) return;
    var carta = campo.closest('[data-plan-create-exercise-row]');
    var posto = carta && carta.querySelector('[data-exercise-thumb]');
    var idCampo = campo.parentNode && campo.parentNode.querySelector('[data-catalog-id]');
    if (!posto || !idCampo) return;
    var id = idCampo.value || '';
    // Senza id conta il nome (10/12): Java lo riconosce o no, e la risposta dice anche se chiedere il gruppo muscolare.
    var nome = id ? '' : (campo.value || '').trim();
    var chiave = id || ('?' + nome);
    if ((posto.getAttribute('data-exercise-thumb-id') || '') === chiave) return;
    posto.setAttribute('data-exercise-thumb-id', chiave);
    var domanda = carta.querySelector('[data-muscle-ask]');
    fetch('/esercizi/miniatura?id=' + encodeURIComponent(id) + '&nome=' + encodeURIComponent(nome),
      { credentials: 'same-origin' })
      .then(function (risposta) {
        if (!risposta.ok) return null;
        if (domanda && posto.getAttribute('data-exercise-thumb-id') === chiave) {
          domanda.hidden = risposta.headers.get('X-Hand-Written') !== '1';
        }
        // «Braccio singolo» o «Gamba singola» secondo dove lavora il nome nuovo; nessuna casella per uno neutro (11/12).
        var lato = carta.querySelector('[data-single-limb]');
        var arto = risposta.headers.get('X-Limb');
        if (lato && arto && posto.getAttribute('data-exercise-thumb-id') === chiave) {
          lato.hidden = arto === 'NEUTRAL';
          Array.prototype.forEach.call(lato.querySelectorAll('[data-single-limb-words]'), function (parole) {
            var mie = parole.getAttribute('data-single-limb-words');
            parole.hidden = mie === 'UNKNOWN' ? (arto === 'LEGS' || arto === 'ARMS') : mie !== arto;
          });
        }
        return risposta.text();
      })
      .then(function (html) {
        if (posto.getAttribute('data-exercise-thumb-id') !== chiave) return;
        if (html !== null) posto.innerHTML = html;
        else posto.setAttribute('data-exercise-thumb-id', '?');
      })
      // Resta la miniatura di prima, e il prossimo cambio la richiede: il nome conta, la foto e' un aiuto.
      .catch(function () { if (posto.getAttribute('data-exercise-thumb-id') === chiave) posto.setAttribute('data-exercise-thumb-id', '?'); });
  }

  document.addEventListener('catalog-picked', aggiorna);
  document.addEventListener('change', aggiorna);
})();

/* ---------------------------------------------------------------------------
 * La scheda in lettura (11/12).
 *
 * Davide: «non si capisce come attivare la modifica, mettere evidente comando di modifica da abilitare, se non cliccato è
 * solo lettura». La scheda di palestra salvata si apre in lettura (form.is-reading, dal server): qui i campi diventano di
 * sola lettura e le caselle e le tendine si spengono, cosi' un tocco su un numero non lo cambia; i comandi che aggiungono
 * o tolgono li nasconde app.css. Il trend e le foto restano: non sono campi. «Modifica» apre la stessa pagina con
 * ?modifica=1, senza is-reading.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  function inLettura(radice) {
    Array.prototype.forEach.call((radice || document).querySelectorAll('form.is-reading'), function (scheda) {
      Array.prototype.forEach.call(scheda.querySelectorAll('input, textarea, select'), function (campo) {
        if (campo.type === 'hidden') return;
        if (campo.type === 'checkbox' || campo.tagName === 'SELECT') campo.disabled = true;
        else campo.readOnly = true;
        campo.tabIndex = -1;
      });
    });
  }

  inLettura(document);
  document.addEventListener('htmx:afterSettle', function (event) { inLettura(event.target); });
})();

/* ---------------------------------------------------------------------------
 * The pen beside the name of an exercise added in the workout (21/12).
 *
 * Luca, crossing out the name field of a «Palestra libera»: «Elimina quel box e metti penna affianco al nome dell'esercizio
 * per modificarlo». The field stays in the card, hidden once the exercise has a name; the pen shows it and puts the cursor in
 * it. The pen sits in the card's head, so its tap must not fold the card.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  document.addEventListener('click', function (event) {
    var pen = event.target.closest ? event.target.closest('[data-rename-open]') : null;
    if (!pen) return;
    event.preventDefault();
    event.stopPropagation();
    var field = document.getElementById(pen.getAttribute('aria-controls'));
    if (!field) return;
    var card = pen.closest('details');
    if (card) card.open = true;
    field.hidden = false;
    var input = field.querySelector('input[name="name"]');
    if (input) {
      input.focus();
      input.select();
    }
  }, true);
})();

/* ---------------------------------------------------------------------------
 * Un numero apre lo storico (10/12).
 *
 * Davide: «Toccare una qualsiasi dei valori in box alimentare apre storico alimentazione». La testata delle calorie e i tre
 * anelli portano data-opens-history: un tocco apre il foglio della riga «Storico alimentazione» quando c'e' nella pagina,
 * altrimenti va all'indirizzo, che lo apre dal server. Il «?» e i suoi link restano loro.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  document.addEventListener('click', function (event) {
    if (!event.target.closest) return;
    var box = event.target.closest('[data-opens-history]');
    if (!box || event.target.closest('details, summary, a, button, input, select, textarea, label')) return;
    var row = document.querySelector('[data-sheet-open="settimana"]');
    if (row) {
      row.click();
    } else {
      window.location.href = box.getAttribute('data-opens-history');
    }
  });
})();

/* ---------------------------------------------------------------------------
 * Il gruppo di un esercizio scritto a mano (10/12).
 *
 * Nella creazione e nella modifica di una scheda la domanda «Che gruppo muscolare allena?» c'e' solo per un nome che il
 * catalogo non riconosce (fragments/muscle-ask.html): la decide il server, e quando il nome cambia la risposta della
 * miniatura qui sopra (X-Hand-Written). Qui solo il colore della tendina vuota, finche' non si sceglie (.is-empty).
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  document.addEventListener('change', function (event) {
    var tendina = event.target && event.target.closest && event.target.closest('[data-muscle-field]');
    if (tendina) tendina.classList.toggle('is-empty', !tendina.value);
  });
})();

/* ---------------------------------------------------------------------------
 * Il tablet gira (09/11).
 *
 * La webapp installata sta in verticale (manifest.json, "orientation": "portrait"): sul telefono girata si stringeva in
 * una striscia. Il manifest pero' non distingue il telefono dal tablet, e il tablet gira con il dispositivo, come l'iPad e
 * l'app Android (Luca: «Tablet libero anche prima e orientamento in base [al] device»). Qui, nella webapp installata e su
 * uno schermo con il lato corto da 600 punti in su (il confine dell'app Android), l'orientamento torna libero. Dove il
 * browser non lo permette il tablet resta in verticale: e' il guasto meno grave, il telefono resta comunque bloccato. Nel
 * browser normale non c'e' niente da liberare, e nell'app nativa sceglie l'app.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var orientamento = window.screen && window.screen.orientation;
  if (!orientamento || typeof orientamento.lock !== 'function') return;
  if (!window.matchMedia || !window.matchMedia('(display-mode: standalone)').matches) return;
  if (Math.min(window.screen.width, window.screen.height) < 600) return;
  try {
    var fatto = orientamento.lock('any');
    if (fatto && typeof fatto.catch === 'function') fatto.catch(function () {});
  } catch (nonSiPuo) { /* resta in verticale */ }
})();

/* ---------------------------------------------------------------------------
 * Un foglio che si apre dal basso, per qualunque cosa.
 *
 * Un record si tocca e si apre il suo foglio, con il salva in fondo: "se cliccata apre dal basso il
 * foglio modifica con un bottone sotto per salvare (stesso flusso di aggiorna e visualizza
 * checkup)". I fogli sono uno per record, quindi il comando dice QUALE - e l'ascolto e' delegato
 * sul documento, perche' agganciare trenta bottoni uno per uno vuol dire riagganciarli a ogni
 * scambio HTMX. Questo e' l'apri e chiudi, e basta.
 *
 * showModal() e non l'attributo open: la trappola del fuoco, l'Escape e lo sfondo inerte li fa il
 * browser. Il ripiego sull'attributo c'e' comunque, perche' un <dialog> che non si apre e' un
 * record che non si puo' piu' correggere.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  document.addEventListener('click', function (event) {
    if (!event.target.closest) return;

    var apre = event.target.closest('[data-sheet-open]');
    if (apre) {
      var foglio = document.getElementById(apre.getAttribute('data-sheet-open'));
      if (!foglio) return;
      event.preventDefault();
      // Un passo di scelta (data-sheet-replaces) chiude il suo foglio prima di aprire quello scelto: impilati, la X
      // dell'ultimo riporterebbe sulla scelta.
      var cheCede = apre.hasAttribute('data-sheet-replaces') ? apre.closest('dialog') : null;
      if (cheCede && cheCede !== foglio && typeof cheCede.close === 'function') cheCede.close();
      if (typeof foglio.showModal === 'function') {
        if (!foglio.open) foglio.showModal();
      } else {
        foglio.setAttribute('open', '');
      }
      return;
    }

    var chiude = event.target.closest('[data-sheet-close]');
    if (chiude) {
      // Una X che porta altrove (data-sheet-leaves): il foglio di una data aperto dal calendario del mese torna li' (13/11,
      // Luca: «se torno indietro mi deve riportare al calendario»). Al posto della pagina delle gare, non dopo: il tasto
      // indietro del telefono poi non ritrova la pagina delle gare con il foglio chiuso.
      if (chiude.hasAttribute('data-sheet-leaves') && chiude.href) {
        event.preventDefault();
        window.location.replace(chiude.href);
        return;
      }
      var suo = chiude.closest('dialog');
      if (!suo) return;
      event.preventDefault();
      if (typeof suo.close === 'function') suo.close();
      else suo.removeAttribute('open');
    }
  });

  /*
   * Il foglio che deve essere gia' aperto quando la pagina arriva.
   *
   * I casi li decide tutti il SERVER: un invio rifiutato - l'errore sta dentro al foglio, e un
   * errore dentro a un foglio chiuso non lo legge nessuno - un comando premuto sull'altra schermata
   * (?aggiungi dalla home), dove chiedere di premerlo di nuovo e' cerimonia, e «Preparala» su una
   * gara appena segnata (?evento), che porta ai passi del programma. E dal 26/09 «Registra un
   * allenamento» (era «Inserisci attività manualmente») sullo storico (?inserisci), il cui comando e' un collegamento.
   *
   * Un foglio che si apre da solo e' aggressivo e qui e' voluto in questi casi soltanto: sono quelli
   * in cui l'atleta ha gia' chiesto quel modulo. Una schermata vuota NON lo apre - la si guarda, e
   * il comando e' li'.
   *
   * IL SERVER LO MANDA GIA' APERTO (l'attributo open), per chi non ha lo script: li' e' un pannello
   * nel flusso della pagina, sotto il comando (checkin.css, scripting: none). Qui diventa modale -
   * con lo sfondo, la trappola del fuoco e Escape - e fino a questo momento checkin.css non lo
   * disegna (scripting: enabled), quindi non c'e' l'istante in cui compare in mezzo alla pagina.
   * removeAttribute e non close(): close() lascerebbe in coda un evento close, e chi ascolta la
   * chiusura crederebbe che l'atleta l'abbia chiuso.
   */
  function apriQuelloMarcato() {
    var marcato = document.querySelector('[data-sheet-autoopen]');
    if (!marcato || typeof marcato.showModal !== 'function') return;
    marcato.removeAttribute('open');
    marcato.showModal();
    // E l'indirizzo perde il parametro che l'ha aperto (?abitudini, ?nuova): ricaricando, o tornando
    // dopo averlo chiuso, il foglio non si riapre da solo. Quale parametro lo dice il server sul
    // foglio (data-sheet-autoopen-drop), non un elenco qui. Il check-up fa lo stesso con ?compila
    // in checkin.js.
    var via = marcato.getAttribute('data-sheet-autoopen-drop');
    if (via && window.history && typeof window.history.replaceState === 'function') {
      var qui = new URL(window.location.href);
      if (qui.searchParams.has(via)) {
        qui.searchParams.delete(via);
        window.history.replaceState(window.history.state, '', qui.pathname + qui.search + qui.hash);
      }
    }
  }

  // A sheet that must be answered (data-sheet-locked): Escape and Back do not close it. Chromium honours the cancel's
  // preventDefault only once per user activation, so a sheet closed anyway opens again. Capture: neither event bubbles.
  document.addEventListener('cancel', function (event) {
    var target = event.target;
    if (target && target.matches && target.matches('dialog[data-sheet-locked]')) event.preventDefault();
  }, true);
  document.addEventListener('close', function (event) {
    var target = event.target;
    if (target && target.matches && target.matches('dialog[data-sheet-locked]') && target.isConnected) {
      target.showModal();
    }
  }, true);
  // Back from the page that answers it brings the Home out of the cache with the sheet still in: ask the server again.
  window.addEventListener('pageshow', function (event) {
    if (event.persisted && document.querySelector('dialog[data-sheet-locked]')) location.reload();
  });

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', apriQuelloMarcato);
  } else {
    apriQuelloMarcato();
  }
  // E su ogni pagina che arriva senza ricaricare: il foglio segnato e' nel contenuto nuovo.
  window.myonoPagina.quando(apriQuelloMarcato);

  /*
   * Le discipline del foglio «Aggiungi una scheda a un giorno» (24/10, come «Scegli la scheda»): la pastiglia toccata
   * mostra le sue schede e nasconde le altre (is-shown, app.css). E sceglie la prima delle sue se quella scelta e' di
   * un'altra disciplina: una scheda spuntata fuori dalla vista partirebbe lei, con «Aggiungi». Ascolto sul documento,
   * quindi vale anche per il foglio di una pagina arrivata senza ricaricare.
   */
  document.addEventListener('change', function (event) {
    var pastiglia = event.target;
    if (!pastiglia.matches || !pastiglia.matches('[data-plan-sheet-sport]')) return;
    var foglio = pastiglia.closest('.schedule-plan-sheet');
    if (!foglio) return;
    var prima = null;
    var scelta = null;
    Array.prototype.forEach.call(foglio.querySelectorAll('.schedule-plan-goal[data-sport]'), function (carta) {
      var sua = carta.getAttribute('data-sport') === pastiglia.value;
      carta.classList.toggle('is-shown', sua);
      var radio = carta.querySelector('input[name="scheda"]');
      if (sua && !prima) prima = radio;
      if (sua && radio && radio.checked) scelta = radio;
    });
    if (!scelta && prima) prima.checked = true;
  });

  /*
   * Premuto il salva: la parola cambia e la spunta compare, come nel check-up e in "aggiorna la
   * scheda" - "quando salvi il bottone salva deve avere la stessa animazione salvataggio e poi
   * spunta".
   *
   * Non si disabilita il bottone e non si ferma l'invio: e' un <form> vero che naviga, e
   * disabilitarlo prima che parta e' il modo classico di non spedire niente.
   */
  document.addEventListener('submit', function (event) {
    var form = event.target;
    if (!form || !form.querySelector) return;
    // QUALE bottone e' stato premuto, dove il browser lo dice: nel foglio di un infortunio ce ne
    // sono due - "segna risolto" e "no, e' ancora aperto" - e far dire "Salvataggio…" a quello che
    // non e' stato toccato e' peggio di non dire niente.
    var premuto = event.submitter;
    // Un modulo che la validazione sta per fermare non sta salvando niente.
    if (window.myonoRefuses && window.myonoRefuses(form, premuto)) return;
    if (premuto && premuto.matches && !premuto.matches('[data-sheet-save]')) return;
    var salva = premuto && premuto.matches && premuto.matches('[data-sheet-save]')
        ? premuto
        // Dentro al modulo, o fuori e legato per attributo: il salva del foglio di una gara sta
        // nella barra ferma in fondo, che e' sorella del modulo e non figlia. E' la stessa forma
        // del check-up, ed e' anche il caso in cui `submitter` non basta - i browser che non lo
        // danno esistono ancora.
        : form.querySelector('[data-sheet-save]')
            || (form.id && document.querySelector(
                '[data-sheet-save][form="' + form.id + '"]'));
    if (!salva) return;
    salva.classList.add('is-saving');
    salva.setAttribute('aria-busy', 'true');
    var parola = salva.querySelector('[data-sheet-save-label]');
    if (parola && salva.dataset.savingLabel) {
      salva.dataset.restingLabel = parola.textContent;
      parola.textContent = salva.dataset.savingLabel;
    }
  }, true);

  /* Una pagina tornata dalla cache con «Indietro» torna com'era lasciata: il salva fermo su
     «Salvataggio…» per sempre. Si rimette a riposo (taglio 7, critica della pagina E9). */
  window.addEventListener('pageshow', function (event) {
    if (!event.persisted) return;
    document.querySelectorAll('[data-sheet-save].is-saving').forEach(function (salva) {
      salva.classList.remove('is-saving');
      salva.removeAttribute('aria-busy');
      var parola = salva.querySelector('[data-sheet-save-label]');
      if (parola && salva.dataset.restingLabel) parola.textContent = salva.dataset.restingLabel;
    });
  });
})();

/* ---------------------------------------------------------------------------
 * Un campo che cresce con quello che contiene.
 *
 * Il nome di un esercizio, e quello della scheda, sono un <textarea> e non un <input> per una
 * ragione sola: devono andare a capo. "Distensioni sopra la testa con manubri" su una riga sola
 * arrivava tagliato a meta' parola, e il resto si leggeva soltanto scorrendoci dentro con il dito.
 *
 * Un <textarea> pero' nasce alto quante righe dice `rows` e li' resta: quello che avanza finisce
 * sotto una barra di scorrimento, cioe' di nuovo nascosto. Quindi l'altezza la scriviamo noi, sul
 * testo che c'e' - e va rifatta a ogni tasto, quando la pagina arriva, e dopo ogni scambio HTMX,
 * perche' un campo appena inserito nel documento non ha ancora ricevuto nessun evento.
 *
 * L'INVIO NON VA A CAPO: e' un nome, non un paragrafo. Il server incolla comunque gli spazi bianchi
 * in uno solo - un nome incollato da fuori puo' portarsi dietro degli a capo - ma rifiutarlo qui
 * evita che il campo si allunghi sotto le dita mentre si scrive.
 *
 * UN CAMPO NASCOSTO NON SI MISURA. Segnalato cosi': "input nome esercizio e' troppo piccola" - e
 * lo era, alta una fessura, con il nome tagliato a meta' riga. Un elemento che non e' disegnato ha
 * scrollHeight zero, quindi misurarlo li' vuol dire scrivergli height: 0px addosso. Fino al 05/10 i
 * campi nascevano tutti nascosti, in un <dialog> e in un <details> chiusi, e si rimisuravano
 * all'apertura; dal 05/10 il titolo e i nomi stanno nella pagina, e la guardia resta: un campo che
 * non si vede tiene l'altezza di una riga, invece di diventare una fessura.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  // [data-plan-autogrow] is a name on one line; [data-grows] a text whose tallest is in the style sheet (the meal, 29/12: three
  // lines, then it scrolls). In both the return key does not break the line: with "send" it sends.
  var GROWS = '[data-plan-autogrow], [data-grows]';

  function grow(field) {
    // Non disegnato: scrollHeight sarebbe zero, e l'altezza che scriveremmo un campo alto niente.
    // Meglio lasciare quella che ha: rows="1", una riga.
    if (!field.getClientRects().length) return;
    // Prima a zero: senza, l'altezza puo' solo salire, e cancellando una riga il campo resta alto.
    field.style.height = 'auto';
    field.style.height = field.scrollHeight + field.offsetHeight - field.clientHeight + 'px';
  }

  function growAll(root) {
    (root || document).querySelectorAll(GROWS).forEach(grow);
  }

  document.addEventListener('input', function (event) {
    var field = event.target;
    if (field && field.matches && field.matches(GROWS)) grow(field);
  });

  document.addEventListener('keydown', function (event) {
    if (event.key !== 'Enter' || event.isComposing) return;
    var field = event.target;
    if (!field || !field.matches || !field.matches(GROWS)) return;
    event.preventDefault();
    if (field.getAttribute('data-grows') !== 'send' || !field.value.trim()) return;
    // The button and not requestSubmit: while a meal is being estimated it is off, and a second return key sends nothing.
    var send = field.form && field.form.querySelector('button[type="submit"]:not([hidden]):not(:disabled)');
    if (send) send.click();
  });

  // E un campo arrivato fuori banda (il nome standard del catalogo, dopo un salvataggio).
  document.body.addEventListener('htmx:oobAfterSwap', function (event) {
    var campo = event.detail && event.detail.target;
    if (campo && campo.matches && campo.matches(GROWS)) grow(campo);
  });

  document.addEventListener('DOMContentLoaded', function () { growAll(); });
  document.body.addEventListener('htmx:afterSwap', function (event) {
    growAll(event.target && event.target.querySelectorAll ? event.target : document);
  });
  growAll();
})();

/* ---------------------------------------------------------------------------
 * Le «?» sono fumetti.
 *
 * Luca, 30/09: «le ? non devono fare allargare la card, devono essere tooltip, altrimenti si sminchia
 * tutto, si allunga», poi «tutti i ? devono seguire nuova regola, inoltre quando apro un nuovo ? quello
 * precedente deve chiudersi, un solo fumetto a schermo alla volta». Una «?» e' una piega <details
 * class="explain">: senza script si apre nel flusso, come sempre. Con lo script il tocco sulla «?» non
 * apre la piega: la spiegazione e' copiata in UN fumetto solo, figlio di <body>, messo sotto la «?» e
 * largo quanto la carta che la porta (nella carta «Oggi», la fila dell'anello e dei numeri; dove la carta
 * non c'e', la sezione). Figlio di
 * <body> perche' dentro alla piega le carte lo tagliavano e le tessere accanto gli passavano sopra
 * (il foglio di stile, «.fumetto»).
 *
 * DENTRO A UN FOGLIO il fumetto va nel foglio: un <dialog> aperto con showModal() sta nello strato in cima, e un
 * figlio di <body> gli finiva sotto, invisibile (i «?» di «Vuoi collegarlo?», 03/10). Le coordinate allora si
 * misurano sul foglio, che e' il suo riferimento.
 *
 * Il fumetto non prende il dito (pointer-events: none): se copre un'altra «?», il tocco arriva a lei, e
 * lei apre il suo chiudendo questo. Si chiude con la stessa «?», con un tocco ovunque, con Esc, quando la pagina cambia larghezza e prima
 * che HTMX sostituisca un pezzo di pagina: un fumetto rimasto appeso a una «?» che non c'e' piu'
 * coprirebbe la pagina senza niente per chiuderlo. Il testo passa come testo, mai come HTML.
 *
 * A LIST (`data-explain-list`: what was changed from the plan, 29/12, Davide: «in un fumetto che si apre e si chiude toccandolo o
 * toccando fuori») goes over as cloned elements, with its lines, and takes the finger: the tap on it closes it. When a field
 * that saves itself brings back a new list, the balloon that was open on the old one opens on the new.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var fumetto = null;
  var padrone = null;

  function chiudi() {
    if (!padrone) return;
    padrone.classList.remove('has-fumetto');
    var segno = padrone.querySelector(':scope > summary');
    if (segno) segno.setAttribute('aria-expanded', 'false');
    padrone = null;
    fumetto.hidden = true;
  }

  function apri(piega) {
    var testo = piega.querySelector(':scope > .explain-body, :scope > p');
    if (!testo) return;
    if (!fumetto) {
      fumetto = document.createElement('div');
      fumetto.className = 'fumetto';
      fumetto.id = 'fumetto';
      fumetto.setAttribute('role', 'tooltip');
      document.body.appendChild(fumetto);
    }
    chiudi();
    var foglio = piega.closest('dialog[open]');
    var casa = foglio || document.body;
    if (fumetto.parentNode !== casa) casa.appendChild(fumetto);
    var elenco = testo.hasAttribute('data-explain-list');
    fumetto.classList.toggle('is-list', elenco);
    fumetto.textContent = elenco ? '' : testo.textContent.trim().replace(/\s+/g, ' ');
    if (elenco) Array.prototype.forEach.call(testo.children, function (riga) { fumetto.appendChild(riga.cloneNode(true)); });
    fumetto.hidden = false;

    var segno = piega.querySelector(':scope > summary');
    // Fuori da una carta e da una sezione, la riga che porta la «?»: con la «?» stessa come riferimento il fumetto era
    // largo 22 punti, una striscia di parole una sotto l'altra sul bordo destro (26/10, l'orologio sotto «Esegui»).
    var riga = piega.closest('.readiness') || piega.closest('.card, .page-top, .record-sheet-body')
        || piega.closest('section') || piega.parentElement || piega;
    var r = riga.getBoundingClientRect();
    var s = segno.getBoundingClientRect();
    // Largo quanto la carta, ma dentro allo schermo con dodici punti di margine, non piu' di 520 e non meno di
    // LARGO_ALMENO: un riferimento stretto non fa piu' un fumetto da leggere una parola per riga.
    var margine = 12;
    var LARGO_ALMENO = 260;
    var larghezza = Math.min(Math.max(r.width, LARGO_ALMENO), 520, window.innerWidth - 2 * margine);
    var sinistra = Math.max(margine, Math.min(r.left, window.innerWidth - margine - larghezza));
    // Nella pagina il riferimento e' il documento; in un foglio, il foglio.
    var base = foglio ? foglio.getBoundingClientRect() : { left: -window.scrollX, top: -window.scrollY };
    fumetto.style.width = larghezza + 'px';
    fumetto.style.left = (sinistra - base.left) + 'px';
    fumetto.style.top = (s.bottom - base.top + 8) + 'px';

    padrone = piega;
    piega.classList.add('has-fumetto');
    segno.setAttribute('aria-expanded', 'true');
    segno.setAttribute('aria-describedby', 'fumetto');
  }

  document.addEventListener('click', function (event) {
    var segno = event.target.closest && event.target.closest('details.explain > summary');
    if (segno) {
      event.preventDefault();
      var piega = segno.parentElement;
      if (piega === padrone) chiudi(); else apri(piega);
      return;
    }
    chiudi();
  });

  document.addEventListener('keydown', function (event) {
    if (event.key === 'Escape') chiudi();
  });
  window.addEventListener('resize', chiudi);
  document.body.addEventListener('htmx:beforeSwap', function (event) {
    // A field that saves itself swaps nothing under the balloon. (`detail.elt` is where the answer goes, not who asked.)
    var richiesta = event.detail && event.detail.requestConfig;
    var campo = richiesta && richiesta.elt;
    if (!campo || !campo.getAttribute || campo.getAttribute('hx-swap') !== 'none') chiudi();
  });
  document.body.addEventListener('htmx:oobAfterSwap', function () {
    if (!padrone || padrone.isConnected) return;
    var nuova = document.getElementById(padrone.id);
    chiudi();
    if (nuova && !nuova.hidden) apri(nuova);
  });
})();

/* ---------------------------------------------------------------------------
 * Trascinare una riga: il sollevamento, scritto una volta sola.
 *
 * Due liste si riordinano trascinando - le schede nella libreria e gli esercizi dentro a una scheda
 * - e per mesi si sono comportate in due modi diversi: la scheda seguiva il dito DOVUNQUE, fin
 * fuori dalla sua carta e sopra al resto della pagina, e l'esercizio non si muoveva affatto, si
 * limitava a schiarirsi mentre la lista si riordinava sotto. Segnalato guardandole una dopo
 * l'altra: "quando cambio posizione delle schede riesco a trascinare ovunque, invece gli esercizi
 * la card non sembra fluttuare".
 *
 * Quindi il gesto e' uno: la riga si solleva e segue il dito, ma NON ESCE dalla lista a cui
 * appartiene. Il limite si calcola sulla posizione che la riga aveva quando e' stata presa, non su
 * quella corrente: durante il trascinamento la riga e' gia' spostata dalla trasformazione, e
 * misurarla di nuovo vorrebbe dire inseguire se stessa.
 *
 * Sta qui in cima, in un modulo suo, perche' i due trascinamenti vivevano in due moduli lontani e
 * questa e' la parte che deve restare uguale. Dal 24/10 il chiamante e' uno, «Riordina» della scheda: la
 * libreria, l'altro, non c'e' piu'. Una lista nuova che si riordina trascinando chiama questo
 * (LiftedRowStaysInItsListTest).
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  window.myonoLift = function (element, dy, listBox, startBox) {
    var lowest = listBox.top - startBox.top;
    var highest = listBox.bottom - startBox.bottom;
    element.style.transform =
        'translateY(' + Math.max(lowest, Math.min(highest, dy)) + 'px)';
  };
})();

/*
 * Application JavaScript, served from this origin so the strict CSP
 * ("script-src 'self'", spec §7.5) needs no exception for inline code.
 *
 * Right now this only wires the CSRF token into fetch/HTMX requests. Those
 * calls are authenticated by the session cookie, which makes them forgeable
 * across sites exactly like a form - so CSRF protection stays enabled for
 * /api/** and the token has to travel in a header (spec §7.4).
 */
(function () {
  "use strict";

  function csrf() {
    var token = document.querySelector('meta[name="_csrf"]');
    var header = document.querySelector('meta[name="_csrf_header"]');
    if (!token || !header || !token.content || !header.content) {
      return null;
    }
    return { header: header.content, token: token.content };
  }

  // Registered once, globally: every htmx request on any page carries the token.
  document.body.addEventListener("htmx:configRequest", function (event) {
    var c = csrf();
    if (c) {
      event.detail.headers[c.header] = c.token;
    }
  });

  /*
   * Tell the server which midnight is ours.
   *
   * Every daily figure - the nutrition day, the energy expenditure - resets on the athlete's own
   * midnight, and the server cannot know where that falls. The alternative was a dropdown of six
   * hundred time zones on the profile page that nobody would fill in. The browser already knows.
   *
   * Sent once per page load only when it differs from what the server used to render this page, so
   * the ordinary case costs nothing at all. Failure is silent and harmless: the server falls back
   * to the configured default, which is what it did before this existed.
   */
  (function reportTimeZone() {
    var body = document.body;
    if (!body || !body.dataset || body.dataset.zone === undefined) {
      return; // signed out, or a page without the marker
    }
    var here;
    try {
      here = Intl.DateTimeFormat().resolvedOptions().timeZone;
    } catch (e) {
      return;
    }
    if (!here || here === body.dataset.zone) {
      return;
    }
    var c = csrf();
    if (!c) {
      return;
    }
    var headers = { "Content-Type": "application/x-www-form-urlencoded" };
    headers[c.header] = c.token;
    fetch("/timezone", {
      method: "POST",
      headers: headers,
      body: "zone=" + encodeURIComponent(here),
      credentials: "same-origin"
    }).catch(function () { /* offline: the default still applies */ });
  })();

  /*
   * Il ritorno all'app (22/11 sera, DECISIONI 2026-11-22 (10)).
   *
   * Nell'app per iPhone e Android tornare dal multitasking non ricarica la pagina, e le aperture le contava solo una pagina
   * intera: Davide, entrato sei o sette volte in un giorno, risultava entrato una. Quando la pagina torna visibile dopo
   * almeno mezz'ora nascosta lo dice al server, che decide con la stessa regola delle pagine (AppOpens: la mezz'ora per
   * atleta e dispositivo). Nessun dato dal browser, solo il gettone; una risposta che non arriva non cambia niente.
   * `redirect: 'manual'`: con la sessione scaduta il server rimanda all'accesso, e seguirlo sarebbe una pagina scaricata
   * per niente.
   */
  (function countTheReturn() {
    var body = document.body;
    if (!body || !body.dataset || body.dataset.zone === undefined) {
      return; // chi non e' entrato non ha aperture
    }
    var SILENCE_MS = 30 * 60 * 1000;
    var hiddenAt = document.visibilityState === 'hidden' ? Date.now() : null;
    document.addEventListener('visibilitychange', function () {
      if (document.visibilityState === 'hidden') {
        hiddenAt = Date.now();
        return;
      }
      var away = hiddenAt === null ? 0 : Date.now() - hiddenAt;
      hiddenAt = null;
      if (away < SILENCE_MS) {
        return;
      }
      var c = csrf();
      if (!c) {
        return;
      }
      var headers = {};
      headers[c.header] = c.token;
      fetch("/api/apertura", {
        method: "POST",
        headers: headers,
        credentials: "same-origin",
        redirect: "manual"
      }).catch(function () { /* senza rete: un'apertura non contata, nient'altro */ });
    });
  })();

  /*
   * Show the question immediately, and empty the box immediately - and give it back if the server
   * did not keep it.
   *
   * The coach takes a few seconds to answer. Waiting for the response to do both meant the athlete
   * pressed send and nothing happened at all: their text still sitting in the input, the thread
   * unchanged, no sign the message had gone anywhere. So the bubble is added and the input (and the
   * photograph chosen with it) cleared the moment the request leaves, and the swap that brings the
   * real thread back replaces the placeholder with the stored message.
   *
   * What left is kept here until the answer says what became of it. A question refused before it was
   * stored - the daily cap, the pace, a photograph - comes back with data-question-kept="false" on the
   * thread, and a request that fails (an error status, no network) comes back with nothing: in both
   * cases the words are put back. Until 26/09 this comment called the lost question "the correct
   * outcome", and the athlete at the cap lost what they had just written (taglio 7, D1; SPECIFICA
   * RF-10: an error must not delete what was just dictated).
   *
   * Bound to htmx:beforeRequest rather than the form's submit event because HTMX has already collected
   * the parameters by then, so clearing the input cannot race with sending it. And a request dropped
   * by hx-sync never gets here: the chat's forms are one group, and a second tap or a dictation sent
   * while an answer travels leaves the box alone.
   */
  var sent = null; // { text, photos } of the question in flight, from the box or from the home

  document.body.addEventListener("htmx:beforeRequest", function (event) {
    var form = event.target;
    if (!form || form.tagName !== "FORM") {
      return;
    }
    var fromTheBox = form.classList.contains("chat-form");
    if (!fromTheBox && !form.classList.contains("chat-pending-send")) {
      return;
    }
    // [name="message"] senza il tipo: il campo della chat e' un <textarea>, non un <input>, quindi
    // questo selettore non trovava mai niente e la bolla provvisoria non e' mai comparsa. Chi
    // scriveva vedeva il proprio messaggio sparire dalla casella e ricomparire solo a risposta
    // arrivata, che sui secondi di attesa del modello si legge come "non e' partito".
    var input = form.querySelector('[name="message"]');
    var file = fromTheBox ? form.querySelector('input[type="file"]') : null;
    var text = input ? input.value.trim() : "";
    var photos = file && file.files ? Array.prototype.slice.call(file.files) : [];
    sent = { text: text, photos: photos };
    if (!fromTheBox) {
      return; // the question from the home is already on screen, in its own bubble
    }
    var thread = document.getElementById("thread");
    if (text && thread) {
      thread.appendChild(pendingBubble(text, thread));
      // The box into view, not the bubble: the box carries the margin that clears the floating bar,
      // and above it sit the bubble and «Myono sta scrivendo…». Brought into view by its own end the
      // bubble kept its last 88 points under the bar for the whole wait (taglio 7, critica della
      // pagina E6). scrollIntoView rather than scrollTop, because the page is what scrolls here.
      // Dal 01/10 la conversazione scorre nel suo riquadro, e la casella e' gia' a vista sotto: si porta
      // in fondo il riquadro, dove sono la domanda appena partita e «Myono sta scrivendo…».
      var riquadro = document.getElementById("chat-scroll");
      if (riquadro) {
        riquadro.scrollTo({ top: riquadro.scrollHeight, behavior: "instant" });
        // E di nuovo al fotogramma dopo, quando HTMX ha acceso «Myono sta scrivendo…»: lo fa dopo questo
        // evento, e il riquadro si fermava sopra l'attesa. Della matita si vedeva solo la punta, una
        // macchietta che scorreva sul bordo (Luca, 06/10: «rimane solo una macchietta che scorre da sx
        // verso dx»); con le scarpe, alte la meta', se ne vedeva un pezzo.
        requestAnimationFrame(function () {
          riquadro.scrollTo({ top: riquadro.scrollHeight, behavior: "instant" });
        });
      } else {
        form.scrollIntoView({ block: "end" });
      }
    }
    // La tastiera giu' dopo l'invio, sul telefono (Luca, 12/10: «una volta che ho finito di scrivere e premo invio la
    // tastiera deve sparire così libera spazio alla chat e vedo più messaggi»). Safari non da' il fuoco al bottone
    // toccato: la casella lo teneva, e la tastiera restava aperta sopra la conversazione. Sul computer il cursore
    // resta nella casella, dove si scrive la domanda dopo.
    if (input && window.matchMedia("(pointer: coarse)").matches) {
      input.blur();
    }
    if (input && input.value) {
      input.value = "";
      // The box grows with its content, and shrinks back only on an input event (taglio 7, E5).
      input.dispatchEvent(new Event("input", { bubbles: true }));
    }
    // The photograph left with the question: a file left chosen would go again with the next one. And
    // taken here, not when the answer arrives, or a photograph chosen during the wait would be the
    // one thrown away (taglio 7, E5). "change" is what clears the name shown in the box.
    if (file && file.value) {
      file.value = "";
      file.dispatchEvent(new Event("change", { bubbles: true }));
    }
  });

  document.body.addEventListener("htmx:afterSwap", function (event) {
    if (!event.target || event.target.id !== "thread" || !sent) {
      return;
    }
    var thread = document.getElementById("thread");
    if (thread && thread.getAttribute("data-question-kept") === "false") {
      rimettiLaDomanda();
    } else {
      sent = null; // in the thread now, answered or not
    }
  });

  // E un invio chiuso: la foto che non arrivava («Una foto parte piccola», qui sotto) torna nella casella con le parole.
  ["htmx:responseError", "htmx:sendError", "htmx:sendAbort"].forEach(function (name) {
    document.body.addEventListener(name, function (event) {
      var form = event.target;
      if (form && form.classList && (form.classList.contains("chat-form")
          || form.classList.contains("chat-pending-send"))) {
        rimettiLaDomanda();
      }
    });
  });

  /*
   * The question goes back where it was, and nothing written meanwhile is written over.
   *
   * Only into an empty box, and never while the microphone is listening: its next result rewrites
   * the box as "what was there when dictation started + what has been said", and would delete the
   * question just put back (taglio 7, critica della pagina E4). Otherwise the question stays on screen
   * in a bubble marked as not sent, to be copied from - the provisional bubble died with the swap.
   * The photographs the same way, into an empty file input.
   */
  function rimettiLaDomanda() {
    var back = sent;
    sent = null;
    if (!back) {
      return;
    }
    var box = document.getElementById("chat-input");
    var listening = document.querySelector("#mic-button.listening");
    // A failed request swaps nothing, and the provisional bubble would stay there faded, as if the
    // question had left. The words are going back into the box, or into a bubble that says they did not.
    Array.prototype.forEach.call(document.querySelectorAll("#thread .bubble-pending"), function (bubble) {
      bubble.remove();
    });
    if (back.text) {
      if (box && !box.value.trim() && !listening) {
        box.value = back.text;
        box.dispatchEvent(new Event("input", { bubbles: true }));
      } else {
        var thread = document.getElementById("thread");
        var form = document.querySelector(".chat-form");
        if (thread) {
          var bubble = pendingBubble(back.text, thread);
          bubble.className = "bubble bubble-athlete bubble-not-sent";
          var label = form && form.getAttribute("data-not-sent");
          if (label) {
            bubble.querySelector(".bubble-who").textContent = label;
          }
          thread.appendChild(bubble);
        }
      }
    }
    var file = document.querySelector('.chat-form input[type="file"]');
    if (back.photos.length && file && !file.files.length && typeof DataTransfer === "function") {
      var chosen = new DataTransfer();
      back.photos.forEach(function (photo) { chosen.items.add(photo); });
      file.files = chosen.files;
      file.dispatchEvent(new Event("change", { bubbles: true }));
    }
  }

  /**
   * A provisional copy of the athlete's message.
   *
   * Built with createElement and textContent, never innerHTML: the text is
   * whatever they typed, and it goes into the page as text or not at all.
   */
  function pendingBubble(text, thread) {
    var bubble = document.createElement("div");
    bubble.className = "bubble bubble-athlete bubble-pending";

    var who = document.createElement("span");
    who.className = "bubble-who";
    // Reuse the label already on the page rather than hardcoding an English one,
    // which would be wrong for half the users.
    var existing = thread.querySelector(".bubble-athlete .bubble-who");
    who.textContent = existing ? existing.textContent.trim() : "";

    var body = document.createElement("div");
    body.className = "bubble-text";
    body.textContent = text;

    bubble.appendChild(who);
    bubble.appendChild(body);
    return bubble;
  }
})();

/* ---------------------------------------------------------------------------
 * Close the side drawer after picking a destination.
 *
 * The menu entries are in-page anchors, so the browser scrolls without loading
 * anything - and the checkbox that holds the drawer open stays checked, leaving
 * the drawer covering the section the athlete just asked to see.
 *
 * Enhancement only: with scripts blocked the drawer still opens, still scrolls,
 * and still closes from the × or the scrim.
 * ------------------------------------------------------------------------ */
(function () {
  var toggle = document.getElementById("menu-toggle");
  var panel = document.querySelector(".menu-panel");
  if (!toggle || !panel) {
    return;
  }
  panel.addEventListener("click", function (event) {
    if (event.target.closest("a")) {
      toggle.checked = false;
    }
  });

  // Escape closes it, which is what every drawer on every site does.
  document.addEventListener("keydown", function (event) {
    if (event.key === "Escape" && toggle.checked) {
      toggle.checked = false;
    }
  });
})();

/* ---------------------------------------------------------------------------
 * Activity charts.
 *
 * Runs only on a page carrying #charts with a data-activity-id: the activity page, and since
 * 05/12 the page of a finished app session whose row has the series (fragments/activity-charts). The series arrive already thinned to ~1,200 points by the
 * server, so there is nothing to downsample here - just draw.
 *
 * Everything lives in this file rather than inline in the template so the
 * Content-Security-Policy can stay at script-src 'self' with no exceptions.
 * ------------------------------------------------------------------------ */
(function () {
  const container = document.getElementById('charts');
  if (!container) {
    return;
  }

  /*
   * Chart.js is fetched here rather than from the layout. It is 205 KB - the largest
   * asset in the application - and this is the only page that draws anything, so
   * loading it from the layout meant every athlete downloaded it to look at a gym
   * schedule on their phone.
   *
   * The URL comes from the container's data-chart-src, written by Thymeleaf's @{},
   * because the resource chain fingerprints static files and the hashed name is not
   * something this file can know. A same-origin <script src> is allowed by
   * script-src 'self' exactly like the layout's own tags.
   */
  if (typeof Chart === 'undefined') {
    const src = container.dataset.chartSrc;
    if (!src) {
      return;
    }
    const tag = document.createElement('script');
    tag.src = src;
    tag.addEventListener('load', start);
    tag.addEventListener('error', function () {
      // The numbers above the charts are already on the page; drop the empty grids.
      container.querySelectorAll('.chart-box').forEach((box) => box.remove());
    });
    document.head.appendChild(tag);
    return;
  }
  start();

  function start() {
  const activityId = container.dataset.activityId;
  // One row per canvas on the page (EveryChartOnTheWorkoutPageIsServedTest). Power and cadence
  // since 24/09; a series the device never recorded removes its own box below.
  const charts = [
    { canvas: 'chart-hr', metric: 'hr', color: '#ff1e8e' },
    // Seconds per kilometre in the database, minutes and seconds on the page, the way a watch says
    // it: «il passo dev'essere min/km non s/km» (25/09), over a label reading 335,57.
    { canvas: 'chart-pace', metric: 'pace_s_km', color: '#2ee6ff', minutes: true },
    { canvas: 'chart-power', metric: 'power_w', color: '#b06cff' },
    { canvas: 'chart-cadence', metric: 'cadence', color: '#38ff9e' },
    { canvas: 'chart-altitude', metric: 'altitude_m', color: '#ffc233' },
    // The slope (13/12), worked out by the server from the height and the distance.
    { canvas: 'chart-grade', metric: 'grade_pct', color: '#9be15d' },
    // La dinamica di corsa (14/10): l'oscillazione in millimetri nel database, in centimetri qui, come la dice
    // l'orologio; il rapporto verticale in percento, il tempo di contatto in millisecondi.
    { canvas: 'chart-vertical-oscillation', metric: 'vertical_oscillation_mm', color: '#ff7a45', scale: 0.1 },
    { canvas: 'chart-vertical-ratio', metric: 'vertical_ratio', color: '#7aa2ff' },
    { canvas: 'chart-ground-contact', metric: 'ground_contact_ms', color: '#e8e86a' },
  ];

  const metrics = charts.map((c) => c.metric).join(',');

  fetch(`/api/activities/${activityId}/telemetry?metrics=${metrics}`, {
    headers: { Accept: 'application/json' },
    credentials: 'same-origin',
  })
    .then((response) => (response.ok ? response.json() : Promise.reject(response.status)))
    .then((series) => {
      charts.forEach((config) => {
        const data = series.find((s) => s.metric === config.metric);
        const canvas = document.getElementById(config.canvas);
        if (!data || !canvas) {
          return;
        }
        // A series with no readings at all (no power meter, treadmill without GPS)
        // gets no chart rather than an empty grid.
        if (!data.values.some((v) => v !== null)) {
          canvas.closest('.chart-box').remove();
          return;
        }
        drawChart(canvas, config.scale
          ? { ...data, values: data.values.map((v) => (v === null ? null : Math.round(v * config.scale * 10) / 10)) }
          : data, config);
      });
    })
    .catch(() => {
      // Charts are an enhancement: the numbers above them are already on the page.
      container.querySelectorAll('.chart-box').forEach((box) => box.remove());
    });

  // One value on the page at a time: a tap anywhere else - another chart, the page around them -
  // takes it away. Chart.js has no such event of its own: outside its plot a chart keeps the last one.
  document.addEventListener('click', (event) => {
    container.querySelectorAll('canvas').forEach((canvas) => {
      const chart = Chart.getChart(canvas);
      if (chart && canvas !== event.target && chart.tooltip.getActiveElements().length) {
        chart.setActiveElements([]);
        chart.tooltip.setActiveElements([], { x: 0, y: 0 });
        chart.update();
      }
    });
  });

  function drawChart(canvas, series, config) {
    // The ink of the theme the page is in, not a grey chosen for the dark one: on the light theme
    // the legend - the only name a chart has - was pale grey on white (seen on 24/09, with power and
    // cadence).
    const style = window.getComputedStyle(document.documentElement);
    const ink = style.getPropertyValue('--ink').trim() || '#c7cad3';
    const muted = style.getPropertyValue('--mut').trim() || '#8b8f9c';
    const line = style.getPropertyValue('--line-soft').trim() || 'rgba(255,255,255,.06)';
    // What a value reads as, on the axis and on the point touched: the pace in minutes and seconds.
    const asRead = config.minutes ? (value) => minutesAndSeconds(Math.round(value)) : null;
    new Chart(canvas, {
      type: 'line',
      data: {
        labels: series.offsets.map(minutesAndSeconds),
        datasets: [
          {
            // The legend is the page's, in the page's language: the metric's column name is
            // what it said before, «power_w (W)» on an Italian page.
            label: canvas.dataset.label,
            data: series.values,
            borderColor: config.color,
            borderWidth: 1.5,
            pointRadius: 0,
            tension: 0.2,
            // Null values become gaps instead of a line diving to zero.
            spanGaps: false,
          },
        ],
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        // A value shows where a finger asks for it, and nowhere else. With Chart.js's default events
        // a finger scrolling the page was a touchmove on every chart it crossed, and each one kept
        // a label nobody had asked for: «queste scritte non devono apparire di default ma solo quando
        // utente clicca un punto» (25/09). Dal 22/11 il dito tenuto e spostato di lato aggiorna il valore (la regola
        // dei grafici, «Il dito sui grafici»): il canvas ha touch-action: pan-y, quindi in verticale la pagina scorre e
        // il browser manda pointercancel, che qui sotto toglie il valore se il dito non si era mosso di lato.
        events: ['pointerdown', 'pointermove', 'click'],
        interaction: { mode: 'index', intersect: false },
        scales: {
          x: { ticks: { maxTicksLimit: 6, color: muted }, grid: { display: false } },
          y: config.minutes
            ? paceAxis(series.values, muted, line, asRead)
            : { ticks: { color: muted }, grid: { color: line } },
        },
        plugins: {
          legend: { labels: { color: ink } },
          // Sopra al punto, non sopra al dito: il dito copre quello che sta sotto (22/11).
          tooltip: { yAlign: 'bottom', ...(asRead ? { callbacks: { label: (item) => `${item.dataset.label}: ${asRead(item.parsed.y)}` } } : {}) },
        },
      },
    });
    // Un dito che parte sul grafico e scorre la pagina non è una domanda: il browser prende il gesto (pointercancel), e
    // senza uno spostamento di lato il valore se ne va, come in «Il dito sui grafici».
    let start = null;
    canvas.addEventListener('pointerdown', (event) => { start = { x: event.clientX, side: false }; });
    canvas.addEventListener('pointermove', (event) => {
      if (start && Math.abs(event.clientX - start.x) > 10) start.side = true;
    });
    canvas.addEventListener('pointerup', () => { start = null; });
    canvas.addEventListener('pointercancel', () => {
      const chart = Chart.getChart(canvas);
      if (chart && start && !start.side) {
        chart.setActiveElements([]);
        chart.tooltip.setActiveElements([], { x: 0, y: 0 });
        chart.update();
      }
      start = null;
    });
  }

  /**
   * The pace axis follows the run, fastest at the top as on a watch: from half a minute under its
   * fastest pace to half a minute over its slowest, on the half minute. «Ottimizzato ogni volta per
   * partire da poco sotto al minimo e arrivare a poco sopra al massimo» (25/09): 4:00-6:00 reads on
   * 3:30-6:30, 6:00-7:00 on 5:30-7:30. A second standing in a recovery no longer stretches it to
   * 60:00: paces slower than 15 min/km arrive as gaps (TelemetryQueryService).
   */
  function paceAxis(values, muted, line, asRead) {
    const moving = values.filter((v) => v !== null);
    const bounds = moving.length === 0 ? {} : {
      min: Math.max(0, Math.floor((Math.min(...moving) - 30) / 30) * 30),
      max: Math.ceil((Math.max(...moving) + 30) / 30) * 30,
    };
    return {
      reverse: true,
      ...bounds,
      // Round paces, at most seven: every half minute, minute, two or five. Given the bounds,
      // Chart.js divides the range evenly instead: 3:30-10:00 came out as 3:30 5:40 7:50 10:00.
      afterBuildTicks: (scale) => {
        const step = [30, 60, 120, 300].find((s) => (scale.max - scale.min) / s <= 6) || 600;
        const ticks = [];
        for (let pace = Math.ceil(scale.min / step) * step; pace <= scale.max; pace += step) {
          ticks.push({ value: pace });
        }
        scale.ticks = ticks;
      },
      ticks: { color: muted, callback: asRead },
      grid: { color: line },
    };
  }

  /** Whole seconds as m:ss - the time since the start, and the pace: what a runner reads off a watch. */
  function minutesAndSeconds(seconds) {
    const minutes = Math.floor(seconds / 60);
    const rest = seconds % 60;
    return `${minutes}:${String(rest).padStart(2, '0')}`;
  }
  }
})();

/* ---------------------------------------------------------------------------
 * Un microfono dimenticato acceso si spegne da solo (02/11).
 *
 * Luca: «il microfono toccato deve sempre avviare trascrizione ovunque, ritoccato smettere di registrare, se dimenticato
 * acceso dopo 5 secondi si disattiva da solo». Dimenticato vuol dire che non arriva piu' niente: SILENZIO_MS senza un
 * risultato nuovo del riconoscimento, contati da quando ascolta davvero (l'evento 'start': prima puo' esserci la domanda
 * del permesso, che non e' silenzio) o dall'ultimo risultato, anche provvisorio - mentre si parla ne arriva uno ogni
 * poche decine di millisecondi. Ogni modulo che detta passa la sua fermata (ferma, la stessa del secondo tocco): stop e
 * non abort, cosi' le ultime parole arrivano ancora nella casella; il microfono del telefono si libera, e quello che si
 * e' capito resta li' e aspetta la freccia - non parte niente (Luca, 02/11: «dopo 5 secondi di silenzio totale [...] viene
 * trascritta e attende l'invio»). Non conta col dito giu' sul microfono: chi tiene premuto non ha dimenticato niente.
 * myonoSilenzio(ferma) da' { ancora, basta }: ancora() riparte da capo, basta() non chiude piu'.
 * ------------------------------------------------------------------------- */
window.myonoSilenzio = (function () {
  "use strict";
  var SILENZIO_MS = 5000;
  return function (chiudi) {
    var attesa = 0;
    function basta() {
      window.clearTimeout(attesa);
      attesa = 0;
    }
    return {
      ancora: function () {
        basta();
        attesa = window.setTimeout(function () {
          attesa = 0;
          chiudi();
        }, SILENZIO_MS);
      },
      basta: basta
    };
  };
})();

/* ---------------------------------------------------------------------------
 * Il dito sul microfono: un tocco, o tenuto premuto (02/11).
 *
 * Luca: «il microfono deve funzionare esattamente come funziona in questa chat. Se io tengo premuto, quando mollo parte in
 * automatico l'invio della trascrizione. Se io schiaccio una volta parte la cattura e dopo 5 secondi di silenzio totale
 * parte e viene trascritta e attende l'invio. Oppure nel momento che lo schiaccio di nuovo smette di ascoltare e devo
 * mandare io l'invio. Monitor nutrizionale deve funzionare allo stesso identico modo». Due microfoni, una regola:
 * myonoDito(selettore, { giu, tocco, tenuto, via }), con il bottone che il dito ha premuto.
 *
 * - giu: il dito si posa. Chi detta comincia ad ascoltare qui, dentro al gesto: chi tiene premuto parla dal primo istante,
 *   e non si sa ancora se sara' un tocco.
 * - All'alzata decide quanto e' durato: meno di TIENI_MS e' tocco, di piu' e' tenuto. Alzato fuori dal bottone, o con il
 *   gesto preso dal browser (pointercancel), e' via: si lascia perdere, come spostando il dito nel gesto sul «+».
 * - Il click che il browser manda dopo l'alzata si mangia, perche' ha gia' deciso il dito; un click senza dito (la
 *   tastiera) non passa da qui, e il modulo lo tratta come un tocco. Il mangiare si disarma al dito dopo e dopo MANGIA_MS,
 *   dal 22/12 due secondi come il gesto sul «+» (su un telefono lento il click arriva quasi un secondo dopo il dito):
 *   un ascolto che aspetta un evento che puo' non arrivare si disarma da solo
 *   (src/main/resources/static/CLAUDE.md).
 *
 * TIENI_MS 500: la soglia del tocco lungo di iPhone e Android, e un tocco dura meno di due decimi. Il gesto sul «+» tiene
 * il suo secondo prima di cominciare (MICROFONO_MS), perche' li' il dito passa sopra al microfono per arrivare alle altre
 * due tessere; qui il dito e' gia' sul microfono.
 * ------------------------------------------------------------------------- */
window.myonoDito = (function () {
  "use strict";
  var TIENI_MS = 500;
  var MANGIA_MS = 2000;
  return function (selettore, fa) {
    var dito = null;  // { id, bottone, inizio }: il dito giu' adesso
    var mangia = 0;   // fino a quando il click sul bottone va mangiato
    document.addEventListener('pointerdown', function (evento) {
      mangia = 0;
      var bottone = evento.target instanceof Element ? evento.target.closest(selettore) : null;
      if (!bottone || evento.button > 0 || dito) return;
      dito = { id: evento.pointerId, bottone: bottone, inizio: Date.now() };
      try {
        bottone.setPointerCapture(evento.pointerId);
      } catch (e) {
        // senza cattura l'alzata arriva lo stesso al documento
      }
      fa.giu(bottone);
    });
    function fine(evento, preso) {
      if (!dito || evento.pointerId !== dito.id) return;
      var d = dito;
      dito = null;
      mangia = Date.now() + MANGIA_MS;
      var sotto = preso ? null : document.elementFromPoint(evento.clientX, evento.clientY);
      if (!sotto || !d.bottone.contains(sotto)) {
        fa.via(d.bottone);
      } else if (Date.now() - d.inizio < TIENI_MS) {
        fa.tocco(d.bottone);
      } else {
        fa.tenuto(d.bottone);
      }
    }
    document.addEventListener('pointerup', function (evento) { fine(evento, false); });
    document.addEventListener('pointercancel', function (evento) { fine(evento, true); });
    // Tenuto premuto, Android apre il menu del collegamento (il microfono della barra e' un <a>): qui il dito parla.
    document.addEventListener('contextmenu', function (evento) {
      if (evento.target instanceof Element && evento.target.closest(selettore)) {
        evento.preventDefault();
      }
    });
    document.addEventListener('click', function (evento) {
      if (Date.now() < mangia && evento.target instanceof Element && evento.target.closest(selettore)) {
        mangia = 0;
        evento.preventDefault();
        evento.stopImmediatePropagation();
      }
    }, true);
  };
})();

/* ---------------------------------------------------------------------------
 * Dettare in una casella: il microfono dentro al campo del pasto (05/10).
 *
 * Luca, sulla piega «Registra un pasto» con la tastiera aperta: «Manca la possibilità di inserimento vocale qua».
 * Un bottone [data-dictate] dentro al contenitore del campo: si accende solo dove il browser sa trascrivere (nasce
 * hidden, e senza Web Speech API resta cosi'), e detta nella casella accanto finche' non lo si preme di nuovo, o finche'
 * il pasto non parte, la pagina non va dietro (chiudi, sotto) o nessuno parla per cinque secondi (myonoSilenzio). Non
 * manda niente: il pasto parte con la sua freccia, dopo averlo riletto - un'interazione col modello e' un costo, e una
 * parola capita male si corregge prima. Come la chat: il riconoscimento sta nel browser, al server arriva il testo.
 *
 * Dal 29/11 anche nell'app Android (Luca, su «Riorganizza la settimana»: «aggiungi anche il microfono per parlare anziché
 * scrivere»): la WebView non ha il riconoscimento del browser, e senza il pezzo nativo il bottone restava nascosto. Si sceglie
 * come la chat, prima il ponte (native-voice.js, caricato prima di questo file).
 * ------------------------------------------------------------------------ */
(function () {
  'use strict';
  const nativeVoice = window.myonoNativeVoice || null;
  const Riconoscitore = (nativeVoice && nativeVoice.Recognition) || window.SpeechRecognition
    || window.webkitSpeechRecognition;
  if (!Riconoscitore) {
    return; // il bottone resta nascosto: dove non si trascrive, non si promette
  }

  function accendi() {
    document.querySelectorAll('button[data-dictate][hidden]').forEach((bottone) => {
      bottone.hidden = false;
      if (bottone.parentElement) {
        bottone.parentElement.classList.add('has-dictate');
      }
    });
  }
  accendi();
  window.myonoPagina.quando(accendi);
  document.body.addEventListener('htmx:afterSwap', accendi);

  let ascolto = null;  // la sessione in corso, una sola per pagina
  let acceso = null;   // il bottone che l'ha aperta
  let campo = null;    // la casella in cui detta
  let partenza = '';   // quello che c'era gia' scritto: si aggiunge, non si scrive sopra
  let tenuto = false;  // il dito e' giu' sul microfono: il silenzio non conta
  let mandaAllaFine = false; // tenuto e alzato: il pasto parte quando arrivano le ultime parole
  let premutoInAscolto = false; // il dito si e' posato su un microfono che ascoltava gia': e' il secondo tocco
  const silenzio = window.myonoSilenzio(ferma); // dimenticato acceso, si ferma da solo

  function spegni() {
    silenzio.basta();
    if (acceso) {
      acceso.classList.remove('is-listening');
      acceso.setAttribute('aria-label', acceso.dataset.idleLabel || acceso.getAttribute('aria-label'));
    }
    acceso = null;
    ascolto = null;
  }

  /*
   * Comincia ad ascoltare nella casella accanto al bottone. Quello che c'e' gia' scritto resta, e il detto si aggiunge
   * dopo uno spazio (Luca, 02/11: chi si e' fermato a pensare e ha visto il microfono spegnersi «deve poter riavviare una
   * seconda volta il microfono senza sovrascrivere ma aggiungendo»). conIlDito: il dito e' ancora giu'.
   */
  function avvia(bottone, conIlDito) {
    campo = bottone.parentElement && bottone.parentElement.querySelector('input[type="text"], textarea');
    if (!campo) {
      return;
    }
    partenza = campo.value.trim();
    tenuto = !!conIlDito;
    mandaAllaFine = false;
    let detto = '';
    const dove = campo;
    const base = partenza;
    // Una sessione vecchia (chiusa con abort, e una nuova gia' partita) non tocca piu' niente: ogni ascolto guarda se e'
    // ancora lei.
    const questo = ascolto = new Riconoscitore();
    questo.lang = document.documentElement.lang === 'it' ? 'it-IT' : 'en-GB';
    questo.continuous = true;
    questo.interimResults = true;
    questo.onstart = () => {
      if (ascolto === questo && !tenuto) {
        silenzio.ancora();
      }
    };
    questo.onresult = (e) => {
      if (ascolto !== questo) {
        return;
      }
      if (!tenuto) {
        silenzio.ancora();
      }
      let provvisorio = '';
      for (let i = e.resultIndex; i < e.results.length; i++) {
        const pezzo = e.results[i][0].transcript.trim();
        if (e.results[i].isFinal) {
          detto = detto ? detto + ' ' + pezzo : pezzo;
        } else {
          provvisorio = provvisorio ? provvisorio + ' ' + pezzo : pezzo;
        }
      }
      scrivi(dove, [base, detto, provvisorio].filter(Boolean).join(' '));
    };
    questo.onend = () => {
      if (ascolto !== questo) {
        return;
      }
      const manda = mandaAllaFine;
      mandaAllaFine = false;
      spegni();
      // Tenuto e alzato: parte il pasto, per la strada della sua freccia (requestSubmit: htmx e la validazione).
      if (manda && dove.form && dove.value.trim()) {
        dove.form.requestSubmit();
      }
    };
    questo.onerror = () => {
      if (ascolto === questo) {
        mandaAllaFine = false; // un permesso negato non e' un pasto
        spegni();
      }
    };
    acceso = bottone;
    bottone.dataset.idleLabel = bottone.getAttribute('aria-label');
    if (bottone.dataset.listeningLabel) {
      bottone.setAttribute('aria-label', bottone.dataset.listeningLabel);
    }
    bottone.classList.add('is-listening');
    try {
      ascolto.start();
    } catch (e) {
      spegni(); // gia' in ascolto altrove, o il permesso negato: il campo resta com'era
    }
  }
  /*
   * The words in the box, never past its maxlength (23/12). A value set by a script ignores that limit, and the server cut the
   * rest without a word: of a request dictated for three gym cards the coach read half, and wrote the wrong cards. At the
   * limit the box keeps the whole words that fit, the microphone stops and a line under the box says so.
   */
  function scrivi(dove, parole) {
    const tetto = dove.maxLength;
    const pieno = tetto > 0 && parole.length > tetto;
    const taglio = pieno ? parole.lastIndexOf(' ', tetto) : -1;
    dove.value = pieno ? parole.slice(0, taglio > 0 ? taglio : tetto) : parole;
    dove.dispatchEvent(new Event('input', { bubbles: true }));
    if (!pieno) {
      return;
    }
    ferma();
    const frase = document.getElementById('validation-messages')?.dataset.dictationFull;
    if (frase && dove.form) {
      dove.setCustomValidity(frase.replace('{0}', String(tetto)));
      window.myonoShowInvalid(dove);
      dove.setCustomValidity('');
    }
  }
  /*
   * Smette di ascoltare e aspetta la freccia: il secondo tocco e il silenzio. stop e non abort: le ultime parole arrivano
   * ancora nella casella, e "end" spegne il segno e libera il microfono del telefono.
   */
  function ferma() {
    if (ascolto) {
      try {
        ascolto.stop();
      } catch (e) {
        spegni();
      }
    }
  }
  /*
   * Chiude l'ascolto subito, e con lui il microfono del telefono. abort e non stop: dopo stop il riconoscitore puo'
   * ancora scrivere le ultime parole, e le scriverebbe in una casella appena mandata o svuotata.
   */
  function chiudi() {
    if (ascolto) {
      mandaAllaFine = false;
      try { ascolto.abort(); } catch (e) { /* gia' chiusa */ }
      spegni();
    }
  }
  /** Il dito spostato via mentre era giu': lascia perdere, e la casella torna com'era prima di parlare. */
  function lascia() {
    const dove = campo;
    chiudi();
    if (dove) {
      dove.value = partenza;
      dove.dispatchEvent(new Event('input', { bubbles: true }));
    }
  }

  window.myonoDito('button[data-dictate]', {
    giu: (bottone) => {
      premutoInAscolto = !!ascolto;
      if (!ascolto) {
        avvia(bottone, true);
      }
    },
    // Toccato: se l'aveva appena acceso continua ad ascoltare senza il dito; se ascoltava gia', smette e aspetta la freccia.
    tocco: () => {
      if (premutoInAscolto) {
        ferma();
      } else if (ascolto) {
        tenuto = false;
        silenzio.ancora();
      }
    },
    // Tenuto e alzato: smette e manda il pasto. Su un microfono che ascoltava gia' e' il secondo tocco, lungo: smette.
    tenuto: () => {
      if (!premutoInAscolto) {
        mandaAllaFine = true;
      }
      ferma();
    },
    via: () => {
      if (!premutoInAscolto) {
        lascia();
      }
    }
  });
  // Il click senza dito (la tastiera, uno screen reader): un tocco.
  document.addEventListener('click', (evento) => {
    const bottone = evento.target.closest ? evento.target.closest('button[data-dictate]') : null;
    if (!bottone) {
      return;
    }
    evento.preventDefault();
    if (ascolto) {
      ferma();
    } else {
      avvia(bottone, false);
    }
  });
  // Una pagina che cambia sotto chiude l'ascolto: la casella a cui scriveva non c'e' piu'.
  window.myonoPagina.quando(chiudi);
  /*
   * Il pasto mandato chiude l'ascolto (Luca, 02/11, dall'app su iPhone: «Se io schiaccio il tasto invia, viene inviata la
   * trascrizione di ciò che ho detto, ma il microfono rimane attivo e rimane l'icona di microfono attivo»). L'ascolto si
   * chiudeva solo ripremendo il microfono: la freccia mandava il pasto, lo scambio toglieva la casella, e il riconoscimento
   * continuo restava acceso a scrivere in una casella che non c'era piu', con il microfono del telefono preso e la musica
   * delle altre app ferma. In cattura, prima di htmx: il pasto parte con quello che c'e' scritto adesso.
   */
  document.addEventListener('submit', (evento) => {
    const campo = acceso && acceso.parentElement && acceso.parentElement.querySelector('input[type="text"], textarea');
    if (ascolto && campo && campo.form === evento.target) {
      chiudi();
    }
  }, true);
  // L'app che va dietro (un'altra app, lo schermo bloccato) chiude l'ascolto: nessuno sta piu' guardando la casella.
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'hidden') {
      chiudi();
    }
  });
})();

/* ---------------------------------------------------------------------------
 * La barra delle azioni (02/11, DA-FARE §62).
 *
 * Il «+» al centro della barra in basso apre la seconda barra (il pasto, il microfono, l'allenamento). Si apre e si
 * chiude da sola, con la casella actions-toggle e il foglio di stile, anche senza script; qui ci sono le tre chiusure
 * che una casella non sa fare: toccando fuori dalle due barre, con Esc, e cambiando pagina (Home, Calendario e Chat
 * cambiano senza ricaricare, e le barre restano). Tranne mentre il microfono ascolta: e' nella seconda barra, e il
 * secondo tocco, quello che lo ferma, deve trovarlo dov'era. Quando smette di ascoltare la barra si chiude.
 * ------------------------------------------------------------------------ */
(function () {
  const casella = document.getElementById('actions-toggle');
  if (!casella) {
    return;
  }
  const microfono = () => document.getElementById('mic-button');
  const ascolta = () => {
    const mic = microfono();
    return !!mic && mic.classList.contains('listening');
  };
  // Il microfono premuto fuori dalla chat porta alla chat mentre comincia ad ascoltare, e il cambio di pagina puo'
  // arrivare prima che il browser dica «sto ascoltando»: quel cambio di pagina, uno solo, non chiude la barra.
  let versoLaChat = false;
  // Il gesto sul «+» in corso (sotto): finche' il dito e' giu' la barra non si chiude da sola - la dettatura annullata
  // spostando il dito la chiudeva sotto al dito, e le altre due tessere non si potevano piu' scegliere (Luca, 02/11).
  let gesto = null;       // { id, inizio, eraAperta, scelta, mossa, attesa, parla }
  // Ogni apertura e chiusura lo dice alla campana, che con la barra aperta sta sotto il «+» (06/11, myonoOnda.barra): quelle
  // dello script passano da qui, il tocco sulla <label> dal `change`. Una casella cambiata dallo script non manda `change`.
  function avvisaLaCampana() {
    if (window.myonoOnda && window.myonoOnda.barra) {
      window.myonoOnda.barra();
    }
  }
  function metti(aperta) {
    casella.checked = aperta;
    avvisaLaCampana();
  }
  casella.addEventListener('change', avvisaLaCampana);
  function chiudi(perLaPagina) {
    if (!casella.checked || ascolta() || gesto) {
      return;
    }
    if (perLaPagina === true && versoLaChat) {
      versoLaChat = false;
      return;
    }
    metti(false);
  }
  // Dal 02/11 il microfono comincia al dito giu' (myonoDito), e la chat puo' arrivare prima del click: si guarda anche li'.
  ['pointerdown', 'click'].forEach((tipo) => document.addEventListener(tipo, (event) => {
    if (event.target instanceof Element && event.target.closest('#mic-button')) {
      versoLaChat = true;
    }
  }, true));
  // In cattura: un tocco fuori chiude prima che qualunque altra cosa lo usi, e il tocco va comunque dove andava.
  document.addEventListener('pointerdown', (event) => {
    if (!casella.checked || !(event.target instanceof Element)) {
      return;
    }
    if (event.target.closest('.actions-bar, .actions-fab, .actions-scrim')) {
      return; // il «+» e il velo di Vetro la chiudono da se', e le tessere portano dove portano
    }
    chiudi();
  }, true);
  document.addEventListener('keydown', (event) => {
    if (event.key === 'Escape') {
      chiudi();
    }
  });
  window.myonoPagina.quando(() => chiudi(true));
  // Finito di ascoltare (mandata la domanda, o fermato), la barra non serve piu'.
  const mic = microfono();
  if (mic && 'MutationObserver' in window) {
    // Solo il passaggio da «ascolta» a «non ascolta»: la classe cambia anche per il battito del tocco (is-tapped-icon),
    // e chiudere a ogni cambio chiudeva la barra sotto al dito che premeva il microfono.
    let eraInAscolto = ascolta();
    new MutationObserver(() => {
      const ora = ascolta();
      if (eraInAscolto && !ora) {
        versoLaChat = false;
        chiudi();
      }
      // E comincia ad ascoltare, la barra si apre: il microfono che ascolta si vede, e si ritocca per fermarlo. La chat
      // arrivata ricaricando (?detta=1, fino al 02/11) ascoltava con la barra chiusa, e niente diceva che il microfono era
      // acceso; resta per ogni ascolto che parte con la barra chiusa.
      if (!eraInAscolto && ora) {
        metti(true);
      }
      eraInAscolto = ora;
    }).observe(mic, { attributes: true, attributeFilter: ['class'] });
  }

  /*
   * IL GESTO SUL «+» (02/11, Luca: «premendo il più appaiono e lasciandolo scompaiono, mentre sono attive disattivo scroll
   * e utente può spostare il dito su una icona, questa si espande per segnalare che è selezionata e utente rilasciando
   * attiva l'icona come se la cliccasse»; e alle domande: tocco veloce come prima, il microfono si tiene premuto per
   * parlare, una vibrazione, l'icona a 1,2).
   *
   * - Il dito sul «+» apre la seconda barra subito. Finche' resta giu' la pagina non scorre: il «+» ha touch-action: none
   *   (app.css), quindi il browser non prende il gesto per se', e il dito e' catturato dal «+» (setPointerCapture).
   * - Dove sta il dito lo dice elementFromPoint: la tessera sotto si ingrandisce (`is-chosen`, 1,5 in app.css) con un tic
   *   (myonoTic).
   * - Alzato su una tessera, la tessera si tocca (click). Il microfono no: si tiene premuto per parlare - comincia ad
   *   ascoltare dopo mezzo secondo di dito fermo (MICROFONO_MS: passandoci sopra partiva; un secondo fino al 06/11), alzato li' manda, spostato via
   *   lascia perdere (myonoMicrofono), e le altre due si possono ancora scegliere: finche' il dito e' giu' la barra non si
   *   chiude da sola (chiudi guarda il gesto). Dove la dettatura non c'e' (Firefox), il microfono e' un collegamento alla
   *   chat come le altre tessere.
   * - Alzato altrove si chiude. Alzato sul «+» senza aver scelto niente e presto (TOCCO_MS) e' il tocco veloce di
   *   sempre: la barra resta aperta, e un tocco sul «+» con la barra aperta la chiude.
   * - Il click che il browser manda alla <label> dopo il rilascio la riaprirebbe o chiuderebbe una seconda volta: lo si
   *   mangia, una volta. Un ascolto che aspetta un evento che puo' non arrivare si disarma da solo
   *   (src/main/resources/static/CLAUDE.md): al pointerdown dopo, e dopo MANGIA_MS.
   */
  const piu = document.querySelector('label.actions-fab');
  const barra = document.getElementById('actions-bar');
  const TOCCO_MS = 350;
  // Two seconds since 22/12 (600 ms before): on a slow phone the browser's click came 800-970 ms after the finger left, was not
  // eaten, and closed the menu the same touch had just opened (7 openings out of 10, measured with the CPU slowed down 8 times).
  const MANGIA_MS = 2000;
  // Il dito fermo sul microfono prima di ascoltare (Luca, 02/11: «metti in ritardo di un secondo di tocco prima di
  // avviare il microfono sennò anche solo passandoci sopra il dito si attiva»): sta fra le altre due, e il dito ci passa.
  // Dal 06/11 mezzo secondo (Luca: «è necessario tenere il dito fermo sul microfono per quasi un secondo per attivarlo.
  // Abbassalo a 0,5 secondi»): passandoci sopra il dito ci resta meno di cosi'.
  const MICROFONO_MS = 500;
  let mangiaClick = 0;    // fino a quando il click sulla <label> va mangiato
  if (piu && barra) {
    const tessere = () => barra.querySelectorAll(':scope > .mic-fab');
    const dettatura = () => window.myonoMicrofono && document.getElementById('mic-button');

    function scegli(tessera) {
      if (!gesto || gesto.scelta === tessera) {
        return;
      }
      const mic = dettatura();
      if (gesto.scelta) {
        gesto.scelta.classList.remove('is-chosen');
        if (mic && gesto.scelta === mic) {
          window.clearTimeout(gesto.attesa);
          if (gesto.parla) {
            gesto.parla = false;
            window.myonoMicrofono.lascia();
          }
        }
      }
      gesto.scelta = tessera;
      if (!tessera) {
        return;
      }
      gesto.mossa = true;
      tessera.classList.add('is-chosen');
      if (typeof window.myonoTic === 'function') {
        window.myonoTic();
      }
      if (mic && tessera === mic) {
        const questo = gesto;
        questo.attesa = window.setTimeout(() => {
          if (gesto !== questo || questo.scelta !== mic) {
            return;
          }
          questo.parla = true;
          versoLaChat = true;
          window.myonoMicrofono.parla();
          if (typeof window.myonoTic === 'function') {
            window.myonoTic();
          }
        }, MICROFONO_MS);
      }
    }

    /*
     * TUTTA LA BARRA (04/11, Luca: «anche queste icone della barra principale abbiano logica di trascinamento e attivazione al
     * rilascio e anche loro devono ingrandirsi quando arrivate [...] spostando dito fuori si disattivano. Nel momento in cui il
     * dito passa sopra il più, si aprono le tre icone secondarie. Se il dito esce dal più lateralmente, si richiudono [...]
     * mentre se il dito passa sopra toccandole, rimane come adesso»). Il gesto parte da qualunque icona della barra, e la
     * barra cattura il dito: l'icona sotto il dito si ingrandisce (`is-chosen`) con un tic, alzato su un'icona la si tocca,
     * alzato fuori dalla barra non succede niente. Il «+» toccato dal dito apre la seconda barra; uscendo dal «+» di lato
     * (non verso l'alto, dove ci sono le tessere) si richiude, se l'aveva aperta questo gesto.
     */
    const barraSotto = piu.closest('.bottom-bar');
    const icone = () => barraSotto.querySelectorAll(':scope > .bar-icon');
    let cliccoIo = false;   // il click che il gesto fa da se', che non va mangiato

    function dove(event) {
      const qui = document.elementFromPoint(event.clientX, event.clientY);
      if (!qui || !qui.closest) {
        return {};
      }
      const tessera = qui.closest('.actions-bar > .mic-fab');
      if (tessera && barra.contains(tessera) && casella.checked) {
        return { tessera };
      }
      if (piu.contains(qui)) {
        return { piu: true };
      }
      const icona = qui.closest('.bottom-bar > .bar-icon');
      if (icona && barraSotto.contains(icona)) {
        return { icona };
      }
      return { sopra: event.clientY < piu.getBoundingClientRect().top };
    }

    /* Il tic del dito, dove il click che arriva non e' quello del dito (sintetico, o mangiato). */
    function tic() {
      if (typeof window.myonoTic === 'function') {
        window.myonoTic();
      }
    }

    function puntaIcona(icona) {
      if (!gesto || gesto.icona === icona) {
        return;
      }
      if (gesto.icona) {
        gesto.icona.classList.remove('is-chosen');
      }
      gesto.icona = icona;
      if (icona) {
        icona.classList.add('is-chosen');
        if (typeof window.myonoTic === 'function') {
          window.myonoTic();
        }
      }
    }

    /*
     * La campana segue il dito (04/11, il modulo «Il filo della barra in basso», myonoOnda.dito): sotto il dito sulla barra,
     * ferma e allargata sull'icona che il dito ha scelto. Sul «+», e salendo alle tessere che ha aperto, sta centrata sotto il
     * «+» (myonoOnda.sotto; non e' una pagina, non si allarga): fino al 05/11 seguiva la x del dito sul «+» e poi restava li',
     * fino a 22 punti fuori centro col dito vero - Luca: «la barra deve sempre centrarsi bene su icona +». Fuori dalla
     * barra, partito da un'icona e con le tessere chiuse, fa l'elastico (myonoOnda.tira); sopra la barra altrimenti resta dov'era.
     */
    function campana(event, qui) {
      if (!window.myonoOnda || !window.myonoOnda.dito) {
        return;
      }
      // Sul «+», e salendo alle tessere che ha aperto: centrata sotto il «+» (05/11).
      if (qui.piu || (casella.checked && (qui.tessera || qui.sopra))) {
        window.myonoOnda.sotto(piu);
        return;
      }
      // Fuori dalla barra, partito da un'icona e con le tre tessere chiuse: la campana resta alzata e la cima punta il dito
      // (la campana elastico, 04/11).
      if (!qui.tessera && !qui.icona && gesto && !gesto.daPiu && !casella.checked
          && window.myonoOnda.tira && fuoriDallaBarra(event)) {
        window.myonoOnda.tira(event.clientX, event.clientY);
        return;
      }
      if (qui.tessera || qui.sopra) {
        return;
      }
      window.myonoOnda.dito(event.clientX, qui.icona || null);
    }

    function fuoriDallaBarra(event) {
      const r = barraSotto.getBoundingClientRect();
      return event.clientX < r.left || event.clientX > r.right || event.clientY < r.top || event.clientY > r.bottom;
    }

    function segui(event) {
      // Ancora fermo sull'icona da cui e' partito, prima del tocco prolungato: niente sale (04/11, Luca: «le icone devono
      // rimanere immobili col tocco normale. Devono alzarsi solo quando le evidenzio col tocco prolungato»). Spostato su
      // un'altra icona, o fuori, e' un gesto voluto: sale subito.
      if (gesto && !gesto.alzata) {
        if (dove(event).icona === gesto.partenza) {
          return;
        }
        gesto.alzata = true;
        window.clearTimeout(gesto.alza);
      }
      const qui = dove(event);
      campana(event, qui);
      if (qui.tessera) {
        puntaIcona(null);
        scegli(qui.tessera);
        return;
      }
      scegli(null);
      if (qui.piu) {
        puntaIcona(null);
        if (!casella.checked) {
          metti(true);
          gesto.aperta = true;
          if (typeof window.myonoTic === 'function') {
            window.myonoTic();
          }
        }
        gesto.suPiu = true;
        return;
      }
      if (qui.icona && qui.icona !== gesto.partenza) {
        gesto.mossa = true;
      }
      puntaIcona(qui.icona || null);
      // Uscito dal «+» di lato, o sulle altre icone: le tre si richiudono, se le aveva aperte questo gesto. Verso l'alto
      // restano: e' la strada per le tessere.
      if (gesto.suPiu && gesto.aperta && (qui.icona || !qui.sopra)) {
        metti(false);
        gesto.aperta = false;
      }
      if (qui.icona || !qui.sopra) {
        gesto.suPiu = false;
      }
    }

    barraSotto.addEventListener('pointerdown', (event) => {
      if (event.button > 0 || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) {
        return;
      }
      const target = event.target instanceof Element ? event.target : null;
      const sulPiu = !!(target && piu.contains(target));
      const icona = target ? target.closest('.bottom-bar > .bar-icon') : null;
      if (!sulPiu && !icona) {
        return;
      }
      gesto = { id: event.pointerId, inizio: Date.now(), eraAperta: casella.checked, scelta: null, mossa: false,
        icona: null, partenza: icona, aperta: false, suPiu: sulPiu, daPiu: sulPiu };
      if (sulPiu) {
        gesto.aperta = !casella.checked;
        metti(true);
        gesto.alzata = true;
        campana(event, { piu: true });
      } else {
        // Un'icona sale, e la campana con lei, solo col dito tenuto (TOCCO_MS): un tocco veloce la lascia ferma, e la pagina
        // nuova arriva con la campana che scorre (myonoOnda.vai).
        gesto.alzata = false;
        const id = event.pointerId;
        const x = event.clientX;
        gesto.alza = window.setTimeout(() => {
          if (!gesto || gesto.id !== id || gesto.alzata) {
            return;
          }
          gesto.alzata = true;
          puntaIcona(icona);
          campana({ clientX: x, clientY: 0 }, { icona });
        }, TOCCO_MS);
      }
      try {
        barraSotto.setPointerCapture(event.pointerId);
      } catch (e) {
        // senza cattura i movimenti arrivano lo stesso finche' il dito resta sulla pagina
      }
    });

    barraSotto.addEventListener('pointermove', (event) => {
      if (!gesto || event.pointerId !== gesto.id) {
        return;
      }
      segui(event);
    });

    function clicca(cosa) {
      cliccoIo = true;
      try {
        cosa.click();
      } finally {
        cliccoIo = false;
      }
    }

    function fine(event, annullato) {
      if (!gesto || event.pointerId !== gesto.id) {
        return;
      }
      const g = gesto;
      const qui = annullato ? {} : dove(event);
      const tessera = qui.tessera || null;
      if (g.scelta && g.scelta !== tessera) {
        scegli(null);
      }
      window.clearTimeout(g.attesa);
      window.clearTimeout(g.alza);
      gesto = null;
      mangiaClick = Date.now() + MANGIA_MS;
      // La campana torna sotto la pagina in cui si e', o resta sotto il «+» se la barra resta aperta (metti); se il rilascio
      // apre un'altra pagina, la porta li' myonoOnda.vai.
      if (window.myonoOnda && window.myonoOnda.lascia) {
        window.myonoOnda.lascia();
      }
      tessere().forEach((t) => t.classList.remove('is-chosen'));
      icone().forEach((i) => i.classList.remove('is-chosen'));
      const mic = dettatura();
      if (tessera && mic && tessera === mic) {
        if (g.parla) {
          window.myonoMicrofono.manda();
          return; // la barra si chiude da se' quando smette di ascoltare
        }
        // Alzato prima del secondo: non ha detto niente, e la barra si chiude.
        metti(false);
        return;
      }
      if (tessera) {
        metti(false);
        clicca(tessera);
        return;
      }
      if (qui.icona) {
        // Alzato su un'icona della barra: la si tocca, come un tocco. La seconda barra, se c'era, si chiude. Col tocco
        // veloce l'icona non era salita e non aveva vibrato, e il click che parte da qui e' sintetico: il tic di ogni tocco
        // lo salta (06/11, Luca: «Se premo le icone della barra senza trascinare non c'è feedback aptico»).
        if (qui.icona !== g.icona) {
          tic();
        }
        metti(false);
        clicca(qui.icona);
        return;
      }
      if (qui.piu && g.daPiu && !g.mossa && Date.now() - g.inizio < TOCCO_MS) {
        // Il tocco veloce sul «+»: apre e resta aperta; con la barra gia' aperta, la chiude. Il click del «+» si mangia, e
        // con lui il tic di ogni tocco: lo si da' qui.
        tic();
        metti(!g.eraAperta);
        return;
      }
      // Alzato altrove - fuori dalla barra, o sul «+» dopo un giro: niente si attiva, e la seconda barra si chiude.
      metti(false);
    }
    barraSotto.addEventListener('pointerup', (event) => fine(event, false));
    barraSotto.addEventListener('pointercancel', (event) => fine(event, true));

    // Il click che il browser manda dopo il gesto (alla <label> del «+», o all'icona): il gesto ha gia' deciso. Lo si mangia
    // una volta, in cattura e prima del passaggio fra le pagine senza ricaricare; il tocco dopo lo disarma.
    document.addEventListener('click', (event) => {
      if (cliccoIo || Date.now() >= mangiaClick) {
        return;
      }
      const target = event.target instanceof Element ? event.target : null;
      if (target && (target.closest('.bottom-bar') || target.closest('label.actions-fab'))) {
        mangiaClick = 0;
        event.preventDefault();
        event.stopImmediatePropagation();
      }
    }, true);
    document.addEventListener('pointerdown', (event) => {
      if (!(event.target instanceof Element) || !event.target.closest('.bottom-bar')) {
        mangiaClick = 0;
      }
    }, true);
  }
})();

/* ---------------------------------------------------------------------------
 * Voice dictation for the chat (RF-10).
 *
 * Progressive enhancement, and note which way round it goes: the control in the
 * bar is a link to the coach that works with no JavaScript at all, and this
 * function upgrades it into a microphone in a browser with the Web Speech API
 * (Firefox, for one, has none). Without it the control stays a link, which is
 * why it is never hidden and never inert. Dal 23/10 si detta sempre nella chat:
 * premuto altrove, porta alla chat e comincia ad ascoltare nello stesso tocco.
 *
 * The recognition runs entirely in the browser. Only the transcribed text is
 * submitted, and only when the athlete presses send - no audio ever reaches our
 * servers, which means no audio endpoint to secure and no speech-to-text bill.
 * ------------------------------------------------------------------------ */
(function () {
  const button = document.getElementById('mic-button');
  /*
   * Dove finisce quello che viene detto.
   *
   * Erano due controlli in due posti: il microfono dettava solo dentro alla chat, e sulla home -
   * dove il microfono e' il bottone piu' grande della pagina - non faceva altro che portare alla
   * chat, dove bisognava premerlo una seconda volta. "Attiva la rilevazione del testo tramite
   * microfono premendo l'icona al centro della tab rapida": ha ragione, il gesto e' uno solo.
   *
   * Il bersaglio e' uno solo, il campo della chat. Fino al 22/10 sulla home dettava nella riga
   * "chiedi a Myono", dove una frase lunga non si legge; dal 23/10: «quando parlo con il microfono
   * rimane sulla home page, invece nel momento che io premo il microfono mi deve portare
   * automaticamente alla chat col coach, cosi' io posso vedere cosa trascrive». Quindi da ogni altra
   * pagina il tocco accende l'ascolto e porta alla chat, e la trascrizione compare li'.
   */
  const campo = () => document.getElementById('chat-input');
  // Il campo si cerca alla pressione e non qui: dal 01/10 la pagina cambia senza ricaricare (Home,
  // Calendario, Chat), e il microfono e' lo stesso su tutte e tre.
  if (!button) {
    return;
  }

  // Nell'app Android ascolta e legge il telefono, con il suo pezzo nativo (native-voice.js, 25/11): la WebView non ha il
  // riconoscimento del browser. Dove quel pezzo c'e' si usa lui, per la dettatura e per la chat vocale; altrove il browser.
  const nativeVoice = window.myonoNativeVoice || null;
  const SpeechRecognition = (nativeVoice && nativeVoice.Recognition) || window.SpeechRecognition
    || window.webkitSpeechRecognition;
  if (!SpeechRecognition) {
    return; // same, on a browser that cannot transcribe
  }

  const recognition = new SpeechRecognition();
  // Follows the page's actual language. This read the <html lang> attribute all
  // along, but that attribute was hardcoded to "en", so dictation listened in
  // English however the interface was set - and Italian speech into an English
  // recogniser returns nothing usable. The attribute is rendered from the locale
  // now, so this line finally does what it always said it did.
  recognition.lang = document.documentElement.lang === 'it' ? 'it-IT' : 'en-GB';
  /*
   * In tempo reale, e finche' non si preme di nuovo.
   *
   * "Quando premo microfono deve iniziare a registrare e trascrivere in tempo reale, dopodiche'
   * l'icona del microfono deve diventare l'icona con la freccia dell'invio e premendo di nuovo deve
   * inviare la domanda." La freccia e l'invio al secondo tocco non ci sono piu' dal 02/11 (myonoDito):
   * ritoccato smette e aspetta la freccia della chat, e manda solo il dito tenuto e alzato.
   *
   * Erano tutte e due spente. Senza interimResults il testo compariva tutto insieme alla fine, che
   * su una frase lunga sono cinque secondi di schermo fermo e nessun modo di accorgersi che una
   * parola e' stata capita male; senza continuous la sessione si chiudeva alla prima pausa di
   * respiro e bisognava ripremere per finire la frase.
   */
  recognition.continuous = true;
  recognition.interimResults = true;
  recognition.maxAlternatives = 1;

  const status = document.getElementById('mic-status');
  const etichettaDetta = button.dataset.dictateLabel;
  const etichettaSmetti = button.dataset.stopLabel;
  const etichettaFerma = button.getAttribute('aria-label');
  const titoloFermo = button.getAttribute('title');

  let dettando = false;  // una sessione e' in corso
  let inviare = false;   // e alla fine si manda: il dito tenuto e alzato sul microfono
  // Quello che c'era gia' scritto quando si e' iniziato a dettare; null finche' il campo non c'e' (si parte da
  // un'altra pagina e la chat arriva mentre si parla): si legge alla prima scrittura.
  let partenza = '';
  let detto = '';        // le parti gia' definitive di questa dettatura
  let definitive = 0;    // quante ne sono gia' finite in "detto", per non contarle due volte
  let riprese = 0;       // quante volte il browser ha chiuso da solo e siamo ripartiti
  let tenuto = false;    // il dito e' giu' (sul microfono, o sul «+» con parla): finche' e' giu', non e' dimenticato
  let voiceChat = null;     // la chat vocale in corso (25/11, in fondo al modulo), o null: allora e' la dettatura di sempre
  // La voce del telefono e i numeri della chat vocale: qui in cima e non accanto alle sue funzioni, perche' la pagina
  // che arriva (myonoPagina.quando, sotto) le chiama subito, prima che il modulo sia arrivato in fondo.
  const synth = nativeVoice ? nativeVoice.synthesis : window.speechSynthesis;
  const Utterance = nativeVoice ? nativeVoice.Utterance : window.SpeechSynthesisUtterance;
  const VOICE_PAUSE_MS = 1200;     // zitti dopo una frase finita: la domanda parte
  const VOICE_WAIT_MS = 2500;    // lo stesso, quando il telefono non dice mai che la frase e' finita
  const VOICE_REOPEN_MS = 400;     // dopo l'ultima parola del coach, prima di riaprire il microfono
  const VOICE_SILENCE_MS = 20000;    // nessuno parla: si chiude
  const VOICE_MAX_MS = 600000;  // dieci minuti
  const VOICE_TURNS = 8;           // turni di fila senza un tocco
  const VOICE_MIN_LETTERS = 8;     // una domanda ha almeno due parole e otto lettere: sotto e' un rumore
  let premutoInAscolto = false; // il dito si e' posato su un microfono che ascoltava gia': e' il secondo tocco
  const silenzio = window.myonoSilenzio(ferma); // dimenticato acceso, si ferma da solo

  // The upgrade, in three lines: it announces itself as a button, says "dictate" instead of
  // "ask the coach", and from here on the click dictates rather than following the href. The
  // href stays put so the element is still focusable and still means something if the script
  // fails after this point.
  // Pagina per pagina: nella chat il tasto detta; altrove ha le parole del collegamento alla chat, che e' dove
  // porta (e li' comincia ad ascoltare, vedi il click). Una dettatura in corso continua solo se arriva la chat.
  function comando() {
    if (campo()) {
      button.setAttribute('role', 'button');
      if (etichettaDetta) {
        button.setAttribute('aria-label', etichettaDetta);
        button.title = etichettaDetta;
      }
      return;
    }
    button.removeAttribute('role');
    button.setAttribute('aria-label', etichettaFerma);
    if (titoloFermo) {
      button.title = titoloFermo;
    }
  }
  comando();
  window.myonoPagina.quando(function () {
    // Una chat vocale non segue la pagina: cambiata pagina si chiude, voce compresa (la pagina cambia senza ricaricare, e
    // il telefono continuerebbe a leggere la risposta sulla Home). Poi il bottone della chat vocale della pagina nuova, se e' la chat.
    closeVoiceChat(null);
    revealVoiceChat();
    // Arrivati alla chat mentre si parla (il microfono premuto sulla home): si continua, e quello che si e' gia'
    // capito compare nel campo. Su qualunque altra pagina la dettatura si chiude.
    if (dettando && campo()) {
      scrivi('');
    } else {
      smetti();
    }
    comando();
  });

  /*
   * Smette di ascoltare subito, senza mandare: il riconoscimento si chiude e con lui il microfono del telefono. Ogni uscita
   * che non e' il microfono stesso passa da qui (02/11, Luca dall'app su iPhone: spostato il dito fuori dal microfono,
   * o mandato il messaggio, «il microfono rimane attivato, quindi la musica si spegne e non posso riattivarla dal tasto
   * rapido delle cuffiette»). Finche' il riconoscimento e' aperto il telefono tiene il microfono, e la musica delle altre
   * app resta ferma. abort e non stop: le parole che arriverebbero dopo andrebbero in una casella gia' mandata o rimessa.
   */
  function smetti() {
    if (!dettando) {
      return;
    }
    dettando = false;
    inviare = false;
    try {
      recognition.abort();
    } catch (e) {
      // gia' chiusa
    }
  }

  /*
   * Smette di ascoltare e aspetta la freccia della chat: il secondo tocco e il silenzio (myonoSilenzio). Luca, 02/11:
   * «nel momento che lo schiaccio di nuovo smette di ascoltare e devo mandare io l'invio». stop e non abort: le ultime
   * parole arrivano ancora nella casella, e "end" spegne il segno e lascia il microfono del telefono. Non manda niente.
   */
  function ferma() {
    // In chat vocale il microfono della barra non comanda niente: si chiude con «Termina».
    if (!dettando || voiceChat) {
      return;
    }
    dettando = false;
    inviare = false;
    try {
      recognition.stop();
    } catch (e) {
      // gia' chiusa
    }
  }

  /*
   * Il messaggio mandato con la freccia del modulo (o Invio) mentre si detta: parte quello che c'e' scritto, e l'ascolto
   * si chiude. Prima restava aperto e continuava a scrivere nella casella appena svuotata. In cattura, prima di htmx; il
   * dito tenuto e alzato qui non passa, perche' quando lui manda la dettatura e' gia' chiusa.
   */
  document.addEventListener('submit', (event) => {
    const dove = campo();
    if (dettando && dove && dove.form === event.target) {
      smetti();
    }
  }, true);
  // L'app che va dietro (un'altra app, lo schermo bloccato a mano) chiude l'ascolto: il testo resta nella casella.
  // E una chat vocale con lei: dietro il telefono non ascolta, e una voce che continua a leggere da un'app chiusa nessuno
  // l'ha chiesta.
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'hidden') {
      closeVoiceChat(null);
      smetti();
    }
  });

  /** Lo schermo acceso mentre si ascolta, e spento quando si smette (23/10). */
  function schermo(acceso) {
    if (typeof window.myonoSchermoAcceso === 'function') {
      window.myonoSchermoAcceso(acceso);
    }
  }

  /**
   * Comincia ad ascoltare: dove il campo c'e' gia', o mentre la chat arriva. conIlDito: lo apre il dito tenuto sul «+»,
   * e finche' resta giu' il silenzio non lo chiude - lo chiude il dito, alzato (manda) o spostato (lascia).
   */
  function ascolta(dove, conIlDito) {
    partenza = dove ? dove.value.trim() : null;
    detto = '';
    riprese = 0;
    inviare = false;
    tenuto = !!conIlDito;
    dettando = true;
    try {
      recognition.start();
    } catch (e) {
      dettando = false; // due start ravvicinati: non c'e' niente di utile da fare
    }
  }

  /** Attacca due pezzi di trascrizione con uno spazio, saltando quelli vuoti. */
  function unisci(prima, poi) {
    if (!prima) {
      return poi;
    }
    return poi ? `${prima} ${poi}` : prima;
  }

  /** Scrive nel campo quello che si e' capito finora, e avvisa chi lo fa crescere. */
  function scrivi(provvisorio) {
    // In chat vocale le parole non vanno nella casella, che e' nascosta: le mostra la barra, e partono da sole dopo la pausa.
    if (voiceChat) {
      heardInVoiceChat(provvisorio);
      return;
    }
    const dove = campo();
    if (!dove) {
      return; // la chat non e' ancora arrivata: il testo resta qui, e lo scrive il prossimo risultato
    }
    if (partenza === null) {
      partenza = dove.value.trim();
    }
    dove.value = unisci(unisci(partenza, detto), provvisorio);
    // La casella della chat cresce con il contenuto, e quello che arriva da qui non passa da un
    // tasto premuto: l'evento che la fa crescere non scatterebbe da solo.
    dove.dispatchEvent(new Event('input', { bubbles: true }));
  }

  /**
   * Manda la domanda, per la stessa strada del bottone di invio.
   *
   * requestSubmit e non submit: submit salta l'evento, e con lui HTMX, che sulla chat e' quello che
   * infila la risposta nel filo senza ricaricare. Dove requestSubmit non c'e' si ricade sul submit
   * normale, che ricarica la pagina - la domanda parte comunque, perche' il modulo funziona anche
   * senza JavaScript.
   */
  function manda() {
    const dove = campo();
    if (!dove || !dove.value.trim() || !dove.form) {
      return; // niente da mandare: la pressione ha solo spento il microfono
    }
    if (typeof dove.form.requestSubmit === 'function') {
      dove.form.requestSubmit();
    } else {
      dove.form.submit();
    }
  }

  /*
   * Comincia ad ascoltare, nella chat o da un'altra pagina. Fuori dalla chat (23/10) l'ascolto parte adesso, dentro al
   * gesto, e la chat arriva senza ricaricare, cosi' la sessione resta viva e la trascrizione compare li'. Da ogni pagina,
   * dal 02/11: fuori da Home, Calendario e Chat la chat arrivava ricaricando con ?detta=1, e la pagina nuova accendeva il
   * microfono senza un dito - su iPhone il tocco «annulla totalmente la cattura e la trascrizione audio» (Luca). Senza la
   * strada senza ricaricare (un browser senza fetch) porta alla chat senza ascoltare: la pagina nuova non sa niente del
   * dito, e un ascolto che nessun dito puo' fermare non parte (2026-11-02 (30)); li' si tocca di nuovo.
   * conIlDito come ascolta.
   */
  function avvia(conIlDito) {
    if (voiceChat) {
      return; // in chat vocale ascolta lei, con i suoi turni: il microfono della barra non ne apre un altro
    }
    if (campo()) {
      ascolta(campo(), conIlDito);
    } else if (typeof window.myonoVersoLaChat === 'function' && window.myonoVersoLaChat()) {
      ascolta(null, conIlDito);
    } else {
      window.location.href = button.getAttribute('href');
    }
  }

  /*
   * Il dito sul microfono (02/11, myonoDito): toccato comincia e continua da solo, ritoccato smette e aspetta la freccia
   * (ferma), dimenticato si ferma dopo cinque secondi zitti; tenuto premuto ascolta finche' e' giu', e alzato manda
   * (manda, come il gesto sul «+»); spostato via prima di alzarlo lascia perdere.
   */
  window.myonoDito('#mic-button', {
    giu: () => {
      premutoInAscolto = dettando;
      if (!dettando) {
        avvia(true);
      }
    },
    tocco: () => {
      if (premutoInAscolto) {
        ferma();
      } else if (dettando) {
        tenuto = false;
        silenzio.ancora();
      }
    },
    tenuto: () => {
      if (premutoInAscolto) {
        ferma();
      } else {
        window.myonoMicrofono.manda();
      }
    },
    via: () => {
      if (!premutoInAscolto) {
        window.myonoMicrofono.lascia();
      }
    }
  });

  // Il click senza dito (Invio, Spazio, uno screen reader): un tocco. Quello del dito l'ha gia' mangiato myonoDito.
  button.addEventListener('click', (event) => {
    event.preventDefault();
    if (dettando) {
      ferma();
    } else {
      avvia(false);
    }
  });

  /*
   * Tieni premuto per parlare (02/11, Luca, del gesto sul «+»: «Microfono tieni premuto per parlare»). Il dito che dal
   * «+» arriva sul microfono comincia ad ascoltare, come il primo tocco e per la stessa strada verso la chat, da ogni
   * pagina; alzato li' manda; spostato via lascia perdere, senza mandare niente. Finche' il dito e' giu' il silenzio non
   * lo chiude (ascolta, conIlDito). Lo usano il gesto della barra delle azioni, qui sopra nel file, e il dito tenuto sul
   * microfono stesso (myonoDito, qui sopra).
   */
  window.myonoMicrofono = {
    parla: function () {
      if (!dettando) {
        avvia(true);
      }
    },
    // Alzato: smette e manda quello che c'e' nella casella, se c'e'. L'invio vero e' nel gestore di "end", perche' le
    // ultime parole possono ancora arrivare fra lo stop e la chiusura della sessione.
    manda: function () {
      if (!dettando || voiceChat) {
        return;
      }
      inviare = true;
      dettando = false;
      recognition.stop();
    },
    lascia: function () {
      if (!dettando || voiceChat) {
        return;
      }
      smetti();
      // Quello che si era gia' capito se ne va con lei: il campo torna com'era prima di parlare.
      const dove = campo();
      if (dove && partenza !== null) {
        dove.value = partenza;
        dove.dispatchEvent(new Event('input', { bubbles: true }));
      }
    }
  };

  // A link answers Enter on its own; role="button" promises Space as well, and only a
  // keyboard user would ever notice the difference.
  button.addEventListener('keydown', (event) => {
    if ((event.key === ' ' || event.key === 'Spacebar') && (dettando || campo())) {
      event.preventDefault();
      button.click();
    }
  });

  recognition.addEventListener('start', () => {
    // Ogni sessione numera i propri risultati da zero, comprese quelle riaperte da sole.
    definitive = 0;
    // Il silenzio si conta dalla prima partenza, non da ogni ripartenza da sola: Safari chiude dopo qualche secondo di
    // silenzio e si riparte (sotto), e ricominciare il conto a ogni giro terrebbe acceso un microfono dimenticato.
    // Non in chat vocale: li' il silenzio lungo e' il suo (VOICE_SILENCE_MS), che dopo cinque secondi non si chiude.
    if (riprese === 0 && !tenuto && !voiceChat) {
      silenzio.ancora();
    }
    // Mentre si parla lo schermo non si spegne: con il telefono bloccato la dettatura si fermava e il messaggio non
    // partiva (23/10). Anche a ogni ripartenza da sola: accenderlo due volte non costa niente.
    schermo(true);
    // In chat vocale lo stato lo dice la sua barra: il microfono della barra in basso non si accende, o le tessere delle
    // azioni si aprirebbero sopra (chi guarda «listening» apre la barra delle azioni), con «In ascolto…» in mezzo.
    if (voiceChat) {
      return;
    }
    button.classList.add('listening');
    if (etichettaSmetti) {
      button.setAttribute('aria-label', etichettaSmetti);
      button.title = etichettaSmetti;
    }
    if (status) {
      status.hidden = false;
    }
  });

  recognition.addEventListener('end', () => {
    /*
     * Safari chiude la sessione da sola dopo qualche secondo di silenzio, anche con continuous
     * acceso. Se non e' stata la freccia a chiuderla si riparte, cosi' chi parla non deve ripremere
     * a meta' frase - con un tetto, perche' un microfono che non sente riaprirebbe all'infinito.
     */
    if (dettando && riprese < 20) {
      riprese += 1;
      try {
        recognition.start();
        return;
      } catch (e) {
        // Non e' ripartita: si chiude come una dettatura finita.
      }
    }
    dettando = false;
    silenzio.basta();
    // In chat vocale lo schermo resta acceso fra un turno e l'altro: lo spegne chi la chiude (closeVoiceChat).
    if (!voiceChat) {
      schermo(false);
    } else if (voiceChat.state === 'listening' && !voiceChat.reopenTimer) {
      // Il telefono ha chiuso il microfono e non l'ha riaperto, senza che lo chiudessimo noi per mandare o per riaprire:
      // la chat vocale non resta ad ascoltare a microfono spento, chiede un tocco.
      setVoiceState('tap');
    }
    button.classList.remove('listening');
    comando();
    if (status) {
      status.hidden = true;
    }
    if (inviare) {
      inviare = false;
      manda();
    }
  });

  /*
   * Say when it fails.
   *
   * Every failure mode used to be silent: microphone permission refused, no
   * speech detected, the browser's speech service unreachable. The button lit up,
   * nothing appeared, and there was no way to tell a broken feature from a
   * misheard word. The status line already exists for "listening"; it can carry
   * this too.
   */
  recognition.addEventListener('error', (event) => {
    // Niente riaperture dopo un errore, e niente invio: un permesso negato non e' una domanda.
    dettando = false;
    inviare = false;
    silenzio.basta();
    button.classList.remove('listening');
    // In chat vocale un errore non e' una dettatura finita: decide lei se riascoltare, chiedere un tocco o chiudere.
    if (voiceChat) {
      voiceChatError(event.error);
      return;
    }
    schermo(false);
    // «aborted» e' la chiusura chiesta da smetti (Chrome la manda come un errore): niente da dire.
    if (!status || event.error === 'aborted') {
      return;
    }
    const reason = status.dataset['error' + errorSuffix(event.error)] || status.dataset.errorGeneric;
    status.textContent = reason || '';
    status.hidden = !reason;
    // Cleared after a few seconds: it is a transient notice, not a state.
    window.setTimeout(() => {
      status.hidden = true;
      status.textContent = status.dataset.listening || '';
    }, 4000);
  });

  /** Maps the Web Speech error code onto the data- attribute holding its message. */
  function errorSuffix(code) {
    if (code === 'not-allowed' || code === 'service-not-allowed') {
      return 'Denied';
    }
    return code === 'no-speech' ? 'NoSpeech' : 'Generic';
  }

  recognition.addEventListener('result', (event) => {
    /*
     * Quello che si e' capito, mentre lo si dice.
     *
     * Due categorie: le parti definitive, che il riconoscitore non cambiera' piu' e che vanno messe
     * da parte, e quelle provvisorie, che a ogni evento vengono riscritte da capo e non vanno
     * accumulate. Si riparte da resultIndex, che e' la prima che e' cambiata, e "definitive" tiene
     * il conto di quelle gia' archiviate: senza, una parte definitiva riconsegnata dal browser
     * finirebbe scritta due volte.
     *
     * Il campo non prende il fuoco: su un telefono aprirebbe la tastiera sopra a meta' schermo
     * proprio mentre si sta parlando.
     */
    if (dettando && !tenuto && !voiceChat) {
      silenzio.ancora(); // qualcuno parla: il microfono non e' dimenticato
    }
    let provvisorio = '';
    for (let i = event.resultIndex; i < event.results.length; i += 1) {
      const testo = event.results[i][0].transcript.trim();
      if (event.results[i].isFinal) {
        if (i >= definitive) {
          detto = unisci(detto, testo);
          definitive = i + 1;
        }
      } else {
        provvisorio = unisci(provvisorio, testo);
      }
    }
    scrivi(provvisorio);
  });

  /* -------------------------------------------------------------------------
   * La chat vocale con il coach (25/11, in prova).
   *
   * Luca: «voglio aggiungere la chat vocale [...] quando parli devi vedere domanda e risposta in chat», a turni e con
   * la voce del telefono. Quindi niente di nuovo arriva al server: il telefono ascolta con lo stesso riconoscimento
   * della dettatura qui sopra, la domanda parte dal modulo della chat come ogni messaggio (con voice=1), e la risposta
   * la legge la sintesi vocale del telefono. Sta in questo modulo, e non in uno suo, perche' il riconoscimento e' uno
   * solo: due moduli che aprono lo stesso microfono se lo toglierebbero a vicenda.
   *
   * Un turno: ascolta -> dopo una pausa manda -> aspetta la risposta -> la legge -> ascolta di nuovo. Tre cose lo
   * tengono al sicuro, e ognuna e' un numero qui sotto:
   *
   * - Il telefono non deve rispondere a se stesso. Mentre il coach parla il microfono e' chiuso (abort, non stop: le
   *   parole in arrivo si buttano), si riapre VOICE_REOPEN_MS dopo l'ultima parola, e una frase che sta dentro
   *   all'ultima risposta letta non parte. Ogni turno e' una domanda pagata del piano: un'eco che si risponde da sola
   *   finisce le domande di una giornata in due minuti.
   * - Un rumore non e' una domanda: parte solo un testo di almeno due parole e VOICE_MIN_LETTERS lettere.
   * - Nessuno la dimentica accesa: VOICE_SILENCE_MS senza una parola la chiude, dopo VOICE_TURNS turni di fila chiede
   *   un tocco, e VOICE_MAX_MS e' il massimo. Una risposta che non e' una risposta (un tetto, il fornitore giu')
   *   la chiude: mai un altro tentativo da sola.
   *
   * Sono comodita', non il confine: il ritmo dei turni a voce e i tetti del piano li tiene il server (ChatController).
   *
   * E' l'eccezione scritta a due regole della dettatura (src/main/resources/static/CLAUDE.md): qui il messaggio parte
   * da solo, senza la freccia, e l'ascolto si riapre da solo dopo ogni risposta, senza un tocco. Tutte e due valgono
   * solo dentro a una chat vocale aperta con un tocco, e finiscono con lei. Dove il telefono rifiuta un ascolto senza
   * tocco (iPhone, dopo un po' di microfono fermo) la barra dice «Tocca per parlare» invece di chiudere.
   *
   * Cosa leggere e cosa fare dopo lo dice il server, su #thread: data-spoken e data-voice-next (listen, wait, end).
   * Le frasi degli stati viaggiano sulla barra. Qui non si scrive una parola e non si legge un fumetto.
   * ----------------------------------------------------------------------- */
  function voiceBar() {
    return document.querySelector('[data-voice-bar]');
  }

  /** Se questo telefono sa fare una chat vocale: ascoltare c'e' gia' (siamo qui), serve anche leggere ad alta voce. */
  function canSpeak() {
    // Nell'app Android la WebView non ha il riconoscimento che serve: li' la chat vocale c'e' solo con il pezzo nativo
    // (native-voice.js), cioe' in un'app costruita dal 25/11 in poi. In un'app di prima il bottone resta nascosto, com'era.
    const capacitor = window.Capacitor;
    const android = capacitor && typeof capacitor.getPlatform === 'function' && capacitor.getPlatform() === 'android';
    return !!synth && typeof Utterance === 'function' && (!android || !!nativeVoice);
  }

  /** Scopre il bottone della chat vocale, dove c'e' e dove il telefono la sa fare. */
  function revealVoiceChat() {
    const startButton = document.querySelector('[data-voice-start]');
    if (startButton && canSpeak()) {
      startButton.hidden = false;
    }
  }
  revealVoiceChat();

  /** Lo stato a vista: il globo (dal foglio di stile), la frase, e «Tocca per parlare» solo quando serve un tocco. */
  function setVoiceState(name) {
    const bar = voiceBar();
    if (!voiceChat || !bar) {
      return;
    }
    voiceChat.state = name;
    if (name !== 'listening') {
      // Il silenzio lungo e la pausa contano solo mentre si ascolta: rimasti armati su «Tocca per parlare» chiudevano la
      // chat vocale da soli, e una pausa scattata dopo buttava le parole senza dirlo.
      window.clearTimeout(voiceChat.silenceTimer);
      window.clearTimeout(voiceChat.pauseTimer);
      voiceChat.silenceTimer = 0;
    }
    bar.dataset.state = name;
    const line = bar.querySelector('[data-voice-status]');
    if (line) {
      line.textContent = bar.dataset[name] || '';
    }
    const talk = bar.querySelector('[data-voice-talk]');
    if (talk) {
      const before = talk.hidden;
      talk.hidden = name !== 'tap' && name !== 'waiting';
      if (before !== talk.hidden) {
        remeasureChat(); // il bottone e' una riga in piu' della barra: la conversazione le lascia il posto
      }
    }
    schermo(true);
  }

  /** La casella e la barra si scambiano il posto: il riquadro della conversazione si rimisura da quello che resta. */
  function remeasureChat() {
    window.dispatchEvent(new Event('resize'));
  }

  /** Apre la chat vocale: dentro al tocco sul bottone, che e' quello che lascia ascoltare e parlare al telefono. */
  function openVoiceChat() {
    const field = campo();
    const bar = voiceBar();
    if (voiceChat || !field || !field.form || !bar || !canSpeak()) {
      return;
    }
    smetti(); // una dettatura in corso si chiude: il microfono e' uno
    voiceChat = { state: '', turns: 0, pauseTimer: 0, silenceTimer: 0, maxTimer: 0, reopenTimer: 0, speechGuard: 0,
      interim: '', lastSpoken: '', inFlight: false, heardSomething: false, draft: field.value, photo: null };
    // Quello che era gia' scritto nella casella si mette da parte e torna alla chiusura: la domanda detta passa dalla
    // casella per partire, e ci scriveva sopra.
    field.value = '';
    // E una foto gia' scelta non parte con la prima domanda detta: con una foto il server la tratta, giustamente, come un
    // messaggio scritto - una foto del piano spesa, e le garanzie del turno a voce perse. Il campo si spegne (un campo
    // spento non parte e tiene la sua foto) e si riaccende alla chiusura.
    const photo = field.form.querySelector('input[type="file"]');
    if (photo && !photo.disabled) {
      photo.disabled = true;
      voiceChat.photo = photo;
    }
    const flag = field.form.querySelector('[data-voice-flag]');
    if (flag) {
      flag.disabled = false;
    }
    field.form.classList.add('is-voice');
    bar.hidden = false;
    // La prima frase della sintesi vuole un tocco, su iPhone: una frase muta, adesso, apre la strada alle risposte.
    try {
      synth.cancel();
      const silent = new Utterance(' ');
      silent.volume = 0;
      synth.speak(silent);
    } catch (e) {
      // la sintesi che non parte adesso non partira' dopo: la risposta si legge comunque in chat
    }
    voiceChat.maxTimer = window.setTimeout(() => closeVoiceChat('endedLong'), VOICE_MAX_MS);
    listenAgain();
    remeasureChat();
  }

  /**
   * Un turno nuovo: il microfono si apre e si aspetta una domanda. keepSilenceCount: il microfono si riapre senza che
   * nessuno abbia parlato (il telefono ha detto «niente da sentire», o quello che ha sentito era un rumore o un'eco), e il
   * conto del silenzio lungo continua da dov'era. Ripartendo da capo a ogni riapertura non scattava mai: in una stanza
   * zitta la chat vocale restava aperta, con lo schermo acceso, fino ai dieci minuti.
   */
  function listenAgain(keepSilenceCount) {
    if (!voiceChat) {
      return;
    }
    window.clearTimeout(voiceChat.reopenTimer);
    voiceChat.reopenTimer = 0;
    voiceChat.interim = '';
    const heardLine = voiceBar() && voiceBar().querySelector('[data-voice-heard]');
    if (heardLine) {
      heardLine.textContent = '';
    }
    setVoiceState('listening');
    ascolta(null, false);
    if (!dettando) {
      setVoiceState('tap'); // il telefono non ha aperto il microfono: lo apre un tocco
      return;
    }
    if (keepSilenceCount !== true || !voiceChat.silenceTimer) {
      restartSilenceCount();
    }
  }

  /** Il conto del silenzio lungo, da capo. */
  function restartSilenceCount() {
    if (!voiceChat) {
      return;
    }
    window.clearTimeout(voiceChat.silenceTimer);
    voiceChat.silenceTimer = window.setTimeout(() => closeVoiceChat('endedSilence'), VOICE_SILENCE_MS);
  }

  /** Quello che il riconoscimento ha capito finora (scrivi, in chat vocale): a vista sulla barra, e il conto della pausa. */
  function heardInVoiceChat(interim) {
    if (!voiceChat || voiceChat.state !== 'listening') {
      return;
    }
    voiceChat.heardSomething = true;
    voiceChat.interim = interim;
    const text = unisci(detto, interim);
    const heardLine = voiceBar() && voiceBar().querySelector('[data-voice-heard]');
    if (heardLine) {
      heardLine.textContent = text;
    }
    restartSilenceCount();
    window.clearTimeout(voiceChat.pauseTimer);
    if (text) {
      // Una frase finita e poi silenzio: parte. Safari a volte non chiude mai la frase: allora dopo un silenzio piu' lungo.
      voiceChat.pauseTimer = window.setTimeout(sendVoiceTurn, detto && !interim ? VOICE_PAUSE_MS : VOICE_WAIT_MS);
    }
    beatTheOrb(); // per ultimo: e' un disegno, e i conti che fanno partire la domanda non dipendono da lui
  }

  /**
   * Un piccolo battito del globo a ogni parola capita (25/11): e' il segno che il telefono sente davvero, non un disegno
   * che gira per conto suo. Dura quanto il tocco di casa (--motion-tap), non parte sopra a quello di prima - le parole
   * arrivano ogni poche decine di millisecondi - e con «riduci movimento» non parte.
   */
  function beatTheOrb() {
    const bar = voiceBar();
    const orb = bar && bar.querySelector('[data-voice-orb]');
    if (!orb || typeof orb.animate !== 'function' || typeof orb.getAnimations !== 'function') {
      return;
    }
    if (orb.getAnimations().length || window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
      return;
    }
    orb.animate([{ scale: 1 }, { scale: 1.1 }, { scale: 1 }], { duration: 120, easing: 'ease-out' });
  }

  /** Lettere e cifre soltanto, minuscole e senza accenti: per confrontare quello che si e' sentito con quello che si e' letto. */
  function wordsOnly(text) {
    return (text || '').toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '')
      .replace(/[^a-z0-9]+/g, ' ').trim();
  }

  /** La domanda parte, se e' una domanda: non un rumore, e non la voce del coach tornata indietro dal microfono. */
  function sendVoiceTurn() {
    if (!voiceChat || voiceChat.state !== 'listening') {
      return;
    }
    const text = unisci(detto, voiceChat.interim).trim();
    const words = wordsOnly(text);
    const echo = words.length >= VOICE_MIN_LETTERS && voiceChat.lastSpoken.indexOf(words) !== -1;
    if (words.length < VOICE_MIN_LETTERS || words.split(' ').length < 2 || echo) {
      // Si butta e si continua ad ascoltare: il silenzio lungo, se nessuno parla davvero, la chiude. La riapertura si
      // prenota PRIMA di chiudere il microfono: nell'app Android la chiusura arriva dentro a smetti, e trovando lo stato
      // «in ascolto» senza una riapertura prenotata chiedeva un tocco e rimetteva da capo il conto del silenzio.
      voiceChat.reopenTimer = window.setTimeout(() => listenAgain(true), VOICE_REOPEN_MS);
      smetti();
      return;
    }
    const field = campo();
    if (!field || !field.form) {
      closeVoiceChat('endedFailed');
      return;
    }
    // Lo stato prima, il microfono dopo: chiuso per mandare, non e' un microfono che il telefono ha lasciato da solo.
    setVoiceState('thinking');
    smetti(); // abort: quello che arriverebbe dopo e' gia' la domanda dopo, o la voce del coach
    voiceChat.inFlight = false;
    field.value = text;
    if (typeof field.form.requestSubmit === 'function') {
      field.form.requestSubmit();
    } else {
      field.form.submit();
    }
    // Il gruppo della chat lascia cadere una richiesta mentre un'altra viaggia (hx-sync), senza dirlo: se questa non e'
    // partita, la domanda resta nella casella e serve un tocco.
    window.setTimeout(() => {
      if (voiceChat && voiceChat.state === 'thinking' && !voiceChat.inFlight) {
        setVoiceState('tap');
      }
    }, 600);
  }

  // La domanda e' partita davvero: lo dice htmx, non requestSubmit.
  document.body.addEventListener('htmx:beforeRequest', (event) => {
    if (voiceChat && voiceChat.state === 'thinking' && event.target && event.target.classList
        && event.target.classList.contains('chat-form')) {
      voiceChat.inFlight = true;
    }
  });

  // La risposta e' nel filo: si legge quello che il server ha scritto per la voce, e si fa quello che dice dopo.
  document.body.addEventListener('htmx:afterSwap', (event) => {
    if (!voiceChat || !voiceChat.inFlight || !event.target || event.target.id !== 'thread') {
      return;
    }
    voiceChat.inFlight = false;
    const threadEl = document.getElementById('thread');
    const next = threadEl && threadEl.dataset.voiceNext;
    // Un filo senza i due attributi non risponde a un turno a voce (il server non l'ha preso per tale): si chiede un tocco.
    speakTheReply(threadEl && next ? threadEl.dataset.spoken || '' : '', next || 'tap');
  });

  // Una richiesta che non torna (un errore, la rete): la chat vocale si chiude, e la domanda torna nella casella (sopra).
  ['htmx:responseError', 'htmx:sendError', 'htmx:sendAbort', 'htmx:timeout'].forEach((name) => {
    document.body.addEventListener(name, (event) => {
      if (voiceChat && voiceChat.inFlight && event.target && event.target.classList
          && event.target.classList.contains('chat-form')) {
        closeVoiceChat('endedFailed');
      }
    });
  });

  /** Legge la risposta, una frase alla volta, e poi fa quello che il server ha detto: ascoltare, aspettare, chiudere. */
  function speakTheReply(text, next) {
    if (!voiceChat) {
      return;
    }
    setVoiceState('speaking');
    voiceChat.lastSpoken = wordsOnly(text);
    const sentences = sentencesOf(text);
    let done = false;
    const finish = () => {
      if (done) {
        return;
      }
      done = true;
      if (voiceChat) {
        window.clearTimeout(voiceChat.speechGuard);
      }
      afterTheReply(next);
    };
    if (!sentences.length) {
      finish();
      return;
    }
    const lang = document.documentElement.lang === 'it' ? 'it-IT' : 'en-GB';
    try {
      synth.cancel();
      sentences.forEach((sentence, i) => {
        const utterance = new Utterance(sentence);
        utterance.lang = lang;
        if (i === sentences.length - 1) {
          utterance.onend = finish;
          utterance.onerror = finish;
        }
        synth.speak(utterance);
      });
    } catch (e) {
      finish();
      return;
    }
    // Una sintesi che non dice mai di aver finito (succede, con i testi lunghi) non tiene il microfono chiuso per sempre.
    // E prima di riaprirlo la si fa tacere: una voce lenta o in pausa starebbe ancora parlando nel microfono aperto.
    voiceChat.speechGuard = window.setTimeout(() => {
      try {
        synth.cancel();
      } catch (e) {
        // gia' zitta
      }
      finish();
    }, 6000 + text.length * 90);
  }

  /**
   * Le frasi di un testo, una per lettura: Chrome tronca una lettura lunga. Una frase finisce a un punto seguito da uno
   * spazio o dalla fine, non a ogni punto: «5.20 al chilometro» resta intero. Un carattere alla volta e non
   * un'espressione regolare: quella giusta vuole guardare indietro, e un Safari di qualche anno fa si ferma a leggere il
   * file (tutto app.js) su un'espressione che non conosce.
   */
  function sentencesOf(text) {
    const sentences = [];
    let from = 0;
    for (let i = 0; i < text.length; i += 1) {
      const closes = '.!?…'.indexOf(text.charAt(i)) !== -1;
      const next = text.charAt(i + 1);
      if (closes && (next === '' || next === ' ')) {
        sentences.push(text.slice(from, i + 1).trim());
        from = i + 1;
      }
    }
    sentences.push(text.slice(from).trim());
    return sentences.filter(Boolean);
  }

  function afterTheReply(next) {
    if (!voiceChat) {
      return;
    }
    if (next === 'end') {
      closeVoiceChat(null); // il motivo l'ha appena detto, ed e' scritto in chat
    } else if (next === 'wait') {
      setVoiceState('waiting');
    } else if (next === 'tap') {
      setVoiceState('tap');
    } else {
      voiceChat.turns += 1;
      if (voiceChat.turns >= VOICE_TURNS) {
        setVoiceState('tap');
      } else {
        voiceChat.reopenTimer = window.setTimeout(listenAgain, VOICE_REOPEN_MS);
      }
    }
  }

  /** Un errore del riconoscimento, in chat vocale. */
  function voiceChatError(code) {
    if (!voiceChat || code === 'aborted') {
      return; // la chiusura chiesta da smetti: fra un turno e l'altro e' la regola
    }
    if (voiceChat.state !== 'listening') {
      return;
    }
    if (code === 'no-speech') {
      // Nessuno ha parlato: si continua ad ascoltare, e il silenzio lungo continua a contare da dov'era.
      voiceChat.reopenTimer = window.setTimeout(() => listenAgain(true), VOICE_REOPEN_MS);
    } else if (code === 'not-allowed' || code === 'service-not-allowed') {
      if (voiceChat.heardSomething) {
        setVoiceState('tap'); // il telefono non riapre il microfono da solo: lo riapre un tocco
      } else {
        closeVoiceChat(null);
        sayMicError(code); // il permesso negato alla prima: la frase della dettatura
      }
    } else {
      closeVoiceChat('endedFailed');
    }
  }

  /** La frase di un errore del microfono, nella riga di stato della dettatura, per qualche secondo. */
  function sayMicError(code) {
    if (!status) {
      return;
    }
    const reason = status.dataset['error' + errorSuffix(code)] || status.dataset.errorGeneric;
    status.textContent = reason || '';
    status.hidden = !reason;
    window.setTimeout(() => {
      status.hidden = true;
      status.textContent = status.dataset.listening || '';
    }, 4000);
  }

  /**
   * Chiude la chat vocale, da ogni uscita: «Termina», la pagina nascosta o cambiata, un errore, il silenzio, la durata.
   * La voce tace, il microfono si libera (la musica delle altre app puo' ripartire), lo schermo torna a spegnersi, e
   * torna la casella. why: il nome della frase sulla barra (endedSilence, endedLong, endedFailed), o null.
   */
  function closeVoiceChat(why) {
    if (!voiceChat) {
      return;
    }
    const was = voiceChat;
    voiceChat = null;
    [was.pauseTimer, was.silenceTimer, was.maxTimer, was.reopenTimer, was.speechGuard].forEach((timer) => window.clearTimeout(timer));
    try {
      synth.cancel();
    } catch (e) {
      // gia' zitta
    }
    smetti();
    schermo(false);
    if (was.photo) {
      was.photo.disabled = false;
    }
    const bar = voiceBar();
    const field = campo();
    if (field && field.form) {
      field.form.classList.remove('is-voice');
      const flag = field.form.querySelector('[data-voice-flag]');
      if (flag) {
        flag.disabled = true;
      }
      // Quello che era scritto prima torna, se la casella e' vuota: se intanto ci e' tornata una domanda rifiutata, resta lei.
      if (was.draft && !field.value.trim()) {
        field.value = was.draft;
      }
      field.dispatchEvent(new Event('input', { bubbles: true })); // la casella torna a vista: si rimisura sul suo testo
    }
    if (bar) {
      bar.hidden = true;
      delete bar.dataset.state;
      if (why && status && bar.dataset[why]) {
        status.textContent = bar.dataset[why];
        status.hidden = false;
        window.setTimeout(() => {
          status.hidden = true;
          status.textContent = status.dataset.listening || '';
        }, 4000);
      }
    }
    remeasureChat();
  }

  // I tre comandi della barra, delegati sul documento: la chat arriva anche senza ricaricare, e i bottoni sono nuovi.
  document.addEventListener('click', (event) => {
    const hit = event.target && event.target.closest
      ? event.target.closest('[data-voice-start], [data-voice-end], [data-voice-talk]') : null;
    if (!hit) {
      return;
    }
    event.preventDefault();
    if (hit.hasAttribute('data-voice-start')) {
      openVoiceChat();
    } else if (hit.hasAttribute('data-voice-end')) {
      closeVoiceChat(null);
    } else if (voiceChat) {
      voiceChat.turns = 0; // un tocco: i turni di fila ripartono, e l'ascolto si apre dentro al tocco
      listenAgain();
    }
  });
})();

/* ---------------------------------------------------------------------------
 * Confirmation before anything destructive.
 *
 * These forms carried onsubmit="return confirm(this.dataset.confirm)". Inline
 * event handlers are blocked by script-src 'self' just as firmly as inline
 * <script> is, so the confirmation never appeared: the first click on "Delete
 * activity" or "Delete my account" went straight through. The prompt is the only
 * thing standing between a mis-tap and an irreversible deletion, which makes this
 * the least acceptable place for a silently disabled feature.
 *
 * Bound here, from a file the policy already trusts, so it works again - and
 * bound by delegation, so forms arriving later via HTMX are covered too.
 *
 * Checked on the submitting button before the form: the Tracker's "Termina
 * Allenamento" shares one form with a "Save note" button via formaction, and
 * only the first is destructive enough to ask about. event.submitter is the
 * button actually pressed, standard on the submit event in every supported
 * browser; a form-level data-confirm is still honoured for every single-button
 * form that carried it before this existed.
 *
 * Registered in the CAPTURE phase, for the same reason the validation below is.
 * HTMX binds its own listener on the form element; a listener on the document
 * bubbles afterwards, so by the time it asked "are you sure?" the request would
 * already have gone. Capturing runs first, and stopPropagation is what stops
 * HTMX seeing the event at all - preventDefault alone only stops the browser's
 * native submit, which for an hx-post form is not the thing that would have
 * deleted anything.
 *
 * The question is asked in the application's own dialogue (see layout.html) and
 * not in window.confirm, which announces itself as "<the Railway address>
 * dice" and offers the browser's own two words in the browser's own
 * language. That reads as something going wrong rather than as a question being
 * asked.
 *
 * Which means the submit is always stopped and then replayed: showModal() does
 * not block the way confirm() did, so there is no answer to return to this
 * handler. On "Conferma" the same form is submitted again with the same button,
 * carrying a flag this handler looks for and lets through - requestSubmit(button)
 * rather than submit(), because submit() drops the button's own name, value and
 * formaction, and the Tracker's "Termina Allenamento" is exactly a button that
 * needs its formaction.
 * ------------------------------------------------------------------------ */
(function () {
  var dialog = document.getElementById('confirm-dialog');
  var question = dialog && dialog.querySelector('#confirm-question');
  // The two answers, and the words they carry when the action does not bring its
  // own. Read once, here, before anything has overwritten them: the dialogue is
  // shared by the whole application, so an action that renames the buttons has to
  // put them back or the next confirmation - a different one, somewhere else -
  // would ask "delete my account?" and offer "No, keep it". Same family as every
  // other shared-surface bug in this codebase: it renders, so nothing goes red.
  var yes = dialog && dialog.querySelector('#confirm-yes');
  var no = dialog && dialog.querySelector('#confirm-no');
  var yesByDefault = yes && yes.textContent;
  var noByDefault = no && no.textContent;
  // A browser without <dialog> keeps the old behaviour rather than losing the
  // question altogether: an unasked confirmation is a deletion nobody agreed to.
  var usable = dialog && question && typeof dialog.showModal === 'function';

  document.addEventListener('submit', function (event) {
    var form = event.target;
    if (!(form instanceof HTMLFormElement)) {
      return;
    }
    if (form.dataset.confirmed === 'yes') {
      // The replay. Cleared here so the next press asks again.
      delete form.dataset.confirmed;
      return;
    }
    var button = event.submitter;
    var text = (button && button.dataset && button.dataset.confirm) || form.dataset.confirm;
    if (!text) {
      return;
    }
    // Un modulo che la validazione ferma non si conferma: con la password vuota si apriva «Sei
    // sicuro…? Non si può annullare» sopra a «Compila questo campo.», e il «sì» non mandava niente
    // (verifiche del taglio 9, 27/09). La domanda di casa, e la parola alla validazione qui sotto.
    if (window.myonoRefuses && window.myonoRefuses(form, button)) {
      return;
    }
    event.preventDefault();
    event.stopPropagation();

    if (!usable) {
      if (window.confirm(text)) {
        form.dataset.confirmed = 'yes';
        form.requestSubmit(button || undefined);
      }
      return;
    }

    question.textContent = text;
    // "Bottoni «no, tienilo» e «si, eliminalo»": le parole dell'azione, quando le
    // porta. Riscritte sempre, anche quando non ci sono, perche' quello che le
    // rimette a posto e' proprio il ramo che riassegna il valore di partenza.
    if (yes) {
      yes.textContent = (button && button.dataset && button.dataset.confirmYes) || yesByDefault;
      // Un «sì» che non toglie niente («Inizia oggi», 06/11) e' pieno nell'accento, non rosso: data-confirm-go. Rimesso a
      // ogni apertura, come le parole, o la domanda dopo - un'eliminazione - avrebbe il «sì» di un'altra.
      var go = !!(button && button.dataset && button.dataset.confirmGo === 'true');
      yes.classList.toggle('btn-danger', !go);
      yes.classList.toggle('btn-primary', go);
    }
    if (no) {
      no.textContent = (button && button.dataset && button.dataset.confirmNo) || noByDefault;
    }
    dialog.addEventListener('close', function once() {
      dialog.removeEventListener('close', once);
      if (dialog.returnValue !== 'confirm') {
        return;
      }
      form.dataset.confirmed = 'yes';
      form.requestSubmit(button || undefined);
    });
    // Cleared before opening: Escape and the backdrop close the dialogue without
    // touching returnValue, so yesterday's "confirm" would still be sitting there.
    dialog.returnValue = '';
    dialog.showModal();
  }, true);
})();

/* ---------------------------------------------------------------------------
 * Form validation shown in the page, not in a browser bubble.
 *
 * `required` on its own produces the browser's native tooltip - "Compila questo
 * campo" in a grey OS balloon that ignores the theme, sits wherever the browser
 * decides, and vanishes on the next click. Server-side errors already render as
 * .field-error under the field they belong to; client-side ones now do the same,
 * so a form reports its problems one way instead of two.
 *
 * Progressive enhancement, and the order matters:
 *
 *  - `noValidate` is set from JavaScript, never in the markup. With scripts
 *    unavailable the attribute is absent, the browser validates natively, and a
 *    required field is still required. Putting novalidate in the HTML would have
 *    disabled validation for exactly the visitors who have no replacement.
 *  - The submit listener is registered in the capture phase. HTMX binds on the
 *    form itself, so a bubble-phase listener would run after the request had
 *    already gone out; capturing lets us stop an invalid submission first.
 *
 * The message text comes from `validationMessage`, which the browser already
 * translates. Our own wording would mean a message key for every constraint and
 * a second translation to keep in step with the first.
 * ------------------------------------------------------------------------ */
(function () {
  var ERROR_CLASS = 'field-error field-error-live';

  // Only forms that have something to validate, so nothing else loses its
  // native behaviour for no reason.
  function guard(form) {
    if (form.querySelector('[required], [pattern], [min], [max], [minlength], [maxlength], [type="email"]')) {
      form.noValidate = true;
    }
  }
  document.querySelectorAll('form').forEach(guard);
  // Forms arriving later through HTMX need the same treatment.
  document.body.addEventListener('htmx:afterSwap', function () {
    document.querySelectorAll('form').forEach(guard);
  });

  /*
   * Will this submit be stopped here? Asked by everything else that reacts to a submit - the save
   * buttons that say "Salvataggio…", the waiting spinner - because those listeners are registered
   * before this one and run first: without asking, a form refused by validation showed
   * "Salvataggio… ✓" under an error, for a request nobody sent. One definition, so the question
   * and the answer cannot drift apart.
   *
   * `formnovalidate` on the pressed button is honoured, as the browser would: the plan builder
   * relies on it, because its fields sit in closed folds where a refusal cannot even be shown.
   */
  window.myonoRefuses = function (form, submitter) {
    return form.noValidate && !(submitter && submitter.formNoValidate) && !form.checkValidity();
  };

  /*
   * La segnalazione di casa per un campo solo, per chi valida da se' un pezzo di modulo: il foglio a
   * passi delle date controlla un passo alla volta, prima di mostrare il successivo. Senza, avrebbe
   * usato reportValidity - la nuvoletta del browser, che questo blocco esiste per non mostrare.
   */
  window.myonoShowInvalid = function (field) {
    clear(field.form);
    show(field, messageFor(field));
  };

  /*
   * E il suo rovescio: toglie le frasi di un tentativo precedente, lasciando quelle del server. Il
   * foglio a passi le toglie cambiando passo; con una copia sua di clear() sarebbe rimasto indietro
   * il giorno in cui clear cambia.
   */
  window.myonoClearInvalid = clear;

  /*
   * Una frase per ogni campo sbagliato, per chi sa da se' quali sono: l'uscita da un campo del
   * tracker, che htmx ferma con l'elenco degli errori di tutto il modulo (htmx:validation:halted,
   * nel blocco dell'autosalvataggio). Chiamare myonoShowInvalid per ognuno ne lasciava una sola,
   * perche' ogni chiamata comincia svuotando il modulo.
   */
  window.myonoShowEveryInvalid = function (form, fields) {
    clear(form);
    fields.forEach(function (field) {
      show(field, messageFor(field));
    });
  };

  document.addEventListener('submit', function (event) {
    var form = event.target;
    if (!(form instanceof HTMLFormElement) || !form.noValidate) {
      return;
    }
    clear(form);
    if (!window.myonoRefuses(form, event.submitter)) {
      return;
    }
    event.preventDefault();
    // Stops HTMX's own handler on the form from firing the request.
    event.stopPropagation();

    var first = null;
    form.querySelectorAll(':invalid').forEach(function (field) {
      if (field instanceof HTMLFieldSetElement) {
        return; // a fieldset reports invalid when a child is; the child is the point
      }
      // A closed fold around the field opens first: its sentence would be drawn where nobody sees it, and the focus
      // would go nowhere - the trap in src/main/resources/templates/CLAUDE.md, «a hidden one refuses it silently». «Altri dettagli» of a
      // date is closed when its sheet opens (25/10), with a time and a duration inside.
      for (var fold = field.closest('details:not([open])'); fold; fold = fold.parentElement
          && fold.parentElement.closest('details:not([open])')) {
        fold.open = true;
      }
      show(field, messageFor(field));
      if (!first) {
        first = field;
      }
    });
    if (first) {
      first.focus();
    }
  }, true);

  /* -------------------------------------------------------------------------
   * A waiting state for a plain form that takes a long time.
   *
   * HTMX gives every swapped request an indicator for free. A form that posts
   * normally and lands on a redirect gets nothing, and most of them do not need
   * anything - a redirect after saving a weight is instant. Writing an eating
   * plan is not: it is twenty seconds of a model composing a day of meals, and a
   * page that sits there doing nothing gets the button pressed again.
   *
   * The markup asks for it: data-waiting on the form, naming the element to
   * reveal. No inline handler, and nothing happens to forms that do not ask.
   * ----------------------------------------------------------------------- */
  document.addEventListener('submit', function (event) {
    var form = event.target;
    if (!(form instanceof HTMLFormElement) || !form.hasAttribute('data-waiting')) {
      return;
    }
    // Only once the browser is actually submitting: a form stopped by validation
    // above would otherwise be left showing a spinner for a request nobody sent.
    if (window.myonoRefuses(form, event.submitter)) {
      return;
    }
    var waiting = document.getElementById(form.getAttribute('data-waiting'));
    if (waiting) {
      waiting.hidden = false;
    }
    form.querySelectorAll('button[type="submit"]').forEach(function (button) {
      button.disabled = true;
    });
  });

  /* -------------------------------------------------------------------------
   * A form that is sent once.
   *
   * data-send-once on a form that pays or writes: after the first submit that goes (not one that
   * validation stops), the next ones stop here. A second tap on «Leggi la foto» before the page
   * changed was a second reading, paid (taglio 7, the sheets of /memory). The button is not disabled
   * before the form leaves - that is the classic way of sending nothing, and it would also drop the
   * pressed button's formaction. «Indietro» puts it back (pageshow, below).
   * ----------------------------------------------------------------------- */
  document.addEventListener('submit', function (event) {
    var form = event.target;
    if (!(form instanceof HTMLFormElement) || !form.hasAttribute('data-send-once')) {
      return;
    }
    if (window.myonoRefuses(form, event.submitter)) {
      return;
    }
    if (form.dataset.sent === '1') {
      event.preventDefault();
      return;
    }
    form.dataset.sent = '1';
  });

  /* And back to rest when the page returns from the browser's cache with «Indietro»: it comes back as
     it was left, spinner shown and buttons out, and nothing would ever put them back (taglio 7, critica
     della pagina E9). */
  window.addEventListener('pageshow', function (event) {
    if (!event.persisted) {
      return;
    }
    document.querySelectorAll('form[data-send-once]').forEach(function (form) {
      delete form.dataset.sent;
    });
    document.querySelectorAll('form[data-waiting]').forEach(function (form) {
      var waiting = document.getElementById(form.getAttribute('data-waiting'));
      if (waiting) {
        waiting.hidden = true;
      }
      form.querySelectorAll('button[type="submit"]').forEach(function (button) {
        button.disabled = false;
      });
    });
  });

  /*
   * A message goes away as soon as the field is right.
   *
   * Reported from production, on the sign-in page: press ACCEDI with the form empty, get "Compila
   * questo campo" under both fields, type an email and a password - and both messages are still
   * there, under two fields that are now perfectly valid. The form looks broken at the exact moment
   * the athlete has done what it asked, and the only thing that cleared them was another submit.
   *
   * Cleared per field rather than for the whole form, so filling one of two does not hide the
   * complaint about the other. Delegated from the document and listening for change as well as
   * input: a checkbox, a select and an autofilled field report change and not always input.
   */
  ['input', 'change'].forEach(function (kind) {
    document.addEventListener(kind, function (event) {
      var field = event.target;
      if (!field || !field.getAttribute || field.getAttribute('aria-invalid') !== 'true') {
        return;
      }
      if (typeof field.checkValidity !== 'function' || !field.checkValidity()) {
        return;
      }
      var id = field.getAttribute('aria-describedby');
      var note = id ? document.getElementById(id) : null;
      if (note && note.classList.contains('field-error-live')) {
        note.remove();
      }
      field.removeAttribute('aria-invalid');
      field.removeAttribute('aria-describedby');
    }, true);
  });

  /**
   * Our wording where we have it, the browser's where we do not.
   *
   * `validationMessage` is already translated, but into the *browser's* language,
   * which is not necessarily the page's. Covering the two constraints that account
   * for nearly every failure keeps the common case in one language.
   */
  function messageFor(field) {
    var source = document.getElementById('validation-messages');
    var own = source ? source.dataset : {};
    // Le frasi del campo, quando il server le ha scritte: un consenso non spuntato leggeva «Compila questo campo.»
    // sotto una casella, e la data oltre il max la frase del browser nella sua lingua, senza i sedici anni (taglio
    // 10, critica della pagina E10). Una per caso, ognuna col suo attributo: con una sola per tutti e due, la data di
    // nascita lasciata vuota diceva «bisogna avere almeno 16 anni» (verifiche del taglio 10, regole 2.3).
    if (field.validity.valueMissing && field.dataset.missingMessage) {
      return field.dataset.missingMessage;
    }
    if (field.validity.rangeOverflow && field.dataset.rangeMessage) {
      return field.dataset.rangeMessage;
    }
    if (field.validity.valueMissing && own.required) {
      return own.required;
    }
    if (field.validity.typeMismatch && field.type === 'email' && own.email) {
      return own.email;
    }
    // Un campo con una forma sua (il carico di una serie, SetFields.WEIGHT_PATTERN) la dice nel
    // title, scritto dal server nella lingua della pagina: il browser direbbe solo "rispetta il
    // formato richiesto", e nella sua lingua.
    if (field.validity.patternMismatch && field.title) {
      return field.title;
    }
    return field.validationMessage;
  }

  /** Clears messages from a previous attempt, leaving server-rendered ones alone. */
  function clear(form) {
    form.querySelectorAll('.field-error-live').forEach(function (node) {
      node.remove();
    });
    form.querySelectorAll('[aria-invalid]').forEach(function (field) {
      field.removeAttribute('aria-invalid');
      field.removeAttribute('aria-describedby');
    });
  }

  function show(field, message) {
    var note = document.createElement('div');
    note.className = ERROR_CLASS;
    // textContent: the message is the browser's, but building it as text costs
    // nothing and means no path here can ever inject markup.
    note.textContent = message;

    var id = (field.id || field.name || 'field') + '-error';
    note.id = id;
    field.setAttribute('aria-invalid', 'true');
    field.setAttribute('aria-describedby', id);

    // After the field, or after its wrapper when the field is inside one - so the
    // message lands under the control the athlete is looking at. A grid that asks for it
    // (data-invalid-below, the sets of the tracker) takes the messages under the whole grid: in a
    // cell 64 points wide a sentence was 156 tall, and pushed the tick of its row eighty points down
    // between the finger landing and the click (26/09).
    // A long group of choices that asks for it (data-invalid-above, the purposes and the sport tiles of «Nuovo piano») takes
    // the message above itself, under its question: after the field it landed inside the first row, and under the whole
    // group it sat far below the question it answers (Luca, 30/11: «deve stare in alto»).
    var above = field.closest('[data-invalid-above]');
    if (above) {
      var previous = above;
      while (previous.previousElementSibling && previous.previousElementSibling.classList.contains('field-error-live')) {
        previous = previous.previousElementSibling;
      }
      above.parentNode.insertBefore(note, previous);
      return;
    }
    // A box with its microphone (.has-dictate) takes the message under both: inside, it was written over the microphone (23/12).
    var spoken = field.closest('.has-dictate');
    var anchor = field.closest('[data-invalid-below]') || (spoken !== field.form && spoken) || field.closest('.checkbox-row')
      || field;
    // And after the whole ROW when the field is one of several side by side. Inserted inside a
    // row, the message becomes one more column of it: reported on the record time, three boxes
    // h/m/s, where "Il valore deve essere inferiore o uguale a 59" took the row and squeezed the
    // boxes to slits - or to nothing. The stylesheet's flex-basis only helps a row that wraps;
    // this helps every row, including the next one somebody writes without flex-wrap.
    while (anchor.parentNode && anchor.parentNode !== field.form && sideBySide(anchor.parentNode)) {
      anchor = anchor.parentNode;
    }
    // Two complaints about the same row read in the order of its fields, not reversed.
    while (anchor.nextElementSibling && anchor.nextElementSibling.classList.contains('field-error-live')) {
      anchor = anchor.nextElementSibling;
    }
    anchor.parentNode.insertBefore(note, anchor.nextSibling);
  }

  /** A container that lays its children out horizontally: a flex row, or a grid of columns. */
  function sideBySide(element) {
    var style = window.getComputedStyle(element);
    if (style.display.indexOf('flex') !== -1) {
      return style.flexDirection.indexOf('row') === 0;
    }
    if (style.display.indexOf('grid') !== -1) {
      return style.gridTemplateColumns.trim().split(/\s+/).length > 1;
    }
    return false;
  }
})();

/* ---------------------------------------------------------------------------
 * Notes save themselves when you leave the field.
 *
 * Writing a note between two sets should be type-and-move-on. A "Save note"
 * button turns it into type-and-remember-to-press, and the note that is lost is
 * always the one written by someone in a hurry with a barbell waiting.
 *
 * The blur handling itself is HTMX's - the textarea carries
 * hx-trigger="blur changed", so nothing is sent unless the text actually changed.
 * This file does the two things markup cannot:
 *
 *  - hides the now-redundant Save button. From JavaScript, never from CSS: with
 *    scripts unavailable there is no blur handler either, and a hidden button
 *    would leave a note with no way to save it at all.
 *  - says it was saved, briefly, since the page does not otherwise change.
 *
 * VALE ANCHE PER LE SERIE DELL'ALLENAMENTO, chiesto due volte lo stesso giorno: "se cambio il
 * valore si deve aggiornare automaticamente" e "non serve il bottone salva nota, deve essere
 * automatico quando esco dal campo". Sono la stessa cosa: un modulo con data-autosave si salva da
 * solo campo per campo, e il suo bottone del salvataggio sparisce.
 *
 * SI NASCONDE SOLO CIO' CHE E' MARCATO, e non ogni submit del modulo. Il modulo dell'esercizio ne
 * contiene un altro che deve restare: la spunta di ogni serie (name="toggle"). Nasconderli tutti
 * perche' non hanno un formaction - come faceva questa funzione quando l'unico modulo con
 * data-autosave era quello della nota - vorrebbe dire lasciare la schermata dell'allenamento senza
 * spunte.
 *
 * Delegated and re-run after every swap, so fields arriving with a new fragment behave the same.
 * ------------------------------------------------------------------------ */
(function () {
  function hideSaveButtons() {
    document.querySelectorAll('form[data-autosave] button[data-autosave-fallback]')
      .forEach(function (button) { button.hidden = true; });
  }
  hideSaveButtons();
  document.body.addEventListener('htmx:afterSwap', hideSaveButtons);

  /*
   * UN CAMPO CHE NON SI SALVA LO DICE. hx-validate sui campi del tracker valida tutto il modulo
   * all'uscita, e htmx ferma la richiesta in silenzio: niente salvato e niente detto, e un recupero
   * da 20 s o un «1025» sembravano un salvataggio perso. htmx manda validation:failed una volta per
   * ogni campo sbagliato e poi validation:halted, una volta, sul campo che si e' lasciato, con
   * l'elenco: si ascolta quello, e le frasi sono tutte (26/09, J3).
   */
  document.body.addEventListener('htmx:validation:halted', function (event) {
    var field = event.target;
    if (!field || !field.matches || !field.matches('form[data-autosave] [data-autosave-field]')) {
      return;
    }
    var errors = (event.detail && event.detail.errors) || [];
    window.myonoShowEveryInvalid(field.form, errors.map(function (error) { return error.elt; }));
  });

  /*
   * E IL RIFIUTO DEL SERVER SI VEDE. Un numero che il server non prende risponde 422 senza corpo, e
   * niente e' stato scritto (WorkoutSessionController.saveExercise): htmx non scambia, quindi i
   * campi tengono quello che era scritto e «Esercizio salvato» non compare - ma senza questa frase
   * non compariva nemmeno il perche'. La frase la scrive il server sul modulo (data-refused), e va
   * sotto la griglia come quelle dei campi; se ne va al primo salvataggio riuscito, qui sotto.
   */
  document.body.addEventListener('htmx:responseError', function (event) {
    var detail = event.detail || {};
    var modulo = detail.elt && detail.elt.closest ? detail.elt.closest('form[data-refused]') : null;
    if (!modulo || !detail.xhr || detail.xhr.status !== 422) {
      return;
    }
    var frase = modulo.querySelector('[data-refused-live]');
    if (!frase) {
      frase = document.createElement('p');
      frase.className = 'alert alert-error session-refusal';
      frase.setAttribute('role', 'alert');
      frase.setAttribute('data-refused-live', '');
      var griglia = modulo.querySelector('.session-grid');
      modulo.insertBefore(frase, griglia ? griglia.nextSibling : null);
    }
    frase.textContent = modulo.dataset.refused;
  });

  document.body.addEventListener('htmx:afterRequest', function (event) {
    var field = event.target;
    if (!field || !field.matches
        || !field.matches('form[data-autosave] textarea, form[data-autosave] [data-autosave-field]')) {
      return;
    }
    var modulo = field.closest('form');
    var rifiuto = modulo.querySelector('[data-refused-live]');
    if (rifiuto && event.detail.successful) {
      rifiuto.remove();
    }
    var flag = modulo.querySelector('.note-saved, [data-autosave-flag]');
    if (!flag || !event.detail.successful) {
      return;
    }
    flag.hidden = false;
    window.clearTimeout(flag.dataset.timer);
    flag.dataset.timer = window.setTimeout(function () {
      flag.hidden = true;
    }, 2000);
  });
})();

/* ---------------------------------------------------------------------------
 * Il numero del piano si accende mentre si scrive.
 *
 * La scatola di una serie porta due numeri: sopra, piccolo, quello che la scheda chiede; sotto,
 * grande, quello fatto. Quando sono diversi il primo si accende, e a deciderlo e' il server - che
 * pero' adesso non ridisegna piu' niente: il salvataggio automatico parte con hx-swap="none"
 * apposta, perche' rimpiazzare la carta mentre uno passa da un campo all'altro gli porta via sotto
 * le dita quello in cui e' appena entrato.
 *
 * Quindi la stessa domanda se la fa anche il browser, che il confronto ce l'ha in casa: il valore
 * del campo contro il numero scritto sopra. Confrontati come NUMERI quando lo sono tutti e due -
 * "60" e "60.0" sono lo stesso carico e accendere li' sarebbe una bugia - e come testo negli altri
 * casi, perche' le ripetizioni possono essere "8-10" o "cedimento".
 * ------------------------------------------------------------------------ */
(function () {
  "use strict";

  function uguali(scritto, piano) {
    // «10-15» followed with ten is not a change (29/12): the same rule as PlannedRange.java.
    var intervallo = piano.match(/^\s*(\d{1,4})\s*[-–]\s*(\d{1,4})\s*$/);
    if (intervallo && /^\s*\d{1,4}\s*$/.test(scritto)) return +scritto >= +intervallo[1] && +scritto <= +intervallo[2];
    // Numbers only when both are nothing else: parseFloat reads «10+2» as 10.
    var numero = /^\s*\d+([.,]\d+)?\s*$/;
    if (numero.test(scritto) && numero.test(piano)) {
      return parseFloat(scritto.replace(',', '.')) === parseFloat(piano.replace(',', '.'));
    }
    return scritto.trim() === piano.trim();
  }

  document.addEventListener('input', function (event) {
    var campo = event.target;
    if (!campo || !campo.matches || !campo.matches('.session-box')) return;
    var cella = campo.closest('.session-cell');
    var piano = cella ? cella.querySelector('.session-plan') : null;
    // Il trattino e' un segno, non un valore: dice che il piano per questa colonna non c'era.
    // Confrontarci dentro quello che si scrive accenderebbe il piano su una colonna che un piano non
    // ce l'ha mai avuto.
    if (!piano || piano.classList.contains('is-none')) return;
    // Un valore che il campo non prende non e' un cambiamento: non si salva, e il numero acceso sopra
    // a «1025» diceva «cambiato» di un carico rimasto quello di prima (26/09, verifica browser D6).
    cella.classList.toggle('is-changed', campo.checkValidity() && !uguali(campo.value, piano.textContent));
  });
})();

/* ---------------------------------------------------------------------------
 * «Al più N file»: un selettore non tiene più file di quelli che il server prende (25/11).
 *
 * Luca, con 36 foto scelte sulla pagina dei referti sotto «fino a 6»: «ogni selettore di foto non deve permettere di
 * selezionare piu delle foto possibili». Un `<input type="file" multiple>` non ha un massimo suo, quindi lo dice il
 * server sul campo (`data-files-most`, dalla stessa costante con cui rifiuta) con la frase (`data-files-most-said`,
 * `%N%` e `%CHOSEN%`). Oltre il numero la scelta si svuota e la frase va nel posto dei rifiuti del modulo: niente parte,
 * niente si carica. Il server rifiuta comunque, prima di aprire un file: questa è la metà che evita il viaggio.
 *
 * IN CATTURA, prima degli ascolti di `change` che guardano i file: il nome delle foto scelte, «Analizza foto», il rimpicciolimento
 * vedono già la scelta vuota, e non c'è un istante in cui la pagina dice «36 foto scelte».
 * ------------------------------------------------------------------------ */
(function () {
  function slotFor(input) {
    // The meal camera is a sheet beside its form, with a place of its own: under it nobody would read the form's.
    var form = input.closest('dialog.cam') || input.form || input.closest('form');
    var here = form ? form.querySelector('[data-photo-lost-here]') : null;
    if (here) {
      return { into: here };
    }
    // Senza un posto dei rifiuti (gli import dei .FIT): subito dopo l'etichetta che porta il campo.
    return { after: input.closest('label') || input };
  }

  function clearSaid(input) {
    var form = input.form || input.closest('form');
    var scope = form || document;
    scope.querySelectorAll('[data-files-most-error]').forEach(function (said) { said.remove(); });
    var next = (input.closest('label') || input).nextElementSibling;
    if (next && next.hasAttribute('data-files-most-error')) {
      next.remove();
    }
  }

  document.addEventListener('change', function (event) {
    var input = event.target;
    if (!(input instanceof HTMLInputElement) || input.type !== 'file' || !input.hasAttribute('data-files-most')) {
      return;
    }
    clearSaid(input);
    var most = parseInt(input.getAttribute('data-files-most'), 10);
    var chosen = input.files ? input.files.length : 0;
    if (!(most > 0) || chosen <= most) {
      return;
    }
    input.value = '';
    var said = document.createElement('p');
    said.className = 'alert alert-error';
    said.setAttribute('role', 'alert');
    said.setAttribute('data-files-most-error', '');
    // textContent: la frase la scrive il server, i numeri li mette lo script.
    said.textContent = (input.getAttribute('data-files-most-said') || '')
      .split('%N%').join(String(most)).split('%CHOSEN%').join(String(chosen));
    var slot = slotFor(input);
    if (slot.into) {
      slot.into.appendChild(said);
    } else {
      slot.after.insertAdjacentElement('afterend', said);
    }
  }, true);
})();

/* ---------------------------------------------------------------------------
 * The meal camera (07/12, Luca: «Icona fotocamera se cliccata apre direttamente fotocamera con visuale tipo scanner, pen
 * bottoni di opzione "galleria" e "file" con stile come da cellulare»).
 *
 * On the home a tap on the camera of the meal (`label[data-scanner]`) opens the `dialog.cam` sheet, the picture live from the
 * back camera, instead of the phone's menu. The shot is a JPEG put in the `photo` field of the form beside the photos already
 * chosen, and a `change` sent by hand does what a chosen photo does: the name in the field, its X, the most files; then the
 * estimate starts by itself (`estimateNow`).
 *
 * «Galleria» and «File» are two file fields of the page under the finger, never a script that clicks a hidden one: on the
 * iPhone they stopped opening (23/12, Luca: «Non funzionano più»). The phone opens its own menu over the picture, and what is
 * chosen takes the road of the shot. On the iPhone that menu stays (library, camera, files): straight to the library needs a
 * native plugin.
 *
 * WITHOUT THE CAMERA, or where a phone does not let a script write the files of a field, the tap keeps the phone's own picker
 * and the sheet does not open. Refused, the sheet says it, and Galleria and File stay. However the sheet closes, the light of
 * the camera goes off with it.
 * ------------------------------------------------------------------------ */
(function () {
  var cameraStream = null;
  // Uno scatto alla volta: fra il tocco e la foto pronta passano decine di millisecondi, e un doppio tocco ne faceva due,
  // mandate insieme in una stima sola (revisione del 07/12).
  var shooting = false;

  function cameraField(sheet) {
    var label = document.querySelector('label[data-scanner="' + sheet.id + '"]');
    return label ? label.querySelector('input[type="file"]') : null;
  }

  function stopCamera(sheet) {
    if (cameraStream) {
      cameraStream.getTracks().forEach(function (track) { track.stop(); });
      cameraStream = null;
    }
    var video = sheet.querySelector('[data-cam-feed]');
    if (video) video.srcObject = null;
  }

  function closeCamera(sheet) {
    stopCamera(sheet);
    if (sheet.open) sheet.close();
  }

  function withoutCamera(sheet) {
    sheet.classList.add('is-off');
    sheet.querySelector('[data-cam-hint]').hidden = true;
    sheet.querySelector('[data-cam-off]').hidden = false;
  }

  function openCamera(sheet) {
    sheet.classList.remove('is-off');
    sheet.querySelector('[data-cam-hint]').hidden = false;
    sheet.querySelector('[data-cam-off]').hidden = true;
    sheet.querySelector('.cam-said').textContent = '';
    sheet.showModal();
    var video = sheet.querySelector('[data-cam-feed]');
    navigator.mediaDevices.getUserMedia({
      video: { facingMode: { ideal: 'environment' }, width: { ideal: 1920 }, height: { ideal: 1080 } },
      audio: false
    }).then(function (granted) {
      // Chiuso mentre il telefono chiedeva il permesso: la fotocamera si spegne subito.
      if (!sheet.open) {
        granted.getTracks().forEach(function (track) { track.stop(); });
        return null;
      }
      cameraStream = granted;
      video.srcObject = granted;
      return video.play();
    }).catch(function () {
      if (sheet.open) withoutCamera(sheet);
    });
  }

  function takePhoto(sheet, button) {
    var video = sheet.querySelector('[data-cam-feed]');
    var field = cameraField(sheet);
    if (shooting || !cameraStream || !field || !video.videoWidth) return;
    shooting = true;
    var canvas = document.createElement('canvas');
    canvas.width = video.videoWidth;
    canvas.height = video.videoHeight;
    canvas.getContext('2d').drawImage(video, 0, 0, canvas.width, canvas.height);
    canvas.toBlob(function (blob) {
      shooting = false;
      if (!blob) return;
      try {
        var chosen = new DataTransfer();
        Array.prototype.forEach.call(field.files || [], function (kept) { chosen.items.add(kept); });
        chosen.items.add(new File([blob], (button.getAttribute('data-photo-name') || 'Foto') + '.jpg',
          { type: 'image/jpeg', lastModified: Date.now() }));
        field.files = chosen.files;
      } catch (e) {
        // Un telefono che non lascia scrivere i file di un campo: il foglio lo dice, e restano Galleria e File.
        stopCamera(sheet);
        withoutCamera(sheet);
        return;
      }
      closeCamera(sheet);
      field.dispatchEvent(new Event('change', { bubbles: true }));
      estimateNow(field);
    }, 'image/jpeg', 0.9);
  }

  /*
   * Lo scatto parte da solo (07/12, Luca: «Appena scattata una foto [...] deve automaticamente partire la stima senza
   * richiedere di premere analizza foto»). Dopo il change, per la strada di «Analizza foto»: requestSubmit con quel bottone,
   * cosi' passano la foto che si rimpicciolisce (aspetta lei), la validazione e htmx, come per un tocco. Lo scatto, e dal
   * 10/12 anche le foto scelte da Galleria e File dentro al foglio («partire in automatico la stima come per la foto
   * scattata»); una foto scelta con il selettore fuori dal foglio lascia ancora il tempo di scriverci accanto. Una scelta svuotata
   * dal tetto dei file non parte. E NON PARTE SOPRA UNA STIMA IN CORSO: hx-disabled-elt spegne «Analizza foto» mentre la
   * richiesta va, ma requestSubmit manda lo stesso, e htmx metteva la seconda in coda - due stime pagate dopo un rifiuto, o
   * lo scatto perso dopo una risposta (revisione del 07/12). La foto resta nella casella, con «Analizza foto».
   */
  function estimateNow(field) {
    var form = field.form;
    var analyse = form ? form.querySelector('.meal-analyse') : null;
    if (!analyse || !field.files || !field.files.length) return;
    if (analyse.disabled) return;
    if (typeof form.requestSubmit === 'function') {
      form.requestSubmit(analyse);
    } else {
      analyse.click();
    }
  }

  document.addEventListener('click', function (event) {
    if (!event.target.closest) return;
    var label = event.target.closest('label[data-scanner]');
    if (label) {
      var field = label.querySelector('input[type="file"]');
      // A click on the field itself, from a keyboard, keeps the phone's own picker.
      if (!field || event.target === field || field.disabled) return;
      var camera = document.getElementById(label.getAttribute('data-scanner'));
      if (!camera || typeof camera.showModal !== 'function' || !navigator.mediaDevices
          || typeof navigator.mediaDevices.getUserMedia !== 'function' || !canWriteFiles()) return;
      event.preventDefault();
      openCamera(camera);
      return;
    }
    var sheet = event.target.closest('dialog.cam');
    if (!sheet) return;
    if (event.target.closest('[data-cam-close]')) {
      closeCamera(sheet);
    } else if (event.target.closest('[data-cam-shoot]')) {
      takePhoto(sheet, event.target.closest('[data-cam-shoot]'));
    }
  });

  function canWriteFiles() {
    try {
      return typeof DataTransfer === 'function' && !!new DataTransfer().items;
    } catch (e) {
      return false;
    }
  }

  /* The photos chosen from Galleria or File go in the form's field like the shot, and the estimate starts by itself (10/12,
     Davide). Nothing chosen, and the sheet stays as it was. */
  document.addEventListener('change', function (event) {
    var inside = event.target;
    if (!inside.matches || !inside.matches('[data-cam-pick]')) return;
    var sheet = inside.closest('dialog.cam');
    var field = sheet ? cameraField(sheet) : null;
    if (!field || !inside.files || !inside.files.length) return;
    try {
      var chosen = new DataTransfer();
      Array.prototype.forEach.call(field.files || [], function (kept) { chosen.items.add(kept); });
      Array.prototype.forEach.call(inside.files, function (picked) { chosen.items.add(picked); });
      field.files = chosen.files;
    } catch (e) {
      return;
    }
    inside.value = '';
    closeCamera(sheet);
    field.dispatchEvent(new Event('change', { bubbles: true }));
    estimateNow(field);
  });

  // Il tasto indietro di Android e Esc chiudono il foglio da soli: la fotocamera si spegne anche così.
  document.addEventListener('close', function (event) {
    if (event.target instanceof HTMLDialogElement && event.target.classList.contains('cam')) stopCamera(event.target);
  }, true);
})();

/* ---------------------------------------------------------------------------
 * Schedule scan: say which files were chosen.
 *
 * A file input shows "3 files" and nothing else, which is no help when the athlete
 * is about to spend a model call on the wrong three. The names go under the drop
 * area instead.
 *
 * This replaces a timed fake: the button used to wait 1.4 seconds before submitting,
 * to make a canned template look like it had been read out of the photo. The photo
 * is genuinely read now, so the wait is the real one - HTMX shows it through
 * hx-indicator, for exactly as long as the model takes.
 *
 * Delegated from the document, so a form swapped in by HTMX is covered without
 * rebinding anything.
 * ------------------------------------------------------------------------ */
(function () {
  document.addEventListener('change', function (event) {
    var input = event.target;
    if (!(input instanceof HTMLInputElement) || input.type !== 'file') {
      return;
    }
    /*
     * Which paragraph reports this input's choice.
     *
     * It used to be `input.closest('.magic-fill-form').querySelector(...)`, which covered exactly
     * one form: the schedule scanner. The meal form on the nutrition card is a different class and
     * keeps its paragraph *after* the </form>, so choosing a photo of a plate changed nothing on
     * screen at all - no filename, no thumbnail, no state. The upload worked perfectly and looked
     * completely dead, which is the version of broken that gets reported as "the photo upload does
     * not work".
     *
     * So: look inside the form first, then immediately after it. Either arrangement works, and a
     * third form added later gets the behaviour by writing the markup rather than by editing this.
     */
    var form = input.form || input.closest('form');
    /*
     * Due modi di dirlo, e a scegliere e' il modulo.
     *
     * Un campo marcato `data-chosen-name` se lo scrive nel proprio SEGNAPOSTO - e' il riquadro del
     * pasto, dove il nome del file su una riga a parte era lontano dalla casella in cui si scrive:
     * "quando carico una foto questa deve apparire nel box di testo". Tutti gli altri continuano a
     * usare il paragrafo sotto al modulo.
     *
     * Marcato, non dedotto. La regola di casa: quello che vale per l'unico caso che esiste si rompe
     * il giorno che ne nasce un secondo, quindi la pagina dichiara dove vuole il nome invece di
     * lasciare allo script il compito di riconoscere il modulo giusto dalla sua forma.
     */
    var into = form ? form.querySelector('[data-chosen-name]') : null;
    var chosen = into || !form
        ? null
        : (form.querySelector('.magic-fill-chosen')
           || (form.nextElementSibling
               && form.nextElementSibling.classList.contains('magic-fill-chosen')
                   ? form.nextElementSibling : null));
    if (!into && !chosen) {
      return;
    }
    var names = Array.prototype.map.call(input.files || [], function (file) {
      /*
       * Solo il codice: "IMG_2623.jpeg" diventa "IMG_2623". L'estensione e' la meta' del nome che
       * non distingue una foto dall'altra - sono tutte .jpeg - e in una casella larga quanto un
       * pollice e' spazio tolto alla parte che si legge.
       */
      var dot = file.name.lastIndexOf('.');
      return dot > 0 ? file.name.slice(0, dot) : file.name;
    });
    // One name in full; several as a count, because ten filenames from a phone camera are ten
    // variations on IMG_20260801_094512.jpg and tell the athlete nothing they cannot see better as
    // a number. The word comes from the page so it is translated with everything else.
    var many = (into || chosen).getAttribute('data-many');
    var said = names.length > 1 && many
        ? many.replace('{0}', names.length)
        : names.join(', ');

    if (into) {
      // Il segnaposto vero si mette da parte alla prima scelta: e' l'unica copia che resta, e
      // togliere la foto deve riportare la casella a dire cosa scriverci.
      if (typeof into.dataset.placeholderWas !== 'string') {
        into.dataset.placeholderWas = into.getAttribute('placeholder') || '';
      }
      into.setAttribute('placeholder', names.length ? said : into.dataset.placeholderWas);
      // La classe e' quello che rende il segnaposto inchiostro invece che grigio da suggerimento:
      // con una foto dentro quella riga non e' piu' un invito a scrivere, e' cosa c'e'.
      into.classList.toggle('has-photo', names.length > 0);
      // E la X che la toglie, che esiste solo finche' c'e' qualcosa da togliere. Scoperta qui e
      // non da un secondo ascoltatore: tre effetti della stessa scelta - il nome, il colore e la
      // via d'uscita - decisi in un punto solo non possono trovarsi in disaccordo.
      var clear = form ? form.querySelector('[data-chosen-clear]') : null;
      if (clear) {
        clear.hidden = names.length === 0;
      }
    } else {
      // textContent, never innerHTML: a filename is whatever the athlete's phone called it.
      chosen.textContent = said;
      chosen.hidden = names.length === 0;
    }

    /*
     * And the button that says what to do next.
     *
     * Reported with a screenshot: choosing a photo showed its filename and nothing else, so the
     * meal box looked like it had accepted the picture and finished. The arrow beside the text
     * field was the submit all along - it just does not read as "now analyse this" when the field
     * next to it is empty and the athlete never typed anything.
     *
     * So the form's own submit is relabelled and shown as a full-width button once a file is
     * picked, and hidden again when the selection is cleared. Marked up in the page, toggled here:
     * with no script «Registra» stays, and sends the photo too (the round arrow is gone since 26/09).
     */
    var analyse = form ? form.querySelector('.meal-analyse') : null;
    if (analyse) {
      analyse.hidden = names.length === 0;
      // E «Registra» gli lascia il posto: nel foglio del pasto il salva pieno e' uno alla volta
      // (26/09, taglio 6). Senza script resta «Registra», che manda anche la foto. Nella piega della
      // home (27/09) non c'e' «Registra»: la freccia resta sulla riga e «Analizza foto» va sotto.
      var send = form.querySelector('.meal-log-save');
      if (send) send.hidden = names.length > 0;
    }
  });

  /*
   * La X che toglie la foto.
   *
   * "Quando carico una foto deve apparire una piccola X grigia affianco per permettermi di
   * cancellarla nel caso cambiassi idea e volessi cambiare foto o scrivere anziche' caricare foto.
   * Se carico piu' foto le elimina tutte."
   *
   * SVUOTA L'INPUT E BASTA, poi lascia che sia il gestore qui sopra a rimettere a posto tutto il
   * resto: il segnaposto, il colore, il bottone "Analizza foto" e la X stessa. Svuotare un input
   * di tipo file non fa scattare "change" da solo, quindi lo si lancia a mano - ed e' l'unica riga
   * di questa funzione che non sia gia' scritta altrove. Rifare qui i quattro ripristini vorrebbe
   * dire due elenchi da tenere d'accordo, e il secondo e' quello che si dimentica.
   *
   * value = '' le toglie TUTTE, che e' quello che e' stato chiesto: un input multiplo non ha un
   * modo di togliere il terzo file soltanto, e nemmeno servirebbe.
   */
  document.addEventListener('click', function (event) {
    var clear = event.target.closest && event.target.closest('[data-chosen-clear]');
    if (!clear) {
      return;
    }
    var form = clear.form || clear.closest('form');
    var file = form ? form.querySelector('input[type="file"]') : null;
    if (!file) {
      return;
    }
    file.value = '';
    file.dispatchEvent(new Event('change', { bubbles: true }));
  });
})();

/* ---------------------------------------------------------------------------
 * «Registra un pasto passato» (14/11).
 *
 * Luca: «metti un bottone solo "registra pasto passato" che apre selezione ieri o data». Il bottone apre e chiude la
 * scelta sotto la casella del pasto; aperta e' Ieri, chiusa e' Oggi. Tutto il resto lo scrive il server: la scelta, il
 * calendario con i suoi limiti e le frasi, una per giorno.
 *
 * CHIUSA E' SPENTA. Il foglio di stile la nasconde finche' non e' `is-open`; chiudendola qui si rimette Oggi e si spegne
 * il gruppo (`disabled`), cosi' una data scritta a meta' nel calendario non ferma l'invio di una piega che non la mostra
 * (src/main/resources/templates/CLAUDE.md, «un type="date" e' un vincolo anche senza vincoli»), e niente parte di cio' che non si vede. Il
 * calendario si accende solo con «Scegli la data». Ascolti sul documento: la carta arriva nuova a ogni pasto registrato.
 * ------------------------------------------------------------------------- */
(function () {
  'use strict';

  /** Il calendario acceso e visibile solo con «Scegli la data», e la frase del giorno che il pasto prende. */
  function segui(past) {
    var scelta = past.querySelector('input[name="when"]:checked');
    var giorno = past.querySelector('[data-meal-past-day]');
    var conData = !!scelta && scelta.value === 'date';
    if (giorno) {
      giorno.disabled = !conData;
      giorno.classList.toggle('is-chosen', conData);
    }
    var quale = '';
    if (scelta && scelta.value === 'yesterday') {
      var ieri = past.querySelector('[data-meal-past-says]:not([data-meal-past-says=""])');
      quale = ieri ? ieri.getAttribute('data-meal-past-says') : '';
    } else if (conData && giorno) {
      quale = giorno.value;
    }
    var frasi = past.querySelectorAll('[data-meal-past-says]');
    var trovata = false;
    frasi.forEach(function (frase) {
      var sua = frase.getAttribute('data-meal-past-says');
      var mostra = sua !== '' && sua === quale;
      frase.hidden = !mostra;
      trovata = trovata || mostra;
    });
    // Nessun giorno ancora scelto nel calendario: la frase che non lo sa.
    frasi.forEach(function (frase) {
      if (frase.getAttribute('data-meal-past-says') === '') frase.hidden = trovata;
    });
  }

  function scegli(past, valore) {
    var radio = past.querySelector('input[name="when"][value="' + valore + '"]');
    if (radio) radio.checked = true;
  }

  document.addEventListener('click', function (event) {
    var toggle = event.target.closest && event.target.closest('[data-meal-past-toggle]');
    if (!toggle) return;
    var past = toggle.closest('[data-meal-past]');
    var choice = past && past.querySelector('.meal-past-choice');
    if (!choice) return;
    var apri = !past.classList.contains('is-open');
    past.classList.toggle('is-open', apri);
    toggle.setAttribute('aria-expanded', apri ? 'true' : 'false');
    choice.disabled = !apri;
    scegli(past, apri ? 'yesterday' : 'today');
    segui(past);
  });

  document.addEventListener('change', function (event) {
    var past = event.target.closest && event.target.closest('[data-meal-past]');
    if (!past) return;
    if (event.target.name === 'when') {
      segui(past);
      // Il calendario del telefono subito, dove il browser lo sa aprire da uno script; altrimenti il campo e' li', sotto.
      var giorno = past.querySelector('[data-meal-past-day]');
      // In the sheet only: on the home it would scroll the track of the tabs, which a finger cannot put back.
      if (event.target.value === 'date' && giorno && giorno.closest('dialog')) giorno.scrollIntoView({ block: 'nearest' });
      if (event.target.value === 'date' && giorno && typeof giorno.showPicker === 'function') {
        try { giorno.showPicker(); } catch (e) { giorno.focus(); }
      }
    } else if (event.target.matches('[data-meal-past-day]')) {
      segui(past);
    }
  });
})();

/* ---------------------------------------------------------------------------
 * Una foto parte piccola, e la pagina dice cosa le sta succedendo (05/10).
 *
 * Luca, con il pasto fermo su «Sto stimando…»: «rimane all'infinito». Il registro diceva un'altra cosa:
 * la foto non era mai arrivata. Il telefono mandava l'originale, 5-15 MB, su una rete mobile lenta; dopo
 * 100-200 secondi rinunciava, il server chiudeva con un 408, e il modello non era mai stato chiamato.
 * «Sto stimando…» stava aspettando l'invio.
 *
 * Due cose, qui insieme perche' sono lo stesso viaggio:
 *
 *  - LA FOTO PARTE PICCOLA. Scelta, si ridisegna a LATO punti sul lato lungo, in JPEG: la misura a cui il
 *    server la porta comunque prima del modello (ImageShrink.MODEL_EDGE_PX), quindi il modello vede la
 *    stessa immagine di prima e il telefono manda 0,5-1 MB invece di 5-15. Il server la rimpicciolisce
 *    lo stesso, ed e' lui la garanzia - un browser che non esegue questo script, la posizione GPS tolta
 *    sempre, le dimensioni che mentono (Luca: «fai quanto detto mantenendo due shrink»). Vale per ogni
 *    campo di foto che parte con un modulo, cioe' che ha un nome: quello delle immagini da condividere
 *    non lo ha, e la foto resta nel telefono. E il server legge solo JPEG e PNG (AiPhotoRules): una WebP,
 *    una GIF o una HEIC che il browser sa aprire parte in JPEG, dove prima era rifiutata. Quello che il
 *    browser non sa aprire (una HEIC su Chrome) parte com'era, e il server decide come prima.
 *  - L'INVIO SI VEDE. Un modulo marcato data-photo-watch dice data-photo-sending con la percentuale
 *    mentre la foto parte, e la sua frase di sempre («Sto stimando…») solo quando e' arrivata. Un invio
 *    che non avanza per FERMA_MS si chiude, e la frase data-photo-lost arriva nel posto dell'errore del
 *    modulo (data-photo-lost-here) con htmx.swap: e' il posto dei rifiuti del server, quindi il salva
 *    torna a riposo dal codice che gia' lo fa per loro (htmx:afterSettle, nel blocco qui sotto).
 *  - E LA LETTURA SI STIMA, dove il modulo lo chiede (25/10, le analisi: Luca, «Metti percentuale dinamica di processo di
 *    upload»). Dopo l'invio il modello legge in una chiamata sola, che non dice a che punto e': data-read-seconds e' quanto
 *    ci mette per foto, e la frase di sempre porta una percentuale a tempo che sale fino al 95 e li' si ferma finche' la
 *    risposta non arriva. E' una stima, e dice di esserlo fermandosi: non arriva a 100 da sola.
 *
 * La CSP e' "img-src 'self' data:", quindi la foto si legge come data: e non come blob:, come in
 * story.js: un'immagine bloccata dalla CSP non da' errore, semplicemente non arriva. E il verso: un
 * <img> disegnato su una tela e' gia' girato come dice il suo EXIF in ogni browser di oggi, ed e' la
 * ragione per cui si passa da li'.
 * ------------------------------------------------------------------------ */
(function () {
  "use strict";

  /** Il lato lungo: lo stesso di ImageShrink.MODEL_EDGE_PX (ThePhotoLeavesSmallTest li tiene in pari). */
  var LATO = 2048;
  /** Alta, perche' il server la ricomprime: la perdita che conta resta la sua, come prima. */
  var QUALITA = 0.9;
  /** Gia' entro il lato e sotto questa misura, la foto parte com'e': ridisegnarla perderebbe e basta. */
  var GIA_PICCOLA = 1024 * 1024;
  /** Quanto puo' restare fermo un invio, senza un byte in piu', prima di dire che la foto non arriva. */
  var FERMA_MS = 30000;
  /** La parte della lettura che non dipende dalle foto, nella stima a tempo (data-read-seconds e' quella per foto). */
  var LETTURA_BASE_S = 8;

  var inCorso = new WeakMap();   // modulo -> la promessa delle sue foto che si stanno ridisegnando
  var giaFatte = new WeakSet();  // le foto uscite da qui: rimesse nel campo (la chat), non si rifanno

  function leggi(file) {
    return new Promise(function (ok, no) {
      var lettore = new FileReader();
      lettore.onerror = no;
      lettore.onload = function () {
        var img = new Image();
        img.onload = function () { ok(img); };
        img.onerror = no;
        img.src = lettore.result;
      };
      lettore.readAsDataURL(file);
    });
  }

  /**
   * La foto a LATO punti in JPEG, o lei com'era: gia' piccola in un formato che il server legge, illeggibile
   * qui, o piu' leggera cosi'. Le SVG restano come sono: sono disegni, non foto.
   */
  function rimpicciolisci(file) {
    if (giaFatte.has(file) || !/^image\//.test(file.type) || /svg/.test(file.type)) {
      return Promise.resolve(file);
    }
    var letta = /^image\/(jpeg|png)$/.test(file.type);
    return leggi(file).then(function (img) {
      var w = img.naturalWidth;
      var h = img.naturalHeight;
      var scala = Math.min(1, LATO / Math.max(w, h));
      if (!w || !h || (scala === 1 && letta && file.size <= GIA_PICCOLA)) {
        return file;
      }
      var tela = document.createElement('canvas');
      tela.width = Math.round(w * scala);
      tela.height = Math.round(h * scala);
      tela.getContext('2d').drawImage(img, 0, 0, tela.width, tela.height);
      return new Promise(function (ok) {
        tela.toBlob(function (blob) {
          if (!blob || (letta && blob.size >= file.size)) {
            ok(file);
            return;
          }
          var piccola = new File([blob], file.name.replace(/\.[^.]*$/, '') + '.jpg',
              { type: 'image/jpeg', lastModified: file.lastModified });
          giaFatte.add(piccola);
          ok(piccola);
        }, 'image/jpeg', QUALITA);
      });
    }).catch(function () {
      return file;
    });
  }

  /** Una alla volta: dieci foto ridisegnate insieme sono dieci immagini intere in memoria. */
  function tutte(files) {
    return files.reduce(function (prima, file) {
      return prima.then(function (fatte) {
        return rimpicciolisci(file).then(function (fatta) {
          fatte.push(fatta);
          return fatte;
        });
      });
    }, Promise.resolve([]));
  }

  document.addEventListener('change', function (event) {
    var input = event.target;
    if (!(input instanceof HTMLInputElement) || input.type !== 'file' || !input.name
        || !/image/.test(input.accept || '') || typeof DataTransfer !== 'function') {
      return;
    }
    var scelte = Array.prototype.slice.call(input.files || []);
    if (!scelte.length) {
      return;
    }
    var form = input.form;
    var lavoro = tutte(scelte).then(function (piccole) {
      // Solo sulla scelta di cui sono figlie: un'altra foto scelta nel frattempo, o la X, vince.
      if (input.files.length !== scelte.length || input.files[0] !== scelte[0]) return;
      if (piccole.every(function (fatta, i) { return fatta === scelte[i]; })) return;
      var nuove = new DataTransfer();
      piccole.forEach(function (fatta) { nuove.items.add(fatta); });
      input.files = nuove.files;
    });
    if (form) {
      inCorso.set(form, lavoro);
      lavoro.then(function () {
        if (inCorso.get(form) === lavoro) inCorso.delete(form);
      });
    }
  });

  /*
   * Un invio premuto mentre le foto si ridisegnano aspetta loro, e poi parte con lo stesso bottone. Su
   * window e in cattura: prima di ogni altro ascolto dell'invio (il salva che dice «Salvataggio…», htmx),
   * che vedranno solo l'invio vero. Un modulo che la validazione ferma non si trattiene.
   */
  window.addEventListener('submit', function (event) {
    var form = event.target;
    var lavoro = form instanceof HTMLFormElement ? inCorso.get(form) : null;
    if (!lavoro || (window.myonoRefuses && window.myonoRefuses(form, event.submitter))) {
      return;
    }
    event.preventDefault();
    event.stopImmediatePropagation();
    var premuto = event.submitter && event.submitter.form === form ? event.submitter : undefined;
    lavoro.then(function () {
      inCorso.delete(form);
      if (typeof form.requestSubmit === 'function') {
        form.requestSubmit(premuto);
      } else {
        form.submit();
      }
    });
  }, true);

  /*
   * PIU' FOTO, UNA PER RICHIESTA (14/10). Un modulo marcato data-photo-one-by-one con piu' di una foto scelta non parte
   * con htmx: ogni foto e' una richiesta sua, con il nome della raccolta, il suo numero e quante sono (batch, part, of),
   * e il server le tiene finche' arriva l'ultima (PhotoBatches). Dieci screenshot in una richiesta sola si fermavano
   * al 28% sul telefono di Luca: sette megabyte che dovevano passare interi, e un server che risponde prima di
   * leggerli ascolta solo i primi due. Una foto per volta sta sotto quella misura, l'etichetta dice quale sta partendo,
   * e una che si ferma per FERMA_MS si rimanda una volta prima di dire che non e' arrivata. Una risposta con
   * HX-Redirect - l'ultima, o un rifiuto a meta' - porta dove dice, come la porterebbe htmx. Registrato dopo
   * l'ascolto qui sopra: parte quando le foto sono gia' piccole.
   */
  window.addEventListener('submit', function (event) {
    var form = event.target;
    if (!(form instanceof HTMLFormElement) || !form.hasAttribute('data-photo-one-by-one')
        || (window.myonoRefuses && window.myonoRefuses(form, event.submitter))) {
      return;
    }
    var campo = form.querySelector('input[type="file"][name]');
    var foto = campo ? Array.prototype.slice.call(campo.files || []) : [];
    var token = document.querySelector('meta[name="_csrf"]');
    var testata = document.querySelector('meta[name="_csrf_header"]');
    if (foto.length < 2 || typeof FormData !== 'function' || !token || !testata) {
      return;
    }
    event.preventDefault();
    event.stopImmediatePropagation();
    unaAllaVolta(form, campo.name, foto, testata.content, token.content);
  }, true);

  /*
   * La lettura a tempo, dopo l'invio: «Leggo lo screenshot… 37%». Il modello legge tutte le foto in una chiamata sola, che non
   * dice a che punto e', quindi la percentuale sale con il tempo che una lettura di quelle foto prende di solito
   * (LETTURA_BASE_S piu' data-read-seconds a foto) e si ferma a 95: il 100 non lo dice mai, la risposta porta via la pagina.
   * Una per tutte e due le strade, la foto sola con htmx e piu' foto una alla volta (01/11, Luca: «metti una percentuale
   * fittizia di analisi»: per piu' foto restava «Leggo lo screenshot…» fermo, anche quaranta secondi).
   *
   * @return la funzione che la ferma e rimette la frase di sempre
   */
  function letturaATempo(form, etichetta, quante) {
    var perFoto = Number(form.getAttribute('data-read-seconds'));
    var diSempre = etichetta ? etichetta.textContent : null;
    if (!etichetta || diSempre === null || !(perFoto > 0)) return function () {};
    var durata = (LETTURA_BASE_S + perFoto * Math.max(1, quante)) * 1000;
    var inizio = Date.now();
    etichetta.textContent = diSempre + ' 0%';
    var stima = setInterval(function () {
      var fatto = Math.min(95, Math.floor(95 * (Date.now() - inizio) / durata));
      etichetta.textContent = diSempre + ' ' + fatto + '%';
    }, 400);
    return function () {
      clearInterval(stima);
      etichetta.textContent = diSempre;
    };
  }

  function unaAllaVolta(form, nome, foto, testata, token) {
    var indirizzo = form.getAttribute('hx-post') || form.action;
    var raccolta = typeof crypto !== 'undefined' && crypto.randomUUID ? crypto.randomUUID()
        : 'xxxxxxxx-xxxx-4xxx-8xxx-xxxxxxxxxxxx'.replace(/x/g, function () { return (Math.random() * 16 | 0).toString(16); });
    var posto = form.querySelector('[data-photo-lost-here]');
    if (posto) posto.textContent = '';
    var indicatore = form.getAttribute('hx-indicator');
    var attesa = indicatore ? document.querySelector(indicatore) : null;
    var etichetta = attesa ? attesa.querySelector('.waiting-label') : null;
    var diSempre = etichetta ? etichetta.textContent : null;
    var frase = form.getAttribute('data-photo-sending-many') || '';
    var fermaLettura = function () {};
    if (attesa) attesa.classList.add('htmx-request');

    function conta(testo, n) {
      return testo.replace('%N%', String(n)).replace('%OF%', String(foto.length));
    }
    function finito() {
      fermaLettura();
      if (attesa) attesa.classList.remove('htmx-request');
      if (etichetta && diSempre !== null) etichetta.textContent = diSempre;
    }
    function persa(n) {
      finito();
      var testo = form.getAttribute('data-photo-lost-many');
      if (!posto || !testo || !window.htmx) return;
      var avviso = document.createElement('p');
      avviso.className = 'alert alert-error';
      avviso.setAttribute('role', 'alert');
      avviso.setAttribute('data-arrive-here', '');
      avviso.textContent = conta(testo, n);
      window.htmx.swap(posto, avviso.outerHTML, { swapStyle: 'innerHTML' });
    }
    function manda(i, ancora) {
      if (etichetta && frase) etichetta.textContent = conta(frase, i + 1);
      var dati = new FormData();
      dati.append(nome, foto[i]);
      dati.append('batch', raccolta);
      dati.append('part', String(i + 1));
      dati.append('of', String(foto.length));
      var xhr = new XMLHttpRequest();
      var ferma = null;
      var fermata = false;
      function arma() {
        clearTimeout(ferma);
        ferma = setTimeout(function () { fermata = true; xhr.abort(); }, FERMA_MS);
      }
      xhr.open('POST', indirizzo);
      xhr.setRequestHeader('HX-Request', 'true');
      // La pagina da cui si parte, come la manda htmx: il server la guarda per dire HX-Refresh (HtmxRedirect.samePage).
      xhr.setRequestHeader('HX-Current-URL', window.location.href);
      xhr.setRequestHeader(testata, token);
      if (xhr.upload) {
        xhr.upload.addEventListener('progress', arma);
        // Arrivata la foto, il tempo che passa e' del server, non della rete: con l'ultima e' il coach che legge, e ci
        // mette anche quaranta secondi. FERMA_MS contava anche quello, e a trenta l'ultima si abbandonava e si rimandava
        // (17/10, i 499 nei log di Luca). E la frase torna a dire che si legge.
        xhr.upload.addEventListener('load', function () {
          clearTimeout(ferma);
          if (i + 1 !== foto.length) return;
          if (etichetta && diSempre !== null) etichetta.textContent = diSempre;
          fermaLettura = letturaATempo(form, etichetta, foto.length);
        });
      }
      xhr.addEventListener('loadend', function () {
        clearTimeout(ferma);
        var verso = xhr.status ? xhr.getResponseHeader('HX-Redirect') : null;
        if (verso) {
          // Come htmx: verso la stessa pagina con un'altra ancora l'indirizzo cambia e basta, e il server lo dice con
          // HX-Refresh (08/11: la lettura restava accesa per sempre).
          window.location.href = verso;
          if (xhr.getResponseHeader('HX-Refresh') === 'true') window.location.reload();
        } else if (!fermata && xhr.status >= 200 && xhr.status < 300) {
          if (i + 1 < foto.length) manda(i + 1, 1); else finito();
        } else if (ancora > 0) {
          manda(i, ancora - 1);
        } else {
          persa(i + 1);
        }
      });
      arma();
      xhr.send(dati);
    }
    manda(0, 1);
  }

  function portaUnaFoto(formData) {
    var una = false;
    if (formData && typeof formData.forEach === 'function') {
      formData.forEach(function (valore) {
        if (valore instanceof File && valore.size > 0) una = true;
      });
    }
    return una;
  }

  /*
   * L'invio, seguito dove il browser lo misura: xhr.upload. Non da htmx:xhr:progress, che mescola
   * l'invio e la risposta. Dai dati della richiesta e non dal campo, che la chat svuota prima di
   * partire (htmx:beforeRequest).
   */
  document.body.addEventListener('htmx:beforeSend', function (event) {
    var form = event.target;
    var detail = event.detail || {};
    var xhr = detail.xhr;
    if (!(form instanceof HTMLFormElement) || !form.hasAttribute('data-photo-watch') || !xhr
        || !xhr.upload || !portaUnaFoto(detail.requestConfig && detail.requestConfig.formData)) {
      return;
    }
    var posto = form.querySelector('[data-photo-lost-here]');
    if (posto) posto.textContent = '';
    var indicatore = form.getAttribute('hx-indicator');
    var attesa = indicatore ? document.querySelector(indicatore) : null;
    var etichetta = attesa ? attesa.querySelector('.waiting-label') : null;
    var diSempre = etichetta ? etichetta.textContent : null;
    var invio = form.getAttribute('data-photo-sending');
    var ferma = null;
    var persa = false;

    function scrivi(fatto) {
      if (etichetta && invio) etichetta.textContent = fatto === null ? invio : invio + ' ' + fatto + '%';
    }
    function arma() {
      clearTimeout(ferma);
      ferma = setTimeout(function () {
        persa = true;
        xhr.abort();
      }, FERMA_MS);
    }

    scrivi(null);
    arma();
    xhr.upload.addEventListener('progress', function (e) {
      scrivi(e.lengthComputable && e.total ? Math.floor(e.loaded * 100 / e.total) : null);
      arma();
    });
    var fermaLettura = function () {};
    xhr.upload.addEventListener('load', function () {
      clearTimeout(ferma);
      if (etichetta && diSempre !== null) etichetta.textContent = diSempre;
      var dati = detail.requestConfig && detail.requestConfig.formData;
      var foto = dati && dati.getAll ? dati.getAll('photo').filter(function (f) { return f && f.size; }).length : 1;
      fermaLettura = letturaATempo(form, etichetta, foto);
    });
    xhr.addEventListener('loadend', function () {
      clearTimeout(ferma);
      fermaLettura();
      if (etichetta && diSempre !== null) etichetta.textContent = diSempre;
      var frase = form.getAttribute('data-photo-lost');
      if (persa && posto && frase && window.htmx) {
        var avviso = document.createElement('p');
        avviso.className = 'alert alert-error';
        avviso.setAttribute('role', 'alert');
        avviso.setAttribute('data-arrive-here', '');
        avviso.textContent = frase;
        window.htmx.swap(posto, avviso.outerHTML, { swapStyle: 'innerHTML' });
      }
    });
  });
})();

/* ---------------------------------------------------------------------------
 * L'attesa lunga dice che il modulo e' arrivato (02/11, il pasto).
 *
 * Un modulo con data-slow-after (secondi) scopre la frase [data-slow-note] del suo hx-indicator quando la risposta
 * tarda piu' di cosi'. Il conto parte quando il corpo e' partito tutto (xhr.upload «load»), non al tocco: con una foto
 * su una rete lenta l'invio ha gia' la sua percentuale, e dire «e' arrivato» mentre parte sarebbe falso. La frase la
 * scrive il server; qui si scopre e si nasconde soltanto. Nata da una stima di 53 secondi con il modello lento, il
 * 02/11, sotto un «Sto stimando…» che sembrava fermo.
 * ------------------------------------------------------------------------ */
(function () {
  "use strict";
  document.body.addEventListener('htmx:beforeSend', function (event) {
    var form = event.target;
    var xhr = event.detail && event.detail.xhr;
    if (!(form instanceof HTMLFormElement) || !xhr) return;
    var secondi = Number(form.getAttribute('data-slow-after'));
    var indicatore = form.getAttribute('hx-indicator');
    var attesa = indicatore ? document.querySelector(indicatore) : null;
    var frase = attesa ? attesa.querySelector('[data-slow-note]') : null;
    if (!(secondi > 0) || !frase) return;
    var conto = null;
    function parti() {
      clearTimeout(conto);
      conto = setTimeout(function () { frase.hidden = false; }, secondi * 1000);
    }
    frase.hidden = true;
    if (xhr.upload) {
      xhr.upload.addEventListener('load', parti);
    } else {
      parti();
    }
    xhr.addEventListener('loadend', function () {
      clearTimeout(conto);
      frase.hidden = true;
    });
  });
})();

/* ---------------------------------------------------------------------------
 * Un modulo che parte quando si sceglie il file (13/10, il «+» di un allenamento).
 *
 * Le due righe del foglio «Carica i dati dell'allenamento» sono etichette di un campo file: scelto il file non c'e'
 * altro da chiedere, e un «Invia» dopo la scelta sarebbe un tocco di cerimonia. Il modulo lo dice (data-send-on-choose)
 * e parte con requestSubmit, cosi' passa da ogni ascolto dell'invio: htmx dove c'e', e prima ancora la foto che si
 * rimpicciolisce (il blocco qui sopra), che trattiene l'invio finche' non ha finito. Un giro dopo, e non subito: il
 * blocco della foto prepara il suo lavoro nello stesso evento, e un invio partito prima di lui manderebbe la foto
 * intera. Senza script il modulo ha il suo «Invia».
 * ------------------------------------------------------------------------ */
(function () {
  "use strict";

  document.addEventListener('change', function (event) {
    var input = event.target;
    if (!(input instanceof HTMLInputElement) || input.type !== 'file' || !input.files || !input.files.length) {
      return;
    }
    var form = input.form;
    if (!form || !form.hasAttribute('data-send-on-choose')) {
      return;
    }
    setTimeout(function () {
      if (typeof form.requestSubmit === 'function') {
        form.requestSubmit();
      } else {
        form.submit();
      }
    }, 0);
  });
})();

/* ---------------------------------------------------------------------------
 * Il cibo di oggi dopo uno scambio (26/09, taglio 6).
 *
 * Il pasto, la correzione e gli obiettivi si scrivono in un foglio (il pasto, sulla home, nella piega
 * del monitor: dal 27/09 lo stesso modulo), e HTMX risponde in due modi:
 *
 *  - RIFIUTATO: la sola frase, dentro al posto dell'errore di quel foglio o della piega (HX-Retarget su
 *    #pasto-error, #fix-…-error, #obiettivi-error). Il foglio non si scambia - il testo e la foto
 *    restano - quindi il salva direbbe «Salvataggio…» per sempre: la regola di casa lo mette al submit
 *    e nessuno lo toglie, perche' e' pensata per moduli che navigano (critica della pagina, E1). Qui
 *    torna com'era, con la parola del bottone (data-idle-label). E una foto rifiutata si toglie
 *    (data-photo-again): rimandarla sarebbe rifiutata, e pagata, di nuovo - lo stesso gesto della X.
 *  - RIUSCITO: il contenitore intero (#nutrition, su /diet e dal 27/09 anche sulla home). Un avviso della
 *    carta che porta data-arrive-here, che dopo il foglio chiuso puo' essere fuori dallo schermo (E3), si
 *    porta in vista dopo lo scambio: data-arrive-here conta al caricamento di una pagina intera. Fino al
 *    02/10 c'era anche la frase del coach sul pasto appena registrato, tolta (Luca: costava a ogni pasto).
 *
 * L'evento arriva sugli elementi nuovi (htmx:afterSettle), quindi sul contenitore rimesso o sul posto
 * dell'errore riempito: niente elenchi di id qui, la pagina dice quale elemento e' cosa.
 * ------------------------------------------------------------------------ */
(function () {
  "use strict";

  function inView(said) {
    if (said && typeof said.scrollIntoView === 'function') {
      said.scrollIntoView({ block: 'center', behavior: 'instant' });
    }
  }

  document.body.addEventListener('htmx:afterSettle', function (event) {
    var where = event.target;
    if (!(where instanceof HTMLElement)) return;

    if (/-error$/.test(where.id) && where.closest('dialog, .meal-log')) {
      var form = where.closest('form');
      if (form) {
        form.querySelectorAll('[data-sheet-save].is-saving').forEach(function (save) {
          save.classList.remove('is-saving');
          save.removeAttribute('aria-busy');
          var word = save.querySelector('[data-sheet-save-label]');
          if (word && save.dataset.idleLabel) word.textContent = save.dataset.idleLabel;
        });
        if (where.querySelector('[data-photo-again]')) {
          var clear = form.querySelector('[data-chosen-clear]');
          if (clear) clear.click();
        }
      }
      inView(where.querySelector('[data-arrive-here]'));
      return;
    }

    if (where.id === 'nutrition') {
      inView(where.querySelector('.card > .alert[data-arrive-here]'));
    }
  });
})();

/* ---------------------------------------------------------------------------
 * La pagina torna esattamente dov'era.
 *
 * "Se cambio mese la pagina viene ricaricata qua, e' orribile. In qualsiasi punto
 * sia visualizzata la pagina, QUALSIASI caricamento deve memorizzare come era la
 * schermata e mostrarla nella stessa identica posizione. Sembra una roba da
 * dilettanti se ogni caricamento scrolla la view."
 *
 * Qui dentro quasi tutto si fa con una navigazione vera: le frecce del calendario
 * sono collegamenti, "salta" ed "elimina" sono moduli che rispondono con un
 * redirect. Ogni volta il browser riparte dall'alto - o, se l'indirizzo porta
 * un'ancora, dal bordo di quella carta, che e' un punto che nessuno stava
 * guardando. Su una pagina lunga come l'agenda e' un salto di mezzo schermo a
 * ogni tocco.
 *
 * LE ANCORE NON BASTANO, ed e' il motivo per cui questo modulo esiste invece di
 * aggiungerne altre: un'ancora ti porta dove sta un elemento, non dove stavi tu.
 * Sono due cose diverse appena la pagina e' piu' alta dello schermo.
 *
 * COSA SI RICORDA: una riga sola - il percorso che si sta lasciando e a che
 * altezza era. Al caricamento dopo si rimette solo se il percorso e' LO STESSO:
 * ?mese=11 che diventa ?mese=12 e' la stessa schermata e si riprende dov'era;
 * arrivare qui dalla barra e' una schermata nuova e comincia dall'inizio, come
 * ci si aspetta. La query fuori dalla chiave apposta, perche' e' proprio quella
 * che cambia quando si sfoglia.
 *
 * AVANTI E INDIETRO NO: quello lo fa gia' il browser, e lo fa meglio - ha la
 * posizione di ogni voce della cronologia, noi una sola. Si riconosce dal tipo
 * di navigazione, e in quel caso questo modulo si toglie di mezzo. Per la stessa
 * ragione history.scrollRestoration resta com'e': metterlo a "manual" spegne il
 * ripristino del browser su TUTTA la cronologia per sostituirlo con uno peggiore.
 *
 * SI RIMETTE PIU' DI UNA VOLTA, e non e' pigrizia: a script eseguito la pagina
 * non ha ancora la sua altezza definitiva - mancano i caratteri web e le
 * immagini - e una posizione piu' in basso del documento di quel momento viene
 * troncata dal browser senza dire niente. Quindi si riprova quando i caratteri
 * sono pronti e a pagina caricata. Basta pero' che l'atleta tocchi lo schermo
 * perche' si smetta: da quel momento la posizione e' sua, e correggerla sarebbe
 * la pagina che gli scappa di mano.
 *
 * sessionStorage e non localStorage: e' una cosa di questa visita, non una
 * preferenza. E ogni accesso in un try, come per le pieghe qui sotto - in
 * navigazione privata leggere puo' lanciare, e una pagina che non si ricorda
 * dov'era e' un fastidio, una pagina che non parte e' un guasto.
 * ------------------------------------------------------------------------- */
(function () {
  'use strict';

  var CHIAVE = 'myono.dove';
  var qui = window.location.pathname;

  function leggi() {
    try {
      return JSON.parse(window.sessionStorage.getItem(CHIAVE) || 'null');
    } catch (senzaMemoria) {
      return null;
    }
  }

  function scrivi() {
    try {
      window.sessionStorage.setItem(CHIAVE, JSON.stringify({
        p: qui, y: Math.round(window.scrollY)
      }));
    } catch (senzaMemoria) {
      /* Niente da fare e niente da dire: la pagina funziona, si dimentica. */
    }
  }

  /* Com'e' arrivato qui chi legge. "back_forward" e' l'unico caso che non ci
     riguarda, e in mancanza della misura si assume di si': meglio non ripristinare
     che ripristinare sopra al browser. */
  function tornatoIndietro() {
    try {
      var voci = window.performance.getEntriesByType('navigation');
      return !voci.length || voci[0].type === 'back_forward';
    } catch (senzaMisura) {
      return true;
    }
  }

  var meta = null;
  var suo = false;

  /* Dal primo gesto in poi la posizione e' dell'atleta. Un solo ascolto per tipo:
     serve sapere SE ha toccato, non quante volte. */
  ['touchstart', 'wheel', 'keydown', 'pointerdown'].forEach(function (gesto) {
    window.addEventListener(gesto, function () { suo = true; }, {
      passive: true, once: true, capture: true
    });
  });

  /*
    behavior: 'instant', e non e' un dettaglio: il foglio di stile mette
    `html { scroll-behavior: smooth }`, quindi un window.scrollTo(0, y) normale
    ANIMA - la pagina parte dall'alto e ci scivola sopra in mezzo secondo. Cioe'
    esattamente lo scorrimento che qui si sta togliendo, solo con una curva piu'
    elegante. Rimettersi a posto non e' un movimento da guardare: e' il punto di
    partenza, e deve esserci gia' al primo fotogramma.

    Trovato misurando: scrollTo(0, 900) e a duecento millisecondi la pagina era a
    299, cioe' a meta' strada. Un'animazione in corso si legge come una posizione
    sbagliata, ed e' il modo in cui questo difetto puo' tornare senza che niente
    vada rosso.
  */
  function rimetti() {
    if (meta === null || suo) {
      return;
    }
    if (Math.abs(window.scrollY - meta) > 1) {
      window.scrollTo({ top: meta, left: 0, behavior: 'instant' });
    }
  }

  /*
    SI ARRIVA IN UN COLPO SOLO, e questa e' la seconda stesura.

    La prima rimetteva la posizione e poi la RIMETTEVA ancora - a caratteri
    pronti, a pagina caricata, e due volte a tempo. Il motivo era vero: finche' i
    caratteri e le immagini non sono arrivati il documento e' piu' corto di quello
    che sara', e una posizione oltre il suo fondo viene troncata dal browser senza
    dire niente. Ma la cura si vedeva: la pagina arrivava a meta', poi cresceva,
    poi faceva il secondo pezzo. Riferito cosi': "si sposta in alto e in basso e
    poi torna al punto iniziale".

    Allora invece di correggere dopo, si fa spazio prima: il documento si dichiara
    alto almeno quanto serve per contenere la posizione voluta, ci si va, e lo
    spazio in piu' si toglie appena il contenuto vero e' arrivato a coprirlo. Il
    fondo della pagina puo' essere vuoto per un istante - meglio un pezzo di sfondo
    in fondo, che nessuno sta guardando, di un salto in mezzo allo schermo.
  */
  /*
    UN ERRORE VINCE SUL PIXEL DI PRIMA. Un invio respinto torna con la frase dentro al pannello o al
    foglio che l'ha fatto, e la pagina rimessa dov'era la lasciava fuori vista: «Modifica» con km 900,
    e la frase 600 punti sopra lo schermo (verifiche del 26/09). Il server marca quello che va visto
    (data-arrive-here); qui lo si porta al centro, di colpo come il ripristino, e il ripristino non
    parte. Al centro e non in cima: sotto c'e' la barra fissa, sopra la testata.
  */
  var daVedere = document.querySelector('[data-arrive-here]');
  function mostraLErrore() {
    if (daVedere && !suo && daVedere.getClientRects().length) {
      daVedere.scrollIntoView({ block: 'center', behavior: 'instant' });
    }
  }
  if (daVedere) {
    mostraLErrore();
    /* E di nuovo a pagina caricata, per la stessa ragione del ripristino: sopra, i caratteri e le
       immagini che arrivano dopo spostano la frase. Fino al primo gesto dell'atleta. */
    window.addEventListener('load', mostraLErrore);
  }

  /*
    E UN'ANCORA SEGNATA VINCE SUL PIXEL DI PRIMA (02/11). «Pasto» della barra delle azioni porta a
    /dashboard?pasto#nutrition, e dalla home stessa il percorso e' lo stesso: la pagina tornava dov'era,
    non sul pasto. Luca, con la cattura della schermata giusta: «Registra un pasto deve aprire esattamente
    questa schermata così, sempre». L'elemento che lo vuole porta data-anchor-wins (non ogni ancora: i
    rimandi dell'agenda portano un'ancora e vogliono il pixel di prima, qui sopra). Ci si va di colpo, e di
    nuovo a caratteri pronti, a pagina caricata e a ogni scambio HTMX - sopra, la home riempie le sue carte
    dopo, e la spingerebbe giu' - finche' l'atleta non tocca lo schermo.
  */
  var ancora = null;
  if (!daVedere && window.location.hash.length > 1) {
    try {
      ancora = document.getElementById(decodeURIComponent(window.location.hash.slice(1)));
    } catch (indirizzoStrano) {
      ancora = null;
    }
    if (ancora && !ancora.hasAttribute('data-anchor-wins')) ancora = null;
  }
  function portaAllAncora() {
    // Non con il fuoco nella piega del pasto (13/11, revisione): su Android la tastiera si apre senza un tocco, e una carta
    // che arriva dopo (quella del mattino) riportava le caselle in cima, con la casella di nuovo sotto la tastiera.
    var dentroAlPasto = document.activeElement && document.activeElement.closest && document.activeElement.closest('#pasto');
    if (ancora && !suo && !dentroAlPasto && ancora.getClientRects().length) {
      ancora.scrollIntoView({ block: 'start', behavior: 'instant' });
    }
  }
  if (ancora) {
    portaAllAncora();
    window.addEventListener('DOMContentLoaded', portaAllAncora);
    window.addEventListener('load', portaAllAncora);
    document.addEventListener('htmx:afterSettle', portaAllAncora);
    try {
      if (document.fonts && document.fonts.ready) document.fonts.ready.then(portaAllAncora);
    } catch (senzaCaratteri) {
      /* Il carattere di sistema non sposta niente. */
    }
  }

  /*
    E UNA PAGINA FATTA DI SCHERMATE IN FILA COMINCIA DALL'ALTO (07/11). Le card del test sono tutte /il-test, e dopo
    «Accetta e continua» la card nuova si apriva all'altezza dove era stata lasciata la vecchia - in fondo, sul bottone,
    sotto un testo mai visto. Lo stesso percorso li' non e' la stessa schermata: la pagina lo dice con data-starts-at-top.
  */
  var era = document.querySelector('[data-starts-at-top]') ? null : leggi();
  if (!daVedere && !ancora && era && era.p === qui && era.y > 0 && !tornatoIndietro()) {
    meta = era.y;
    var radice = document.documentElement;
    radice.style.minHeight = (meta + window.innerHeight) + 'px';
    rimetti();

    function liberaIlFondo() {
      rimetti();
      if (suo || radice.scrollHeight - radice.clientHeight >= meta) {
        radice.style.minHeight = '';
      }
    }
    window.addEventListener('DOMContentLoaded', liberaIlFondo);
    window.addEventListener('load', function () {
      liberaIlFondo();
      /* E comunque via, a pagina finita: se il documento e' davvero piu' corto di
         cosi', tenerlo alto per sempre sarebbe una pagina con la coda vuota. */
      window.setTimeout(function () { radice.style.minHeight = ''; }, 0);
    });
    try {
      if (document.fonts && document.fonts.ready) {
        document.fonts.ready.then(liberaIlFondo);
      }
    } catch (senzaCaratteri) {
      /* Il carattere di sistema non sposta niente: non c'e' altezza da aspettare. */
    }
  }

  /* Si segna mentre si scorre e non solo all'uscita: pagehide su iOS non e'
     garantito, e una posizione persa vale come non averla mai avuta. Una volta per
     fotogramma, perche' scroll arriva a decine al secondo. */
  var inCoda = false;
  window.addEventListener('scroll', function () {
    if (inCoda) {
      return;
    }
    inCoda = true;
    window.requestAnimationFrame(function () {
      inCoda = false;
      scrivi();
    });
  }, { passive: true });

  window.addEventListener('pagehide', scrivi);
  // Una pagina arrivata senza ricaricare e' un indirizzo nuovo: da qui la posizione si scrive sotto di
  // lui, e quella da rimettere della pagina di prima non vale piu'.
  window.myonoPagina.quando(function () {
    qui = window.location.pathname;
    meta = null;
  });
  document.addEventListener('visibilitychange', function () {
    if (document.visibilityState === 'hidden') {
      scrivi();
    }
  });
})();

/* ---------------------------------------------------------------------------
 * Cards stay how the athlete left them.
 *
 * Every fold in this application is a <details>, which means it forgets: close
 * a card, go to the chat, come back, and it is open again (it was the nutrition
 * monitor on the home, a fold until 26/09). On a
 * page of six cards that is the athlete tidying the same screen every visit, and
 * it is why Davide asked for it - a card he closed should stay closed.
 *
 * Only cards ask for this, by carrying data-remember. The small disclosures - a
 * session's figures, a meal's correction form, a question box - deliberately do
 * not: those are opened for one thing and closed again, and remembering them
 * would mean coming back to a page with four panels hanging open.
 *
 * localStorage rather than a column: it is a preference about this browser, it
 * costs no request, and an athlete on a second device gets the default rather
 * than the other one's state. A refusal to store (private mode, storage full) is
 * caught and ignored - the fold still works, it just forgets, which is exactly
 * where it started.
 * ------------------------------------------------------------------------- */
(function () {
  function remember(fold) {
    if (fold.dataset.rememberBound) {
      return;
    }
    fold.dataset.rememberBound = '1';
    var key = 'myono.fold.' + fold.getAttribute('data-remember');
    try {
      var saved = localStorage.getItem(key);
      // Unless the server asked for it open on this visit (data-remember-open-now): the agenda's
      // week arriving with a session's panel chosen inside it, from the home or after a refusal. A
      // closed fold over the panel the athlete asked for shows nothing (checks of 26/09). The saved
      // choice is left alone - it is still theirs for the next visit.
      if (!fold.hasAttribute('data-remember-open-now')
          && (saved === 'open' || saved === 'closed')) {
        fold.open = saved === 'open';
      }
    } catch (ignored) {
      return;   // no storage: leave the markup's own default alone
    }
    fold.addEventListener('toggle', function () {
      try {
        localStorage.setItem(key, fold.open ? 'open' : 'closed');
      } catch (ignored) {
        // Nothing to do and nothing worth saying: the fold works, it forgets.
      }
    });
  }

  function bind() {
    document.querySelectorAll('details[data-remember]').forEach(remember);
  }
  bind();
  // Cards arriving later through HTMX need the same treatment, and must not be
  // bound twice.
  document.body.addEventListener('htmx:afterSwap', bind);
})();

/* ---------------------------------------------------------------------------
 * The colour selector, applied instantly.
 *
 * Without this the selector is a form post and a redirect: a full round trip and
 * a whole dashboard re-rendered to change two CSS variables. On a phone that is
 * most of a second of blank page for what should be immediate, which is exactly
 * what "changing the theme is very slow" was made of.
 *
 * So the click sets the attribute on <html> straight away - every colour, icon
 * and label in the stylesheet keys off it, so the page repaints in one frame -
 * and the choice is persisted in the background. The form is still a real form:
 * with scripts blocked the submit happens normally and the redirect brings the
 * athlete back to the same page, so nothing here is load-bearing.
 *
 * The CSRF token comes from the meta tags the layout already renders for HTMX.
 * If either is missing this bails out and leaves the plain form working, because
 * a POST without the token would be refused and the choice silently lost.
 * ------------------------------------------------------------------------ */
(function () {
  var panel = document.querySelector('.appearance');
  var form = panel ? panel.querySelector('form.appearance-panel') : null;
  var token = document.querySelector('meta[name="_csrf"]');
  var header = document.querySelector('meta[name="_csrf_header"]');
  if (!form || !token || !token.content || !header || !header.content) {
    return;
  }
  var root = document.documentElement;

  form.addEventListener('click', function (event) {
    var button = event.target.closest('button[name]');
    if (!button) {
      return;
    }
    // The palette and, since 10/12, the style are chosen here, and the attribute is set at once - the page changes and
    // nothing waits for the answer. A control this handler does not know is left to the form, which posts it on its own.
    var field = button.name;
    if (field !== 'accent' && field !== 'style') {
      return;
    }
    event.preventDefault();

    var value = button.value;
    if (field === 'accent') {
      root.setAttribute('data-accent', value);
      markCurrentAccent(value);
    } else {
      root.setAttribute('data-style', value);
      markCurrentStyle(button);
    }
    panel.open = false;
    // In Galassia la luce dell'anello e' una tela con i colori di prima: si ridisegna con quelli nuovi.
    if (window.myonoAnello) window.myonoAnello.riaccendi();

    var body = new URLSearchParams();
    body.set(field, value);
    var headers = { 'Content-Type': 'application/x-www-form-urlencoded' };
    headers[header.content] = token.content;
    // Nothing is done with the answer: the page is already showing the new colour, and a failed
    // save means it is not remembered - not that it should be undone under the athlete's fingers.
    // The home alone is drawn again after a change of style: Vetro has a hero of its own (22/12). Until then its content fades
    // away (is-changing-style), or it would show one hero under the rules of the other. The redirect is not followed: it is
    // the whole home, downloaded for nothing.
    var redraw = field === 'style' && window.location.pathname === '/dashboard';
    root.classList.toggle('is-changing-style', redraw);
    fetch(form.action, {
      method: 'POST', headers: headers, body: body.toString(), credentials: 'same-origin', redirect: 'manual',
    }).then(function (saved) {
      if (!saved.ok && saved.type !== 'opaqueredirect') throw new Error('appearance not saved');
      if (field === 'style') document.dispatchEvent(new CustomEvent('style-changed'));
      if (redraw) window.location.reload();
    }).catch(function () { root.classList.remove('is-changing-style'); /* offline: applied for this visit, not stored */ });
  });

  /* Bento or Galassia (12/11), in the palette's panel since 10/12: the attribute at once, saved in the background. */
  function markCurrentStyle(button) {
    form.querySelectorAll('button.style-choice').forEach(function (choice) {
      var mine = choice === button;
      choice.classList.toggle('is-current', mine);
      if (mine) {
        choice.setAttribute('aria-current', 'true');
      } else {
        choice.removeAttribute('aria-current');
      }
    });
  }

  /** Moves the ring, and repaints the dot in the closed pill. */
  function markCurrentAccent(accent) {
    form.querySelectorAll('.swatch').forEach(function (dot) {
      var mine = dot.classList.contains('swatch-' + accent);
      dot.classList.toggle('is-current', mine);
      if (mine) {
        dot.setAttribute('aria-current', 'true');
      } else {
        dot.removeAttribute('aria-current');
      }
    });
    var pill = panel.querySelector('summary .swatch');
    if (pill) {
      pill.className = 'swatch is-current swatch-' + accent;
    }
  }
})();

/*
  ---------- removed: the ask line under each dashboard box ----------

  A textarea that grew a row at a time as the question wrapped. The four ask lines it served are
  gone from the dashboard - the home has one input now, a single-line field that posts to the chat
  - so nothing on any page carries data-autogrow, and a listener on every input event in the
  document that can never match is worse than no listener.
*/

/*
  ---------- the chat thread ----------

  Two things, both about the same problem: a conversation months old opens at its beginning.

  1. Arrive at the end. A scroll container starts at the top - so "Apri la chat" landed on the
     first message ever sent and the athlete scrolled past the whole history to reach the answer
     they came for. This puts it at the bottom on load, and again after every swap, because the
     swap is a new element with a fresh scroll position and the message that arrived is the one at
     the end of it.

     Which element scrolls is measured, not assumed. On /chat the thread has no height of its own
     and the page is the scroller (see "the page scrolls, not the thread" in app.css); embedded in
     a card it is a scroll container itself. Everything below asks scroller() rather than reaching
     for #thread, so both arrangements behave the same and neither has its own code path.

     Instantly, not smoothly: an animated scroll through months of history on arrival is a second
     of the page moving under somebody who has not asked for anything.

  2. A way back down. Reading something from last week and then wanting the latest reply is
     otherwise a long flick. The button appears only once the newest message is off screen, since a
     control that is always there is a control that is in the way.

  Nothing here is required. With scripting off the thread still scrolls, by hand, and the button
  never appears at all - it ships hidden and this is the only thing that unhides it.
*/
(function () {
  /* How far from the bottom still counts as "at the bottom". Rounding in scroll positions and a
     part-visible last bubble both land inside this. */
  var AT_BOTTOM_PX = 40;

  function thread() {
    return document.getElementById('thread');
  }

  /*
    The element that scrolls the conversation: the box around the thread, again.

    It was the thread with a height of its own, then the page - a scroller inside a page is less
    pleasant to drag on a phone - and from 01/10 it is a box once more, because Luca saw the page
    version: the conversation ten screens long, the question box at the bottom of all of it. The box
    is overscroll-contained, so the page does not move under a finger that reaches its end.
    Everything here goes through this one function so the change is in one place.

    Null when there is no thread on the page at all, which is every page except /chat.
  */
  function scroller() {
    if (!thread()) {
      return null;
    }
    // Dal 01/10 il riquadro (chat/index.html, #chat-scroll): Luca l'ha chiesto, con la conversazione
    // lunga dieci schermate. La pagina resta il ripiego, per un filo disegnato senza riquadro.
    return document.getElementById('chat-scroll') || document.scrollingElement || document.documentElement;
  }

  function inRiquadro(el) {
    return !!el && el.id === 'chat-scroll';
  }

  function jumpButton() {
    return document.getElementById('chat-jump');
  }

  function distanceFromBottom(el) {
    return el.scrollHeight - el.scrollTop - el.clientHeight;
  }

  /*
    Where "the end of the conversation" is.

    Not the bottom of the page: below the composer sit «Nuova conversazione» and the list of earlier
    conversations, so scrolling to the page's own end lands the athlete on a list of links with the
    newest message screens above them. Measured at 390x844
    the miss was 162 pixels, and it was the whole reason the thread used to have a height of its
    own - the input has to be the last thing on screen.

    So the target is the composer. It carries scroll-margin-bottom in the stylesheet to clear the
    floating bottom bar, which is what stops the browser tucking it exactly behind one.
  */
  function composer() {
    return document.querySelector('.chat-form');
  }

  /* True when the composer, and therefore the newest message above it, is on screen. */
  function endIsVisible() {
    var el = scroller();
    if (inRiquadro(el)) {
      return distanceFromBottom(el) <= AT_BOTTOM_PX;
    }
    var form = composer();
    if (!form) {
      return true;
    }
    return form.getBoundingClientRect().bottom <= window.innerHeight + AT_BOTTOM_PX;
  }

  /*
   * L'altezza del riquadro: lo schermo meno quello che gli sta sopra (la barra in cima, «Chiedi a Myono»),
   * meno la casella sotto e la barra in basso, con un pavimento di 180. Misurata e non scritta nel foglio
   * di stile perche' sopra e sotto cambiano: il sottotitolo va a capo o no, la casella ha la riga delle
   * foto o no. Si rimisura girando il telefono e quando la finestra cambia; su Android si restringe anche
   * con la tastiera aperta, ed e' quello che si vuole: la casella resta sopra la tastiera.
   *
   * E quando tutto ci sta, la pagina sta ferma (`chat-fixed` su <html>): scorre solo il riquadro (Luca, 05/10:
   * «schermata fissa e scorrimento solo nel box chat», la pagina andava su e giu' sotto il dito). Sotto il
   * pavimento di 180 la casella esce dallo schermo, e allora la pagina deve poter scorrere fino a lei.
   */
  function misura() {
    var box = document.getElementById('chat-scroll');
    var form = composer();
    if (!box || !form) {
      // Fuori dalla chat la pagina scorre: il blocco e' della chat, e su <html> sopravvive al cambio di pagina senza
      // ricaricare. Restava acceso tornando alla home dalla barra, e la home non scorreva piu' sotto il dito finche' non
      // si ricaricava (Luca, 08/10, dopo il numero della carta «Dolore», che porta in chat: «smette di andare il
      // touchscreen [...] riparte ricaricando toccando il logo»).
      document.documentElement.classList.remove('chat-fixed');
      return;
    }
    var bar = document.querySelector('.bottom-bar');
    var r = box.getBoundingClientRect();
    var sopra = r.top + window.scrollY;
    var sotto = form.getBoundingClientRect().bottom - r.bottom;
    var barra = bar ? window.innerHeight - bar.getBoundingClientRect().top + 12 : 16;
    var resta = Math.floor(window.innerHeight - sopra - sotto - barra);
    box.style.setProperty('--chat-box-h', Math.max(180, resta) + 'px');
    var ferma = resta >= 180;
    document.documentElement.classList.toggle('chat-fixed', ferma);
    // Ferma in cima: un'ancora (/chat#chat-ultimo, dove arriva il numero della carta «Dolore») puo' aver fatto scorrere
    // la pagina prima del blocco, e una pagina ferma a meta' non si riporta su col dito.
    if (ferma && window.scrollY) {
      window.scrollTo({ top: 0, behavior: 'instant' });
    }
  }

  function toBottom(smooth) {
    var el = scroller();
    if (!el) {
      return;
    }
    var form = composer();
    // 'instant' e non 'auto': con `scroll-behavior: smooth` sul foglio, 'auto' anima, e arrivando alla chat senza
    // ricaricare si vedeva tutta la conversazione scorrere dall'inizio (01/10). Un punto di partenza non si anima.
    if (inRiquadro(el)) {
      el.scrollTo({ top: el.scrollHeight, behavior: smooth ? 'smooth' : 'instant' });
    } else if (form) {
      form.scrollIntoView({ block: 'end', behavior: smooth ? 'smooth' : 'instant' });
    } else {
      el.scrollTo({ top: el.scrollHeight, behavior: smooth ? 'smooth' : 'instant' });
    }
    showJump(false);
  }

  /*
    Dove si apre la chat (10/11, Luca: «con chat corta ogni nuovo messaggio lo manda indietro e si perdono anche io non li
    avevo visti»): sul primo messaggio del coach che non si e' ancora visto («Nuovo», `is-new`), con il suo inizio in cima al
    riquadro, e non in fondo, dove il buongiorno delle 8 era gia' tre messaggi sopra. Se tutti i nuovi stanno nel riquadro,
    in fondo come prima. Senza nuovi, in fondo.
  */
  function firstNew() {
    var t = thread();
    return t ? t.querySelector('.bubble.is-new') : null;
  }

  function toStart() {
    var el = scroller();
    var first = firstNew();
    if (!el || !first || !inRiquadro(el)) {
      toBottom(false);
      return;
    }
    el.scrollTo({ top: Math.max(0, Math.min(distanceFromTop(el, first) - 8, el.scrollHeight - el.clientHeight)),
      behavior: 'instant' });
    showJump(!endIsVisible());
  }

  /* Quanto sta un messaggio sotto la cima del contenuto del riquadro, misurato e non da offsetTop (che conta dal genitore). */
  function distanceFromTop(el, node) {
    return node.getBoundingClientRect().top - el.getBoundingClientRect().top + el.scrollTop;
  }

  /*
    Il primo gesto ferma le correzioni: al 'load' la chat si rimette al primo nuovo (i caratteri e le foto la allungano), ma
    non sotto a un dito che sta gia' leggendo.
  */
  var mossa = false;
  ['pointerdown', 'wheel', 'keydown'].forEach(function (type) {
    document.addEventListener(type, function () { mossa = true; }, { passive: true, capture: true });
  });

  /*
    La pastiglia del messaggio della giornata, in cima (chat/index.html): un'ancora vera, che senza script porta da sola al
    messaggio. Con lo script il riquadro scorre piano, e non la pagina, e il messaggio batte una volta quando arriva.
  */
  document.addEventListener('click', function (event) {
    var mark = event.target.closest && event.target.closest('[data-chat-day-mark]');
    if (!mark) {
      return;
    }
    var anchor = document.getElementById('giornata');
    var el = scroller();
    if (!anchor || !inRiquadro(el)) {
      return;
    }
    event.preventDefault();
    var bubble = anchor.closest('.bubble');
    var lento = window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'instant' : 'smooth';
    el.scrollTo({ top: Math.max(0, distanceFromTop(el, anchor) - 8), behavior: lento });
    if (bubble) {
      bubble.classList.remove('is-reached');
      window.setTimeout(function () {
        bubble.classList.add('is-reached');
        bubble.addEventListener('animationend', function () { bubble.classList.remove('is-reached'); }, { once: true });
      }, lento === 'smooth' ? 360 : 0);
    }
  });

  function showJump(visible) {
    var button = jumpButton();
    if (button) {
      button.hidden = !visible;
    }
  }

  /*
    Watches the page scroll, once.

    On window, not on document.scrollingElement: an element scrolled by the viewport receives no
    scroll event of its own, so listening on it would silently never fire and the jump button would
    never appear. The guard is on <body> rather than on the thread because the window is wired for
    the life of the page - the thread is replaced by every swap, and hanging the flag there would
    add a listener per reply.
  */
  function watch() {
    var el = scroller();
    if (!el) {
      return;
    }
    // Il riquadro ha i suoi eventi di scorrimento, e un segno suo: e' uno per pagina, anche per quelle
    // arrivate senza ricaricare, e resta lo stesso fra una risposta e l'altra.
    if (inRiquadro(el)) {
      if (el.dataset.jumpWired === '1') {
        return;
      }
      el.dataset.jumpWired = '1';
      el.addEventListener('scroll', function () {
        showJump(!endIsVisible());
      }, { passive: true });
      return;
    }
    if (document.body.dataset.jumpWired === '1') {
      return;
    }
    document.body.dataset.jumpWired = '1';
    window.addEventListener('scroll', function () {
      showJump(!endIsVisible());
    });
  }

  /*
    On load, and again once everything has finished laying out.

    DOMContentLoaded fires before web fonts and images have settled, and a thread that grows after
    the scroll leaves the athlete short of the end - measured at 162 pixels the first time this
    was tried. The second pass at 'load' costs nothing and lands it exactly.
  */
  document.addEventListener('DOMContentLoaded', function () {
    mossa = false;
    misura();
    toStart();
    watch();
  });
  // Arrivando alla chat senza ricaricare: dallo stesso punto di un caricamento, il primo nuovo o il fondo.
  window.myonoPagina.quando(function () {
    if (thread()) {
      mossa = false;
      misura();
      toStart();
      watch();
    } else {
      misura();
    }
  });

  window.addEventListener('load', function () {
    misura();
    if (firstNew()) {
      if (!mossa) {
        toStart();
      }
      return;
    }
    if (endIsVisible()) {
      return;
    }
    toBottom(false);
  });
  window.addEventListener('resize', function () {
    var restaInFondo = endIsVisible();
    misura();
    if (restaInFondo) {
      toBottom(false);
    }
  });

  document.addEventListener('click', function (event) {
    if (event.target.closest && event.target.closest('#chat-jump')) {
      toBottom(true);
    }
  });

  /*
    Two swaps replace the thread and they want opposite things.

    A reply arrives: go to the bottom, because the new message is there.

    Older messages arrive: do NOT go to the bottom - the athlete pressed a button at the top of the
    thread and the whole point is to read what was above. The content grows upwards, so anchoring
    to the distance from the bottom holds the view on the same message while the scrollbar extends
    behind it.

    The flag is set from the button's own data attribute rather than from the URL, so the rule
    lives on the control that means it.
   */
  var loadingEarlier = false;
  var anchorFromBottom = 0;

  document.addEventListener('htmx:beforeRequest', function (event) {
    var trigger = event.detail && event.detail.elt;
    loadingEarlier = !!(trigger && trigger.dataset && trigger.dataset.earlier === '1');
    var el = scroller();
    anchorFromBottom = el ? distanceFromBottom(el) : 0;
  });

  document.addEventListener('htmx:afterSwap', function (event) {
    if (!event.target || event.target.id !== 'thread') {
      return;
    }
    var el = scroller();
    if (loadingEarlier && el) {
      el.scrollTop = el.scrollHeight - el.clientHeight - anchorFromBottom;
      showJump(!endIsVisible());
    } else {
      toBottom(false);
    }
    loadingEarlier = false;
    watch();
  });
})();

/* ---------------------------------------------------------------------------
 * The floating "save changes", revealed by the form it watches.
 *
 * "Ogni sezione che prevede la modifica di qualcosa deve avere bottone salva
 * modifiche in sovraimpressione." The bar is in the markup on every such page and
 * starts hidden: a save that is always there, over the quick bar, is a permanent
 * obstruction for something done once in a while, and on a page nobody edited it
 * would be a button with nothing behind it.
 *
 * Listening on the document rather than on each form, and asking the field which
 * form it belongs to. That is what lets one rule serve both shapes: the goals and
 * the profile keep their fields inside the form, while the agenda's day fields sit
 * out among the session cards and reach their form through the form attribute -
 * where an event bubbling up the DOM never passes the form at all.
 * ------------------------------------------------------------------------- */
(function () {
  // Una pagina alla volta (vedi myonoPagina in cima): le barre sono quelle del contenuto che c'e' adesso,
  // e gli ascoltatori sul documento se ne vanno con la pagina che le aveva.
  function inizia(radice, pagina) {
  var bars = document.querySelectorAll('.save-float[data-watch]');
  document.body.classList.remove('has-save-float');
  if (!bars.length) {
    return;
  }

  function reveal(event) {
    var field = event.target;
    var owner = field && field.form ? field.form.id : null;
    if (!owner) {
      return;
    }
    bars.forEach(function (bar) {
      if (bar.dataset.watch === owner && bar.hidden) {
        bar.hidden = false;
        document.body.classList.add('has-save-float');
        keepAbove(bar, field);
      }
    });
  }

  /*
   * The choice just tapped stays in sight. The bar appears where the finger was: on /coach, with the
   * profile warning at the top, the pills of «Alimentazione» sat at 642-686 and the bar came up at
   * 630-686 over them - a second tap to change one's mind landed on «Salva modifiche» and saved the
   * choice being changed, and at 360 it did nothing at all (verifica del browser del taglio 7, 1,
   * 27/09). So once, when the bar first shows, a pill, a box or a menu under it lifts the page just
   * above it; the class on the body gives the end of the page the bar's room (app.css), so there is
   * always somewhere to lift it to. Instantly: a smooth lift leaves the bar over the choice for half a
   * second, and that is where the next tap goes. Not for a text field: the keyboard moves the viewport
   * on its own, and this has not been seen on a phone.
   */
  function keepAbove(bar, field) {
    var choice = field.type === 'radio' || field.type === 'checkbox' || field.tagName === 'SELECT';
    if (!choice) {
      return;
    }
    var shown = field.closest('label') || field;
    var under = shown.getBoundingClientRect().bottom - bar.getBoundingClientRect().top + 8;
    if (under > 0) {
      window.scrollBy({ top: under, behavior: 'instant' });
    }
  }

  // Capture, so a handler that stops the event on its way up cannot also stop the
  // page from admitting that something was edited.
  pagina.ascolta(document, 'input', reveal, true);
  pagina.ascolta(document, 'change', reveal, true);

  /*
   * Annulla: ricarica, e rimette la pagina com'era.
   *
   * "Salva ma anche annulla modifiche." Senza, l'unica uscita da una riorganizzazione sbagliata era
   * salvarla e disfarla a mano, una seduta per volta.
   *
   * Ricaricare e' la cosa giusta e non la scorciatoia: finche' questa barra e' visibile NIENTE E'
   * STATO SPEDITO - e' tutto il suo senso - quindi la verita' e' ancora quella del server. Disfare
   * gli spostamenti a mano vorrebbe dire tenere da parte una copia della settimana di partenza e
   * saperla riapplicare: lo stesso risultato, scritto due volte, con un secondo posto in cui puo'
   * sbagliarsi.
   *
   * location.reload() e non location.href = location.href: il secondo perde il frammento e riporta
   * in cima chi stava guardando la settimana a meta' pagina.
   */
  pagina.ascolta(document, 'click', function (event) {
    var discard = event.target.closest ? event.target.closest('[data-discard]') : null;
    if (discard) {
      event.preventDefault();
      location.reload();
    }
  });
  }
  inizia(document, window.myonoPagina);
  window.myonoPagina.quando(inizia);
})();


/* ---------------------------------------------------------------------------
 * Il giorno aperto, acceso nella striscia della home.
 *
 * "Cliccando le varie giornate nella home deve aprirmi un box uguale a quello
 * «in programma oggi» ma con scritto «in programma mercoledi'»."
 *
 * L'apertura la fa il gruppo di radio da solo, senza script: quello che lo
 * script aggiunge e' dire QUALE delle sette colonne sta parlando nel riquadro.
 * Senza, si tocca il giovedi', compare "giovedi' 17/09" e la colonna resta
 * identica alle altre sei - e al secondo tocco non si sa piu' da dove si era
 * partiti.
 *
 * Qui e non nel foglio di stile, per la stessa ragione dei pannelli
 * dell'agenda: i radio stanno sotto la striscia, e nessun combinatore CSS
 * guarda all'indietro. Spostarli sopra li staccherebbe dai riquadri che aprono,
 * e l'apertura - che e' la funzione - tornerebbe a dipendere da uno script.
 * ------------------------------------------------------------------------- */
(function () {
  // Una pagina alla volta (vedi myonoPagina in cima): si rifa' sul contenuto che arriva senza ricaricare.
  function inizia(radice, pagina) {
    var plans = document.querySelector('.week-plans');
    if (!plans) {
      return;
    }

    function show() {
      var open = plans.querySelector('.week-plan-toggle:checked');
      // L'id e' "wd-" piu' la data: la colonna la ritrova con lo stesso "for".
      var id = open ? open.id : null;
      document.querySelectorAll('.week-day.is-open').forEach(function (day) {
        day.classList.remove('is-open');
      });
      if (!id) {
        return;
      }
      document.querySelectorAll('.week-day-open[for="' + id + '"]').forEach(function (label) {
        label.closest('.week-day').classList.add('is-open');
      });
    }

    plans.addEventListener('change', show);
    // E all'arrivo: tornando indietro il browser ripristina il radio, e la colonna va
    // accesa prima che si tocchi qualcosa. (Dal 04/10 il server non ne apre nessuno: il
    // giorno programmato sta gia' in alto, e qui sotto si apre quello toccato.)
    show();
  }
  inizia(document, window.myonoPagina);
  window.myonoPagina.quando(inizia);
})();

/* ---------------------------------------------------------------------------
 * La seduta che si sta modificando, accesa nella settimana.
 *
 * "La icona della seduta che sto modificando si deve evidenziare nella
 * settimana; chiudendo editor si toglie evidenziazione."
 *
 * Da quando il pannello si apre sotto la griglia e se ne apre uno solo, il
 * cerchio la' sopra e la scheda quaggiu' sono due cose lontane che parlano della
 * stessa seduta - e il pannello dice il giorno a parole, ma la settimana non
 * dice quale dei sette cerchi e'. Con quattro sedute nella stessa settimana
 * "giovedi' 17/09, Corsa" si legge e poi si cerca lo stesso.
 *
 * QUI E NON NEL FOGLIO DI STILE, e non per scelta: il radio sta sotto la
 * griglia, e nessun combinatore CSS guarda all'indietro. L'alternativa sarebbe
 * spostare i radio sopra la settimana, ma allora smetterebbero di essere
 * adiacenti al pannello che aprono - e l'apertura, che e' la funzione, tornerebbe
 * a dipendere da uno script. Meglio il contrario: la funzione senza script,
 * l'evidenziazione con.
 *
 * Su "change" del gruppo e non sul click delle etichette: il gruppo cambia anche
 * per la X che chiude, per la tastiera e per il ritorno indietro del browser, e un
 * ascoltatore sui click li perderebbe tutti e tre. SUL DOCUMENTO e non sulla
 * scheda sotto la griglia: il gruppo ha anche i pannelli delle sedute fuori da
 * questa settimana (taglio 3), e aprirne uno manda il "change" soltanto a lui -
 * il cerchio della settimana restava acceso sotto un altro pannello.
 * ------------------------------------------------------------------------- */
(function () {
  // Una pagina alla volta (vedi myonoPagina in cima): si rifa' sul contenuto che arriva senza ricaricare.
  function inizia(radice, pagina) {
    var panels = document.querySelector('.agenda-panels');
    var week = document.querySelector('.agenda-week');
    if (!panels || !week) {
      return;
    }

    function show() {
      var open = document.querySelector('.agenda-manage-toggle:checked');
      var id = open ? open.dataset.session : null;
      week.querySelectorAll('.agenda-item.is-editing').forEach(function (item) {
        if (item.dataset.session !== id) {
          item.classList.remove('is-editing');
        }
      });
      if (!id) {
        return;
      }
      var item = week.querySelector('.agenda-item[data-session="' + id + '"]');
      if (item) {
        item.classList.add('is-editing');
      }
    }

    pagina.ascolta(document, 'change', function (event) {
      if (event.target.matches && event.target.matches('.agenda-manage-toggle')) {
        show();
      }
    });
    // E all'arrivo: tornando indietro il browser ripristina i radio com'erano, e
    // senza questa riga il cerchio resterebbe spento sotto un pannello aperto.
    show();
  }
  inizia(document, window.myonoPagina);
  window.myonoPagina.quando(inizia);
})();

/* ---------------------------------------------------------------------------
 * Dragging a booked session onto another day.
 *
 * The drop rearranges the page and nothing is sent until the athlete says so.
 *
 * It used to submit on every drop. "Ora spostando una sessione automaticamente
 * ricarica la pagina, non va bene" - and it was not only the reload. Four moves
 * were four page loads, each one landing back at the top of a page the athlete
 * was half way down, and a rearrangement that is three drags long could not be
 * thought through because the first drag was already saved.
 *
 * So a drop writes the day into the session's hidden field, moves the row, and
 * reveals the save bar. One post carries the lot.
 *
 * The day picker that used to sit inside each session's panel («Sposta», held back
 * the same way) is gone since 06/10: the panel's «Giorno» cell opens the «Quando»
 * sheet, which saves the session like «Modifica» always did. With no script that
 * sheet is the way to move anything.
 *
 * Pointer Events, not HTML5 drag-and-drop: the native drag API does not fire on
 * touch at all, and this application is used on a phone.
 * ------------------------------------------------------------------------- */
(function () {
  // Una pagina alla volta (vedi myonoPagina in cima): si rifa' sul contenuto che arriva senza ricaricare.
  function inizia(radice, pagina) {
    var week = document.querySelector('.agenda-week');
    if (!week) {
      return;
    }

    var dragging = null;
    var pointerId = null;

    function dayUnder(x, y) {
      var element = document.elementFromPoint(x, y);
      var row = element ? element.closest('.agenda-day') : null;
      // A day of this week that has already gone is drawn but is not a target: the server refuses a
      // move into the past, so accepting the drop here would only mean an error page after the drag.
      return row && row.dataset.past === 'true' ? null : row;
    }

    /*
     * Puts a session on a day, on the page only.
     *
     * Three things, and all three have to happen together: the row moves, the two day fields - its own
     * and the one of its «Quando» sheet - are rewritten so the save and the sheet agree about where it is,
     * and the day it left and the day it arrived on stop or start saying "riposo".
     */
    function place(item, day) {
      if (!day || day.dataset.past === 'true') {
        return false;
      }
      var from = item.closest('.agenda-day');
      if (day === from) {
        return false;
      }
      /*
        PRIMA DEL PIU', non in fondo alla colonna.

        Era appendChild, e il piu' e' l'ultimo elemento del giorno: una seduta lasciata cadere finiva
        DOPO di lui. "Spostando una seduta il + si sposta, deve rimanere fisso sotto" - e non era il
        piu' a muoversi, era la seduta a scavalcarlo.

        Il foglio di stile non poteva rimediare da solo: il piu' sta in fondo con margin-top: auto, che
        lo spinge in basso ma non lo rimette in coda all'ordine del documento. E "order" avrebbe
        separato ordine visivo e ordine del documento proprio in un modulo che sposta elementi nel
        documento - il tipo di disallineamento che si paga due volte.

        insertBefore con riferimento nullo si comporta come appendChild, quindi i giorni passati - che
        il piu' non ce l'hanno - continuano a funzionare senza un ramo in piu'.
      */
      day.insertBefore(item, day.querySelector('.agenda-add'));

      var field = item.querySelector('.agenda-day-field');
      if (field) {
        field.value = day.dataset.day;
      }
      // Il giorno del foglio «Quando» della seduta (06/10, al posto della tendina) sta fuori dalla seduta: si
      // ritrova dall'id, che e' l'unica cosa che le due meta' hanno in comune. Senza, dopo un trascinamento non
      // ancora salvato il foglio direbbe il giorno di prima, e salvando l'ora ce la riporterebbe. L'evento
      // accende la pastiglia del giorno nuovo (le pastiglie dei giorni, piu' giu').
      var quando = document.getElementById('day-' + item.dataset.session);
      if (quando) {
        quando.value = day.dataset.day;
        quando.dispatchEvent(new Event('input', { bubbles: true }));
      }
      retellRest(from);
      retellRest(day);
      return true;
    }

    /* A day with nothing on it says "riposo", and the label is a class the server set on a page that
       no longer matches what is on screen. */
    function retellRest(day) {
      if (day) {
        day.classList.toggle('agenda-day-free', !day.querySelector('.agenda-item'));
      }
    }

    /*
     * Says the form changed, and lets the save bar hear it like it hears anything else.
     *
     * A value written by script fires nothing, so without this the bar would need a reference to it
     * here - and then every page with a save bar would need its own way of revealing it. One event
     * instead: the field says it changed, and the bar that watches its form appears.
     */
    function somethingToSave(item) {
      var field = item.querySelector('.agenda-day-field');
      if (field) {
        field.dispatchEvent(new Event('input', { bubbles: true }));
      }
    }

    function highlight(row) {
      week.querySelectorAll('.agenda-day.is-target').forEach(function (day) {
        if (day !== row) {
          day.classList.remove('is-target');
        }
      });
      if (row) {
        row.classList.add('is-target');
      }
    }

    function reset() {
      if (dragging) {
        dragging.classList.remove('is-dragging');
        dragging.style.transform = '';
      }
      highlight(null);
      document.body.classList.remove('is-dragging-session');
      dragging = null;
      pointerId = null;
    }

    /*
     * Un cerchio, due gesti.
     *
     * "Togli pallini di spostamento e metti un piccolo reminder: tocca e trascina le icone per
     * spostare gli allenamenti."
     *
     * La presa era un elemento a parte proprio per non dover distinguere niente: si trascinava da li'
     * e si toccava il resto. Tolta lei, il cerchio deve fare tutte e due - e a separarli e' QUANTO IL
     * DITO SI MUOVE, non quanto resta fermo. La soglia e non il tempo: una pressione lunga che apre
     * dopo mezzo secondo si prova una volta e poi non la si aspetta piu', mentre "se ti sposti stai
     * trascinando" e' la regola che ogni lista riordinabile di telefono usa gia', quindi la si conosce
     * senza impararla.
     *
     * Sei pixel, perche' un dito appoggiato su un vetro non sta mai del tutto fermo: sotto quella
     * soglia il tocco resta un tocco, e il cerchio - che e' un <label> - apre la sua scheda da se'.
     */
    var TO_DRAG = 6;
    var pending = null;
    var startX = 0;
    var startY = 0;

    /*
     * Un trascinamento non deve anche aprire la scheda.
     *
     * Il cerchio e' un <label for>, e a spuntare la casella e' il click che segue il pointerup. Non
     * basta fermare il pointerup: il click e' un evento suo e arriva dopo. In cattura, perche' il
     * browser lo consegna all'etichetta prima che risalga da qualunque altra parte.
     *
     * E SI DISARMA DA SOLO. Col mouse il click segue davvero il rilascio, subito; COL DITO NO: dopo
     * un trascinamento il browser non manda nessun click, e l'ascolto restava li' fino al primo tocco
     * vero - «Salva modifiche», «Annulla», un altro cerchio, la freccia - e se lo mangiava. Misurato
     * col dito, otto casi su otto, anche dopo un trascinamento che non aveva spostato niente
     * (verifiche del 26/09). Un pointerdown nuovo e' un tocco nuovo, non il click del trascinamento:
     * li' si toglie, e comunque dopo CLICK_AFTER_DRAG, che e' molto piu' del tempo in cui il click
     * del mouse arriva.
     */
    var CLICK_AFTER_DRAG = 400;

    function swallowNextClick() {
      var timer = null;
      function eat(event) {
        event.preventDefault();
        event.stopPropagation();
        disarm();
      }
      function disarm() {
        document.removeEventListener('click', eat, true);
        document.removeEventListener('pointerdown', disarm, true);
        window.clearTimeout(timer);
      }
      // Si toglie da solo (disarm): non serve che lo tolga la pagina.
      document.addEventListener('click', eat, true);
      document.addEventListener('pointerdown', disarm, true);
      timer = window.setTimeout(disarm, CLICK_AFTER_DRAG);
    }

    function beginDrag(item) {
      dragging = item;
      item.classList.add('is-dragging');
      item.dataset.startX = String(startX);
      item.dataset.startY = String(startY);
      // Come sopra: impedisce che la pressione lunga del browser selezioni il testo della carta e
      // apra il menu contestuale sopra la settimana mentre sotto il trascinamento va avanti.
      document.body.classList.add('is-dragging-session');
      var selection = window.getSelection();
      if (selection) {
        selection.removeAllRanges();
      }
    }

    week.addEventListener('pointerdown', function (event) {
      var item = event.target.closest ? event.target.closest('.agenda-item') : null;
      // Una seduta di un giorno passato non si sposta, e nemmeno una fatta (scan, giro 3, S-168): il
      // server rifiuterebbe comunque, e un trascinamento che finisce in una pagina di errore e'
      // peggio di uno che non parte.
      if (!item || item.closest('.agenda-day').dataset.past === 'true'
          || item.classList.contains('agenda-item-done')) {
        return;
      }
      pending = item;
      pointerId = event.pointerId;
      startX = event.clientX;
      startY = event.clientY;
    });

    pagina.ascolta(document, 'pointermove', function (event) {
      if (event.pointerId !== pointerId) {
        return;
      }
      if (pending && !dragging
              && Math.max(Math.abs(event.clientX - startX), Math.abs(event.clientY - startY))
                      > TO_DRAG) {
        beginDrag(pending);
      }
      if (!dragging) {
        return;
      }
      // Due assi e non piu' uno solo: la settimana e' una fila di colonne, quindi lo spostamento che
      // conta e' quello orizzontale. Con il solo translateY il cerchio restava incollato alla sua
      // colonna mentre il dito era gia' due giorni piu' in la'.
      var movedX = event.clientX - Number(dragging.dataset.startX || 0);
      var movedY = event.clientY - Number(dragging.dataset.startY || 0);
      dragging.style.transform = 'translate(' + movedX + 'px, ' + movedY + 'px)';
      highlight(dayUnder(event.clientX, event.clientY));
    });

    pagina.ascolta(document, 'pointerup', function (event) {
      if (event.pointerId !== pointerId) {
        return;
      }
      pending = null;
      if (!dragging) {
        // Il dito non si e' mosso: era un tocco, e l'etichetta apre la sua scheda da se'.
        pointerId = null;
        return;
      }
      var target = dayUnder(event.clientX, event.clientY);
      var moving = dragging;
      reset();
      swallowNextClick();

      // Lasciata fuori dalla settimana, o dov'era gia': non e' successo niente.
      if (place(moving, target)) {
        somethingToSave(moving);
      }
    });

    pagina.ascolta(document, 'pointercancel', function () {
      pending = null;
      reset();
    });

  }
  inizia(document, window.myonoPagina);
  window.myonoPagina.quando(inizia);
})();

/* ---------------------------------------------------------------------------
 * Un testo lungo in una scatola stretta scende di misura, invece di tagliarsi.
 *
 * Luca, 05/10: «30-45″» nella scatola delle ripetizioni, a 360 punti, si leggeva «30-45'» - nella
 * scheda come nel tracker. La scatola e' larga una sessantina di punti, e a 19 il testo ne chiede di
 * piu'. Si misura e non si contano le lettere: «8-12» ci sta, e «102,5» anche (misurato il 26/09).
 * Quando il testo esce, la scatola prende is-long e scende a 16, piu' leggero e un poco piu' stretto
 * (app.css): sotto i 16 Safari su iPhone ingrandisce la pagina appena ci si mette a fuoco. Le
 * ripetizioni sono testo libero fino a venti caratteri («8-12 per lato»): un testo che cosi' ancora
 * non ci sta si legge intero dentro, scorrendo, come prima.
 *
 * Si rimisura scrivendo, dopo uno scambio HTMX, e quando la scatola cambia misura: nella creazione
 * guidata le scatole nascono nascoste (un passo non mostrato, una piega chiusa), e una scatola non
 * disegnata e' larga zero - la si misura quando appare (ResizeObserver). E quando arrivano i
 * caratteri: misurate col carattere di riserva, piu' stretto del Jost, sul tracker e sulla scheda le
 * scatole risultavano tutte giuste, e «30-45″» restava tagliato finche' non ci si scriveva (visto in
 * Chromium, 05/10). Prima si tolgono tutte le classi e poi si legge: togliere e leggere una scatola
 * alla volta ricalcola la pagina una volta per scatola.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  function misuraLeScatole(scatole) {
    scatole.forEach(function (box) { box.classList.remove('is-long'); });
    scatole.filter(function (box) {
      return box.scrollWidth > box.clientWidth + 1;
    }).forEach(function (box) { box.classList.add('is-long'); });
  }

  var osserva = window.ResizeObserver ? new window.ResizeObserver(function (voci) {
    misuraLeScatole(voci.map(function (voce) { return voce.target; }));
  }) : null;

  function misuraTutte(radice) {
    var scatole = Array.prototype.slice.call((radice || document).querySelectorAll('input.session-box'));
    misuraLeScatole(scatole);
    if (osserva) {
      scatole.forEach(function (box) { osserva.observe(box); });
    }
  }

  document.addEventListener('input', function (event) {
    var box = event.target;
    if (box && box.matches && box.matches('input.session-box')) {
      misuraLeScatole([box]);
    }
  });
  document.body.addEventListener('htmx:afterSwap', function (event) {
    misuraTutte(event.target && event.target.querySelectorAll ? event.target : document);
  });
  if (document.fonts) {
    document.fonts.ready.then(function () { misuraTutte(document); });
    document.fonts.addEventListener('loadingdone', function () { misuraTutte(document); });
  }
  misuraTutte(document);
})();

/* ---------------------------------------------------------------------------
 * Trascinare i blocchi e gli esercizi mentre si scrive una scheda (04/12, Luca: «metti ovunque la logica di trascinare
 * blocchi per spostarli durante la creazione e modifica»).
 *
 * Gli elenchi a una riga per voce della creazione e della scheda a blocchi salvata ([data-plan-create-block-list],
 * [data-plan-create-exercise-list]): ogni riga ha la presa a sinistra nel suo sommario ([data-row-grip]). Lo stesso gesto
 * di «Riordina» - la presa, il sollevamento (myonoLift), sopra la metà del vicino va prima, sotto va dopo - e lo stesso
 * patto: niente va al server. Spostata la riga, l'elenco riceve «plan-rows-moved», e il modulo che lo conosce rinumera i
 * nomi dei campi; sulla scheda salvata la barra «Salva modifiche» la scopre l'osservatore dell'elenco, che vede il figlio
 * spostato. La presa sta dentro al <summary>: il tocco su di lei non apre né chiude la riga (il click si mangia).
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var LISTS = '[data-plan-create-block-list], [data-plan-create-exercise-list]';
  var dragging = null;
  var pointerId = null;
  var startY = 0;
  var startBox = null;
  var listBox = null;

  function rowUnder(list, x, y) {
    var element = document.elementFromPoint(x, y);
    var row = element && element.closest ? element.closest('details') : null;
    while (row && row.parentNode !== list) {
      row = row.parentNode && row.parentNode.closest ? row.parentNode.closest('details') : null;
    }
    return row;
  }

  function highlight(row) {
    document.querySelectorAll('.is-drop-target').forEach(function (other) {
      if (other !== row) other.classList.remove('is-drop-target');
    });
    if (row && row !== dragging) row.classList.add('is-drop-target');
  }

  function reset() {
    if (dragging) {
      dragging.classList.remove('is-dragging');
      dragging.style.transform = '';
    }
    highlight(null);
    document.body.classList.remove('is-dragging-session');
    dragging = null;
    pointerId = null;
  }

  document.addEventListener('pointerdown', function (event) {
    var grip = event.target.closest ? event.target.closest('[data-row-grip]') : null;
    var row = grip && grip.closest('details');
    if (!row || !row.parentNode.matches(LISTS)) return;
    dragging = row;
    pointerId = event.pointerId;
    startY = event.clientY;
    row.classList.add('is-dragging');
    // Misurate adesso: durante il trascinamento la riga è già spostata dalla trasformazione.
    startBox = row.getBoundingClientRect();
    listBox = row.parentNode.getBoundingClientRect();
    document.body.classList.add('is-dragging-session');
    event.preventDefault();
  });

  document.addEventListener('pointermove', function (event) {
    if (!dragging || event.pointerId !== pointerId) return;
    window.myonoLift(dragging, event.clientY - startY, listBox, startBox);
    highlight(rowUnder(dragging.parentNode, event.clientX, event.clientY));
  });

  document.addEventListener('pointerup', function (event) {
    if (!dragging || event.pointerId !== pointerId) return;
    var moving = dragging;
    var list = moving.parentNode;
    var over = rowUnder(list, event.clientX, event.clientY);
    reset();
    if (!over || over === moving) return;
    var box = over.getBoundingClientRect();
    var before = event.clientY < box.top + box.height / 2;
    list.insertBefore(moving, before ? over : over.nextSibling);
    list.dispatchEvent(new CustomEvent('plan-rows-moved', { bubbles: true }));
  });

  document.addEventListener('pointercancel', reset);

  // La presa sta nel sommario: il suo click aprirebbe o chiuderebbe la riga.
  document.addEventListener('click', function (event) {
    if (event.target.closest && event.target.closest('[data-row-grip]')) {
      event.preventDefault();
      event.stopPropagation();
    }
  }, true);
})();

/* ---------------------------------------------------------------------------
 * «Riordina»: un esercizio della scheda si trascina dalla sua presa, come una scheda in libreria.
 *
 * Luca, 05/10, sulla vista con le frecce: «Il riordina non mi piace deve avere il solito simbolo per
 * trascinare», e poi, sulla libreria: «stessa logica e stile che c'e' qui». La presa, lo stesso
 * sollevamento (myonoLift), lo stesso rilascio - sopra la meta' del vicino va prima, sotto va dopo - e
 * lo stesso patto: il rilascio non spedisce niente. Scopre la barra «Salva modifiche» con un evento
 * input da uno dei campi dell'ordine, che e' come la barra sa di quale modulo e' (il suo modulo
 * fuori dall'elenco, per attributo form). I campi nascosti stanno nelle righe e le seguono nel
 * documento: il salva li manda nell'ordine nuovo, e «Annulla» ricarica la pagina com'era.
 *
 * Diverso dal modulo della libreria (tolto il 24/10) per un motivo solo: quello si agganciava alla lista una volta,
 * al caricamento, e qui la lista e' dentro alla scheda, che gli scambi HTMX ridisegnano. Quindi delegato
 * sul documento. Le frecce di chi non ha lo script si nascondono qui, come in libreria.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var dragging = null;
  var pointerId = null;
  var startY = 0;
  var startBox = null;
  var listBox = null;

  function rowUnder(x, y) {
    var element = document.elementFromPoint(x, y);
    return element && element.closest ? element.closest('.plan-order-list > .plan-order-row') : null;
  }

  function highlight(row) {
    document.querySelectorAll('.plan-order-row.is-target').forEach(function (other) {
      if (other !== row) {
        other.classList.remove('is-target');
      }
    });
    if (row && row !== dragging) {
      row.classList.add('is-target');
    }
  }

  function reset() {
    if (dragging) {
      dragging.classList.remove('is-dragging');
      dragging.style.transform = '';
    }
    highlight(null);
    document.body.classList.remove('is-dragging-session');
    dragging = null;
    pointerId = null;
  }

  document.addEventListener('pointerdown', function (event) {
    var grip = event.target.closest ? event.target.closest('.plan-order-list .plan-grip') : null;
    if (!grip) {
      return;
    }
    dragging = grip.closest('.plan-order-row');
    if (!dragging) {
      return;
    }
    pointerId = event.pointerId;
    startY = event.clientY;
    dragging.classList.add('is-dragging');
    // Misurate ADESSO: durante il trascinamento la riga e' gia' spostata dalla trasformazione.
    startBox = dragging.getBoundingClientRect();
    listBox = dragging.parentNode.getBoundingClientRect();
    document.body.classList.add('is-dragging-session');
    event.preventDefault();
  });

  document.addEventListener('pointermove', function (event) {
    if (!dragging || event.pointerId !== pointerId) {
      return;
    }
    window.myonoLift(dragging, event.clientY - startY, listBox, startBox);
    highlight(rowUnder(event.clientX, event.clientY));
  });

  document.addEventListener('pointerup', function (event) {
    if (!dragging || event.pointerId !== pointerId) {
      return;
    }
    var over = rowUnder(event.clientX, event.clientY);
    var moving = dragging;
    reset();
    if (!over || over === moving) {
      return;
    }
    var box = over.getBoundingClientRect();
    var before = event.clientY < box.top + box.height / 2;
    over.parentNode.insertBefore(moving, before ? over : over.nextSibling);
    // Qualcosa da salvare: la barra in sovraimpressione si scopre all'input di un campo del suo modulo.
    var campo = moving.querySelector('input[name="ids"]');
    if (campo) {
      campo.dispatchEvent(new Event('input', { bubbles: true }));
    }
  });

  document.addEventListener('pointercancel', reset);

  // Con il trascinamento vivo le frecce sono un secondo modo, piu' lento, di fare la stessa cosa.
  function nascondiLeFrecce(radice) {
    (radice || document).querySelectorAll('.plan-order-list .plan-move').forEach(function (frecce) {
      frecce.hidden = true;
    });
  }
  nascondiLeFrecce(document);
  document.body.addEventListener('htmx:afterSwap', function (event) {
    nascondiLeFrecce(event.target && event.target.querySelectorAll ? event.target : document);
  });
})();

/* ---------------------------------------------------------------------------
 * The big figures count up from zero.
 *
 * Its own module because a module that returns early on pages without its own
 * element takes everything inside it along - the first version of this sat inside
 * the proposed week's drag and animated nothing anywhere, which is the sort of bug
 * that looks like the feature was never asked for.
 * ------------------------------------------------------------------------ */
(function () {
  /*
   * Half a second, on the two numbers the page is actually about: the readiness score and the day's
   * calories. It is decoration, and it earns its place by drawing the eye to the number rather than
   * away from it - the figure the athlete opened the application for is the one that moves.
   *
   * Three rules keep it from costing anything:
   *
   * - the real value is in the markup. This reads it, counts to it and writes it back exactly as it
   *   found it, so with scripts unavailable the number is simply there;
   * - prefers-reduced-motion is honoured and nothing moves at all. Animated numbers are a genuine
   *   problem for vestibular disorders, and this one is worth nobody's headache;
   * - un numero con il separatore delle migliaia viene lasciato fermo, invece di essere riscritto a
   *   ogni fotogramma indovinando la lingua dell'atleta. Percentuali, unita' attaccate e una cifra
   *   decimale invece si contano: vedi countUp.
   *
   * Marked done on the element, because the same figure can be reached twice: once on load and
   * again by an htmx:afterSwap whose target contains it. (The dashboard's hero used to be swapped
   * in again when an import finished; that path is gone, the guard is still what keeps any later
   * swap from re-counting.) A number that re-animates on every swap would be a flicker with no
   * meaning.
   */
  /*
   * Cosa sa contare.
   *
   * All'inizio solo numeri interi puri. "Ogni contatore, che sia di percentuale che sia numerico a
   * calorie eccetera, non deve avere il valore fisso ma deve avere un contatore come quello che ha
   * il cerchio": e sullo schermo i contatori quasi mai sono interi puri - sono "80%", sono "7,5",
   * sono "2.909". Quindi il testo si spezza in tre: quello che viene prima, il numero, quello che
   * viene dopo. Si conta il numero e si riattaccano gli altri due a ogni fotogramma.
   *
   * Il numero puo' avere UNA cifra decimale, con la virgola o con il punto secondo la lingua della
   * pagina, e quella lo stesso separatore lo rimette. Due decimali non li conta nessuno guardando.
   *
   * Un valore con il separatore delle migliaia resta escluso, ed e' voluto: rimetterlo a ogni
   * fotogramma vuol dire decidere se l'atleta scrive 2.909 o 2,909, cioe' indovinare una lingua che
   * la pagina gia' conosce e questo script no. Meglio un numero fermo che un numero sbagliato.
   */
  var NUMERO = /^([^\d-]*?)(\d+(?:[.,]\d)?)(\D*)$/;

  /*
   * E due forme che il server dichiara, perche' lui la lingua la sa (23/10: «I grafici e i valori devono sempre presentare
   * animazione di crescita», sulle pagine di calorie, passi e sonno, dove i numeri sono «2.134» e «5h 24m»):
   *  - data-countup="thousands": un intero con il separatore delle migliaia, che si rimette quello trovato nel testo;
   *  - data-countup="hm": le ore e i minuti del sonno, «5h 24m», contati in minuti.
   * Senza la dichiarazione la regola qui sopra resta: un numero con le migliaia non si indovina.
   */
  var MIGLIAIA = /^([^\d-]*?)(\d{1,3}(?:([.,\u00a0\u202f])\d{3})*)(\D*)$/;
  var ORE = /^(\d+)h\s*(\d{1,2})m$/;

  /** Spezza il testo di un contatore, o null se non e' un numero che si possa contare. */
  function leggi(element) {
    var testo = (element.dataset.countupTo || element.textContent).trim();
    if (element.dataset.countup === 'hm') {
      var ore = ORE.exec(testo);
      var minuti = ore ? Number(ore[1]) * 60 + Number(ore[2]) : 0;
      return minuti > 0 ? { forma: 'hm', target: minuti } : null;
    }
    if (element.dataset.countup === 'thousands') {
      var gruppi = MIGLIAIA.exec(testo);
      var intero = gruppi ? parseInt(gruppi[2].replace(/\D/g, ''), 10) : 0;
      return intero > 0
          ? { forma: 'thousands', prima: gruppi[1], dopo: gruppi[4], gruppo: gruppi[3] || '.', target: intero }
          : null;
    }
    // Il valore vero, che dopo l'azzeramento non e' piu' nel testo ma sull'elemento.
    var pezzi = NUMERO.exec(testo);
    if (!pezzi) {
      return null;
    }
    var target = parseFloat(pezzi[2].replace(',', '.'));
    if (!(target > 0)) {
      return null; // zero non ha niente da percorrere, e un negativo non e' un contatore
    }
    return {
      prima: pezzi[1],
      dopo: pezzi[3],
      separatore: pezzi[2].indexOf(',') >= 0 ? ',' : '.',
      decimali: /[.,]/.test(pezzi[2]) ? 1 : 0,
      target: target
    };
  }

  /**
   * Writes the text of a counter in place: the text node keeps its place and only its value changes. Replacing it
   * (textContent) is a node inserted at every frame, and the :has() rules on the root made the browser restyle the whole
   * home for it - the counters of «Alimentazione» were 1.5 s of dropped frames (15/12, Luca: «sono ancora scattose le
   * animazioni»).
   */
  function setText(element, text) {
    var node = element.firstChild;
    if (node && node.nodeType === 3 && node === element.lastChild) {
      if (node.nodeValue !== text) node.nodeValue = text;
      return;
    }
    element.textContent = text;
  }

  /** Scrive un valore con lo stesso contorno e lo stesso separatore del valore vero. */
  function scrivi(element, parti, valore) {
    if (parti.forma === 'hm') {
      var minuti = Math.round(valore);
      setText(element, Math.floor(minuti / 60) + 'h ' + String(minuti % 60).padStart(2, '0') + 'm');
      return;
    }
    if (parti.forma === 'thousands') {
      setText(element, parti.prima
          + String(Math.round(valore)).replace(/\B(?=(\d{3})+(?!\d))/g, parti.gruppo) + parti.dopo);
      return;
    }
    var cifra = parti.decimali
        ? valore.toFixed(1).replace('.', parti.separatore)
        : String(Math.round(valore));
    setText(element, parti.prima + cifra + parti.dopo);
  }

  function countUp(element) {
    var parti = leggi(element);
    if (element.dataset.countupDone || !parti) {
      return;
    }
    element.dataset.countupDone = '1';
    // The true value stays on the element, so a part of the home that leaves can set it back to zero and count again.
    if (!element.dataset.countupTo) element.dataset.countupTo = element.textContent.trim();
    var run = (element.myonoCountRun || 0) + 1;
    element.myonoCountRun = run;
    var started = null;
    /*
      Un secondo e mezzo, chiesto guardando le due caselle del carico: "animazione di queste cifre
      deve durare 1,5 sec". Un secondo era il tempo di una cifra che sale e basta; a uno e mezzo la
      si segue - e sono le stesse due caselle che l'anello sopra giustifica, quindi devono muoversi
      con lui e non prima.
    */
    var DURATION = 1500;

    function frame(now) {
      if (element.myonoCountRun !== run) return;
      if (started === null) {
        started = now;
      }
      var progress = Math.min(1, (now - started) / DURATION);
      // Eased out: fast at first and settling onto the value, which reads as arriving rather than
      // as a counter being wound.
      var eased = 1 - Math.pow(1 - progress, 3);
      scrivi(element, parti, parti.target * eased);
      if (progress < 1) {
        requestAnimationFrame(frame);
      } else {
        scrivi(element, parti, parti.target);
      }
    }
    requestAnimationFrame(frame);
  }

  /*
   * Un contatore parte quando lo si guarda, non quando la pagina si apre.
   *
   * "Falle lente perche' quando carico la pagina sono piu' giu' e quindi non riesco a vederle" -
   * detto cerchiando le due caselle del carico, che stanno sotto alla piega.
   *
   * Rallentare da solo non bastava, ed e' la cosa da capire: se un numero e' fuori schermo quando la
   * pagina si apre, non c'e' durata che lo renda visibile - finisce comunque prima che l'occhio ci
   * arrivi. Quello che serve e' che non cominci affatto finche' non lo si guarda.
   *
   * Quindi chi e' sotto alla piega viene messo a zero subito e conta quando entra nello schermo; chi
   * e' gia' in vista conta all'apertura, come prima. Azzerare anche quello in vista sarebbe un numero
   * vero che sparisce sotto gli occhi di chi lo sta leggendo.
   *
   * Solo per quello che sta PIU' IN BASSO, e non genericamente per quello che non si vede: un numero
   * dentro a una piega chiusa non entra mai nello schermo, e azzerarlo lo lascerebbe a zero per
   * sempre. Quello si conta e basta.
   */
  /**
   * Fa qualcosa a un elemento quando entra nello schermo, e subito se ci e' gia'.
   *
   * <p>Una fabbrica e non un osservatore solo, perche' i due che servono guardano quantita' diverse:
   * mezza casella per un numero, che e' piccolo, un quinto per una barra, che sta in una lista alta
   * quanto mezzo schermo e a meta' non ci arriverebbe mai.
   */
  function osservatoreCon(opzioni, azione) {
    if (typeof IntersectionObserver !== 'function') {
      return null;
    }
    return new IntersectionObserver(function (voci, chi) {
      voci.forEach(function (voce) {
        if (voce.isIntersecting) {
          // Smette di guardarlo subito: una volta per apertura di pagina, non a ogni passaggio.
          // Chi legge scorre su e giu' per la stessa schermata, e una figura che riparte ogni volta
          // smette di essere un ingresso e diventa un tic.
          chi.unobserve(voce.target);
          azione(voce.target);
        }
      });
    }, opzioni);
  }

  // Mezza casella dentro allo schermo: partire al primo pixel vorrebbe dire contare mentre il numero
  // e' ancora sul bordo inferiore, cioe' di nuovo non vederlo.
  var osservatore = osservatoreCon({ threshold: 0.5 }, countUp);

  /** Vero quando l'elemento e' disegnato e sta sotto al bordo inferiore dello schermo. */
  /*
    ---------- quando una figura deve aspettare, e quando puo' partire subito ----------

    "TUTTE le animazioni devono partire quando sono circa a centro schermo, o in alto se presenti
    gia' in apertura, altrimenti rischiamo che l'utente non le veda e avvengano fuori schermo."

    Sono due casi e un solo confine, ed e' il bordo BASSO della fascia centrale:

    - una figura che comincia SOTTO quel bordo aspetta. Non e' ancora guardata - e' spuntata dal
      fondo, o e' fuori schermo del tutto - e l'osservatore la fara' partire quando entrera' nella
      fascia. Qui rientra il grafico del peso, che sta sotto il modulo della pesata: era in pagina
      all'apertura, quindi partiva subito, e chi ci arrivava scorrendo lo trovava gia' disegnato -
      "l'animazione deve partire quando e' a centro schermo".

    - una figura che comincia DENTRO la fascia, o SOPRA di essa, parte subito. E' sotto gli occhi
      adesso, e per quella sopra e' anche l'unica occasione: scorrendo si allontana dalla fascia
      invece di avvicinarsi, quindi aspettare vorrebbe dire non partire mai. E' l'anello in cima
      alla home.

    La prova era "sta sotto la piega", cioe' sotto il bordo dello schermo: sbagliava tutto il ceto di
    mezzo, le figure gia' in pagina ma in fondo, che sono esattamente quelle che l'atleta non fa in
    tempo a vedere.
  */
  var FASCIA = 0.3;

  /**
   * True when an element is drawn beside the screen, in a part of the home carousel that is not in view (15/12, Luca: «le
   * animazioni partono solo per il fascicolo visionato»): it waits until its part slides in, whatever its height.
   */
  function beside(element) {
    var box = element.getBoundingClientRect();
    if (box.width <= 0) return false;
    var width = window.innerWidth || 0;
    return box.left >= width - 1 || box.right <= 1;
  }

  function daAspettare(element) {
    var box = element.getBoundingClientRect();
    if (box.width <= 0) {
      return false;
    }
    var altezza = window.innerHeight || 0;
    return box.top > altezza * (1 - FASCIA);
  }

  /*
   * `aspetta` e' la misura gia' fatta per questo elemento (vedi animateFigures): misurare qui, dopo
   * aver riscritto la cifra di quello prima, costringeva il browser a reimpaginare la pagina intera a
   * ogni elemento - 350 ms su un telefono simulato, per decidere quali numeri animare (01/10, «il
   * cambio di pagina e' troppo lento»). Prima tutte le misure, poi tutte le scritture.
   */
  function guarda(element, aspetta) {
    var parti = leggi(element);
    if (!parti) {
      return;
    }
    if (!osservatore || !aspetta) {
      countUp(element);
      return;
    }
    // Il valore vero si mette al sicuro sull'elemento prima di azzerare il testo: e' l'unica copia
    // che rimane, e senza scripting o con l'osservatore che non scatta resta comunque leggibile qui.
    element.dataset.countupTo = element.textContent.trim();
    scrivi(element, parti, 0);
    osservatore.observe(element);
  }

  /*
   * Niente si anima fuori dallo schermo.
   *
   * "Tutte le animazioni devono partire quando vengono inquadrate, non devono mai partire fuori
   * schermo." E' la regola generale di cui i contatori qui sopra erano il primo caso: un'animazione
   * che finisce prima che l'occhio arrivi non e' un'animazione, e' un cambio di stato che nessuno ha
   * visto - piu' il lavoro di disegnarlo.
   *
   * Il meccanismo e' uno solo per tutte: chi porta data-when-seen prende la classe "is-visible"
   * quando entra nello schermo, e il foglio di stile ci appende le sue animazioni. Chi e' gia' in
   * vista la prende subito, senza aspettare niente.
   *
   * SENZA SCRIPT NON SUCCEDE NULLA, ED E' VOLUTO: la classe si AGGIUNGE per animare, non si toglie
   * per fermare, quindi lo stato scritto nel foglio di stile e' sempre quello finito. Una piega
   * chiusa che non entra mai nello schermo mostra il suo contenuto fermo e giusto, invece di restare
   * bloccata a meta' di un'animazione che non partira' mai.
   *
   * QUANDO SONO CIRCA AL CENTRO. "Devono crescere solo quando sono circa al centro dello schermo":
   * non appena spuntano dal bordo inferiore, che e' il momento in cui l'occhio e' ancora sulla riga
   * di sopra. Il margine negativo restringe lo schermo a una fascia centrale, e la figura parte
   * quando ci entra dentro - qualunque sia la sua altezza, che e' quello che una soglia in
   * percentuale non sa fare: meta' di una carta alta due schermi non arriva mai.
   *
   * La fascia e' il 40% centrale e non il 20%, ed e' una misura, non un gusto. Con una fascia da 160
   * pixel su uno schermo da 800, un colpo di pollice che sposta la pagina di ottocento pixel in un
   * fotogramma la scavalca: l'elemento non si trova MAI dentro alla fascia in nessun fotogramma
   * campionato, e l'animazione non parte affatto. Visto succedere saltando da 1500 a 2300 in una
   * volta. A 320 pixel il salto dovrebbe essere il doppio per mancarla.
   *
   * E se anche la mancasse, il peggio e' una figura gia' alta come deve: lo stato di riposo e'
   * quello finito, sempre.
   */
  var osservatoreFigure = osservatoreCon(
      // -30% da sopra e da sotto: la stessa FASCIA della prova qui sopra, scritta nell'unita' che
      // l'osservatore capisce. Cambiarne una sola sconnette le due strade - la figura che parte
      // subito e quella che parte scorrendo seguirebbero due regole diverse.
      { rootMargin: '-30% 0px -30% 0px', threshold: 0 },
      function (element) {
        element.classList.add('is-visible');
        ricordaVisto(element);
      });

  /*
   * Una figura che porta data-seen-once si anima una volta per chiave, nella sessione del browser: la settimana si riempie la
   * prima volta che la si guarda, e tornando sulla Home e' gia' piena (Luca, 02/10, dal mock: «una volta sola, tornando sulla
   * pagina non si ripete»). La chiave e' quella della figura (il lunedi' della settimana), quindi una settimana nuova si
   * riempie di nuovo. Senza memoria del browser si anima ogni volta, che e' il comportamento delle altre figure.
   */
  function giaVisto(element) {
    var chiave = element.getAttribute('data-seen-once');
    if (!chiave) return false;
    try { return sessionStorage.getItem('myonoSeen:' + chiave) === '1'; } catch (e) { return false; }
  }
  function ricordaVisto(element) {
    var chiave = element.getAttribute('data-seen-once');
    if (!chiave) return;
    try { sessionStorage.setItem('myonoSeen:' + chiave, '1'); } catch (e) { /* si animera' di nuovo, e basta */ }
  }

  /*
   * The parts of the home carousel (15/12, Luca: «le animazioni partono solo per il fascicolo visionato», then «le animazioni
   * non partono proprio più dopo la prima»). A part beside the screen is held at the start - its figures on their first
   * frame, paused, its counters at zero - and plays each time it settles in view; the part it leaves is set back and held
   * again. Below the band, a figure of the part in view still waits to be scrolled to.
   */
  var heldFigures = osservatoreCon({ rootMargin: '-30% 0px -30% 0px', threshold: 0 }, function (element) {
    element.classList.remove('is-held');
    ricordaVisto(element);
  });
  var heldCounters = osservatoreCon({ threshold: 0.5 }, countUp);

  function figuresOf(part) {
    return Array.prototype.slice.call(part.querySelectorAll('[data-when-seen]'))
        .filter(function (element) { return !giaVisto(element); });
  }

  function countersOf(part) {
    return Array.prototype.slice.call(part.querySelectorAll('[data-countup]'));
  }

  function holdFigure(element) {
    if (heldFigures) heldFigures.unobserve(element);
    element.classList.remove('is-visible');
    element.classList.add('is-held');
  }

  function holdCounter(element) {
    if (heldCounters) heldCounters.unobserve(element);
    if (osservatore) osservatore.unobserve(element);
    var parti = leggi(element);
    if (!parti) return;
    if (!element.dataset.countupTo) element.dataset.countupTo = element.textContent.trim();
    element.myonoCountRun = (element.myonoCountRun || 0) + 1;
    delete element.dataset.countupDone;
    scrivi(element, parti, 0);
  }

  function holdPart(part) {
    var figures = figuresOf(part);
    figures.forEach(holdFigure);
    // One layout for the whole part, so the animations start again from their first frame.
    if (figures.length) void part.offsetWidth;
    figures.forEach(function (element) { element.classList.add('is-visible'); });
    countersOf(part).forEach(holdCounter);
  }

  function playPart(part) {
    var figures = figuresOf(part).filter(function (element) { return element.classList.contains('is-held'); });
    var counters = countersOf(part).filter(function (element) { return !element.dataset.countupDone; });
    var figuresWait = figures.map(daAspettare);
    var countersWait = counters.map(daAspettare);
    figures.forEach(function (element, i) {
      if (figuresWait[i] && heldFigures) {
        heldFigures.observe(element);
      } else {
        element.classList.remove('is-held');
        ricordaVisto(element);
      }
    });
    counters.forEach(function (element, i) {
      if (countersWait[i] && heldCounters) heldCounters.observe(element);
      else countUp(element);
    });
  }

  document.addEventListener('home-part-change', function (event) {
    if (window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
    var detail = event.detail || {};
    if (detail.from) holdPart(detail.from);
    if (detail.to) playPart(detail.to);
  });

  // Le misure tutte insieme, le cifre e le figure, e le scritture dopo: la stessa ragione di guarda().
  // fermo: la pagina ridisegnata sul posto (scambia, 23/11). Quello che e' gia' sullo schermo l'atleta l'ha visto animarsi
  // all'apertura, e resta finito con i numeri nuovi; quello sotto, che non ha ancora visto, si anima quando ci arriva.
  /*
   * «Energia istantanea» (30/12): the dial climbs from the bottom of its red to its value, and passes each tick and each colour
   * at a moment that depends on that value. The style sheet cannot work it out and the CSP lets no style come from the
   * server, so the moments are written here: on a parabola that slows down, a share x of the way is reached at 1 - √(1 - x).
   */
  var DIAL_STARTS = -120, YELLOW_FROM = -60, GREEN_FROM = 0;
  function paintDials(root) {
    Array.prototype.forEach.call((root || document).querySelectorAll('[data-dial]'), function (card) {
      var way = parseFloat(card.getAttribute('data-dial')) - DIAL_STARTS;
      if (!(way > 0)) return;
      function when(angle) {
        return 'calc(var(--dial-for) * ' + (1 - Math.sqrt(1 - Math.min(1, (angle - DIAL_STARTS) / way))).toFixed(4) + ')';
      }
      card.style.setProperty('--dial-from', -way + 'deg');
      card.style.setProperty('--dial-red', when(YELLOW_FROM));
      card.style.setProperty('--dial-yellow', 'calc(' + when(GREEN_FROM) + ' - ' + when(YELLOW_FROM) + ')');
      Array.prototype.forEach.call(card.querySelectorAll('.is-lit[data-at]'), function (tick) {
        tick.style.setProperty('--dial-at', when(parseFloat(tick.getAttribute('data-at'))));
      });
    });
  }

  function animateFigures(root, fermo) {
    if (window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
      return;
    }
    paintDials(root);
    var cifre = Array.prototype.slice.call((root || document).querySelectorAll('[data-countup]'));
    var figure = Array.prototype.slice.call((root || document).querySelectorAll('[data-when-seen]'));
    var cifreAccanto = cifre.map(beside);
    var figureAccanto = figure.map(beside);
    var cifreAttese = cifre.map(function (element, i) { return cifreAccanto[i] || daAspettare(element); });
    var figureAttese = figure.map(function (element, i) { return figureAccanto[i] || (!!osservatoreFigure && daAspettare(element)); });
    // Ridisegnata sul posto, una cifra gia' sullo schermo resta quella scritta dal server: si tengono solo quelle che aspettano.
    if (fermo) {
      cifre = cifre.filter(function (element, i) { return cifreAttese[i]; });
      cifreAccanto = cifreAccanto.filter(function (accanto, i) { return cifreAttese[i]; });
      cifreAttese = cifreAttese.filter(Boolean);
    }
    cifre.forEach(function (element, i) {
      if (cifreAccanto[i]) holdCounter(element);
      else guarda(element, cifreAttese[i]);
    });
    var accanto = figure.filter(function (element, i) { return figureAccanto[i] && !giaVisto(element); });
    accanto.forEach(holdFigure);
    if (accanto.length) void accanto[0].offsetWidth;
    accanto.forEach(function (element) { element.classList.add('is-visible'); });
    figure.forEach(function (element, i) {
      // Gia' vista: resta com'e', cioe' finita (il foglio di stile anima solo con is-visible).
      if (giaVisto(element)) return;
      if (fermo && !figureAttese[i]) return;
      if (!figureAttese[i]) {
        element.classList.add('is-visible');
        ricordaVisto(element);
        return;
      }
      if (figureAccanto[i]) return;
      osservatoreFigure.observe(element);
    });
  }

  document.addEventListener('DOMContentLoaded', function () {
    animateFigures(document);
  });
  // A swapped-in card brings its own figures, and they have never been animated. The page redrawn in place (scambia,
  // fermo) brings the same figures with fresher numbers: the ones on screen stay finished, the ones below still wait to
  // be seen. Before 23/11 the condition ring started again from zero at every Health reading that arrived - Luca: «la
  // barra della condizione riparte 3/4 volte di fila».
  document.body.addEventListener('htmx:afterSwap', function (event) {
    animateFigures(event.target, !!(event.detail && event.detail.fermo));
  });
})();

/* --------------------------------------------------------------------------
 * The bottom bar stays on the bottom of the screen, not on the bottom of the page.
 *
 * Reported from production: "quando scrollo in basso la barra rimane bloccata a
 * metà schermo e quando scorro in alto torna a posto".
 *
 * A phone browser has two viewports. The layout viewport is the box the page was
 * laid out against and it does not change while you scroll; the visual viewport
 * is what you can actually see, and it grows the moment the address bar slides
 * away. position: fixed is defined against the first of them, so scrolling down
 * leaves the bar behind at the old bottom edge - part-way up the taller screen -
 * and scrolling back up brings the address bar back and hides the difference
 * again. Both halves of what Davide saw, from one cause.
 *
 * There is no CSS for this: no unit and no environment variable exposes the
 * distance between the two. window.visualViewport does, so it is measured here
 * and published as --viewport-bottom for the stylesheet to add to the offsets.
 *
 * Zero is the honest answer everywhere else. On a desktop browser the two
 * viewports are the same box and the measurement comes out zero on its own; with
 * scripting off the property is never set and the CSS falls back to 0px, which
 * is exactly the layout that has always shipped.
 * ------------------------------------------------------------------------ */
(function () {
  var viewport = window.visualViewport;
  if (!viewport) {
    return;
  }

  var published = -1;

  /*
    Quello che si scrive: se ha il fuoco uno di questi, il buco sotto e' la tastiera.

    Serve a distinguere le due cause, perche' vanno trattate al contrario. La barra
    dell'indirizzo che scorre via allarga la parte visibile e la barra in basso deve
    seguirla: e' il difetto per cui questo codice esiste. La tastiera restringe la
    parte visibile, e li' la barra NON deve seguirla - sollevata di quattrocento
    pixel finisce in mezzo allo schermo, sopra la tastiera e in mezzo al testo, che
    e' esattamente quello che si vede nella segnalazione.

    "Quando si apre la tastiera deve coprire il tab rapido, non spostarlo sopra la
    tastiera." Non bastava non sollevarla: iOS sposta DA SOLO gli elementi fissi
    insieme al viewport visivo quando la tastiera si apre, quindi con zero la barra
    saliva lo stesso - riportato una seconda volta, con la barra in mezzo allo schermo
    sopra la tastiera. Per rimetterla dov'era bisogna scendere di quanto il browser
    l'ha alzata, cioe' dello stesso scarto col segno meno.

    Sui browser che non la alzano lo scarto e' zero e non cambia niente; su quelli
    che ridimensionano il viewport di impaginazione - Android - lo scarto e' zero
    per costruzione. Dove invece la alzano, la barra torna attaccata al fondo del
    viewport di impaginazione, che e' quello che la tastiera copre.
  */
  var SCRIVIBILI = 'input:not([type=checkbox]):not([type=radio]):not([type=submit])'
      + ':not([type=button]):not([type=file]), textarea, select, [contenteditable=""]'
      + ', [contenteditable="true"]';

  function tastieraAperta() {
    var attivo = document.activeElement;
    return !!attivo && typeof attivo.matches === 'function' && attivo.matches(SCRIVIBILI);
  }

  /*
    How much of the layout viewport hangs below what the athlete can see.

    Both edges are taken in page coordinates so the scroll position cancels out:
    the visible bottom is the visual viewport's top plus its height, the laid-out
    bottom is the scroll offset plus the layout viewport's height. Clamped at
    zero because pinch-zoom and the elastic overscroll at the end of a page can
    both make the difference negative for a frame, and a negative offset would
    push the bar off the bottom of the screen.
  */
  function gap() {
    var seen = viewport.pageTop + viewport.height;
    var laidOut = window.scrollY + document.documentElement.clientHeight;
    return Math.max(0, Math.round(laidOut - seen));
  }

  /*
    Written through the CSSOM rather than into a style attribute in the markup:
    the Content-Security-Policy here allows neither inline styles nor inline
    script, and a property set from a loaded file is neither.

    Only on a change. This runs on every scroll frame, and setting a custom
    property to the value it already holds still invalidates style for the whole
    document - which on a desktop browser, where the answer is always zero, would
    be a full restyle per frame for no reason at all.
  */
  /*
    E UN TETTO SU QUANTO LA SI PUO' ALZARE. "La barra spesso si bugga e non rimane in basso, deve
    stare sempre in basso", con la fotografia della barra ferma a meta' schermo su una pagina senza
    tastiera aperta.

    Lo scarto che questo codice esiste per compensare e' la barra dell'indirizzo di un telefono:
    sessanta, novanta pixel, mai centoventi. Uno scarto di quattrocento e' una misura che parla
    d'altro - la tastiera che si sta chiudendo mentre il fuoco e' gia' andato via, un pizzico di
    zoom, o un frame preso in mezzo a un rimbalzo elastico - e nessuna di quelle e' una ragione per
    sollevare la barra di mezzo schermo. Sopra il tetto si pubblica zero, cioe' la barra resta
    attaccata al fondo del viewport di impaginazione: nel peggiore dei casi qualcosa la copre, che
    e' l'inconveniente da cui questa funzione partiva - non un comando in mezzo al testo.

    Il tetto NON vale sul ramo negativo: quello e' la tastiera, misurata con il fuoco dentro a un
    campo, e li' i quattrocento pixel sono giusti e servono tutti.
  */
  var SCARTO_MASSIMO = 120;

  /*
    IL RIMBALZO ELASTICO, e' la causa che restava (Luca, 29/09, con la fotografia: «la barra continua a sganciarsi dal
    fondo, capisci perche'»). In fondo alla pagina il telefono lascia trascinare oltre l'ultimo pixel e la sposta tutta,
    e con lei quello che e' fisso: la barra sale della stessa quantita' e poi ricade. Il conto dalla fotografia:
    l'ultima riga del pie' di pagina stava a 32 punti dal bordo, quando il suo rientro ne lascia 138 - la pagina era
    salita di circa 106 - e la barra stava a 269 punti dal fondo invece di 52: quei 106, e altri 110 che questo
    codice aggiungeva da solo, perche' il rimbalzo non cambia la differenza fra i due viewport e lo scarto della barra
    dell'indirizzo restava scritto. Il commento sulla `overscroll-behavior` tolta diceva gia' la strada: compensare il
    rimbalzo dentro a --viewport-bottom, e non spegnere il gesto del telefono (che porta anche il ricarica-tirando).

    Si compensa con il segno contrario: in fondo, `scrollY` supera il massimo di quanto la pagina e' salita e la barra
    scende di altrettanto (valore negativo); in cima NON si compensa: `scrollY` e' negativo ma il telefono lascia la barra dov'e' (Davide, 29/09, con la
    fotografia: tirando la home verso il basso la barra saliva di 400 punti, cioe' proprio della compensazione). Fuori dal
    rimbalzo e' zero.
  */
  function rimbalzo() {
    var y = window.scrollY;
    var massimo = document.documentElement.scrollHeight - document.documentElement.clientHeight;
    if (y < 0) {
      return 0;
    }
    return y > massimo ? Math.round(massimo - y) : 0;
  }

  function place() {
    var scarto = gap();
    // Col segno meno mentre si scrive: vedi sopra, il browser l'ha gia' alzata di tanto.
    var below = tastieraAperta() ? -scarto
        : (window.scrollY < 0 ? 0 : (scarto > SCARTO_MASSIMO ? 0 : scarto) + rimbalzo());
    if (below !== published) {
      published = below;
      document.documentElement.style.setProperty('--viewport-bottom', below + 'px');
    }
  }

  /*
    E una rimisurata quando tutto si e' fermato.

    Il valore resta quello dell'ultima volta che qualcuno l'ha calcolato, e su iOS l'ultimo evento
    di una sequenza ogni tanto non arriva: la barra dell'indirizzo finisce di scorrere, il viewport
    cambia un'ultima volta e nessun "scroll" lo racconta. Quel che resta scritto e' un numero di
    mezzo secondo fa, e la barra ci resta appesa finche' non si scorre di nuovo - cioe' "spesso si
    bugga e non rimane in basso".

    Un solo timer, riarmato: trecento millisecondi dopo l'ultimo movimento si rimisura, e se la
    misura e' la stessa non si riscrive niente.
  */
  var quiete = null;

  function rimisuraQuandoSiFerma() {
    place();
    if (quiete) {
      window.clearTimeout(quiete);
    }
    quiete = window.setTimeout(place, 300);
  }

  /*
    Three signals, because the gap changes for three different reasons: the
    address bar slides away as you scroll, the keyboard opens and shrinks the
    visible area, and the phone is turned. The visual viewport reports the first
    two itself; window resize catches the rotation.
  */
  viewport.addEventListener('scroll', rimisuraQuandoSiFerma);
  viewport.addEventListener('resize', rimisuraQuandoSiFerma);
  window.addEventListener('scroll', rimisuraQuandoSiFerma);
  window.addEventListener('resize', rimisuraQuandoSiFerma);
  // E al ritorno dalla cache di navigazione: una pagina ripresa da "indietro" non riscorre da sola,
  // quindi senza questo si ripresenta con lo scarto di quando la si era lasciata.
  window.addEventListener('pageshow', place);
  /*
    E il fuoco, che e' la quarta ragione: fra il momento in cui si tocca una casella e
    quello in cui la tastiera finisce di salire passa mezzo secondo di animazione, e in
    quel mezzo secondo il viewport si restringe a piu' riprese. Rimisurare anche
    all'ingresso e all'uscita dal campo evita che la barra faccia il salto e torni.
  */
  document.addEventListener('focusin', place);
  document.addEventListener('focusout', place);
  document.addEventListener('DOMContentLoaded', place);
  place();
})();

/*
  ---------- dimagrire o prendere peso, non tutti e due ----------

  Le caselle della pagina obiettivi e dell'ingresso (dal 28/11: la riga dell'ingresso non aveva l'id, e lì le
  quattro tessere si accendevano tutte insieme - Davide, «prendere perdere o peso uguale escludono automaticamente le
  altre due») sono l'una il contrario dell'altra e portano un numero solo
  - il peso target - che non puo' essere insieme una soglia da non superare e una da raggiungere.

  Questo e' il modo comodo di impedirlo: si spunta l'una e l'altra si toglie da sola, senza inviare
  niente e senza un messaggio da leggere. Il modo vero e' sul server, che le rifiuta comunque: uno
  script si puo' non avere, e senza il controllo la di la' basterebbe una pagina vecchia in una
  scheda aperta da ieri per salvarle entrambe.

  La ricomposizione corporea non entra qui: e' come cambia il corpo, meno grasso e piu' muscolo, quindi
  sta bene con una qualsiasi delle tre o da sola.

  Delegato sul documento invece che legato alle due caselle: costa un ascoltatore invece di due, e
  soprattutto non ha bisogno che le caselle esistano quando lo script parte - su ogni altra pagina
  dell'applicazione semplicemente non trova mai nulla.
*/
(function () {
  'use strict';

  // Un gruppo e non piu' una coppia: da quando c'e' il mantenimento le direzioni sono tre, e la
  // quarta - se mai arrivera' - e' un id in piu' in questo elenco e nient'altro.
  var DIREZIONI = ['goal-weight_loss', 'goal-weight_gain', 'goal-weight_maintenance'];

  document.addEventListener('change', function (event) {
    var casella = event.target;
    if (!casella || casella.type !== 'checkbox' || !casella.checked) {
      return;
    }
    var riga = casella.closest('.goal');
    if (!riga || DIREZIONI.indexOf(riga.id) < 0) {
      return;
    }
    DIREZIONI.forEach(function (id) {
      if (id === riga.id) {
        return;
      }
      var altra = document.getElementById(id);
      var spunta = altra && altra.querySelector('input[type="checkbox"]');
      if (spunta && spunta.checked) {
        spunta.checked = false;
        // Il contatore dell'area dell'ingresso («1 scelto») ascolta il change: tolta in silenzio, contava ancora due.
        spunta.dispatchEvent(new Event('change', { bubbles: true }));
      }
    });
  });
})();

/*
  Il primo consenso, dall'interruttore di «I tuoi consensi» (25/10, Luca: «Se uno lo sta attivando per la prima volta, gli
  mostri il pop-up. Se uno lo sta disattivando, basta, non mostri nulla»). L'interruttore di una lettura mai concessa e'
  un collegamento alla pagina con il suo pop-up aperto (senza script); qui il tocco apre invece quel pop-up, che chiede solo
  la sua lettura. Il si' manda il modulo (il server concede e accende, e torna alla pagina); «Annulla» chiude e
  l'interruttore resta spento. Gli interruttori gia' concessi non passano di qui: spegnere e accendere non chiede niente.
*/
(function () {
  'use strict';

  document.addEventListener('click', function (event) {
    var annulla = event.target.closest && event.target.closest('[data-consent-first-cancel]');
    if (annulla) {
      var aperto = annulla.closest('dialog');
      if (aperto) {
        event.preventDefault();
        aperto.close();
      }
      return;
    }
    var interruttore = event.target.closest && event.target.closest('a[data-consent-first]');
    if (!interruttore) return;
    var dialogo = document.getElementById(interruttore.getAttribute('data-consent-dialog'));
    if (!dialogo || typeof dialogo.showModal !== 'function') return;
    event.preventDefault();
    if (dialogo.open) dialogo.close();
    dialogo.showModal();
  });
})();

/*
  I − e + del peso target di «Obiettivi» (24/10, mock A: «più mobile friendly»). Per una sera li hanno avuti anche le
  sedute e i km di «Cosa alleni?»; dal 25/10 sono campi soli («Togli più e meno anche nelle sedute»).

  Quanto per tocco lo dice il bottone (data-goal-step: mezzo chilo), e a quanto si arrotonda la fila (data-step-round). Il campo resta quello di prima: si
  puo' sempre scrivere il numero, e il server lo legge con la sua forma. Un campo vuoto parte da data-step-from, il
  peso di adesso, scritto dal server come si legge. Senza un peso la fila non lo dice, e allora i bottoni non fanno
  niente: inventare un peso sarebbe un obiettivo che l'atleta non ha dato. Non scende sotto zero. Il numero si
  riscrive con il separatore della pagina - la virgola in italiano - e l'evento «input» accende la barra «Salva» come
  se l'avesse scritto.
*/
(function () {
  'use strict';

  document.addEventListener('click', function (event) {
    var bottone = event.target.closest && event.target.closest('[data-goal-step]');
    if (!bottone) return;
    var fila = bottone.closest('.goal-stepper');
    var campo = fila && fila.querySelector('input');
    if (!campo) return;
    var scritto = (campo.value || fila.getAttribute('data-step-from') || '').replace(',', '.');
    var valore = parseFloat(scritto);
    if (isNaN(valore)) return;
    var passo = parseFloat(fila.getAttribute('data-step-round')) || 1;
    valore = Math.max(0, Math.round((valore + parseFloat(bottone.getAttribute('data-goal-step'))) / passo) * passo);
    var virgola = (document.documentElement.lang || '').indexOf('it') === 0;
    var testo = valore % 1 === 0 ? String(valore) : valore.toFixed(1);
    campo.value = virgola ? testo.replace('.', ',') : testo;
    campo.dispatchEvent(new Event('input', { bubbles: true }));
  });
})();

/*
  La casella della chat cresce fino a due righe, e poi basta.

  Chiesto cosi': "il box si estende massimo a due righe se si va a capo per qualsiasi motivo". Una
  textarea non lo fa da sola - o e' alta quanto le righe che le dici, per sempre, o cresce senza
  fine - e in CSS oggi lo saprebbe fare field-sizing: content, che su Safari non c'e' ancora. Sul
  telefono di chi l'ha chiesto, quindi, non ci sarebbe.

  Sei righe di script: azzera l'altezza, la rimette a quella del contenuto, e il tetto lo mette il
  foglio di stile con max-height - due righe abbondanti. Oltre, la casella scorre invece di
  crescere, che e' cio' che si vuole: sopra c'e' una conversazione da leggere.

  Delegato sul documento e legato anche a htmx:afterSwap, perche' dopo un messaggio la chat si
  ridisegna e la casella e' un'altra: un ascoltatore attaccato a quella di prima morirebbe al primo
  invio.
*/
(function () {
  'use strict';

  function adatta(casella) {
    // Non disegnata (il foglio del check-up chiuso): scrollHeight sarebbe zero, e la casella una fessura.
    if (!casella || !casella.getClientRects().length) {
      return;
    }
    casella.style.height = 'auto';
    // Solo se dentro c'e' qualcosa. Su una textarea vuota scrollHeight misura il SEGNAPOSTO, che
    // andando a capo la faceva nascere alta due righe da vuota - 57 pixel invece di 35, misurati.
    // Con height:auto e rows="1" la casella vuota e' una riga esatta, che e' quello che deve essere.
    if (casella.value) {
      casella.style.height = casella.scrollHeight + 'px';
    }
  }

  // E dal 03/11 la casella di «Come stai oggi?» in cima al check-up, che cresce fino a sei righe (checkin.css): la
  // stessa misura, una regola sola. checkin.js la richiama quando il foglio si apre e quando la casella si svuota.
  document.addEventListener('input', function (event) {
    var casella = event.target;
    if (casella && (casella.id === 'chat-input' || (casella.matches && casella.matches('.checkin-say-form textarea')))) {
      adatta(casella);
    }
  });
  window.myonoAdattaCasella = adatta;

  // Alla prima apertura e dopo ogni scambio: la domanda che arriva dalla home e' gia' scritta
  // dentro, e deve stare su due righe subito se ci vuole.
  function all_avvio() {
    adatta(document.getElementById('chat-input'));
  }
  document.addEventListener('DOMContentLoaded', all_avvio);
  document.body.addEventListener('htmx:afterSwap', all_avvio);
})();

/*
  «Registra un allenamento»: la disciplina con le tessere, i campi della sola disciplina scelta, e per la palestra la scheda
  fatta (08/12, il mock approvato). Il calendario si vede solo con «Altro giorno».

  Le tessere sono radio (name="sport"). Scelta una, le altre si nascondono e «Cambia disciplina» le rimette; finché non c'è
  una scelta il resto del foglio (data-manual-rest, con «Salva») non si vede. Con la palestra le schede arrivano dal server
  (data-manual-cards-url) la prima volta che servono, e il resto si vede solo con un elenco da cui scegliere: senza schede
  c'è «Carica la scheda che hai fatto», e le due strade (data-manual-load-options) prendono il posto dell'elenco.

  Ogni gruppo di campi porta data-manual-for con le discipline a cui appartiene. Senza JavaScript restano visibili tutti e il
  modulo funziona lo stesso, perché il server ignora i campi che non appartengono alla disciplina inviata. I campi nascosti
  vengono anche spenti: un campo nascosto e acceso parte lo stesso, e un vincolo su un campo che non si vede è un modulo che
  si rifiuta di partire senza dire perché. Nomi nuovi in inglese (src/main/resources/static/CLAUDE.md).
*/
(function () {
  'use strict';
  // Una pagina alla volta (vedi myonoPagina in cima): si rifa' sul contenuto che arriva senza ricaricare.
  function inizia(radice, pagina) {
    var blocchi = document.querySelectorAll('[data-manual-entry]');
    if (!blocchi.length) return;

    blocchi.forEach(function (blocco) {
      var form = blocco.querySelector('form');
      var tiles = Array.prototype.slice.call(blocco.querySelectorAll('[data-manual-tiles] input[name="sport"]'));
      var gruppi = Array.prototype.slice.call(blocco.querySelectorAll('[data-manual-for]'));
      if (!tiles.length || !gruppi.length) return;
      var change = blocco.querySelector('[data-manual-change]');
      var rests = Array.prototype.slice.call(blocco.querySelectorAll('[data-manual-rest]'));
      var cards = blocco.querySelector('[data-manual-cards]');

      function chosen() {
        var on = tiles.filter(function (tile) { return tile.checked; })[0];
        return on ? on.value : '';
      }

      function loadOptionsOpen() {
        var options = cards && cards.querySelector('[data-manual-load-options]');
        return !!options && !options.hidden;
      }

      function update() {
        if (form && window.myonoStepChanging) window.myonoStepChanging(form);
        var sport = chosen();
        tiles.forEach(function (tile) {
          var cell = tile.closest('.plan-tile-cell');
          if (cell) cell.hidden = sport !== '' && !tile.checked;
        });
        if (change) change.hidden = sport === '';
        gruppi.forEach(function (gruppo) {
          var suoi = (gruppo.getAttribute('data-manual-for') || '').split(/\s+/);
          var serve = suoi.indexOf(sport) >= 0;
          gruppo.hidden = !serve;
          gruppo.querySelectorAll('input').forEach(function (campo) {
            // Le pastiglie del filtro delle schede non sono del modulo (form=), e restano accese.
            if (campo.getAttribute('form')) return;
            campo.disabled = !serve;
          });
        });
        var gymWithoutAList = sport === 'STRENGTH'
            && (!cards || !cards.querySelector('[data-manual-card-list]') || loadOptionsOpen());
        rests.forEach(function (rest) { rest.hidden = sport === '' || gymWithoutAList; });
        if (sport === 'STRENGTH') loadCards();
      }

      // Le schede una volta per foglio: la seconda scelta della palestra trova quelle di prima, con la spunta di prima.
      function loadCards() {
        if (!cards || cards.getAttribute('data-manual-cards-loaded') || !window.htmx) return;
        cards.setAttribute('data-manual-cards-loaded', '1');
        window.htmx.ajax('GET', cards.getAttribute('data-manual-cards-url'), { target: cards, swap: 'innerHTML' });
      }

      if (cards) {
        cards.addEventListener('htmx:afterSwap', function (event) {
          if (event.target === cards) update();
        });
        // Una richiesta andata male non resta «caricata»: la palestra scelta di nuovo riprova.
        ['htmx:responseError', 'htmx:sendError'].forEach(function (name) {
          cards.addEventListener(name, function () { cards.removeAttribute('data-manual-cards-loaded'); });
        });
        cards.addEventListener('click', function (event) {
          var load = event.target.closest('[data-manual-load]');
          if (!load) return;
          var options = cards.querySelector('[data-manual-load-options]');
          if (!options) return;
          if (form && window.myonoStepChanging) window.myonoStepChanging(form);
          cards.querySelectorAll('[data-manual-card-list], [data-manual-no-card]').forEach(function (part) {
            part.hidden = true;
          });
          options.hidden = false;
          update();
        });
      }

      if (change) {
        // «Cambia disciplina»: tutte le tessere di nuovo, e nessuna scelta; l'elenco delle schede torna com'era.
        change.addEventListener('click', function () {
          tiles.forEach(function (tile) { tile.checked = false; });
          if (cards) {
            cards.querySelectorAll('[data-manual-card-list], [data-manual-no-card]').forEach(function (part) {
              part.hidden = false;
            });
            var options = cards.querySelector('[data-manual-load-options]');
            if (options) options.hidden = true;
          }
          update();
        });
      }

      tiles.forEach(function (tile) { tile.addEventListener('change', update); });
      update();

      // «Quando» (14/11): il calendario si vede solo con «Altro giorno», e altrimenti si spegne - un type="date"
      // scritto a meta' e nascosto fermerebbe «Salva» senza una parola (src/main/resources/templates/CLAUDE.md).
      // Senza script resta visibile, e il server lo legge solo con quella scelta.
      var giorno = blocco.querySelector('[data-manual-day]');
      var quando = Array.prototype.slice.call(blocco.querySelectorAll('[data-manual-when]'));
      if (giorno && quando.length) {
        var aggiornaGiorno = function () {
          var altro = quando.some(function (scelta) { return scelta.checked && scelta.value === 'OTHER'; });
          giorno.hidden = !altro;
          giorno.querySelectorAll('input').forEach(function (campo) { campo.disabled = !altro; });
        };
        quando.forEach(function (scelta) { scelta.addEventListener('change', aggiornaGiorno); });
        aggiornaGiorno();
      }
    });
  }
  inizia(document, window.myonoPagina);
  window.myonoPagina.quando(inizia);
})();

/*
  I campi della disciplina: il foglio «Nuova seduta» e il foglio «Allenamento» delle caselle di una seduta.

  Luca, 05/10: «Ogni disciplina deve chiedere le informazioni corrette (corsa camminata trail trekking e nuoto distanza,
  palestra la scheda da fare, Hyrox numero di stazioni ecc)». Ogni gruppo di campi porta data-asked-by con le discipline
  che lo chiedono, scritte dal server (SportType.askedBy); qui si mostra e si accende solo quello della disciplina scelta
  nel suo modulo - le tessere della disciplina (fragments/sport-tiles, dall'08/12 in tutti e due i fogli), radio con il
  nome «sport».

  Come l'inserimento manuale qui sopra: senza script si vedono tutti, e il server butta quello che la disciplina non chiede;
  un campo nascosto si spegne, perche' un campo nascosto e acceso parte lo stesso. Un ascolto solo, sul documento: le pieghe
  dell'agenda arrivano anche con uno scambio.
*/
(function () {
  'use strict';
  function scelta(modulo) {
    var spuntata = modulo.querySelector('input[name="sport"]:checked');
    return spuntata ? spuntata.value : null;
  }
  function aggiorna(modulo) {
    var sport = scelta(modulo);
    if (!sport) return;
    modulo.querySelectorAll('[data-asked-by]').forEach(function (gruppo) {
      var serve = (gruppo.getAttribute('data-asked-by') || '').split(/\s+/).indexOf(sport) >= 0;
      gruppo.hidden = !serve;
      gruppo.querySelectorAll('input, select, textarea').forEach(function (campo) { campo.disabled = !serve; });
    });
    // Le schede della disciplina scelta, e nessun'altra (V149, 09/10): una corsa si lega a una scheda di corsa. Le voci
    // delle altre discipline si TOLGONO dalla tendina, non si nascondono: Safari su iPhone ignora `hidden` su un <option>
    // e le mostra nella sua lista (01/11, Luca: «per la palestra non esiste che vedo le schede anche delle ripetute»).
    // Le voci tolte restano da parte sulla tendina, e tornano se la disciplina cambia. Una scheda scelta di un altro
    // sport torna a «Nessuna»; il server lo rifiuta comunque (planned.error.planSport).
    modulo.querySelectorAll('select[name="planId"]').forEach(function (tendina) {
      if (!tendina.myonoSchede) {
        tendina.myonoSchede = Array.prototype.slice.call(tendina.querySelectorAll('option[data-sport]'));
      }
      var scelta = tendina.value;
      tendina.myonoSchede.forEach(function (voce) {
        if (voce.parentNode) voce.parentNode.removeChild(voce);
      });
      var resta = false;
      tendina.myonoSchede.forEach(function (voce) {
        if (voce.getAttribute('data-sport') !== sport) return;
        tendina.appendChild(voce);
        if (voce.value === scelta) resta = true;
      });
      tendina.value = resta ? scelta : '';
    });
  }
  function inizia() {
    document.querySelectorAll('form').forEach(function (modulo) {
      if (modulo.querySelector('[data-asked-by]')) aggiorna(modulo);
    });
  }
  document.addEventListener('change', function (evento) {
    var campo = evento.target;
    if (campo && campo.name === 'sport' && campo.form && campo.form.querySelector('[data-asked-by]')) {
      aggiorna(campo.form);
    }
  });
  inizia();
  window.myonoPagina.quando(inizia);
  document.body.addEventListener('htmx:afterSwap', inizia);
})();

/*
  Il contatore dell'allenamento in corso.

  Il server stampa l'ora di inizio in millisecondi epoch e la durata gia' calcolata; questo aggiorna
  la seconda ogni secondo. Senza JavaScript resta la cifra del server, che su una scheda finita e'
  gia' quella definitiva e su una in corso e' quella al momento del caricamento - una pagina che dice
  "0:12:30" e non si muove e' meno utile ma non e' sbagliata.

  Un solo intervallo per tutta la pagina, e cerca l'elemento a ogni giro invece di tenerselo: il
  tracker si fa sostituire intero da HTMX (correggere l'ora di inizio lo rifa' da capo), e un
  riferimento salvato punterebbe a un nodo che non e' piu' nel documento. Cosi' non serve rilegare
  niente dopo uno scambio.

  Conta solo finche' data-session-running e' presente. Su un allenamento terminato la cifra e' la
  durata registrata e non deve muoversi: un numero che sale a scheda chiusa direbbe da quanto e'
  aperta la pagina, che non e' un dato di allenamento.
*/
(function () {
  'use strict';

  function durata(secondi) {
    var s = Math.max(0, Math.floor(secondi));
    var due = function (n) { return n < 10 ? '0' + n : '' + n; };
    return Math.floor(s / 3600) + ':' + due(Math.floor((s % 3600) / 60)) + ':' + due(s % 60);
  }

  // Tutti i contatori in pagina, non uno: ce n'e' uno in cima al tracker e uno nel promemoria della
  // home, e sono la stessa cifra vista da due schermate diverse. E, sulla home, la carta della
  // registrazione dal vivo non salvata (fragments/live-draft.html, 15/11): run.js le mette
  // data-session-running e data-session-started finche' e' in corso e glieli toglie quando si ferma,
  // e la sua cifra ferma la scrive lui, nella forma di durata (counterLabel: le confronta una prova).
  function aggiorna() {
    document.querySelectorAll('.session-counter[data-session-running]').forEach(function (scatola) {
      var quadrante = scatola.querySelector('[data-session-clock]');
      var inizio = parseInt(scatola.getAttribute('data-session-started'), 10);
      if (!quadrante || isNaN(inizio)) return;
      quadrante.textContent = durata((Date.now() - inizio) / 1000);
    });
  }

  // Nessun contatore in pagina, nessun intervallo: questo script sta in fondo a un file che ogni
  // schermata carica, e un timer al secondo su tutte le altre sarebbe lavoro per niente.
  // Una pagina alla volta (vedi myonoPagina in cima): l'intervallo se ne va con la pagina che lo aveva.
  function inizia(radice, pagina) {
    if (!document.querySelector('.session-counter')) return;
    aggiorna();
    pagina.ogni(aggiorna, 1000);
  }
  inizia(document, window.myonoPagina);
  window.myonoPagina.quando(inizia);
})();

/*
  ---------- il carosello delle settimane ----------

  "La settimana deve scorrere dinamicamente in base al tocco dell'utente."

  QUESTO SCRIPT NON GESTISCE IL GESTO, e' il punto. Trascinare, l'inerzia, il rimbalzo a fine corsa e
  l'aggancio al pannello li fa il browser, perche' la pista e' un contenitore che scorre in
  orizzontale con scroll-snap (vedi .week-track nel foglio di stile). Scritto a mano - toccare
  l'inizio, misurare, spostare - sarebbe un'imitazione peggiore di una cosa che ogni telefono fa gia'
  bene, e sarebbe l'unica parte della pagina che smette di funzionare se questo file non arriva.

  Qui restano due cose sole, ed entrambe sono migliorie:

  1. CENTRARE LA SETTIMANA GIUSTA all'apertura. Le tre settimane arrivano in ordine - scorsa, questa,
     prossima - quindi un contenitore che scorre parte dalla prima, cioe' da quella scorsa. Senza
     script si arriva li' e si scorre col dito: sbagliato ma non rotto. Con lo script si arriva dove
     si deve.

  2. FAR SCORRERE LE FRECCE invece di ricaricare. Le frecce sono collegamenti veri a /dashboard?week=N
     e senza script funzionano cosi' - una pagina nuova, centrata dove si e' chiesto. Con lo script
     la pista scorre e basta, che e' la stessa cosa senza aspettare la rete.

  Al bordo della finestra la freccia resta un collegamento: oltre le tre settimane che sono in
  pagina non c'e' niente da far scorrere, e il ricaricamento porta le tre successive.
*/
(function () {
  'use strict';

  /*
    IL PANNELLO DI OGGI, con una seconda strada per trovarlo.

    Era solo '.week-panel-here', che e' una classe messa dal foglio quando weeksFrom(today) combacia
    con la settimana al centro. Basta che quel confronto non torni - un modello senza "today", un
    parametro che arriva in una forma inattesa - perche' la classe non ci sia su NESSUN pannello: e
    allora questa funzione usciva in silenzio e la pista restava dov'era nata, cioe' sul primo
    pannello, che e' la SETTIMANA SCORSA.

    Il guasto non si vede come un guasto. Riferito cosi': "oggi ho corso, perche' l'icona e'
    cancellata?" - con la scarpa barrata della domenica sotto l'etichetta SETTIMANA SCORSA. Era la
    domenica di sette giorni prima, in cui quella corsa davvero non era stata fatta: tutto giusto,
    tranne quale settimana si stava guardando.

    Quindi due strade per la stessa cosa: la classe, e in mancanza di quella l'attributo
    data-week-offset="0", che il foglio scrive su ogni pannello dal numero e non da un confronto.
  */
  function pannelloDiOggi(pista) {
    return pista.querySelector('.week-panel-here')
        || pista.querySelector('.week-panel[data-week-offset="0"]');
  }

  function centra(pista, immediato) {
    var qui = pannelloDiOggi(pista);
    if (!qui || !pista.clientWidth) return;
    // Senza smooth alla prima passata: la pagina appena aperta deve gia' essere al posto giusto, e
    // un'animazione all'apertura si legge come uno scatto, non come un movimento.
    var prima = pista.style.scrollBehavior;
    if (immediato) pista.style.scrollBehavior = 'auto';
    pista.scrollLeft = qui.offsetLeft - (pista.clientWidth - qui.clientWidth) / 2;
    if (immediato) pista.style.scrollBehavior = prima;
  }

  function prepara(pista) {
    if (pista.dataset.weekReady) return;
    // Non "pronta" finche' non ha una larghezza: a larghezza zero il conto del centro da' zero, cioe'
    // il primo pannello, e marcarla pronta impedirebbe al giro successivo di rimediare.
    if (!pista.clientWidth) {
      centra(pista, true);
      return;
    }
    pista.dataset.weekReady = '1';
    centra(pista, true);

    var carosello = pista.closest('.week-carousel');
    if (!carosello) return;

    carosello.querySelectorAll('[data-week-step]').forEach(function (freccia) {
      freccia.addEventListener('click', function (evento) {
        var passo = parseInt(freccia.getAttribute('data-week-step'), 10);
        var qui = pannelloDiOggi(pista);
        if (!qui) return;
        // Dov'e' adesso, non dov'era all'apertura: dopo una scorsa col dito la freccia deve
        // muoversi di uno da li', se no riporta l'atleta dove non e' piu'.
        var pannelli = Array.prototype.slice.call(pista.querySelectorAll('.week-panel'));
        var centro = pista.scrollLeft + pista.clientWidth / 2;
        var attuale = 0;
        pannelli.forEach(function (pannello, i) {
          if (pannello.offsetLeft <= centro
              && centro < pannello.offsetLeft + pannello.clientWidth) attuale = i;
        });
        var voluto = attuale + passo;
        // Fuori dai pannelli che sono in pagina: il collegamento fa il suo lavoro e ne porta altri.
        if (voluto < 0 || voluto >= pannelli.length) return;
        evento.preventDefault();
        pista.scrollTo({
          left: pannelli[voluto].offsetLeft
              - (pista.clientWidth - pannelli[voluto].clientWidth) / 2,
          behavior: 'smooth'
        });
      });
    });
  }

  function tutte() {
    document.querySelectorAll('[data-week-track]').forEach(prepara);
  }

  /* Le riporta al centro anche se erano gia' preparate: serve dopo il ripristino del browser. */
  function ricentra() {
    document.querySelectorAll('[data-week-track]').forEach(function (pista) {
      prepara(pista);
      centra(pista, true);
    });
  }

  /*
    E QUANDO UNA PIEGA SI APRE.

    Una pista dentro a un <details> chiuso misura zero, e `prepara` esce senza fare niente: la
    settimana resta dov'e' nata, cioe' sul PRIMO pannello - la settimana scorsa. E' il difetto
    riportato come "ricarica la pagina sulla settimana scorsa", e si presenta a chiunque abbia
    chiuso la carta una volta, perche' `data-remember` se lo ricorda al caricamento dopo.

    `toggle` NON RISALE - e' scritto in CLAUDE.md fra le trappole - quindi va ascoltato in cattura
    sul documento, o non arriva mai.
  */
  document.addEventListener('toggle', function (event) {
    var aperta = event.target;
    if (aperta && aperta.open && aperta.querySelector
            && aperta.querySelector('[data-week-track]')) {
      aperta.querySelectorAll('[data-week-track]').forEach(function (pista) {
        prepara(pista);
        centra(pista, true);
      });
    }
  }, true);

  document.addEventListener('DOMContentLoaded', tutte);
  /*
    E ANCHE A PAGINA CARICATA, e al ritorno indietro.

    Due momenti in cui una posizione decisa prima viene sovrascritta dopo, senza che nessuno sbagli
    nulla. A DOMContentLoaded i caratteri web possono non essere ancora arrivati e la pagina si
    riassesta subito dopo; e al ritorno indietro il browser RIPRISTINA da solo la posizione dei
    contenitori che scorrono, che e' una cortesia per le liste lunghe e qui rimette l'atleta sulla
    settimana da cui era partito invece che su oggi.

    Rimettere al centro e' senza costo quando e' gia' al centro - scrollLeft sullo stesso valore non
    fa niente - quindi non c'e' ragione di provare a indovinare quale dei due casi sia.
  */
  window.addEventListener('load', ricentra);
  window.addEventListener('pageshow', ricentra);
  // La carta si fa sostituire da HTMX quando si risponde al box dei salti, e una pista nuova arriva
  // di nuovo scorrevole ma non centrata.
  document.body.addEventListener('htmx:afterSwap', tutte);
  tutte();
})();

/*
  ---------- la disciplina di una data segnata ----------

  Il menu della disciplina serve a tre tipi su cinque - gara, test, rientro - e agli altri due no:
  un intervento chirurgico non e' di una disciplina, e "altro" per definizione non si sa. Chiesto
  cosi': "aggiungi un menu SOLO per gara test e rientro".

  IL CAMPO C'E' SEMPRE NEL MARKUP, questo script lo nasconde e basta. Senza JavaScript resta
  visibile e il modulo funziona lo stesso: il server ignora la disciplina sui tipi che non la
  prevedono, quindi una scelta che non ha senso non puo' salvarsi comunque. E' la stessa regola dei
  campi del modulo obiettivi - un campo che esiste solo con lo script e' un campo che non esiste per
  chi lo script non ce l'ha.

  I tre nomi sono ripetuti qui e in EventKind.hasDiscipline(). Non c'e' modo di non ripeterli senza
  mandare la regola a schermo da un'altra parte; quello che si puo' fare, ed e' fatto, e' che la
  copia sbagliata non combini danni: questa nasconde un campo, quella decide cosa si salva.

  L'ORA E LA DURATA seguono la stessa regola con i tipi di EventKind.canHaveAResult() - gara e test:
  per anni il commento del modulo lo ha promesso e nessuno le nascondeva (scan, giro 3, S-179).
  AnEventWithoutAResultHasNoTimeTest tiene i due elenchi uguali all'enum.

  IL TIPO SI LEGGE IN DUE FORME: le pastiglie del foglio «Fissa una gara o un evento» (radio, dal
  25/09) e il menu della correzione. Letto dal primo [data-event-kind] com'era, con le pastiglie
  sarebbe stato sempre il primo radio - la gara - qualunque tipo fosse acceso. L'ascolto e' sul
  modulo, cosi' vale per tutte e cinque le pastiglie.
*/
(function () {
  'use strict';

  var CON_DISCIPLINA = ['RACE', 'TEST', 'RETURN'];
  var WITH_A_COURSE = ['RACE', 'TEST'];

  function tipoDi(modulo) {
    var scelto = modulo.querySelector('input[data-event-kind]:checked');
    if (scelto) return scelto.value;
    var menu = modulo.querySelector('select[data-event-kind]');
    return menu ? menu.value : null;
  }

  function aggiorna(modulo) {
    var tipo = tipoDi(modulo);
    if (tipo === null) return;
    var campo = modulo.querySelector('[data-event-sport]');
    if (campo) campo.hidden = CON_DISCIPLINA.indexOf(tipo) < 0;
    // Una gara dice il suo sport (M6, 01/11): obbligatorio solo per la gara, e lo scrive lo script perche' il tipo si
    // cambia nel foglio. Senza script lo chiede il server, con la frase. Dall'08/12 sono tessere (fragments/sport-tiles):
    // per la gara «Nessuna in particolare» se ne va e si spegne - spuntata, una scelta ci sarebbe sempre - e le altre
    // chiedono una scelta, con la frase del contenitore.
    var race = tipo === 'RACE';
    if (campo) {
      campo.querySelectorAll('input[name="sport"]').forEach(function (tile) {
        if (tile.value === '') {
          var cell = tile.closest('.plan-tile-cell');
          if (cell) cell.hidden = race;
          tile.disabled = race;
          if (race) tile.checked = false;
          return;
        }
        tile.required = race;
        if (campo.dataset.missingMessage) tile.dataset.missingMessage = campo.dataset.missingMessage;
      });
    }
    var course = modulo.querySelector('[data-event-course]');
    if (course) course.hidden = WITH_A_COURSE.indexOf(tipo) < 0;
  }

  function prepara() {
    document.querySelectorAll('[data-event-form]').forEach(function (modulo) {
      if (modulo.dataset.eventReady) return;
      modulo.dataset.eventReady = '1';
      modulo.addEventListener('change', function (event) {
        if (event.target.matches && event.target.matches('[data-event-kind]')) aggiorna(modulo);
      });
      aggiorna(modulo);
      // «Altri dettagli» nasce aperto per chi non ha lo script, e qui si chiude anche nel foglio che corregge una data
      // (25/10, Luca: «Altri dettagli della gara default deve essere chiuso»): lo chiudeva solo il foglio a passi. Se
      // un campo dentro e' sbagliato, la validazione di casa riapre la piega («Form validation shown in the page», piu' su). Dopo un rifiuto
      // del server resta com'e' arrivato: la frase e' in cima, e il campo da correggere puo' essere li' dentro.
      var foglio = modulo.closest('dialog');
      if (!foglio || !foglio.querySelector('[data-arrive-here]')) {
        modulo.querySelectorAll('[data-event-more]').forEach(function (piega) { piega.open = false; });
      }
      // «Com'e' andata?» nel foglio che corregge una data (26/10, un salva solo): il risultato parte solo se la sua
      // piega e' stata aperta, perche' i campi arrivano precompilati - anche con la corsa dell'orologio - e cambiare il
      // nome della gara non deve scriverla come risultato. Aperta una volta, resta: richiusa dopo aver scritto il
      // tempo, il tempo si salva lo stesso.
      modulo.querySelectorAll('[data-result-asked]').forEach(function (segno) {
        var piega = segno.closest('details');
        if (piega && !piega.open) segno.disabled = true;
      });
    });
  }

  // toggle non risale: si ascolta in cattura.
  document.addEventListener('toggle', function (event) {
    var piega = event.target;
    if (!piega.open || !piega.querySelector) return;
    var segno = piega.querySelector(':scope > * > [data-result-asked]');
    if (segno) segno.disabled = false;
  }, true);

  document.addEventListener('DOMContentLoaded', prepara);
  document.body.addEventListener('htmx:afterSwap', prepara);
  prepara();
})();


/* ---------------------------------------------------------------------------
 * I fogli a passi: «Nuova seduta» (l'agenda, /planned, due passi) e «Fissa una gara o un evento» (uno).
 *
 * Il foglio arriva completo dal server. Senza script si vedono tutti i passi, uno sotto l'altro, e
 * funziona. Qui se ne mostra uno alla volta, e i comandi in fondo seguono il passo:
 *
 *   passo 1 di 2   «Avanti»
 *   passo 2 di 2   «Indietro» + il comando che invia
 *   un passo solo  «Fissa la data»
 *
 * Fino al 03/10 il foglio della gara aveva tre passi - gli ultimi due erano le domande del programma -
 * e qui c'erano le regole per sapere quali tipi li avevano e il riepilogo del passo 3. Un evento
 * adesso si salva da solo (il programma nasce da «Nuovo piano»), e sono andati con i passi.
 *
 * LA VALIDAZIONE E' UN PASSO ALLA VOLTA, e con la segnalazione di casa (myonoShowInvalid): la frase
 * sotto il campo, non la nuvoletta del browser. I comandi che inviano portano formNoValidate, messo da
 * qui e non nel markup: senza script il browser valida da se' e un campo obbligatorio resta
 * obbligatorio. Un campo sbagliato dentro «Altri dettagli» apre la piega prima di dirlo: in una piega
 * chiusa non lo vedrebbe nessuno.
 *
 * DUE TESTI DEL FOGLIO SI COMPONGONO QUI: l'occhiello («Passo 1 di 2», da data-step-label con %N% e
 * %OF%) e il titolo del passo (data-step-title), dalle frasi che il server lascia sul markup.
 * ------------------------------------------------------------------------ */
(function () {
  'use strict';

  function passi(form) {
    return Array.prototype.slice.call(form.querySelectorAll('[data-event-step]'));
  }

  /** Quanti passi ha il foglio: tutti, dove il server lo dice (data-event-steps-all), altrimenti uno. */
  function quanti(form) {
    return form.hasAttribute('data-event-steps-all') ? passi(form).length : 1;
  }

  function foglioDi(form) {
    return form.closest('dialog');
  }

  function comandi(form) {
    var foglio = foglioDi(form);
    function uno(nome) { return foglio ? foglio.querySelector('[' + nome + ']') : null; }
    return {
      indietro: uno('data-event-back'),
      fissa: uno('data-event-mark'),
      avanti: uno('data-event-next'),
      costruisci: uno('data-event-build')
    };
  }

  function vedi(bottone, si) {
    if (bottone) bottone.hidden = !si;
  }

  /**
   * I trattini dei passi, sotto l'occhiello (04/10: tutte le barre di avanzamento a trattini): uno per passo, quelli
   * fatti pieni, quello in corso largo. Con un passo solo non c'e' niente da contare, e la barra non si vede.
   */
  function trattini(barra, n, totale) {
    if (!barra) return;
    barra.hidden = totale < 2;
    while (barra.children.length < totale) barra.appendChild(document.createElement('li'));
    while (barra.children.length > totale) barra.removeChild(barra.lastChild);
    Array.prototype.forEach.call(barra.children, function (trattino, i) {
      trattino.classList.toggle('is-done', i + 1 < n);
      trattino.classList.toggle('is-current', i + 1 === n);
    });
  }

  function mostra(form, n) {
    var totale = quanti(form);
    n = Math.max(1, Math.min(n, totale));
    form.dataset.eventAt = String(n);
    passi(form).forEach(function (passo) {
      passo.hidden = Number(passo.getAttribute('data-event-step')) !== n;
    });

    var foglio = foglioDi(form);
    var occhiello = foglio && foglio.querySelector('[data-event-sheet-eyebrow]');
    var titolo = foglio && foglio.querySelector('[data-event-sheet-title]');
    trattini(foglio && foglio.querySelector('[data-event-sheet-progress]'), n, totale);
    if (titolo && !titolo.dataset.sheetTitle) titolo.dataset.sheetTitle = titolo.textContent;
    if (occhiello && titolo) {
      if (totale > 1) {
        var qui = form.querySelector('[data-event-step="' + n + '"]');
        occhiello.textContent = (occhiello.getAttribute('data-step-label') || '')
            .replace('%N%', String(n)).replace('%OF%', String(totale));
        occhiello.hidden = false;
        titolo.textContent = qui.getAttribute('data-step-title') || titolo.dataset.sheetTitle;
      } else {
        occhiello.textContent = '';
        occhiello.hidden = true;
        titolo.textContent = titolo.dataset.sheetTitle;
      }
    }

    var c = comandi(form);
    vedi(c.indietro, totale > 1 && n > 1);
    vedi(c.fissa, totale === 1);
    vedi(c.avanti, totale > 1 && n < totale);
    vedi(c.costruisci, totale > 1 && n === totale);
  }

  /**
   * Il passo n e' a posto? Il primo campo che non lo e' si segnala sotto di se' - aprendo la piega
   * che lo contiene - e prende il fuoco. I campi che il tipo scelto nasconde (la disciplina di un
   * intervento, l'ora di un rientro) non contano: non li manda nessuno che li abbia visti.
   */
  function valido(form, n) {
    var passo = form.querySelector('[data-event-step="' + n + '"]');
    if (!passo) return true;
    var campi = passo.querySelectorAll('input, select, textarea');
    for (var i = 0; i < campi.length; i++) {
      var campo = campi[i];
      if (campo.disabled || campo.type === 'hidden') continue;
      var nascosto = campo.parentElement && campo.parentElement.closest('[hidden]');
      if (nascosto && nascosto !== passo && passo.contains(nascosto)) continue;
      if (typeof campo.checkValidity === 'function' && !campo.checkValidity()) {
        var piega = campo.closest('details');
        if (piega) piega.open = true;
        if (typeof window.myonoShowInvalid === 'function') window.myonoShowInvalid(campo);
        campo.focus();
        return false;
      }
    }
    return true;
  }

  /** Tutti i passi fino a n: il primo che non va si mostra, e l'invio si ferma. */
  function validiFino(form, n) {
    for (var k = 1; k <= n; k++) {
      if (!valido(form, k)) {
        if (k !== Number(form.dataset.eventAt)) {
          mostra(form, k);
          valido(form, k);
        }
        return false;
      }
    }
    return true;
  }

  function prepara() {
    document.querySelectorAll('form[data-event-steps]').forEach(function (form) {
      if (form.dataset.eventStepsReady) return;
      form.dataset.eventStepsReady = '1';

      // La piega nasce aperta per chi non ha lo script; qui si chiude, e la riapre la validazione.
      form.querySelectorAll('[data-event-more]').forEach(function (piega) { piega.open = false; });
      // Il titolo del passo lo scrive la testata: la legenda resta per lo screen reader.
      form.querySelectorAll('.event-step > legend').forEach(function (legenda) {
        legenda.classList.add('sr-only');
      });
      var c = comandi(form);
      [c.fissa, c.costruisci].forEach(function (bottone) {
        if (bottone) bottone.formNoValidate = true;
      });

      if (c.avanti) {
        c.avanti.addEventListener('click', function () {
          var n = Number(form.dataset.eventAt) || 1;
          if (valido(form, n)) {
            window.myonoClearInvalid(form);
            mostra(form, n + 1);
          }
        });
      }
      if (c.indietro) {
        c.indietro.addEventListener('click', function () {
          window.myonoClearInvalid(form);
          mostra(form, (Number(form.dataset.eventAt) || 1) - 1);
        });
      }
      // I due invii: il passo solo per la data, tutti i passi per la seduta.
      if (c.fissa) {
        c.fissa.addEventListener('click', function (event) {
          if (!validiFino(form, 1)) event.preventDefault();
        });
      }
      if (c.costruisci) {
        c.costruisci.addEventListener('click', function (event) {
          if (!validiFino(form, quanti(form))) event.preventDefault();
        });
      }

      // Invio in un campo porta al comando che si vede - «Avanti», l'invio della seduta, «Fissa» - e
      // non al primo nell'ordine del documento, che il browser sceglierebbe da se'.
      form.addEventListener('keydown', function (event) {
        var campo = event.target;
        if (event.key !== 'Enter' || !campo || campo.tagName === 'TEXTAREA'
            || campo.tagName === 'BUTTON' || campo.tagName === 'SELECT') {
          return;
        }
        event.preventDefault();
        var visto = [c.avanti, c.costruisci, c.fissa].filter(function (b) {
          return b && !b.hidden;
        })[0];
        if (visto) visto.click();
      });

      // Dopo un rifiuto il server dice su quale passo sta il campo da correggere
      // (data-event-step-open): un campo del passo 2, e il foglio tornava sul primo, con il campo
      // sbagliato fuori vista. «Indietro» c'e'.
      mostra(form, Number(form.getAttribute('data-event-step-open')) || 1);
    });
  }

  // Riaprire dal comando ricomincia: il foglio chiuso a meta' - Escape, la X - torna al suo primo
  // passo e senza gli errori di prima, invece di riaprirsi al passo 3 di un giro abbandonato.
  document.addEventListener('click', function (event) {
    var apre = event.target.closest && event.target.closest('[data-sheet-open]');
    if (!apre) return;
    var foglio = document.getElementById(apre.getAttribute('data-sheet-open'));
    var form = foglio && foglio.querySelector('form[data-event-steps]');
    if (!form || foglio.open) return;
    window.myonoClearInvalid(form);
    mostra(form, 1);
  }, true);

  document.addEventListener('DOMContentLoaded', prepara);
  document.body.addEventListener('htmx:afterSwap', prepara);
  prepara();
})();


/* ---------------------------------------------------------------------------
 * Le pastiglie dei giorni scrivono il campo data: il foglio «Nuova seduta», e dal 06/10 il
 * foglio «Quando» di ogni seduta dell'agenda.
 *
 * Il giorno che il server legge e' uno solo, il campo data (name="day"), com'era nel
 * modulo di prima. Le pastiglie dei giorni non passati della settimana (mock 04) sono
 * una scorciatoia: sceglierne una scrive il campo, e scrivere il campo accende la
 * pastiglia con quel giorno - o nessuna, per un giorno fuori da questa settimana.
 * Non partono con il modulo (form= verso un modulo che non c'e'), quindi nessun
 * "day" doppio. Senza script non si vedono (app.css), e il campo basta.
 *
 * QUALE campo lo dice la pastiglia (data-day-field, l'id del campo): sull'agenda ci sono
 * le pastiglie di ogni seduta, ognuna per il suo foglio. I giorni viaggiano sul markup
 * (value delle pastiglie): nessun elenco qui.
 * ------------------------------------------------------------------------- */
(function () {
  'use strict';

  function pastiglieDi(campo) {
    return campo && campo.id
      ? document.querySelectorAll('input[data-day-field="' + campo.id + '"]')
      : [];
  }

  function accendi(campo) {
    pastiglieDi(campo).forEach(function (pastiglia) {
      pastiglia.checked = pastiglia.value === campo.value;
    });
  }

  document.addEventListener('change', function (event) {
    var scelta = event.target;
    if (!scelta.matches) return;
    if (scelta.matches('input[data-day-field]')) {
      var campo = document.getElementById(scelta.getAttribute('data-day-field'));
      if (!campo) return;
      campo.value = scelta.value;
      // Il campo e' cambiato: la frase d'errore sotto di lui, se c'era, non vale piu'.
      campo.dispatchEvent(new Event('input', { bubbles: true }));
    } else if (pastiglieDi(scelta).length) {
      accendi(scelta);
    }
  });
  document.addEventListener('input', function (event) {
    if (pastiglieDi(event.target).length) accendi(event.target);
  });
})();


/* ---------------------------------------------------------------------------
 * Aggiunto un esercizio: la pagina va a vedere dov'e' finito.
 *
 * "Quando clicco aggiungi nuovo esercizio in modifica deve fare uno scroll verso la card
 * dell'esercizio creato per enfatizzare dove sta."
 *
 * Il comando sta in fondo a una lista che su una scheda da sei esercizi e' piu' alta dello schermo,
 * e la risposta rimpiazza tutta la scheda: la carta nuova compare SOPRA al bottone che si e'
 * appena premuto, cioe' appena fuori da dove si stava guardando. Premere e non vedere niente
 * muoversi e' indistinguibile da premere e basta.
 *
 * IL SEGNO STA SUL DOCUMENTO e non sull'elemento: la risposta butta via il modulo che ha mandato la
 * richiesta insieme a tutto il resto, quindi qualunque cosa avessimo appeso a lui sparirebbe prima
 * di poterla leggere.
 *
 * Si scorre il primo antenato che scorre, o la finestra: il tracker puo' stare in un contenitore che
 * scorre da se'. La carta si accende per un secondo, che e' la parte "per enfatizzare dove sta" -
 * senza, una lista tutta uguale che si e' spostata di poco non dice quale riga e' nuova.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var SEGNO = 'planScrollToNewExercise';

  // Il segno porta con se' DOVE guardare: le carte del costruttore, o quelle della seduta in corso -
  // "la funzionalita' aggiungi un esercizio deve funzionare come aggiungi un esercizio quando stai
  // creando la scheda, identico". Due schermate, un comportamento, un pezzo di codice: copiarlo qui
  // sotto cambiando un selettore vorrebbe dire due scorrimenti che si somigliano fino al giorno in
  // cui uno dei due viene corretto.
  var COSTRUTTORE = '#plan-read .plan-read-item';

  var QUANTE = 'planScrollNewCount';

  function segna(comando, quante) {
    document.body.dataset[SEGNO] = comando.getAttribute('data-add-exercise-cards') || COSTRUTTORE;
    document.body.dataset[QUANTE] = String(quante > 0 ? quante : 1);
  }

  document.addEventListener('click', function (event) {
    if (!event.target.closest) return;
    var comando = event.target.closest('[data-add-exercise-cards], [data-plan-add-exercise]');
    if (!comando) return;
    segna(comando, 1);
  });

  // Il «+» che apre il catalogo con i filtri (25/11) ferma il suo click, e il modulo parte dopo, dalla scelta: segna da
  // catalogo.js, con quante carte arrivano, perche' si va alla PRIMA delle nuove (revisione della PR #210: dopo
  // «Aggiungi 3 esercizi» la pagina non si muoveva).
  window.myonoSegnaNuoveCarte = function (modulo, quante) {
    var comando = modulo && modulo.querySelector('[data-add-exercise-cards], [data-plan-add-exercise]');
    if (!comando && modulo && modulo.matches('[data-add-exercise-cards], [data-plan-add-exercise]')) comando = modulo;
    if (comando) segna(comando, quante);
  };

  function contenitore(carta) {
    // Il primo antenato che scorre davvero, altrimenti niente e allora si muove la finestra.
    var e = carta.parentElement;
    while (e && e !== document.body) {
      var y = window.getComputedStyle(e).overflowY;
      if ((y === 'auto' || y === 'scroll') && e.scrollHeight > e.clientHeight) return e;
      e = e.parentElement;
    }
    return null;
  }

  function vai() {
    var dove = document.body.dataset[SEGNO];
    if (!dove) return;
    var quante = parseInt(document.body.dataset[QUANTE] || '1', 10) || 1;
    delete document.body.dataset[SEGNO];
    delete document.body.dataset[QUANTE];

    var carte = document.querySelectorAll(dove);
    if (!carte.length) return;
    // Le carte nuove stanno in fondo: si va alla prima di quelle arrivate.
    var nuova = carte[Math.max(0, carte.length - quante)];

    var scorre = contenitore(nuova);
    var lento = window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth';
    if (scorre) {
      var quanto = nuova.getBoundingClientRect().top - scorre.getBoundingClientRect().top - 12;
      scorre.scrollTo({ top: scorre.scrollTop + quanto, behavior: lento });
    } else {
      window.scrollTo({ top: window.scrollY + nuova.getBoundingClientRect().top - 70, behavior: lento });
    }

    nuova.classList.add('is-arrived');
    window.setTimeout(function () { nuova.classList.remove('is-arrived'); }, 1400);
  }

  document.body.addEventListener('htmx:afterSwap', function () { window.setTimeout(vai, 0); });
})();

/* ---------------------------------------------------------------------------
 * Rimosso: il modulo "aggiungi esercizio".
 *
 * Qui stavano le righe di serie da aggiungere e togliere nel modulo che il comando apriva, e lo
 * scorrimento fino al modulo appena dispiegato ("quando clicco aggiungi esercizio deve fare scroll
 * sulla sezione corretta"). Il modulo non c'e' piu': il comando crea direttamente la carta -
 * "Nuovo esercizio" con una serie vuota - e la si apre dove si aprono tutte le altre. Non c'e'
 * piu' niente da dispiegare, quindi niente a cui scorrere e nessuna riga da clonare.
 * ------------------------------------------------------------------------ */

/* ---------------------------------------------------------------------------
 * First schedule wizard.
 *
 * Two steps: how you want to build it, then the name and the schedule itself. The second one is an
 * accordion of complete exercises - name, note and individual sets. The summary mirrors the typed
 * name and current set count; nested field names are reindexed after every structural change so the
 * final post keeps the PlanSaveForm shape used by the normal editor.
 *
 * Il primo passo e' una scelta fra tre strade - la scrivo io, me la scrive Myono, la fotografo - e
 * la seconda passa dal server: Myono propone una scheda e la risposta RIMPIAZZA il passo dopo, gia'
 * compilato. La terza ha un modulo suo, fuori da questo. Quindi qui c'e' anche il
 * riaggancio dopo lo swap - il modulo resta lo stesso, le righe dentro no.
 * ------------------------------------------------------------------------ */
(function () {
  'use strict';

  // I tre campi di una serie, nell'ordine in cui stanno sulla riga. Un elenco e non tre righe
  // ripetute: il giorno in cui se ne aggiunge un quarto si tocca qui e basta.
  var SET_FIELDS = [
    { marker: 'reps', property: 'reps' },
    { marker: 'weight', property: 'weightKg' },
    { marker: 'rest', property: 'restSeconds' }
  ];

  function exerciseRows(form) {
    var list = form.querySelector('[data-plan-create-exercise-list]');
    return list ? Array.from(list.children).filter(function (row) {
      return row.matches('[data-plan-create-exercise-row]');
    }) : [];
  }

  function setRows(exercise) {
    var list = exercise.querySelector('[data-plan-create-set-list]');
    return list ? Array.from(list.children).filter(function (row) {
      return row.matches('[data-plan-create-set-row]');
    }) : [];
  }

  function setCountText(form, count) {
    if (count === 1) {
      return form.getAttribute('data-plan-create-set-one') || '1 set';
    }
    // «{count}» e non «__COUNT__»: i doppi trattini bassi in Thymeleaf sono la pre-elaborazione, e il template
    // scriveva «COUNT serie» (05/10, TheSetCountSaysTheNumberTest).
    var many = form.getAttribute('data-plan-create-set-many') || '{count} sets';
    return many.replace('{count}', String(count));
  }

  function updateSummary(form, exercise) {
    var nameField = exercise.querySelector('.plan-create-exercise-name input');
    var name = exercise.querySelector('[data-plan-create-summary-name]');
    var sets = exercise.querySelector('[data-plan-create-summary-sets]');
    var fallback = form.getAttribute('data-plan-create-exercise-label') || 'Exercise';

    if (name) {
      var typed = nameField ? nameField.value.trim() : '';
      name.textContent = typed || fallback;
      // The variant was of the exercise the row had (24/12): another name hides it, as saving drops it.
      var variant = exercise.querySelector('[data-plan-create-summary-variant]');
      if (variant) variant.hidden = typed.toLowerCase() !== (variant.getAttribute('data-variant-of') || '').trim().toLowerCase();
    }
    if (sets) {
      sets.textContent = setGlance(form, exercise);
    }
  }

  // «4 × 4-6» when every set has the same repetitions, as the server writes it (ScannedExercise.glance); else «4 serie».
  function setGlance(form, exercise) {
    var rows = setRows(exercise);
    var reps = rows.map(function (row) {
      var field = row.querySelector('input[name$=".reps"]');
      return field ? field.value.trim() : '';
    });
    var same = reps.length > 0 && reps[0] !== '' && reps.every(function (one) { return one === reps[0]; });
    return same ? rows.length + ' \u00d7 ' + reps[0] : setCountText(form, rows.length);
  }

  function wireAccordion(form, exercise) {
    if (exercise.dataset.planCreateAccordionReady) return;
    exercise.dataset.planCreateAccordionReady = '1';
    exercise.addEventListener('toggle', function () {
      if (!exercise.open) return;
      window.myonoTieniFermo(exercise, function () {
        exerciseRows(form).forEach(function (other) {
          if (other !== exercise) other.open = false;
        });
      });
    });
  }

  function reindex(form) {
    exerciseRows(form).forEach(function (exercise, exerciseIndex) {
      var name = exercise.querySelector('.plan-create-exercise-name input[data-catalog-field]');
      var catalog = exercise.querySelector('.plan-create-exercise-name [data-catalog-id]');
      var notes = exercise.querySelector('.plan-create-exercise-notes textarea');
      if (name) name.name = 'exercises[' + exerciseIndex + '].name';
      // L'id della voce sulla scheda salvata (04/12, la bozza della palestra), che segue la sua carta.
      var exerciseId = exercise.querySelector('[data-plan-create-exercise-id]');
      if (exerciseId) exerciseId.name = 'exercises[' + exerciseIndex + '].id';
      // L'esercizio scelto dal menu a tendina viaggia con il suo nome, nella stessa riga.
      if (catalog) catalog.name = 'exercises[' + exerciseIndex + '].catalogId';
      if (notes) notes.name = 'exercises[' + exerciseIndex + '].notes';
      var muscle = exercise.querySelector('[data-muscle-field]');
      if (muscle) muscle.name = 'exercises[' + exerciseIndex + '].muscle';
      var single = exercise.querySelector('[data-single-limb-field]');
      if (single) single.name = 'exercises[' + exerciseIndex + '].singleLimb';
      var marker = exercise.querySelector('[data-single-limb-marker]');
      if (marker) marker.name = '_exercises[' + exerciseIndex + '].singleLimb';
      var effort = exercise.querySelector('[data-effort-field]');
      if (effort) effort.name = 'exercises[' + exerciseIndex + '].effort';

      // Per marcatore e non per inputmode: la riga ha tre campi da quando ci sono anche le
      // ripetizioni, e distinguerli per "decimal" contro "numeric" era gia' un indovinello - il
      // terzo e' un <input type="text"> e non ne avrebbe avuto nessuno.
      setRows(exercise).forEach(function (set, setIndex) {
        var prefix = 'exercises[' + exerciseIndex + '].sets[' + setIndex + '].';
        SET_FIELDS.forEach(function (field) {
          var input = set.querySelector('[data-plan-create-field="' + field.marker + '"]');
          if (input) input.name = prefix + field.property;
        });
        // Il numero scritto nella testa della riga, che altrimenti direbbe 1, 2, 2 dopo che la
        // seconda serie di tre e' stata tolta.
        var setId = set.querySelector('[data-plan-create-set-id]');
        if (setId) setId.name = prefix + 'id';
        var number = set.querySelector('.session-row-n');
        if (number) number.textContent = String(setIndex + 1);
      });

      wireAccordion(form, exercise);
      updateSummary(form, exercise);
    });
  }

  function updateControls(form) {
    var exercises = exerciseRows(form);
    var maxExercises = parseInt(form.getAttribute('data-plan-create-max-exercises') || '30', 10);

    exercises.forEach(function (exercise) {
      var removeExercise = exercise.querySelector('[data-plan-create-remove-exercise]');
      if (removeExercise) removeExercise.hidden = exercises.length <= 1;

      var sets = setRows(exercise);
      var maxSets = parseInt(form.getAttribute('data-plan-create-max-sets') || '12', 10);
      sets.forEach(function (set) {
        var removeSet = set.querySelector('[data-plan-create-remove-set]');
        if (removeSet) removeSet.hidden = sets.length <= 1;
      });

      var addSet = exercise.querySelector('[data-plan-create-add-set]');
      if (addSet) addSet.disabled = sets.length >= maxSets;
    });

    var addExercise = form.querySelector('[data-plan-create-add-exercise]');
    if (addExercise) addExercise.disabled = exercises.length >= maxExercises;
    var most = form.querySelector('[data-plan-create-most]');
    if (most) most.hidden = exercises.length < maxExercises;
    reindex(form);
  }

  function addExercise(form, quiet) {
    var exercises = exerciseRows(form);
    var max = parseInt(form.getAttribute('data-plan-create-max-exercises') || '30', 10);
    if (exercises.length >= max) return null;

    var template = form.querySelector('[data-plan-create-exercise-template]');
    var list = form.querySelector('[data-plan-create-exercise-list]');
    if (!template || !list || !template.content.firstElementChild) return;

    exercises.forEach(function (exercise) { exercise.open = false; });
    var row = template.content.firstElementChild.cloneNode(true);
    row.open = true;
    list.appendChild(row);
    updateControls(form);

    var input = row.querySelector('.plan-create-exercise-name input');
    if (input && !quiet) input.focus();
    return row;
  }

  /* The rows of a card left halfway (28/12, steps.js): as many exercises and sets as it had, before their values are given. */
  document.addEventListener('steps:rows', function (event) {
    var form = event.target;
    var wanted = event.detail.exercises;
    if (!form.matches('[data-plan-create-wizard]') || !wanted.length
        || !form.querySelector('[data-plan-create-exercise-list]')) return;
    while (exerciseRows(form).length < wanted.length && addExercise(form, true)) { /* one more */ }
    exerciseRows(form).forEach(function (exercise, n) {
      if (n >= wanted.length) { exercise.remove(); return; }
      while (setRows(exercise).length < wanted[n] && laySet(form, exercise)) { /* one more */ }
      setRows(exercise).slice(Math.max(1, wanted[n])).forEach(function (set) { set.remove(); });
      exercise.open = wanted.length === 1;
    });
    updateControls(form);
  });

  /* Le carte delle scelte fatte nel catalogo con i filtri (25/11, catalogo.js): una per esercizio, con il nome e l'id
     scritti come una scelta del menu a tendina, cosi' il riassunto e la miniatura seguono. Fino al tetto delle carte. */
  window.myonoNuoveCarte = function (comando, scelte) {
    var form = comando.closest('[data-plan-create-wizard]');
    if (!form) return;
    // Prima le carte ancora senza nome (la creazione parte con una vuota), poi carte nuove.
    var vuote = exerciseRows(form).filter(function (row) {
      var campo = row.querySelector('[data-catalog-field]');
      return campo && !campo.value.trim();
    });
    scelte.forEach(function (scelta) {
      var row = vuote.length ? vuote.shift() : addExercise(form);
      var field = row && row.querySelector('[data-catalog-field]');
      if (field && typeof window.myonoSceltaDelCatalogo === 'function') window.myonoSceltaDelCatalogo(field, scelta);
    });
  };

  // Un esercizio trascinato al suo posto nuovo (04/12): i nomi dei campi seguono l'ordine, come dopo «Rimuovi».
  document.addEventListener('plan-rows-moved', function (event) {
    var list = event.target;
    var form = list.matches && list.matches('[data-plan-create-exercise-list]') && list.closest('[data-plan-create-wizard]');
    if (form) updateControls(form);
  });

  function removeExercise(form, button) {
    var exercises = exerciseRows(form);
    if (exercises.length <= 1) return;

    var exercise = button.closest('[data-plan-create-exercise-row]');
    if (!exercise) return;
    var next = exercise.nextElementSibling || exercise.previousElementSibling;
    exercise.remove();
    updateControls(form);

    if (next && next.matches && next.matches('[data-plan-create-exercise-row]')) {
      next.open = true;
    }
  }

  /* An empty set at the end of the exercise, or null when it has as many as it can. */
  function laySet(form, exercise) {
    var sets = setRows(exercise);
    var max = parseInt(form.getAttribute('data-plan-create-max-sets') || '12', 10);
    var template = form.querySelector('[data-plan-create-set-template]');
    var list = exercise.querySelector('[data-plan-create-set-list]');
    if (sets.length >= max || !template || !list || !template.content.firstElementChild) return null;
    var row = template.content.firstElementChild.cloneNode(true);
    list.appendChild(row);
    return row;
  }

  function addSet(form, button) {
    var exercise = button.closest('[data-plan-create-exercise-row]');
    var row = exercise && laySet(form, exercise);
    if (!row) return;
    updateControls(form);
    var input = row.querySelector('input');
    if (input) input.focus();
  }

  function removeSet(form, button) {
    var exercise = button.closest('[data-plan-create-exercise-row]');
    if (!exercise || setRows(exercise).length <= 1) return;

    var set = button.closest('[data-plan-create-set-row]');
    if (set) set.remove();
    updateControls(form);
  }

  // Quanti passi ha questo modulo: contati dal markup, non piantati qui. Un numero scritto nello
  // script sarebbe la meta' che resta indietro il giorno in cui se ne aggiunge o toglie uno - ed e'
  // appena successo, perche' i passi erano due e adesso sono tre.
  //
  // E dal 04/10 i passi dipendono dalla strada: il builder di Myono ha i giorni e l'obiettivo, che la
  // scheda scritta a mano non ha (data-plan-create-only="coach"). Quindi un passo e' la sua posizione fra
  // quelli della strada scelta, nell'ordine del markup, e non il numero scritto sull'attributo.
  // data-plan-create-only and data-plan-create-not may name several ways, separated by spaces (12/12: the «Scheda» step is
  // not on the «write» way, whose last step sends the brief to Myono).
  function onTheWay(element, way) {
    var not = element.getAttribute('data-plan-create-not');
    if (not && not.split(' ').indexOf(way) >= 0) return false;
    var only = element.getAttribute('data-plan-create-only');
    return !only || only.split(' ').indexOf(way) >= 0;
  }

  function stepsOf(form) {
    var way = chosenWay(form);
    return Array.prototype.filter.call(form.querySelectorAll('[data-plan-create-step]'), function (panel) {
      return onTheWay(panel, way);
    });
  }

  function lastStep(form) {
    return Math.max(1, stepsOf(form).length);
  }

  function go(form, wanted, focus) {
    var steps = stepsOf(form);
    var step = Math.max(1, Math.min(steps.length, wanted));
    form.dataset.step = String(step);
    // Il passo cambia sul posto (05/12): quello che scopre qui non è «qualcosa che si apre» (myonoStepChanging).
    if (window.myonoStepChanging) window.myonoStepChanging(form);
    // I passi come l'ingresso (04/12): la freccia in cima dal secondo, e «Indietro» dei passi non si vede più (app.css).
    form.classList.add('is-stepped');
    var arrow = form.querySelector('[data-plan-create-arrow]');
    if (arrow) arrow.hidden = step === 1;

    form.querySelectorAll('[data-plan-create-step]').forEach(function (panel) {
      panel.hidden = panel !== steps[step - 1];
    });

    // I trattini della strada scelta: 2 per la scheda scritta a mano, 4 per Myono. Fatti pieni, quello in corso
    // largo; sopra, «Passo 2 di 4 · Giorni», con il nome che il trattino porta per chi non lo vede.
    var way = chosenWay(form);
    // The steps done on a page before this one («Altro»: the sport, 12/12) count, always done.
    var before = form.querySelectorAll('[data-plan-create-before]').length;
    var number = before;
    var current = '';
    form.querySelectorAll('[data-plan-create-progress-step]').forEach(function (item) {
      if (item.hasAttribute('data-plan-create-before')) {
        item.classList.add('is-done');
        return;
      }
      var mine = onTheWay(item, way);
      item.hidden = !mine;
      if (!mine) return;
      number++;
      item.classList.toggle('is-done', number < step + before);
      item.classList.toggle('is-current', number === step + before);
      if (number === step + before) {
        item.setAttribute('aria-current', 'step');
        current = item.textContent.trim();
      } else {
        item.removeAttribute('aria-current');
      }
    });
    var count = form.querySelector('[data-plan-create-count]');
    if (count) {
      count.textContent = way === 'photo' ? '' : (count.getAttribute('data-step-label') || '')
          .replace('%N%', String(step + before)).replace('%OF%', String(number)).replace('%NAME%', current);
    }

    if (focus) {
      // UN PASSO NON SPOSTA LA PAGINA (05/12, Luca con un video: «devono rimanere ferme, costanti le visualizzazioni
      // delle schede, non deve spostarle a caso»). Fino ad allora il passo nuovo si portava in cima allo schermo
      // (scrollIntoView) e il modulo di «quello che si apre» lo faceva scorrere fino in fondo: due salti a ogni «Avanti».
      // Ora la carta resta dov'è; solo se la sua cima è sopra lo schermo (si era scesi fino ad «Avanti» di un passo
      // lungo) torna sotto la barra, di colpo, perché il passo nuovo si legga dall'inizio.
      if (window.myonoKeepTheStepInView) window.myonoKeepTheStepInView(form);
    }
  }

  function validStep(form) {
    var active = stepsOf(form)[stepOf(form) - 1];
    var invalid = active && active.querySelector(':invalid');
    if (!invalid) return true;

    var exercise = invalid.closest('[data-plan-create-exercise-row]');
    if (exercise) exercise.open = true;
    if (typeof invalid.reportValidity === 'function') invalid.reportValidity();
    invalid.focus();
    return false;
  }

  /*
    Il primo passo: la scelta fra scriverla da se' e farsela proporre.

    Scelta "io": si va avanti con Avanti, e le tre domande non si vedono nemmeno - non servono a
    niente su una scheda che scrive l'atleta, e tre caselle di testo prima del nome sono il modo di
    far chiudere la pagina.

    Scelta "Myono" (dal 04/10, il builder): Avanti porta ai suoi due passi, i giorni e lo scopo, e in
    fondo al secondo ci sono le domande e il bottone che chiede la proposta.

    Scelta "foto" (la terza strada, dal 26/09): compare il pannello della foto con il suo modulo, e
    spariscono Avanti, le domande e la barra dei passi. Senza script il pannello si vede sempre,
    sotto al modulo della creazione.
  */
  function chosenWay(form) {
    var picked = form.querySelector('[data-plan-create-how]:checked');
    return picked ? picked.value : 'own';
  }

  function showTheWay(form) {
    var writerPanel = form.querySelector('[data-plan-create-myono]');
    var ownNav = form.querySelector('[data-plan-create-own-nav]');
    var progress = form.querySelector('[data-plan-create-progress]');
    // Il pannello della foto sta FUORI dal modulo - un <form> dentro a un <form> il browser lo butta
    // - quindi si cerca nel documento: cercato in form non si troverebbe mai.
    var photo = document.querySelector('[data-plan-create-photo]');
    var way = chosenWay(form);

    // Dal 04/10 il pannello di Myono e' un passo (l'obiettivo), e lo mostra go() quando tocca a lui;
    // qui resta da nascondere per le altre strade, che non lo raggiungono mai.
    if (writerPanel && way !== 'coach') writerPanel.hidden = true;
    // Avanti c'e' per la scheda scritta a mano e per Myono, che ha i suoi passi: non per la foto. Solo Avanti:
    // «Indietro», allo sport, resta (09/10).
    // «Me la scrive Myono» of a run or of «Altro» has its steps since 12/12, and Avanti leads to them.
    if (ownNav) ownNav.hidden = way === 'photo' || way === 'catalog';
    // La foto ha il suo modulo e nessun passo 2: la barra dei passi ne annuncerebbe uno che non arriva.
    if (progress) progress.hidden = way === 'photo';
    if (photo) photo.hidden = way !== 'photo';
    // «Me lo scrive Myono» per Hyrox e CrossFit (25/11): le scelte sono collegamenti che riaprono la pagina sul passo
    // «Scheda» con l'allenamento scelto; Avanti non ha niente da portare.
    var catalog = form.querySelector('[data-plan-create-catalog]');
    if (catalog) catalog.hidden = way !== 'catalog';
  }

  function stepOf(form) { return parseInt(form.dataset.step || '1', 10); }

  /*
   * THE STEPS ARE ENTRIES OF THE HISTORY AND THE ANSWERS ARE KEPT (28/12, steps.js). Until then every «back» that was not the
   * arrow - the page's link, the phone's gesture, its button - left the creation from any step and kept nothing, and the
   * testers started again from the first question. Not a saved card being changed (data-draft): it has no steps.
   */
  function stepOn(form, wanted) {
    go(form, wanted, true);
    window.myonoSteps.forward(stepOf(form));
    window.myonoSteps.keep(form, stepOf(form));
  }

  /* A card Myono has written is a page of its own after its questions (scritta): only its step is there. */
  function firstStep(form) { return new URLSearchParams(window.location.search).has('scritta') ? lastStep(form) : 1; }

  /* The step before, or false on the first one: there «Indietro» leaves the page. */
  function stepBack(form) {
    if (stepOf(form) <= firstStep(form)) return false;
    if (!window.myonoSteps.back(1)) {
      go(form, stepOf(form) - 1, true);
      window.myonoSteps.stay(stepOf(form));
      window.myonoSteps.keep(form, stepOf(form));
    }
    return true;
  }

  /*
   * Where the creation opens: where it was left, with its answers; on the step the server asks for when it wrote the form
   * itself (a photo read, a template, a refusal); on the way the address asks for («Fotografa una scheda»), whatever was being
   * written. Once every script of the page has run, so that each follows the answers. The cards of Myono are not answers: from
   * the last question they are asked again, if the session still has them.
   */
  function openWhereItWas(form) {
    if (form.hasAttribute('data-draft')) return;
    var own = parseInt(form.getAttribute('data-plan-create-start') || '', 10) || 0;
    var asked = window.myonoSteps.at() === null && new URLSearchParams(window.location.search).has('strada')
        ? chosenWay(form) : null;
    var step = window.myonoSteps.open(form, own);
    if (asked && asked !== chosenWay(form)) {
      form.querySelector('[data-plan-create-how][value="' + asked + '"]').checked = true;
      step = 1;
    }
    updateControls(form);
    showTheWay(form);
    step = Math.max(firstStep(form), Math.min(step, lastStep(form)));
    var cards = !own && chosenWay(form) === 'coach' && step === lastStep(form);
    if (cards) step--;
    go(form, step, false);
    if (!cards || window.myonoSteps.at() === null) {
      var walked = [];
      for (var n = firstStep(form); n <= step; n++) walked.push(n);
      window.myonoSteps.lay(walked);
    }
    if (cards) askTheCards(form);
    else window.myonoSteps.keep(form, step);
    ['input', 'change'].forEach(function (type) {
      form.addEventListener(type, function () { window.myonoSteps.keep(form, stepOf(form)); });
    });
    // «Indietro» of the page, and the iPhone's edge that taps it (indietro.js): the step before.
    var leave = document.querySelector('a.back-link');
    if (leave) leave.addEventListener('click', function (event) { if (stepBack(form)) event.preventDefault(); });
  }

  function askTheCards(form) {
    form.dataset.planCreateAsked = '1';
    window.htmx.ajax('GET', '/plans/new/proposal', { target: '#plan-create-steps', swap: 'outerHTML' }).then(function () {
      if (!form.dataset.planCreateAsked) return;
      // The session has none any more: the last question, with its answers.
      delete form.dataset.planCreateAsked;
      if (window.myonoSteps.at() !== stepOf(form)) window.myonoSteps.back(1);
    });
  }

  /* One card of the proposal open in the editor: «Indietro» goes back to the cards, with the command the page has for it. */
  function toTheCards(form) { return form.querySelector('[data-plan-create-to-cards]'); }

  /*
   * The cards have arrived: an entry after the last question, and one more for a card open in the editor, which goes away with
   * it. Asked again by a page reopened, they get back what had been changed in them.
   */
  function theCardsAreHere(form) {
    var here = stepOf(form) + (toTheCards(form) ? 1 : 0);
    var at = window.myonoSteps.at();
    if (form.dataset.planCreateAsked) {
      delete form.dataset.planCreateAsked;
      window.myonoSteps.again(form);
      updateControls(form);
    }
    if (at > here) window.myonoSteps.back(1);
    else if (at !== here) window.myonoSteps.forward(here);
    window.myonoSteps.keep(form, stepOf(form));
  }

  window.addEventListener('popstate', function () {
    var form = document.querySelector('[data-plan-create-wizard]:not([data-draft])');
    var step = window.myonoSteps.at();
    if (!form || step === null) return;
    var cards = toTheCards(form);
    if (cards && step === lastStep(form)) { cards.click(); return; }
    go(form, step, true);
    window.myonoSteps.keep(form, stepOf(form));
  });

  function prepare(form) {
    if (!form || form.dataset.planCreateReady) return;
    form.dataset.planCreateReady = '1';
    form.classList.add('plan-create-wizard-ready');
    updateControls(form);
    showTheWay(form);
    // Un modello di Myono, una foto letta o un rifiuto riaprono la scheda a blocchi sul passo «Scheda» (09/10).
    go(form, parseInt(form.getAttribute('data-plan-create-start') || '1', 10), false);
  }

  function prepareAll() {
    document.querySelectorAll('[data-plan-create-wizard]').forEach(prepare);
  }

  document.addEventListener('change', function (event) {
    var picked = event.target;
    if (!picked.matches || !picked.matches('[data-plan-create-how]')) return;
    var form = picked.closest('[data-plan-create-wizard]');
    if (form) {
      showTheWay(form);
      go(form, 1, false);
    }
  });

  /*
    La proposta e' arrivata: i passi dopo il brief sono stati rimpiazzati, il modulo no.

    Quindi prepare() non rifa' niente - dataset.planCreateReady sta sul modulo, che e' rimasto lo
    stesso - e le righe nuove resterebbero senza accordione, senza sommario e senza i bottoni
    aggiorna/rimuovi nello stato giusto. updateControls li riaggancia tutti.

    E si va all'ultimo passo, la scheda nell'editor o le schede nel carosello, non si resta sul
    brief: la risposta e' arrivata, e lasciare l'atleta davanti alla domanda a cui ha appena
    risposto gli fa credere che non sia successo niente.
  */
  document.body.addEventListener('htmx:afterSwap', function (event) {
    var swapped = event.target;
    if (!swapped || !swapped.closest) return;
    var form = swapped.closest('[data-plan-create-wizard]');
    if (!form) return;
    // Il brief rifiutato (le volte a settimana): la frase e' arrivata nel passo delle volte, e si torna li'.
    if (swapped.id === 'plan-create-days-error') {
      var steps = stepsOf(form);
      var at = steps.indexOf(swapped.closest('[data-plan-create-step]'));
      if (at >= 0) go(form, at + 1, false);
      swapped.scrollIntoView({ block: 'center' });
      return;
    }
    // La proposta: una scheda nell'editor, o piu' schede nel carosello. In tutti e due i casi e'
    // l'ultimo passo della strada.
    if (!swapped.querySelector('[data-plan-create-exercise-list], .gym-proposal')) return;

    updateControls(form);
    go(form, lastStep(form), true);
    if (!form.hasAttribute('data-draft')) theCardsAreHere(form);
  });

  document.addEventListener('input', function (event) {
    var field = event.target;
    if (!field.matches || !field.matches('.plan-create-exercise-name input, input[name$=".reps"]')) return;
    var form = field.closest('[data-plan-create-wizard]');
    var exercise = field.closest('[data-plan-create-exercise-row]');
    if (form && exercise) updateSummary(form, exercise);
  });

  // «Quanto spingere» (21/12): the open card's «· RIR 2» and the sentence under «?» follow the value chosen.
  document.addEventListener('change', function (event) {
    var field = event.target;
    if (!field.matches || !field.matches('[data-effort-field]')) return;
    var exercise = field.closest('[data-plan-create-exercise-row]');
    var value = field.value;
    var failure = value === '0';
    var label = value === '' ? '' : (failure ? field.getAttribute('data-effort-failure')
        : (field.getAttribute('data-effort-rir') || '').replace('{n}', value));
    var summary = exercise && exercise.querySelector('[data-plan-create-summary-effort]');
    if (summary) summary.textContent = label ? ' \u00b7 ' + label : '';
    var why = exercise && exercise.querySelector('[data-effort-why]');
    if (why) {
      why.classList.toggle('is-empty', value === '');
      var what = why.querySelector('[data-effort-what]');
      var help = why.querySelector('[data-effort-help]');
      if (what) what.textContent = field.getAttribute(failure ? 'data-effort-failure-what' : 'data-effort-rir-what');
      if (help) help.textContent = failure ? field.getAttribute('data-effort-failure-help')
          : (field.getAttribute('data-effort-rir-help') || '').replace('{n}', value || '2');
    }
    var box = field.closest('.plan-create-effort');
    if (box) box.classList.toggle('is-empty', value === '');
  });

  document.addEventListener('click', function (event) {
    var target = event.target.closest ? event.target : null;
    if (!target) return;

    var form = target.closest('[data-plan-create-wizard]');
    if (!form) return;

    if (target.closest('[data-plan-create-add-exercise]')) {
      event.preventDefault();
      addExercise(form);
      return;
    }

    var removeExerciseButton = target.closest('[data-plan-create-remove-exercise]');
    if (removeExerciseButton) {
      event.preventDefault();
      removeExercise(form, removeExerciseButton);
      return;
    }

    var addSetButton = target.closest('[data-plan-create-add-set]');
    if (addSetButton) {
      event.preventDefault();
      addSet(form, addSetButton);
      return;
    }

    var removeSetButton = target.closest('[data-plan-create-remove-set]');
    if (removeSetButton) {
      event.preventDefault();
      removeSet(form, removeSetButton);
      return;
    }

    var next = target.closest('[data-plan-create-next]');
    var back = target.closest('[data-plan-create-back]');
    if (!next && !back) return;
    event.preventDefault();

    if (next) {
      if (validStep(form)) stepOn(form, stepOf(form) + 1);
    } else if (!stepBack(form)) {
      // A card Myono has written is the page after its questions: the step before is there.
      var leave = document.querySelector('a.back-link');
      if (leave) leave.click();
    }
  });

  document.addEventListener('submit', function (event) {
    var form = event.target;
    if (!form.matches || !form.matches('[data-plan-create-wizard]')) return;
    updateControls(form);
    if (!validStep(form)) event.preventDefault();
  }, true);

  document.addEventListener('DOMContentLoaded', prepareAll);
  document.addEventListener('DOMContentLoaded', function () {
    document.querySelectorAll('[data-plan-create-wizard]').forEach(openWhereItWas);
  });
  document.body.addEventListener('htmx:afterSwap', prepareAll);
  prepareAll();
})();

/* ---------------------------------------------------------------------------
 * I blocchi di una scheda nuova (09/10), e le loro serie (V157).
 *
 * Luca: «la creazione degli esercizi anche per tutti gli sport deve essere con la stessa grafica di quando inserisco
 * esercizi palestra». Le carte sono quelle degli esercizi (.plan-create-exercise-card) e si comportano uguale: una
 * aperta per volta, «+ Aggiungi blocco» ne apre una nuova in fondo, «Rimuovi blocco» c'e' solo se ne resta un'altra,
 * e il sommario chiuso dice il nome del blocco e la misura mentre si scrive. Dentro, le serie come quelle della palestra: «+ Aggiungi
 * serie» copia l'ultima, la X la toglie (non l'unica). I nomi dei campi li scrive il server; qui si rinumerano dopo un
 * blocco o una serie aggiunti o tolti, dal data-block-field e dal data-set-field di ogni campo. Senza script la scheda
 * nasce con i blocchi e le serie che ci sono, e le serie si aggiungono dalla scheda salvata.
 *
 * E su tutte e due le pagine, la scheda salvata compresa: le pastiglie «Distanza | Tempo» cambiano l'intestazione della
 * prima colonna e svuotano le misure scritte - «1000» metri come tempo sarebbero mille minuti. Si ascolta in cattura, cosi'
 * la scheda salvata, che si salva da sola al cambio, manda le caselle gia' vuote. Lo stesso le pastiglie «Il recupero si
 * misura a» (V179) con le righe di recupero: svuotate, e la parola dentro alla casella vuota dice «secondi» o «metri».
 * La riga di recupero sta nella griglia dopo la X della sua serie: per lo script e' parte della serie, e si copia e si
 * toglie con lei.
 *
 * Dal 26/10 (Luca: «seleziono i primi blocchi lavoro+recupero e duplico 3 volte»), sempre su tutte e due: il tipo scelto
 * passa alla carta (data-block-kind), che ne prende il colore; la spunta di un blocco non salva niente - sulla scheda
 * salvata la porta solo «Duplica», un comando del modulo, e un cambio che arrivasse al modulo lo salverebbe da solo -; e
 * toccarla non apre la carta. Nella creazione «Duplica» lo fa questo script: una copia di ogni carta spuntata, in fondo e
 * nell'ordine delle carte, con i valori scritti (sono proprieta' dei campi, non attributi: una copia del markup non li
 * porterebbe) e i nomi rinumerati; le spunte restano sui blocchi di partenza, cosi' si duplica di nuovo. Tutti o nessuno,
 * come il server: oltre il tetto la frase, e niente copiato. Dal 28/10 «Elimina i blocchi spuntati» toglie le carte
 * spuntate, come «Rimuovi blocco» una per una; tutte spuntate no, una resta, e lo dice la frase.
 * ------------------------------------------------------------------------- */
(function () {
  function rows(list) {
    return Array.prototype.filter.call(list.children, function (row) {
      return row.matches('[data-plan-create-block-row]');
    });
  }

  // Le serie di un blocco, una per numero di riga: ogni riga comincia dal suo data-set-n.
  function setRows(grid) {
    return Array.prototype.filter.call(grid.children, function (cell) {
      return cell.matches('[data-set-n]');
    }).map(function (number) {
      var cells = [number];
      var next = number.nextElementSibling;
      while (next && !next.matches('[data-set-n]')) {
        cells.push(next);
        next = next.nextElementSibling;
      }
      return cells;
    });
  }

  /* One more set of a block, a copy of its last one. */
  function laySet(grid) {
    var all = setRows(grid);
    all[all.length - 1].map(function (cell) { return cell.cloneNode(true); }).forEach(function (copy) {
      grid.appendChild(copy);
    });
  }

  /* The blocks of a card left halfway (28/12, steps.js): as many blocks and sets as it had, before their values are given. */
  document.addEventListener('steps:rows', function (event) {
    var list = event.target.querySelector('[data-plan-create-block-list]');
    var stamp = event.target.querySelector('[data-plan-create-block-template]');
    var wanted = event.detail.blocks;
    if (!list || !stamp || !wanted.length) return;
    while (rows(list).length < wanted.length) list.appendChild(stamp.content.firstElementChild.cloneNode(true));
    rows(list).forEach(function (row, n) {
      if (n >= wanted.length) { row.remove(); return; }
      var grid = row.querySelector('[data-block-set-list]');
      while (setRows(grid).length < wanted[n]) laySet(grid);
      setRows(grid).slice(Math.max(1, wanted[n])).forEach(function (cells) {
        cells.forEach(function (cell) { cell.remove(); });
      });
      row.open = wanted.length === 1;
    });
    renumber(list);
  });

  function renumberSets(grid, base) {
    var all = setRows(grid);
    all.forEach(function (cells, index) {
      cells[0].textContent = String(index + 1);
      cells.forEach(function (cell) {
        var field = cell.getAttribute('data-set-field');
        if (field && base !== null) cell.name = base + 'sets[' + index + '].' + field;
        if (cell.matches('[data-plan-create-remove-set]')) cell.disabled = all.length <= 1;
      });
    });
  }

  function renumber(list) {
    var all = rows(list);
    all.forEach(function (row, index) {
      var base = 'blocks[' + index + '].';
      row.querySelectorAll('[data-block-field]').forEach(function (field) {
        var name = field.getAttribute('data-block-field');
        field.name = base + name;
        if (name === 'kind' || name === 'measure' || name === 'recoveryMeasure' || name === 'id') return;
        var label = field.closest('.planned-field') && field.closest('.planned-field').querySelector('label');
        field.id = name + '-' + index;
        if (label) label.htmlFor = field.id;
      });
      var grid = row.querySelector('[data-block-set-list]');
      if (grid) renumberSets(grid, base);
      var remove = row.querySelector('[data-plan-create-remove-block]');
      if (remove) remove.hidden = all.length <= 1;
    });
    var form = list.closest('form');
    var add = form && form.querySelector('[data-plan-create-add-block]');
    var most = parseInt(list.getAttribute('data-most') || '20', 10);
    if (add) add.disabled = all.length >= most;
  }

  function byTime(row) {
    var time = row.querySelector('[data-block-field="measure"][value="TIME"]');
    return !!(time && time.checked);
  }

  // L'esercizio del catalogo che un blocco nomina (V251), o vuoto. Il campo c'e' in ogni carta, e il foglio di stile lo
  // mostra solo per CrossFit: si guarda la sua regola e non se si vede, perche' in una carta chiusa non si vede niente.
  function exerciseNamedIn(card) {
    var exercise = card.querySelector('[data-block-field="exercise"]');
    if (!exercise || window.getComputedStyle(exercise.parentElement).display === 'none') return '';
    return exercise.value.trim();
  }

  // The title a block of a sport written by hand says (V285, 12/12), or empty: the field is in every card, shown only for
  // «Altro», so its rule is read, as for the exercise.
  function titleToldIn(card) {
    var title = card.querySelector('[data-block-field="title"]');
    if (!title || window.getComputedStyle(title.parentElement).display === 'none') return '';
    return title.value.trim();
  }

  // Il sommario di una carta: il nome - l'esercizio che nomina, la stazione, «Corsa» per un lavoro di Hyrox, «Ripetute» per un lavoro ripetuto,
  // altrimenti il tipo: la regola di BlockFields.titleKey, la stessa del server - e sotto la misura con il passo,
  // «6 × 1000 m · 4:30/km», «4 sessioni» quando le serie non sono uguali, o «da scrivere».
  function summarise(row) {
    var kind = row.querySelector('[data-block-field="kind"]');
    var name = row.querySelector('[data-block-summary-name]');
    var what = row.querySelector('[data-block-summary-what]');
    var grid = row.querySelector('[data-block-set-list]');
    var holder = row.querySelector('.plan-block-fields');
    // Una casella che la stazione non ha non dice niente, anche se c'e' rimasto scritto qualcosa (il salvataggio la butta).
    var gone = { amount: 'no-amount', target: 'no-pace', reps: 'no-reps', kg: 'no-kg' };
    var sets = grid ? setRows(grid).map(function (cells) {
      var value = function (field) {
        if (holder && gone[field] && holder.classList.contains(gone[field])) return '';
        var box = cells.filter(function (cell) { return cell.getAttribute('data-set-field') === field; })[0];
        return box ? box.value.trim() : '';
      };
      return { amount: value('amount'), target: value('target'), recovery: value('recovery'), reps: value('reps'),
               kg: value('kg') };
    }) : [];
    var many = sets.length > 1;
    var station = row.querySelector('[data-block-field="station"]');
    var named = exerciseNamedIn(row);
    var told = titleToldIn(row);
    // Il nome e' quello dell'esercizio (24/11): data-run-label c'e' solo per Hyrox.
    if (name && kind) {
      var run = name.getAttribute('data-run-label');
      name.textContent = told ? told : named ? named
          : station && station.value ? station.options[station.selectedIndex].text
          : run && kind.value === 'WORK' ? run
          : kind.value === 'WORK' && many ? kind.getAttribute('data-repeats-label')
          : kind.options[kind.selectedIndex].text;
    }
    if (!what) return;
    var first = sets[0] || { amount: '', target: '', reps: '', kg: '' };
    var uniform = sets.every(function (set) {
      return set.amount === first.amount && set.target === first.target && set.reps === first.reps && set.kg === first.kg;
    });
    var parts = [];
    if (uniform && first.amount) {
      parts.push((many ? sets.length + ' × ' : '') + first.amount + (byTime(row) ? '' : ' m'));
    } else if (!uniform || (many && first.target)) {
      // Serie diverse, o piu' serie contate a ripetizioni («4 sessioni · 20 × 6 kg»): quante sono.
      parts.push((what.getAttribute('data-sets') || '').replace('99', String(sets.length)));
    }
    // Nell'Hyrox e nell'OCR la riga dice i metri o il tempo, e il passo no (03/12, «solo le righe [...] m o tempo»).
    if (uniform && first.target && !what.hasAttribute('data-no-pace')) parts.push(first.target);
    // Le ripetizioni e i chili (V272), come BlockFields.load: «50 × 6 kg», «20 rip.», «152 kg».
    var fields = row.querySelector('.plan-block-fields');
    if (uniform && fields && fields.classList.contains('takes-load') && (first.reps || first.kg)) {
      var kilos = first.kg ? first.kg + ' kg' : '';
      parts.push(first.reps ? first.reps + (kilos ? ' × ' + kilos : ' rip.') : kilos);
    }
    what.textContent = parts.length ? parts.join(' · ') : what.getAttribute('data-empty') || '';
  }

  document.addEventListener('toggle', function (event) {
    var row = event.target;
    if (!row.matches || !row.matches('[data-plan-create-block-row]') || !row.open) return;
    window.myonoTieniFermo(row, function () {
      rows(row.parentElement).forEach(function (other) {
        if (other !== row) other.open = false;
      });
    });
  }, true);

  // «Distanza | Tempo»: l'intestazione e le etichette della prima colonna, e le misure scritte se ne vanno.
  document.addEventListener('change', function (event) {
    var pill = event.target;
    if (!pill.matches || !pill.matches('[data-block-field="measure"]') || !pill.checked) return;
    var fields = pill.closest('.plan-block-fields');
    var head = fields && fields.querySelector('[data-set-amount-head]');
    if (!head) return;
    var label = head.getAttribute(pill.value === 'TIME' ? 'data-time-label' : 'data-distance-label');
    head.textContent = label;
    fields.querySelectorAll('[data-set-field="amount"]').forEach(function (box) {
      box.value = '';
      box.setAttribute('aria-label', label);
    });
  }, true);

  // «Il recupero si misura a»: i recuperi scritti se ne vanno - «90» secondi come metri sarebbero un'altra cosa -, e la
  // parola nella casella vuota dice l'unita'.
  document.addEventListener('change', function (event) {
    var pill = event.target;
    if (!pill.matches || !pill.matches('[data-block-field="recoveryMeasure"]') || !pill.checked) return;
    var fields = pill.closest('.plan-block-fields');
    var pills = pill.closest('.plan-rec-measure');
    if (!fields || !pills) return;
    var word = pills.getAttribute(pill.value === 'DISTANCE' ? 'data-distance-placeholder' : 'data-time-placeholder');
    fields.querySelectorAll('[data-set-field="recovery"]').forEach(function (box) {
      box.value = '';
      box.placeholder = word || '';
    });
  }, true);

  // Le ripetizioni e i chili (V272): la riga «Rip/kg» c'è nei blocchi che li prendono - una stazione con un carico (l'opzione
  // porta data-takes-load) o un esercizio scritto - la regola di TrainingPlanBlock.takesLoad. Prima del sommario, che la
  // guarda; anche sulla scheda salvata, che non ha carte della creazione.
  // Dal 03/12 anche le caselle che la stazione non ha (data-missing sull'opzione, BlockRow.missingFieldsOf): «no-pace»,
  // «no-reps», «has-station»... Sulla scheda salvata di Hyrox la tendina della stazione e' il titolo della carta, fuori dai
  // campi: si cerca nella carta.
  var MISSING = ['has-station', 'has-exercise', 'single-row', 'three-numbers', 'no-amount', 'no-pace', 'no-reps', 'no-kg'];

  function markLoad(card) {
    var fields = card.querySelector('.plan-block-fields');
    if (!fields) return;
    var station = card.querySelector('[data-block-field="station"]');
    var chosen = station && station.selectedIndex >= 0 ? station.options[station.selectedIndex] : null;
    var exercise = fields.querySelector('[data-block-field="exercise"]');
    var named = exercise && window.getComputedStyle(exercise.parentElement).display !== 'none' && exercise.value.trim();
    var missing = chosen && chosen.value ? (chosen.getAttribute('data-missing') || '').split(' ') : [];
    // Un esercizio scritto (CrossFit, OCR, l'Hyrox fuori dalle stazioni): le classi di BlockRow.exerciseFields, con i numeri
    // che il blocco dice (e ripetizioni e chili se non ne dice nessuno). La stessa regola: chi cambia una cambia l'altra.
    if (!(chosen && chosen.value) && named) {
      var said = function (field) {
        return Array.prototype.some.call(fields.querySelectorAll('[data-set-field="' + field + '"]'), function (box) {
          return box.value.trim() !== '';
        });
      };
      var amount = said('amount');
      var reps = said('reps');
      var kilos = said('kg');
      if (!amount && !reps && !kilos) {
        reps = true;
        kilos = true;
      }
      missing = ['has-exercise', 'single-row', 'no-pace'];
      if (amount && reps && kilos) missing.push('three-numbers');
      if (!amount) missing.push('no-amount');
      if (!reps) missing.push('no-reps');
      if (!kilos) missing.push('no-kg');
    }
    MISSING.forEach(function (name) { fields.classList.toggle(name, missing.indexOf(name) >= 0); });
    var takes = chosen && chosen.value ? chosen.hasAttribute('data-takes-load') : !!named;
    fields.classList.toggle('takes-load', takes);
    // Un blocco di corsa (BlockRow.runs): niente stazione e niente esercizio, a metri o a tempo. «Nascondi blocchi di corsa»
    // lo toglie dalla vista.
    card.toggleAttribute('data-run-block', !(chosen && chosen.value) && !named);
    markThumb(card, chosen && chosen.value ? chosen.getAttribute('data-exercise-id') || '' : null, !!named);
  }

  // La miniatura della riga (03/12): la stazione mostra il suo esercizio, chiesto a /esercizi/miniatura come le carte della
  // palestra; un nome scritto il manubrio (l'id non lo sa la pagina); niente, la sagoma della corsa. Una risposta arrivata
  // dopo un altro cambio non scrive sopra a quella giusta.
  function markThumb(card, stationId, named) {
    var box = card.querySelector('[data-block-thumb]');
    if (!box) return;
    var photo = box.querySelector('[data-block-thumb-photo]');
    var run = box.querySelector('[data-block-thumb-run]');
    var id = stationId !== null ? stationId : named ? '' : null;
    if (id === null) {
      box.setAttribute('data-block-thumb-id', '-');
      photo.hidden = true;
      run.hidden = false;
      return;
    }
    if (box.getAttribute('data-block-thumb-id') === id && !photo.hidden) return;
    box.setAttribute('data-block-thumb-id', id);
    fetch('/esercizi/miniatura?id=' + encodeURIComponent(id), { credentials: 'same-origin' })
      .then(function (answer) { return answer.ok ? answer.text() : null; })
      .then(function (html) {
        if (html === null || box.getAttribute('data-block-thumb-id') !== id) return;
        photo.innerHTML = html;
        photo.hidden = false;
        run.hidden = true;
      })
      .catch(function () { /* resta quella di prima: il nome conta, la foto e' un aiuto */ });
  }

  ['input', 'change'].forEach(function (type) {
    document.addEventListener(type, function (event) {
      var target = event.target;
      if (target.matches && target.matches('[data-block-field="station"], [data-block-field="exercise"]')) {
        var card = target.closest('[data-plan-create-block-row]');
        if (card) markLoad(card);
      }
      var row = target.closest && target.closest('[data-plan-create-block-row]');
      if (row) summarise(row);
    });
  });

  // Un blocco trascinato al suo posto nuovo (04/12, «Trascinare blocchi ed esercizi»): i nomi dei campi seguono l'ordine.
  document.addEventListener('plan-rows-moved', function (event) {
    if (event.target.matches && event.target.matches('[data-plan-create-block-list]')) renumber(event.target);
  });

  // «Nascondi blocchi di corsa» / «Rimetti blocchi di corsa» (04/12): la classe hides-runs sull'elenco dei blocchi, e la
  // frase del bottone dall'altra.
  document.addEventListener('click', function (event) {
    var toggle = event.target.closest && event.target.closest('[data-plan-runs]');
    if (!toggle) return;
    var form = toggle.closest('form') || document;
    var list = form.querySelector('[data-plan-create-block-list], [data-block-list]');
    if (!list) return;
    var hiding = list.classList.toggle('hides-runs');
    toggle.textContent = toggle.getAttribute(hiding ? 'data-show-label' : 'data-hide-label');
  });

  // «Fatto» e «Annulla» del blocco aperto (04/12): la vista stretta resta, un blocco aperto alla volta (il «toggle» qui
  // sopra chiude gli altri). All'apertura si tiene da parte una copia della carta con i valori scritti; «Annulla» la rimette
  // al posto della carta, chiusa, «Fatto» chiude e basta. Niente va al server.
  var asOpened = new WeakMap();

  function withValues(card) {
    var copy = card.cloneNode(true);
    var from = card.querySelectorAll('input, select, textarea');
    var to = copy.querySelectorAll('input, select, textarea');
    from.forEach(function (field, i) {
      if (field.type === 'checkbox' || field.type === 'radio') to[i].checked = field.checked;
      else if (field.tagName === 'SELECT') to[i].selectedIndex = field.selectedIndex;
      else to[i].value = field.value;
    });
    return copy;
  }

  document.addEventListener('toggle', function (event) {
    var row = event.target;
    if (row.matches && row.matches('[data-plan-create-block-row]') && row.open) asOpened.set(row, withValues(row));
  }, true);

  document.addEventListener('click', function (event) {
    var done = event.target.closest && event.target.closest('[data-block-done]');
    var undo = event.target.closest && event.target.closest('[data-block-undo]');
    if (!done && !undo) return;
    var row = (done || undo).closest('[data-plan-create-block-row]');
    if (!row) return;
    var kept = undo ? asOpened.get(row) : null;
    if (!kept) {
      row.open = false;
      return;
    }
    var list = row.parentElement;
    kept.open = false;
    row.replaceWith(kept);
    renumber(list);
    summarise(kept);
  });

  // Il tipo scelto passa alla carta: il colore lo decide il foglio di stile da data-block-kind.
  document.addEventListener('change', function (event) {
    var kind = event.target;
    if (!kind.matches || !kind.matches('[data-block-field="kind"]')) return;
    var card = kind.closest('[data-block-kind]');
    if (card) card.setAttribute('data-block-kind', kind.value);
  });

  // La spunta non arriva al modulo: sulla scheda salvata, in bozza, farebbe uscire «Salva modifiche» per niente.
  document.addEventListener('change', function (event) {
    if (event.target.matches && event.target.matches('[data-block-pick]')) event.stopPropagation();
  }, true);

  // Nel sommario della carta la spunta e' sua: il tocco non apre e non chiude la carta.
  document.addEventListener('click', function (event) {
    var pick = event.target.closest && event.target.closest('.plan-block-pick');
    if (!pick || !pick.closest('summary')) return;
    event.stopPropagation();
    if (event.target === pick) {
      event.preventDefault();
      var box = pick.querySelector('[data-block-pick]');
      if (box) {
        box.checked = !box.checked;
        box.dispatchEvent(new Event('change', { bubbles: true }));
      }
    }
  }, true);

  // Una carta copiata con i valori scritti: i campi della copia senza nome finche' renumber non li rinomina, cosi' le
  // pastiglie della copia non tolgono la scelta a quelle della carta di partenza (stesso nome, stesso gruppo).
  function copyOf(card) {
    var copy = card.cloneNode(true);
    var from = card.querySelectorAll('input, select, textarea');
    var to = copy.querySelectorAll('input, select, textarea');
    Array.prototype.forEach.call(to, function (field, index) {
      var original = from[index];
      field.removeAttribute('name');
      field.removeAttribute('id');
      if (field.matches('[data-block-pick]')) {
        field.checked = false;
      } else if (field.type === 'checkbox' || field.type === 'radio') {
        field.checked = original.checked;
      } else {
        field.value = original.value;
      }
    });
    // La copia di un blocco salvato è un blocco nuovo: senza l'id di quello di partenza (04/12).
    copy.querySelectorAll('[data-block-field="id"]').forEach(function (id) { id.remove(); });
    copy.open = false;
    return copy;
  }

  document.addEventListener('click', function (event) {
    var button = event.target.closest && event.target.closest('[data-block-duplicate]');
    if (!button || button.type === 'submit') return;
    event.preventDefault();
    var form = button.closest('form');
    var list = form && form.querySelector('[data-plan-create-block-list]');
    if (!list) return;
    var picked = rows(list).filter(function (row) {
      var box = row.querySelector('[data-block-pick]');
      return box && box.checked;
    });
    var most = parseInt(list.getAttribute('data-most') || '20', 10);
    var full = form.querySelector('[data-block-duplicate-full]');
    if (full) full.hidden = rows(list).length + picked.length <= most;
    if (!picked.length || rows(list).length + picked.length > most) return;
    picked.map(copyOf).forEach(function (copy) { list.appendChild(copy); });
    renumber(list);
  });

  document.addEventListener('click', function (event) {
    var button = event.target.closest && event.target.closest('[data-block-delete-picked]');
    if (!button || button.type === 'submit') return;
    event.preventDefault();
    var form = button.closest('form');
    var list = form && form.querySelector('[data-plan-create-block-list]');
    if (!list) return;
    var all = rows(list);
    var picked = all.filter(function (row) {
      var box = row.querySelector('[data-block-pick]');
      return box && box.checked;
    });
    var keepOne = form.querySelector('[data-block-keep-one]');
    if (keepOne) keepOne.hidden = picked.length < all.length;
    if (!picked.length || picked.length >= all.length) return;
    picked.forEach(function (row) { row.remove(); });
    renumber(list);
  });

  document.addEventListener('click', function (event) {
    var addSet = event.target.closest && event.target.closest('[data-plan-create-add-set]');
    var removeSet = event.target.closest && event.target.closest('[data-plan-create-remove-set]');
    if (addSet || removeSet) {
      event.preventDefault();
      var fields = (addSet || removeSet).closest('.plan-block-fields');
      var grid = fields && fields.querySelector('[data-block-set-list]');
      if (!grid) return;
      var all = setRows(grid);
      if (removeSet) {
        if (all.length <= 1) return;
        all.filter(function (cells) { return cells.indexOf(removeSet) >= 0; })[0]
            .forEach(function (cell) { cell.remove(); });
      } else {
        var most = parseInt(addSet.getAttribute('data-most') || '50', 10);
        if (all.length >= most) return;
        laySet(grid);
      }
      var row = grid.closest('[data-plan-create-block-row]');
      var list = row && row.parentElement;
      if (list) renumber(list);
      if (row) summarise(row);
      return;
    }
    var add = event.target.closest && event.target.closest('[data-plan-create-add-block]');
    var remove = event.target.closest && event.target.closest('[data-plan-create-remove-block]');
    if (!add && !remove) return;
    event.preventDefault();
    if (remove) {
      var block = remove.closest('[data-plan-create-block-row]');
      var from = block.parentElement;
      block.remove();
      renumber(from);
      return;
    }
    var form = add.closest('form');
    var blocks = form.querySelector('[data-plan-create-block-list]');
    var stamp = form.querySelector('[data-plan-create-block-template]');
    if (!blocks || !stamp) return;
    var most = parseInt(blocks.getAttribute('data-most') || '20', 10);
    if (rows(blocks).length >= most) return;
    var fresh = stamp.content.firstElementChild.cloneNode(true);
    rows(blocks).forEach(function (other) { other.open = false; });
    blocks.appendChild(fresh);
    renumber(blocks);
    fresh.open = true;
    var first = fresh.querySelector('[data-set-field="amount"]');
    if (first) first.focus();
  });
})();


/* ---------------------------------------------------------------------------
 * A gym card at a time (04/12, Luca: «E scheda palestra a righe strette").
 *
 * On a saved gym schedule every exercise card is a fold ([data-plan-read-fold]): closed it is the compact row, open it is the
 * card that saves itself as before. Opening one closes the open one, keeping the tapped row still under the finger
 * (myonoTieniFermo). An address pointing at an exercise (#exercise-<id>: after «Sostituisci», an added exercise) opens it.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  document.addEventListener('toggle', function (event) {
    var fold = event.target;
    if (!fold.matches || !fold.matches('[data-plan-read-fold]')) return;
    var card = fold.closest('.plan-read-item');
    if (card) card.classList.toggle('is-open', fold.open);
    if (!fold.open) return;
    var list = fold.closest('.plan-read-list');
    if (!list) return;
    window.myonoTieniFermo(fold, function () {
      list.querySelectorAll('[data-plan-read-fold][open]').forEach(function (other) {
        if (other !== fold) other.open = false;
      });
    });
  }, true);

  function openTheAddressed() {
    var id = window.location.hash.replace(/^#/, '');
    if (!/^exercise-[0-9a-f-]{36}$/.test(id)) return;
    var card = document.getElementById(id);
    var fold = card && card.querySelector('[data-plan-read-fold]');
    if (fold) fold.open = true;
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', openTheAddressed);
  else openTheAddressed();
})();

/* ---------------------------------------------------------------------------
 * Una scheda in bozza (04/12, form[data-draft]).
 *
 * Luca: «il blocco si può modificare [...] e un bottone "salva modifiche" che appare solo quando si modifica qualcosa,
 * salvando deve chiedere se crearne una nuova con le modifiche o applicare le modifiche a quella». La scheda salvata non
 * si salva più da sola: «Salva modifiche» in sovraimpressione (save-bar :: floating) compare al primo cambio di un campo -
 * lo fa il modulo «The floating save changes» - e anche dopo un comando dello script che non tocca un campo (una serie o
 * un blocco aggiunto, tolto, copiato, rimesso com'era): lì lo dice l'osservatore dell'elenco, con lo stesso evento di un
 * campo. Il suo bottone, e l'Invio in un campo, non mandano il modulo: aprono il foglio della scelta, i cui due bottoni
 * («Applica a…», «Crea…») sono gli unici invii che passano. Con qualcosa in sospeso, lasciare la pagina chiede conferma; un
 * rifiuto del server torna con la barra già fuori (data-draft-dirty).
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var leaving = false;

  function edited(form) {
    var field = form.querySelector('textarea, input:not([type="hidden"])');
    if (field) field.dispatchEvent(new Event('input', { bubbles: true }));
  }

  function choiceOf() {
    return document.querySelector('dialog#blocks-save-choice');
  }

  function start() {
    var form = document.querySelector('form[data-draft]');
    if (!form) return;
    // I blocchi, e dal 04/12 gli esercizi della palestra (DA-FARE §120): un comando dello script che non tocca un campo.
    var list = form.querySelector('[data-plan-create-block-list], [data-plan-create-exercise-list]');
    // Solo una carta o una serie che arriva o se ne va: il sommario che si riscrive mentre si scrive è anche lui un cambio
    // dell'elenco, e lo provoca proprio l'evento di edited() - il primo campo modificato della palestra fermava la pagina in
    // un giro senza fine (04/12, visto con il dito).
    var ROWS = '[data-plan-create-block-row], [data-plan-create-exercise-row], [data-plan-create-set-row], [data-set-n]';
    function isRow(node) {
      return node.nodeType === 1 && (node.matches(ROWS) || !!node.querySelector(ROWS));
    }
    if (list && window.MutationObserver) {
      new MutationObserver(function (changes) {
        var rows = changes.some(function (change) {
          return Array.prototype.some.call(change.addedNodes, isRow) || Array.prototype.some.call(change.removedNodes, isRow);
        });
        if (rows) edited(form);
      }).observe(list, { childList: true, subtree: true });
    }
    if (form.hasAttribute('data-draft-dirty')) edited(form);
    // «Annulla» della barra ricarica la pagina per rimetterla com'era: non è un'uscita da confermare.
    document.addEventListener('click', function (event) {
      if (event.target.closest && event.target.closest('[data-discard]')) leaving = true;
    }, true);

    document.addEventListener('click', function (event) {
      var save = event.target.closest && event.target.closest('.save-float button[type="submit"]');
      if (!save || save.getAttribute('form') !== form.id) return;
      var choice = choiceOf();
      if (!choice) return;
      event.preventDefault();
      choice.showModal();
    }, true);

    // Un campo sbagliato ferma l'invio scelto nel foglio: il foglio, modale, si chiude, o resta sopra alla frase e al campo
    // che la validazione di casa apre (04/12, 5000 kg con «Applica a questa»: il foglio aperto, e sotto niente da vedere).
    document.addEventListener('click', function (event) {
      var choice = choiceOf();
      var button = event.target.closest && event.target.closest('button[type="submit"]');
      if (!choice || !button || !choice.contains(button) || button.getAttribute('form') !== form.id) return;
      if (window.myonoRefuses && window.myonoRefuses(form, button)) choice.close();
    }, true);

    form.addEventListener('submit', function (event) {
      var choice = choiceOf();
      var chosen = event.submitter && choice && choice.contains(event.submitter);
      if (choice && !chosen) {
        event.preventDefault();
        choice.showModal();
        return;
      }
      leaving = true;
    });

    window.addEventListener('beforeunload', function (event) {
      var bar = document.querySelector('.save-float[data-watch="' + form.id + '"]');
      if (leaving || !bar || bar.hidden) return;
      event.preventDefault();
      event.returnValue = '';
    });
  }

  if (document.readyState === 'complete') start();
  else window.addEventListener('load', start);
})();

/* ---------------------------------------------------------------------------
 * Il foglio del trend carichi: si apre quando arriva, e se ne va quando si chiude.
 *
 * Stessa strada della cartolina: il foglio non sta nel markup della pagina - otto esercizi
 * vorrebbero dire otto fogli per l'unico che forse verra' aperto - ma arriva dentro #trend-slot e
 * si apre da se'.
 *
 * SI TOGLIE DAL DOCUMENTO quando si chiude, e non basta close(): un <dialog> chiuso resta nel DOM,
 * e la volta dopo lo slot ne conterrebbe due - il secondo sotto il primo, e i comandi agganciati a
 * quello vecchio. Lo stesso motivo per cui lo fa la cartolina.
 *
 * L'evento 'close' non rimbalza, quindi si ascolta in fase di cattura: e' la stessa ragione per cui
 * 'toggle' si ascolta cosi'.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  function slot() {
    return document.getElementById('trend-slot');
  }

  document.body.addEventListener('htmx:afterSwap', function (event) {
    if (!event.target || event.target.id !== 'trend-slot') return;
    var foglio = event.target.querySelector('[data-trend-sheet]');
    if (!foglio) return;
    if (typeof foglio.showModal === 'function') foglio.showModal();
    else foglio.setAttribute('open', '');
  });

  document.addEventListener('click', function (event) {
    if (!event.target.closest) return;
    var chiudi = event.target.closest('[data-trend-close]');
    if (!chiudi) return;
    var foglio = chiudi.closest('[data-trend-sheet]');
    if (!foglio) return;
    if (typeof foglio.close === 'function') foglio.close();
    else foglio.removeAttribute('open');
  });

  // Un modulo del foglio che parte con HTMX (data-sheet-closes-after) lo chiude a risposta arrivata: «Sostituisci per
  // oggi» ridisegna la carta nella pagina e il foglio, che sta in #trend-slot e non nella carta, resterebbe aperto
  // sopra. Solo se la richiesta e' riuscita: un errore lascia il foglio, e con lui quello che si era scelto.
  document.body.addEventListener('htmx:afterRequest', function (event) {
    var modulo = event.target;
    if (!modulo || !modulo.matches || !modulo.matches('[data-sheet-closes-after]')) return;
    if (!event.detail || !event.detail.successful) return;
    var foglio = modulo.closest('[data-trend-sheet]');
    if (!foglio) return;
    if (typeof foglio.close === 'function') foglio.close();
    else foglio.removeAttribute('open');
  });

  document.addEventListener('close', function (event) {
    var foglio = event.target;
    if (!foglio || !foglio.matches || !foglio.matches('[data-trend-sheet]')) return;
    var dove = slot();
    if (dove) dove.innerHTML = '';
  }, true);
})();

/* ---------------------------------------------------------------------------
 * Il campo del numero cambia con l'area del record.
 *
 * "Selezionando corsa deve esserci un form apposta: 'il numero' non vuol dire niente, con
 * discipline di velocita' deve chiedere 'il tuo tempo' e tre sezioni apposite h:m:s." E per la
 * palestra, "il numero deve essere il carico".
 *
 * QUALE CAMPO LO DICE L'OPZIONE, non questo script: ogni <option> si porta dietro
 * data-measure, scritto dal server da RecordArea.measure(). La regola - Hyrox e' un tempo perche'
 * le stazioni sono statiche, la palestra un carico, il nuoto una distanza - sta in un posto solo,
 * e un elenco qui dentro sarebbe il secondo, cioe' quello che diverge.
 *
 * NASCONDE, NON TOGLIE. I tre gruppi restano nel markup: senza script si vedono tutti e tre e il
 * modulo funziona lo stesso, perche' il server prende solo quello che l'area prevede. Un campo che
 * esiste solo con lo script e' un campo che non esiste.
 *
 * E svuota quello che nasconde: un carico battuto, poi l'area cambiata in "corsa", sarebbe un
 * numero che parte insieme a un tempo e che il server dovrebbe decidere di ignorare. Meglio che non
 * parta.
 * ------------------------------------------------------------------------ */
(function () {
  "use strict";

  function mostra(select) {
    var scelta = select.options[select.selectedIndex];
    var misura = scelta ? scelta.dataset.measure : null;
    var modulo = select.closest('form');
    if (!modulo || !misura) {
      return;
    }
    var nomi = scelta.dataset.labels;
    modulo.querySelectorAll('[data-record-measure]').forEach(function (gruppo) {
      var suo = gruppo.dataset.recordMeasure === misura;
      gruppo.hidden = !suo;
      if (!suo) {
        gruppo.querySelectorAll('input').forEach(function (campo) { campo.value = ''; });
      }
    });
    // E come si chiama: un elenco chiuso dove c'e' (le cinque distanze della corsa), una casella
    // di testo dove il nome e' un nome. Lo dice l'opzione, non questo script.
    modulo.querySelectorAll('[data-record-labels]').forEach(function (gruppo) {
      gruppo.hidden = gruppo.dataset.recordLabels !== nomi;
    });
    // In palestra il nome e' un esercizio: il menu a tendina del catalogo si accende sulla casella (05/10). Lo dice
    // l'opzione (data-catalog, RecordArea.namesAnExercise), come la misura.
    modulo.querySelectorAll('input[data-record-label]').forEach(function (campo) {
      campo.toggleAttribute('data-catalog-field', scelta.dataset.catalog === 'true');
    });
  }

  function accendi() {
    document.querySelectorAll('select[data-record-area]').forEach(function (select) {
      mostra(select);
    });
  }

  accendi();
  document.body.addEventListener('htmx:afterSwap', accendi);
  document.addEventListener('change', function (event) {
    if (event.target.matches && event.target.matches('select[data-record-area]')) {
      mostra(event.target);
    }
  });
})();

/* ---------------------------------------------------------------------------
 * Lo schermo acceso per tutta la scheda in esecuzione.
 *
 * Luca, 02/11: «Durante il riposo l'app non deve mai andare in standby e il telefono non deve calare luminosità e bloccarsi
 * autonomamente», e subito dopo: «deve rimanere acceso sempre durante la scheda di esecuzione, non solo nel riposo». In
 * palestra il telefono sta sul pavimento o sulla panca: a schermo spento non si vedono il recupero ne' la serie dopo.
 * Finche' la pagina ha la testata di una seduta che corre (`.session-top .session-counter[data-session-running]`, il
 * tracker: non la carta «in corso» della home, che porta lo stesso segno), lo schermo resta acceso per la strada di casa
 * (myonoSchermoAcceso: nell'app il pezzo nativo, nel browser il Wake Lock); «Termina» rimpiazza il tracker con il
 * riepilogo e lo lascia. Il browser toglie il Wake Lock quando la pagina va dietro: tornando, si richiede.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";
  if (typeof window.myonoSchermoAcceso !== 'function') {
    return;
  }
  var acceso = false;
  function guarda() {
    var corre = !!document.querySelector('.session-top .session-counter[data-session-running]');
    if (corre !== acceso) {
      acceso = corre;
      window.myonoSchermoAcceso(corre);
    }
  }
  guarda();
  document.body.addEventListener('htmx:afterSwap', guarda);
  window.myonoPagina.quando(guarda);
  document.addEventListener('visibilitychange', function () {
    if (document.visibilityState === 'visible' && acceso) {
      window.myonoSchermoAcceso(true);
    }
  });
})();

/* ---------------------------------------------------------------------------
 * A tick answers the finger, not the network.
 *
 * Davide, 29/12, with a video of an exercise done one leg at a time: «non deve ricaricare con le esecuzioni unilaterali». Every
 * tick sends the form and gets the whole card back, half a second later in the gym and three on a bad day: in the meantime the
 * card faded, and a second tap was lost. So the tick (and its row, when the set is done) is painted at the tap, as the server
 * will send it back; the card does not fade (`is-ticking`, app.css); and a tick tapped while the card is on its way waits and
 * leaves right after it, which is how «left, right» is tapped. In flight a tap only completes: a double tap on a whole tick
 * must not empty it. A request that fails puts everything back as it was.
 *
 * What the tap did - `half`, `done` or `undone` - is told with `set-ticked` on the button: the rest listens to that. It comes
 * before the rest in this file because it stops a tap that does nothing. A tick that the validation refuses does not leave, and
 * is not painted either (26/09, J2: the rest started over a refused tick).
 * ------------------------------------------------------------------------ */
(function () {
  "use strict";

  var painted = [];   // the ticks in flight, with what they looked like before
  var waiting = [];   // the ticks tapped while the card was on its way: { value, tick }

  /* The cells of the set, from its number to the tick; only the tick itself in a workout of blocks. */
  function rowOf(tick) {
    var row = [tick];
    if (!tick.closest('.session-grid-kg')) return row;
    for (var cell = tick.previousElementSibling; cell && !cell.matches('.plan-tick, .session-grid-h'); cell = cell.previousElementSibling) {
      row.push(cell);
    }
    return row;
  }

  function paint(tick) {
    var was = tick.getAttribute('aria-pressed');
    var halves = Array.prototype.slice.call(tick.querySelectorAll('.plan-tick-half'));
    var row = rowOf(tick);
    painted.push({
      tick: tick,
      was: was,
      classes: row.concat(halves).map(function (one) { return [one, one.getAttribute('class')]; })
    });
    var outcome = was === 'true' ? 'undone' : (halves.length && was === 'false' ? 'half' : 'done');
    var full = outcome === 'undone' ? 0 : (outcome === 'half' ? 1 : halves.length);
    tick.setAttribute('aria-pressed', outcome === 'half' ? 'mixed' : String(outcome === 'done'));
    halves.forEach(function (half, n) { half.classList.toggle('is-full', n < full); });
    if (outcome !== 'half' && row.length > 1) {
      row.forEach(function (cell) {
        cell.classList.toggle('is-done', outcome === 'done');
        cell.classList.remove('is-later');
        cell.classList.toggle('is-now', outcome === 'undone');
      });
    }
    return outcome;
  }

  function putBack() {
    painted.reverse().forEach(function (one) {
      one.tick.setAttribute('aria-pressed', one.was);
      one.classes.forEach(function (pair) { pair[0].setAttribute('class', pair[1]); });
    });
    painted = [];
    waiting = [];
  }

  function answer(tick) {
    var outcome = paint(tick);
    if (outcome !== 'undone') {
      tick.classList.add('is-just-ticked');
      window.setTimeout(function () { tick.classList.remove('is-just-ticked'); }, 600);
    }
    tick.dispatchEvent(new CustomEvent('set-ticked', { bubbles: true, detail: { outcome: outcome } }));
  }

  // In capture, and only looking: the submit goes on to htmx, which sends it.
  document.addEventListener('submit', function (event) {
    var tick = event.submitter;
    if (!tick || !tick.matches || !tick.matches('button[name="toggle"]') || !tick.form) return;
    if (window.myonoRefuses && window.myonoRefuses(tick.form, tick)) return;
    if (tick.form.classList.contains('htmx-request')) {
      event.preventDefault();
      event.stopImmediatePropagation();
      if (tick.getAttribute('aria-pressed') === 'true') return;
      waiting.push({ value: tick.value, tick: tick });
      answer(tick);
      return;
    }
    tick.form.classList.add('is-ticking');
    // One that waited was painted and told at its tap.
    if (tick.hasAttribute('data-tick-waited')) return;
    answer(tick);
  }, true);

  // The card is back, without the taps that came after it left: they are painted on the new one before it is seen.
  document.addEventListener('htmx:afterSwap', function () {
    painted = painted.filter(function (one) { return one.tick.isConnected; });
    waiting = waiting.filter(function (one) {
      if (one.tick.isConnected) return true;
      one.tick = Array.prototype.find.call(document.querySelectorAll('button[name="toggle"]'), function (tick) {
        return tick.value === one.value;
      });
      if (!one.tick || one.tick.disabled || one.tick.getAttribute('aria-pressed') === 'true') return false;
      paint(one.tick);
      return true;
    });
  });

  // And they leave when htmx has taken the new card in.
  document.addEventListener('htmx:afterSettle', function () {
    var next = waiting[0];
    if (!next || !next.tick.isConnected || next.tick.form.classList.contains('htmx-request')) return;
    waiting.shift();
    next.tick.setAttribute('data-tick-waited', '');
    next.tick.form.requestSubmit(next.tick);
  });

  // htmx names the button of a click, and nobody clicked this one: without its name the save would tick nothing.
  document.addEventListener('htmx:configRequest', function (event) {
    var form = event.detail.elt;
    var tick = form.matches && form.matches('form') ? form.querySelector('[data-tick-waited]') : null;
    if (!tick) return;
    tick.removeAttribute('data-tick-waited');
    event.detail.parameters[tick.name] = tick.value;
  });

  /** For who would reload the page: a tick that waits has not left yet. */
  window.myonoTicksWaiting = function () { return waiting.length > 0; };

  document.addEventListener('htmx:afterRequest', function (event) {
    var form = event.detail && event.detail.elt;
    // Also the other buttons of the form («Aggiungi serie»), when a tick waits for them.
    if (!form || !form.classList || !(form.classList.contains('is-ticking')
        || waiting.some(function (one) { return one.tick.form === form; }))) return;
    form.classList.remove('is-ticking');
    if (!event.detail.successful) putBack();
  });
})();

/* ---------------------------------------------------------------------------
 * A workout open while Myono is released.
 *
 * Davide, 29/12, one minute after a release and an hour into a workout: «Guarda che merda», on the new card of an exercise in the
 * style sheet of before, its commands scattered. The page of a workout stays open for the whole of it, and every tick brings back
 * a card written by the server of now. So every answer to htmx says which app.css and app.js go with it (`X-Page-Files`,
 * PageFilesInterceptor), and when they are not the ones of this page the workout is reloaded instead of taking the card in. What
 * was tapped is saved, the fields save themselves, and the rest goes on from its instant (localStorage). Home, Calendar and Chat
 * already did it going from one to the other (`releaseOf`, 03/12).
 *
 * NEVER OVER SOMETHING A RELOAD WOULD LOSE: a sheet open, another request in flight, a tick that waits, a text not sent yet. Then
 * the card is taken as it is, and the next save tries again. Not on «Termina» either: its answer is the end of the workout, which
 * is seen once. And once per release, or a page kept by a cache would reload for ever.
 * ------------------------------------------------------------------------ */
(function () {
  "use strict";

  var RELOADED = 'myonoReleased';
  var WRITTEN = 'input:not([type="checkbox"]):not([type="radio"]):not([type="hidden"]):not([type="file"]), textarea';

  function pathOf(element, attribute) {
    return element ? new URL(element.getAttribute(attribute), window.location.href).pathname : '';
  }

  /** The style sheet and the script a page is dressed in: their addresses, with the fingerprints of their content. */
  window.myonoPageFiles = function (root) {
    return pathOf(root.querySelector('link[rel="stylesheet"][href*="/css/app"]'), 'href') + ' '
        + pathOf(root.querySelector('script[src*="/js/app"]'), 'src');
  };

  /**
   * Whether a reload would lose something that is not in the request that just came back. `sender` is who asked
   * (`requestConfig.elt`), never `detail.elt`: that is the card the answer goes to, and it holds the text not sent yet.
   */
  function somethingToLose(sender) {
    var apart = function (one) { return one !== sender && !sender.contains(one) && !one.contains(sender); };
    var menu = document.getElementById('menu-toggle');
    return !!document.querySelector('dialog[open]') || !!(menu && menu.checked)
        || !!(window.myonoTicksWaiting && window.myonoTicksWaiting())
        || Array.prototype.some.call(document.querySelectorAll('.htmx-request'), apart)
        || Array.prototype.some.call(document.querySelectorAll(WRITTEN), function (field) {
          // A field with a save of its own is sent when it is left. The one the finger just entered keeps its keyboard.
          return apart(field) && (field === document.activeElement
              || !field.hasAttribute('hx-post') && field.value !== field.defaultValue);
        });
  }

  document.addEventListener('htmx:beforeSwap', function (event) {
    var detail = event.detail || {};
    var theirs = detail.xhr && detail.xhr.getResponseHeader ? detail.xhr.getResponseHeader('X-Page-Files') : null;
    if (!theirs || theirs === window.myonoPageFiles(document)
        || !document.querySelector('.session-top .session-counter[data-session-running]')) return;
    var asked = detail.requestConfig || {};
    if (!asked.elt || detail.xhr.status !== 200 || asked.verb === 'get' || /\/finish$/.test(asked.path || '')) return;
    if (somethingToLose(asked.elt)) return;
    try {
      if (window.sessionStorage.getItem(RELOADED) === theirs) return;
      window.sessionStorage.setItem(RELOADED, theirs);
    } catch (noMemory) {
      return;
    }
    detail.shouldSwap = false;
    window.location.reload();
  });
})();

/* ---------------------------------------------------------------------------
 * Il recupero parte da solo quando spunti la serie.
 *
 * "Farei partire un mini timer quando spunti la check, dopo 3/5 secondi, con tempo di recupero
 * segnato per quella riga - ovviamente puoi stoppare. Perche' altrimenti devo vedere timer sopra,
 * scomodo, o usare altro."
 *
 * IL NUMERO NON SI BATTE: il recupero di quella serie e' gia' scritto sulla riga, quindi la spunta
 * sa gia' quanti secondi partono. Dove la riga non ha un recupero non parte niente - un timer da un
 * valore inventato e' peggio di nessun timer.
 *
 * SCALA DALLA SPUNTA, SENZA ATTESA (19/10). C'erano quattro secondi di grazia sul tempo intero, chiesti il 22/09
 * («dopo 3/5 secondi»), e da fuori erano un ritardo: Luca, con la pillola ferma su 1:30, «il timer rest [...] ha un delay
 * di qualche secondo, deve essere immediato appena spunto una serie».
 *
 * SI CONTA DA UN ISTANTE, MAI A SCALARE. finishAt e' un momento nel futuro e a ogni giro si guarda
 * quanto manca: uno schermo bloccato, una scheda in secondo piano o un setInterval strozzato dal
 * browser - e sono tutti e tre la norma su un telefono in palestra - farebbero perdere secondi a un
 * contatore che si decrementa da solo, e il recupero finirebbe tardi di quanto e' durata la pausa.
 *
 * La pillola sta FUORI da ogni bersaglio di scambio HTMX (vedi session/index.html): spuntare fa
 * rimpiazzare la carta dell'esercizio, e un timer che vivesse li' dentro si azzererebbe da solo
 * alla serie dopo, cioe' proprio quando serve.
 * ------------------------------------------------------------------------ */
(function () {
  "use strict";

  var pillola = document.querySelector('[data-rest-timer]');
  if (!pillola) {
    return;
  }

  var anello = pillola.querySelector('[data-rest-ring]');
  var quale = pillola.querySelector('[data-rest-what]');
  var quanto = pillola.querySelector('[data-rest-left]');
  var serie = pillola.querySelector('[data-rest-set]');
  var schema = pillola.dataset.restPattern || '';
  var finita = pillola.dataset.restDone || '';
  var etichetta = quale ? quale.textContent : '';

  var battito = null;   // il setInterval, uno solo
  var finisceA = 0;     // l'istante in cui il recupero e' finito
  var totale = 0;       // secondi di recupero, che il +15 fa crescere
  var poiSchema = pillola.dataset.restThen || '';

  /*
   * What comes after this rest (21/12, the mock B: «Recupero · Poi: squat, serie 4»): the next set of the same exercise, or
   * the first set still to do of the exercises after it. Null at the end of the workout, or on a session of blocks.
   */
  function dopo(modulo, premuto) {
    if (!modulo || !poiSchema || !modulo.matches('form.session-exercise-form')) {
      return null;
    }
    var moduli = Array.prototype.slice.call(document.querySelectorAll('form.session-exercise-form'));
    for (var i = moduli.indexOf(modulo); i >= 0 && i < moduli.length; i++) {
      var spunte = moduli[i].querySelectorAll('button[name="toggle"]:not([aria-pressed="true"])');
      for (var j = 0; j < spunte.length; j++) {
        if (spunte[j] === premuto || (i === moduli.indexOf(modulo)
            && parseInt(spunte[j].dataset.setN, 10) < parseInt(premuto.dataset.setN, 10))) {
          continue;
        }
        return poiSchema.replace('{name}', moduli[i].dataset.exerciseName || '').replace('{n}', spunte[j].dataset.setN);
      }
    }
    return null;
  }

  /*
   * Il recupero sopravvive all'uscita dalla pagina (02/11, Luca: «Tornando alla home e poi di nuovo all'esecuzione il timer
   * del riposo è sparito, assolutamente non deve succedere»). Il conto stava solo nella memoria della pagina, e la home
   * la buttava. Ora la scadenza, il totale e le due scritte stanno sul telefono (localStorage), con la seduta a cui
   * appartengono, e tornando sulla stessa seduta la pillola riparte da dove e' arrivato l'orologio: e' un istante, non un
   * contatore, quindi il tempo passato fuori conta. Si toglie quando la pillola se ne va (Salta, la fine, «Termina»).
   */
  var CHIAVE = 'myonoRecupero';
  function ricorda() {
    try {
      window.localStorage.setItem(CHIAVE, JSON.stringify({ seduta: window.location.pathname, fine: finisceA, totale: totale,
        nome: quale ? quale.textContent : '', serie: serie ? serie.textContent : '' }));
    } catch (e) { /* senza memoria il recupero vale finche' si resta sulla pagina */ }
  }
  function dimentica() {
    try {
      window.localStorage.removeItem(CHIAVE);
    } catch (e) { /* idem */ }
  }

  function spegni() {
    if (battito) {
      window.clearInterval(battito);
      battito = null;
    }
    pillola.hidden = true;
    pillola.classList.remove('is-done');
    dimentica();
  }

  function disegna() {
    var restano = Math.max(0, finisceA - Date.now()) / 1000;
    var mostrati = Math.min(totale, restano);
    if (quanto) {
      // In seconds (21/12, Luca: «il riposo deve essere in secondi, non in minuti»), as the boxes say it.
      quanto.textContent = String(Math.ceil(mostrati));
    }
    if (anello) {
      anello.style.setProperty('--rest-progress', totale > 0 ? (mostrati / totale) : 0);
    }
    if (restano <= 0) {
      if (battito) {
        window.clearInterval(battito);
        battito = null;
      }
      pillola.classList.add('is-done');
      // "Vai" va al posto della serie, non del nome: quale esercizio fosse resta l'unica cosa che
      // a recupero finito si puo' ancora voler sapere.
      if (serie && finita) {
        serie.textContent = finita;
      }
      // Una vibrazione dove c'e': in palestra il telefono sta sul pavimento e la pillola non la guarda
      // nessuno. Dal 02/11 per la strada di casa (myonoVibra), che nell'app passa dal pezzo nativo: con
      // navigator.vibrate nell'app su iPhone non vibrava niente. Dove non c'e' non succede niente.
      if (typeof window.myonoVibra === 'function') {
        window.myonoVibra(1);
      }
      // E poi se ne va da sola: una pillola ferma su "Vai" per il resto della seduta copre una riga
      // di serie senza piu' dire niente.
      window.setTimeout(function () {
        if (pillola.classList.contains('is-done')) {
          spegni();
        }
      }, 10000);
    }
  }

  function parti(secondi, quantesima, nome, schemaSuo, seguente) {
    if (!(secondi > 0)) {
      return;
    }
    if (battito) {
      window.clearInterval(battito);
    }
    totale = secondi;
    finisceA = Date.now() + secondi * 1000;
    pillola.classList.remove('is-done');
    // Il nome dell'esercizio nell'occhiello, la serie accanto al tempo. Dove il nome non c'e'
    // resta la parola generica: una pillola con l'occhiello vuoto si legge come un difetto.
    // «Recupero» over what comes next, when the next set is known (21/12); otherwise the exercise's name over its set.
    if (quale) {
      quale.textContent = seguente ? etichetta : (nome || etichetta);
    }
    if (serie) {
      var forma = schemaSuo || schema;
      serie.textContent = (quantesima && forma) ? forma.replace('{0}', quantesima) : '';
      if (seguente) {
        serie.textContent = seguente;
      }
    }
    pillola.hidden = false;
    ricorda();
    disegna();
    // Un quarto di secondo: con un secondo tondo il numero salta di due a ogni tanto, perche' il
    // giro e l'istante non sono in fase.
    battito = window.setInterval(disegna, 250);
  }

  /*
   * The rest starts when a set is done (set-ticked, above). With one arm or one leg at a time that is the second half of the
   * tick, not the first (29/12, Davide: «il rest deve partire dopo aver spuntato la seconda, non la prima»; since 28/12 it
   * started at both). The first half, and a tick taken off, end the rest that was running: the next set has begun, or the set
   * was not done.
   */
  document.addEventListener('set-ticked', function (event) {
    var premuto = event.target;
    if (event.detail.outcome !== 'done') {
      spegni();
      return;
    }
    var modulo = premuto.form;
    var campo = modulo ? modulo.querySelector('[name="rest-' + premuto.value + '"]') : null;
    var secondi = campo ? parseInt(campo.value, 10) : NaN;
    // Una ripetuta di una seduta a blocchi (09/10): il recupero e' «1:30» nel campo rec-, o quello della scheda
    // (data-rest-plan) quando il campo e' vuoto.
    if (!campo && modulo) {
      var recupero = modulo.querySelector('[name="rec-' + premuto.value + '"]');
      secondi = recupero ? (secondiDi(recupero.value) || parseInt(recupero.dataset.restPlan, 10)) : NaN;
    }
    if (isNaN(secondi)) {
      return;
    }
    parti(secondi, premuto.dataset.setN, modulo ? modulo.dataset.exerciseName : null,
      modulo ? modulo.dataset.restPattern : null, dopo(modulo, premuto));
  });

  /*
   * «1:30» in secondi, «90» in secondi; NaN per quello che non si legge. Si chiamava orologio, come la funzione che scrive
   * «1:27» qui sopra, e in JavaScript la seconda dichiarazione vince sulla prima: la pillola contava «87» invece di «1:27»,
   * e a zero scriveva «NaN VAI» (Luca, 12/10; dal 09/10, con le ripetute delle sedute a blocchi).
   */
  function secondiDi(testo) {
    var parti = String(testo || '').trim().match(/^(?:(\d{1,2}):)?(\d{1,3})$/);
    if (!parti) {
      return NaN;
    }
    return parti[1] ? parseInt(parti[1], 10) * 60 + parseInt(parti[2], 10) : parseInt(parti[2], 10);
  }

  // Il recupero finisce con la seduta. «Termina» rimpiazza il tracker con il riepilogo, che il
  // contatore che corre non ce l'ha: dopo uno scambio lo si cerca, e se non c'e' piu' la pillola si
  // spegne - scorreva sul riepilogo fino a una ricarica (26/09, D11). Lo decide la pagina che il
  // server ha mandato, non l'invio di «Termina»: una conferma annullata, o una seduta chiusa da
  // un'altra scheda e scoperta da una spunta, sarebbero sbagliate in un verso o nell'altro. Lo scambio
  // di una carta lascia la testata com'e', e non spegne niente.
  document.body.addEventListener('htmx:afterSwap', function () {
    if (!document.querySelector('.session-counter[data-session-running]')) {
      spegni();
    }
  });

  // E una spunta che il server rifiuta (422: un numero che non prende) non e' una serie fatta: il
  // recupero, partito all'invio, si spegne.
  document.body.addEventListener('htmx:responseError', function (event) {
    var detail = event.detail || {};
    if (detail.xhr && detail.xhr.status === 422 && detail.elt && detail.elt.matches
        && detail.elt.matches('form.session-exercise-form')) {
      spegni();
    }
  });

  document.addEventListener('click', function (event) {
    var piu = event.target.closest ? event.target.closest('[data-rest-add]') : null;
    if (piu) {
      // Il totale cresce insieme alla scadenza, o l'anello si troverebbe a disegnare piu' di un
      // giro e resterebbe pieno finche' il sovrappiu' non e' passato.
      // +15 (21/12, the mock B): a rest is set in seconds, and thirty was a step too long to fine-tune it.
      finisceA += 15000;
      totale += 15;
      ricorda();
      pillola.classList.remove('is-done');
      if (!battito) {
        battito = window.setInterval(disegna, 250);
      }
      disegna();
      return;
    }
    if (event.target.closest && event.target.closest('[data-rest-stop]')) {
      spegni();
    }
  });

  // Tornando alla seduta: il recupero che correva riparte dal suo istante, se e' di questa seduta e non e' ancora finito
  // (finito fuori, ha gia' vibrato dove poteva: ripartirebbe solo per vibrare di nuovo). Solo su una seduta che corre.
  (function riprendi() {
    var salvato = null;
    try {
      salvato = JSON.parse(window.localStorage.getItem(CHIAVE) || 'null');
    } catch (e) { /* niente da riprendere */ }
    if (!salvato || salvato.seduta !== window.location.pathname || !(salvato.fine > 0) || !(salvato.totale > 0)
        || Date.now() >= salvato.fine
        || !document.querySelector('.session-top .session-counter[data-session-running]')) {
      if (salvato && salvato.seduta === window.location.pathname) {
        dimentica();
      }
      return;
    }
    totale = salvato.totale;
    finisceA = salvato.fine;
    if (quale && salvato.nome) {
      quale.textContent = salvato.nome;
    }
    if (serie) {
      serie.textContent = salvato.serie || '';
    }
    pillola.hidden = false;
    disegna();
    battito = window.setInterval(disegna, 250);
  })();
})();

/* ---------------------------------------------------------------------------
 * La frase del tracker intero si porta in vista.
 *
 * Una seduta chiusa da un'altra scheda torna con «Questo allenamento è già chiuso» in cima al
 * riepilogo, e la pagina restava dov'era: sulla coda del riepilogo, con la frase 616 punti sopra lo
 * schermo e le carte appena sparite (26/09, verifica browser D3). data-arrive-here la pagina lo guarda
 * solo quando arriva intera; qui, dopo uno scambio che ha messo un tracker NUOVO. Lo scambio di una
 * carta lascia quello di prima, e la sua frase vecchia non deve riportare in cima chi sta spuntando
 * piu' giu'.
 *
 * E la carta che la conclusione di un esercizio ha aperto - dal 24/10 la spunta dell'ultima serie, prima «Concludi e
 * salva esercizio» (data-next-exercise, 21/10: «apre il
 * successivo»): la sua testata sotto la barra in alto E sotto la carta del tempo, che mentre corre sta
 * ferma in cima (.session-top.is-running) e con lo scarto delle ancore copriva il nome. Senza, il
 * tracker nuovo lasciava sullo schermo la coda della carta appena chiusa. Una frase vince.
 * ------------------------------------------------------------------------ */
(function () {
  var trackerVisto = document.getElementById('workout-tracker');
  document.body.addEventListener('htmx:afterSettle', function () {
    var tracker = document.getElementById('workout-tracker');
    if (!tracker || tracker === trackerVisto) {
      return;
    }
    trackerVisto = tracker;
    var frase = tracker.querySelector(':scope > [data-arrive-here]');
    if (frase && frase.getClientRects().length) {
      frase.scrollIntoView({ block: 'center', behavior: 'instant' });
      return;
    }
    var prossima = tracker.querySelector('.session-exercise[data-next-exercise]');
    if (prossima && prossima.getClientRects().length) {
      window.myonoExerciseOnTop(prossima);
    }
  });
})();

/* ---------------------------------------------------------------------------
 * Un'immagine che puo' non esserci si toglie da sola.
 *
 * La foto del profilo in testata al menu: se l'atleta non ne ha caricata una, /profile/photo
 * risponde 404 e il browser disegnerebbe al suo posto un'immagine rotta sopra all'iniziale.
 * Nascosta, resta l'iniziale che sta sotto. In CATTURA: l'evento error di un'immagine non sale
 * verso il documento, e un ascoltatore in fase di risalita non lo sentirebbe mai.
 * ------------------------------------------------------------------------ */
(function () {
  document.addEventListener('error', function (event) {
    var img = event.target;
    if (img && img.matches && img.matches('img[data-hide-on-error]')) {
      img.hidden = true;
    }
  }, true);

  /*
   * E la foto del menu si chiede solo quando il cassetto si apre. Nascosta finche' non e'
   * arrivata: un'immagine che sta caricando e' un cerchio vuoto sopra all'iniziale. Nello stesso
   * momento si rilegge il consumo del modello, dove c'e'.
   */
  document.addEventListener('change', function (event) {
    if (!event.target || event.target.id !== 'menu-toggle' || !event.target.checked) {
      return;
    }
    // A field of the page that was being written loses the focus, and its keyboard goes: it is under the drawer now.
    var writing = document.activeElement;
    if (writing && writing.matches && writing.matches('input, textarea, select, [contenteditable]')
        && writing.id !== 'menu-toggle' && !writing.closest('.menu-panel')) {
      writing.blur();
    }
    document.querySelectorAll('.menu-panel img[data-src]').forEach(function (img) {
      img.addEventListener('load', function () { img.hidden = false; }, { once: true });
      img.src = img.getAttribute('data-src');
      img.removeAttribute('data-src');
    });
    // E il consumo del modello si rilegge (04/10, solo per gli admin (ADMIN_ACCOUNTS)): una risposta
    // della chat arriva senza una pagina nuova, e il menu avrebbe ancora le cifre di prima.
    var spend = document.getElementById('ai-spend');
    if (spend && window.htmx) {
      window.htmx.trigger(spend, 'drawer-opened');
    }
    // E la barra di consumo, per tutti (28/11), per la stessa ragione.
    var usage = document.getElementById('ai-usage');
    if (usage && window.htmx) {
      window.htmx.trigger(usage, 'drawer-opened');
    }
  });
})();


/* ---------------------------------------------------------------------------
 * L'altezza della barra in cima, per quello che le si ferma sotto.
 *
 * La carta dell'allenamento in corso resta ferma sotto la barra mentre si scorrono gli esercizi
 * (29/09, «rendila fissa in alto»), e deve fermarsi dove la barra finisce: che nel telefono ha sopra
 * l'area della fotocamera, e cambia con il carattere e la larghezza. Misurata qui e scritta in
 * --altezza-barra; il foglio di stile ha 69 per quando lo script non c'e'.
 * ------------------------------------------------------------------------ */
(function () {
  var bar = document.querySelector('nav.top');
  if (!bar) {
    return;
  }
  function measure() {
    document.documentElement.style.setProperty('--altezza-barra', bar.getBoundingClientRect().height + 'px');
  }
  measure();
  window.addEventListener('resize', measure);
})();

/* ---------------------------------------------------------------------------
 * Tirare giu' per aggiornare.
 *
 * Luca, 22/10: «scorrendo in basso la schermata si attiva l'icona del cerchio che si carica per refreshare (come sulle
 * pagine web)». Con la pagina gia' in cima, il dito che tira giu' fa scendere il cerchio sotto la barra
 * (.pull-refresh, scritto dal layout) e lo riempie; pieno, lasciando, la pagina si ricarica e il cerchio gira finche'
 * arriva quella nuova. Lasciato prima, torna su e non succede niente.
 *
 * SOLO NELL'APP. Il browser del telefono ha il suo, e due sarebbero due ricaricamenti. Il layout lo scrive solo dove c'e'
 * la barra in alto e la pagina e' aperta nell'app (nativeApp, dal server): le pagine a schermo intero sono la corsa dal
 * vivo, che un ricaricamento interromperebbe; e lo script ricontrolla.
 *
 * NON PARTE dove il dito ha gia' un altro lavoro: un foglio aperto, il menu (anche il suo sfondo scuro, che si trascina
 * per chiuderlo), un campo, un contenitore che scorre per conto suo e non e' in cima, un elemento che non scorre in
 * verticale (le sedute dell'agenda si trascinano, una pista scorre di lato), e un gesto che va piu' di lato che in giu'.
 * E NON PARTE SOPRA A UN LAVORO NON FINITO (revisione del 22/10): un campo ancora aperto (il carico scritto e non uscito
 * dal campo), una richiesta in volo (un salvataggio, la risposta della chat, le foto che partono una alla volta: tutte
 * accendono htmx-request), il timer del recupero che conta. Ricaricare li' buttava il lavoro, o una risposta gia' pagata.
 * Ascolti passivi: non ferma mai lo scorrimento, guarda e basta. Un secondo dito, o qualunque uscita, toglie il cerchio.
 * ------------------------------------------------------------------------ */
(function () {
  "use strict";

  /** Quanto tirare, in punti gia' frenati, per ricaricare. */
  var SOGLIA = 70;
  /** Il cerchio scende la meta' del dito, come nei browser: un tiro che segue il dito pari pari sembra rotto. */
  var FRENO = 0.5;
  /** Oltre, il cerchio non scende piu'. */
  var PIU_GIU = 96;
  /** Un campo in cui si sta scrivendo: il suo valore non e' ancora partito. Le caselle e i bottoni no. */
  var CAMPO_APERTO = 'input:not([type="checkbox"]):not([type="radio"]):not([type="button"]):not([type="submit"]),'
      + ' textarea, select, [contenteditable]';

  var segno = null;
  var arco = null;
  var inizio = null;
  var bersaglio = null;
  var guardato = false;
  var tiro = 0;
  var pronto = false;

  /**
   * Se il gesto e' nostro: nell'app (il ponte di Capacitor lo dice) o nella webapp installata sulla schermata Home, che non
   * ha la barra del browser e nemmeno il suo «tira per aggiornare» (09/11, Luca: «Su webapp non va aggiornamento
   * trascinando in basso»: la pagina scendeva e tornava su, senza ricaricare). Nel browser il gesto e' del browser.
   */
  function nellApp() {
    var capacitor = window.Capacitor;
    if (capacitor && typeof capacitor.isNativePlatform === 'function' && capacitor.isNativePlatform()) return true;
    return window.navigator.standalone === true
        || (typeof window.matchMedia === 'function' && window.matchMedia('(display-mode: standalone)').matches);
  }

  /**
   * Se la pagina ha un lavoro che un ricaricamento butterebbe: un foglio o il menu aperti, un campo in cui si sta
   * scrivendo, una richiesta in volo, il recupero che conta. Si guarda una volta, quando il dito tocca.
   */
  function lavoroInCorso() {
    var menu = document.getElementById('menu-toggle');
    var aperto = document.activeElement;
    return !!(document.querySelector('dialog[open]') || (menu && menu.checked)
        || (aperto && aperto !== document.body && aperto.matches && aperto.matches(CAMPO_APERTO))
        || document.querySelector('.htmx-request') || document.querySelector('[data-rest-timer]:not([hidden])'));
  }

  // Lo stesso controllo per chi ridisegna la pagina senza un dito (la lettura di Salute all'apertura, 07/11): una regola sola.
  window.myonoLavoroInCorso = lavoroInCorso;

  /**
   * Se il dito e' su qualcosa che il gesto non deve rubare: un campo, il menu, un contenitore che scorre e non e' in cima,
   * un elemento che non scorre in verticale. Misura gli stili di tutta la catena, quindi si chiede una volta sola, al
   * primo movimento verso il basso e non a ogni tocco (revisione del 22/10).
   */
  function haGiaUnLavoro(elemento) {
    for (var nodo = elemento; nodo && nodo.nodeType === 1 && nodo !== document.body; nodo = nodo.parentElement) {
      if (nodo.matches('dialog, .menu-panel, .menu-scrim, input, textarea, select, [contenteditable]')) return true;
      if (nodo.scrollTop > 0) return true;
      if (!scorreInVerticale(window.getComputedStyle(nodo).touchAction)) return true;
    }
    return false;
  }

  /**
   * Se un touch-action lascia scorrere la pagina in verticale, cioe' se il tiro e' del browser e non di qualcun altro.
   * Per elenco di quello che lo permette, non di quello che lo vieta: «none» e «pan-x» erano gli unici due rifiutati, e
   * «pan-x pinch-zoom» o «pan-left», scritti domani su una pista che scorre di lato, avrebbero armato il ricaricamento.
   */
  function scorreInVerticale(tocco) {
    return !tocco || tocco === 'auto' || tocco === 'manipulation' || /\bpan-(y|down)\b/.test(tocco);
  }

  /** Il cerchio come il dito l'ha portato: quanto e' sceso, quanto arco e' pieno, e se lasciando si ricarica. */
  function disegna() {
    var parte = Math.min(tiro / SOGLIA, 1);
    segno.style.setProperty('--tiro', Math.min(tiro, PIU_GIU) + 'px');
    if (arco) arco.style.strokeDashoffset = String(Math.round(100 - parte * 100));
    segno.classList.toggle('is-pulling', tiro > 4);
    pronto = parte >= 1;
    segno.classList.toggle('is-ready', pronto);
  }

  /** Ogni uscita dal gesto passa di qui: il cerchio torna su, e nessuno stato resta a meta'. */
  function lascia() {
    inizio = null;
    bersaglio = null;
    guardato = false;
    tiro = 0;
    pronto = false;
    if (segno && !segno.classList.contains('is-refreshing')) {
      segno.classList.remove('is-pulling', 'is-ready');
      segno.style.removeProperty('--tiro');
    }
  }

  document.addEventListener('touchstart', function (event) {
    // Prima di tutto: un secondo dito, o un tocco nuovo, chiude il tiro di prima. Un secondo dito a meta' tiro lasciava
    // il cerchio appeso sotto la barra (revisione del 22/10).
    lascia();
    segno = document.querySelector('.pull-refresh');
    arco = segno && segno.querySelector('.pull-refresh-arc');
    if (!segno || segno.classList.contains('is-refreshing') || event.touches.length !== 1 || !nellApp()
        || window.scrollY > 0 || lavoroInCorso()) {
      return;
    }
    inizio = { x: event.touches[0].clientX, y: event.touches[0].clientY };
    bersaglio = event.target;
  }, { passive: true });

  document.addEventListener('touchmove', function (event) {
    if (!inizio) return;
    if (event.touches.length !== 1) { lascia(); return; }
    var dx = event.touches[0].clientX - inizio.x;
    var dy = event.touches[0].clientY - inizio.y;
    // Di lato prima che in giu': e' un altro gesto (una pista che scorre, un ritorno indietro).
    if (tiro === 0 && Math.abs(dx) > Math.abs(dy) && Math.abs(dx) > 6) { lascia(); return; }
    // Il dito torna su, o la pagina ha cominciato a scorrere: niente tiro.
    if (window.scrollY > 0) { lascia(); return; }
    if (dy > 0 && !guardato) {
      guardato = true;
      if (haGiaUnLavoro(bersaglio)) { lascia(); return; }
    }
    tiro = Math.max(0, dy) * FRENO;
    disegna();
  }, { passive: true });

  document.addEventListener('touchend', function (event) {
    if (!inizio) return;
    // Alzato un dito di due: il gesto non c'e' piu', e il cerchio non deve restare.
    if (!pronto || event.touches.length > 0) { lascia(); return; }
    inizio = null;
    segno.style.setProperty('--tiro', SOGLIA + 'px');
    segno.classList.remove('is-pulling', 'is-ready');
    segno.classList.add('is-refreshing');
    window.requestAnimationFrame(function () { window.location.reload(); });
  }, { passive: true });

  document.addEventListener('touchcancel', lascia, { passive: true });
})();


/* ---------------------------------------------------------------------------
 * Il tocco si sente e si vede: un piccolo battito, e una vibrazione leggerissima.
 *
 * Luca, 29/09: prima una rotazione, poi «sostituisci la rotazione degli
 * elementi cliccabili con un piccolo battito tipo contrazione (diminuzione delle proporzioni del 20% e torno a proporzioni
 * originali)». Una regola per tutta l'applicazione, quindi UN ascolto sul documento e non un gancio per bottone: gli
 * elementi che arrivano con uno scambio HTMX ce l'hanno da subito.
 *
 *  - IL BATTITO parte al `pointerdown`, non al click: al rilascio un collegamento sta gia' cambiando pagina. Un'icona
 *    (toccata lei, o un comando tutto icona) si stringe del 20% da sola (`is-tapped-icon`); una scritta - il comando
 *    intero - del 10% (`is-tapped`). Il foglio di stile le anima (`scale` a 0,8 o 0,9 e ritorno), e le classi si tolgono da
 *    sole a fine animazione - o dopo `SAFETY_MS` se quell'evento non arriva, e a ogni `pageshow`. Il riquadro che CONTIENE
 *    un comando sta fermo (Luca, 29/09: «togliere dai box, lasciale solo su icone singole e scritte»); quello che E' il
 *    comando batte intero, del 4% se e' grande come una carta (`is-tapped-card`): dal 04/11 batte ogni elemento che si
 *    tocca, collegamenti compresi (Luca: «deve farlo qualsiasi elemento interagibile dell'app»). Non battono la barra in
 *    basso come riquadro, e niente di quello che sta nel menu laterale (`NEVER_MOVES`).
 *    La vibrazione c'e' anche li'.
 *  - LA VIBRAZIONE, in ordine: nell'app, il comando `haptic` del plugin di casa con lo stile "tap", su iPhone e su
 *    Android (02/11, Luca: «implementa tutte le vibrazioni nelle app che avevamo messo (ora non va)»: nell'app su iPhone
 *    il tic passava dal trucco dell'interruttore, che in WKWebView non vibra, e su Android da navigator.vibrate(8), che su
 *    molti telefoni non muove il motore); nel browser `navigator.vibrate` (Android, 25 ms dal 06/11, prima 15: «un po' più intensa»); e su iPhone, dove quella API
 *    non esiste, il tick di un `<input type="checkbox" switch>` (iOS 17.4+) come fa la libreria ios-haptics. Il plugin
 *    Haptics di Capacitor non c'e': l'app nativa non lo include (`mobile/scripts/configure.mjs`). Va sul `click` e non sul
 *    `pointerdown`: uno script puo' far scattare l'interruttore solo dentro a un gesto dell'utente. Un'app installata
 *    prima del 02/11 non ha "tap" (o non ha `haptic`, su Android): rifiuta, e si ricade sulla strada del browser.
 *  - LE VIBRAZIONI CHE DICONO QUALCOSA (lotto 1b dei moduli in esecuzione, 10/10): `window.myonoVibra(volte)`, una per
 *    PAUSA, due per RIPRENDI, tre per il bersaglio raggiunto della corsa dal vivo - Luca: «un tocco in tasca ferma il
 *    tempo in silenzio» - e una alla fine del recupero della scheda. Nell'app il comando `haptic` del plugin di casa, su
 *    iPhone e dal 02/11 anche su Android, con lo stile da un elenco chiuso; nel browser di Android `navigator.vibrate` con
 *    il suo ritmo (l'app dichiara VIBRATE); nel browser dell'iPhone il tic dell'interruttore, una volta e solo dentro a un tocco - PAUSA e
 *    RIPRENDI; il bersaglio arriva senza un tocco e li' non vibra (scan del lotto 1b) -, mai verificato su un telefono. Un
 *    bottone che vibra da se' porta `data-haptic-own`, e il tic di casa lo salta: su iPhone i due si sommavano, e un
 *    tocco nei 400 ms di quiete della corsa avrebbe vibrato senza che succedesse niente.
 *  - COSA E' UN COMANDO: i bottoni, i comandi a forma di bottone, i segni (+, x, condividi), le frecce, le pieghe
 *    (`summary`) e i fogli, le righe che aprono qualcosa, e dal 04/11 ogni collegamento; non i campi. Una riga che apre un foglio e' un comando anche
 *    quando e' un collegamento: «Sostituisci» lo e' (senza script porta al foglio aperto dal server) e batte come
 *    «Trend carichi», che e' un bottone (Luca, 05/10: «anche sostituisci deve avere lo stesso effetto»).
 * ------------------------------------------------------------------------ */
(function () {
  "use strict";

  var TAPPABLE = 'button, [role="button"], .btn, summary, label[for], .orb-x, .page-top-sign, .week-nav, '
      + '.mic-fab, .bottom-bar a, [data-sheet-open], [data-sheet-close], a.running-workout, '
      + 'a.record-open, a.event-row-open, a.memory-row-edit, a.plan-read-replace, a.tile-open, a[href], '
      // Un elemento che si tocca senza essere un bottone o un collegamento (10/12, Davide: «tutti gli elementi interagibili
      // in app devono averlo sempre»): le pastiglie del box dell'alimentazione, e ogni nuovo con data-tappable.
      + '[data-opens-history], [data-tappable]';
  /*
   * Le caselle che SONO il comando (23/10, cerchiate sulla home: «devono presentare la stessa animazione di "battito"
   * degli altri elementi interagibili»): «Bruciate oggi», «Passi» e «Sonno», e le medie della pagina dell'andamento,
   * portano altrove con un collegamento steso sopra (a.tile-open), e batte la casella che lo porta, come una scritta. Non
   * e' il riquadro che contiene un comando, che resta fermo: e' un riquadro che si tocca tutto. «Questa settimana» no
   * (23/10: «Questa settimana togli effetto battito»): il tocco apre la sua «V», e battono solo il «?» e la «V».
   */
  function beating(el) {
    if (el.matches('a.tile-open')) {
      return el.parentElement;
    }
    /* Una riga che si tocca batte intera, con la sua cornice e i suoi comandi (04/11, Luca: «Card Test dei 5 km se toccata
       si comprime e sposta assieme anche l'icona di modifica»): batteva il collegamento dentro alla tessera, e la penna con
       lui, mentre la cornice e la X restavano ferme. */
    if (el.matches('.record-open') && el.parentElement && el.parentElement.matches('.record-tile')) {
      return el.parentElement;
    }
    return el;
  }
  /* Oltre questa misura un comando e' una carta: il 10% di una carta larga quanto lo schermo e' uno scatto, non un battito,
     e batte del 4% (`is-tapped-card`). */
  var CARD_WIDTH = 200;
  var CARD_HEIGHT = 120;
  // E le icone della barra in basso (04/11, Luca: «le icone devono rimanere immobili col tocco normale»): salgono solo col
  // dito tenuto, nel gesto della barra. Il «+» batte ancora.
  // Nor the veil of the quick commands (22/12): a label as wide as the screen, and it would beat whole.
  var NEVER_MOVES = '.menu-panel, .bottom-bar > .bar-icon, .actions-scrim';
  var CLASSES = ['is-tapped', 'is-tapped-icon', 'is-tapped-card'];
  var ICON = 'svg, .ico, .session-detail-mark, .box-ask-icon, .record-ico, '
      + '.event-row-edit, .memory-row-edit';
  var ICON_MAX = 64;
  var SAFETY_MS = 800;
  var MIN_GAP_MS = 60;
  var lastTick = 0;
  var tickLabel = null;

  function tappable(event) {
    var el = event.target && event.target.closest ? event.target.closest(TAPPABLE) : null;
    if (!el || el.disabled || el.getAttribute('aria-disabled') === 'true') {
      return null;
    }
    return el;
  }

  /* Un comando che e' tutto icona - senza testo, o non piu' grande di un dito - e la barra in basso. */
  function isIconControl(el) {
    if (el.matches('.bottom-bar a, .mic-fab')) {
      return true;
    }
    var size = el.getBoundingClientRect();
    return el.textContent.trim() === '' || (size.width <= ICON_MAX && size.height <= ICON_MAX);
  }

  function restart(el, name) {
    el.classList.remove.apply(el.classList, CLASSES);
    void el.offsetWidth;
    el.classList.add(name);
    /* Se `animationend` non arriva mai - la pagina cambia a meta', o torna dalla cache con un riquadro ancora a meta'
       dell'animazione - le classi si tolgono comunque. */
    setTimeout(function () {
      el.classList.remove.apply(el.classList, CLASSES);
    }, SAFETY_MS);
  }

  document.addEventListener('pointerdown', function (event) {
    if (event.button > 0) {
      return;
    }
    var el = tappable(event);
    if (!el || el.closest(NEVER_MOVES)) {
      return;
    }
    el = beating(el);
    /* Toccata l'icona - il segno, la freccia, la stella - si stringe lei e basta, del 20%: non la scritta accanto
       (Luca, 29/09: «se clicco in icona deve contrarsi solo l'icona non tutta la scritta associata»).
       Un comando che e' tutto icona si stringe intero, sempre del 20%. Il resto - una scritta - del 10%; un riquadro mai. */
    var icon = event.target.closest ? event.target.closest(ICON) : null;
    if (icon && el.contains(icon)) {
      restart(icon, 'is-tapped-icon');
      return;
    }
    if (isIconControl(el)) {
      restart(el, 'is-tapped-icon');
      return;
    }
    var box = el.getBoundingClientRect();
    restart(el, box.width > CARD_WIDTH || box.height > CARD_HEIGHT ? 'is-tapped-card' : 'is-tapped');
  }, { passive: true });

  /* Tornando a una pagina dalla cache (indietro, o il gesto del bordo) niente resta a meta'. */
  window.addEventListener('pageshow', function () {
    document.querySelectorAll('.is-tapped, .is-tapped-icon, .is-tapped-card').forEach(function (el) {
      el.classList.remove.apply(el.classList, CLASSES);
    });
  });

  /* Ognuno si toglie le sue classi quando la sua animazione finisce. */
  document.addEventListener('animationend', function (event) {
    if ((event.animationName === 'tap-beat' || event.animationName === 'tap-beat-soft'
        || event.animationName === 'tap-beat-card' || event.animationName === 'tap-beat-body') && event.target.classList) {
      event.target.classList.remove.apply(event.target.classList, CLASSES);
    }
  }, true);

  function iosTick() {
    if (!tickLabel) {
      tickLabel = document.createElement('label');
      tickLabel.setAttribute('aria-hidden', 'true');
      tickLabel.hidden = true;
      var input = document.createElement('input');
      input.type = 'checkbox';
      input.setAttribute('switch', '');
      input.tabIndex = -1;
      tickLabel.appendChild(input);
      document.head.appendChild(tickLabel);
    }
    tickLabel.click();
  }

  function iPhoneBrowser() {
    return window.matchMedia('(pointer: coarse)').matches && /AppleWebKit/.test(navigator.userAgent);
  }

  /* Il comando nativo, nell'app; null nel browser. Il ponte risponde a qualunque nome, quindi «c'e'» vuol dire solo che
     l'app c'e': un'app vecchia rifiuta, e chi chiama ricade sulla strada del browser. */
  function nativo() {
    var capacitor = window.Capacitor;
    var plugin = capacitor && capacitor.Plugins && capacitor.Plugins.MyonoHealth;
    return plugin && typeof plugin.haptic === 'function' ? plugin : null;
  }

  function browserTick() {
    if (navigator.vibrate) {
      navigator.vibrate(25);
    } else if (iPhoneBrowser()) {
      iosTick();
    }
  }

  function tick() {
    var app = nativo();
    if (app) {
      app.haptic({ style: 'tap' }).catch(function () {
        try { if (navigator.vibrate) navigator.vibrate(25); } catch (ignored) { /* niente */ }
      });
      return;
    }
    browserTick();
  }

  /* Il tic leggero da chi lo vuole fuori da un tocco su un comando: una tessera scelta col dito nel gesto del «+». */
  window.myonoTic = function () {
    try {
      tick();
    } catch (ignored) {
      /* un telefono che non vibra non e' un errore */
    }
  };

  /* I ritmi delle vibrazioni che dicono qualcosa: una lunga, due corte, tre corte. E i nomi per il plugin, un elenco
     chiuso: dalla pagina non arriva mai una durata. */
  var PATTERNS = { 1: [220], 2: [70, 120, 70], 3: [70, 100, 70, 100, 70] };
  var STYLES = { 1: 'pause', 2: 'resume', 3: 'target' };

  window.myonoVibra = function (times) {
    // Un elenco chiuso anche qui: un nome che ogni oggetto eredita non e' un ritmo (revisione di sicurezza del lotto 1b).
    if (!Object.prototype.hasOwnProperty.call(PATTERNS, times)) {
      return;
    }
    try {
      var app = nativo();
      if (app) {
        /* Un'app Android installata prima del 02/11 non ha il comando, e rifiuta: li' la WebView vibra da se'. */
        app.haptic({ style: STYLES[times] }).catch(function () {
          try { if (navigator.vibrate) navigator.vibrate(PATTERNS[times]); } catch (ignored) { /* niente */ }
        });
        return;
      }
      if (navigator.vibrate) {
        navigator.vibrate(PATTERNS[times]);
        return;
      }
      if (iPhoneBrowser()) {
        iosTick();
      }
    } catch (ignored) {
      /* un telefono che non vibra non e' un errore */
    }
  };

  document.addEventListener('click', function (event) {
    var el = event.isTrusted ? tappable(event) : null;
    if (!el || el.closest('[data-haptic-own]')) {
      return;
    }
    var now = Date.now();
    if (now - lastTick < MIN_GAP_MS) {
      return;
    }
    lastTick = now;
    try {
      tick();
    } catch (ignored) {
      /* un telefono che non vibra non e' un errore */
    }
  }, true);
})();


/* ---------------------------------------------------------------------------
 * «Sostituisci per oggi»: un altro esercizio (02/11).
 *
 * L'ultima carta del foglio con le alternative ha il nome da scrivere dentro (fragments/replace-exercise :: today). Il campo
 * sta dentro all'etichetta della carta, ma un tocco su un campo non sceglie la sua etichetta: lo sceglie qui, al fuoco e a
 * ogni lettera. E scelta quella carta, il nome serve; scelta un'altra, no - o il browser fermerebbe l'invio su un campo
 * che con quella scelta non conta. Senza script il server prende il nome solo con quella scelta.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  function sceltaDi(campo) {
    var carta = campo.closest('.replace-other');
    return carta ? carta.querySelector('[data-swap-other-choice]') : null;
  }

  function richiesto(modulo) {
    var altro = modulo.querySelector('[data-swap-other-choice]');
    var nome = modulo.querySelector('[data-swap-other]');
    if (altro && nome) {
      nome.required = altro.checked;
    }
  }

  document.addEventListener('focusin', function (event) {
    var campo = event.target;
    if (!(campo instanceof Element) || !campo.matches('[data-swap-other]')) return;
    var scelta = sceltaDi(campo);
    if (scelta && !scelta.checked) {
      scelta.checked = true;
      richiesto(campo.form);
    }
  });

  document.addEventListener('change', function (event) {
    var scelta = event.target;
    if (scelta instanceof Element && scelta.matches('input[name="catalogId"]') && scelta.form) {
      richiesto(scelta.form);
    }
  });
})();


/* ---------------------------------------------------------------------------
 * Le scelte a un tocco (30/10, il mock degli orari approvato da Luca: «selezionare tutto al primo tocco senza dover aprire
 * menu a tendina»): un modulo con data-avail-autosave si salva a ogni scelta. Lo usa «Organizza»; gli orari, per cui era nato,
 * non ci sono più dal 13/11. Senza script salva il bottone in fondo.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  document.addEventListener('change', function (event) {
    var scelta = event.target;
    var modulo = scelta.form;
    if (!modulo || !modulo.hasAttribute('data-avail-autosave')) return;
    if (modulo.requestSubmit) {
      modulo.requestSubmit();
    } else {
      modulo.submit();
    }
  });
})();

/* ---------------------------------------------------------------------------
 * Il piano messo nei giorni, le due file con le frecce (29/10, fase B2: il mock B «come dici te»; nato sotto gli orari, oggi
 * nell'anteprima di «Riorganizza» e in chat).
 *
 * Il tocco su un giorno - del piano o della tua settimana - accende i suoi cambiamenti, spegne gli altri collegamenti e fa
 * leggere sotto il perché; un secondo tocco sullo stesso giorno spegne. All'arrivo, quando la carta entra nello schermo, le
 * sagome delle sedute spostate scendono dal giorno del piano a quello nuovo, una volta, e poi compaiono i collegamenti; con
 * «riduci movimento» niente. Senza script i giorni sono ancore ai perché, che si leggono tutti: lo stato è solo nelle classi.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  /* Una funzione per carta (02/11): il foglio «Riorganizza» ridisegna la sua anteprima senza ricaricare, e la carta nuova
     si prepara qui come quella arrivata con la pagina (window.myonoAnteprima). */
  function prepara(carta) {
    if (!carta || carta.classList.contains('has-script')) return;
    carta.classList.add('has-script');
    var lista = carta.querySelector('.adapt-whys');

    function spegni() {
      carta.querySelectorAll('.is-on').forEach(function (acceso) { acceso.classList.remove('is-on'); });
      carta.classList.remove('is-focus');
      if (lista) lista.classList.remove('is-open');
    }

    function accendi(giorno) {
      var era = giorno.classList.contains('is-on');
      spegni();
      if (era) return;
      var numeri = (giorno.getAttribute('data-adapt-touch') || '').split(' ').filter(Boolean);
      if (!numeri.length) return;
      giorno.classList.add('is-on');
      carta.classList.add('is-focus');
      numeri.forEach(function (k) {
        carta.querySelectorAll('[data-adapt-k="' + k + '"]').forEach(function (parte) { parte.classList.add('is-on'); });
      });
      if (lista) lista.classList.add('is-open');
    }

    carta.addEventListener('click', function (event) {
      var giorno = event.target.closest && event.target.closest('[data-adapt-touch]');
      if (!giorno || !carta.contains(giorno)) return;
      event.preventDefault();
      accendi(giorno);
    });

    // L'arrivo: una sagoma per spostamento, dal centro della casella del piano a quello della sagoma nel giorno nuovo.
    // Gli archi degli spostamenti dicono da dove a dove (le punte delle frecce non ci sono più dal 04/11).
    var punte = carta.querySelectorAll('.adapt-arc[data-adapt-from]');
    var lento = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    if (lento || !punte.length || typeof carta.animate !== 'function') return;
    carta.classList.add('is-arriving');

    function centro(cosa) {
      var r = cosa.getBoundingClientRect();
      return { x: r.left + r.width / 2, y: r.top + r.height / 2 };
    }

    function vola() {
      var base = carta.getBoundingClientRect();
      var voli = [];
      punte.forEach(function (punta, n) {
        var mini = carta.querySelector('.adapt-mini[data-adapt-from="' + punta.getAttribute('data-adapt-from') + '"]');
        var giorno = carta.querySelector('.adapt-day[data-adapt-to="' + punta.getAttribute('data-col') + '"]');
        var sagoma = mini && mini.querySelector('svg');
        if (!sagoma || !giorno) return;
        var da = centro(mini), a = centro(giorno.querySelector('.adapt-ico') || giorno);
        var volo = document.createElement('span');
        volo.className = 'adapt-fly ' + Array.prototype.filter.call(punta.classList, function (c) { return /^is-c\d$/.test(c); }).join(' ');
        volo.appendChild(sagoma.cloneNode(true));
        carta.appendChild(volo);
        // Il punto di partenza sta nell'animazione, non in uno stile scritto sull'elemento: fill 'both' la tiene ferma sulla
        // casella del piano finché il suo turno non arriva.
        var x = (da.x - base.left) + 'px', y = (da.y - base.top) + 'px';
        var animazione = volo.animate([
          { left: x, top: y, transform: 'translate(0, 0)' },
          { left: x, top: y, transform: 'translate(' + (a.x - da.x) + 'px, ' + (a.y - da.y) + 'px)' }
        ], { duration: 700, delay: n * 120, easing: 'cubic-bezier(.3, .7, .3, 1)', fill: 'both' });
        voli.push(animazione.finished.then(function () { volo.remove(); }, function () { volo.remove(); }));
      });
      Promise.all(voli).then(function () { carta.classList.remove('is-arriving'); });
    }

    if (!('IntersectionObserver' in window)) {
      vola();
      return;
    }
    var guarda = new IntersectionObserver(function (voci) {
      if (voci.some(function (voce) { return voce.isIntersecting; })) {
        guarda.disconnect();
        vola();
      }
    }, { threshold: 0.35 });
    guarda.observe(carta);
  }

  window.myonoAnteprima = prepara;
  prepara(document.querySelector('[data-adapt]'));
})();

/* ---------------------------------------------------------------------------
 * Una domanda al coach di un riquadro che si interrompe va a riprendere la risposta (02/11).
 *
 * Luca, con «Come sto andando finora?» sull'iPhone: «sta scrivendo all'infinito poi si blocca da solo». Il registro: il
 * telefono ha chiuso la richiesta a 16 secondi (un 499: l'app passata in secondo piano, su iPhone, la interrompe), e il server
 * ha finito a 20, con la risposta scritta e pagata che nessuno ha ricevuto. La tessera smetteva di dire che scriveva e non
 * diceva altro.
 *
 * Qui, se la domanda (un modulo che manda a /dashboard/comment/<riquadro>) non ha una risposta dal server - interrotta, la rete
 * caduta - l'attesa resta accesa, e quando l'app torna in vista si chiede di nuovo con auto=true: con una risposta fresca il
 * server rimanda quella salvata, senza pagarla (DashboardCommentService.generate). Non prima di RIPRENDI_MS dalla domanda,
 * perché il server può starla ancora scrivendo, e una seconda domanda in quel momento sarebbe una seconda risposta pagata.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  /** Quanto aspettare dalla domanda prima di riprendere: il modello lento del 02/11 ci ha messo 20 secondi. */
  var RIPRENDI_MS = 30000;

  function domanda(modulo) {
    return modulo instanceof HTMLFormElement
        && /^\/dashboard\/comment\/[a-z_]+$/.test(modulo.getAttribute('hx-post') || '');
  }

  document.body.addEventListener('htmx:beforeRequest', function (event) {
    var modulo = event.detail && event.detail.elt;
    if (domanda(modulo)) modulo.dataset.chiestaAlle = String(Date.now());
  });

  function riprendi(modulo) {
    if (modulo.dataset.riprende === '1' || !window.htmx) return;
    modulo.dataset.riprende = '1';
    var indicatore = modulo.getAttribute('hx-indicator');
    var attesa = indicatore ? document.querySelector(indicatore) : null;
    // Dopo che htmx ha finito con la richiesta interrotta: è lui a spegnere l'attesa, e la si riaccende dopo.
    window.setTimeout(function () { if (attesa) attesa.classList.add('htmx-request'); }, 0);
    function vai() {
      if (document.visibilityState !== 'visible') return;
      document.removeEventListener('visibilitychange', vai);
      var fra = Math.max(0, Number(modulo.dataset.chiestaAlle || 0) + RIPRENDI_MS - Date.now());
      window.setTimeout(function () {
        var fine = function () {
          if (attesa) attesa.classList.remove('htmx-request');
          delete modulo.dataset.riprende;
        };
        window.htmx.ajax('POST', modulo.getAttribute('hx-post') + '?auto=true',
            { target: modulo.getAttribute('hx-target'), swap: 'outerHTML' }).then(fine, fine);
      }, fra);
    }
    if (document.visibilityState === 'visible') {
      vai();
    } else {
      document.addEventListener('visibilitychange', vai);
    }
  }

  // Senza risposta dal server: un errore di rete o una richiesta interrotta (stato 0). Un rifiuto del server ha una risposta,
  // e la dice lui.
  function senzaRisposta(event) {
    var modulo = event.detail && event.detail.elt;
    var xhr = event.detail && event.detail.xhr;
    if (!domanda(modulo) || (xhr && xhr.status > 0)) return;
    riprendi(modulo);
  }
  document.body.addEventListener('htmx:sendError', senzaRisposta);
  document.body.addEventListener('htmx:afterRequest', function (event) {
    if (event.detail && event.detail.failed) senzaRisposta(event);
  });
})();

/* ---------------------------------------------------------------------------
 * Il foglio «Riorganizza» resta aperto mentre si toccano i giorni (02/11).
 *
 * Luca: «Quando seleziono e deseleziono un giorno ricarica tutta la pagina, no deve rimanere la stessa schermata senza
 * ricaricare», e «Quando premo riorganizza deve mostrare la schermata coi grafici delle sedute spostate». Ogni tocco sui
 * giorni salvava con un invio normale, e il server rispondeva con la pagina intera: il
 * foglio si chiudeva, si riapriva e tornava in cima.
 *
 * Qui, dentro al foglio, il tocco su un giorno, le due settimane, «Vedi proposta» e «Nuova proposta» partono in sottofondo, e
 * della risposta - la stessa pagina che arriverebbe ricaricando - si prende il contenuto del foglio e si mette al posto di
 * quello di prima: il foglio resta aperto e il corpo resta dov'era. Dopo una proposta il foglio è al passo 2 (06/12) e il
 * corpo riparte dalla sua cima (o scorre fino all'errore, se il server ne ha scritto uno). L'anteprima nuova si prepara come
 * quella arrivata con la pagina. Senza script, o se la richiesta non va, resta la strada di prima: la pagina intera.
 * Le richieste sono quelle dei moduli, con il loro gettone: nessun indirizzo nuovo sul server.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  function innesta(html, dopo) {
    var arrivato = new DOMParser().parseFromString(html, 'text/html').getElementById('ripianifica');
    var foglio = document.getElementById('ripianifica');
    var vecchio = foglio && foglio.querySelector('.checkin-form');
    var nuovo = arrivato && arrivato.querySelector('.checkin-form');
    if (!vecchio || !nuovo) return false;
    var corpoDiPrima = vecchio.querySelector('.record-sheet-body');
    var dovEra = corpoDiPrima ? corpoDiPrima.scrollTop : 0;
    var qui = document.importNode(nuovo, true);
    vecchio.replaceWith(qui);
    if (window.htmx && typeof window.htmx.process === 'function') window.htmx.process(qui);
    var anteprima = qui.querySelector('[data-adapt]');
    if (anteprima && typeof window.myonoAnteprima === 'function') window.myonoAnteprima(anteprima);
    var corpo = qui.querySelector('.record-sheet-body');
    if (corpo) corpo.scrollTop = dovEra;
    var errore = qui.querySelector('[data-arrive-here]');
    if (errore) {
      errore.scrollIntoView({ block: 'center', behavior: 'smooth' });
    } else if (dopo === 'anteprima' && anteprima && corpo) {
      // Con la proposta il foglio è al passo 2 (06/12): si parte dalla sua cima, i trattini e la proposta.
      corpo.scrollTop = 0;
    }
    return true;
  }

  function vai(indirizzo, opzioni, dopo, riserva) {
    opzioni.credentials = 'same-origin';
    fetch(indirizzo, opzioni).then(function (risposta) {
      if (!risposta.ok || risposta.redirected && /\/login/.test(risposta.url)) throw new Error('no');
      return risposta.text();
    }).then(function (html) {
      if (!innesta(html, dopo)) riserva();
    }).catch(riserva);
  }

  document.addEventListener('click', function (event) {
    var collegamento = event.target.closest
        && event.target.closest('#ripianifica a.replan-week[href]');
    if (!collegamento || event.defaultPrevented || event.button || event.metaKey || event.ctrlKey || event.shiftKey) return;
    event.preventDefault();
    vai(collegamento.href, {}, null, function () { window.location.href = collegamento.href; });
  });

  document.addEventListener('submit', function (event) {
    var modulo = event.target;
    if (!(modulo instanceof HTMLFormElement) || event.defaultPrevented) return;
    if (['ripianifica-testo', 'ripianifica-tocco', 'ripianifica-ancora'].indexOf(modulo.id) < 0
        || !modulo.closest('#ripianifica')) return;
    if (typeof window.myonoRefuses === 'function' && window.myonoRefuses(modulo, event.submitter)) return;
    event.preventDefault();
    // I campi del modulo, anche quelli fuori che lo nominano con form= (la spunta del giorno), e il bottone premuto.
    var campi = new URLSearchParams();
    new FormData(modulo).forEach(function (valore, nome) { campi.append(nome, valore); });
    if (event.submitter && event.submitter.name) campi.append(event.submitter.name, event.submitter.value);
    vai(modulo.action, {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: campi.toString()
    }, modulo.id === 'ripianifica-tocco' ? null : 'anteprima', function () {
      // Senza il bottone premuto un invio a mano perde il giorno toccato: lo si rimette come campo.
      if (event.submitter && event.submitter.name && !modulo.querySelector('input[name="' + event.submitter.name + '"]')) {
        var campo = document.createElement('input');
        campo.type = 'hidden';
        campo.name = event.submitter.name;
        campo.value = event.submitter.value;
        modulo.appendChild(campo);
      }
      modulo.submit();
    });
  });

  /* La freccia del passo 2 (06/12, Luca: «facciamo a blocchi anche questa sezione»): torna al passo 1, che è già nel foglio,
     senza chiedere niente al server. La proposta resta dov'è, lontana: «Vedi proposta» ne chiede una nuova. Un tocco sui giorni
     da qui resta al passo 1 - il campo «anteprima» del suo modulo riportava al passo 2. */
  document.addEventListener('click', function (event) {
    var freccia = event.target instanceof Element && event.target.closest('#ripianifica [data-replan-back]');
    if (!freccia) return;
    var foglio = freccia.closest('#ripianifica');
    foglio.querySelectorAll('[data-replan-step]').forEach(function (passo) {
      passo.classList.toggle('is-away', passo.getAttribute('data-replan-step') !== '1');
    });
    var trattini = foglio.querySelectorAll('.replan-steps-head .plan-steps-dashes span');
    if (trattini[1]) trattini[1].classList.remove('is-on');
    var conto = foglio.querySelector('.replan-steps-head .plan-steps-count');
    if (conto && conto.getAttribute('data-step-one')) conto.textContent = conto.getAttribute('data-step-one');
    freccia.hidden = true;
    foglio.querySelectorAll('#ripianifica-tocco input[name="anteprima"]').forEach(function (campo) { campo.remove(); });
    var corpo = foglio.querySelector('.record-sheet-body');
    if (corpo) corpo.scrollTop = 0;
  });

  /* With a proposal the filled button is «Conferma la riorganizzazione», at the foot of step 2 since 11/12: writing again in
     either box hides it, and the new words are read with «Vedi proposta» or «Nuova proposta» before confirming (04/11). */
  document.addEventListener('input', function (event) {
    if (!(event.target instanceof Element)
        || ['ripianifica-parole', 'ripianifica-ancora-parole'].indexOf(event.target.id) < 0) return;
    var foglio = event.target.closest('#ripianifica');
    if (!foglio) return;
    foglio.querySelectorAll('[data-replan-apply]').forEach(function (conferma) { conferma.hidden = true; });
  });
})();

/* ---------------------------------------------------------------------------
 * Le feste (Luca, 02/10, il quinto gruppo dei mock «Myono in movimento»).
 *
 * Quattro occasioni - allenamento chiuso, record battuto, settimana completata, gara fatta - e dal 10/10 la quinta, una
 * seduta di oggi completata da un allenamento scritto a mano o arrivato da fuori (sulla home); ognuna una volta per
 * evento: la pagina che sa che e' successo scrive un segno (fragments/fest :: mark) con una chiave, e qui la festa parte
 * solo se quella chiave non e' gia' stata festeggiata su questo telefono (localStorage). Un evento troppo vecchio
 * (data-fest-since + data-fest-within) si segna senza festa. Una festa per pagina, anche se i segni sono due.
 *
 * Il disegno e' in CSS, quello del mock: un anello che si allarga, il disco dell'accento con la frase, e coriandoli nei
 * due colori della tavolozza. Resta in CSS: Lottie, la strada dei mock, e' stata lasciata il 03/10 (Luca: «scegli tu il metodo
 * migliore e piu' leggero»; docs/DECISIONI.md 2026-10-03 (4)). Con «riduci movimento» niente festa, ma l'evento si segna lo stesso.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var DURATA = 1900;

  function chiave(segno) {
    return 'myonoFest:' + segno.getAttribute('data-fest-key');
  }
  function festeggiato(segno) {
    try {
      return localStorage.getItem(chiave(segno)) === '1';
    } catch (e) { return true; }
  }
  function segna(segno) {
    try { localStorage.setItem(chiave(segno), '1'); } catch (e) { /* senza memoria non si festeggia: vedi festeggiato */ }
  }
  function vecchio(segno) {
    var da = Number(segno.getAttribute('data-fest-since'));
    var entro = Number(segno.getAttribute('data-fest-within'));
    return da > 0 && entro > 0 && Date.now() - da > entro;
  }

  function disegna(segno) {
    var festa = document.createElement('div');
    festa.className = 'fest-overlay';
    festa.setAttribute('aria-hidden', 'true');
    var anello = document.createElement('span');
    anello.className = 'fest-ring';
    festa.appendChild(anello);
    // Sedici coriandoli: la direzione di ognuno la scrive il foglio di stile (.fest-bit:nth-child), perche' uno stile
    // scritto da qui sarebbe uno stile in linea, e la regola della casa e' di non scriverne.
    for (var i = 0; i < 16; i++) {
      var pezzo = document.createElement('span');
      pezzo.className = 'fest-bit' + (i % 2 ? ' is-second' : '');
      festa.appendChild(pezzo);
    }
    var eroe = document.createElement('span');
    eroe.className = 'fest-hero';
    // L'icona della festa sopra la frase (03/10): e' gia' nel segno, nascosta (fragments/fest :: mark), e qui la si copia.
    var sagoma = segno.querySelector('svg');
    if (sagoma) {
      var icona = document.createElement('span');
      icona.className = 'fest-icon';
      icona.appendChild(sagoma.cloneNode(true));
      eroe.appendChild(icona);
    }
    var frase = document.createElement('span');
    frase.textContent = segno.getAttribute('data-fest-label') || '';
    eroe.appendChild(frase);
    festa.appendChild(eroe);
    document.body.appendChild(festa);
    window.setTimeout(function () { festa.remove(); }, DURATA);
    // Chi legge con lo schermo sente la frase, una volta.
    var voce = document.createElement('p');
    voce.className = 'sr-only';
    voce.setAttribute('role', 'status');
    voce.textContent = frase.textContent;
    document.body.appendChild(voce);
    window.setTimeout(function () { voce.remove(); }, DURATA + 1000);
  }

  function inizia(radice) {
    var lento = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    var fatta = false;
    (radice || document).querySelectorAll('[data-fest]').forEach(function (segno) {
      if (festeggiato(segno)) return;
      segna(segno);
      if (fatta || lento || vecchio(segno)) return;
      fatta = true;
      disegna(segno);
    });
  }

  inizia(document);
  window.myonoPagina.quando(inizia);
})();

/* ---------------------------------------------------------------------------
 * Il filo della barra in basso, con la campana sotto la pagina in cui si e'.
 *
 * Luca, 01/10, con una barra di riferimento: il bordino che sale «a campana» attorno all'icona accesa e che si sposta,
 * scorrendo, da quella di prima a quella nuova; dove nessuna icona e' accesa il filo e' piatto. Fino al 04/11 era il
 * contorno intero; dal 04/11 (la barra di vetro nero, Luca: «la linea solo bassa») corre solo sul bordo basso, da un angolo
 * all'altro, sfuma ai due capi e ha un bagliore suo: due passate dello stesso tracciato, piu' larghe e trasparenti, senza
 * filtri (un filtro si ridipinge a ogni fotogramma della corsa). Le icone non hanno bagliore («le icone dentro la barra senza
 * glow, linea colorata si'»): l'alone sotto la cima, che c'era dal 02/10, non c'e' piu'. Lo script toglie la riga in fondo
 * del `::before` (`has-wave`) solo dopo aver disegnato questo, quindi senza script resta quella.
 *
 * Un tracciato solo, rifatto da due numeri: dove sta la campana (cx) e quanto e' alta (h). I centri delle icone si misurano
 * sulla pagina, mai scritti qui. Fra Home, Calendario e Chat la pagina non si ricarica («Le tre pagine della barra», in
 * fondo al file) e la campana parte al tocco (myonoOnda.vai); arrivando da un'altra pagina, che si carica intera, quella
 * di prima lascia scritto dove stava la campana (sessionStorage) e la nuova la fa scorrere da li'. Nessun transform:
 * la barra e' fissa (vedi `.bottom-bar` in app.css), e qui cambia solo l'attributo `d` di un tracciato dentro di lei.
 * Con «riduci movimento» la campana e' gia' al suo posto.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var bar = document.querySelector('.bottom-bar');
  if (!bar || !document.createElementNS) return;

  var NS = 'http://www.w3.org/2000/svg';
  var CHIAVE = 'myonoBarWave';
  var RAGGIO = 18;      // il border-radius della barra (`.bottom-bar::before`)
  var FILO = 2;         // lo spessore del filo (04/11: da 1,5 a 2, solo in basso e con il bagliore)
  // Il doppio della velocità dal 07/11 (Luca: «raddoppia la velocità delle animazioni della linea sulla barra, sia di rimbalzo
  // che di tutto, di quando torna a posto»): la corsa in 210 ms (era 420), la gelatina in 500 (GELATINA_MS, era 1000), e
  // l'inseguimento e la molla fanno PASSI passi per fotogramma (insegui): la stessa curva, in metà del tempo.
  var DURATA = 210;
  var PASSI = 2;

  var svg = document.createElementNS(NS, 'svg');
  svg.setAttribute('class', 'bar-wave');
  svg.setAttribute('aria-hidden', 'true');
  var defs = document.createElementNS(NS, 'defs');
  var sfumatura = document.createElementNS(NS, 'linearGradient');
  sfumatura.setAttribute('id', 'bar-wave-ink');
  sfumatura.setAttribute('gradientUnits', 'userSpaceOnUse');
  // I colori dei due capi li mette il foglio di stile (.bar-wave-a, .bar-wave-b): sono variabili del tema e
  // dell'accento, e uno stile scritto qui sarebbe uno stile in linea, che la CSP non lascia passare. L'opacita' delle tappe
  // e' un attributo: il filo nasce dal nulla vicino all'angolo sinistro e ci torna vicino al destro.
  [[0, 'a', 0], [0.14, 'a', 1], [0.86, 'b', 1], [1, 'b', 0]].forEach(function (t) {
    var tappa = document.createElementNS(NS, 'stop');
    tappa.setAttribute('offset', String(t[0]));
    tappa.setAttribute('class', 'bar-wave-' + t[1]);
    tappa.setAttribute('stop-opacity', String(t[2]));
    sfumatura.appendChild(tappa);
  });
  defs.appendChild(sfumatura);
  svg.appendChild(defs);
  // Il filo e il suo bagliore: tre passate dello stesso tracciato, la piu' larga sotto. Il bagliore e' della linea, non
  // dell'icona (04/11).
  var passate = [[9, 0.10], [5, 0.22], [FILO, 1]].map(function (p) {
    var tratto = document.createElementNS(NS, 'path');
    tratto.setAttribute('fill', 'none');
    tratto.setAttribute('stroke', 'url(#bar-wave-ink)');
    tratto.setAttribute('stroke-width', String(p[0]));
    tratto.setAttribute('stroke-opacity', String(p[1]));
    tratto.setAttribute('stroke-linecap', 'round');
    tratto.setAttribute('stroke-linejoin', 'round');
    svg.appendChild(tratto);
    return tratto;
  });
  bar.insertBefore(svg, bar.firstChild);

  var attiva = bar.querySelector('.bar-icon[aria-current="page"]');
  var ora = { cx: 0, h: 0 };

  function misure() {
    return { w: bar.clientWidth, hb: bar.clientHeight };
  }

  /* Dove sta la campana e quanto e' larga: il centro dell'icona accesa, e la larghezza del suo posto nella fila. */
  /*
   * Il tetto a meta' strada fra la cima del disegno dell'icona e il bordo di sopra (Luca, 01/10, al terzo giro: «troppo alto,
   * a meta' strada tra fine icone e bordo superiore»), con la larghezza di sempre. **L'icona a riposo** (misuraIcona): fino al
   * 04/11 sera si misurava il disegno com'era in quel momento, e al dito alzato l'icona scelta era ancora 34 punti sopra la
   * barra (la classe che la alza si toglie dopo, e il ritorno e' animato) - la campana restava fuori dalla barra, a -10
   * invece che a 10 (Luca: «la campana rimane dilatata in alto»).
   */
  function bersaglio() {
    var m = misure();
    if (!attiva) return { cx: ora.cx || m.w / 2, h: 0, k: 1 };
    var riposo = misuraIcona(attiva);
    var piu = centroDelPiu();
    return { cx: piu === null ? riposo.cx : piu, h: riposo.h, k: 1 };
  }

  /**
   * Il centro del «+» quando la seconda barra e' aperta, o null. Con le tessere aperte la campana sta sotto il «+», alta come
   * sotto la pagina, anche aperte con un tocco e a dito alzato (06/11, Davide: «La campana deve spostarsi sul + e rimanerci
   * centrata anche quando apro le icone secondarie con tocco»): fino ad allora ci stava solo col dito giu' (sotto), e al
   * tocco tornava sotto la pagina. Il «+» non sale mai, quindi il suo disegno e' gia' quello a riposo.
   */
  function centroDelPiu() {
    var casella = document.getElementById('actions-toggle');
    var piu = bar.querySelector('.actions-fab');
    if (!casella || !casella.checked || !piu || !piu.getClientRects().length) return null;
    var p = piu.getBoundingClientRect();
    return p.left - bar.getBoundingClientRect().left + p.width / 2;
  }

  /*
   * La larghezza della campana, la stessa sotto ogni icona: quella del suo posto nella fila, ma non piu' di quanto lasciano le
   * icone agli estremi prima della curva dell'angolo. Fino al 06/10 sotto la Home la meta' verso l'angolo si accorciava
   * fino all'inizio della curva, e la campana era storta (Davide: «asimmetrica (lato sx poi chiuso), falla IDENTICA alla
   * campana sulle altre schede»). Ora le icone agli estremi hanno lo spazio (il padding di `.bottom-bar`), e questo tetto
   * tiene identiche le campane anche il giorno che lo spazio non bastasse. Misurata una volta per disposizione, non a ogni
   * fotogramma della corsa.
   */
  var larghezza = 84;
  function misuraCampana() {
    var m = misure();
    // Only the icons that are drawn take a place (22/12): the bar also holds the cells of the other style, hidden.
    var icone = Array.prototype.filter.call(bar.querySelectorAll('.bar-icon, .mic-fab'), function (icona) {
      return icona.getClientRects().length;
    });
    var larga = icone.length ? Math.min(100, (m.w - 36) / icone.length + 22) : 84;
    var r = bar.getBoundingClientRect();
    icone.forEach(function (icona) {
      var b = icona.getBoundingClientRect();
      var c = b.left - r.left + b.width / 2;
      larga = Math.min(larga, 2 * (c - RAGGIO), 2 * (m.w - RAGGIO - c));
    });
    larghezza = Math.max(0, larga);
  }
  function larghezzaCampana() {
    return larghezza;
  }

  /*
   * Il filo in basso, da destra a sinistra: dall'inizio della curva dell'angolo destro a quella del sinistro, e in mezzo la
   * campana, due curve a S con la cima tonda. Per un giro ha avuto il tetto piatto con gli angoli smussati, e Luca l'ha
   * rimessa tonda tenendo l'altezza nuova (01/10: «lascia il tetto a meta' strada ma rimetti tetto tutto tondo»). Larga
   * uguale sotto ogni icona (larghezzaCampana), e dal 06/10 intera anche sotto la Home. Fino al 04/11 era il contorno intero
   * della barra; dal 04/11 il bordo basso soltanto, e la curva e' la stessa.
   */
  /*
   * a: l'angolo della cima, 0 dritta in su (04/11, la campana elastico): con il dito fuori dalla barra la cima ruota attorno
   * alla base e punta il dito, alla stessa distanza; i piedi e le maniglie basse restano fermi e la testa si piega. Con a = 0
   * il tracciato e' quello di sempre.
   */
  function tracciato(cx, h, k, a) {
    var m = misure();
    var i = FILO / 2;
    var w = m.w;
    var hb = m.hb;
    cx = Math.max(RAGGIO + 12, Math.min(w - RAGGIO - 12, cx));
    // Larga come sotto il Calendario, su tutte le icone (Luca, 02/10: «campana di home troppo stretta, uguale a quella su
    // calendario, identica, e raccorda con bordo barra»). I due limiti restano per una campana che parte da dove l'aveva
    // lasciata una pagina con un'altra misura.
    // k: 1 la campana di sempre, ALLARGATA sotto l'icona che il dito ha scelto (04/11).
    var meta = larghezzaCampana() / 2 * (k || 1);
    var destra = Math.min(cx + meta, w - RAGGIO);
    var sinistra = Math.max(cx - meta, RAGGIO);
    var giu = hb - i;
    var seno = Math.sin(a || 0);
    var coseno = Math.cos(a || 0);
    // La cima a h dalla base, sulla retta dell'angolo; il lato della testa ruota con lei (con a = 0: (cx, giu - h) e (1, 0)).
    var cimaX = cx + seno * h;
    var cimaY = giu - coseno * h;
    var dx = (destra - cx) * 0.8;
    var sx = (cx - sinistra) * 0.8;
    function n(v) { return Math.round(v * 100) / 100; }
    return 'M' + (w - RAGGIO) + ' ' + giu
      + ' L' + n(destra) + ' ' + giu
      + ' C' + n(cx + (destra - cx) * 0.4) + ' ' + giu + ' ' + n(cimaX + coseno * dx) + ' ' + n(cimaY + seno * dx) + ' '
      + n(cimaX) + ' ' + n(cimaY)
      + ' C' + n(cimaX - coseno * sx) + ' ' + n(cimaY - seno * sx) + ' ' + n(cx - (cx - sinistra) * 0.4) + ' ' + giu + ' '
      + n(sinistra) + ' ' + giu
      + ' L' + RAGGIO + ' ' + giu;
  }

  function disegna(stato) {
    var m = misure();
    svg.setAttribute('viewBox', '0 0 ' + m.w + ' ' + m.hb);
    sfumatura.setAttribute('x1', '0');
    sfumatura.setAttribute('x2', String(m.w));
    var d = tracciato(stato.cx, stato.h, stato.k, stato.a);
    passate.forEach(function (tratto) { tratto.setAttribute('d', d); });
    ora = stato;
  }

  function ricorda() {
    try {
      var m = misure();
      sessionStorage.setItem(CHIAVE, JSON.stringify({ cx: ora.cx / m.w, h: ora.h / m.hb }));
    } catch (e) { /* senza memoria la prossima pagina parte gia' al suo posto */ }
  }

  function prima() {
    try {
      var v = JSON.parse(sessionStorage.getItem(CHIAVE) || 'null');
      var m = misure();
      if (v && isFinite(v.cx) && isFinite(v.h)) return { cx: v.cx * m.w, h: v.h * m.hb };
    } catch (e) { /* idem */ }
    return null;
  }

  /*
   * IL RITORNO A GELATINA (04/11, Luca: «quando stacco il dito e lei torna alla dimensione base nella barra, fa un po' come
   * una gelatina, fa qualche fluttuazione, qualche rimbalzo e poi torna normale»). Da alzata (piu' alta, allargata o piegata
   * dall'elastico) la campana scende con una molla smorzata: passa sotto la misura di riposo, risale, e si ferma in
   * GELATINA_MS (1000 fino al 07/11, poi la metà con tutto il resto della campana). Il centro scorre come sempre. Con «riduci
   * movimento» e' gia' al suo posto.
   */
  var GELATINA_MS = 500;
  function gelatina(p) {
    return p >= 1 ? 1 : 1 - Math.exp(-4.2 * p) * Math.cos(4.4 * Math.PI * p);
  }

  var corsa = 0;
  /** Il passo piu' lungo che la corsa della campana conta per un fotogramma: due fotogrammi a 60 al secondo. */
  var FOTOGRAMMA_MAX = 34;

  function scorri(da, a) {
    var lento = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    // Dal piatto la campana sale sul posto, e verso il piatto scende dove stava: scorrere a terra non si vedrebbe.
    if (da.h === 0) da = { cx: a.cx, h: 0 };
    if (a.h === 0) a = { cx: da.cx, h: 0 };
    if (lento || (Math.abs(da.cx - a.cx) < 0.5 && Math.abs(da.h - a.h) < 0.5 && Math.abs((da.k || 1) - (a.k || 1)) < 0.01)) {
      disegna(a);
      return;
    }
    // Il tempo della corsa si conta un fotogramma alla volta, e un fotogramma vale al piu' FOTOGRAMMA_MAX (05/11, Luca: «La
    // barra stuttera»). Il cambio di pagina blocca lo schermo per 200-350 ms su un telefono; contando dall'inizio, al
    // fotogramma dopo la campana saltava avanti di colpo. Ora il blocco e' una pausa, e la corsa riprende dove era.
    var ultimo = null;
    var trascorso = 0;
    var mia = ++corsa;
    var scende = da.h > a.h + 1 || (da.k || 1) > (a.k || 1) + 0.01 || Math.abs(da.a || 0) > 0.01;
    var quanto = scende ? GELATINA_MS : DURATA;
    function passo(t) {
      if (mia !== corsa) return;
      if (ultimo !== null) trascorso += Math.min(t - ultimo, FOTOGRAMMA_MAX);
      ultimo = t;
      var p = Math.min(1, trascorso / quanto);
      var liscia = p < 0.5 ? 4 * p * p * p : 1 - Math.pow(-2 * p + 2, 3) / 2;   // easeInOutCubic
      var e = scende ? gelatina(p) : liscia;
      var kDa = da.k || 1;
      var kA = a.k || 1;
      var aDa = da.a || 0;
      disegna({ cx: da.cx + (a.cx - da.cx) * liscia, h: da.h + (a.h - da.h) * e, k: kDa + (kA - kDa) * e,
        a: aDa + ((a.a || 0) - aDa) * e });
      if (p < 1) requestAnimationFrame(passo);
    }
    requestAnimationFrame(passo);
  }

  misuraCampana();
  var arrivo = bersaglio();
  scorri(prima() || arrivo, arrivo);
  bar.classList.add('has-wave');

  // La barra cambia larghezza ruotando il telefono: si rifa' tutto al suo posto, senza corsa. Solo se la misura e' cambiata
  // davvero: l'osservatore chiama anche appena acceso, e fermerebbe la corsa d'arrivo.
  var misurata = misure();
  if (window.ResizeObserver) {
    new ResizeObserver(function () {
      var m = misure();
      if (m.w === misurata.w && m.hb === misurata.hb) return;
      misurata = m;
      corsa++;
      misuraCampana();
      disegna(bersaglio());
    }).observe(bar);
  }
  // E quando le icone hanno finito di cambiare misura (04/11, Luca: «la campana rimane dilatata in alto»): stringendosi
  // scorrendo, la barra arriva alla misura nuova prima delle icone, e l'ultima misura dell'osservatore le trovava ancora
  // grandi - la cima dell'icona piu' in alto, la campana piu' alta della barra. Le transizioni dei figli arrivano qui.
  // Solo una misura: un colore che finisce di cambiare fermerebbe a meta' la corsa d'arrivo.
  bar.addEventListener('transitionend', function (event) {
    if (meta_ || !/width|height|margin|padding/.test(event.propertyName)) return;
    corsa++;
    disegna(bersaglio());
  });
  window.addEventListener('pagehide', function () {
    ora = bersaglio();
    ricorda();
  });

  // Per le pagine che arrivano senza ricaricare (in fondo al file): la campana parte verso l'icona toccata
  // subito, al tocco, mentre il contenuto e' ancora per strada.
  /*
   * LA CAMPANA SEGUE IL DITO (Luca, 04/11: «La campana sulla barra home deve sempre seguire dove sta toccando il dito [...] E
   * quando si attiva un'icona, la campana si ferma su quell'icona e si espande insieme a lei»; il mock approvato). Mentre il
   * dito e' sulla barra (il gesto, piu' su: «TUTTA LA BARRA»), la campana sta sotto il dito, alta come sempre; sull'icona che
   * il dito ingrandisce si ferma al suo centro e si allarga con lei: ALLARGATA volte piu' larga, e dal 04/11 sera alta fin
   * sopra l'icona, che sale sopra il dito (`--icona-alzata`, la regola `.is-chosen`: «ora rimane tutto nascosto dal dito»). Alzato il dito, torna alla pagina in cui si e' (lascia), o va a
   * quella nuova (vai). Un inseguimento morbido, un passo verso il bersaglio a ogni fotogramma, e mai un transform: cambia
   * solo l'attributo `d`. Con «riduci movimento» va subito al suo posto.
   */
  var ALLARGATA = 1.5;     // come l'icona e le tessere (04/11, «come le secondarie»)
  var meta_ = null;        // dove deve andare mentre il dito e' giu', o null
  var inseguo = false;
  /*
   * LA CAMPANA ELASTICO (Luca, 04/11, con il mock approvato: «nel momento in cui esci lei rimanesse ancora bloccata come è
   * ora ma si comportasse come una specie di elastico collegato al dito da un filo invisibile [...] la base della campana non
   * si muove [...] la lunghezza della campana in verticale rimane fissa, ma il vertice della campana si muove in linea retta
   * puntando a dove sta toccando il dito»; e «quando stacco il dito torna normale e se torno nella barra col dito riprende a
   * comportarsi come prima»). Con il dito fuori dalla barra (`tira`) la cima ruota verso il dito, non oltre ELASTICO_MAX, con
   * una molla (MOLLA, ATTRITO) che arriva e rimbalza appena: «quasi liquida». Il dito che torna sulla barra (`dito`) e il dito
   * alzato (`lascia`) la rimettono dritta.
   */
  var ELASTICO_MAX = 55 * Math.PI / 180;
  var MOLLA = 0.16;
  var ATTRITO = 0.74;
  var tiro = null;         // il punto del dito fuori dalla barra, o null
  var velocita = 0;        // dell'angolo, per la molla

  /** Il centro di un'icona e le due altezze della campana sotto di lei: come sempre, e allargata con l'icona cresciuta. */
  function misuraIcona(icona) {
    var m = misure();
    var r = bar.getBoundingClientRect();
    var a = icona.getBoundingClientRect();
    var segno = icona.querySelector('svg');
    // L'altezza del segno senza lo `scale` (lo stile calcolato non lo conta), e la sua cima a riposo, centrato nell'icona.
    var alto = segno ? parseFloat(getComputedStyle(segno).height) || 24 : 24;
    var cima = a.top - r.top + (a.height - alto) / 2;
    var tetto = FILO / 2 + (cima - FILO / 2) / 2;
    var h = Math.max(0, m.hb - FILO / 2 - tetto);
    // Allargata: la cima sopra l'icona scelta, che sale di --icona-alzata e cresce a 1,5 (mezzo quarto della sua altezza
    // per lato), con otto punti d'aria. Esce dalla barra verso l'alto, come le tessere stanno sopra di lei.
    var alzata = parseFloat(getComputedStyle(bar).getPropertyValue('--icona-alzata')) || 0;
    var cimaSu = cima - alzata - alto * 0.25 - 8;
    return { cx: a.left - r.left + a.width / 2, h: h, hGrande: Math.max(h, m.hb - FILO / 2 - cimaSu) };
  }

  function insegui() {
    if (!meta_) {
      inseguo = false;
      return;
    }
    var lento = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    var f = lento ? 1 : 0.35;
    var da = { cx: ora.cx, h: ora.h, k: ora.k || 1, a: ora.a || 0 };
    var a = meta_;
    // Sotto un elemento (l'icona scelta, il «+») il centro si rimisura a ogni fotogramma: la barra ridotta torna intera sotto
    // il dito, e il centro di prima resterebbe indietro di quanto la barra si allarga (05/11, il «+»).
    if (a.sotto) {
      var barraOra = bar.getBoundingClientRect();
      var sottoOra = a.sotto.getBoundingClientRect();
      a.cx = sottoOra.left - barraOra.left + sottoOra.width / 2;
    }
    // L'angolo verso il dito, dalla base della campana (il centro sul bordo basso); dritto quando il dito e' sulla barra.
    var verso = 0;
    if (tiro) {
      var r = bar.getBoundingClientRect();
      var baseX = r.left + da.cx;
      var baseY = r.top + misure().hb - FILO / 2;
      verso = Math.atan2(tiro.x - baseX, baseY - tiro.y);
      verso = Math.max(-ELASTICO_MAX, Math.min(ELASTICO_MAX, verso));
    }
    var angolo = da.a;
    if (lento) {
      angolo = verso;
      velocita = 0;
    }
    // PASSI passi per fotogramma (07/11): la molla e l'inseguimento arrivano nella metà del tempo, con la stessa curva.
    for (var passo = 0; passo < PASSI; passo++) {
      if (!lento) {
        velocita = (velocita + (verso - angolo) * MOLLA) * ATTRITO;
        angolo += velocita;
      }
      da = { cx: da.cx + (a.cx - da.cx) * f, h: da.h + (a.h - da.h) * f, k: da.k + (a.k - da.k) * f, a: angolo };
    }
    disegna(da);
    requestAnimationFrame(insegui);
  }

  window.myonoOnda = {
    vai: function (icona) {
      attiva = icona;
      meta_ = null;
      tiro = null;
      scorri(ora, bersaglio());
    },
    /** Il dito sulla barra: x del dito (della pagina); l'icona che ha scelto, o null fra due icone e sul «+». */
    dito: function (x, icona) {
      var icone = bar.querySelectorAll('.bar-icon');
      if (!icone.length) return;
      var base = misuraIcona(icona || attiva || icone[0]);
      if (icona) {
        meta_ = { cx: base.cx, h: base.hGrande, k: ALLARGATA, sotto: icona };
      } else {
        var r = bar.getBoundingClientRect();
        meta_ = { cx: x - r.left, h: base.h, k: 1 };
      }
      tiro = null;             // tornato sulla barra: la campana si raddrizza e torna a seguire le icone
      corsa++;                 // una corsa in volo si ferma: ora comanda il dito
      if (!ora.h) ora = { cx: meta_.cx, h: 0, k: meta_.k, a: 0 };
      if (!inseguo) {
        inseguo = true;
        requestAnimationFrame(insegui);
      }
    },
    /**
     * Il dito fuori dalla barra, in coordinate della pagina: la campana resta dov'era, alzata, e la cima punta il dito. Solo
     * se il dito l'aveva gia' alzata su un'icona; altrimenti non c'e' niente da tirare.
     */
    tira: function (x, y) {
      if (!meta_) return;
      tiro = { x: x, y: y };
      if (!inseguo) {
        inseguo = true;
        requestAnimationFrame(insegui);
      }
    },
    /**
     * Ferma sotto il «+», alta come sempre: il dito ci e' sopra, o e' salito alle tessere che il «+» ha aperto (05/11, Luca:
     * «Quando scorro il dito sul + attivando icone secondarie la barra deve sempre centrarsi bene su icona +»). Il centro e'
     * quello del «+», non la x del dito, e si rimisura a ogni fotogramma (insegui).
     */
    sotto: function (elemento) {
      var icone = bar.querySelectorAll('.bar-icon');
      if (!icone.length || !elemento) return;
      var base = misuraIcona(attiva || icone[0]);
      var r = bar.getBoundingClientRect();
      var e = elemento.getBoundingClientRect();
      meta_ = { cx: e.left - r.left + e.width / 2, h: base.h, k: 1, sotto: elemento };
      tiro = null;             // sul «+» la campana sta dritta
      corsa++;
      if (!ora.h) ora = { cx: meta_.cx, h: 0, k: 1, a: 0 };
      if (!inseguo) {
        inseguo = true;
        requestAnimationFrame(insegui);
      }
    },
    /**
     * Il dito alzato: la campana torna dritta, con la sua corsa, sotto la pagina in cui si e' - o sotto il «+», se la seconda
     * barra e' rimasta aperta (bersaglio).
     */
    lascia: function () {
      tiro = null;
      velocita = 0;
      if (!meta_) return;
      meta_ = null;
      scorri(ora, bersaglio());
    },
    /**
     * La seconda barra si e' aperta o chiusa: la campana va sotto il «+» o torna sotto la pagina. Col dito giu' comanda il
     * dito, e ci pensa lascia quando si alza.
     */
    barra: function () {
      if (meta_) return;
      scorri(ora, bersaglio());
    }
  };
})();

/* -------------------------------------------------------------------------
 * La barra in basso si stringe scorrendo in giu' e torna com'era scorrendo in su.
 *
 * Luca, 02/11: «deve rimpicciolirsi quando scorro giù e tornare normale quando scorro su con animazione graduale di
 * ridimensionamento». Qui solo la classe `is-small`; le misure e la corsa graduale le scrive app.css (`.bottom-bar.is-small`),
 * e la campana la ridisegna da se' il suo ResizeObserver, qui sopra. Un passo sotto gli otto punti non conta (il dito che
 * trema), e in cima alla pagina la barra e' sempre intera. Una pagina nuova (Home, Calendario, Chat senza ricaricare) la
 * riapre intera, e anche il dito che la tocca (Luca, 05/11: «Quando passo il dito sulla barra se era ridotta deve tornare
 * alla dimensione normale»): le icone tornano grandi sotto il dito che le sceglie, e la campana con loro.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";
  var barra = document.querySelector('nav.bottom-bar');
  if (!barra) return;
  var SOGLIA = 8;
  var CIMA = 64;
  var prima = window.scrollY;
  var inCoda = false;
  window.addEventListener('scroll', function () {
    if (inCoda) return;
    inCoda = true;
    window.requestAnimationFrame(function () {
      inCoda = false;
      var adesso = window.scrollY;
      var passo = adesso - prima;
      if (Math.abs(passo) < SOGLIA && adesso > CIMA) return;
      barra.classList.toggle('is-small', passo > 0 && adesso > CIMA);
      prima = adesso;
    });
  }, { passive: true });
  window.myonoPagina.quando(function () {
    barra.classList.remove('is-small');
    prima = window.scrollY;
  });
  // Il dito sulla barra: intera subito, e lo scorrimento riparte da qui.
  barra.addEventListener('pointerdown', function () {
    barra.classList.remove('is-small');
    prima = window.scrollY;
  }, { passive: true });
})();

/*
 * «Leggi tutto» sotto un parere della Home: la piega aperta si segna sul suo contenitore, e il foglio
 * di stile toglie il taglio a tre righe e unisce il riquadro alla riga per rispondere
 * (`.box-comment.is-advice-open`). Era un :has() nel foglio, che rifaceva lo stile di tutta la Home a
 * ogni fotogramma delle animazioni d'arrivo (01/10, «il cambio di pagina e' troppo lento»: vedi
 * app.css, «the verdict, then Espandi»). Sul documento e in cattura: `toggle` non risale, e i pareri
 * arrivano anche con uno scambio HTMX.
 */
document.addEventListener('toggle', function (event) {
  var piega = event.target;
  if (!piega.classList || !piega.classList.contains('advice-more')) return;
  var contenitore = piega.closest('.box-comment');
  if (contenitore) contenitore.classList.toggle('is-advice-open', piega.open);
}, true);

/* ---------------------------------------------------------------------------
 * Le tre pagine della barra, senza ricaricare.
 *
 * Luca, 01/10, dopo aver visto la campana scorrere solo ARRIVANDO su una pagina nuova: «quando si sposta
 * ricarica la pagina, NO! Animazione fluida senza ricaricamenti della pagina». Quindi fra Home, Calendario
 * e Chat la pagina resta la stessa: al tocco la campana parte subito verso l'icona, il contenuto nuovo si
 * chiede al server come pagina intera (lo stesso indirizzo, senza intestazioni HTMX: e' la pagina che
 * avrebbe avuto ricaricando) e si sostituisce solo il <main>, piu' il titolo, gli avvisi di
 * configurazione e il cassetto. La barra non si tocca mai.
 *
 * Il resto di app.js e' nato per pagine intere: i moduli che preparano il contenuto si rifanno con
 * myonoPagina (in cima al file), e chi si riaggancia gia' a htmx:afterSwap riceve lo stesso evento sul
 * <main> nuovo.
 *
 * Si passa alla pagina intera, come prima, ogni volta che non si e' sicuri: un tasto modificatore, una
 * pagina di partenza o d'arrivo che non e' una delle tre, un rinvio del server (la sessione scaduta porta
 * al login), una risposta senza <main>, uno script nel contenuto che questo file non conosce (oggi:
 * nessuno dal 04/11), o un errore di rete. La lettura della salute sul telefono, che nell'app sta sulla Home, si sa rifare
 * dal 04/11 (health-sync.js, myonoHealthSync): fino ad allora la Home dell'app si caricava sempre intera, e ogni tocco della
 * barra da o verso la Home era una pagina nera in mezzo e la barra che ripartiva (Luca: «La barra stuttera e ricarica
 * sempre la pagina con una schermata nera in mezzo. No, deve essere tutto fluido»).
 * E «indietro» rifa' lo stesso giro, all'indirizzo a cui si torna.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var bar = document.querySelector('.bottom-bar');
  if (!bar || !window.fetch || !window.DOMParser || !window.history || !window.history.pushState) return;

  var PAGINE = ['/dashboard', '/planned', '/chat'];
  // Gli script che possono arrivare dentro al contenuto e che si sanno caricare una volta sola.
  var SCRIPT_NOTI = ['/js/story.js', '/js/run.js', '/js/health-sync.js'];
  var inCorso = null;

  /*
   * Le pagine pronte prima del tocco (Luca, 01/10: «il cambio di pagina e' troppo lento»).
   *
   * Misurato su un telefono simulato (processore quattro volte piu' lento, 150 ms di rete): dal tocco al
   * contenuto nuovo 250-640 ms, quasi tutti di attesa - la richiesta parte al click, che sul telefono
   * arriva quando il dito si alza, e poi c'e' il viaggio. Quindi la pagina si chiede PRIMA: al primo
   * contatto del dito con l'icona, e, a telefono fermo dopo l'arrivo su una delle tre, le altre due. Una
   * pagina pronta vale TRENTA secondi (poi si richiede: e' la pagina di adesso che si vuole vedere, non
   * quella di un minuto fa), e ogni invio - un messaggio, una spunta, un salvataggio - le butta tutte,
   * perche' potrebbe averle cambiate. Al massimo due alla volta: le pagine sono tre, e quella in cui si
   * e' non si prepara. Chiedere queste tre pagine non scrive niente (misurato sul database, 01/10) - tranne
   * i messaggi che il coach scrive da solo (dal 05/11, che restano da leggere) - e la chat preparata non
   * segna niente come visto: lo dice al server l'intestazione X-Myono-Ahead, e solo quando la si mostra lo
   * script manda /chat/vista (06/11). Con il risparmio dati del telefono acceso la preparazione a telefono
   * fermo non parte.
   *
   * E PRONTA VUOL DIRE GIA' LETTA (09/11, Luca: «il passaggio alle altre schede da barra rapida è lento, deve essere il più
   * possibile immediato»). Misurato di nuovo, stesso telefono simulato: la pagina pronta c'era da secondi, eppure dal dito
   * alzato al contenuto nuovo passavano 350-625 ms, tutti di lavoro - leggere l'HTML, copiarlo nel documento, avviare htmx e
   * i moduli - prima del primo disegno; e una pagina pronta da piu' di trenta secondi tornava a 975 ms, perche' nessuno la
   * richiedeva. Quindi l'HTML si legge a telefono fermo, appena arriva (`una.doc`); finche' si tocca lo schermo le pagine
   * scadute si richiedono, al piu' una volta ogni VALIDITA (`rinfresca`); e lo scambio disegna prima e avvia dopo (sotto).
   */
  var VALIDITA = 30000;
  var pronte = {};
  var ultimoGiro = 0;

  function leggi(testo) {
    return new DOMParser().parseFromString(testo, 'text/html');
  }

  function aTelefonoFermo(fa) {
    if (window.requestIdleCallback) window.requestIdleCallback(fa, { timeout: 1000 });
    else window.setTimeout(fa, 50);
  }

  // Una pagina preparata in sottofondo lo dice al server (06/11): la chat chiesta cosi' non segna i messaggi del coach come
  // visti, o il pallino del fumetto si spegneva pochi secondi dopo l'apertura della Home senza che nessuno avesse guardato.
  function chiedi(href, preparata) {
    var testate = { Accept: 'text/html' };
    if (preparata) testate['X-Myono-Ahead'] = '1';
    return fetch(href, { credentials: 'same-origin', headers: testate })
      .then(function (risposta) {
        var finale = new URL(risposta.url || href);
        if (!risposta.ok || risposta.redirected || finale.pathname !== new URL(href).pathname) {
          throw new Error('pagina intera');
        }
        return risposta.text();
      });
  }

  /** The words of an address that only say where the home opens: the page the server draws is the same without them. */
  var DOVE_SI_APRE = ['tab', 'pasto'];

  /**
   * What a ready page answers to: its address, query included, without the words above (23/12). It was the path alone, so the
   * home asked for ahead answered «/dashboard?tab=feed» too: from the Calendar every part of the bar opened «Oggi».
   */
  function chiaveDi(indirizzo) {
    var suo = new URL(indirizzo, window.location.href);
    DOVE_SI_APRE.forEach(function (parola) { suo.searchParams.delete(parola); });
    return suo.pathname + suo.search;
  }

  function pronta(chiave) {
    var una = pronte[chiave];
    if (una && Date.now() - una.at < VALIDITA) return una;
    delete pronte[chiave];
    return null;
  }

  function prepara(href) {
    var chiave = chiaveDi(href);
    var dove = new URL(chiave, window.location.href);
    if (!suaPagina(dove.pathname) || dove.pathname === window.location.pathname || pronta(chiave)) return;
    var testo = chiedi(dove.href, true);
    var una = { testo: testo, at: Date.now(), doc: null };
    pronte[chiave] = una;
    testo.then(function (arrivato) {
      aTelefonoFermo(function () { if (pronte[chiave] === una && !una.doc) una.doc = leggi(arrivato); });
    }, function () {
      if (pronte[chiave] === una) delete pronte[chiave];
    });
  }

  /** A home asked for ahead opens on the part its address names: the parts are all in it, and home-tabs.js does the rest. */
  function apriLaParte(main, dove) {
    var parte = dove.searchParams.get('tab');
    if (parte && main.querySelector('.home-slide[data-slide="' + CSS.escape(parte) + '"]')) main.dataset.homeTab = parte;
  }

  function dimentica() {
    pronte = {};
  }
  // The home of the other look is another page (22/12): what was prepared in the old one is thrown away.
  document.addEventListener('style-changed', dimentica);
  // And so is the home prepared with the other drawing of the silhouette (24/12).
  document.addEventListener('figure-changed', dimentica);

  // «Ho visto la chat», con il gettone dei moduli della pagina nuova: lo scambio l'ha appena copiato nella testata.
  function vista() {
    var token = document.querySelector('meta[name="_csrf"]');
    var testata = document.querySelector('meta[name="_csrf_header"]');
    var testate = {};
    if (token && testata && token.content && testata.content) testate[testata.content] = token.content;
    dimentica();
    fetch('/chat/vista', { method: 'POST', credentials: 'same-origin', headers: testate }).catch(function () {});
  }

  function preparaLeAltre() {
    var conn = navigator.connection;
    if ((conn && conn.saveData) || !qui()) return;
    ultimoGiro = Date.now();
    var fa = function () {
      // Not the parts of the home (Vetro, 22/12): they are the home itself with a tab open, asked for when touched.
      bar.querySelectorAll('.bar-icon[href]:not(.bar-part)').forEach(function (icona) { prepara(icona.getAttribute('href')); });
    };
    if (window.requestIdleCallback) window.requestIdleCallback(fa, { timeout: 3000 });
    else window.setTimeout(fa, 1500);
  }

  // L'indirizzo del contenuto che si vede: «indietro» su un'ancora della stessa pagina non cambia pagina.
  var mostrato = window.location.pathname;
  // Quando il contenuto di adesso e' arrivato: il ridisegno sul posto aspetta che l'anello abbia finito il suo primo giro.
  var arrivatoAlle = Date.now();

  function suaPagina(percorso) {
    return PAGINE.indexOf(percorso) >= 0;
  }

  function qui() {
    return suaPagina(window.location.pathname)
        && document.querySelector('main.app-shell');
  }

  function percorsoDi(src) {
    try {
      return new URL(src, window.location.href).pathname;
    } catch (e) {
      return src;
    }
  }

  function noto(src) {
    var percorso = percorsoDi(src);
    return SCRIPT_NOTI.some(function (n) { return percorso.indexOf(n.replace('.js', '')) === 0; });
  }

  function accendi(percorso) {
    var icona = null;
    // The parts of the home (Vetro) share the home's address: the page is one icon, and on the home home-tabs.js lights
    // the part in view. Away from it no part stays lit.
    bar.querySelectorAll('.bar-icon:not(.bar-part)').forEach(function (una) {
      var sua = una.getAttribute('href') && percorsoDi(una.getAttribute('href')) === percorso;
      if (sua) {
        una.setAttribute('aria-current', 'page');
        icona = una;
      } else {
        una.removeAttribute('aria-current');
      }
    });
    if (percorso !== '/dashboard') {
      bar.querySelectorAll('[data-home-part]').forEach(function (una) {
        una.classList.remove('is-on');
        if (una.classList.contains('bar-part')) una.removeAttribute('aria-current');
      });
    }
    if (window.myonoOnda) window.myonoOnda.vai(icona);
  }

  function interaPagina(url) {
    window.location.href = url;
  }

  /**
   * What a page is dressed in: app.css and app.js, with their fingerprints (myonoPageFiles), and since 23/12 the style. The home
   * has another page for each style, so an app left open in Bento while the account passed to Vetro, from another phone or with
   * V299, dressed one in the clothes of the other.
   */
  function releaseOf(root) {
    return window.myonoPageFiles(root) + ' ' + root.documentElement.getAttribute('data-style');
  }

  // Dopo il prossimo disegno: il fotogramma parte, e il lavoro subito dietro. Una pagina nascosta non disegna, e lo
  // stesso lavoro parte dopo un decimo di secondo; una volta sola.
  function dopoIlDisegno(fa) {
    var fatto = false;
    var una = function () {
      if (fatto) return;
      fatto = true;
      fa();
    };
    window.requestAnimationFrame(function () { window.setTimeout(una, 0); });
    window.setTimeout(una, 100);
  }

  /**
   * The notices of the frame, above the page. Those inside the page come and go with it: the home draws its own under «Oggi»
   * (06/12), and taken for the frame's they were on it twice coming from the calendar, and lost going there (23/12).
   */
  function avvisiDelGuscio(root) {
    return Array.prototype.filter.call(root.querySelectorAll('.setup-banners'), function (una) {
      return !una.closest('main.app-shell');
    })[0] || null;
  }

  /**
   * Il contenuto nuovo al posto di quello di prima. {@code fermo}: la stessa pagina ridisegnata dopo un comando che resta
   * qui ({@link #restaQui}) - niente animazione d'arrivo, niente storia, e la vista dov'era.
   */
  function scambia(doc, url, conStoria, fermo) {
    // Un rilascio nel frattempo (03/12, Luca con lo storico nuovo senza stile e i bottoni fermi: «Non è come i mock e
    // bottoni non funzionano»): lo scambio cambia il <main> e tiene la testata, quindi un'app aperta prima del deploy
    // vestiva la pagina nuova con il foglio di stile e lo script di prima. Se la pagina arriva con un app.css o un app.js
    // diversi - l'impronta del contenuto è nell'indirizzo - si carica intera.
    if (releaseOf(doc) !== releaseOf(document)) {
      interaPagina(url);
      return;
    }
    var nuovo = doc.querySelector('main.app-shell');
    var vecchio = document.querySelector('main.app-shell');
    // Il fumetto aperto e le cose appese al contenuto di prima: lo stesso segnale di uno scambio HTMX.
    vecchio.dispatchEvent(new CustomEvent('htmx:beforeSwap', { bubbles: true, detail: { target: vecchio } }));

    document.title = doc.title;
    // Il gettone dei moduli, dalla pagina nuova (06/10). HTMX lo manda nell'intestazione da queste due righe della
    // testata, che lo scambio non toccava: dopo un rilascio, o una sessione scaduta, la pagina nuova arrivava con una
    // sessione nuova (il «ricordami») e il suo gettone, e la testata mandava quello della sessione di prima. Spring
    // legge l'intestazione prima del campo del modulo: ogni invio della chat era un 403, e il messaggio non partiva
    // (Luca, 06/10: «appare per un istante "Myono sta scrivendo" ma poi il mio messaggio non viene inviato»). Il
    // contenuto si cambia sul posto e non l'elemento, perche' la scelta del colore tiene l'elemento.
    ['_csrf', '_csrf_header'].forEach(function (nome) {
      var mio = document.querySelector('meta[name="' + nome + '"]');
      var suo = doc.querySelector('meta[name="' + nome + '"]');
      if (mio && suo) mio.setAttribute('content', suo.getAttribute('content') || '');
    });
    var avvisi = avvisiDelGuscio(document);
    var avvisiNuovi = avvisiDelGuscio(doc);
    if (avvisi && avvisiNuovi) avvisi.replaceWith(document.importNode(avvisiNuovi, true));
    else if (avvisi) avvisi.remove();
    else if (avvisiNuovi) vecchio.before(document.importNode(avvisiNuovi, true));
    // Il cassetto: dice dov'e' l'atleta. Si cambia il contenuto e non il pannello, che ha il suo ascolto.
    var cassetto = document.querySelector('.menu-panel');
    var cassettoNuovo = doc.querySelector('.menu-panel');
    if (cassetto && cassettoNuovo) cassetto.innerHTML = cassettoNuovo.innerHTML;
    // Il pallino sul fumetto (05/11): la barra resta, e se il coach ha scritto lo dice la pagina nuova - con il nome del
    // fumetto, che lo dice a chi non lo vede. Aperta la chat, la pagina nuova non ce l'ha piu'.
    // The same for the chat command in the header of Vetro (24/12), which also says whether the chat is the open page.
    ['[data-bar-chat]', '[data-top-chat]'].forEach(function (quale) {
      var fumetto = document.querySelector(quale);
      var fumettoNuovo = doc.querySelector(quale);
      if (!fumetto || !fumettoNuovo) return;
      var pallino = fumetto.querySelector('.bar-dot');
      var pallinoNuovo = fumettoNuovo.querySelector('.bar-dot');
      if (pallino && !pallinoNuovo) pallino.remove();
      else if (!pallino && pallinoNuovo) fumetto.appendChild(document.importNode(pallinoNuovo, true));
      fumetto.setAttribute('aria-label', fumettoNuovo.getAttribute('aria-label') || '');
      if (fumettoNuovo.hasAttribute('aria-current')) fumetto.setAttribute('aria-current', 'page');
      else fumetto.removeAttribute('aria-current');
    });

    // Gli script del contenuto nuovo: quelli noti si caricano solo se non ci sono gia', e mai due volte.
    var daCaricare = [];
    nuovo.querySelectorAll('script[src]').forEach(function (tag) {
      var src = tag.getAttribute('src');
      if (!document.querySelector('script[data-myono-src="' + percorsoDi(src) + '"]')
          && !Array.prototype.some.call(document.scripts, function (s) {
            return s.src && percorsoDi(s.src) === percorsoDi(src);
          })) {
        daCaricare.push(src);
      }
      tag.remove();
    });

    // Il pie' di pagina nascosto lo dice la pagina («Scegli la scheda», footerHidden): da li' alla Home tornava visibile solo
    // ricaricando, ora che si arriva senza ricaricare da ogni pagina con la barra (09/11).
    var piede = document.querySelector('footer.site-footer');
    var piedeNuovo = doc.querySelector('footer.site-footer');
    if (piede && piedeNuovo) piede.className = piedeNuovo.className;

    // Spostato e non copiato (09/11): il documento letto si butta, e copiare la Home intera costava 60 ms al tocco.
    var arrivato = document.adoptNode(nuovo);
    var dovEra = window.scrollY;
    if (!fermo) {
      arrivato.classList.add('is-arriving');
      // Dal lato dell'icona (02/10): a destra di quella di prima, il contenuto entra da destra. Il foglio di stile fa il resto.
      var da = PAGINE.indexOf(mostrato);
      var a = PAGINE.indexOf(new URL(url, window.location.href).pathname);
      if (da >= 0 && a >= 0 && da !== a) arrivato.setAttribute('data-arrive-from', a > da ? 'right' : 'left');
    }
    // Sul posto, quello che la pagina chiede dopo l'arrivo (hx-trigger load: il controllo del mattino, la proposta di un
    // test) arriva vuoto e si richiede: la carta spariva e tornava, e tutto sotto saltava (revisione del 23/11). Resta
    // quella di prima finche' la nuova non la sostituisce.
    if (fermo) {
      Array.prototype.forEach.call(arrivato.querySelectorAll('[id][hx-trigger^="load"]'), function (posto) {
        var prima = vecchio.querySelector('#' + CSS.escape(posto.id));
        if (prima && !posto.children.length && prima.children.length) {
          posto.innerHTML = prima.innerHTML;
          posto.className = prima.className;
        }
      });
    } else {
      arrivatoAlle = Date.now();
    }
    vecchio.replaceWith(arrivato);
    if (conStoria) window.history.pushState({ swapped: true }, '', url);
    mostrato = new URL(url, window.location.href).pathname;
    window.scrollTo({ top: fermo ? dovEra : 0, left: 0, behavior: 'instant' });

    // PRIMA IL DISEGNO, POI L'AVVIO (09/11). htmx e i moduli della pagina costavano 150 ms sul telefono simulato, e
    // partivano prima del primo disegno: il contenuto nuovo aspettava loro. Ora il contenuto e' sullo schermo al primo
    // fotogramma, e loro partono subito dopo; un altro tocco arrivato nel frattempo ha gia' tolto questo contenuto, e
    // allora non parte niente. Il ridisegno sul posto (fermo) resta tutto insieme: non c'e' un tocco che aspetta.
    var avvia = function () {
      if (!arrivato.isConnected) return;
      if (window.htmx) window.htmx.process(arrivato);
      window.myonoPagina.avvia(arrivato);
      ['htmx:afterSwap', 'htmx:afterSettle', 'htmx:load'].forEach(function (nome) {
        // fermo nel segnale (23/11): chi anima le figure non riparte su una pagina ridisegnata sul posto.
        arrivato.dispatchEvent(new CustomEvent(nome, { bubbles: true, detail: { elt: arrivato, target: arrivato, fermo: !!fermo } }));
      });
      // Uno script gia' caricato non riparte da solo: la lettura della salute si richiama sulla Home nuova (una caricata
      // adesso, sotto, si avvia da se'; tutte e due si agganciano una volta per contenitore).
      if (typeof window.myonoHealthSync === 'function') window.myonoHealthSync();
      daCaricare.forEach(function (src) {
        var tag = document.createElement('script');
        tag.src = src;
        tag.setAttribute('data-myono-src', percorsoDi(src));
        document.body.appendChild(tag);
      });
    };
    if (fermo) {
      avvia();
      return;
    }
    dopoIlDisegno(avvia);
    // Tolta a fine animazione, e comunque dopo mezzo secondo (con «riduci movimento» l'animazione non c'e').
    var allaFine = function (e) { if (e.target === arrivato) finita(); };
    var finita = function () {
      arrivato.classList.remove('is-arriving');
      arrivato.removeAttribute('data-arrive-from');
      arrivato.removeEventListener('animationend', allaFine);
    };
    arrivato.addEventListener('animationend', allaFine);
    window.setTimeout(finita, 500);
  }

  function vai(url, conStoria) {
    var destinazione = new URL(url, window.location.href);
    accendi(destinazione.pathname);
    var mia = {};
    inCorso = mia;
    // Quella pronta se c'e' (anche ancora per strada: si aspetta lei, non se ne chiede un'altra), e poi
    // si consuma: la prossima volta si richiede.
    var chiave = chiaveDi(destinazione);
    var preparata = pronta(chiave);
    // Gia' letta a telefono fermo, se c'e' stato il tempo (09/11); se no si legge adesso.
    var letta = preparata
      ? (preparata.doc ? Promise.resolve(preparata.doc) : preparata.testo.then(leggi))
      : chiedi(destinazione.href).then(leggi);
    delete pronte[chiave];
    letta
      .then(function (doc) {
        if (inCorso !== mia) return; // un altro tocco e' arrivato dopo: vince lui
        var nuovo = doc.querySelector('main.app-shell');
        var ignoti = nuovo ? Array.prototype.filter.call(nuovo.querySelectorAll('script'), function (tag) {
          return !tag.getAttribute('src') || !noto(tag.getAttribute('src'));
        }) : [];
        if (!nuovo || ignoti.length) {
          throw new Error('pagina intera');
        }
        if (preparata) apriLaParte(nuovo, destinazione);
        scambia(doc, destinazione.href, conStoria);
        // La chat preparata adesso si vede: e' vista (06/11). Le altre pagine pronte portano ancora il pallino acceso, e si
        // buttano.
        if (preparata && destinazione.pathname === '/chat') vista();
        preparaLeAltre();
      })
      .catch(function () {
        if (inCorso === mia) interaPagina(destinazione.href);
      });
  }

  /*
   * Alla chat senza ricaricare, per il microfono (23/10): la dettatura parte al tocco e deve restare viva mentre la chat
   * arriva. E dal 02/11 da ogni pagina con il guscio, non solo dalle tre (Luca: «il microfono
   * toccato deve sempre avviare trascrizione ovunque»): fuori dalle tre la chat arrivava come pagina intera, che
   * spegneva l'ascolto acceso dal tocco e doveva riaccenderlo senza un dito - su iPhone non partiva. Gli script della
   * pagina di partenza restano caricati, su elementi che non ci sono piu'; e
   * «indietro» dalla chat torna alla pagina di partenza ricaricandola intera (popstate, sotto), come ogni pagina fuori
   * dalle tre. Falso solo senza il guscio: li' la chat arriva come pagina intera.
   */
  /*
   * UN COMANDO CHE RESTA QUI (05/11, Luca, eliminando un test dalla Home: «ricarica la pagina [...] con schermata nera lunga e
   * poi scorre veloce fino alla schermata che vedi, no, non deve ricaricare a vista e non deve spostarsi la vista»). Un modulo
   * con data-stay, su una delle tre pagine, parte in sottofondo: il server fa quello che fa sempre e rimanda alla pagina, e la
   * pagina rimandata prende il posto del contenuto come fra Home, Calendario e Chat, senza animazione e con la vista dov'era.
   * Il dialogo di conferma viene prima: questo ascolto lascia passare l'invio che lui ferma (defaultPrevented) e prende il
   * replay. Un rimando altrove, un errore o una pagina con script che non si sanno caricare: la pagina intera, come prima.
   */
  function restaQui(form, premuto) {
    var dati = new URLSearchParams();
    new FormData(form).forEach(function (valore, nome) {
      if (typeof valore === 'string') dati.append(nome, valore);
    });
    if (premuto && premuto.name) dati.append(premuto.name, premuto.value || '');
    var gettone = document.querySelector('meta[name="_csrf"]');
    var intestazione = document.querySelector('meta[name="_csrf_header"]');
    var intestazioni = { 'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8' };
    if (gettone && intestazione) intestazioni[intestazione.getAttribute('content')] = gettone.getAttribute('content');
    var azione = form.getAttribute('action') || window.location.href;
    window.fetch(new URL(azione, window.location.href).href, {
      method: 'POST', body: dati.toString(), headers: intestazioni, credentials: 'same-origin', redirect: 'follow'
    })
      .then(function (risposta) {
        var arrivo = new URL(risposta.url || window.location.href, window.location.href);
        if (!risposta.ok || arrivo.pathname !== window.location.pathname) throw new Error('altrove');
        return risposta.text();
      })
      .then(function (testo) {
        var doc = new DOMParser().parseFromString(testo, 'text/html');
        var nuovo = doc.querySelector('main.app-shell');
        var ignoti = nuovo ? Array.prototype.filter.call(nuovo.querySelectorAll('script'), function (tag) {
          return !tag.getAttribute('src') || !noto(tag.getAttribute('src'));
        }) : [];
        if (!nuovo || ignoti.length) throw new Error('pagina intera');
        scambia(doc, window.location.href, false, true);
      })
      .catch(function () {
        interaPagina(window.location.pathname + window.location.search);
      });
  }

  document.addEventListener('submit', function (event) {
    var form = event.target;
    if (event.defaultPrevented || !(form instanceof HTMLFormElement) || !form.hasAttribute('data-stay') || !qui()) return;
    if (window.myonoRefuses && window.myonoRefuses(form, event.submitter)) return;
    event.preventDefault();
    restaQui(form, event.submitter);
  });

  window.myonoVersoLaChat = function () {
    if (!document.querySelector('main.app-shell')) return false;
    vai(new URL('/chat', window.location.href).href, true);
    return true;
  };

  /*
   * LA PAGINA DI ADESSO, RIDISEGNATA DOV'E' (07/11, Luca: «se no adesso bisogna [...] refreshare l'app per vedere i dati
   * aggiornati»). La lettura di Salute all'apertura portava al server passi, sonno e allenamenti, e la Home restava quella
   * di prima: per vederli si ricaricava a mano. Chi ha appena scritto qualcosa che la pagina mostra la richiede e la mette
   * al posto del contenuto come un comando che resta qui (scambia, fermo): niente animazione, la vista dov'era. Mai sopra
   * a un lavoro: con un foglio aperto, un campo in cui si scrive o una richiesta in volo si riprova ogni due secondi, per un
   * minuto; poi si lascia, e i dati li mostra la prossima apertura. Fuori dalle tre pagine non fa niente.
   */
  var RIDISEGNA_OGNI_MS = 2000;
  var RIDISEGNA_ENTRO_MS = 60000;
  // Le richieste vicine sono un ridisegno solo (23/11): la lettura di Salute chiede di ridisegnare dopo i passi e subito
  // dopo il sonno, e ognuna era una Home intera chiesta al server e rimessa al suo posto. Si aspetta un attimo, e una
  // richiesta arrivata nel frattempo prende il posto di quella di prima; una arrivata mentre un ridisegno e' gia' in corso
  // lo rifa' una volta, quando quello ha finito. E non prima che l'anello abbia finito il suo primo giro (il disegno e il
  // battito, 2,5 e 0,6 secondi in app.css): un ridisegno a meta' lo faceva saltare alla fine, senza il battito.
  var RIDISEGNA_INSIEME_MS = 700;
  var ANELLO_MS = 3100;
  var ridisegnoInAttesa = null;
  var ridisegnoInCorso = false;
  var ridisegnoAncora = false;
  window.myonoRidisegnaQui = function () {
    // Le pagine preparate in sottofondo sono di prima della lettura (09/11): mostrate dalla barra, riportavano i passi vecchi
    // per trenta secondi. Chi ridisegna perche' i dati sono cambiati le butta subito, non quando il ridisegno parte.
    dimentica();
    if (ridisegnoInCorso) {
      ridisegnoAncora = true;
      return;
    }
    if (ridisegnoInAttesa) window.clearTimeout(ridisegnoInAttesa);
    var attesa = Math.max(RIDISEGNA_INSIEME_MS, arrivatoAlle + ANELLO_MS - Date.now());
    ridisegnoInAttesa = window.setTimeout(function () {
      ridisegnoInAttesa = null;
      ridisegnaOra();
    }, attesa);
  };
  function ridisegnaOra() {
    var dal = Date.now();
    ridisegnoInCorso = true;
    var finito = function () {
      ridisegnoInCorso = false;
      if (ridisegnoAncora) {
        ridisegnoAncora = false;
        window.myonoRidisegnaQui();
      }
    };
    var prova = function () {
      if (!qui()) { finito(); return; }
      var occupata = typeof window.myonoLavoroInCorso === 'function' && window.myonoLavoroInCorso();
      if (occupata || document.hidden) {
        if (Date.now() - dal < RIDISEGNA_ENTRO_MS) window.setTimeout(prova, RIDISEGNA_OGNI_MS);
        else finito();
        return;
      }
      var indirizzo = window.location.href;
      chiedi(indirizzo).then(function (testo) {
        // Nel frattempo l'atleta e' andato altrove, o si e' messo a scrivere: la pagina richiesta non e' piu' quella.
        if (window.location.href !== indirizzo || !qui()) { finito(); return; }
        if (typeof window.myonoLavoroInCorso === 'function' && window.myonoLavoroInCorso()) {
          if (Date.now() - dal < RIDISEGNA_ENTRO_MS) window.setTimeout(prova, RIDISEGNA_OGNI_MS);
          else finito();
          return;
        }
        var doc = new DOMParser().parseFromString(testo, 'text/html');
        var nuovo = doc.querySelector('main.app-shell');
        var ignoti = nuovo ? Array.prototype.filter.call(nuovo.querySelectorAll('script'), function (tag) {
          return !tag.getAttribute('src') || !noto(tag.getAttribute('src'));
        }) : [];
        // Una pagina che non si sa scambiare non si ricarica intera: chi legge non ha chiesto niente.
        if (!nuovo || ignoti.length) { finito(); return; }
        scambia(doc, indirizzo, false, true);
        finito();
      }).catch(function () {
        // Resta la pagina di prima: i dati sono salvati, li mostra la prossima apertura.
        finito();
      });
    };
    prova();
  }

  // E la Home con un indirizzo suo (07/11, «Pasto» con la tastiera aperta): senza ricaricare, dalle tre pagine.
  window.myonoVersoLaHome = function (url) {
    if (!qui()) return false;
    vai(new URL(url, window.location.href).href, true);
    return true;
  };

  // Ogni pagina con il guscio (09/11): da Alimentazione, dallo Storico o da un piano, l'icona della barra portava a una pagina
  // intera - un megabyte di foglio di stile da rileggere, mezzo secondo sul telefono simulato. Ora Home, Calendario e Chat
  // arrivano senza ricaricare da ovunque ci sia la barra, come la chat dal microfono (myonoVersoLaChat): gli script della
  // pagina di partenza restano caricati, e «indietro» la ricarica intera (popstate, sotto).
  function conGuscio() {
    return !!document.querySelector('main.app-shell');
  }

  // Finche' si tocca lo schermo le pagine pronte restano fresche (09/11): scadute, si richiedono, al piu' una volta ogni
  // VALIDITA. Senza un tocco non parte niente: un telefono appoggiato con la Home aperta non chiede pagine al server.
  function rinfresca() {
    if (Date.now() - ultimoGiro >= VALIDITA) preparaLeAltre();
  }

  // Al primo contatto del dito: la richiesta parte mentre il dito e' ancora giu'.
  document.addEventListener('pointerdown', function (event) {
    var link = event.target.closest && event.target.closest('.bottom-bar a[href]');
    // A part of the home touched on the home scrolls its carousel (home-tabs.js): there is no page to ask for.
    if (link && link.classList.contains('bar-part') && link.pathname === window.location.pathname) return;
    if (link && conGuscio()) prepara(link.getAttribute('href'));
    else rinfresca();
  }, { passive: true });
  document.addEventListener('visibilitychange', function () {
    if (!document.hidden) rinfresca();
  });
  // Ogni invio puo' aver cambiato le pagine preparate: si buttano. Non quelli che partono da soli, senza un
  // gesto (`hx-trigger="load"`, il polling: htmx non ha un evento da dare): i pareri della Home ne mandano
  // uno per casella appena la pagina arriva, e buttavano le pagine appena preparate - il Calendario
  // arrivava in 166 ms invece che in 4 (01/10).
  document.addEventListener('submit', dimentica, true);
  document.body.addEventListener('htmx:beforeRequest', function (event) {
    var richiesta = event.detail && event.detail.requestConfig;
    var verbo = richiesta && richiesta.verb;
    if (verbo && verbo.toLowerCase() !== 'get' && richiesta.triggeringEvent) dimentica();
  });
  if (document.readyState === 'complete') preparaLeAltre();
  else window.addEventListener('load', preparaLeAltre);

  document.addEventListener('click', function (event) {
    if (event.defaultPrevented || event.button !== 0
        || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    var link = event.target.closest && event.target.closest('.bottom-bar a[href]');
    if (!link) return;
    var destinazione = new URL(link.getAttribute('href'), window.location.href);
    // L'icona della pagina dove si è riporta in cima, su ogni pagina e prima di ogni altra condizione (Luca, 04/11: «premendo
    // tasto home deve riportare alla schermata iniziale di intestazione app»). Stava dopo qui(), e nell'app sulla Home c'è la
    // lettura della salute (data-health-sync-root): il tocco ricaricava la pagina, e il modulo che la rimette dov'era la
    // rimetteva allo stesso punto - non succedeva niente.
    if (destinazione.origin === window.location.origin && destinazione.pathname === window.location.pathname
        && !destinazione.search) {
      event.preventDefault();
      window.scrollTo({ top: 0, left: 0, behavior: 'smooth' });
      return;
    }
    if (!conGuscio()) return;
    if (destinazione.origin !== window.location.origin || !suaPagina(destinazione.pathname)) return;
    event.preventDefault();
    vai(destinazione.href, true);
  });

  // «Indietro» e «avanti»: fra le tre pagine lo stesso giro senza ricaricare, altrove la pagina intera.
  window.addEventListener('popstate', function () {
    if (window.location.pathname === mostrato) return;
    if (suaPagina(window.location.pathname) && suaPagina(mostrato) && document.querySelector('main.app-shell')) {
      vai(window.location.href, false);
    } else {
      window.location.reload();
    }
  });
})();


/* ---------------------------------------------------------------------------
 * «Pasto» della barra delle azioni apre la casella del pasto con la tastiera già aperta (Luca, 07/11: «deve aprirmi la
 * schermata così con la tastiera già aperta, pronta per scrivere»).
 *
 * Su iPhone la tastiera si apre solo per un fuoco dato dentro al tocco: una pagina che arriva dopo non la apre più. Quindi,
 * nel tocco: sulla Home la casella del pasto (sempre aperta dal 07/12) prende il fuoco subito; dalle altre due pagine della barra il
 * fuoco va a una casella di passaggio fuori dallo schermo - la tastiera si apre - e la Home arriva senza ricaricare
 * (myonoVersoLaHome), poi il fuoco passa alla casella del pasto. Da ogni altra pagina la Home si carica intera, e la casella
 * prende il fuoco all'arrivo: su Android la tastiera si apre, su iPhone si tocca la casella.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var ATTESA_MS = 4000;

  /**
   * Only once it can be written in: the Home that arrives without a reload keeps the parts beside the first hidden until its tabs
   * have started, and a hidden field refuses the focus. A slow phone landed under the bars with the keyboard closed (29/12).
   */
  function casella() {
    var campo = document.querySelector('#pasto [name="meal"]');
    return campo && campo.getClientRects().length && getComputedStyle(campo).visibility === 'visible' ? campo : null;
  }

  /*
   * The whole view of «Alimentazione», from its title to the box of the meal above the bar (29/12, Davide: «la schermata completa
   * deve stare in una inquadratura»): the one place this module ever takes the page to. Until then it was the row of the rings,
   * and the page jumped there under the keyboard. Who lifts the box above the keys is meal-box.js, and the page does not move.
   */
  function inquadra() {
    var carta = document.getElementById('nutrition');
    if (carta) carta.scrollIntoView({ block: 'start', behavior: 'instant' });
  }

  function apri(campo) {
    inquadra();
    campo.focus({ preventScroll: true });
  }

  function chiudiLaBarra() {
    var barra = document.getElementById('actions-toggle');
    if (barra && barra.checked) {
      barra.checked = false;
      if (window.myonoOnda && window.myonoOnda.barra) window.myonoOnda.barra();
    }
  }

  document.addEventListener('click', function (event) {
    if (event.defaultPrevented) return;
    var tessera = event.target.closest && event.target.closest('a.actions-tile[href*="pasto"]');
    if (!tessera) return;
    var subito = casella();
    if (subito) {
      event.preventDefault();
      chiudiLaBarra();
      apri(subito);
      return;
    }
    if (typeof window.myonoVersoLaHome !== 'function') return;
    var passaggio = document.createElement('input');
    passaggio.type = 'text';
    passaggio.setAttribute('aria-hidden', 'true');
    passaggio.tabIndex = -1;
    passaggio.className = 'keyboard-bridge';
    document.body.appendChild(passaggio);
    passaggio.focus({ preventScroll: true });
    if (!window.myonoVersoLaHome(tessera.getAttribute('href'))) {
      passaggio.remove();
      return;
    }
    event.preventDefault();
    chiudiLaBarra();
    var partito = Date.now();
    var giro = window.setInterval(function () {
      var campo = casella();
      if (campo || Date.now() - partito > ATTESA_MS) {
        window.clearInterval(giro);
        if (campo) apri(campo);
        passaggio.remove();
      }
    }, 50);
  });

  // Arrivati con una pagina intera da «Pasto»: il fuoco alla casella. E di nuovo a pagina caricata: l'indirizzo porta
  // l'ancora #nutrition, e quando la pagina finisce di caricare Chromium porta il fuoco all'ancora - che non lo prende -
  // e lo toglie alla casella (misurato: il fuoco usciva un millisecondo prima di «load»).
  function allArrivo() {
    if (!/[?&]pasto(=|&|$)/.test(window.location.search)) return;
    var campo = casella();
    if (campo) apri(campo);
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', allArrivo);
  else allArrivo();
  if (document.readyState !== 'complete') {
    window.addEventListener('load', function () { window.setTimeout(allArrivo, 0); });
  }

  /*
   * Mandato il pasto (Luca, 08/11 e 09/11, con il video e lo screenshot della carta intera): la tastiera si chiude, la casella
   * torna sopra la barra con «Sto stimando…» al posto di quello che c'era scritto, e quando la stima arriva i numeri cambiano sul
   * posto (13/11, Luca: «A fine upload del pasto la pagina si ricarica e fa uno scatto con scorrimento della schermata. No!»).
   * Prima, durante e dopo la pagina è alla stessa inquadratura. Un rifiuto non scambia la carta: la frase va nella casella.
   */
  var inquadraFino = 0;
  var allaCarta = false;

  function dalPasto(elemento) {
    return !!(elemento && elemento.closest && elemento.closest('#pasto form.meal-form'));
  }

  document.addEventListener('htmx:beforeRequest', function (event) {
    if (!dalPasto(event.target)) return;
    var campo = casella();
    if (campo && document.activeElement === campo) campo.blur();
    event.target.classList.add('is-sending');
    inquadraFino = Date.now() + 1500;
    inquadra();
  });
  document.addEventListener('htmx:afterRequest', function (event) {
    if (dalPasto(event.target)) event.target.classList.remove('is-sending');
  });
  if (window.visualViewport) {
    window.visualViewport.addEventListener('resize', function () {
      if (Date.now() < inquadraFino) inquadra();
    });
  }

  /*
   * La carta dell'alimentazione si ridisegna intera a ogni gesto (un pasto, un pasto tolto, corretto, gli obiettivi), e le sue
   * pieghe arrivavano chiuse: «Dettagli alimentazione» dopo «Conferma» su un pasto tolto (Luca, 08/11: «non deve richiudersi i
   * dettagli alimentazione, ma deve rimanere aperto»). Quelle aperte prima dello scambio arrivano aperte: si aprono nel testo
   * della risposta, prima che entri. Riaperte dopo, la carta entrava piu' corta, il browser spostava la pagina per tenere ferma
   * quella sotto, e alla riapertura la vista scendeva di 700 punti (misurato: un pasto tolto con «Dettagli alimentazione»
   * aperto). Aperte da qui e non da un tocco dentro di loro, la regola che inquadra una piega aperta non le insegue.
   * La casella del pasto dal 07/12 non è una piega: è sempre aperta, e dopo un pasto riuscito la vista resta ferma sui numeri
   * (qui sopra).
   */
  function chiave(piega) {
    return piega.id ? '#' + piega.id : (piega.classList.length ? '.' + piega.classList[0] : null);
  }

  var fermaFinoA = false;
  document.addEventListener('htmx:beforeSwap', function (event) {
    var dettagli = event.detail || {};
    var vecchia = dettagli.target;
    if (!vecchia || vecchia.id !== 'nutrition' || dettagli.shouldSwap === false
        || typeof dettagli.serverResponse !== 'string') return;
    // E durante lo scambio niente aggancio dello scorrimento: il browser ancorava la vista a una cosa dentro la carta che se
    // ne va, e ne sceglieva un'altra mille punti sotto (misurato: «Conferma» su un pasto tolto, la pagina scendeva di 1010
    // punti; senza l'aggancio, ferma). Torna com'era a scambio finito.
    document.documentElement.classList.add('scambio-fermo');
    fermaFinoA = true;
    var pasto = dalPasto(dettagli.requestConfig && dettagli.requestConfig.elt);
    allaCarta = pasto;
    var aperte = Array.prototype.map.call(vecchia.querySelectorAll('details[open]'), chiave)
      .filter(function (k) { return !!k; });
    if (!aperte.length) return;
    var stampo = document.createElement('template');
    stampo.innerHTML = dettagli.serverResponse;
    var cambiata = false;
    aperte.forEach(function (k) {
      var piega = stampo.content.querySelector('details' + k);
      if (piega && !piega.hasAttribute('open')) {
        piega.setAttribute('open', '');
        cambiata = true;
      }
    });
    if (cambiata) dettagli.serverResponse = stampo.innerHTML;
  });
  document.addEventListener('htmx:afterSettle', function () {
    if (!fermaFinoA) return;
    fermaFinoA = false;
    window.requestAnimationFrame(function () { document.documentElement.classList.remove('scambio-fermo'); });
  });
  document.addEventListener('htmx:afterSwap', function (event) {
    var nuova = event.target;
    // Un pasto rifiutato: la frase nella piega vince sui numeri in cima, e la porta in vista il modulo dei rifiuti.
    if (nuova && nuova.id === 'pasto-error') inquadraFino = 0;
    if (!nuova || nuova.id !== 'nutrition' || !allaCarta) return;
    allaCarta = false;
    inquadraFino = 0;
    // La carta intera, in cima (18/11, Davide: «Dopo aver inserito un pasto scritto o delle foto deve rimandare a schermata così»).
    inquadra();
  });
})();


/* ---------------------------------------------------------------------------
 * Il menu a tendina degli esercizi (04/10, docs/lavoro/CATALOGO-ESERCIZI.md §7.2).
 *
 * Luca: «quando scrivo un nome a mano, devo avere una lista a tendina per scegliere l'esercizio, così
 * riduciamo i nomi esercizi che non sono nel catalogo»; e un testo fuori dalla lista resta un esercizio a
 * sé. Il catalogo arriva una volta, al primo campo toccato (/esercizi/catalogo.json, che il browser tiene
 * un giorno), e si filtra qui: nessuna richiesta a ogni lettera, dal telefono in palestra. Le chiavi le
 * normalizza Java con la funzione della chat; qui si normalizza solo quello che si scrive, con la stessa
 * regola, e si ordina come ExerciseCatalog.search (ANameFieldOffersTheCatalogueTest).
 *
 * Un campo con data-catalog-field e, nello stesso contenitore, un campo nascosto data-catalog-id: la scelta
 * scrive il nome nella lingua dell'interfaccia e l'id; il testo cambiato a mano svuota l'id, e il server
 * decide (CatalogLink). Si ascolta sul documento, quindi le righe clonate e gli scambi HTMX funzionano senza
 * riagganci. Senza script il campo resta quello di sempre, e il server collega i sinonimi al salvataggio.
 *
 * E DOPO IL CATALOGO, I NOMI DELL'ATLETA (09/10, Luca: «se scrivo Pip anche se nel catalogo standard non c'è nessun
 * esercizio deve comparire il nome pescato dal catalogo custom dello user»): gli esercizi delle sue schede e dei suoi
 * allenamenti che non sono del catalogo, da /esercizi/miei.json (suoi soltanto, mai in cache), tutti quelli che
 * corrispondono («non massimo 3 nomi, tutti quelli che fanno match»), dopo quelli del catalogo, con la riga piccola «Dai
 * tuoi inserimenti». Sceglierne uno scrive il nome identico e lascia vuoto l'id: resta un esercizio a sé, e ritrova il
 * suo trend. Anche «Intendevi…?» li propone, quando il catalogo
 * non ha un candidato forte: «Pippo bu» lasciato a metà sarebbe un secondo esercizio accanto a «Pippo bulgaro».
 *
 * Il tocco su una riga non toglie il fuoco al campo (pointerdown con preventDefault): altrimenti «pan»
 * all'uscita dal campo e «Panca piana» alla scelta sarebbero due salvataggi della stessa riga, la trappola
 * della spunta persa (26/09). Esc chiude l'elenco e non il foglio intorno.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var ADDRESS = '/esercizi/catalogo.json';
  var OWN = '/esercizi/miei.json';
  var MOST = 6;
  var mine = [];
  var mineLabel = '';
  var FROM = 2;
  var catalogue = null;
  var loading = null;
  var open = null;
  var lists = 0;

  /* La stessa regola di ExerciseCatalog.normalize: senza accenti, minuscolo, uno spazio al posto di tutto
     quello che non è una lettera o una cifra. */
  function normalize(text) {
    return String(text || '').normalize('NFD').replace(/\p{M}/gu, '').toLowerCase()
      .replace(/[^a-z0-9]+/g, ' ').trim();
  }

  /* I suoi nomi si rileggono a ogni campo toccato (al piu' una volta ogni FRESH ms): un esercizio scritto nella carta
     sopra e' gia' nel menu della carta sotto. Una richiesta che non arriva non ferma il catalogo. */
  var FRESH = 3000;
  var mineAsked = -Infinity;
  var mineLoading = null;
  function loadMine() {
    if (mineLoading) return mineLoading;
    if (Date.now() - mineAsked < FRESH) return Promise.resolve(mine);
    mineAsked = Date.now();
    mineLoading = fetch(OWN, { credentials: 'same-origin', headers: { 'Accept': 'application/json' } })
      .then(function (response) { return response.ok ? response.json() : null; })
      .then(function (own) {
        if (own && Array.isArray(own.names)) {
          mineLabel = own.label || '';
          mine = own.names.map(function (one) {
            return { id: null, it: one.name, en: one.name, names: [one.key], words: [], mine: true };
          });
        }
      })
      .catch(function () {})
      .then(function () { mineLoading = null; return mine; });
    return mineLoading;
  }

  function loadCatalogue() {
    if (catalogue) return Promise.resolve(catalogue);
    if (!loading) {
      loading = fetch(ADDRESS, { credentials: 'same-origin', headers: { 'Accept': 'application/json' } })
        .then(function (response) { return response.ok ? response.json() : []; })
        .then(function (rows) { catalogue = Array.isArray(rows) ? rows : []; return catalogue; })
        .catch(function () { loading = null; return []; });
    }
    return loading;
  }

  function load() {
    return Promise.all([loadCatalogue(), loadMine()]);
  }

  function everyWordStartsAWord(key, words) {
    var keyWords = key.split(' ');
    return words.every(function (word) {
      return keyWords.some(function (keyWord) { return keyWord.indexOf(word) === 0; });
    });
  }

  /* Come ExerciseCatalog.score: uguale 100, comincia così 50, ogni parola all'inizio di una parola 20; i
     nomi e i sinonimi pesano 2, le parole di ricerca 1. */
  function score(keys, wanted, words, weight) {
    var best = 0;
    keys.forEach(function (key) {
      if (key === wanted) best = Math.max(best, 100 + weight);
      else if (key.indexOf(wanted) === 0) best = Math.max(best, 50 + weight);
      else if (everyWordStartsAWord(key, words)) best = Math.max(best, 20 + weight);
    });
    return best;
  }

  function hitsIn(rows, wanted, words, most) {
    return rows.map(function (row, order) {
      return {
        row: row,
        order: order,
        score: Math.max(score(row.names || [], wanted, words, 2), score(row.words || [], wanted, words, 1))
      };
    }).filter(function (hit) { return hit.score > 0; })
      .sort(function (one, other) { return other.score - one.score || one.order - other.order; })
      .slice(0, most);
  }

  /* Prima il catalogo (al piu' MOST), poi tutti i suoi nomi che corrispondono; uno uguale a uno del catalogo gia' in
     elenco non si ripete. */
  function search(text) {
    var wanted = normalize(text);
    if (!catalogue || wanted.length < FROM) return [];
    var words = wanted.split(' ');
    var fromCatalogue = hitsIn(catalogue, wanted, words, MOST);
    var shown = {};
    fromCatalogue.forEach(function (hit) {
      shown[normalize(hit.row.it)] = true;
      shown[normalize(hit.row.en)] = true;
    });
    var fromMine = hitsIn(mine, wanted, words, mine.length).filter(function (hit) {
      return !shown[hit.row.names[0]];
    });
    return fromCatalogue.concat(fromMine);
  }

  function language() {
    return (document.documentElement.lang || 'it').slice(0, 2) === 'en' ? 'en' : 'it';
  }

  function idFieldOf(field) {
    return field.parentNode ? field.parentNode.querySelector('[data-catalog-id]') : null;
  }

  function close() {
    if (!open) return;
    clearTimeout(open.waiting);
    open.field.setAttribute('aria-expanded', 'false');
    open.field.removeAttribute('aria-activedescendant');
    if (open.list.parentNode) open.list.parentNode.removeChild(open.list);
    open = null;
  }

  /* «Intendevi…?» sta dopo il campo, o dopo l'etichetta che lo contiene: si cerca lì, e non dentro. */
  function forgetSuggestion(field) {
    var anchor = anchorOf(field);
    var line = anchor.parentNode && anchor.parentNode.querySelector(':scope > [data-catalog-suggestion]');
    if (line) line.parentNode.removeChild(line);
  }

  /* La scelta: il nome nella lingua dell'interfaccia, l'id accanto, e un evento solo. «input» per chi
     conta le modifiche (la barra del salva, il riassunto della carta), «catalog-picked» per il tracker,
     che salva il campo subito. */
  function pick(field, row) {
    var id = idFieldOf(field);
    var name = row[language()] || row.it;
    field.dataset.catalogPicked = name;
    field.value = name;
    if (id) id.value = row.id || '';
    forgetSuggestion(field);
    close();
    field.dispatchEvent(new Event('input', { bubbles: true }));
    field.dispatchEvent(new CustomEvent('catalog-picked', { bubbles: true }));
  }

  function anchorOf(field) {
    return field.closest('label') || field;
  }

  /* La scelta fatta nel foglio del catalogo (catalogo.js, i cursori accanto al nome, 25/11): la stessa di una riga di
     questo menu, con gli stessi eventi, cosi' la carta si salva e la miniatura cambia come per il menu. */
  window.myonoSceltaDelCatalogo = function (field, row) {
    pick(field, row);
  };

  function show(field) {
    var hits = search(field.value);
    if (!hits.length) {
      close();
      return;
    }
    if (!open || open.field !== field) {
      close();
      var list = document.createElement('ul');
      lists += 1;
      list.id = 'catalog-list-' + lists;
      list.className = 'catalog-list';
      list.setAttribute('role', 'listbox');
      if (field.getAttribute('aria-label')) list.setAttribute('aria-label', field.getAttribute('aria-label'));
      var state = { field: field, list: list, hits: [], active: -1, pressed: false };
      // Il dito sull'elenco: su iPhone il tocco toglie il fuoco al campo PRIMA del click (il pointerdown fermato non
      // ferma il mousedown di WebKit), e l'uscita dal campo chiudeva l'elenco sotto al dito: la scelta non arrivava, e
      // restava il nome scritto a meta' («Chest», 12/10). Il segno dice all'uscita dal campo di aspettare il click.
      list.addEventListener('pointerdown', function (event) {
        event.preventDefault();
        state.pressed = true;
      });
      list.addEventListener('pointercancel', function () { state.pressed = false; });
      // La scelta legge l'elenco suo, non `open`: quello che e' stato toccato e' questo elenco.
      list.addEventListener('click', function (event) {
        var option = event.target.closest('[role="option"]');
        state.pressed = false;
        if (option && state.hits[Number(option.dataset.index)]) pick(state.field, state.hits[Number(option.dataset.index)].row);
      });
      var anchor = anchorOf(field);
      anchor.parentNode.insertBefore(list, anchor.nextSibling);
      field.setAttribute('role', 'combobox');
      field.setAttribute('aria-autocomplete', 'list');
      field.setAttribute('aria-controls', list.id);
      open = state;
    }
    var lang = language();
    var other = lang === 'en' ? 'it' : 'en';
    var wanted = normalize(field.value);
    var words = wanted.split(' ');
    open.hits = hits;
    open.active = -1;
    open.list.textContent = '';
    hits.forEach(function (hit, index) {
      var option = document.createElement('li');
      option.id = open.list.id + '-' + index;
      option.className = 'catalog-option';
      option.setAttribute('role', 'option');
      option.setAttribute('aria-selected', 'false');
      option.dataset.index = String(index);
      var name = document.createElement('span');
      name.className = 'catalog-option-name';
      name.textContent = hit.row[lang] || hit.row.it;
      option.appendChild(name);
      // Sotto, quello che ha trovato quando non è il nome mostrato: l'altro nome («bench» trova la panca), o il
      // sinonimo («trazi» trova il rematore inverso, che si chiama anche trazioni australiane). Si vede perché.
      var byName = score([normalize(hit.row[lang])], wanted, words, 0);
      var byOther = score([normalize(hit.row[other])], wanted, words, 0);
      var why = null;
      if (hit.row.mine) {
        why = mineLabel;
      } else if (byOther > byName) {
        why = hit.row[other];
      } else if (byName === 0) {
        why = (hit.row.names || []).concat(hit.row.words || []).filter(function (key) {
          return score([key], wanted, words, 0) > 0;
        })[0] || null;
      }
      if (why) {
        var second = document.createElement('span');
        second.className = 'catalog-option-other';
        second.textContent = why;
        option.appendChild(second);
      }
      open.list.appendChild(option);
    });
    field.setAttribute('aria-expanded', 'true');
    field.removeAttribute('aria-activedescendant');
  }

  function move(step) {
    if (!open || !open.hits.length) return;
    var options = open.list.querySelectorAll('[role="option"]');
    if (open.active >= 0) options[open.active].setAttribute('aria-selected', 'false');
    open.active = (open.active + step + options.length) % options.length;
    options[open.active].setAttribute('aria-selected', 'true');
    open.field.setAttribute('aria-activedescendant', options[open.active].id);
    options[open.active].scrollIntoView({ block: 'nearest' });
  }

  /* All'uscita dal campo, un nome non scelto con un candidato forte: «Intendevi Lat machine?». Mai un blocco: il
     nome scritto resta un esercizio a sé se non si tocca. Forte vuol dire un nome o un sinonimo che comincia così
     (non una parola di ricerca: «panca» sta su più esercizi), da tre lettere; a pari merito il più comune, che il
     catalogo mette prima. Un nome già uguale a uno del catalogo non si propone: lo collega il server. */
  function suggest(field) {
    forgetSuggestion(field);
    var id = idFieldOf(field);
    if (!id || id.value || normalize(field.value).length < 3 || !field.dataset.catalogSuggest) return;
    // Il catalogo prima, poi i suoi: il primo candidato forte (un nome che comincia così, da tre lettere).
    var best = search(field.value).filter(function (hit) {
      return hit.score % 2 === 0 && hit.score < 100 && hit.score >= 22;
    })[0];
    if (!best) return;
    var name = best.row[language()] || best.row.it;
    var line = document.createElement('p');
    line.className = 'catalog-suggest';
    line.setAttribute('data-catalog-suggestion', '');
    var button = document.createElement('button');
    button.type = 'button';
    button.className = 'catalog-suggest-button';
    button.textContent = field.dataset.catalogSuggest.replace('%s', name);
    button.addEventListener('click', function () { pick(field, best.row); });
    line.appendChild(button);
    var anchor = anchorOf(field);
    anchor.parentNode.insertBefore(line, anchor.nextSibling);
  }

  document.addEventListener('focusin', function (event) {
    var field = event.target.closest && event.target.closest('[data-catalog-field]');
    if (!field) return;
    load().then(function () {
      if (document.activeElement === field && field.value.trim()) show(field);
    });
  });

  document.addEventListener('input', function (event) {
    var field = event.target.closest && event.target.closest('[data-catalog-field]');
    if (!field) return;
    var id = idFieldOf(field);
    var stillPicked = normalize(field.value) === normalize(field.dataset.catalogPicked);
    if (id && !stillPicked) id.value = '';
    forgetSuggestion(field);
    // Il nome appena scelto non riapre l'elenco: la scelta manda anche lei un «input».
    if (document.activeElement === field && !stillPicked) show(field);
  });

  /* All'uscita dal campo l'elenco si chiude, e arriva «Intendevi…?». Non se il dito e' sull'elenco: su iPhone l'uscita
     viene da quel tocco, e il click che sceglie arriva dopo (sopra, nell'elenco). Se non arriva - il dito ha fatto scorrere
     l'elenco - si chiude poco dopo, come sempre. */
  var CLICK_WAIT = 600;
  function leave(field) {
    if (document.activeElement === field) return;
    if (open && open.field === field) close();
    suggest(field);
  }

  document.addEventListener('focusout', function (event) {
    var field = event.target.closest && event.target.closest('[data-catalog-field]');
    if (!field) return;
    if (open && open.field === field && open.pressed) {
      clearTimeout(open.waiting);
      open.waiting = setTimeout(function () { leave(field); }, CLICK_WAIT);
      return;
    }
    close();
    suggest(field);
  });

  document.addEventListener('keydown', function (event) {
    if (!open || event.target !== open.field) return;
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      move(event.key === 'ArrowDown' ? 1 : -1);
    } else if (event.key === 'Enter' && open.active >= 0) {
      // Invio sceglie e non invia: il modulo si manda con il suo bottone.
      event.preventDefault();
      pick(open.field, open.hits[open.active].row);
    } else if (event.key === 'Escape') {
      // Chiude l'elenco e non il foglio: il <dialog> si chiude con il suo Esc solo a elenco chiuso.
      event.preventDefault();
      event.stopPropagation();
      close();
    }
  });
})();

/* ---------------------------------------------------------------------------
 * Quello che si apre si fa vedere fino in fondo.
 *
 * Luca, 08/10, aprendo «Dettagli alimentazione» sulla home: «quando e' espansa qualsiasi box la schermata deve
 * scorrere in modo da inquadrarla tutta. Ora si espande la box ma rimane falciata di sotto, costringendomi a una
 * seconda azione per scorrere. [...] Scorrere gia' automaticamente la schermata per visualizzare i contenuti della
 * box allineata al limite inferiore (sopra la barra). Se il contenuto e' molto lungo, allineare la box al limite
 * superiore». E il 19/10, aprendo un blocco di una scheda nuova: «la pagina viene rimandata immediatamente al limite
 * superiore, no, aggiungi una logica per cui in QUALSIASI caso in cui si apre una scheda, un box, un box di testo [...]
 * la schermata deve allinearsi automaticamente al limite inferiore dell'elemento appena aperto (solo nel caso in cui il
 * limite inferiore [...] vada a finire sotto il limite inferiore della schermata»), con «Tue considerazioni» del check-up.
 *
 * LA REGOLA, in un posto solo:
 *  - il fondo di quello che si e' aperto sta sopra al bordo di sotto: non si muove niente, nemmeno se la cima e' sopra;
 *  - esce da sotto: si scorre finche' il fondo e' dodici punti sopra la barra in basso (o il fondo del riquadro che scorre);
 *  - e' piu' alto dello spazio: si scorre finche' la cima e' sotto la testata, e mai verso l'alto.
 * Il salto in cima del 19/10 era la carta: si inquadrava la `.card` intorno alla piega, e nella creazione la carta e' tutto
 * il modulo dei blocchi, piu' alta dello schermo - quindi la sua cima. La carta conta ora solo se ci sta tutta.
 *
 * COSA SI APRE: un <details>, e un elemento che perde `hidden` (una casella di testo, un pannello, una riga che compare).
 * Dentro un foglio modale scorre il corpo del foglio, non la pagina: il riquadro che scorre e' il primo antenato che
 * scorre davvero, e i bordi sono i suoi.
 *
 * SOLO DOPO UN GESTO. Una piega si apre anche da sola - al caricamento, per `data-remember`, per i fogli che il server
 * manda aperti, arrivando da un'altra pagina della barra - e un elemento si scopre anche alla risposta di una richiesta:
 * li' la pagina non deve muoversi. Il gesto e' l'ultimo clic o tasto di non piu' di 700 ms prima; per una piega, dentro di
 * lei (anche «Registra un pasto» e' la riga di una piega). E quello che si scopre conta solo se comincia sullo schermo:
 * una riga che si scopre lontano (la X di un blocco quando se ne aggiunge un altro) non si insegue.
 *
 * SOTTO, DOPO UN FOTOGRAMMA: gli altri ascolti di `toggle` (l'esercizio che chiude gli altri, `data-remember`)
 * cambiano la pagina nello stesso istante, e la misura giusta e' quella dopo. Se la scatola cambia ancora altezza
 * (un contenuto che si assesta), una seconda misura la riprende. `toggle` non risale: si ascolta in cattura.
 *
 * Fuori: i fumetti del «?», il menu laterale, le conversazioni (scorrono nel loro riquadro), la testata, la barra e quello
 * che sta fermo sullo schermo (fisso o appiccicato). «Riduci movimento»: senza animazione.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var GESTO_MS = 700;
  var ARIA = 12;
  var GAP = 16;
  var ultimoGesto = -Infinity;
  var dove = null;

  function gesto(event) {
    ultimoGesto = performance.now();
    dove = event.target;
  }
  document.addEventListener('click', gesto, true);
  document.addEventListener('keydown', gesto, true);
  // La carta dell'alimentazione che arriva dopo un pasto tolto o mandato e' una risposta, non un gesto (08/11): arrivata in meno
  // di 700 ms da «Conferma», un suo elemento che si scopriva faceva scorrere la pagina di 30 punti.
  document.addEventListener('htmx:beforeSwap', function (event) {
    var bersaglio = event.detail && event.detail.target;
    if (bersaglio && bersaglio.id === 'nutrition') {
      ultimoGesto = -Infinity;
    }
  });

  function appenaToccato() {
    return performance.now() - ultimoGesto <= GESTO_MS;
  }

  /*
   * Quello che si e' toccato resta sotto al dito mentre il resto cambia (19/10): aprire un blocco o un esercizio chiude
   * quello aperto sopra, e senza questo il sommario appena toccato saliva di cinquecento punti (da 645 a 151, a 390).
   * Si misura la cima prima, si cambia, e la pagina scorre subito della differenza; il fondo lo inquadra poi la regola sotto.
   */
  window.myonoTieniFermo = function (el, cambia) {
    var prima = el.getBoundingClientRect().top;
    cambia();
    var scarto = el.getBoundingClientRect().top - prima;
    if (Math.abs(scarto) > 1) {
      window.scrollBy({ top: scarto, behavior: 'instant' });
    }
  };

  function esclusa(el) {
    return !!el.closest('.explain, .menu-group, .bubble, #chat-scroll, nav.top, .bottom-bar');
  }

  /* Il primo antenato che scorre davvero (il corpo di un foglio), o null: la pagina. */
  function riquadro(el) {
    for (var su = el.parentElement; su && su !== document.body && su !== document.documentElement; su = su.parentElement) {
      var y = window.getComputedStyle(su).overflowY;
      if ((y === 'auto' || y === 'scroll') && su.scrollHeight > su.clientHeight + 1) {
        return su;
      }
    }
    return null;
  }

  function limiti(scorre) {
    if (scorre) {
      var r = scorre.getBoundingClientRect();
      return { sopra: r.top + ARIA, sotto: r.bottom - ARIA };
    }
    var testata = document.querySelector('nav.top');
    var barra = document.querySelector('.bottom-bar');
    // During a workout two more things stand still: the running card under the top bar and the rest above the bottom one.
    var running = document.querySelector('.session-top.is-running');
    var rest = document.querySelector('[data-rest-timer]:not([hidden])');
    var sopra = (testata ? testata.getBoundingClientRect().bottom : 0) + (running ? running.offsetHeight : 0);
    var sotto = Math.min(barra ? barra.getBoundingClientRect().top : window.innerHeight,
      rest ? rest.getBoundingClientRect().top : window.innerHeight);
    return { sopra: sopra + ARIA, sotto: sotto - ARIA };
  }

  /*
   * An exercise of the workout opens in one place only: at the top, right under the running card, with the gap the cards have
   * between them (28/12, Davide, with a video: «Ogni esercizio deve aprirsi con questa vista, non casuale»). The rule below
   * looked at the bottom and never went back up, so a card opened with its name under the running card, or halfway through
   * when the one above it folded. At once and not by scrolling; again on the next frame, for a browser that moves the page
   * by itself when something above it folds.
   */
  window.myonoExerciseOnTop = function (card) {
    function place() {
      var top = card.getBoundingClientRect().top - limiti(null).sopra + ARIA - GAP;
      if (Math.abs(top) > 1) window.scrollTo({ top: window.scrollY + top, left: 0, behavior: 'instant' });
    }
    place();
    window.requestAnimationFrame(place);
  };

  /* Di quanto deve scorrere (positivo: verso il basso) perche' il fondo della scatola sia in vista; mai verso l'alto. */
  function scarto(scatola, l) {
    var r = scatola.getBoundingClientRect();
    if (r.bottom <= l.sotto) {
      return 0;
    }
    if (r.height > l.sotto - l.sopra) {
      return Math.max(0, r.top - l.sopra);
    }
    return r.bottom - l.sotto;
  }

  /*
   * La carta intorno, se ci sta tutta e sta dentro a quello che scorre; altrimenti quello che si e' aperto (il blocco, non
   * il modulo dei blocchi). Un foglio e' lui stesso una carta, che contiene il suo corpo: il suo fondo e' sempre in vista.
   */
  function scatolaDi(el, l, scorre) {
    var carta = el.parentElement && el.parentElement.closest('.card');
    if (carta && (!scorre || scorre.contains(carta)) && carta.getBoundingClientRect().height <= l.sotto - l.sopra) {
      return carta;
    }
    return el;
  }

  function inquadra(el) {
    var scorre = riquadro(el);
    var l = limiti(scorre);
    var d = Math.round(scarto(scatolaDi(el, l, scorre), l));
    if (d > 0) {
      var ridotto = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
      (scorre || window).scrollBy({ top: d, behavior: ridotto ? 'instant' : 'smooth' });
    }
    return d;
  }

  /* Dopo un fotogramma, e di nuovo se intanto ha cambiato altezza. */
  function seguiDopo(el, ancoraAperto) {
    window.requestAnimationFrame(function () {
      if (!ancoraAperto()) {
        return;
      }
      var altezza = el.getBoundingClientRect().height;
      inquadra(el);
      window.setTimeout(function () {
        if (ancoraAperto() && Math.abs(el.getBoundingClientRect().height - altezza) > 2) {
          inquadra(el);
        }
      }, 350);
    });
  }

  document.addEventListener('toggle', function (event) {
    var piega = event.target;
    if (!piega || piega.tagName !== 'DETAILS' || !piega.open || esclusa(piega) || piega.matches('.session-exercise')) {
      return;
    }
    // Un tocco dentro alla piega, di poco prima: un tocco altrove - la barra che porta alla home, dove una piega ricordata si
    // riapre da sola - non e' il gesto di questa piega.
    if (!appenaToccato() || !dove || !piega.contains(dove)) {
      return;
    }
    seguiDopo(piega, function () { return piega.open; });
  }, true);

  /*
   * UN PASSO CHE CAMBIA NON È QUALCOSA CHE SI APRE (05/12). I moduli a passi scoprono il passo nuovo togliendo `hidden`, e
   * questo modulo lo faceva scorrere fino in fondo a ogni «Avanti»: la pagina saltava (Luca, con un video: «devono rimanere
   * ferme [...] non deve spostarle a caso»). Chi cambia passo segna il modulo per il giro in corso
   * (`window.myonoStepChanging`), e quello che scopre lì dentro in quel giro non sposta niente. Un'altra cosa scoperta dopo,
   * da un tocco dentro al passo, si fa vedere come sempre.
   */
  var stepping = [];
  window.myonoStepChanging = function (form) {
    if (!form || stepping.indexOf(form) >= 0) return;
    stepping.push(form);
    window.setTimeout(function () { stepping.splice(stepping.indexOf(form), 1); }, 0);
  };
  function inAStepChange(el) {
    return stepping.some(function (form) { return form.contains(el); });
  }

  /*
   * E il passo nuovo resta dov'era la carta: se la sua cima è sullo schermo la pagina non si muove; se è sopra (si era scesi
   * fino ad «Avanti» di un passo lungo) torna appena sotto la barra in alto, di colpo e non scorrendo.
   */
  window.myonoKeepTheStepInView = function (form) {
    if (!form) return;
    var bar = document.querySelector('nav.top');
    var under = bar ? Math.max(0, bar.getBoundingClientRect().bottom) : 0;
    var top = form.getBoundingClientRect().top;
    if (top < under) {
      window.scrollTo({ top: window.scrollY + top - under - ARIA, left: 0, behavior: 'instant' });
    }
  };

  /* Un elemento che perde `hidden` dopo un gesto: il piu' basso di quelli che cominciano sullo schermo. */
  function scoperti(mutazioni) {
    if (!appenaToccato()) {
      return;
    }
    var scelto = null;
    var fondo = -Infinity;
    mutazioni.forEach(function (m) {
      var el = m.target;
      if (m.oldValue === null || el.hidden || el.tagName === 'DIALOG' || !el.getClientRects().length || esclusa(el)
          || inAStepChange(el)) {
        return;
      }
      var posizione = window.getComputedStyle(el).position;
      if (posizione === 'fixed' || posizione === 'sticky') {
        return;
      }
      var r = el.getBoundingClientRect();
      var l = limiti(riquadro(el));
      if (r.height < 1 || r.top >= l.sotto || r.bottom <= l.sopra) {
        return;
      }
      if (r.bottom > fondo) {
        fondo = r.bottom;
        scelto = el;
      }
    });
    if (scelto) {
      var el = scelto;
      seguiDopo(el, function () { return !el.hidden && el.isConnected; });
    }
  }

  new MutationObserver(scoperti).observe(document.documentElement, {
    subtree: true, attributes: true, attributeFilter: ['hidden'], attributeOldValue: true
  });
})();

/* ---------------------------------------------------------------------------
 * «Fatto» sopra la tastiera (03/12 per i numeri; dal 05/12 sopra ogni tastiera: layout.html, `.keyboard-done` in app.css). Dal 03/12 sera è un tasto con lo
 * stile della tastiera del telefono, dal 06/12 con la forma e il colore dei suoi tasti (app.css), e la casella toccata della
 * seduta si ferma sotto la testata ferma.
 *
 * Davide, con la cattura della seduta e la tastiera numerica aperta: «Aggiungi un bottone qua per approvare/inserire che chiude
 * la tastiera». La tastiera dei numeri dell'iPhone non ha un tasto per chiudersi, e nell'app nemmeno la barra con la spunta.
 * Il bottone si vede finche' il fuoco e' in un campo di numeri (gli stessi che si selezionano al tocco), solo con il dito; al
 * tocco il fuoco non passa al bottone (pointerdown fermato) e il campo lo perde: la tastiera si chiude, e il campo si salva come
 * a ogni uscita. Nomi in inglese.
 *
 * DAL 05/12 SU OGNI TASTIERA, ANCHE NEI FOGLI (Luca: «ogni volta in cui si apre la tastiera per scrivere o per inserire dati
 * qualsiasi cosa [...] una pastiglia uguale allo stile della tastiera con scritto fatto, che toccata chiude la tastiera.
 * Ovunque nell'app, ovunque»). Il tasto si accende per ogni campo che apre la tastiera (TYPED: i testi, le aree di testo, i
 * numeri) e dice «Fatto» anche su Android (la pastiglia del 05/12 è diventata un tasto il 06/12). In un foglio aperto il <dialog> sta nello strato in cima e il
 * tasto nel guscio gli resterebbe sotto: lo script lo porta dentro al foglio, e lo riporta nel guscio quando il
 * foglio non scrive più. E sta APPENA SOPRA LA TASTIERA, A DESTRA, ovunque (05/12, Luca: «Sopra la tastiera OVUNQUE»): lo
 * script ne calcola la cima dalla vista visibile (`--keyboard-done-top`, app.css) a ogni suo passo. I campi di numeri (FIELDS) restano quelli della testata ferma della seduta.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var FIELDS = 'input[inputmode="decimal"], input[inputmode="numeric"], input[type="number"], input.session-box';
  // Ogni campo che apre la tastiera (05/12). Non le date, le ore e le scelte: aprono la rotella del sistema, che ha il suo «Fine».
  var TYPED = 'input:not([type]), input[type="text"], input[type="email"], input[type="password"], input[type="search"], '
    + 'input[type="tel"], input[type="url"], input[type="number"], textarea, [contenteditable="true"]';
  if (!window.matchMedia || !window.matchMedia('(pointer: coarse)').matches) return;

  // Lo stile della tastiera del telefono (03/12; dal 06/12 la forma e il colore dei suoi tasti): il tasto dell'iPhone o quello
  // di Gboard. Un'altra tastiera, o un telefono che non si riconosce, ha quello dell'iPhone.
  var android = /Android/i.test(navigator.userAgent || '');
  var done = document.querySelector('[data-keyboard-done]');
  if (!done) return;
  done.classList.add(android ? 'is-android' : 'is-ios');

  /*
   * LA CASELLA SOTTO LA TESTATA FERMA DELLA SEDUTA (03/12, con due catture: la riga 3 per metà sotto «In esecuzione», e com'era
   * giusto, con l'aria sopra). L'iPhone porta la casella sopra la tastiera senza sapere della testata ferma: se ci finisce sotto,
   * la pagina scende fino a lasciarle HEAD_MARGIN punti. A una posizione, non a uno scarto: ripetuta mentre la tastiera si apre -
   * a ogni passo della vista visibile, per un secondo - arriva allo stesso punto, e a posto non fa niente.
   */
  var HEAD_MARGIN = 16;
  var watchUntil = 0;

  function keepBelowTheHead() {
    var field = document.activeElement;
    var head = document.querySelector('.session-top.is-running');
    if (!head || !field || !field.matches || !field.matches(FIELDS) || !head.parentNode.contains(field)) return;
    var box = field.closest('.session-cell') || field;
    var under = head.getBoundingClientRect().bottom + HEAD_MARGIN - box.getBoundingClientRect().top;
    if (under > 0) window.scrollTo({ top: window.scrollY - under, left: 0, behavior: 'instant' });
  }

  document.addEventListener('focusin', function () {
    watchUntil = Date.now() + 1000;
    window.requestAnimationFrame(keepBelowTheHead);
  }, true);
  if (window.visualViewport) {
    var follow = function () { if (Date.now() < watchUntil) keepBelowTheHead(); };
    window.visualViewport.addEventListener('resize', follow);
    window.visualViewport.addEventListener('scroll', follow);
  }

  function typing() {
    var el = document.activeElement;
    return !!(el && el.matches && el.matches(TYPED) && !el.readOnly && !el.disabled);
  }

  /*
   * IN UN FOGLIO, DENTRO AL FOGLIO (05/12). Un <dialog> modale sta nello strato in cima: il tasto nel guscio gli resta sotto,
   * visibile e senza il dito. Lo si porta nel foglio, figlio del <dialog>: fisso, resta nell'angolo dello schermo come fuori
   * (il foglio non ha un transform a riposo, e il suo overflow non taglia un fisso). Fuori dai fogli torna in fondo al <body>,
   * dove l'ha scritto il guscio. Spostare un bottone non perde il suo ascolto: il tocco è delegato sul documento.
   *
   * E TORNA NEL GUSCIO APPENA NON SI SCRIVE PIÙ, e lo si tiene per riferimento, non lo si cerca nella pagina (07/12, Luca,
   * con la cattura della seduta e la tastiera dei numeri aperta senza il tasto: «Manca bottone fatto, deve essere ovunque»).
   * Un foglio chiuso si toglie dal documento (#trend-slot si svuota, «Sostituisci per oggi» compreso): il tasto rimasto dentro
   * se ne andava con lui, e da lì fino a ricaricare la pagina non lo trovava più nessuno. Ora esce dal foglio con il fuoco, e
   * se un foglio sparisce mentre ci si scrive lo si riporta nel guscio al campo dopo: un bottone staccato dal documento ha
   * ancora un genitore, il foglio tolto, che non è il guscio.
   */
  function placeFor(done, field) {
    var sheet = field && field.closest ? field.closest('dialog[open]') : null;
    var home = sheet || document.body;
    if (done.parentNode !== home) home.appendChild(done);
  }

  /*
   * APPENA SOPRA LA TASTIERA, A DESTRA, OVUNQUE (05/12, Luca: «Sopra la tastiera OVUNQUE»). Per qualche ora è stato
   * nell'angolo in alto a destra dello schermo, sopra al menu: «in alto a destra» era della tastiera, non dello schermo. La
   * cima della tastiera la dice la vista visibile (offsetTop + height): sull'iPhone la tastiera copre la pagina senza
   * rimpicciolirla, e un fisso in basso le resterebbe sotto. Il tasto sta KEY_GAP punti sopra di lei; il conto va in
   * --keyboard-done-top (app.css) a ogni passo della vista.
   */
  function pinAboveTheKeys(done) {
    var view = window.visualViewport;
    if (!view) return;
    var top = view.offsetTop + view.height - (done.offsetHeight || 44) - KEY_GAP;
    done.style.setProperty('--keyboard-done-top', Math.max(0, Math.round(top)) + 'px');
  }
  var KEY_GAP = 8;

  /*
   * SOLO CON LA TASTIERA A SCHERMO (03/12: «appare solo quando appare la tastiera, se non c'è tastiera a schermo non c'è
   * nemmeno il bottone»). La tastiera la dice la vista visibile: l'altezza piena si prende quando non si scrive (e all'avvio),
   * e la tastiera è aperta quando la vista è più bassa di KEYBOARD_MIN punti. Con una tastiera esterna, o mentre la tastiera
   * sta ancora salendo, il bottone non c'è: arriva al primo passo della vista che la mostra.
   */
  var KEYBOARD_MIN = 120;
  var fullHeight = window.visualViewport ? window.visualViewport.height : window.innerHeight;

  function keyboardShown() {
    if (!window.visualViewport) return false;
    return window.visualViewport.height < fullHeight - KEYBOARD_MIN;
  }

  function update() {
    var field = document.activeElement;
    var on = typing();
    if (!on && window.visualViewport) fullHeight = Math.max(fullHeight, window.visualViewport.height);
    // In un foglio aperto il tasto va nel foglio (placeFor): fino al 05/12 nei fogli non c'era, perché nel guscio restava sotto
    // al <dialog>. Senza un campo torna nel guscio (07/12).
    placeFor(done, on ? field : null);
    if (on) pinAboveTheKeys(done);
    done.hidden = !on || !keyboardShown();
    // Uscendo dai numeri in un altro modo (un tocco altrove, un foglio) la vista resta dov'e': si dimentica.
    if (!on) restoreTo = null;
  }

  document.addEventListener('focusin', update, true);
  // Un altro campo prende il fuoco subito dopo: si guarda a fuoco arrivato.
  document.addEventListener('focusout', function () { window.setTimeout(update, 0); }, true);

  // Il clic che segue il tocco: il bottone e' gia' nascosto, e cadrebbe su quello che c'e' sotto - la barra in basso, il suo
  // menu (provato col dito). Si mangia una volta; l'ascolto si disarma al tocco dopo o dopo mezzo secondo (src/main/resources/static/CLAUDE.md).
  var swallowUntil = 0;
  document.addEventListener('click', function (event) {
    if (Date.now() < swallowUntil) {
      swallowUntil = 0;
      event.preventDefault();
      event.stopPropagation();
    }
  }, true);

  /*
   * E «FATTO» RIMETTE LA VISTA DOV'ERA AL TOCCO DELLA CASELLA (03/12: «Quando premo fatto per approvare il valore che ho
   * inserito, la vista deve tornare esattamente a come era quando ho cliccato il box»). La posizione si prende al tocco della
   * prima casella, prima che la tastiera e la testata ferma la spostino; passando da una casella all'altra resta quella. Al tocco
   * di «Fatto» si rimette, e di nuovo a ogni passo della vista visibile per un secondo, mentre la tastiera si chiude e la pagina
   * si riallunga: una posizione, non uno scarto. Il tocco dopo ferma tutto.
   */
  var restoreTo = null;
  var backTo = 0;
  var backUntil = 0;

  function goBack() {
    if (Date.now() < backUntil) window.scrollTo({ top: backTo, left: 0, behavior: 'instant' });
  }
  if (window.visualViewport) {
    // La tastiera che sale o scende cambia la vista visibile: il bottone la segue.
    window.visualViewport.addEventListener('resize', update);
    window.visualViewport.addEventListener('scroll', update);
    window.visualViewport.addEventListener('resize', goBack);
    window.visualViewport.addEventListener('scroll', goBack);
  }

  document.addEventListener('pointerdown', function (event) {
    var touched = event.target.closest ? event.target.closest(TYPED) : null;
    if (touched && !typing()) restoreTo = window.scrollY;
    var done = event.target.closest ? event.target.closest('[data-keyboard-done]') : null;
    if (!done) {
      swallowUntil = 0;
      backUntil = 0;
      return;
    }
    event.preventDefault();
    swallowUntil = Date.now() + 500;
    var field = document.activeElement;
    if (field && typeof field.blur === 'function') field.blur();
    done.hidden = true;
    if (restoreTo !== null) {
      backTo = restoreTo;
      restoreTo = null;
      backUntil = Date.now() + 1000;
      window.scrollTo({ top: backTo, left: 0, behavior: 'instant' });
    }
  }, true);
})();


/* ---------------------------------------------------------------------------
 * Toccare un campo di numeri lo seleziona tutto.
 *
 * Luca, 08/10, cambiando un carico a meta' allenamento: «cliccando il box le cifre dentro devono essere automaticamente
 * selezionate tutte, in modo che l'utente debba solo cliccare e scrivere il nuovo valore, senza impazzire a selezionare o
 * meno le cifre da modificare». E dopo: «stessa logica in tutti i campi in cui si puo' inserire valori. Anche se era vuoto,
 * inserisco un valore e dopo voglio modificarlo». Prima il tocco metteva il cursore in fondo («75|»), e per cambiare il
 * numero bisognava tenere premuto, trascinare le due maniglie e scegliere «Taglia».
 *
 * QUALI CAMPI. Quelli dove si scrive un valore: `inputmode` decimale o numerico (chili, ripetizioni, recupero, km, altezza,
 * circonferenze, frequenza, ore e minuti) e `type="number"` (calorie, macro, sedute a settimana). I testi - nomi, note,
 * la domanda al coach - restano come sono: li' un tocco serve a mettere il cursore; le date e le ore hanno il loro
 * selettore. Vale anche per i campi che arrivano dopo (una serie aggiunta, una carta di uno scambio HTMX): un ascolto solo
 * sul documento, in cattura (`focusin` risale, `focus` no).
 *
 * A OGNI TOCCO, non solo al primo: un campo svuotato, riempito e toccato di nuovo si seleziona di nuovo. Se il tocco lascia il
 * cursore fermo (nessuna selezione) si seleziona tutto; se l'atleta ha trascinato il mouse e ha scelto una parte, si
 * lascia stare.
 *
 * PIU' VOLTE, e non una: il browser decide dove mettere il cursore DOPO il fuoco, al rilascio del dito o del mouse, e
 * sull'iPhone la selezione fatta durante il fuoco si perde. Si seleziona subito, al fotogramma dopo, e a 60 e 160 ms dal
 * rilascio; ma solo se il valore e' ancora quello del tocco: chi ha cominciato a scrivere ha il cursore dopo la prima cifra, e
 * riselezionare gli mangerebbe la seconda.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var CAMPI = 'input[inputmode="decimal"], input[inputmode="numeric"], input[type="number"], input.session-box';

  function eUnCampo(el) {
    return !!(el && el.matches && el.matches(CAMPI) && !el.readOnly && !el.disabled);
  }

  function tutto(campo) {
    if (document.activeElement !== campo || !campo.value) {
      return;
    }
    try {
      campo.setSelectionRange(0, campo.value.length);
    } catch (e) {
      campo.select();   // type="number" non ha un cursore da leggere: select() si
    }
  }

  /* Il cursore e' fermo, o non lo si sa leggere (type="number"): non c'e' una parte scelta dall'atleta da rispettare. */
  function senzaSceltaDellAtleta(campo) {
    return campo.selectionStart === null || campo.selectionStart === campo.selectionEnd;
  }

  /*
   * Subito se il cursore e' fermo, e poi ai due controlli dopo il rilascio: e' DOPO il rilascio che il browser mette il
   * cursore, anche quando al rilascio il campo era ancora tutto selezionato (un secondo tocco su un campo gia' scelto).
   */
  function selezionaDopo(campo) {
    var valore = campo.value;
    function riprova() {
      if (campo.value === valore && senzaSceltaDellAtleta(campo)) {
        tutto(campo);
      }
    }
    riprova();
    window.requestAnimationFrame(riprova);
    window.setTimeout(riprova, 60);
    window.setTimeout(riprova, 160);
  }

  document.addEventListener('focusin', function (event) {
    if (eUnCampo(event.target)) {
      selezionaDopo(event.target);
    }
  }, true);

  ['mouseup', 'pointerup', 'touchend'].forEach(function (nome) {
    document.addEventListener(nome, function (event) {
      var campo = event.target;
      if (!eUnCampo(campo) || document.activeElement !== campo) {
        return;
      }
      // Il mouse di Safari mette il cursore al rilascio, e il rilascio non serve a nient'altro in un campo di numeri.
      if (nome === 'mouseup' && event.cancelable && senzaSceltaDellAtleta(campo)) {
        event.preventDefault();
      }
      selezionaDopo(campo);
    }, true);
  });
})();



/* ---------------------------------------------------------------------------
 * «Dal … al …» del piano fatto di schede (DA-FARE §37 L2, mock 3 dell'08/10).
 *
 * La riga la scrive il server per la scelta con cui la pagina arriva; qui si riscrive quando cambia la durata o la
 * gara. Le date sono gia' sulle scelte, composte in Java: la durata ha le sue (data-from, data-to; «Sempre» solo
 * l'inizio), una gara ha il suo giorno (data-to) e un inizio per ogni durata (data-from-4, -8, -12, -sempre). Nessuna data si calcola qui. Il modello della
 * frase viaggia sulla riga, con i segnaposti {from} e {to}.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  document.addEventListener('change', function (event) {
    var campo = event.target;
    if (!campo || (campo.name !== 'settimane' && campo.name !== 'evento')) return;
    var modulo = campo.form;
    var riga = modulo && modulo.querySelector('[data-plan-span]');
    if (!riga) return;
    var durata = modulo.querySelector('input[name="settimane"]:checked');
    var gara = modulo.querySelector('input[name="evento"]:checked');
    if (!durata) return;
    var dal = durata.getAttribute('data-from');
    var al = durata.getAttribute('data-to');
    if (gara && gara.value) {
      dal = gara.getAttribute('data-from-' + durata.value) || dal;
      al = gara.getAttribute('data-to') || al;
    }
    // «Sempre» senza una gara non ha fine: la frase e' l'altra, con l'inizio solo.
    var frase = riga.getAttribute(al ? 'data-span-template' : 'data-span-open');
    if (!frase || !dal) return;
    riga.textContent = frase.replace('{from}', dal).replace('{to}', al || '');
  });
})();

/* ---------------------------------------------------------------------------
 * «I tuoi consensi» (23/10): l'interruttore scorre al tocco, e la riga dei permessi apre le impostazioni del telefono.
 *
 * L'interruttore e' un modulo: la risposta del server riscrive la carta con lo stato vero e «Spento ora ✓». Il pallino
 * pero' si sposta subito, come quello del telefono: aspettare la risposta per vederlo muovere sembra un tocco perso. Se
 * la richiesta fallisce torna com'era (htmx non scambia su un errore, e la carta resterebbe a dire il falso).
 *
 * La riga dei permessi nasce nascosta e si mostra solo se il ponte sa aprire le impostazioni: un bottone che non fa niente
 * e' peggio di nessun bottone (la stessa regola della carta di Sincronizzazioni).
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  function flip(form) {
    var button = form && form.querySelector('[data-consent-switch]');
    if (button) {
      button.setAttribute('aria-checked', button.getAttribute('aria-checked') === 'true' ? 'false' : 'true');
    }
  }
  document.addEventListener('htmx:beforeRequest', function (event) {
    var form = event.detail && event.detail.elt;
    if (form && form.classList && form.classList.contains('consent-form')) flip(form);
  });
  document.addEventListener('htmx:responseError', function (event) {
    var form = event.detail && event.detail.elt;
    if (form && form.classList && form.classList.contains('consent-form')) flip(form);
  });
  document.addEventListener('htmx:sendError', function (event) {
    var form = event.detail && event.detail.elt;
    if (form && form.classList && form.classList.contains('consent-form')) flip(form);
  });

  var capacitor = window.Capacitor;
  var plugin = capacitor && capacitor.Plugins && capacitor.Plugins.MyonoHealth;
  var row = document.querySelector('[data-phone-settings-row]');
  if (!row || !plugin || typeof plugin.openHealthSettings !== 'function') return;
  row.hidden = false;
  row.addEventListener('click', function (event) {
    if (!event.target.closest('[data-phone-settings]')) return;
    plugin.openHealthSettings().then(function (result) {
      if (!result || result.opened !== true) row.hidden = true;
    }, function () { row.hidden = true; });
  });
})();

/* ---------------------------------------------------------------------------
 * Il percorso del test (07/11, DA-FARE §67b): le caselle e il bottone di una card.
 *
 * Luca, 07/11: «Accordo di riservatezza le caselle mettile in fondo e forza a scorrere tutto fino in fondo prima di poter
 * spuntare e avanzare, bottone avanzamento grigio finché non soddisfatte tutte le condizioni». Quindi: dove la card ha la
 * fine del testo segnata (data-read-to-end, dopo l'ultimo articolo dell'NDA) le caselle restano spente finché quella fine
 * non è passata sullo schermo (in cima alla card una riga lo dice); e il bottone di ogni card con caselle resta spento (grigio, `.btn:disabled`) finché non sono
 * spuntate tutte e scritti i campi che lo chiedono (data-needed: nome, cognome e data di nascita dell'NDA). Senza script le caselle e il bottone sono accesi: le spunte le chiede comunque il server
 * (TesterAgreements.accept), che lo scorrere non lo può sapere.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var modulo = document.querySelector('form.tester-accept');
  if (!modulo) return;
  var caselle = Array.prototype.slice.call(modulo.querySelectorAll('input[type="checkbox"]'));
  // I campi che devono essere scritti per continuare: nome, cognome e data di nascita dell'NDA.
  var campi = Array.prototype.slice.call(modulo.querySelectorAll('[data-needed]'));
  var bottone = modulo.querySelector('.tester-go');
  if (!bottone || !caselle.length) return;
  var fine = document.querySelector('[data-read-to-end]');
  var letto = !fine || !('IntersectionObserver' in window);

  function aggiorna() {
    caselle.forEach(function (casella) {
      casella.disabled = !letto;
      if (!letto) casella.checked = false;
    });
    bottone.disabled = !letto || caselle.some(function (casella) { return !casella.checked; })
        || campi.some(function (campo) { return !campo.value.trim(); });
  }

  if (!letto) {
    var osserva = new IntersectionObserver(function (voci) {
      if (voci.some(function (voce) { return voce.isIntersecting; })) {
        letto = true;
        osserva.disconnect();
        aggiorna();
      }
    });
    osserva.observe(fine);
  }
  caselle.forEach(function (casella) { casella.addEventListener('change', aggiorna); });
  campi.forEach(function (campo) {
    campo.addEventListener('input', aggiorna);
    campo.addEventListener('change', aggiorna);
  });
  aggiorna();
})();

/* ---------------------------------------------------------------------------
 * Il percorso del test: la card lasciata esce a sinistra (Luca, 07/11: «In totale devono essere 4 e devono scorrere tutte da
 * destra verso sinistra»). Ogni card è una pagina sua, quindi l'uscita è qui e l'entrata della nuova nel foglio di stile
 * (tester-card-enter): toccate le frecce o inviata la card, la card prende is-leaving e solo dopo si va avanti. Un invio
 * fermato da un altro (una validazione) non esce. Con «riduci movimento», o senza script, si va avanti subito; tornando
 * indietro dalla cronologia (bfcache) la card si rimette dov'era.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var card = document.querySelector('.tester-welcome .tester-card');
  if (!card) return;
  var fermo = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  var USCITA_MS = 220;
  var partito = false;

  function esci(poi) {
    if (fermo) { poi(); return; }
    partito = true;
    card.classList.add('is-leaving');
    window.setTimeout(poi, USCITA_MS);
  }

  document.addEventListener('click', function (evento) {
    var freccia = evento.target.closest && evento.target.closest('a.tester-arrow[href]');
    if (!freccia || evento.defaultPrevented || evento.metaKey || evento.ctrlKey || evento.shiftKey) return;
    evento.preventDefault();
    if (partito) return;
    esci(function () { window.location.href = freccia.href; });
  });

  document.addEventListener('submit', function (evento) {
    var modulo = evento.target;
    if (!modulo.matches || !modulo.matches('form.tester-accept') || evento.defaultPrevented) return;
    evento.preventDefault();
    if (partito) return;
    esci(function () { HTMLFormElement.prototype.submit.call(modulo); });
  });

  window.addEventListener('pageshow', function (evento) {
    if (evento.persisted) {
      partito = false;
      card.classList.remove('is-leaving');
    }
  });
})();

/* ---------------------------------------------------------------------------
 * L'anello di Galassia: la luce disegnata una volta.
 *
 * Luca, 12/11, sui mock: un filo sottile che «si assottiglia» all'inizio e alla fine, con un alone forte nei due colori
 * della tavolozza. Un tratto SVG non si assottiglia, e un alone su un arco che si disegna e' una sfocatura per fotogramma
 * (il 28/10 la Home scattava su Android per questo: NoGlowTest). Quindi l'arco SVG si disegna come sempre, sottile e senza
 * filtri, e la luce e' una tela disegnata qui UNA volta, all'arrivo della pagina: il foglio di stile la tiene spenta finche'
 * l'arco non si ferma, poi la accende e la fa battere con l'anello (gauge-light), muovendo solo opacita' e scala. Accesa la
 * tela, l'anello porta is-lit e l'arco SVG si spegne; se qui qualcosa va storto la classe non arriva, e resta l'arco di sempre.
 *
 * In Galassia, e dal 15/12 in Bento aperto come un quadrante (data-style sul tag html), solo con una lettura (un anello a vuoto non si accende), una volta per anello:
 * sulla Home che arriva senza ricaricare, e su una carta scambiata da htmx, si rifa' sul contenuto nuovo.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var GIRO = 389.6;          // la circonferenza dell'arco nel frammento (stroke-dasharray, raggio 62)
  var RAGGIO = 62 / 140;     // il raggio sul lato del disegno (viewBox 140)
  var FUORI = 0.45;          // .gauge-lit sporge del 45% per lato: lo spazio dell'alone (30% fino al 13/11, con l'alone piu' corto)
  var PEZZI = 240;           // l'arco in pezzi, ognuno con il suo colore e il suo spessore

  function rgb(colore) {
    var tela = document.createElement('canvas');
    tela.width = tela.height = 1;
    var c = tela.getContext('2d');
    c.fillStyle = '#000';
    c.fillStyle = colore;
    c.fillRect(0, 0, 1, 1);
    var d = c.getImageData(0, 0, 1, 1).data;
    return [d[0], d[1], d[2]];
  }

  // Pieno a meta' arco, a zero ai due capi.
  function assottiglia(t) { return Math.pow(Math.sin(Math.PI * Math.min(1, Math.max(0, t))), 0.7); }

  // L'arco a pezzi, dall'alto in senso orario fino al valore: colore dall'accento al dettaglio, spessore e opacita' che
  // seguono assottiglia(). `largo` e' lo spessore pieno, in punti del disegno.
  // `piu` allarga ogni pezzo di tanti punti, come lo spread di un box-shadow (13/11, l'alone dei pallini).
  // Il colore piu' denso dal 13/11 (Luca: «un po' più alone, l'anello un po' più denso di colore»): l'opacita' del filo da
  // 0,3-1 a 0,6-1 lungo l'arco, e il filo da 4 a 5 punti. L'alone parte dal filo, quindi cresce con lui, con i numeri dei pallini.
  // E da 5 a 8,5 il 14/11 (Luca: «inverti lo spessore, condizione spesso come calorie»), con lo stroke-width dell'arco in app.css.
  var FILO = 8.5;
  // Bento (15/12) draws the ring open like a gauge, the gap at the bottom: it starts at START and a full reading runs SWEEP.
  var START = 131.7 * Math.PI / 180, SWEEP = 276.6 * Math.PI / 180;
  function arco(c, cx, cy, r, valore, da, a, largo, colore, piu, aperto) {
    var inizio = aperto ? START : -Math.PI / 2, giro = valore * (aperto ? SWEEP : 2 * Math.PI);
    c.lineCap = 'round';
    for (var i = 0; i < PEZZI; i++) {
      var t0 = i / PEZZI, t1 = Math.min(1, (i + 1.6) / PEZZI), tm = (t0 + t1) / 2, pieno = assottiglia(tm);
      var col = colore || [0, 1, 2].map(function (k) { return Math.round(da[k] + (a[k] - da[k]) * tm); });
      c.beginPath();
      c.arc(cx, cy, r, inizio + t0 * giro, inizio + t1 * giro);
      c.strokeStyle = 'rgba(' + col.join(',') + ',' + ((colore ? 0.6 : 0.6 + 0.4 * pieno) * (colore ? pieno : 1)) + ')';
      c.lineWidth = largo * (0.18 + 0.82 * pieno) + (piu || 0);
      c.stroke();
    }
  }

  // L'alone dell'anello, quello che avevano i pallini di «Questa settimana» (13/11, Luca: «Dai stesso alone dei pallini, identico
  // come estensione e densità»; i pallini non ci sono più dal 06/12): due luci, nell'ordine in cui si dipingono - [sfocatura,
  // allargamento, opacita'], in punti: 16 allargata di 2 al 45%, sotto, e 6 all'85%.
  var ALONE = [[16, 2, 0.45], [6, 0, 0.85]];
  // Quanto si allarga la tela quando batte (app.css, @keyframes gauge-light, scale(1.06)): la rampa sul bordo del riquadro
  // si stringe di tanto verso il centro, se no al picco del battito l'alone tornerebbe tagliato di netto per mezzo secondo.
  var BATTITO = 1.06;

  // Le tre medie mobili che insieme fanno una gaussiana di deviazione `sigma` (la sfocatura di un box-shadow e' il doppio
  // della deviazione): i raggi delle tre.
  function medie(sigma) {
    var ideale = Math.sqrt(4 * sigma * sigma + 1), sotto = Math.floor(ideale);
    if (sotto % 2 === 0) sotto--;
    var quante = Math.round((12 * sigma * sigma - 3 * sotto * sotto - 12 * sotto - 9) / (-4 * sotto - 4));
    return [0, 1, 2].map(function (i) { return ((i < quante ? sotto : sotto + 2) - 1) / 2; });
  }

  // Una media mobile di raggio `r` lungo le righe o lungo le colonne, da `da` ad `a`; fuori dalla tela e' trasparente.
  function media(da, a, w, h, r, righe) {
    var linee = righe ? h : w, lungo = righe ? w : h, passo = righe ? 4 : w * 4, k = 1 / (2 * r + 1);
    for (var l = 0; l < linee; l++) {
      var base = righe ? l * w * 4 : l * 4;
      for (var ch = 0; ch < 4; ch++) {
        var somma = 0, j;
        for (j = 0; j <= r && j < lungo; j++) somma += da[base + j * passo + ch];
        for (j = 0; j < lungo; j++) {
          a[base + j * passo + ch] = somma * k;
          if (j + r + 1 < lungo) somma += da[base + (j + r + 1) * passo + ch];
          if (j - r >= 0) somma -= da[base + (j - r) * passo + ch];
        }
      }
    }
  }

  // La sfocatura gaussiana di un box-shadow, fatta qui una volta per anello: Safari il `filter` della tela non ce l'ha, e
  // l'ombra della tela, pezzo per pezzo, si sommava. Sui colori moltiplicati per l'opacita': se no il trasparente, che e' nero
  // a opacita' zero, scurisce il bordo della luce.
  function sfoca(dati, w, h, sigma) {
    var n = w * h * 4, px = new Float32Array(n), tmp = new Float32Array(n), i;
    for (i = 0; i < n; i += 4) {
      var o = dati[i + 3] / 255;
      px[i] = dati[i] * o; px[i + 1] = dati[i + 1] * o; px[i + 2] = dati[i + 2] * o; px[i + 3] = dati[i + 3];
    }
    medie(sigma).forEach(function (r) {
      media(px, tmp, w, h, r, true);
      media(tmp, px, w, h, r, false);
    });
    for (i = 0; i < n; i += 4) {
      var al = px[i + 3];
      dati[i + 3] = al;
      if (al > 0) {
        var f = 255 / al;
        dati[i] = px[i] * f; dati[i + 1] = px[i + 1] * f; dati[i + 2] = px[i + 2] * f;
      }
    }
  }

  // Il contenitore che taglia la tela: il primo, salendo, che non lascia uscire niente (la tessera della condizione ha
  // overflow: hidden per la sua foto). Senza, l'alone non ha un bordo da rispettare. Solo hidden o clip: un contenitore che
  // scorre (auto, scroll) ha per rettangolo la parte che si vede, e con l'anello fuori dalla vista l'alone sparirebbe tutto.
  function riquadro(anello) {
    var taglia = function (v) { return v === 'hidden' || v === 'clip'; };
    for (var el = anello.parentElement; el && el !== document.body; el = el.parentElement) {
      var stile = getComputedStyle(el);
      if (taglia(stile.overflowX) || taglia(stile.overflowY)) return el;
    }
    return null;
  }

  // L'alone si spegne prima del bordo del riquadro, invece di finirci contro di netto: una rampa larga `f` su ogni lato,
  // in orizzontale e poi in verticale, che moltiplica quello che c'e' gia' (destination-in). Coordinate in punti della tela.
  function sfuma(m, x0, y0, x1, y1, f) {
    m.save();
    m.globalCompositeOperation = 'destination-in';
    [[x0, x1, true], [y0, y1, false]].forEach(function (lato) {
      var da = lato[0], a = lato[1], passo = Math.min(0.5, f / Math.max(1, a - da));
      var g = lato[2] ? m.createLinearGradient(da, 0, a, 0) : m.createLinearGradient(0, da, 0, a);
      g.addColorStop(0, 'rgba(0,0,0,0)');
      g.addColorStop(passo, '#000');
      g.addColorStop(1 - passo, '#000');
      g.addColorStop(1, 'rgba(0,0,0,0)');
      m.fillStyle = g;
      m.fillRect(-1e4, -1e4, 2e4, 2e4);
    });
    m.restore();
  }

  function accendi(anello, subito) {
    if (anello.querySelector('.gauge-lit') || anello.classList.contains('gauge-empty')) return;
    var segno = anello.querySelector('.gauge-arc');
    var lato = anello.offsetWidth, alto = anello.offsetHeight || lato;
    var aperto = document.documentElement.getAttribute('data-style') === 'bento';
    if (!segno || !lato) return;
    var valore = 1 - (parseFloat(segno.getAttribute('stroke-dashoffset')) || 0) / GIRO;
    if (!(valore > 0.01)) return;
    valore = Math.min(1, valore);

    var radice = getComputedStyle(document.documentElement);
    var da = rgb(radice.getPropertyValue('--accent').trim());
    var a = rgb(radice.getPropertyValue('--accent-2').trim());
    var dpr = Math.min(window.devicePixelRatio || 1, 3);
    var misura = lato * (1 + 2 * FUORI), misuraY = alto * (1 + 2 * FUORI), k = lato / 140;

    var tela = document.createElement('canvas');
    tela.className = 'gauge-lit';
    tela.setAttribute('aria-hidden', 'true');
    tela.width = Math.round(misura * dpr);
    tela.height = Math.round(misuraY * dpr);
    var c = tela.getContext('2d');
    c.scale(dpr, dpr);
    var centro = misura / 2, r = lato * RAGGIO;
    // Open, the ring touches the top of its box and the gap hangs below the centre.
    var centroY = aperto ? alto * FUORI + r : misuraY / 2;

    // L'alone e' quello dei pallini della settimana, con i loro numeri (Luca, 13/11: «Dai stesso alone dei pallini, identico
    // come estensione e densità»): ALONE qui sopra. Prima era il filo piu' largo con l'ombra della tela pezzo per pezzo, e dove
    // le ombre di due pezzi si coprivano la luce si sommava: un alone piu' denso e piu' largo di quello dei pallini, per quanto
    // lo si abbassasse. Ora il filo si disegna una volta, nel suo colore e allargato come il box-shadow, e si sfoca tutto
    // insieme (sfoca()): niente `filter`, che Safari sulla tela non ha (13/11, «Anello non ha proprio nessun alone»), e niente
    // ombra, che si sommava (il filo della sorgente e' quello che si vede, con la sua opacita'). Le due luci si dipingono
    // come quelle del foglio, la piu' larga sotto, e sulla loro tela si spengono prima del bordo del riquadro (Luca: «non
    // deve risultare tagliato dal bordo della scheda»), anche quando la tela batte (BATTITO).
    var alone = document.createElement('canvas');
    alone.width = tela.width;
    alone.height = tela.height;
    var m = alone.getContext('2d');
    m.scale(dpr, dpr);
    var punti = Math.ceil(misura), puntiY = Math.ceil(misuraY);
    ALONE.forEach(function (luce) {
      var sorgente = document.createElement('canvas');
      sorgente.width = punti;
      sorgente.height = puntiY;
      // Si legge una volta, punto per punto: willReadFrequently la tiene in memoria, senza scaricarla dalla grafica.
      var l = sorgente.getContext('2d', { willReadFrequently: true });
      arco(l, centro, centroY, r, valore, da, a, FILO * k, null, 2 * luce[1], aperto);
      var dati = l.getImageData(0, 0, punti, puntiY);
      sfoca(dati.data, punti, puntiY, luce[0] / 2);
      l.putImageData(dati, 0, 0);
      m.globalAlpha = luce[2];
      m.drawImage(sorgente, 0, 0, punti, puntiY);
    });
    m.globalAlpha = 1;
    m.setTransform(1, 0, 0, 1, 0, 0);
    var bordo = riquadro(anello);
    if (bordo) {
      var g = anello.getBoundingClientRect(), b = bordo.getBoundingClientRect(), su = g.width ? lato / g.width : 1;
      var mezzo = tela.width / 2, mezzoY = tela.height / 2;
      var x = function (v) { return mezzo + (((v - g.left) * su + lato * FUORI) * dpr - mezzo) / BATTITO; };
      var y = function (v) { return mezzoY + (((v - g.top) * su + alto * FUORI) * dpr - mezzoY) / BATTITO; };
      sfuma(m, x(b.left), y(b.top), x(b.right), y(b.bottom), 10 * dpr);
    }
    c.save();
    c.setTransform(1, 0, 0, 1, 0, 0);
    c.drawImage(alone, 0, 0);
    c.restore();
    // Open, the faint track is the canvas's too: the SVG circle under it is a closed ring.
    if (aperto) {
      c.beginPath();
      c.arc(centro, centroY, r, START, START + SWEEP);
      c.lineCap = 'round';
      c.lineWidth = FILO * k;
      c.strokeStyle = 'rgba(255,255,255,0.08)';
      c.stroke();
    }
    // Il filo, e dentro il filo bianco dove la luce e' piena (da 2,4 e 0,9 a 4 e 1,4 il 13/11, poi il filo a FILO).
    arco(c, centro, centroY, r, valore, da, a, FILO * k, null, 0, aperto);
    arco(c, centro, centroY, r, valore, da, a, 1.4 * k, [255, 255, 255], 0, aperto);

    anello.insertBefore(tela, anello.firstChild);
    // Ridisegnata dal selettore, la tela si accende subito, senza rifare il disegno dell'arco (app.css, is-relit).
    anello.classList.toggle('is-relit', !!subito);
    anello.classList.add('is-lit');
  }

  function inizia(radice, subito) {
    var stile = document.documentElement.getAttribute('data-style');
    if (stile !== 'galassia' && stile !== 'bento') return;
    Array.prototype.forEach.call((radice || document).querySelectorAll('.gauge-hero'), function (anello) {
      try {
        accendi(anello, subito === true);
      } catch (e) {
        // Resta l'arco di sempre: la luce e' un di piu'.
        if (window.console) window.console.error(e);
      }
    });
  }

  inizia(document);
  window.myonoPagina.quando(inizia);
  document.addEventListener('htmx:afterSwap', function (evento) { inizia(evento.target); });

  // Il selettore della testata cambia tavolozza e stile senza ricaricare (sopra, «The colour selector»): la tela ha i colori
  // e lo stile di quando e' stata disegnata, quindi si butta e si ridisegna nello stile di adesso.
  window.myonoAnello = {
    riaccendi: function () {
      Array.prototype.forEach.call(document.querySelectorAll('.gauge-hero'), function (anello) {
        var tela = anello.querySelector('.gauge-lit');
        if (tela) tela.remove();
        anello.classList.remove('is-lit');
      });
      inizia(document, true);
    },
  };
})();

/* ---------------------------------------------------------------------------
 * I rifiuti che si vedono (15/11, DA-FARE §96, mock approvato da Luca).
 *
 * Una richiesta htmx che prende un 429 (troppe richieste) o un 503 (server occupato) non scambia niente: il salvataggio
 * di una serie si perdeva in silenzio, il riquadro del coach restava su «Myono sta guardando…» per sempre, e un modulo
 * mandato non diceva perché non era successo niente. Tre casi, nell'ordine in cui si cercano:
 *
 *  - IL TRACKER, e ogni modulo che si salva da solo (form[data-autosave]): il valore resta nella casella, segnata, e
 *    sotto le serie la frase con i secondi; la richiesta riparte da sola dopo l'attesa che il server dice (Retry-After),
 *    al più TENTATIVI volte (Luca, 15/11: «Tre, poi Riprova»), e poi la frase resta con «Riprova».
 *  - IL RIQUADRO DEL COACH (.box-comment, la richiesta che parte da sola all'apertura): «Myono è occupato» e «Riprova».
 *  - UN MODULO MANDATO: il testo resta, il salva torna a riposo, e la frase va nel posto dei rifiuti del modulo
 *    (data-photo-lost-here, o un posto «-error» che non è la frase di un campo), o subito dopo il modulo. La chat e il
 *    «Come stai oggi?» no: hanno il loro modo.
 *
 * LA RIPARTENZA RILEGGE IL MODULO DALLA PAGINA (revisione del 15/11): porta da sé solo il bottone premuto (la spunta e il
 * suo id), il resto lo prende htmx dai campi di adesso. Con la fotografia del momento del rifiuto, un campo corretto e
 * salvato nel frattempo tornava al valore di prima nel database, con il valore nuovo a schermo. Una ripartenza per modulo:
 * un rifiuto nuovo prende il posto di quello in attesa (porta anche lui tutto il modulo), tranne quando quello in attesa ha
 * un bottone premuto e il nuovo no; un salvataggio riuscito di un campo la toglie, perché ha già portato tutto.
 *
 * Vale per i rifiuti che il server dà PRIMA di scrivere (il cancello dei caricamenti, il calcolo della password, il conto
 * delle richieste): rimandare una spunta che fosse già stata scritta la toglierebbe. Chi aggiunge un 429 o un 503 dopo una
 * scrittura deve saperlo.
 *
 * Le frasi le scrive il server nella testata (meta myono-busy-*), nella lingua della pagina. Un rifiuto che il server
 * disegna da sé (422, o un 200 con la frase) non passa di qui.
 * ------------------------------------------------------------------------ */
(function () {
  "use strict";

  var OCCUPATO = [429, 503];
  /** Quante volte un salvataggio del tracker riparte da solo, prima di «Riprova». */
  var TENTATIVI = 3;
  /**
   * I secondi dell'attesa quando il server non li dice, il minimo e il massimo che si accettano. Il minimo è due perché
   * la frase dice «fra %S% secondi», e «fra 1 secondi» non è italiano: un secondo in più non cambia niente.
   */
  var ATTESA_DI_SEMPRE = 5;
  var ATTESA_MIN = 2;
  var ATTESA_MAX = 30;

  /** Per modulo: quanti rifiuti di fila, e la ripartenza in attesa ({timer, elt, config, conBottone}). */
  var tentativi = new WeakMap();
  var inAttesa = new WeakMap();

  function frase(nome) {
    var meta = document.querySelector('meta[name="myono-busy-' + nome + '"]');
    return meta ? meta.getAttribute('content') : '';
  }

  function occupato(xhr) {
    return !!xhr && OCCUPATO.indexOf(xhr.status) >= 0;
  }

  function attesa(xhr) {
    var detta = Number(xhr && xhr.getResponseHeader ? xhr.getResponseHeader('Retry-After') : NaN);
    if (!(detta > 0)) return ATTESA_DI_SEMPRE;
    return Math.max(ATTESA_MIN, Math.min(Math.ceil(detta), ATTESA_MAX));
  }

  /**
   * Il bottone premuto della richiesta rifiutata, e nient'altro: le chiavi che non sono un campo da compilare del modulo
   * (la spunta e il suo id, «+ Aggiungi»). I campi li rilegge htmx dalla pagina di adesso.
   */
  function bottonePremuto(config, form) {
    var dati = config && config.formData;
    var fuori = {};
    if (!dati || typeof dati.forEach !== 'function') return fuori;
    dati.forEach(function (valore, nome) {
      if (typeof valore !== 'string') return;
      var campo = form && form.elements ? form.elements.namedItem(nome) : null;
      var eUnBottone = campo && campo.tagName === 'BUTTON';
      if (campo && !eUnBottone) return;
      fuori[nome] = valore;
    });
    return fuori;
  }

  /** La stessa richiesta, dallo stesso elemento: htmx ne rilegge bersaglio, scambio e campi. False se non è partita. */
  function rimanda(elt, config, form) {
    if (!window.htmx || !elt || !elt.isConnected || !config || !config.path) return false;
    var promessa = window.htmx.ajax(String(config.verb || 'post').toUpperCase(), config.path,
        { source: elt, values: bottonePremuto(config, form) });
    if (promessa && typeof promessa.catch === 'function') promessa.catch(function () {});
    return true;
  }

  function bottoneRiprova(quando) {
    var bottone = document.createElement('button');
    bottone.type = 'button';
    bottone.className = 'btn btn-secondary btn-small';
    bottone.textContent = frase('retry');
    bottone.addEventListener('click', quando);
    return bottone;
  }

  function scrivi(dove, testo, riprova) {
    var avviso = document.createElement('p');
    avviso.className = 'alert alert-error';
    avviso.setAttribute('role', 'alert');
    avviso.textContent = testo;
    dove.replaceChildren(avviso);
    if (riprova) dove.appendChild(bottoneRiprova(riprova));
    return avviso;
  }

  function nuovoPosto() {
    var posto = document.createElement('div');
    posto.setAttribute('data-busy-live', '');
    return posto;
  }

  /* ---------- il tracker e i moduli che si salvano da soli ---------- */

  function postoNelModulo(form) {
    var trovato = form.querySelector('[data-busy-live]');
    if (trovato) return trovato;
    trovato = nuovoPosto();
    var griglia = form.querySelector('.session-grid');
    if (griglia && griglia.parentNode) {
      griglia.parentNode.insertBefore(trovato, griglia.nextSibling);
    } else {
      form.appendChild(trovato);
    }
    return trovato;
  }

  /** Toglie la frase e i segni, e dimentica i rifiuti e la ripartenza in attesa. */
  function pulisci(form) {
    tentativi.delete(form);
    var attesaDiPrima = inAttesa.get(form);
    if (attesaDiPrima) clearTimeout(attesaDiPrima.timer);
    inAttesa.delete(form);
    var scritta = form.querySelector('[data-busy-live]');
    if (scritta) scritta.remove();
    form.querySelectorAll('[data-busy-field]').forEach(function (campo) {
      campo.removeAttribute('aria-invalid');
      campo.removeAttribute('data-busy-field');
    });
  }

  /** La frase finale, con «Riprova»: la ripartenza da sola non c'è più. */
  function arresa(form, elt, config) {
    var attesaDiPrima = inAttesa.get(form);
    if (attesaDiPrima) clearTimeout(attesaDiPrima.timer);
    inAttesa.delete(form);
    scrivi(postoNelModulo(form), frase('save-stop'), function () {
      tentativi.set(form, 0);
      if (!rimanda(elt, config, form)) pulisci(form);
    });
  }

  function nelTracker(detail) {
    var elt = detail.elt;
    var form = elt.closest ? elt.closest('form[data-autosave]') : null;
    if (!form) return false;
    var config = detail.requestConfig;
    var conBottone = Object.keys(bottonePremuto(config, form)).length > 0;
    var fatti = (tentativi.get(form) || 0) + 1;
    tentativi.set(form, fatti);
    if (elt.matches && elt.matches('[data-autosave-field]')) {
      elt.setAttribute('aria-invalid', 'true');
      elt.setAttribute('data-busy-field', '');
    }
    if (fatti > TENTATIVI) {
      arresa(form, elt, config);
      return true;
    }
    var secondi = attesa(detail.xhr);
    scrivi(postoNelModulo(form), frase('save').replace('%S%', String(secondi)), null);
    var diPrima = inAttesa.get(form);
    // Una ripartenza per modulo, e porta tutto il modulo: quella nuova prende il posto della vecchia, tranne una
    // vecchia con un bottone premuto (la spunta) davanti a una nuova senza, che il bottone lo perderebbe.
    if (diPrima && diPrima.conBottone && !conBottone) return true;
    if (diPrima) clearTimeout(diPrima.timer);
    var questa = { elt: elt, config: config, conBottone: conBottone };
    questa.timer = setTimeout(function () {
      if (inAttesa.get(form) !== questa) return;
      inAttesa.delete(form);
      if (!rimanda(elt, config, form)) arresa(form, elt, config);
    }, secondi * 1000);
    inAttesa.set(form, questa);
    return true;
  }

  /* ---------- il riquadro del coach ---------- */

  function nelRiquadro(detail) {
    var box = detail.elt;
    if (!box.matches || !box.matches('.box-comment')) return false;
    var config = detail.requestConfig;
    box.classList.remove('is-empty');
    // L'attesa scritta si toglie e si tiene da parte: «Riprova» la rimette finché la risposta non arriva.
    var attesaScritta = box.querySelector('.box-comment-wait');
    if (attesaScritta) attesaScritta.remove();
    var dove = box.querySelector('[data-busy-live]');
    if (!dove) {
      dove = nuovoPosto();
      box.insertBefore(dove, box.firstElementChild);
    }
    scrivi(dove, frase('coach'), function () {
      if (attesaScritta) dove.replaceWith(attesaScritta); else dove.remove();
      rimanda(box, config, null);
    });
    return true;
  }

  /* ---------- un modulo mandato ---------- */

  function aRiposo(form) {
    var salvi = Array.prototype.slice.call(form.querySelectorAll('[data-sheet-save].is-saving'));
    if (form.id) {
      salvi = salvi.concat(Array.prototype.slice.call(
          document.querySelectorAll('[data-sheet-save][form="' + form.id + '"].is-saving')));
    }
    salvi.forEach(function (salva) {
      salva.classList.remove('is-saving');
      salva.removeAttribute('aria-busy');
      var parola = salva.querySelector('[data-sheet-save-label]');
      var diPrima = salva.dataset.restingLabel || salva.dataset.idleLabel;
      if (parola && diPrima) parola.textContent = diPrima;
    });
  }

  /** La frase di un modulo mandato, legata al modulo: nel suo posto dei rifiuti, o subito dopo di lui. */
  var fraseDelModulo = new WeakMap();

  function nelModulo(detail) {
    var elt = detail.elt;
    var config = detail.requestConfig || {};
    if (String(config.verb || 'post').toLowerCase() === 'get') return false;
    var form = elt instanceof HTMLFormElement ? elt : (elt.closest ? elt.closest('form') : null);
    if (!form || form.matches('.chat-form, .chat-pending-send, [data-checkin-say]')) return false;
    aRiposo(form);
    var dove = fraseDelModulo.get(form);
    if (!dove || !dove.isConnected) {
      var suo = form.querySelector('[data-photo-lost-here]')
          || form.querySelector('[id$="-error"]:not(.field-error-live)');
      dove = nuovoPosto();
      if (suo) {
        suo.replaceChildren(dove);
      } else {
        form.after(dove);
      }
      fraseDelModulo.set(form, dove);
    }
    var avviso = scrivi(dove, frase('form'), null);
    var misura = avviso.getBoundingClientRect();
    if (misura.top < 0 || misura.bottom > window.innerHeight) {
      avviso.scrollIntoView({ block: 'center', behavior: 'instant' });
    }
    return true;
  }

  document.body.addEventListener('htmx:responseError', function (event) {
    var detail = event.detail || {};
    if (!detail.elt || !occupato(detail.xhr)) return;
    if (nelTracker(detail)) return;
    if (nelRiquadro(detail)) return;
    nelModulo(detail);
  });

  /*
   * Come finisce una richiesta del modulo dopo un rifiuto. Riuscita: la frase e i segni se ne vanno, e la ripartenza in
   * attesa anche, perché questa richiesta ha già portato tutto il modulo - tranne una ripartenza con un bottone premuto,
   * che resta. Rifiutata in un altro modo (un 422, la rete): la frase che promette un nuovo tentativo non vale più, e lascia
   * il posto alla frase finale con «Riprova».
   */
  document.body.addEventListener('htmx:afterRequest', function (event) {
    var detail = event.detail || {};
    if (!detail.elt || !detail.elt.closest) return;
    var form = detail.elt.closest('form[data-autosave]');
    if (form) {
      if (detail.successful) {
        // Una spunta ancora da rimandare resta, con la sua frase: la serie non è segnata, e lo schermo lo deve dire.
        var inVolo = inAttesa.get(form);
        if (inVolo && inVolo.conBottone) return;
        pulisci(form);
      } else if (!occupato(detail.xhr) && form.querySelector('[data-busy-live]')) {
        // Un 422 ha la sua frase (il gestore del 422, sopra): la nostra se ne va. Senza risposta (la rete): la frase
        // finale con «Riprova», perché la ripartenza è persa e niente è stato salvato.
        if (detail.xhr && detail.xhr.status === 0) {
          arresa(form, detail.elt, detail.requestConfig);
        } else {
          pulisci(form);
        }
      }
      return;
    }
    var mandato = detail.elt instanceof HTMLFormElement ? detail.elt : detail.elt.closest('form');
    var suaFrase = mandato ? fraseDelModulo.get(mandato) : null;
    if (suaFrase && detail.successful) {
      suaFrase.remove();
      fraseDelModulo.delete(mandato);
    }
  });

  // Una ripartenza fermata dalla validazione (un altro campo è sbagliato nel frattempo): la frase dei secondi non vale più.
  document.body.addEventListener('htmx:validation:halted', function (event) {
    var form = event.target && event.target.closest ? event.target.closest('form[data-autosave]') : null;
    if (form && form.querySelector('[data-busy-live]')) pulisci(form);
  });
})();


/* ---------------------------------------------------------------------------
 * Il consiglio della carta «Oggi» si ricontrolla al ritorno nell'app (19/11, il controllo delle tempistiche: B).
 *
 * La home chiede di riscrivere il consiglio una volta, quando si carica; se la richiesta cade o l'app resta in secondo piano per
 * ore - su iPhone la pagina si riprende com'era - il consiglio vecchio resta come se fosse di oggi (Davide, 19/11: fermo alle
 * 23 di ieri). Tornata visibile dopo almeno un minuto, la pagina rifa' la richiesta di sempre: se non c'e' niente da riscrivere
 * il server restituisce quello che c'e' e non spende niente; se c'e', si scrive nei tetti e nell'attesa di sempre.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var RITORNO_MS = 60000;
  var nascostaDa = 0;

  document.addEventListener('visibilitychange', function () {
    if (document.visibilityState === 'hidden') {
      nascostaDa = Date.now();
      return;
    }
    if (!nascostaDa || Date.now() - nascostaDa < RITORNO_MS) return;
    nascostaDa = 0;
    var riquadro = document.getElementById('comment-load');
    if (!riquadro || riquadro.classList.contains('htmx-request') || !window.htmx) return;
    window.htmx.ajax('POST', '/dashboard/comment/load?auto=true', { target: '#comment-load', swap: 'outerHTML' });
  });
})();


/* ---------------------------------------------------------------------------
 * Lo storico a cinque bottoni (02/12, DA-FARE §117; fragments/nutrition-card :: history).
 *
 * Luca: «Di default aperto su all con tutti i grafici assieme, cliccando i singoli bottoni si evidenzia solo quello relativo e
 * gli altri diventano grigi e tratteggiati». Il server disegna le quattro curve e scrive tutte le medie; qui si sceglie, senza
 * una richiesta: data-picked sulla sezione (il dito lo legge), is-picked sulla curva scelta e is-dim sulle altre, e le frasi
 * [data-for] che dicono quel numero si scoprono. La curva scelta passa sopra alle altre, prima della riga e del punto del dito.
 * La scelta resta quando le linguette S · M · Tutto scambiano il foglio. Nomi in inglese (src/main/resources/static/CLAUDE.md).
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var lastPick = 'all';

  function pick(section, which) {
    if (!section.querySelector('[data-macro-pick="' + which + '"]')) which = 'all';
    lastPick = which;
    if (which === 'all') section.removeAttribute('data-picked');
    else section.setAttribute('data-picked', which);
    section.classList.toggle('is-macro-picked', which !== 'all' && which !== 'kcal');
    section.querySelectorAll('[data-macro-pick]').forEach(function (button) {
      button.setAttribute('aria-pressed', String(button.getAttribute('data-macro-pick') === which));
    });
    section.querySelectorAll('.macro-series').forEach(function (series) {
      var mine = series.getAttribute('data-series') === which;
      series.classList.toggle('is-picked', mine);
      series.classList.toggle('is-dim', which !== 'all' && !mine);
      if (mine) {
        var guide = series.parentNode.querySelector('.chart-guide');
        series.parentNode.insertBefore(series, guide);
      }
    });
    section.querySelectorAll('[data-for]').forEach(function (said) {
      said.hidden = (' ' + said.getAttribute('data-for') + ' ').indexOf(' ' + which + ' ') < 0;
    });
    // Il fumetto aperto diceva la serie di prima.
    var box = section.querySelector('[data-chart-touch].is-touched');
    if (box) {
      box._chartAt = null;
      box.classList.remove('is-touched');
      box.querySelectorAll('.chart-bubble, .chart-guide, .chart-hit').forEach(function (el) { el.setAttribute('hidden', ''); });
    }
  }

  document.addEventListener('click', function (event) {
    var button = event.target.closest ? event.target.closest('[data-macro-pick]') : null;
    var section = button ? button.closest('[data-macro-history]') : null;
    if (section) pick(section, button.getAttribute('data-macro-pick'));
  });

  document.addEventListener('htmx:afterSwap', function (event) {
    if (lastPick === 'all' || !event.target || !event.target.querySelector) return;
    var section = event.target.querySelector('[data-macro-history]');
    if (section) pick(section, lastPick);
  });
})();


/* ---------------------------------------------------------------------------
 * Il dito sui grafici (22/11, la regola dei grafici in src/main/resources/CLAUDE.md, DECISIONI 2026-11-22 (7)).
 *
 * Davide: «toccando un punto del grafico appare sopra la data precisa e il valore corrispondente, spostando il dito mentre
 * tengo premuto aggiorna automaticamente il valore mostrato. Per qualsiasi grafico in app». Un grafico porta
 * [data-chart-touch] attorno al suo SVG, e dentro: il fumetto (.chart-bubble), la riga e il punto acceso nell'SVG
 * (.chart-guide, .chart-hit, .chart-hit-2 per una seconda serie), e l'elenco nascosto dei punti (.chart-points > li con
 * data-x, data-y, data-y2 nelle coordinate del viewBox, e le parole del fumetto scritte dal server nella lingua della pagina:
 * [data-when], [data-value], [data-value-2], [data-sub]). Lo script non scrive una parola sua.
 *
 * Il fumetto resta dopo aver alzato il dito (Davide: «quando alzi il dito il riquadro resta») e se ne va toccando fuori dai
 * grafici o un altro grafico: un valore a schermo alla volta. In verticale il dito fa scorrere la pagina (touch-action:
 * pan-y nel foglio): il browser manda pointercancel, e se il dito non si era mosso di lato il fumetto se ne va - era uno
 * scorrimento, non una domanda. Ascolti sul documento: un grafico arrivato con uno scambio o con la pagina nuova è coperto.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  var DI_LATO_PX = 10;
  var tenuto = null;

  function puntoVicino(box, svg, clientX) {
    var rect = svg.getBoundingClientRect();
    var vb = svg.viewBox && svg.viewBox.baseVal;
    if (!vb || !rect.width) return null;
    var x = (clientX - rect.left) * vb.width / rect.width + vb.x;
    var migliore = null;
    var distanza = Infinity;
    box.querySelectorAll('.chart-points > li').forEach(function (li) {
      var d = Math.abs(parseFloat(li.getAttribute('data-x')) - x);
      if (d < distanza) { distanza = d; migliore = li; }
    });
    return migliore;
  }

  function scrivi(box, selettore, li, campo) {
    var dove = box.querySelector(selettore);
    if (!dove) return;
    var da = li.querySelector(campo);
    dove.textContent = da ? da.textContent.trim() : '';
  }

  function accendi(svg, selettore, x, y) {
    var punto = svg.querySelector(selettore);
    if (!punto) return;
    if (y === null || y === '' || isNaN(parseFloat(y))) { punto.setAttribute('hidden', ''); return; }
    punto.setAttribute('cx', x);
    punto.setAttribute('cy', y);
    punto.removeAttribute('hidden');
  }

  function mostra(box, svg, li) {
    if (!li || box._chartAt === li) return;
    box._chartAt = li;
    var x = li.getAttribute('data-x');
    var riga = svg.querySelector('.chart-guide');
    if (riga) { riga.setAttribute('x1', x); riga.setAttribute('x2', x); riga.removeAttribute('hidden'); }
    // Una serie scelta da un bottone (lo storico dell'alimentazione, 02/12): il punto e il valore sono i suoi, se il punto li ha.
    var picked = box.closest('[data-picked]');
    var series = picked ? picked.getAttribute('data-picked') : '';
    var yOf = series && li.hasAttribute('data-y-' + series) ? 'data-y-' + series : 'data-y';
    var valueOf = series && li.querySelector('[data-value-' + series + ']') ? '[data-value-' + series + ']' : '[data-value]';
    accendi(svg, '.chart-hit:not(.chart-hit-2)', x, li.getAttribute(yOf));
    accendi(svg, '.chart-hit-2', x, li.getAttribute('data-y2'));
    var fumetto = box.querySelector('.chart-bubble');
    if (!fumetto) return;
    scrivi(box, '.chart-bubble-when', li, '[data-when]');
    scrivi(box, '.chart-bubble-value', li, valueOf);
    scrivi(box, '.chart-bubble-value-2', li, '[data-value-2]');
    scrivi(box, '.chart-bubble-sub', li, '[data-sub]');
    fumetto.removeAttribute('hidden');
    box.classList.add('is-touched');
    // Sopra al punto, e dentro al riquadro del grafico anche vicino ai bordi.
    var rect = svg.getBoundingClientRect();
    var vb = svg.viewBox.baseVal;
    var sinistra = rect.left - box.getBoundingClientRect().left + (parseFloat(x) - vb.x) * rect.width / vb.width;
    var meta = fumetto.offsetWidth / 2;
    fumetto.style.left = Math.max(meta, Math.min(box.clientWidth - meta, sinistra)) + 'px';
  }

  function nascondi(box) {
    box._chartAt = null;
    box.classList.remove('is-touched');
    box.querySelectorAll('.chart-bubble, .chart-guide, .chart-hit').forEach(function (el) {
      el.setAttribute('hidden', '');
    });
  }

  document.addEventListener('pointerdown', function (event) {
    var svg = event.target.closest ? event.target.closest('[data-chart-touch] svg') : null;
    var box = svg ? svg.closest('[data-chart-touch]') : null;
    document.querySelectorAll('[data-chart-touch].is-touched').forEach(function (altro) {
      if (altro !== box) nascondi(altro);
    });
    if (!box) return;
    // Niente fuoco al tocco: il bordo del fuoco è per la tastiera, e al dito resta un riquadro attorno al grafico.
    event.preventDefault();
    tenuto = { box: box, svg: svg, id: event.pointerId, x0: event.clientX, diLato: false };
    mostra(box, svg, puntoVicino(box, svg, event.clientX));
  });

  document.addEventListener('pointermove', function (event) {
    if (!tenuto || event.pointerId !== tenuto.id) return;
    if (Math.abs(event.clientX - tenuto.x0) > DI_LATO_PX) tenuto.diLato = true;
    mostra(tenuto.box, tenuto.svg, puntoVicino(tenuto.box, tenuto.svg, event.clientX));
  });

  document.addEventListener('pointerup', function (event) {
    if (tenuto && event.pointerId === tenuto.id) tenuto = null;
  });

  document.addEventListener('pointercancel', function (event) {
    if (!tenuto || event.pointerId !== tenuto.id) return;
    if (!tenuto.diLato) nascondi(tenuto.box);
    tenuto = null;
  });

  // Con la tastiera: il grafico prende il fuoco (tabindex nel markup), le frecce scorrono i punti, Esc toglie il fumetto.
  // Era il modo di leggere un check-up punto per punto senza il dito, e resta per ogni grafico.
  document.addEventListener('keydown', function (event) {
    var svg = event.target.closest ? event.target.closest('[data-chart-touch] svg') : null;
    if (!svg) return;
    var box = svg.closest('[data-chart-touch]');
    var punti = Array.prototype.slice.call(box.querySelectorAll('.chart-points > li'));
    if (!punti.length) return;
    if (event.key === 'Escape') { nascondi(box); return; }
    if (event.key !== 'ArrowLeft' && event.key !== 'ArrowRight') return;
    event.preventDefault();
    var at = punti.indexOf(box._chartAt);
    var dopo = at < 0 ? punti.length - 1 : Math.max(0, Math.min(punti.length - 1, at + (event.key === 'ArrowRight' ? 1 : -1)));
    mostra(box, svg, punti[dopo]);
  });
})();

/*
 * Le notifiche dei messaggi del coach, nell'app (27/11; DECISIONI 2026-11-27 (9)).
 *
 * Alla prima apertura dopo l'accesso, con l'interruttore acceso (lo chiede al server, /api/notifiche), il telefono chiede il
 * suo permesso - iOS e Android 13+ lo mostrano una volta sola - e il codice che Apple o Google danno all'app va al server
 * con la sessione. Poi una volta al giorno, per tenerlo vivo e per raccogliere un codice cambiato. Negato, non si chiede
 * più: si riaccende dalle impostazioni del telefono. Il codice resta nel telefono (localStorage) solo per toglierlo
 * all'uscita: il modulo di «Esci» lo porta (pushToken), e il server toglie quel telefono a chi esce.
 *
 * E la chat sullo schermo: le notifiche di Myono si tolgono dal centro notifiche, e su Android il servizio che le riceve sa
 * che deve tacere (chatShown). Su iPhone lo sa il plugin da solo, dall'indirizzo della pagina.
 *
 * Fuori dall'app, o in un'app di prima senza i comandi, non fa niente.
 */
(function () {
  'use strict';
  var DONE_KEY = 'myono-push-day';
  var TOKEN_KEY = 'myono-push-token';
  var TRIES_KEY = 'myono-push-tries';
  var TRIES_A_DAY = 2;
  var REPLY_MS = 30000;
  // The native rejection codes; anything else reaches the server as OTHER (PushDeviceController.REFUSALS).
  var PHONE_CODES = ['DENIED', 'UNAVAILABLE', 'FAILED', 'BUSY', 'ORIGIN', 'TIMEOUT'];
  var registering = false;

  function plugin() {
    var capacitor = window.Capacitor;
    var native = capacitor && typeof capacitor.isNativePlatform === 'function' && capacitor.isNativePlatform()
      && capacitor.Plugins && capacitor.Plugins.MyonoHealth;
    return native && typeof native.enableNotifications === 'function' ? native : null;
  }

  function read(key) {
    try { return window.localStorage.getItem(key); } catch (blocked) { return null; }
  }

  function write(key, value) {
    try {
      if (value === null) window.localStorage.removeItem(key); else window.localStorage.setItem(key, value);
    } catch (blocked) { /* senza memoria si rifà domani */ }
  }

  function csrfHeaders() {
    var token = document.querySelector('meta[name="_csrf"]');
    var header = document.querySelector('meta[name="_csrf_header"]');
    var headers = { Accept: 'application/json', 'Content-Type': 'application/json' };
    if (token && token.content && header && header.content) headers[header.content] = token.content;
    return headers;
  }

  function today() {
    return new Date().toISOString().slice(0, 10);
  }

  /**
   * Permission, code, registration: once a day, or at once with force (the switch just turned on).
   *
   * The day is marked only when it is really over: the phone registered, the switch off, or the second refusal of the
   * day. Marked earlier, the sign-in page used it up (28/11); the sign-in page clears it instead, so whoever signs in
   * takes the phone at once. A refusal with a code is a try and its reason goes to the server (08/12); a network error
   * is not, and the next full page load tries again. A phone silent for 30 seconds is only reported as TIMEOUT: the
   * permission dialog may stay open longer, and the answer that comes later is the one that counts. One round at a
   * time, or the consent page's two calls would spend both tries on one refusal.
   */
  function registerThePhone(force) {
    var native = plugin();
    if (!native || !document.querySelector('meta[name="_csrf"]')) return;
    if (!document.body || !document.body.hasAttribute('data-zone')) {
      write(DONE_KEY, null);
      write(TRIES_KEY, null);
      return;
    }
    // The setup and the plan's questions: the phone's dialog waits for the page after them (28/12).
    if (!force && document.querySelector('[data-quiet]')) return;
    if (registering || (!force && read(DONE_KEY) === today())) return;
    registering = true;
    var settled = false;
    var timer = null;
    var finish = function (refusal) {
      if (settled) return null;
      settled = true;
      registering = false;
      if (timer) window.clearTimeout(timer);
      if (refusal) refusedOnThePhone(refusal);
      return null;
    };
    var done = function () {
      write(DONE_KEY, today());
      write(TRIES_KEY, null);
      return finish(null);
    };
    fetch('/api/notifiche', { headers: { Accept: 'application/json' }, credentials: 'same-origin', redirect: 'manual' })
      .then(function (response) { return response.ok ? response.json() : null; })
      .then(function (state) {
        if (!state) return null;
        if (state.on !== true) return done();
        timer = window.setTimeout(function () { if (!settled) tellTheServer('TIMEOUT'); }, REPLY_MS);
        return native.notificationStatus().then(function (status) {
          if (!status) return { refusal: 'OTHER' };
          if (status.state === 'denied') return { refusal: 'SETTINGS' };
          return native.enableNotifications();
        });
      })
      .then(function (device) {
        if (device && device.refusal) return finish(device.refusal);
        if (!device) return finish(null);
        if (!device.token || !device.platform) return finish('EMPTY');
        write(TOKEN_KEY, device.token);
        return fetch('/api/notifiche/dispositivo', {
          method: 'POST', headers: csrfHeaders(), credentials: 'same-origin', redirect: 'manual',
          body: JSON.stringify({ platform: device.platform, token: device.token })
        }).then(function (response) { return response.ok || response.status === 409 ? done() : finish(null); });
      })
      .catch(function (refused) {
        if (!refused || !refused.code) return finish(null);
        return finish(PHONE_CODES.indexOf(refused.code) >= 0 ? refused.code : 'OTHER');
      });
  }

  /** A refusal on the phone: the reason to the server, and one try fewer for today. */
  function refusedOnThePhone(code) {
    tellTheServer(code);
    var tries = read(TRIES_KEY) || '';
    var count = tries.indexOf(today() + ':') === 0 ? parseInt(tries.slice(11), 10) || 0 : 0;
    count += 1;
    if (count >= TRIES_A_DAY) {
      write(DONE_KEY, today());
      write(TRIES_KEY, null);
    } else {
      write(TRIES_KEY, today() + ':' + count);
    }
  }

  /** Sends the reason to the server's log; the answer changes nothing. */
  function tellTheServer(code) {
    fetch('/api/notifiche/rifiuto', {
      method: 'POST', headers: csrfHeaders(), credentials: 'same-origin', redirect: 'manual',
      body: JSON.stringify({ code: code })
    }).catch(function () {});
  }

  /**
   * The chat on screen: Myono's notifications cleared, and Android quiet while it stays there. Only while the page is
   * seen: a reply swapped in after Home cleared its own notification (09/12).
   */
  function chatOnScreen() {
    var native = plugin();
    if (!native) return;
    var onChat = /^\/chat(\/|$)/.test(window.location.pathname) && document.visibilityState !== 'hidden';
    if (typeof native.chatShown === 'function') native.chatShown({ on: onChat }).catch(function () {});
    if (onChat && typeof native.clearNotifications === 'function') native.clearNotifications().catch(function () {});
  }

  /** «Esci» porta il codice del telefono, e il server toglie quel telefono a chi esce. */
  document.addEventListener('submit', function (event) {
    var form = event.target;
    if (!(form instanceof HTMLFormElement) || !/\/logout$/.test(form.getAttribute('action') || '')) return;
    var token = read(TOKEN_KEY);
    if (!token || form.querySelector('input[name="pushToken"]')) return;
    var field = document.createElement('input');
    field.type = 'hidden';
    field.name = 'pushToken';
    field.value = token;
    form.appendChild(field);
    write(TOKEN_KEY, null);
    write(DONE_KEY, null);
    write(TRIES_KEY, null);
  }, true);

  function onPage() {
    // «I tuoi consensi»: la sezione c'è solo se l'app sa fare le notifiche; appena accese, il telefono si registra subito.
    var section = document.querySelector('[data-push-section]');
    if (section && plugin()) {
      section.hidden = false;
      if (section.querySelector('.consent-now') && section.querySelector('[aria-checked="true"]')) {
        registerThePhone(true);
      }
    }
    registerThePhone(false);
    chatOnScreen();
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', onPage);
  else onPage();
  // Home, Calendario e Chat cambiano senza ricaricare: la pagina nuova arriva nel <main>.
  document.addEventListener('htmx:afterSwap', chatOnScreen);
  window.addEventListener('popstate', chatOnScreen);
})();

/*
 * «Peso» and «Altezza» of the setup (28/12): a − and a + at the sides of the number, `data-dial="min,max,step"`. The text field
 * is the one the form sends: the buttons write it with the comma of the page's language, and a number can still be typed. On an
 * empty field the first tap writes the number it shows in grey; held down, a button keeps going. Without the script the field is
 * there on its own.
 */
(function () {
  'use strict';

  function setUp(dial) {
    var field = dial.querySelector('input');
    var spec = dial.dataset.dial.split(',').map(Number);
    var comma = (0.5).toLocaleString(document.documentElement.lang || undefined).charAt(1) === ',';

    function move(by) {
      var now = parseFloat(field.value.replace(',', '.'));
      var next = String(isNaN(now) ? Number(field.placeholder) : Math.min(spec[1], Math.max(spec[0], now + by)));
      field.value = comma ? next.replace('.', ',') : next;
      field.dispatchEvent(new Event('input', { bubbles: true }));
    }

    function button(sign, by) {
      var press = document.createElement('button');
      var timer = 0, held = false;
      function again() { held = true; move(by); timer = setTimeout(again, 80); }
      function letGo() { clearTimeout(timer); }
      press.type = 'button';
      press.className = 'onboarding-dial-step';
      press.textContent = sign;
      press.setAttribute('aria-label', (field.labels[0] ? field.labels[0].textContent + ' ' : '') + sign + Math.abs(by));
      press.addEventListener('pointerdown', function () { held = false; timer = setTimeout(again, 400); });
      ['pointerup', 'pointercancel', 'pointerleave'].forEach(function (name) { press.addEventListener(name, letGo); });
      press.addEventListener('click', function () { if (!held) move(by); held = false; });
      return press;
    }

    dial.prepend(button('−', -spec[2]));
    dial.append(button('+', spec[2]));
  }

  function onPage() {
    document.querySelectorAll('.onboarding [data-dial]').forEach(setUp);
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', onPage);
  else onPage();
})();

/* ---------------------------------------------------------------------------
 * «C'è altro sotto» (04/12, il mock approvato dei moduli a passi; dal 05/12 una sfumatura e una «V», senza parole). Il
 * segno (fragments/more-below) è fermo sopra «Avanti»; si accende finché la fine del passo, subito prima di lui nel flusso,
 * sta più in basso di lui - cioè
 * finché sotto «Avanti» c'è ancora qualcosa da leggere. Dentro un passo nascosto non c'è. Si rimisura scorrendo, cambiando
 * misura e dopo ogni tocco (un passo che cambia, una piega che si apre).
 * ------------------------------------------------------------------------- */
(function () {
  'use strict';

  function update() {
    document.querySelectorAll('[data-more-below]').forEach(function (pill) {
      var end = pill.previousElementSibling;
      if (!end || !end.matches('[data-more-end]')) return;
      pill.hidden = false;
      var drawn = pill.getClientRects().length > 0;
      pill.classList.toggle('is-shown', drawn && end.getBoundingClientRect().top > pill.getBoundingClientRect().top + 8);
    });
  }

  window.addEventListener('scroll', update, { passive: true });
  window.addEventListener('resize', update);
  window.addEventListener('load', update);
  document.addEventListener('click', function () { setTimeout(update, 80); });
  document.addEventListener('toggle', function () { setTimeout(update, 80); }, true);
  if (document.fonts) document.fonts.ready.then(update);
  update();
})();

/* ---------------------------------------------------------------------------
 * Sincronizza in alto (10/12, Luca: «Aggiungi un bottone così in alto a dx che sincronizza con stessa animazione»).
 *
 * The round button in the app's top bar. Where a health card is on the page (the Home, Sincronizzazioni) a tap reads now,
 * as «Sincronizza» does, and the Home is drawn again with what arrived; anywhere else it goes to the Home and the Home reads
 * on arrival (health-sync.js, the flag). With nothing to read there either - no consent yet, every reading off, a phone that
 * cannot be read - it goes to Sincronizzazioni. The turning is health-sync.js's: from the tap, while any read runs.
 * ------------------------------------------------------------------------ */
(function () {
  document.addEventListener('click', function (event) {
    var button = event.target.closest && event.target.closest('[data-health-sync-top]');
    if (!button || event.defaultPrevented) return;
    event.preventDefault();
    if (typeof window.myonoHealthSyncNow === 'function' && window.myonoHealthSyncNow()) return;
    // On the Home or Sincronizzazioni and still nothing to read: no consent, every reading off, or a phone that cannot be read.
    var here = window.location.pathname;
    if (here === '/dashboard' || here === '/connections') {
      window.location.href = '/connections#salute';
      return;
    }
    try { window.sessionStorage.setItem('myono-sync-top', String(Date.now())); } catch (blocked) { /* reads on the next tap */ }
    if (window.myonoVersoLaHome && window.myonoVersoLaHome('/dashboard')) return;
    window.location.href = '/dashboard';
  });
})();

/* ---------------------------------------------------------------------------
 * One exercise open at a time on the tracker (10/12, Davide, variant A of the mock: «così decide utente se vuole fare
 * prima un esercizio piuttosto che un altro»). Opening a card closes the others, so the page is the list of exercises
 * with the one being done open; any card can be opened, in any order, and it opens at the top (myonoExerciseOnTop).
 * Without a script every card opens on its own.
 *
 * The card a tick brings back is a new <details open>, and for the browser it has just opened: since 28/12 every tick sent the
 * page to the top of the exercise, away from the finger (29/12, Davide, with a video). The exercise already open does not open
 * again, so its card stays where it is.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";
  var atLoad = document.querySelector('details.session-exercise[open]');
  var openOne = atLoad ? atLoad.id : null;
  document.addEventListener('toggle', function (event) {
    var card = event.target;
    if (!card.matches || !card.matches('details.session-exercise')) return;
    if (!card.open) {
      if (card.id === openOne) openOne = null;
      return;
    }
    document.querySelectorAll('details.session-exercise[open]').forEach(function (other) {
      if (other !== card) other.open = false;
    });
    if (card.id === openOne) return;
    openOne = card.id;
    window.myonoExerciseOnTop(card);
  }, true);
})();

/* ---------------------------------------------------------------------------
 * «is-typing» on the root while a text field has the focus on a touch screen (10/12, Davide: the save of a schedule stood
 * on top of the keyboard and left almost no room). The app on iPhone says the same with «keyboard-open»; a phone browser
 * that shrinks the page for the keyboard would otherwise keep every bar pinned to the bottom above it. The style sheet
 * puts those bars back in the flow. Not on a desktop, where there is no keyboard to cover anything.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";
  if (!window.matchMedia || !window.matchMedia('(pointer: coarse)').matches) return;
  var TEXT = 'textarea, input:not([type]), input[type="text"], input[type="search"], input[type="email"],'
    + ' input[type="number"], input[type="tel"], input[type="url"], input[type="password"], [contenteditable="true"]';
  document.addEventListener('focusin', function (event) {
    if (event.target.matches && event.target.matches(TEXT)) document.documentElement.classList.add('is-typing');
  });
  document.addEventListener('focusout', function () {
    // The next field takes the focus right after: look once it has.
    setTimeout(function () {
      var now = document.activeElement;
      if (!(now && now.matches && now.matches(TEXT))) document.documentElement.classList.remove('is-typing');
    }, 0);
  });
})();

/* ---------------------------------------------------------------------------
 * Kilometres or time (12/12, Luca, on «Me la scrive Myono» for a run: «box per inserire km con tendina, anche il tempo, e
 * selezionando uno l'altro diventa grigio»; since the steps, mock 4: a «Km | Minuti» segment). In a [data-run-length]
 * group the segment shows the dropdown it names and switches the other off, which is not sent; a dropdown left on «—» takes
 * its data-run-length-first. Without a script both stay on, and the server refuses the two together.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";
  function settle(group) {
    if (!group) return;
    var picked = group.querySelector('[data-run-measure]:checked');
    if (!picked) return;
    group.querySelectorAll('[data-run-measure-for]').forEach(function (field) {
      var mine = field.getAttribute('data-run-measure-for') === picked.value;
      field.hidden = !mine;
      var pick = field.querySelector('[data-run-length-pick]');
      if (!pick) return;
      pick.disabled = !mine;
      var first = pick.getAttribute('data-run-length-first');
      if (mine && !pick.value && first) pick.value = first;
    });
  }
  document.addEventListener('change', function (event) {
    var measure = event.target;
    if (measure.matches && measure.matches('[data-run-measure]')) settle(measure.closest('[data-run-length]'));
  });
  function settleAll() {
    document.querySelectorAll('[data-run-length]').forEach(settle);
  }
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', settleAll);
  else settleAll();
})();

/*
 * The dots of the day in Bento's condition card follow the day in view (15/12 night, Luca: «capire in qualche modo che la card oggi
 * è carosello»). One scroll listener on the document, in capture (a scroll does not bubble), so the home that arrives without
 * reloading is covered by itself; a dot's class is written only when it changes.
 */
(function () {
  function dotAt(track) {
    var slides = track.children;
    if (slides.length < 2) return 0;
    var step = slides[1].offsetLeft - slides[0].offsetLeft;
    return step > 0 ? Math.round(track.scrollLeft / step) : 0;
  }
  // The silhouette of the Vetro home (22/12) turns the same way: front, then back.
  document.addEventListener('scroll', function (event) {
    var track = event.target;
    if (!track || !track.matches || !track.matches('.today-carousel, .recovery-figures')) return;
    var box = track.closest('.readiness-today, .recovery');
    if (!box) return;
    var at = dotAt(track);
    box.querySelectorAll('.today-dots i').forEach(function (dot, i) {
      var on = i === at;
      if (dot.classList.contains('is-on') !== on) dot.classList.toggle('is-on', on);
    });
  }, { capture: true, passive: true });
  // A tap on the silhouette opens and closes its list, as its button does (22/12, Luca: «Elenco dei muscoli deve apparire anche
  // toccando la silouette»); a swipe turns it and sends no click.
  document.addEventListener('click', function (event) {
    var body = event.target instanceof Element ? event.target.closest('[data-recovery-open]') : null;
    if (!body) return;
    // The scanner that answers the tap (30/12): the class stays, and a new tap starts it again.
    body.classList.remove('is-scanned');
    void body.offsetWidth;
    body.classList.add('is-scanned');
    var list = body.closest('.recovery').querySelector('.recovery-list');
    if (list) list.open = !list.open;
  });
  // Its switch puts the anatomical drawing in the place of the flat one, and gives it back (24/12, Luca: «sostituiscilo con
  // la silouette dettagliata», then «uno switch 2D/HD che memorizza come lo ha lasciato utente»). The images of that drawing
  // are asked for here, the first time, and not by every home. The account remembers the choice, so the next home opens on
  // it; the homes prepared before the tap still hold the other drawing, and are thrown away (figure-changed).
  document.addEventListener('click', function (event) {
    var turn = event.target instanceof Element ? event.target.closest('[data-recovery-turn]') : null;
    var box = turn && turn.closest('.recovery');
    if (!box) return;
    var on = box.getAttribute('data-view') !== 'anatomy';
    if (on) box.setAttribute('data-view', 'anatomy'); else box.removeAttribute('data-view');
    turn.setAttribute('aria-checked', String(on));
    box.querySelectorAll('image[data-href]').forEach(function (image) {
      image.setAttribute('href', image.getAttribute('data-href'));
      image.removeAttribute('data-href');
    });
    var token = document.querySelector('meta[name="_csrf"]');
    var header = document.querySelector('meta[name="_csrf_header"]');
    var headers = { 'Content-Type': 'application/x-www-form-urlencoded' };
    if (token && header && token.content && header.content) headers[header.content] = token.content;
    fetch('/appearance/figure', { method: 'POST', credentials: 'same-origin', headers: headers, body: 'anatomical=' + on })
      .catch(function () {});
    document.dispatchEvent(new CustomEvent('figure-changed'));
  });
})();

/*
 * The body in the condition sheet (30/12, the cockpit of «Cosa ho considerato»): a line from each instrument to the places it
 * speaks of. The server says where they are, in thousandths of the drawing (data-aims, «x,y x,y»); how far away they are
 * depends on the phone, so the lines are measured here, and again at every new size. A closed sheet is as wide as nothing: its
 * first size is its opening, when the two images of the drawing are asked for too (data-href), and not by every home.
 */
(function () {
  "use strict";
  var SVG = 'http://www.w3.org/2000/svg';
  function piece(name, attributes) {
    var made = document.createElementNS(SVG, name);
    Object.keys(attributes).forEach(function (key) { made.setAttribute(key, attributes[key]); });
    return made;
  }
  /* Places close to one another share a line, which forks beside them (30/12, as Davide drew it over a knee and a shin): two
     lines almost on top of each other were one thick one. */
  function gather(places, near) {
    var groups = [];
    places.sort(function (a, b) { return a.y - b.y; }).forEach(function (place) {
      var last = groups[groups.length - 1];
      if (last && Math.hypot(place.x - last[0].x, place.y - last[0].y) < near) last.push(place);
      else groups.push([place]);
    });
    return groups;
  }
  function draw(stage) {
    var links = stage.querySelector('.condition-links'), body = stage.querySelector('.condition-body > svg:not(.recovery-defs)');
    if (!stage.offsetWidth || !links || !body) return;
    body.querySelectorAll('image[data-href]').forEach(function (image) {
      image.setAttribute('href', image.getAttribute('data-href'));
      image.removeAttribute('data-href');
    });
    var from = links.getBoundingClientRect(), figure = body.getBoundingClientRect();
    var drawn = [];
    stage.querySelectorAll('.condition-tile[data-aims]').forEach(function (tile) {
      var dial = tile.querySelector('.condition-dial').getBoundingClientRect();
      var way = dial.left < figure.left ? 1 : -1;
      var x = (way > 0 ? dial.right : dial.left) + 2 * way - from.left, y = dial.top + dial.height / 2 - from.top;
      var bend = x + 14 * way, start = 'M' + x + ' ' + y + 'H' + bend + 'L';
      var colour = window.getComputedStyle(tile.querySelector('.condition-tile-word')).color;
      var places = tile.getAttribute('data-aims').split(' ').map(function (aim) {
        var at = aim.split(',');
        return { x: figure.left - from.left + figure.width * at[0] / 1000, y: figure.top - from.top + figure.height * at[1] / 1000 };
      });
      gather(places, figure.height * .18).forEach(function (group) {
        var line = start + group[0].x + ' ' + group[0].y;
        if (group.length > 1) {
          var side = Math.max.apply(null, group.map(function (place) { return -way * place.x; })) + 24;
          var forkX = -way * Math.min(side, -way * bend);
          var forkY = group.reduce(function (sum, place) { return sum + place.y; }, 0) / group.length;
          line = start + forkX + ' ' + forkY + group.map(function (place) {
            return 'M' + forkX + ' ' + forkY + 'L' + place.x + ' ' + place.y;
          }).join('');
        }
        drawn.push(piece('path', { d: line, stroke: colour }));
        group.forEach(function (place) { drawn.push(piece('circle', { cx: place.x, cy: place.y, r: 3, stroke: colour })); });
      });
    });
    links.replaceChildren.apply(links, drawn);
  }
  var sizes = window.ResizeObserver ? new window.ResizeObserver(function (seen) {
    seen.forEach(function (one) { draw(one.target); });
  }) : null;
  function start(root) {
    if (!sizes) return;
    sizes.disconnect();
    (root || document).querySelectorAll('[data-condition-stage]').forEach(function (stage) { sizes.observe(stage); });
  }
  start(document);
  window.myonoPagina.quando(start);
  document.body.addEventListener('htmx:afterSwap', function () { start(document); });
})();

/*
 * «Attività recenti» a pagine (16/12, Luca: «paginato a 5 e permette di tornare indietro alle ultime 15 attività (3 pagine in
 * tutto)»). The server writes the three pages and lights the first; a step lights the next or the one before, writes «2 di 3»
 * from the words it left on the pager (%N%, %OF%), dims the step that has no page beyond it and brings the top of the card
 * into view when it is above the screen.
 * One listener on the document, so the home that arrives without reloading is covered by itself.
 */
(function () {
  document.addEventListener('click', function (event) {
    var step = event.target instanceof Element ? event.target.closest('[data-recent-step]') : null;
    if (!step) return;
    var card = step.closest('.last-session');
    var pages = card ? Array.prototype.slice.call(card.querySelectorAll('[data-recent-page]')) : [];
    if (pages.length < 2) return;
    event.preventDefault();
    var at = pages.findIndex(function (page) { return page.classList.contains('is-on'); });
    var to = Math.min(pages.length - 1, Math.max(0, (at < 0 ? 0 : at) + Number(step.getAttribute('data-recent-step'))));
    if (to === at) return;
    pages.forEach(function (page, i) { page.classList.toggle('is-on', i === to); });
    var pager = step.closest('[data-recent-pager]');
    var count = pager ? pager.querySelector('[data-recent-count]') : null;
    var said = pager ? pager.getAttribute('data-recent-said') : null;
    if (count && said) count.textContent = said.replace('%N%', String(to + 1)).replace('%OF%', String(pages.length));
    if (pager) pager.querySelectorAll('[data-recent-step]').forEach(function (link) {
      var edge = Number(link.getAttribute('data-recent-step')) < 0 ? to === 0 : to === pages.length - 1;
      link.classList.toggle('is-edge', edge);
      if (edge) link.setAttribute('aria-disabled', 'true'); else link.removeAttribute('aria-disabled');
    });
    var top = card.getBoundingClientRect().top;
    if (top < 0) window.scrollTo({ top: window.scrollY + top - 96, behavior: 'instant' });
  });
})();

/* ---------------------------------------------------------------------------
 * Il mese a scomparsa (19/12, Luca: «unire le due sezioni in una sola», «ricorda la scelta»): la maniglia sotto la
 * settimana di «Attività programmate» apre il mese intero al suo posto e lo richiude. La scelta va in un cookie che il
 * server legge (PlannedSessionController, monthOpen), cosi' la pagina arriva gia' come e' stata lasciata. Un ascolto solo
 * sul documento: la pagina arriva anche senza ricaricare.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";
  document.addEventListener("click", function (e) {
    var handle = e.target.closest("[data-month-toggle]");
    if (!handle) {
      return;
    }
    var card = handle.closest("[data-agenda-fold]");
    if (!card) {
      return;
    }
    var open = card.classList.toggle("is-month");
    handle.setAttribute("aria-expanded", open ? "true" : "false");
    document.cookie = "myono-agenda=" + (open ? "mese" : "settimana") + "; path=/; max-age=31536000; samesite=lax"
      + (location.protocol === "https:" ? "; secure" : "");
  });
})();


/* «Ho capito» closes the bin's sentence (23/12, Luca: «rimane a oltranza»): it sits outside <main>, so the bar's pages, which
   swap only <main>, never took it away. One listener on the document, for every page. */
document.addEventListener("click", (event) => {
  const button = event.target.closest("[data-trash-dismiss]");
  if (!button) return;
  const row = button.closest(".trash-kept-row") || button.closest(".trash-kept");
  if (row) row.remove();
});
