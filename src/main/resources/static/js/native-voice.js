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
 * - SI CHIEDE, NON SI ASPETTA. Quello che il telefono ha capito la pagina lo chiede ogni POLL_MS (voicePoll), come fa
 *   gia' con i punti della corsa (runFixes): niente eventi dal nativo alla pagina, che su una pagina servita dal sito
 *   passerebbero da un pezzo di Capacitor che la pagina non carica.
 * - IL CONTENITORE VECCHIO NON CAMBIA. Il ponte c'e' solo se il pezzo nativo ha tutti e cinque i metodi: un'app
 *   installata prima di questa build non li ha, myonoNativeVoice resta null, e la pagina fa quello che faceva.
 * - UN GIRO ALLA VOLTA. Ogni start ha il suo numero: la risposta di un giro chiuso (un abort, uno stop, un altro start)
 *   non scrive niente. Senza, le parole di una domanda gia' mandata tornerebbero dentro alla domanda dopo.
 *
 * Android ascolta una frase per volta: finito di parlare il riconoscitore si chiude, e la sessione finisce con «end».
 * La dettatura, che vuole continuare, riparte da sola come gia' fa su Safari; la chat vocale manda la domanda.
 *
 * Solo testo passa da qui, e solo testo arriva alla pagina e al server. L'audio va al riconoscitore del telefono, che
 * puo' elaborarlo sui server di chi lo fa (Google, di solito), come quando si detta sulla tastiera: non e' una cosa che
 * questa pagina o Myono vedono, ma non e' vero che non lascia il telefono. Le prove sono in mobile/tests/native-voice.test.mjs,
 * con un pezzo nativo finto.
 * ------------------------------------------------------------------------- */
(function (root) {
  'use strict';

  var POLL_MS = 150;       // ogni quanto si chiede al telefono cosa ha capito
  var POLLS_AFTER_STOP = 20;   // richieste dopo uno stop (tre secondi): poi la sessione si chiude comunque
  var METHODS = ['voiceStart', 'voicePoll', 'voiceStop', 'speak', 'speakStop'];

  /** Il pezzo nativo, se sa ascoltare e parlare: i metodi ci sono solo nel contenitore che li ha. */
  function nativePlugin(capacitor) {
    var plugin = capacitor && capacitor.Plugins && capacitor.Plugins.MyonoHealth;
    var able = !!plugin && METHODS.every(function (method) { return typeof plugin[method] === 'function'; });
    return able ? plugin : null;
  }

  /**
   * Il motivo di un rifiuto del pezzo nativo, con i nomi che il riconoscimento del browser da' ai suoi errori: sono
   * quelli che il modulo del microfono sa leggere. Un motivo che non si conosce e' una sessione chiusa, non un errore
   * da mostrare.
   */
  function errorName(code) {
    if (code === 'PERMISSION' || code === 'not-allowed') {
      return 'not-allowed';
    }
    if (code === 'ORIGIN') {
      return 'service-not-allowed';
    }
    // Il telefono non ha un riconoscitore, o non per questa lingua: non e' un permesso negato. Un nome che il modulo non
    // conosce lo dice con la frase di ogni altro guasto («non funziona in questo momento»).
    if (code === 'UNAVAILABLE') {
      return 'unavailable';
    }
    if (code === 'no-speech' || code === 'network' || code === 'audio-capture'
        || code === 'language-not-supported') {
      return code;
    }
    return 'aborted';
  }

  function noop() {}

  /**
   * Il riconoscimento e la sintesi sopra a un pezzo nativo. clock: chi conta il tempo (la finestra; nelle prove un
   * orologio finto).
   */
  function create(plugin, clock) {

    function Recognition() {
      this.lang = '';
      this.continuous = false;
      this.interimResults = false;
      this.maxAlternatives = 1;
      this.onstart = null;
      this.onresult = null;
      this.onerror = null;
      this.onend = null;
      this.listeners = {};
      this.open = false;
      this.run = 0;
      this.timer = 0;
      this.inFlight = false;
      this.seen = '';
      this.stopped = 0;
    }

    Recognition.prototype.addEventListener = function (name, listener) {
      (this.listeners[name] = this.listeners[name] || []).push(listener);
    };

    Recognition.prototype.removeEventListener = function (name, listener) {
      this.listeners[name] = (this.listeners[name] || []).filter(function (item) { return item !== listener; });
    };

    /** Un evento a chi ascolta, prima la proprieta' (onresult) e poi gli ascolti, come fa il browser. */
    Recognition.prototype.emit = function (name, fields) {
      var event = { type: name, target: this };
      Object.keys(fields || {}).forEach(function (key) { event[key] = fields[key]; });
      var self = this;
      var handler = this['on' + name];
      if (typeof handler === 'function') {
        handler.call(self, event);
      }
      (this.listeners[name] || []).slice().forEach(function (listener) { listener.call(self, event); });
    };

    /** Comincia ad ascoltare. Gia' aperto, lancia come il browser: chi chiama sa gia' cosa farne. */
    Recognition.prototype.start = function () {
      if (this.open) {
        var already = new Error('recognition has already started');
        already.name = 'InvalidStateError';
        throw already;
      }
      var self = this;
      var run = this.run += 1;
      this.open = true;
      this.seen = '';
      this.stopped = 0;
      this.inFlight = false;
      plugin.voiceStart({ lang: this.lang || '' }).then(function () {
        if (run !== self.run) {
          // Chiuso mentre il telefono chiedeva il permesso o apriva il microfono: adesso il telefono ascolta, e nessuno
          // lo sa. Se nel frattempo non e' partita un'altra sessione, lo si chiude.
          if (!self.open) {
            plugin.voiceStop({ abort: true }).catch(noop);
          }
          return;
        }
        self.emit('start');
        self.timer = clock.setInterval(function () { self.poll(run); }, POLL_MS);
      }).catch(function (refusal) {
        if (run === self.run) {
          self.close(errorName(refusal && refusal.code));
        }
      });
    };

    /** Chiede al telefono cosa ha capito finora, e se ha finito. Una richiesta per volta. */
    Recognition.prototype.poll = function (run) {
      var self = this;
      if (this.inFlight || run !== this.run || !this.open) {
        return;
      }
      if (this.stopped && (this.stopped += 1) > POLLS_AFTER_STOP) {
        // Fermato, e il telefono non ha mai detto di aver finito: la sessione si chiude, e lui con lei.
        plugin.voiceStop({ abort: true }).catch(noop);
        this.close(null);
        return;
      }
      this.inFlight = true;
      plugin.voicePoll().then(function (status) {
        self.inFlight = false;
        if (run !== self.run || !self.open) {
          return;
        }
        var isFinal = !!(status && status.final);
        var text = (status && (status.final || status.partial)) || '';
        var key = (isFinal ? 'F' : 'P') + text;
        if (text && key !== self.seen) {
          self.seen = key;
          var item = [{ transcript: text, confidence: 1 }];
          item.isFinal = isFinal;
          self.emit('result', { resultIndex: 0, results: [item] });
        }
        if (run !== self.run || !self.open) {
          return; // chi ha letto il risultato ha chiuso la sessione
        }
        if (status && status.state === 'ended') {
          self.close(null);
        } else if (status && status.state === 'error') {
          var why = errorName(status.error);
          // Fermato da noi senza che nessuno avesse parlato: e' una sessione finita, non «non ho sentito nulla».
          self.close(self.stopped && why === 'no-speech' ? null : why);
        } else if (!status || status.state !== 'listening') {
          self.close('aborted'); // il telefono non sta piu' ascoltando, e non per noi: l'app e' andata dietro
        }
      }).catch(function () {
        self.inFlight = false;
        if (run === self.run) {
          self.close('aborted');
        }
      });
    };

    /** La sessione finisce: un errore se c'e', e sempre «end», una volta sola. */
    Recognition.prototype.close = function (why) {
      if (!this.open) {
        return;
      }
      this.open = false;
      this.run += 1;
      clock.clearInterval(this.timer);
      this.timer = 0;
      if (why) {
        this.emit('error', { error: why });
      }
      this.emit('end');
    };

    /** Smette di ascoltare e tiene le ultime parole: arrivano con le richieste dopo, poi «end». */
    Recognition.prototype.stop = function () {
      if (!this.open) {
        return;
      }
      this.stopped = this.stopped || 1;
      plugin.voiceStop({ abort: false }).catch(noop);
    };

    /**
     * Smette subito e butta quello che arriverebbe. «error» (aborted) e «end» partono qui dentro, non al giro dopo: chi
     * chiude e riapre nella stessa mossa - una dettatura che lascia il posto alla chat vocale - non si trova la chiusura
     * di prima in mezzo alla sessione nuova.
     */
    Recognition.prototype.abort = function () {
      if (!this.open) {
        return;
      }
      plugin.voiceStop({ abort: true }).catch(noop);
      this.close('aborted');
    };

    /** Una frase da leggere, come quella del browser: il testo, la lingua, il volume, e chi avvisare alla fine. */
    function Utterance(text) {
      this.text = text === undefined || text === null ? '' : String(text);
      this.lang = '';
      this.volume = 1;
      this.onend = null;
      this.onerror = null;
    }

    var queue = [];
    var speaking = null;
    var generation = 0;

    function ended(utterance, mine, ok) {
      if (mine !== generation || speaking !== utterance) {
        return; // fatta tacere: nessuno aspetta piu' la sua fine
      }
      speaking = null;
      // Una frase che il telefono non ha detto fino in fondo (fatto tacere perche' l'app e' andata dietro, o senza una
      // voce) ferma anche quelle in fila: andare avanti vorrebbe dire leggere il resto da dietro. Chi aspettava la fine
      // della lettura la riceve dall'ultima frase, come un errore.
      var last = utterance;
      if (!ok && queue.length) {
        last = queue[queue.length - 1];
        queue = [];
      }
      var notify = ok ? last.onend : (last.onerror || last.onend);
      if (typeof notify === 'function') {
        notify({ type: ok ? 'end' : 'error', utterance: last });
      }
      next();
    }

    function next() {
      if (speaking || !queue.length) {
        return;
      }
      var utterance = queue.shift();
      var mine = generation;
      speaking = utterance;
      // Una frase vuota o muta (quella che nel browser «apre» la sintesi dentro a un tocco) non va al telefono.
      if (!utterance.text.trim() || utterance.volume === 0) {
        clock.setTimeout(function () { ended(utterance, mine, true); }, 0);
        return;
      }
      plugin.speak({ text: utterance.text, lang: utterance.lang || '' }).then(function (result) {
        ended(utterance, mine, !(result && result.done === false));
      }).catch(function () {
        ended(utterance, mine, false);
      });
    }

    var synthesis = {
      /** Legge una frase, in fila dopo quelle gia' chieste. */
      speak: function (utterance) {
        queue.push(utterance);
        next();
      },
      /** Tace subito e dimentica la fila. Nessuna frase fatta tacere avvisa della sua fine. */
      cancel: function () {
        generation += 1;
        queue = [];
        if (speaking) {
          speaking = null;
          plugin.speakStop().catch(noop);
        }
      }
    };

    return { Recognition: Recognition, Utterance: Utterance, synthesis: synthesis };
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = { nativePlugin: nativePlugin, errorName: errorName, create: create, POLL_MS: POLL_MS, POLLS_AFTER_STOP: POLLS_AFTER_STOP };
    return;
  }
  var bridge = nativePlugin(root.Capacitor);
  root.myonoNativeVoice = bridge ? create(bridge, root) : null;
})(typeof window === 'object' ? window : this);
