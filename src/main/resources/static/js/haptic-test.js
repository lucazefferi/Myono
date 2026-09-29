/*
 * Prova della vibrazione su iPhone (29/09). La vibrazione dei tocchi non parte, e senza un telefono in mano non si
 * sa quale delle strade regge: qui ce ne sono cinque, ognuna dietro a un bottone, e un interruttore vero (F) da
 * toccare a mano. Chi prova dice quali lettere hanno vibrato; la strada giusta va poi in app.js e questa pagina si toglie.
 * Sta sotto /js/ perche' e' l'unico posto statico che si apre senza accesso.
 */
(function () {
  "use strict";

  var report = document.getElementById('haptic-report');
  var lines = [];

  function say(text) {
    lines.push(text);
    report.textContent = lines.join('\n');
  }

  var info = 'vibrate: ' + (typeof navigator.vibrate) + ' | standalone: ' + navigator.standalone
      + ' | Capacitor: ' + (typeof window.Capacitor) + ' | coarse: ' + window.matchMedia('(pointer: coarse)').matches
      + '\n' + navigator.userAgent;
  say(info);

  function makeSwitch(className, viaFor) {
    var label = document.createElement('label');
    label.setAttribute('aria-hidden', 'true');
    var input = document.createElement('input');
    input.type = 'checkbox';
    input.setAttribute('switch', '');
    input.tabIndex = -1;
    if (viaFor) {
      input.id = 'haptic-for-' + className;
      label.setAttribute('for', input.id);
    }
    if (className) {
      label.className = className;
    } else {
      label.hidden = true;
    }
    label.appendChild(input);
    return label;
  }

  var cache = {};
  var strategies = {
    A: function () {
      cache.A = cache.A || document.head.appendChild(makeSwitch('', false));
      cache.A.click();
    },
    B: function () {
      if (!cache.B) {
        cache.B = makeSwitch('haptic-test-invisible', false);
        document.body.appendChild(cache.B);
      }
      cache.B.click();
    },
    C: function () {
      if (!cache.C) {
        cache.C = makeSwitch('haptic-test-invisible', true);
        document.body.appendChild(cache.C);
      }
      cache.C.click();
    },
    D: function () {
      if (!navigator.vibrate) {
        throw new Error('navigator.vibrate non esiste');
      }
      navigator.vibrate(30);
    },
    E: function () {
      var cap = window.Capacitor;
      if (!cap || !cap.isPluginAvailable || !cap.isPluginAvailable('Haptics')) {
        throw new Error('il plugin Haptics non c\'e\'');
      }
      cap.Plugins.Haptics.impact({ style: 'MEDIUM' });
    }
  };

  document.addEventListener('click', function (event) {
    var button = event.target.closest ? event.target.closest('[data-strategy]') : null;
    if (!button) {
      return;
    }
    var name = button.getAttribute('data-strategy');
    try {
      strategies[name]();
      say(name + ': eseguito (trusted=' + event.isTrusted + ')');
    } catch (error) {
      say(name + ': ' + error.message);
    }
  });
})();
