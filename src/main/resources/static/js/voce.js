/* ---------------------------------------------------------------------------
 * La voce del telefono nell'app Android (25/11, con la chat vocale in prova).
 *
 * Luca, da Android: «pk su app mobile non vedo il bottone vocale chat?», e poi «implementa la chat vocale anche su app
 * android». Dal browser del telefono la vedeva; nell'app no, perché l'app e' una WebView e la WebView di Android non ha
 * il riconoscimento della voce che il browser ha (SpeechRecognition), ne' il permesso del microfono: il bottone restava
 * nascosto di proposito, e con lui la dettatura.
 *
 * Qui non c'e' una seconda chat vocale. C'e' un ponte: nell'app Android il pezzo nativo (MyonoHealth: voiceStart,
 * voicePoll, voiceStop, speak, speakStop) ascolta e legge con il riconoscitore e la voce del sistema, e questo file gli
 * mette davanti le stesse due cose che il browser da' alla pagina - un riconoscimento con start, stop, abort e gli eventi
 * start, result, error, end; una sintesi con speak e cancel. Il modulo del microfono di app.js usa quelle, e non sa quale
 * delle due ha in mano: una regola sola per la dettatura e per la chat vocale, qualunque sia il telefono.
 *
 * Tre scelte, ognuna con il suo perche':
 *
 * - SI CHIEDE, NON SI ASPETTA. Quello che il telefono ha capito la pagina lo chiede ogni OGNI_MS (voicePoll), come fa
 *   gia' con i punti della corsa (runFixes): niente eventi dal nativo alla pagina, che su una pagina servita dal sito
 *   passerebbero da un pezzo di Capacitor che la pagina non carica.
 * - IL CONTENITORE VECCHIO NON CAMBIA. Il ponte c'e' solo se il pezzo nativo ha tutti e cinque i metodi: un'app
 *   installata prima di questa build non li ha, myonoVoceNativa resta null, e la pagina fa quello che faceva.
 * - UN GIRO ALLA VOLTA. Ogni start ha il suo numero: la risposta di un giro chiuso (un abort, uno stop, un altro start)
 *   non scrive niente. Senza, le parole di una domanda gia' mandata tornerebbero dentro alla domanda dopo.
 *
 * Android ascolta una frase per volta: finito di parlare il riconoscitore si chiude, e la sessione finisce con «end».
 * La dettatura, che vuole continuare, riparte da sola come gia' fa su Safari; la chat vocale manda la domanda.
 *
 * Solo testo passa da qui, e solo testo arriva alla pagina e al server. L'audio va al riconoscitore del telefono, che
 * puo' elaborarlo sui server di chi lo fa (Google, di solito), come quando si detta sulla tastiera: non e' una cosa che
 * questa pagina o Myono vedono, ma non e' vero che non lascia il telefono. Le prove sono in mobile/tests/voce.test.mjs,
 * con un pezzo nativo finto.
 * ------------------------------------------------------------------------- */
(function (root) {
  'use strict';

  var OGNI_MS = 150;       // ogni quanto si chiede al telefono cosa ha capito
  var DOPO_LO_STOP = 20;   // richieste dopo uno stop (tre secondi): poi la sessione si chiude comunque
  var METODI = ['voiceStart', 'voicePoll', 'voiceStop', 'speak', 'speakStop'];

  /** Il pezzo nativo, se sa ascoltare e parlare: i metodi ci sono solo nel contenitore che li ha. */
  function telefono(capacitor) {
    var plugin = capacitor && capacitor.Plugins && capacitor.Plugins.MyonoHealth;
    var sa = !!plugin && METODI.every(function (metodo) { return typeof plugin[metodo] === 'function'; });
    return sa ? plugin : null;
  }

  /**
   * Il motivo di un rifiuto del pezzo nativo, con i nomi che il riconoscimento del browser da' ai suoi errori: sono
   * quelli che il modulo del microfono sa leggere. Un motivo che non si conosce e' una sessione chiusa, non un errore
   * da mostrare.
   */
  function errore(codice) {
    if (codice === 'PERMISSION' || codice === 'not-allowed') {
      return 'not-allowed';
    }
    if (codice === 'ORIGIN') {
      return 'service-not-allowed';
    }
    // Il telefono non ha un riconoscitore, o non per questa lingua: non e' un permesso negato. Un nome che il modulo non
    // conosce lo dice con la frase di ogni altro guasto («non funziona in questo momento»).
    if (codice === 'UNAVAILABLE') {
      return 'unavailable';
    }
    if (codice === 'no-speech' || codice === 'network' || codice === 'audio-capture'
        || codice === 'language-not-supported') {
      return codice;
    }
    return 'aborted';
  }

  function niente() {}

  /**
   * Il riconoscimento e la sintesi sopra a un pezzo nativo. orologio: chi conta il tempo (la finestra; nelle prove un
   * orologio finto).
   */
  function crea(plugin, orologio) {

    function Riconoscimento() {
      this.lang = '';
      this.continuous = false;
      this.interimResults = false;
      this.maxAlternatives = 1;
      this.onstart = null;
      this.onresult = null;
      this.onerror = null;
      this.onend = null;
      this.ascolti = {};
      this.aperto = false;
      this.giro = 0;
      this.conto = 0;
      this.inVolo = false;
      this.visto = '';
      this.fermato = 0;
    }

    Riconoscimento.prototype.addEventListener = function (nome, ascolto) {
      (this.ascolti[nome] = this.ascolti[nome] || []).push(ascolto);
    };

    Riconoscimento.prototype.removeEventListener = function (nome, ascolto) {
      this.ascolti[nome] = (this.ascolti[nome] || []).filter(function (uno) { return uno !== ascolto; });
    };

    /** Un evento a chi ascolta, prima la proprieta' (onresult) e poi gli ascolti, come fa il browser. */
    Riconoscimento.prototype.manda = function (nome, campi) {
      var evento = { type: nome, target: this };
      Object.keys(campi || {}).forEach(function (chiave) { evento[chiave] = campi[chiave]; });
      var io = this;
      var suo = this['on' + nome];
      if (typeof suo === 'function') {
        suo.call(io, evento);
      }
      (this.ascolti[nome] || []).slice().forEach(function (ascolto) { ascolto.call(io, evento); });
    };

    /** Comincia ad ascoltare. Gia' aperto, lancia come il browser: chi chiama sa gia' cosa farne. */
    Riconoscimento.prototype.start = function () {
      if (this.aperto) {
        var gia = new Error('recognition has already started');
        gia.name = 'InvalidStateError';
        throw gia;
      }
      var io = this;
      var giro = this.giro += 1;
      this.aperto = true;
      this.visto = '';
      this.fermato = 0;
      this.inVolo = false;
      plugin.voiceStart({ lang: this.lang || '' }).then(function () {
        if (giro !== io.giro) {
          // Chiuso mentre il telefono chiedeva il permesso o apriva il microfono: adesso il telefono ascolta, e nessuno
          // lo sa. Se nel frattempo non e' partita un'altra sessione, lo si chiude.
          if (!io.aperto) {
            plugin.voiceStop({ abort: true }).catch(niente);
          }
          return;
        }
        io.manda('start');
        io.conto = orologio.setInterval(function () { io.chiedi(giro); }, OGNI_MS);
      }).catch(function (rifiuto) {
        if (giro === io.giro) {
          io.chiudi(errore(rifiuto && rifiuto.code));
        }
      });
    };

    /** Chiede al telefono cosa ha capito finora, e se ha finito. Una richiesta per volta. */
    Riconoscimento.prototype.chiedi = function (giro) {
      var io = this;
      if (this.inVolo || giro !== this.giro || !this.aperto) {
        return;
      }
      if (this.fermato && (this.fermato += 1) > DOPO_LO_STOP) {
        // Fermato, e il telefono non ha mai detto di aver finito: la sessione si chiude, e lui con lei.
        plugin.voiceStop({ abort: true }).catch(niente);
        this.chiudi(null);
        return;
      }
      this.inVolo = true;
      plugin.voicePoll().then(function (stato) {
        io.inVolo = false;
        if (giro !== io.giro || !io.aperto) {
          return;
        }
        var finale = !!(stato && stato.final);
        var testo = (stato && (stato.final || stato.partial)) || '';
        var chiave = (finale ? 'F' : 'P') + testo;
        if (testo && chiave !== io.visto) {
          io.visto = chiave;
          var uno = [{ transcript: testo, confidence: 1 }];
          uno.isFinal = finale;
          io.manda('result', { resultIndex: 0, results: [uno] });
        }
        if (giro !== io.giro || !io.aperto) {
          return; // chi ha letto il risultato ha chiuso la sessione
        }
        if (stato && stato.state === 'ended') {
          io.chiudi(null);
        } else if (stato && stato.state === 'error') {
          var perche = errore(stato.error);
          // Fermato da noi senza che nessuno avesse parlato: e' una sessione finita, non «non ho sentito nulla».
          io.chiudi(io.fermato && perche === 'no-speech' ? null : perche);
        } else if (!stato || stato.state !== 'listening') {
          io.chiudi('aborted'); // il telefono non sta piu' ascoltando, e non per noi: l'app e' andata dietro
        }
      }).catch(function () {
        io.inVolo = false;
        if (giro === io.giro) {
          io.chiudi('aborted');
        }
      });
    };

    /** La sessione finisce: un errore se c'e', e sempre «end», una volta sola. */
    Riconoscimento.prototype.chiudi = function (perche) {
      if (!this.aperto) {
        return;
      }
      this.aperto = false;
      this.giro += 1;
      orologio.clearInterval(this.conto);
      this.conto = 0;
      if (perche) {
        this.manda('error', { error: perche });
      }
      this.manda('end');
    };

    /** Smette di ascoltare e tiene le ultime parole: arrivano con le richieste dopo, poi «end». */
    Riconoscimento.prototype.stop = function () {
      if (!this.aperto) {
        return;
      }
      this.fermato = this.fermato || 1;
      plugin.voiceStop({ abort: false }).catch(niente);
    };

    /**
     * Smette subito e butta quello che arriverebbe. «error» (aborted) e «end» partono qui dentro, non al giro dopo: chi
     * chiude e riapre nella stessa mossa - una dettatura che lascia il posto alla chat vocale - non si trova la chiusura
     * di prima in mezzo alla sessione nuova.
     */
    Riconoscimento.prototype.abort = function () {
      if (!this.aperto) {
        return;
      }
      plugin.voiceStop({ abort: true }).catch(niente);
      this.chiudi('aborted');
    };

    /** Una frase da leggere, come quella del browser: il testo, la lingua, il volume, e chi avvisare alla fine. */
    function Frase(testo) {
      this.text = testo === undefined || testo === null ? '' : String(testo);
      this.lang = '';
      this.volume = 1;
      this.onend = null;
      this.onerror = null;
    }

    var coda = [];
    var parlando = null;
    var serie = 0;

    function finita(frase, mia, bene) {
      if (mia !== serie || parlando !== frase) {
        return; // fatta tacere: nessuno aspetta piu' la sua fine
      }
      parlando = null;
      // Una frase che il telefono non ha detto fino in fondo (fatto tacere perche' l'app e' andata dietro, o senza una
      // voce) ferma anche quelle in fila: andare avanti vorrebbe dire leggere il resto da dietro. Chi aspettava la fine
      // della lettura la riceve dall'ultima frase, come un errore.
      var ultima = frase;
      if (!bene && coda.length) {
        ultima = coda[coda.length - 1];
        coda = [];
      }
      var avvisa = bene ? ultima.onend : (ultima.onerror || ultima.onend);
      if (typeof avvisa === 'function') {
        avvisa({ type: bene ? 'end' : 'error', utterance: ultima });
      }
      avanti();
    }

    function avanti() {
      if (parlando || !coda.length) {
        return;
      }
      var frase = coda.shift();
      var mia = serie;
      parlando = frase;
      // Una frase vuota o muta (quella che nel browser «apre» la sintesi dentro a un tocco) non va al telefono.
      if (!frase.text.trim() || frase.volume === 0) {
        orologio.setTimeout(function () { finita(frase, mia, true); }, 0);
        return;
      }
      plugin.speak({ text: frase.text, lang: frase.lang || '' }).then(function (esito) {
        finita(frase, mia, !(esito && esito.done === false));
      }).catch(function () {
        finita(frase, mia, false);
      });
    }

    var sintesi = {
      /** Legge una frase, in fila dopo quelle gia' chieste. */
      speak: function (frase) {
        coda.push(frase);
        avanti();
      },
      /** Tace subito e dimentica la fila. Nessuna frase fatta tacere avvisa della sua fine. */
      cancel: function () {
        serie += 1;
        coda = [];
        if (parlando) {
          parlando = null;
          plugin.speakStop().catch(niente);
        }
      }
    };

    return { Riconoscimento: Riconoscimento, Frase: Frase, sintesi: sintesi };
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = { telefono: telefono, errore: errore, crea: crea, OGNI_MS: OGNI_MS, DOPO_LO_STOP: DOPO_LO_STOP };
    return;
  }
  var nativo = telefono(root.Capacitor);
  root.myonoVoceNativa = nativo ? crea(nativo, root) : null;
})(typeof window === 'object' ? window : this);
