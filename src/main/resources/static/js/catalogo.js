/* ---------------------------------------------------------------------------
 * Il catalogo con i filtri (25/11).
 *
 * Luca, 24/11: «Potremmo mettere un filtro a tendina [...] oltre a quello col nome [...] Sennò diventano tanti da
 * scorrere»; il 25/11, sul mock: «Filtri adesso». Il foglio (fragments/catalog-sheet.html) arriva dal server quando lo si
 * apre, con tutte le righe e le loro voci nei data-*: qui si filtra, si conta e si sceglie sul telefono, senza una
 * richiesta a ogni tocco.
 *
 * LE REGOLE, in funzioni pure qui sotto (provate in mobile/tests/catalogo.test.mjs):
 *  - la ricerca e' quella del menu a tendina: un nome che comincia cosi', o ogni parola all'inizio di una parola di un
 *    nome, di un sinonimo o di una parola di ricerca, in tutte e due le lingue (le chiavi le normalizza il server);
 *  - dentro un filtro le voci si sommano (Petto o Schiena), fra filtri diversi si restringe (Petto e Manubri);
 *  - il numero accanto a una voce conta gli altri filtri e la ricerca, non il suo: scegliere «Manubri» non spegne
 *    «Kettlebell», e una voce che a zero non porterebbe niente si spegne.
 *
 * CHI APRE IL FOGLIO, e riceve la scelta: un comando con data-catalog-open (l'indirizzo del foglio). Un comando dentro a un
 * modulo con data-catalog-adds (il «+» della scheda) riceve gli id come campi catalogId, o il nome scritto come name, e
 * il modulo parte; un comando con data-catalog-for (i cursori accanto a un nome) scrive la scelta in quel campo, come una
 * scelta del menu a tendina; il «+» della creazione guidata (data-catalog-cards) ne fa le carte, nel browser. Senza script il comando fa quello di sempre: il «+» crea «Nuovo esercizio», e il nome si
 * scrive a mano.
 * ------------------------------------------------------------------------- */
(function () {
  "use strict";

  /* La stessa regola di ExerciseCatalog.normalize: senza accenti, minuscolo, uno spazio al posto di tutto quello che non e'
     una lettera o una cifra. */
  function normalizza(testo) {
    return String(testo || '').normalize('NFD').replace(/\p{M}/gu, '').toLowerCase()
      .replace(/[^a-z0-9]+/g, ' ').trim();
  }

  /* Se le chiavi di una riga rispondono a quello che si e' scritto: una chiave che comincia cosi', o ogni parola scritta
     all'inizio di una parola della chiave. Niente scritto: tutte. */
  function trova(chiavi, scritto) {
    var cercato = normalizza(scritto);
    if (!cercato) return true;
    var parole = cercato.split(' ');
    return chiavi.some(function (chiave) {
      if (chiave.indexOf(cercato) === 0) return true;
      var sue = chiave.split(' ');
      return parole.every(function (parola) {
        return sue.some(function (sua) { return sua.indexOf(parola) === 0; });
      });
    });
  }

  /* Se una riga passa i filtri scelti, tranne quello da saltare: dentro un filtro basta una voce, fra filtri tutte. */
  function passa(riga, scelti, salta) {
    return Object.keys(scelti).every(function (filtro) {
      var voci = scelti[filtro];
      if (filtro === salta || !voci.length) return true;
      var sue = riga[filtro];
      return voci.some(function (voce) { return sue.indexOf(voce) >= 0; });
    });
  }

  /* Le righe che si vedono: la ricerca e tutti i filtri. */
  function visibili(righe, scelti, scritto) {
    return righe.map(function (riga) { return trova(riga.chiavi, scritto) && passa(riga, scelti, null); });
  }

  /* Quante righe porterebbe ogni voce di un filtro: con la ricerca e gli altri filtri, senza il suo. */
  function conti(righe, scelti, scritto, filtro) {
    var conto = {};
    righe.forEach(function (riga) {
      if (!trova(riga.chiavi, scritto) || !passa(riga, scelti, filtro)) return;
      riga[filtro].forEach(function (voce) { conto[voce] = (conto[voce] || 0) + 1; });
    });
    return conto;
  }

  /* Una frase del server con il suo segnaposto: %N% per un numero, %s per un nome. */
  function frase(modello, valore) {
    return String(modello || '').replace('%N%', String(valore)).replace('%s', String(valore));
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = { normalizza: normalizza, trova: trova, passa: passa, visibili: visibili, conti: conti, frase: frase };
    return;
  }

  var FILTRI = ['zone', 'tool', 'kind'];
  var apertoDa = null;

  /* ---------- aprire ---------- */

  document.addEventListener('click', function (event) {
    var comando = event.target.closest && event.target.closest('[data-catalog-open]');
    var posto = document.getElementById('trend-slot');
    if (!comando || !posto || !window.htmx) return;
    event.preventDefault();
    event.stopPropagation();
    apertoDa = comando;
    window.htmx.ajax('GET', comando.getAttribute('data-catalog-open'), { target: posto, swap: 'innerHTML' });
  }, true);

  /* ---------- il foglio arrivato ---------- */

  function righeDi(elenco) {
    return Array.prototype.map.call(elenco.querySelectorAll('.catalog-row'), function (el) {
      return {
        el: el,
        zone: (el.getAttribute('data-zones') || '').split(' ').filter(Boolean),
        tool: [el.getAttribute('data-tool')],
        kind: [el.getAttribute('data-kind')],
        chiavi: (el.getAttribute('data-keys') || '').split('|').filter(Boolean)
      };
    });
  }

  function statoDi(browser) {
    if (!browser.catalogo) browser.catalogo = { righe: righeDi(browser) };
    return browser.catalogo;
  }

  function scelti(browser) {
    var voci = { zone: [], tool: [], kind: [] };
    browser.querySelectorAll('[data-catalog-option]:checked').forEach(function (casella) {
      voci[casella.getAttribute('data-catalog-option')].push(casella.value);
    });
    return voci;
  }

  function scritto(browser) {
    var campo = browser.querySelector('[data-catalog-search]');
    return campo ? campo.value : '';
  }

  function nomeDellaVoce(browser, filtro, voce) {
    var casella = browser.querySelector('[data-catalog-option="' + filtro + '"][value="' + voce + '"]');
    var nome = casella && casella.parentNode.querySelector('.catalog-entry-name');
    return nome ? nome.textContent : voce;
  }

  function aggiorna(browser) {
    var stato = statoDi(browser);
    var voci = scelti(browser);
    var testo = scritto(browser);
    var mostra = visibili(stato.righe, voci, testo);
    var quante = 0;
    stato.righe.forEach(function (riga, i) {
      riga.el.hidden = !mostra[i];
      if (mostra[i]) quante += 1;
    });

    var conto = browser.querySelector('[data-catalog-count]');
    if (conto) {
      // A zero lo dice la frase del vuoto, qui sotto: «0 esercizi · i più usati prima» non vuol dire niente.
      conto.hidden = quante === 0;
      conto.textContent = frase(browser.getAttribute(quante === 1 ? 'data-count-one' : 'data-count-many'), quante);
    }

    FILTRI.forEach(function (filtro) {
      var numeri = conti(stato.righe, voci, testo, filtro);
      browser.querySelectorAll('[data-catalog-option="' + filtro + '"]').forEach(function (casella) {
        var n = numeri[casella.value] || 0;
        var pastiglia = casella.parentNode;
        pastiglia.querySelector('[data-catalog-option-count]').textContent = String(n);
        pastiglia.classList.toggle('is-empty', n === 0 && !casella.checked);
      });
      var pastiglia = browser.querySelector('[data-catalog-filter="' + filtro + '"]');
      if (pastiglia) {
        var segno = pastiglia.querySelector('[data-catalog-filter-count]');
        segno.textContent = String(voci[filtro].length);
        segno.hidden = voci[filtro].length === 0;
        pastiglia.classList.toggle('is-active', voci[filtro].length > 0);
      }
    });
    browser.querySelectorAll('[data-catalog-show]').forEach(function (bottone) {
      bottone.textContent = frase(browser.getAttribute(quante === 1 ? 'data-show-one' : 'data-show-many'), quante);
    });

    disegnaIScelti(browser, voci);

    var vuoto = browser.querySelector('[data-catalog-empty]');
    if (vuoto) {
      vuoto.hidden = quante > 0;
      var perNome = vuoto.querySelector('[data-catalog-by-name]');
      var nome = testo.trim();
      if (perNome) {
        perNome.hidden = !nome;
        perNome.textContent = frase(perNome.getAttribute('data-label'), nome);
      }
    }
    aggiornaIlComando(browser);
  }

  /* I filtri scelti sotto alle pastiglie, ognuno con la sua X, e «Azzera». La pastiglia la clona dallo stampo del server. */
  function disegnaIScelti(browser, voci) {
    var posto = browser.querySelector('[data-catalog-chosen]');
    var stampo = browser.querySelector('[data-catalog-chip-template]');
    if (!posto || !stampo) return;
    posto.querySelectorAll('[data-catalog-unpick]').forEach(function (vecchia) { vecchia.remove(); });
    var azzera = posto.querySelector('[data-catalog-clear]');
    var tante = 0;
    FILTRI.forEach(function (filtro) {
      voci[filtro].forEach(function (voce) {
        var pastiglia = stampo.content.firstElementChild.cloneNode(true);
        var nome = nomeDellaVoce(browser, filtro, voce);
        pastiglia.setAttribute('data-catalog-unpick', filtro + ':' + voce);
        pastiglia.setAttribute('aria-label', frase(browser.getAttribute('data-remove'), nome));
        pastiglia.querySelector('[data-catalog-chip-name]').textContent = nome;
        posto.insertBefore(pastiglia, azzera);
        tante += 1;
      });
    });
    posto.hidden = tante === 0;
  }

  /* Il comando in fondo: «Aggiungi 2 esercizi» con le caselle, «Scegli» con un pallino; spento senza una scelta. */
  function aggiornaIlComando(browser) {
    var foglio = browser.closest('[data-catalog-sheet]');
    var comando = foglio && foglio.querySelector('[data-catalog-done]');
    if (!comando) return;
    var quante = browser.querySelectorAll('.catalog-row input:checked').length;
    comando.disabled = quante === 0;
    if (comando.hasAttribute('data-many')) {
      comando.textContent = quante === 0 ? comando.getAttribute('data-none')
        : frase(comando.getAttribute(quante === 1 ? 'data-one' : 'data-many'), quante);
    }
  }

  function apriLaTendina(browser, filtro) {
    browser.querySelectorAll('[data-catalog-filter]').forEach(function (pastiglia) {
      var questa = pastiglia.getAttribute('data-catalog-filter') === filtro && pastiglia.getAttribute('aria-expanded') !== 'true';
      pastiglia.setAttribute('aria-expanded', questa ? 'true' : 'false');
      pastiglia.classList.toggle('is-open', questa);
    });
    browser.querySelectorAll('[data-catalog-panel]').forEach(function (tendina) {
      tendina.hidden = tendina.getAttribute('data-catalog-panel') !== filtro
        || browser.querySelector('[data-catalog-filter="' + filtro + '"]').getAttribute('aria-expanded') !== 'true';
    });
  }

  document.body.addEventListener('htmx:afterSwap', function (event) {
    if (!event.target || event.target.id !== 'trend-slot') return;
    // Anche «Sostituisci», che ha il catalogo sotto ai simili, con la zona e il tipo gia' scelti dal server.
    event.target.querySelectorAll('[data-catalog-browser]').forEach(aggiorna);
    var foglio = event.target.querySelector('[data-catalog-sheet]');
    if (!foglio) return;
    var occhiello = foglio.querySelector('[data-catalog-eyebrow]');
    if (occhiello && apertoDa && apertoDa.getAttribute('data-catalog-eyebrow')) {
      occhiello.textContent = apertoDa.getAttribute('data-catalog-eyebrow');
    }
    foglio.catalogoDi = apertoDa;
  });

  // Un foglio che il server manda aperto con la pagina («Sostituisci» senza lo script dell'apertura, ?sostituisci=):
  // le righe si filtrano anche li'.
  document.querySelectorAll('[data-catalog-browser]').forEach(aggiorna);

  /* ---------- i gesti nel foglio ---------- */

  document.addEventListener('input', function (event) {
    var campo = event.target.closest && event.target.closest('[data-catalog-search]');
    if (campo) aggiorna(campo.closest('[data-catalog-browser]'));
  });

  document.addEventListener('change', function (event) {
    var browser = event.target.closest && event.target.closest('[data-catalog-browser]');
    if (!browser) return;
    if (event.target.matches('[data-catalog-option]')) aggiorna(browser);
    else if (event.target.closest('.catalog-row')) aggiornaIlComando(browser);
  });

  document.addEventListener('keydown', function (event) {
    // Invio nella ricerca non chiude il foglio: il modulo e' method="dialog", e il primo bottone sarebbe «Aggiungi».
    if (event.key === 'Enter' && event.target.matches && event.target.matches('[data-catalog-search]')) {
      event.preventDefault();
    }
  });

  document.addEventListener('click', function (event) {
    if (!event.target.closest) return;
    var browser = event.target.closest('[data-catalog-browser]');
    if (!browser) return;
    var pastiglia = event.target.closest('[data-catalog-filter]');
    if (pastiglia) {
      apriLaTendina(browser, pastiglia.getAttribute('data-catalog-filter'));
      return;
    }
    if (event.target.closest('[data-catalog-show]')) {
      apriLaTendina(browser, null);
      var conto = browser.querySelector('[data-catalog-count]');
      if (conto) conto.scrollIntoView({ block: 'start', behavior: 'instant' });
      return;
    }
    var togli = event.target.closest('[data-catalog-unpick]');
    if (togli) {
      var pezzi = togli.getAttribute('data-catalog-unpick').split(':');
      var casella = browser.querySelector('[data-catalog-option="' + pezzi[0] + '"][value="' + pezzi[1] + '"]');
      if (casella) casella.checked = false;
      aggiorna(browser);
      return;
    }
    if (event.target.closest('[data-catalog-clear]')) {
      browser.querySelectorAll('[data-catalog-option]:checked').forEach(function (c) { c.checked = false; });
      aggiorna(browser);
      return;
    }
    if (event.target.closest('[data-catalog-by-name]')) {
      var nome = scritto(browser).trim();
      if (nome) consegna(browser.closest('[data-catalog-sheet]'), [{ id: null, it: nome, en: nome }]);
    }
  });

  /* «Aggiungi» o «Scegli»: il modulo del foglio e' method="dialog", quindi si chiude da se'; prima la scelta parte. */
  document.addEventListener('submit', function (event) {
    var foglio = event.target.closest && event.target.closest('[data-catalog-sheet]');
    if (!foglio) return;
    var scelte = Array.prototype.map.call(foglio.querySelectorAll('.catalog-row input:checked'), function (input) {
      var riga = input.closest('.catalog-row');
      return { id: input.value, it: riga.getAttribute('data-name-it'), en: riga.getAttribute('data-name-en') };
    });
    if (!scelte.length) {
      event.preventDefault();
      return;
    }
    consegna(foglio, scelte, true);
  });

  /* ---------- la scelta a chi ha aperto ---------- */

  function consegna(foglio, scelte, chiudeDaSe) {
    var chi = foglio.catalogoDi;
    if (!chiudeDaSe && typeof foglio.close === 'function') foglio.close();
    if (!chi || !document.contains(chi)) return;
    var modulo = chi.closest('form[data-catalog-adds]');
    if (modulo) {
      modulo.querySelectorAll('[data-catalog-chosen-field]').forEach(function (vecchio) { vecchio.remove(); });
      scelte.forEach(function (scelta) {
        var campo = document.createElement('input');
        campo.type = 'hidden';
        campo.setAttribute('data-catalog-chosen-field', '');
        campo.name = scelta.id ? 'catalogId' : 'name';
        campo.value = scelta.id || scelta.it;
        modulo.appendChild(campo);
      });
      // La pagina va alla prima carta nuova: il click del «+» qui si ferma, e il segno lo mette chi manda il modulo.
      if (typeof window.myonoSegnaNuoveCarte === 'function') window.myonoSegnaNuoveCarte(modulo, scelte.length);
      if (typeof modulo.requestSubmit === 'function') modulo.requestSubmit();
      else modulo.submit();
      return;
    }
    if (chi.hasAttribute('data-catalog-picks')) {
      addPicked(chi, scelte);
      return;
    }
    if (chi.hasAttribute('data-catalog-cards') && typeof window.myonoNuoveCarte === 'function') {
      window.myonoNuoveCarte(chi, scelte);
      return;
    }
    // Il campo che riceve un nome: quello con l'id detto, o vuoto il campo accanto ai cursori (le carte della creazione
    // nascono senza id, dallo stampo).
    var per = chi.getAttribute('data-catalog-for');
    var campo = per ? document.getElementById(per) : chi.parentNode.querySelector('[data-catalog-field]');
    if (campo && typeof window.myonoSceltaDelCatalogo === 'function') {
      var scelta = scelte[0];
      window.myonoSceltaDelCatalogo(campo, { id: scelta.id, it: scelta.it, en: scelta.en, mine: !scelta.id });
      campo.focus({ preventScroll: true });
    }
  }

  /* ---------- gli esercizi scelti per la scheda che scrive Myono (04/12) ---------- */

  /**
   * The picks from the sheet, as rows of the brief: the id in a hidden field, the name beside it (only to show it again
   * after a refusal), the X. An exercise already there is not added twice; a name typed by hand has no id and is left out:
   * the words box is for those. «Only these exercises» shows when there is at least one.
   */
  function addPicked(opener, picks) {
    var box = opener.closest('[data-catalog-picked-box]');
    var list = box && box.querySelector('[data-catalog-picked]');
    var stencil = box && box.querySelector('template[data-catalog-picked-row]');
    if (!list || !stencil) return;
    var english = (document.documentElement.lang || '').indexOf('en') === 0;
    var have = Array.prototype.map.call(list.querySelectorAll('input[name="gymPicked"]'), function (field) {
      return field.value;
    });
    picks.forEach(function (pick) {
      if (!pick.id || have.indexOf(pick.id) >= 0) return;
      have.push(pick.id);
      var name = (english ? pick.en : pick.it) || pick.it || pick.id;
      var row = stencil.content.firstElementChild.cloneNode(true);
      row.querySelector('input[name="gymPicked"]').value = pick.id;
      row.querySelector('input[name="gymPickedNames"]').value = name;
      row.querySelector('.gym-picked-name').textContent = name;
      list.appendChild(row);
    });
    showOnly(box);
  }

  /** The picks of a brief left halfway come back as rows (28/12, steps.js). */
  document.addEventListener('steps:rows', function (event) {
    var box = event.target.querySelector('[data-catalog-picked-box]');
    var ids = event.detail.values.gymPicked || [];
    var names = event.detail.values.gymPickedNames || [];
    if (box) addPicked(box, ids.map(function (id, n) { return { id: id, it: names[n], en: names[n] }; }));
  });

  function showOnly(box) {
    var only = box.querySelector('[data-catalog-picked-only]');
    if (only) only.hidden = !box.querySelector('[data-catalog-picked] li');
  }

  document.addEventListener('click', function (event) {
    var remove = event.target.closest && event.target.closest('[data-catalog-picked-remove]');
    if (!remove) return;
    var box = remove.closest('[data-catalog-picked-box]');
    remove.closest('li').remove();
    if (box) showOnly(box);
  });

})();
