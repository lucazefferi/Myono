/*
 * La cartolina: la foto dell'atleta, i suoi numeri sopra, e niente che esca dal telefono.
 *
 * COSA DISEGNA E COSA NO. Il server manda le parole e le cifre gia' scritte - "10,0 km", "48:23",
 * "4:50/km" - e questo file le dipinge. Non divide, non arrotonda e non converte niente: il passo
 * e' quello misurato, non la distanza diviso il tempo, ed e' una regola che questa applicazione ha
 * gia' pagato una volta (una divisione del genere disse a un atleta di aver corso a 5:11 quando
 * aveva corso a 4:49). Qui dentro l'unico calcolo e' dove cade un pixel.
 *
 * PERCHE' UNA TELA E NON UN PNG DAL SERVER. Perche' la foto non deve arrivare al server. Le
 * fotografie in questa applicazione si leggono e si buttano - le schede scansionate, i piatti, le
 * foto del corpo - e una condivisione che spedisse le foto delle vacanze per scriverci sopra un
 * numero sarebbe la prima eccezione. In piu' una tela costa zero al processo: nessuna immagine da
 * 1080x1920 da comporre e codificare a ogni richiesta, e nessuna cache di immagini da tenere.
 *
 * LE MISURE. Tutte quelle qui sotto sono MISURATE sulla cartolina di riferimento (941x1672) e
 * riportate a 1080x1920 moltiplicando per 1,1477. Dove c'e' un numero, il commento dice da quale
 * misura viene: a occhio la stessa composizione viene ogni volta un po' diversa.
 */
(function () {
  "use strict";

  var slot = document.getElementById("story-slot");
  // Una volta sola per documento. Dal 01/10 la Home arriva anche senza ricaricare (app.js, hybrxPagina), e
  // questo file arriva con lei: caricato due volte, aggancerebbe due volte il foglio. Il contenitore si
  // riprende a ogni apertura, perche' quello della prima Home non c'e' piu'.
  if (!slot || window.hybrxStoria) {
    return;
  }
  window.hybrxStoria = true;

  /* ---- le misure, in un posto solo ---- */
  var G = {
    W: 1080,
    H: 1920,
    MARGIN: 60,

    // Il marchio e' il PNG del marchio, gia' ritagliato al suo inchiostro: niente frazioni da
    // misurare, il riquadro disegnato e' il disegno. Era l'SVG del sito, che ha un margine attorno
    // e un alone suo - "il logo e' diverso", detto guardandolo.
    LOGO_RATIO: 276 / 900,
    // 300 e non 344: "il logo in alto diminuisce un pelo". Un pelo e' un ottavo: abbastanza da
    // lasciare piu' foto, abbastanza poco da restare la firma della cartolina.
    LOGO_W: 300,
    // Il blocco sta piu' vicino all'angolo di quanto stiano i numeri al loro: chiesto due volte,
    // la seconda con una freccia verso il bordo. Quaranta e non sessanta - il margine della riga
    // dei numeri - perche' un marchio appoggiato all'angolo e' una firma, e una firma al centro
    // del margine sembra un elemento che non ha trovato posto.
    LOGO_TOP: 40,
    HEAD_MARGIN: 40,

    // Il claim sta attaccato al marchio, non a mezza spanna: chiesto cosi', e ha ragione - due
    // righe dello stesso blocco separate da quaranta pixel si leggono come due blocchi.
    // La distanza fra il fondo del marchio e la riga del claim, e non la riga stessa: i marchi sono
    // due e alti diversi, e un claim fermo a una y sarebbe attaccato a uno e staccato dall'altro.
    // 25 e non 50: "avvicinalo di piu' al logo, dimezza la distanza". Misurato sulla resa, lo spazio
    // che si VEDE fra l'inchiostro del marchio e la cima delle lettere era 50 px col marchio pulito
    // e 48 col pennello; con 25 e' 25 e 23.
    CLAIM_GAP: 25,
    CLAIM_SIZE: 15,
    CLAIM_TRACK: 4.8,

    // Etichette e cifre: sul riferimento stanno a 1345..1357 e 1374..1422 su 941. Dal 01/10 il blocco - cifre, nome sotto di
    // loro, coppa sotto al nome - e' in fondo, appoggiato sopra al piede (Luca: «sposta tutto il blocco piu' in basso»), e si
    // costruisce dal basso (quote()): le altezze delle cifre qui sono quelle senza nome ne' coppa. Per qualche ora il nome e'
    // stato sopra alle cifre, e Luca l'ha rimesso sotto: «rimetti titolo sotto e info sopra».
    LABEL_BASE: 1759,
    LABEL_SIZE: 20,
    LABEL_TRACK: 6,
    VALUE_BASE: 1825,
    VALUE_SIZE: 60,
    // L'unita' dopo le cifre, «kg» e «km»: piu' piccola, come sul riferimento (DA-FARE §10).
    UNIT_SIZE: 30,
    // I tre centri cadono a 213/471/746 su 941: non sono terzi uguali, e' una riga centrata con
    // le colonne larghe quanto il loro contenuto e 88 px fra l'una e l'altra (104 qui).
    COL_GAP: 104,

    // Il nome dell'allenamento, scritto dall'atleta (Luca, 01/10: «Ripetute, Easy Run, Spalle»), centrato sotto alle cifre,
    // dove stava la frequenza media. Una riga sola: il campo ha un tetto di caratteri, e se la riga
    // non ci sta comunque si stringe, come quella delle cifre.
    // Piu' grande delle cifre, sempre (Luca, 01/10: «il titolo deve essere piu' grande delle info come misura font»): 80
    // contro 60, e col pennello tutti e due un quinto in piu' (PENNELLO_SCALA), 96 contro 72. Era 46, poi 69 - che col pennello
    // restava sotto alle cifre.
    NAME_SIZE: 80,
    // La coppa del record, piccola, sotto al nome (o al suo posto, se il nome non c'e'): era una pastiglia con la frase.
    // PB_GAP e' dalla riga di base del nome alla cima della coppa.
    PB_ICON: 44,
    PB_GAP: 40,
    // Dove finisce il blocco, trenta pixel sopra al piede; e lo spazio fra la riga delle cifre e la cima di quello che sta
    // sotto - il nome o la coppa.
    BLOCK_BOTTOM: 1835,
    STACK_GAP: 44,

    // Il piede sta a filo dell'area sicura in basso, alla stessa distanza dal fondo che ha il marchio dalla cima (LOGO_TOP, 40):
    // la riga di base a 1877 e le gambe delle lettere a 1880 (Luca, 01/10: «margine verticale simmetrico»).
    FOOT_BASE: 1877,
    FOOT_SIZE: 16,
    FOOT_RULE: 73,
    FOOT_GAP: 26,

    // I veli scuri: sono cio' che rende leggibile una scritta bianca su QUALSIASI foto. Il buio
    // sta dove stanno le scritte - ricavato dalla caduta della luminanza mediana della colonna
    // centrale del riferimento, in alto 0,62 a y=0 e in basso 0,90 al piede - ma la CODA e' piu'
    // lunga del riferimento, e di proposito: con 344 e 566 px il velo finiva con uno stacco
    // orizzontale visibile in mezzo alla foto, segnalato come "uno stacco troppo netto". Il buio
    // utile non e' cambiato, si spegne soltanto in molto piu' spazio - che e' l'unica cosa che
    // rende invisibile il bordo di un velo.
    VEIL_TOP_H: 560,
    VEIL_BOTTOM_H: 820,

    // Il neon sta NEGLI ANGOLI, non sui fianchi: sul riferimento il bordo sinistro e' magenta a
    // y=0 e a y=1620 e non ha nessuna tinta in mezzo. Ellissi molto piu' alte che larghe -
    // orizzontalmente il valore si dimezza in ~45 px, verticalmente in ~110.
    // Le cifre a pennello: un quinto piu' grandi di quelle pulite, e assottigliate. Knewave ha un
    // peso solo, e allo stesso corpo le sue cifre venivano i quattro quinti del riferimento.
    PENNELLO_SCALA: 1.2,
    // "Un pelo piu' sottile: cosi' e' molto spesso, pesante, ingombrante e poco leggibile." Il
    // bordo che si toglie a ogni tratto, in frazione del corpo: 1,8% e' 1,3 px su 72. Messi in fila
    // 0 - 1,8 - 2,8 - 3,2%, la scelta e' stata dell'atleta guardandoli: "erosione 1,8, 72 px". Lo
    // 0, l'8 e il 9 riaprono il loro buco e il pennello resta pieno.
    PENNELLO_EROSIONE: 0.018,

    // Piu' larghe e piu' tenui dal 29/09: «la maschera ha i colori agli angoli troppo netti [...] amalgamando meglio le
    // transizioni di colori e sfumando meglio i colori». Larghe 300 e piene a 0,92 nell'angolo erano una striscia di
    // colore pieno lungo il bordo, che finiva presto; adesso il colore parte piu' basso e si spegne in piu' spazio, sempre
    // negli angoli - a meta' del fianco non arriva.
    GLOW_W: 520,
    GLOW_TOP_H: 820,
    GLOW_BOTTOM_H: 720
  };

  var VEIL = "4, 7, 20";
  /*
   * Con le scritte nere il velo diventa chiaro, e non e' un dettaglio: nero su un velo scuro e'
   * nero su nero, cioe' una cartolina senza numeri. Il velo esiste per rendere leggibili le
   * scritte su QUALSIASI foto, e quale velo lo decide il colore delle scritte, non la foto.
   */
  var VEIL_CHIARO = "242, 243, 248";
  var NERO = "11, 12, 20";

  /*
   * IL GRADIENTE DELLE SCRITTE E' QUELLO DEL MARCHIO, colore per colore.
   *
   * "I colori del font in magenta-ciano devono essere identici a quelli del logo, stesso codice
   * colore." Erano due tappe, MAGENTA e CIANO, e il marchio non e' fatto cosi': passa per un magenta
   * piu' freddo, poi per un viola e un azzurro prima di arrivare al ciano - e i due marchi non
   * passano per gli stessi. Quindi cinque tappe per marchio, misurate sui file: la mediana dei pixel
   * pieni della parola "Hybrx" (senza l'anello, che ha una sfumatura sua, e senza il sottolineato)
   * a 0, 1/4, 1/2, 3/4 e alla fine della sua larghezza. Le scritte prendono quelle del marchio che
   * hanno accanto. TheStoryTextWearsTheLogoColoursTest le rimisura sui PNG e le confronta con queste:
   * se il marchio cambia file, questi numeri devono cambiare con lui.
   */
  var GRADIENTE_PULITO = ["255, 3, 159", "255, 32, 197", "240, 62, 255", "163, 117, 255", "72, 225, 255"];
  var GRADIENTE_PENNELLO = ["255, 1, 188", "255, 6, 253", "171, 112, 255", "3, 224, 255", "4, 252, 255"];
  var MAGENTA = "245, 59, 240";
  var CIANO = "43, 217, 240";
  /*
   * VOMER GREEN, la quarta tinta (Luca, 01/10): dal verde al blu del tema neon dell'applicazione, gli stessi due codici
   * (#39ff14, #2d7bff), per il marchio e per le scritte, con i due caratteri. Cinque tappe come gli altri gradienti, fatte
   * scorrere in linea fra i due colori.
   */
  var GRADIENTE_VERDE = ["57, 255, 20", "54, 225, 79", "51, 189, 138", "48, 156, 197", "45, 123, 255"];

  /*
   * Le due maschere (Luca, 01/10): «aloni», quella di sempre - i veli, gli aloni d'angolo, il marchio con il cerchio e il
   * claim - e «trasparente»: la foto e basta, senza veli ne' aloni di nessun colore, il marchio solo con la parola «Hybrx»,
   * senza cerchio e senza claim, e una vignettatura. Si passa dall'una all'altra toccando un fianco della cartolina.
   */
  var MASCHERE = ["aloni", "trasparente"];
  var maschera = "aloni";
  /*
   * Le informazioni e il titolo si spostano col dito (Luca, 01/10: «e' possibile rendere informazioni e titolo spostabili […]
   * come con i testi nelle storie IG?», e poi «basta spostarle toccando normalmente»). Due pezzi, ognuno col suo scarto dal
   * posto in cui il blocco lo mette, in pixel della tela: le cifre, e il nome con la coppa sotto. Ripartono da zero a ogni
   * foglio aperto, e non vanno da nessuna parte: come la foto, restano su questo telefono.
   */
  var spostamenti = { info: { x: 0, y: 0 }, titolo: { x: 0, y: 0 } };
  /* Dove sta ogni pezzo, senza scarto: lo scrivono numeri() e titoloECoppa() a ogni disegno, e lo legge il dito. */
  var scatole = { info: null, titolo: null };
  /* Un trascinamento appena finito: il clic che il browser manda subito dopo non deve cambiare la maschera. */
  var appenaTrascinato = false;
  var parola = null;
  var parolaPennello = null;
  /* La coppa del record, dal set di icone dell'applicazione: stesso disegno, in un box 0..24. */
  var COPPA = "M8 21h8M12 17v4M7 4h10v5a5 5 0 0 1-10 0V4Z M7 6H5a2 2 0 0 0 0 4h2M17 6h2a2 2 0 0 1 0 4h-2";

  var sheet;
  var canvas;
  var ctx;
  var logo = null;
  /*
   * Il marchio a pennello, e le sue tinte.
   *
   * "Se cambio stile di font deve cambiare anche il logo, e usare questo con le varianti uguali di
   * colore del font." Il pennello ha il suo marchio - lo stesso gesto delle cifre - e prende lo
   * stesso inchiostro delle scritte: com'e' con il gradiente, tinto di bianco o di nero con gli
   * altri due. Le tinte si fanno qui una volta sola e si tengono: sono due tele da 760 px, non
   * altri due file da scaricare e da tenere uguali al primo.
   */
  var logoPennello = null;
  var tinteLogo = {};
  /* Vero solo se il marchio non e' arrivato: allora la cartolina non si disegna affatto. */
  var senzaMarchio = false;
  var photo = null;
  var posizione = "destra";
  /*
   * Le altre due scelte della cartolina: il carattere e il colore delle scritte.
   *
   * "Le maschere devono poter essere scelte sia coi due font che con colori delle scritte:
   * bianco, nero, gradiente magenta-ciano" - e "mostrando stesse informazioni". Quindi nessuna
   * delle due tocca COSA c'e' scritto, che resta deciso dal server: cambiano solo come si dipinge.
   */
  var carattereScelto = "pulito";
  var inchiostro = "bianco";
  /*
   * E il colore del marchio, separato da quello delle scritte: "sdoppia la selezione del colore,
   * una sceglie il colore delle scritte, l'altra il colore del logo". Parte dal gradiente, che e' il
   * marchio com'e'; bianco e nero sono tinte fatte qui, per tutti e due i marchi.
   */
  var inchiostroMarchio = "gradiente";

  /*
   * Il foglio arriva da HTMX, quindi si aggancia a ogni scambio dentro il suo contenitore e non
   * una volta sola al caricamento. Il controllo sul bersaglio c'e' perche' in questa pagina ci
   * sono altri scambi - la lista che si accorcia quando si elimina un allenamento - e agganciarsi
   * a tutti significherebbe rifare questo lavoro a ogni cancellazione.
   */
  document.body.addEventListener("htmx:afterSwap", function (event) {
    if (event.target && event.target.id === "story-slot") {
      slot = event.target;
      apri();
    }
  });

  function apri() {
    sheet = slot.querySelector("[data-story]");
    if (!sheet) {
      return;
    }
    canvas = sheet.querySelector("[data-story-canvas]");
    ctx = canvas.getContext("2d");
    photo = null;
    // Quale maschera e' accesa lo dice il markup, non questo file: il foglio arriva gia' con una
    // scelta, e ripartire da un valore scritto qui significa disegnare una variante diversa da
    // quella che ha il pallino - cosa che si vede solo guardando l'immagine.
    var acceso = sheet.querySelector("[data-story-mask]:checked");
    posizione = acceso ? acceso.value : "destra";
    var font = sheet.querySelector("[data-story-font]:checked");
    carattereScelto = font ? font.value : "pulito";
    var tinta = sheet.querySelector("[data-story-ink]:checked");
    inchiostro = tinta ? tinta.value : "bianco";
    var tintaMarchio = sheet.querySelector("[data-story-logo-ink]:checked");
    inchiostroMarchio = tintaMarchio ? tintaMarchio.value : "gradiente";

    sheet.querySelectorAll("[data-story-mask]").forEach(function (input) {
      input.addEventListener("change", function () {
        posizione = input.value;
        disegna();
      });
    });
    sheet.querySelectorAll("[data-story-font]").forEach(function (input) {
      input.addEventListener("change", function () {
        carattereScelto = input.value;
        disegna();
      });
    });
    sheet.querySelectorAll("[data-story-ink]").forEach(function (input) {
      input.addEventListener("change", function () {
        inchiostro = input.value;
        disegna();
      });
    });
    sheet.querySelectorAll("[data-story-logo-ink]").forEach(function (input) {
      input.addEventListener("change", function () {
        inchiostroMarchio = input.value;
        disegna();
      });
    });
    maschera = "aloni";
    spostamenti = { info: { x: 0, y: 0 }, titolo: { x: 0, y: 0 } };
    var nome = sheet.querySelector("[data-story-name]");
    if (nome) {
      nome.addEventListener("input", disegna);
    }
    tocco(sheet.querySelector(".story-frame"));
    trascina(sheet.querySelector(".story-frame"));
    sheet.querySelector("[data-story-photo]").addEventListener("change", scegliFoto);
    sheet.querySelector("[data-story-close]").addEventListener("click", chiudi);
    sheet.querySelector("[data-story-save]").addEventListener("click", salva);

    var condividi = sheet.querySelector("[data-story-share]");
    // Solo dove esiste davvero: su un portatile navigator.share o non c'e' o non accetta file, e
    // un bottone che non fa niente e' peggio di un bottone che non c'e'.
    if (navigator.canShare && navigator.canShare({ files: [nuovoFile(new Blob())] })) {
      condividi.hidden = false;
      condividi.addEventListener("click", condividiNativo);
    }

    // Esc chiude la finestra da solo, e senza questo il foglio resterebbe nel DOM: la prossima
    // condivisione ne troverebbe due, e aggancerebbe i comandi a quello vecchio.
    sheet.addEventListener("close", function () { slot.innerHTML = ""; });
    if (typeof sheet.showModal === "function") {
      sheet.showModal();
    }
    pronti().then(disegna);
  }

  function chiudi() {
    if (sheet.open) {
      sheet.close();
      return;
    }
    slot.innerHTML = "";
  }

  /*
   * Il marchio e i caratteri, prima di disegnare.
   *
   * document.fonts.load va chiamato per ogni peso: la tela non aspetta il carattere come fa il
   * testo di una pagina, disegna con quello che c'e' in quel momento - e quello che c'e' prima
   * che Poppins arrivi e' il carattere di sistema, che salta dentro l'immagine senza che niente
   * segnali l'errore.
   */
  function pronti() {
    // Anche i due del pennello, sempre e non solo quando sono scelti: si cambia carattere dopo
    // aver aperto il foglio, e un ridisegno che trova il carattere non ancora arrivato dipinge con
    // quello di sistema senza dirlo.
    var caratteri = ["400 16px Poppins", "500 20px Poppins", "600 20px Poppins", "700 60px Poppins",
                     "400 60px Knewave", "italic 700 20px Kanit"];
    var attese = caratteri.map(function (f) {
      return document.fonts ? document.fonts.load(f) : Promise.resolve();
    });
    attese.push(carica(sheet.dataset.logoBrush, function (img) { logoPennello = img; },
                       function () { return logoPennello; }));
    attese.push(carica(sheet.dataset.wordmark, function (img) { parola = img; }, function () { return parola; }));
    attese.push(carica(sheet.dataset.wordmarkBrush, function (img) { parolaPennello = img; },
                       function () { return parolaPennello; }));
    attese.push(new Promise(function (risolvi) {
      if (logo) {
        risolvi();
        return;
      }
      var img = new Image();
      img.addEventListener("load", function () {
        logo = img;
        risolvi();
      });
      /*
       * SENZA MARCHIO NON SI DISEGNA NIENTE, e prima si disegnava lo stesso.
       *
       * Sembrava la scelta gentile - meglio una foto con i numeri che niente - ed era la scelta
       * sbagliata: quella cartolina finisce nella storia di qualcun altro, ed e' l'unico posto in
       * cui questa applicazione si presenta a chi non la conosce. "La maschera DEVE TASSATIVAMENTE
       * avere questo logo SEMPRE". Un ripiego silenzioso e' esattamente il modo in cui un "sempre"
       * diventa un "quasi sempre" senza che nessuno se ne accorga: il marchio e' una risorsa di
       * questa origine, quindi se non arriva c'e' un guasto, e un guasto si dice.
       */
      img.addEventListener("error", function () {
        senzaMarchio = true;
        risolvi();
      });
      img.src = sheet.dataset.logo;
    }));
    return Promise.all(attese);
  }

  /*
   * Un marchio, con la stessa regola dell'altro: se non arriva la cartolina non si disegna. Tutti e
   * due si aspettano sempre, anche quello non scelto - si cambia carattere dopo aver aperto il
   * foglio, e scoprire allora che il secondo marchio non c'e' vorrebbe dire una cartolina gia'
   * disegnata che all'improvviso non ha piu' il nome.
   */
  function carica(indirizzo, tieni, gia) {
    return new Promise(function (risolvi) {
      if (gia()) {
        risolvi();
        return;
      }
      var img = new Image();
      img.addEventListener("load", function () {
        tieni(img);
        risolvi();
      });
      img.addEventListener("error", function () {
        senzaMarchio = true;
        risolvi();
      });
      img.src = indirizzo;
    });
  }

  /*
   * Il marchio da disegnare: quale lo dice il carattere, di che colore lo dice la sua scelta.
   *
   * Il carattere pulito ha il marchio approvato, il pennello il marchio a pennello. Il colore e' una
   * scelta a parte da quello delle scritte, e vale per tutti e due: col gradiente il marchio e'
   * com'e', con bianco e nero e' tinto. Le tinte si fanno una volta e si tengono per coppia.
   */
  function marchioScelto() {
    var pennello = carattereScelto === "pennello";
    var trasparente = maschera === "trasparente";
    var base = trasparente ? (pennello ? parolaPennello : parola) : (pennello ? logoPennello : logo);
    if (!base || inchiostroMarchio === "gradiente") {
      return base;
    }
    var chiave = (trasparente ? "parola-" : "") + (pennello ? "pennello-" : "pulito-") + inchiostroMarchio;
    if (inchiostroMarchio === "verde") {
      if (!tinteLogo[chiave]) {
        tinteLogo[chiave] = tingiSfumato(base, GRADIENTE_VERDE);
      }
      return tinteLogo[chiave];
    }
    if (!tinteLogo[chiave]) {
      // L'alone si toglie solo al pennello in nero: e' luce su fondo nero, e un alone scuro attorno
      // a lettere scure si legge come sbavatura. Il marchio pulito un alone non ce l'ha, e una
      // soglia sull'opacita' gli mangerebbe l'antialiasing dei bordi.
      tinteLogo[chiave] = tingi(base, inchiostroMarchio === "nero" ? NERO : "255, 255, 255",
                                pennello && inchiostroMarchio === "nero");
    }
    return tinteLogo[chiave];
  }

  /*
   * Il marchio tinto di un colore solo, con la sua trasparenza.
   *
   * source-in tiene la forma e cambia il colore. Il nero in piu' perde il bagliore: il marchio a
   * pennello e' luce su fondo nero, e un alone scuro attorno a lettere scure su un velo chiaro si
   * legge come sbavatura, non come neon. La soglia sull'opacita' tiene il tratto e lascia cadere
   * l'alone.
   */
  function tingi(img, colore, senzaAlone) {
    var tela = document.createElement("canvas");
    tela.width = img.naturalWidth;
    tela.height = img.naturalHeight;
    var c = tela.getContext("2d");
    c.drawImage(img, 0, 0);
    if (senzaAlone) {
      var dati = c.getImageData(0, 0, tela.width, tela.height);
      for (var i = 3; i < dati.data.length; i += 4) {
        var a = dati.data[i] / 255;
        dati.data[i] = Math.round(Math.max(0, Math.min(1, (a - 0.35) / 0.4)) * 255);
      }
      c.putImageData(dati, 0, 0);
    }
    c.globalCompositeOperation = "source-in";
    c.fillStyle = "rgb(" + colore + ")";
    c.fillRect(0, 0, tela.width, tela.height);
    return tela;
  }

  /* Il marchio tinto con un gradiente da sinistra a destra, come il marchio com'e': la stessa forma, Vomer Green. */
  function tingiSfumato(img, tappeColore) {
    var tela = document.createElement("canvas");
    tela.width = img.naturalWidth;
    tela.height = img.naturalHeight;
    var c = tela.getContext("2d");
    c.drawImage(img, 0, 0);
    c.globalCompositeOperation = "source-in";
    var sfumatura = c.createLinearGradient(0, 0, tela.width, 0);
    tappeColore.forEach(function (rgb, i) {
      sfumatura.addColorStop(i / (tappeColore.length - 1), "rgb(" + rgb + ")");
    });
    c.fillStyle = sfumatura;
    c.fillRect(0, 0, tela.width, tela.height);
    return tela;
  }

  /*
   * Toccare un fianco della cartolina cambia maschera: il terzo di sinistra la precedente, quello di destra la successiva, in
   * giro. Era uno strisciare (01/10, mattina) e Luca l'ha tolto il pomeriggio stesso: *«rimuovi completamente la gesture di
   * swipe […] tap a sinistra apre la maschera precedente, tap a destra la successiva, zone di tap ampie»*. Un terzo della
   * cornice per lato e' tutta la fascia, ben oltre i 44 punti; il terzo in mezzo e' del «+» che sceglie la foto. Le due mani e
   * la frase stanno sopra alla tela, nel foglio, e non dentro: quello che sta sulla tela finisce nell'immagine salvata.
   */
  function tocco(cornice) {
    if (!cornice) {
      return;
    }
    cornice.addEventListener("click", function (event) {
      if (appenaTrascinato) {
        appenaTrascinato = false;
        return;
      }
      var r = cornice.getBoundingClientRect();
      var dove = (event.clientX - r.left) / r.width;
      if (dove > 1 / 3 && dove < 2 / 3) {
        return;
      }
      var i = MASCHERE.indexOf(maschera);
      maschera = MASCHERE[(i + (dove >= 2 / 3 ? 1 : MASCHERE.length - 1)) % MASCHERE.length];
      cornice.dataset.maschera = maschera;
      disegna();
    });
  }

  /*
   * Trascinare un pezzo: si tocca dentro alle informazioni o al titolo e si sposta, senza aspettare. Sotto i sei punti di
   * movimento non e' un trascinamento, e' un tocco, che resta quello dei fianchi (tocco). Il pezzo resta dentro la cartolina e
   * si aggancia al centro quando ci passa vicino, come nelle storie. Col dito il gesto si prende con i touch e non con i
   * pointer: e' l'unico modo di fermare lo scorrimento della pagina SOLO quando il dito e' partito su un pezzo (preventDefault
   * sul primo touchmove); un touch-action sulla cornice lo fermerebbe ovunque, anche per chi vuole solo scorrere il foglio.
   */
  function trascina(cornice) {
    if (!cornice) {
      return;
    }
    var preso = null;

    function punto(clientX, clientY) {
      var r = canvas.getBoundingClientRect();
      var scala = G.W / r.width;
      return { x: (clientX - r.left) * scala, y: (clientY - r.top) * scala, scala: scala };
    }

    function pezzoSotto(p) {
      var nomi = ["titolo", "info"];
      for (var i = 0; i < nomi.length; i++) {
        var s = scatole[nomi[i]];
        var o = spostamenti[nomi[i]];
        var aria = 24;
        if (s && p.x >= s.x + o.x - aria && p.x <= s.x + s.w + o.x + aria
            && p.y >= s.y + o.y - aria && p.y <= s.y + s.h + o.y + aria) {
          return nomi[i];
        }
      }
      return null;
    }

    function inizia(clientX, clientY) {
      var p = punto(clientX, clientY);
      var nome = pezzoSotto(p);
      if (!nome) {
        return false;
      }
      preso = { nome: nome, da: p, o: { x: spostamenti[nome].x, y: spostamenti[nome].y }, mosso: false };
      return true;
    }

    function muovi(clientX, clientY) {
      if (!preso) {
        return false;
      }
      var p = punto(clientX, clientY);
      var dx = p.x - preso.da.x;
      var dy = p.y - preso.da.y;
      if (!preso.mosso && Math.hypot(dx, dy) < 6 * p.scala) {
        return false;
      }
      preso.mosso = true;
      var s = scatole[preso.nome];
      var bordo = 24;
      var x = Math.max(bordo - s.x, Math.min(G.W - bordo - s.x - s.w, preso.o.x + dx));
      var y = Math.max(bordo - s.y, Math.min(G.H - bordo - s.y - s.h, preso.o.y + dy));
      // Il centro attira: a meno di venti pixel dalla mezzeria il pezzo ci si mette sopra.
      if (Math.abs(s.x + s.w / 2 + x - G.W / 2) < 20) {
        x = G.W / 2 - s.x - s.w / 2;
      }
      spostamenti[preso.nome] = { x: x, y: y };
      disegna();
      return true;
    }

    function lascia() {
      if (preso && preso.mosso) {
        appenaTrascinato = true;
        // Se il clic non arriva (il dito e' uscito dalla cornice), il segno non deve mangiarsi il tocco dopo.
        setTimeout(function () { appenaTrascinato = false; }, 400);
      }
      preso = null;
    }

    cornice.addEventListener("touchstart", function (e) {
      if (e.touches.length === 1) {
        inizia(e.touches[0].clientX, e.touches[0].clientY);
      }
    }, { passive: true });
    cornice.addEventListener("touchmove", function (e) {
      if (preso && e.touches.length === 1) {
        // Partito su un pezzo: la pagina non scorre, anche sotto la soglia, o il primo movimento se lo prende lei.
        if (e.cancelable) {
          e.preventDefault();
        }
        muovi(e.touches[0].clientX, e.touches[0].clientY);
      }
    }, { passive: false });
    cornice.addEventListener("touchend", lascia);
    cornice.addEventListener("touchcancel", function () { preso = null; });

    cornice.addEventListener("mousedown", function (e) {
      if (e.button === 0 && inizia(e.clientX, e.clientY)) {
        e.preventDefault();
      }
    });
    window.addEventListener("mousemove", function (e) {
      if (preso) {
        muovi(e.clientX, e.clientY);
      }
    });
    window.addEventListener("mouseup", lascia);
  }

  /*
   * La foto scelta dall'atleta, letta come data: URI e non come blob:.
   *
   * Non e' indifferente: la CSP di questa applicazione e' "img-src 'self' data:", quindi un
   * URL.createObjectURL non verrebbe caricato - e una risorsa bloccata dalla CSP non da' errore,
   * semplicemente non compare. Il FileReader passa dalla porta che e' gia' aperta.
   */
  function scegliFoto(event) {
    var file = event.target.files && event.target.files[0];
    if (!file) {
      return;
    }
    var lettore = new FileReader();
    lettore.addEventListener("load", function () {
      var img = new Image();
      img.addEventListener("load", function () {
        photo = img;
        disegna();
      });
      img.src = lettore.result;
    });
    lettore.readAsDataURL(file);
  }

  /* ---------------- il disegno ---------------- */

  function disegna() {
    // Il marchio viene prima di tutto: una cartolina senza non esce da qui.
    if (senzaMarchio) {
      guasto();
      return;
    }
    ctx.clearRect(0, 0, G.W, G.H);
    sfondo();
    if (maschera === "aloni") {
      veli();
      aloni();
    } else {
      vignetta();
    }
    marchio();
    q = quote();
    ctx.save();
    ctx.translate(spostamenti.info.x, spostamenti.info.y);
    numeri();
    ctx.restore();
    ctx.save();
    ctx.translate(spostamenti.titolo.x, spostamenti.titolo.y);
    titoloECoppa();
    ctx.restore();
    piede();
    sheet.querySelector("[data-story-empty]").hidden = !!photo;
    // "Scegli una foto" dopo che ne hai scelta una non e' sbagliato, e' la frase di prima rimasta
    // li'. Il nome nuovo arriva dal markup: qui dentro non c'e' nessuna parola in nessuna lingua.
    var scelta = sheet.querySelector(".story-pick");
    if (photo && scelta.dataset.again) {
      scelta.textContent = scelta.dataset.again;
    }
  }

  /**
   * Il marchio non e' arrivato: si dice, e non si offre di salvare niente.
   *
   * Salvare e condividere restano spenti perche' non c'e' niente di pubblicabile: quello che
   * uscirebbe sarebbe una foto con dei numeri sopra e nessun nome, che e' peggio di un errore.
   */
  function guasto() {
    var riquadro = sheet.querySelector("[data-story-empty]");
    riquadro.hidden = false;
    riquadro.querySelector(".story-empty-text").textContent = sheet.dataset.broken;
    riquadro.querySelector(".story-plus").hidden = true;
    sheet.querySelectorAll("[data-story-save], [data-story-share]").forEach(function (b) {
      b.disabled = true;
    });
  }

  /** La foto riempie il riquadro e viene ritagliata, mai deformata. */
  function sfondo() {
    if (!photo) {
      ctx.fillStyle = inchiostro === "nero" ? "#e9ebf2" : "#0b0f1d";
      ctx.fillRect(0, 0, G.W, G.H);
      return;
    }
    var scala = Math.max(G.W / photo.width, G.H / photo.height);
    var w = photo.width * scala;
    var h = photo.height * scala;
    ctx.drawImage(photo, (G.W - w) / 2, (G.H - h) / 2, w, h);
  }

  function veli() {
    var alto = ctx.createLinearGradient(0, 0, 0, G.VEIL_TOP_H);
    tappe(alto, [[0, 0.62], [0.21, 0.44], [0.38, 0.22], [0.52, 0.10], [0.66, 0.045],
                 [0.82, 0.015], [1, 0]], velo());
    ctx.fillStyle = alto;
    ctx.fillRect(0, 0, G.W, G.VEIL_TOP_H);

    var basso = ctx.createLinearGradient(0, G.H, 0, G.H - G.VEIL_BOTTOM_H);
    tappe(basso, [[0, 0.90], [0.25, 0.88], [0.38, 0.72], [0.51, 0.42], [0.62, 0.22],
                  [0.72, 0.10], [0.85, 0.035], [1, 0]], velo());
    ctx.fillStyle = basso;
    ctx.fillRect(0, G.H - G.VEIL_BOTTOM_H, G.W, G.VEIL_BOTTOM_H);
  }

  function velo() {
    return inchiostro === "nero" ? VEIL_CHIARO : VEIL;
  }

  /** Quattro aloni d'angolo: magenta a sinistra, ciano a destra. */
  function aloni() {
    alone(0, 0, G.GLOW_W, G.GLOW_TOP_H, MAGENTA, 0.62);
    alone(G.W, 0, -G.GLOW_W, G.GLOW_TOP_H, CIANO, 0.62);
    alone(0, G.H, G.GLOW_W, -G.GLOW_BOTTOM_H, MAGENTA, 0.58);
    alone(G.W, G.H, -G.GLOW_W, -G.GLOW_BOTTOM_H, CIANO, 0.60);
  }

  /*
   * Una caduta morbida, in undici tappe: picco * (1 - t)^esponente. Cinque tappe spezzate lasciavano
   * vedere dove la pendenza cambiava - un anello nella sfumatura, che su una foto chiara si legge come
   * un bordo (29/09, «sfumando meglio i colori»).
   */
  function caduta(picco, esponente) {
    var punti = [];
    for (var i = 0; i <= 10; i++) {
      var t = i / 10;
      punti.push([t, picco * Math.pow(1 - t, esponente)]);
    }
    return punti;
  }

  /*
   * Un'ellisse, non un cerchio: createRadialGradient ne fa solo di rotondi, quindi si scala il
   * piano attorno all'angolo e si disegna un cerchio dentro un piano schiacciato.
   */
  function alone(x, y, larghezza, altezza, colore, picco) {
    var raggio = Math.abs(larghezza);
    var schiaccia = Math.abs(altezza) / raggio;
    ctx.save();
    ctx.translate(x, y);
    ctx.scale(Math.sign(larghezza) || 1, (Math.sign(altezza) || 1) * schiaccia);
    var sfumatura = ctx.createRadialGradient(0, 0, 0, 0, 0, raggio);
    tappe(sfumatura, caduta(picco, 2.2), colore);
    ctx.fillStyle = sfumatura;
    ctx.fillRect(0, 0, raggio, raggio);
    ctx.restore();
  }

  function tappe(sfumatura, punti, colore) {
    punti.forEach(function (p) {
      sfumatura.addColorStop(p[0], "rgba(" + colore + ", " + p[1] + ")");
    });
  }

  /** Il marchio in alto, e sotto il claim, allineati tutti e due come vuole la variante. */
  function marchio() {
    var disegno = marchioScelto();
    // L'altezza dal disegno vero: il marchio approvato ha il rapporto misurato, quello a pennello il
    // suo, e un rapporto unico schiaccerebbe uno dei due.
    var trasparente = maschera === "trasparente";
    var altezza = disegno === logo || !disegno ? G.LOGO_W * G.LOGO_RATIO
      : G.LOGO_W * (disegno.height / disegno.width);
    var larghezzaMarchio = G.LOGO_W;
    if (trasparente && disegno) {
      // La sola parola, alta quanto il marchio intero: senza il cerchio e' piu' stretta, non piu' piccola.
      altezza = G.LOGO_W * G.LOGO_RATIO;
      larghezzaMarchio = altezza * (disegno.width / disegno.height);
    }
    var baseClaim = G.LOGO_TOP + altezza + G.CLAIM_GAP;
    /*
     * Il blocco e' largo quanto la sua parte piu' larga, e si posiziona quello.
     *
     * Con il marchio a 300 il claim sotto e' piu' largo di lui, e centrato su di lui usciva dal
     * margine: a destra arrivava a 5 px dal bordo della foto. Il marchio e il claim si centrano
     * dentro al blocco, e il blocco sta nel margine in tutte e tre le varianti.
     */
    var largoClaim = trasparente ? 0 : misura(sheet.dataset.claim, G.CLAIM_SIZE, 500, G.CLAIM_TRACK);
    var blocco = Math.max(larghezzaMarchio, largoClaim);
    var x = bordoSinistro(blocco, G.HEAD_MARGIN) + (blocco - larghezzaMarchio) / 2;
    if (trasparente) {
      if (disegno) {
        ctx.save();
        ctx.shadowColor = inchiostroMarchio === "nero" ? "rgba(255, 255, 255, 0.6)" : "rgba(0, 0, 0, 0.55)";
        ctx.shadowBlur = 18;
        ctx.drawImage(disegno, x, G.LOGO_TOP, larghezzaMarchio, altezza);
        ctx.restore();
      }
      return;
    }

    /*
     * L'alone scuro sotto al blocco, e non solo il velo.
     *
     * Il velo alto e' una sfumatura orizzontale: sopra un cielo chiaro lascia il marchio a
     * galleggiare, ed e' stato segnalato cosi' - "non ha abbastanza sfumatura scura dietro,
     * diventa illeggibile". Questa e' un'ellisse morbida centrata sul blocco, quindi il buio sta
     * dove serve invece che su tutta la larghezza: una fascia scura larga quanto la pagina si
     * vedrebbe, questa no.
     */
    var centroX = x + G.LOGO_W / 2;
    /*
     * L'ALONE DIETRO AL MARCHIO SEGUE IL COLORE DEL MARCHIO, non quello delle scritte.
     *
     * Con il colore del marchio separato da quello delle scritte, un marchio nero con le scritte
     * bianche finiva su un alone scuro, cioe' spariva - misurato guardandolo, non ipotizzato. Il
     * velo in alto resta delle scritte (serve al claim); l'alone e' del marchio: chiaro sotto un
     * marchio nero, scuro sotto uno bianco o sfumato. E sta a meta' fra il marchio e il claim,
     * perche' il claim porta lo stesso inchiostro del marchio: centrato sul solo marchio, un claim
     * nero finiva dove l'alone chiaro gia' sfumava nel buio del velo.
     */
    var centroY = (G.LOGO_TOP + baseClaim) / 2;
    ctx.save();
    ctx.translate(centroX, centroY);
    ctx.scale(1, 0.5);
    // Piu' largo e molto piu' leggero dal 29/09: 0,62 al centro era una macchia dietro al marchio sopra una foto chiara
    // («alone dietro al logo troppo marcato»). Il velo in alto fa gia' la sua parte; questo aggiunge solo quanto basta.
    var buio = ctx.createRadialGradient(0, 0, 0, 0, 0, 520);
    tappe(buio, caduta(0.34, 1.8), inchiostroMarchio === "nero" ? VEIL_CHIARO : VEIL);
    ctx.fillStyle = buio;
    ctx.fillRect(-520, -520, 1040, 1040);
    ctx.restore();

    if (disegno) {
      ctx.save();
      // Su un fondo chiaro un'ombra scura sotto al marchio si legge come sporco, non come rilievo: e
      // il fondo del marchio e' il suo alone, che segue il colore del marchio.
      ctx.shadowColor = inchiostroMarchio === "nero" ? "rgba(255, 255, 255, 0.6)" : "rgba(0, 0, 0, 0.55)";
      ctx.shadowBlur = 18;
      ctx.drawImage(disegno, x, G.LOGO_TOP, G.LOGO_W, altezza);
      ctx.restore();
    }

    /*
     * Il claim sta CENTRATO SOTTO IL MARCHIO, non allineato al suo stesso bordo.
     *
     * Allineato a sinistra o a destra come il marchio - che e' quello che faceva - la riga sotto
     * risulta spostata, perche' il marchio e' largo il doppio di lei: "il sottotesto del logo deve
     * essere esattamente cosi' identico, ora non e' centrato". Centrato sul marchio e non sulla
     * pagina: i due sono un blocco solo, e il blocco si sposta con la variante scelta.
     */
    /*
     * E il claim porta l'inchiostro del MARCHIO, non quello delle scritte: "il claim segue colore
     * del logo". Sono un blocco solo - la riga sotto al nome - e un marchio sfumato con sotto una
     * riga bianca, o un marchio nero con sotto una riga sfumata, erano due voci in una firma.
     * Sfumato si', ma senza il bagliore dei numeri: a quindici pixel il neon impasta le lettere.
     */
    scritta(sheet.dataset.claim, x + G.LOGO_W / 2, baseClaim, {
      size: G.CLAIM_SIZE, weight: 500, track: G.CLAIM_TRACK,
      colore: "rgba(255,255,255,.92)", allinea: "center",
      inchiostro: inchiostroMarchio, sfuma: true, bagliore: false
    });
  }

  /** Dove comincia un blocco largo {@code larghezza}, secondo la variante scelta. */
  function bordoSinistro(larghezza, margine) {
    if (posizione === "sinistra") {
      return margine;
    }
    if (posizione === "centro") {
      return (G.W - larghezza) / 2;
    }
    return G.W - margine - larghezza;
  }

  /*
   * Le colonne delle cifre. Il nome dell'allenamento e la coppa del record, sotto di loro, li scrive
   * titoloECoppa; dove stanno tutti lo dice quote().
   *
   * Le colonne sono larghe quanto il loro contenuto e la riga e' centrata: e' la forma del
   * riferimento, ed e' anche l'unica che regge due voci invece di tre senza lasciare un buco dove
   * stava la terza.
   */
  function numeri() {
    var voci = Array.prototype.map.call(sheet.querySelectorAll("[data-story-stat]"), function (li) {
      return { label: li.dataset.label.toUpperCase(), value: li.dataset.value };
    });
    if (!voci.length) {
      scatole.info = null;
      return;
    }

    /*
     * LA RIGA STA NEI MARGINI, qualunque cosa ci sia scritto.
     *
     * Misurata sul caso piu' largo che esista - una maratona lenta, "42,2 km  4:32:45  6:28/km" -
     * con il pennello un quinto piu' grande la riga arrivava a 37 px dal bordo, contro i 60 del
     * margine: la palestra ci stava e la maratona no, cioe' la forma di regola scritta per il solo
     * caso che si vede. Se la riga e' troppo larga si rimpicciolisce tutta insieme - etichette e
     * cifre nella stessa proporzione, gli spazi fra le colonne no - finche' ci sta. Sul caso
     * comune la scala e' 1 e non cambia niente.
     */
    var gap = G.COL_GAP * (voci.length - 1);
    function larghe(scala) {
      return voci.map(function (v) {
        return Math.max(
          misura(v.label, G.LABEL_SIZE * scala, 500, G.LABEL_TRACK, "etichetta"),
          larghezzaValore(v.value, scala));
      });
    }
    function somma(l) { return l.reduce(function (a, b) { return a + b; }, 0); }
    var larghezze = larghe(1);
    var scala = Math.min(1, (G.W - 2 * G.MARGIN - gap) / somma(larghezze));
    if (scala < 1) {
      larghezze = larghe(scala);
    }
    var totale = somma(larghezze) + gap;

    var x = (G.W - totale) / 2;
    var cima = q.label - G.LABEL_SIZE * scala - 14;
    scatole.info = { x: x, y: cima, w: totale, h: q.value + 16 - cima };
    voci.forEach(function (v, i) {
      var centro = x + larghezze[i] / 2;
      scritta(v.label, centro, q.label, {
        size: G.LABEL_SIZE * scala, weight: 500, track: G.LABEL_TRACK,
        colore: "rgba(255,255,255,.82)", allinea: "center", ruolo: "etichetta", sfuma: true
      });
      valore(v.value, centro, scala);
      x += larghezze[i] + G.COL_GAP;
      if (i < voci.length - 1) {
        filettoVerticale(x - G.COL_GAP / 2, q.label - G.LABEL_SIZE * scala - 12, q.value + 10);
      }
    });
  }

  /*
   * Una cifra e la sua unita': «4.320 kg» sono «4.320» e «kg», «6:28/km» sono «6:28» e «/km». Un
   * valore senza unita' - un tempo, un numero di serie - resta intero.
   */
  function divisa(testo) {
    var parti = /^(.*\d)(\s*)([^\d\s][^\d]*)$/.exec(testo);
    return parti ? { cifre: parti[1], unita: parti[2] + parti[3] } : { cifre: testo, unita: "" };
  }

  function larghezzaValore(testo, scala) {
    var d = divisa(testo);
    return misura(d.cifre, G.VALUE_SIZE * scala, 700, 0, "numero")
      + (d.unita ? misura(d.unita, G.UNIT_SIZE * scala, 700, 0, "numero") : 0);
  }

  /*
   * Le cifre, e l'unita' piu' piccola sulla stessa riga di base.
   *
   * L'unita' prende il colore con cui finiscono le cifre: il gradiente si calcola su ogni scritta,
   * e ripartito da capo su due lettere sembrerebbe un'altra parola.
   */
  function valore(testo, centro, scala) {
    var d = divisa(testo);
    var largheCifre = misura(d.cifre, G.VALUE_SIZE * scala, 700, 0, "numero");
    var inizio = centro - larghezzaValore(testo, scala) / 2;
    scritta(d.cifre, inizio, q.value, {
      size: G.VALUE_SIZE * scala, weight: 700, track: 0, colore: "#fff", allinea: "left", ombra: 18,
      ruolo: "numero", sfuma: true
    });
    if (!d.unita) {
      return;
    }
    var tappe = tappeDi(inchiostro);
    var gradiente = sfumata(inchiostro);
    scritta(d.unita, inizio + largheCifre, q.value, {
      size: G.UNIT_SIZE * scala, weight: 700, track: 0, allinea: "left", ombra: 18, ruolo: "numero",
      colore: gradiente ? "rgb(" + tappe[tappe.length - 1] + ")" : "#fff", sfuma: !gradiente
    });
  }

  /** Un filetto verticale fra due colonne, che sfuma in alto e in basso come quelli del piede. */
  function filettoVerticale(x, alto, basso) {
    var tinta = inchiostro === "nero" ? NERO : "255,255,255";
    var sfumatura = ctx.createLinearGradient(0, alto, 0, basso);
    sfumatura.addColorStop(0, "rgba(" + tinta + ",0)");
    sfumatura.addColorStop(0.5, "rgba(" + tinta + ",.42)");
    sfumatura.addColorStop(1, "rgba(" + tinta + ",0)");
    ctx.fillStyle = sfumatura;
    ctx.fillRect(x - 0.75, alto, 1.5, basso - alto);
  }

  /* Il nome scritto nel campo sotto alla cartolina, senza spazi attorno; vuoto se non c'e'. */
  function nomeScritto() {
    var campo = sheet.querySelector("[data-story-name]");
    return campo ? campo.value.trim() : "";
  }

  /*
   * La vignettatura della maschera senza veli (Luca, 01/10: «un po' di vignettatura scura, circa il 50% dell'editor iOS»):
   * il centro resta la foto com'e', gli angoli scuriscono fino a poco piu' di meta'. Tiene leggibili il marchio in alto e il
   * blocco in basso senza i veli, che sono l'altra maschera.
   */
  function vignetta() {
    var raggio = Math.hypot(G.W / 2, G.H / 2);
    var buio = ctx.createRadialGradient(G.W / 2, G.H / 2, raggio * 0.42, G.W / 2, G.H / 2, raggio);
    buio.addColorStop(0, "rgba(0,0,0,0)");
    buio.addColorStop(0.5, "rgba(0,0,0,.2)");
    buio.addColorStop(1, "rgba(0,0,0,.55)");
    ctx.fillStyle = buio;
    ctx.fillRect(0, 0, G.W, G.H);
  }

  /* Dove sta ogni pezzo del blocco in questo disegno: lo calcola quote() a ogni ridisegno. */
  var q = { label: 0, value: 0, nome: 0, coppa: 0, scalaNome: 1 };

  /*
   * Il blocco si costruisce dal basso: il fondo a BLOCK_BOTTOM, sopra al piede; poi la coppa, se c'e'; poi il nome, se c'e';
   * poi le cifre, STACK_GAP sopra alla cima di quello che hanno sotto. Cosi' fra il blocco e il piede non resta mai un buco,
   * con o senza nome, con o senza coppa.
   */
  function quote() {
    var nome = nomeScritto();
    var pb = !!sheet.dataset.pb;
    var r = { scalaNome: 1, coppa: 0, nome: 0 };
    var cima = G.BLOCK_BOTTOM;
    if (pb) {
      r.coppa = G.BLOCK_BOTTOM - G.PB_ICON / 2;
      cima = G.BLOCK_BOTTOM - G.PB_ICON;
    }
    if (nome) {
      r.scalaNome = Math.min(1, (G.W - 2 * G.MARGIN) / misura(nome, G.NAME_SIZE, 700, 0, "titolo"));
      // Le gambe delle lettere («y», «p») sono un quinto del corpo vero e le maiuscole sette decimi; col pennello il corpo
      // e' un quinto piu' grande.
      var corpo = G.NAME_SIZE * r.scalaNome * (carattereScelto === "pennello" ? G.PENNELLO_SCALA : 1);
      r.nome = pb ? cima - G.PB_GAP : G.BLOCK_BOTTOM - corpo * 0.2;
      cima = r.nome - corpo * 0.72;
    }
    r.value = (pb || nome) ? cima - G.STACK_GAP : G.VALUE_BASE;
    r.label = r.value - (G.VALUE_BASE - G.LABEL_BASE);
    return r;
  }

  /*
   * Il nome dell'allenamento sotto alle cifre e, sotto ancora, la coppa del record (Luca, 01/10). Il nome e' quello scritto
   * nel campo sotto alla cartolina, centrato, nel colore delle scritte e nel carattere scelto. La coppa e' piccola e prende
   * anche lei il colore delle scritte; senza nome sale sotto alle cifre.
   */
  function titoloECoppa() {
    var pb = !!sheet.dataset.pb;
    var nome = nomeScritto();
    scatole.titolo = null;
    if (pb) {
      coppa(G.W / 2 - G.PB_ICON / 2, q.coppa);
      scatole.titolo = { x: G.W / 2 - G.PB_ICON / 2, y: q.coppa - G.PB_ICON / 2, w: G.PB_ICON, h: G.PB_ICON };
    }
    if (!nome) {
      return;
    }
    // La scatola del pezzo: il nome, e la coppa sotto se c'e'. Il corpo vero col pennello e' un quinto piu' grande.
    var corpo = G.NAME_SIZE * q.scalaNome * (carattereScelto === "pennello" ? G.PENNELLO_SCALA : 1);
    var largo = misura(nome, G.NAME_SIZE * q.scalaNome, 700, 0, "titolo");
    var cima = q.nome - corpo * 0.78;
    scatole.titolo = {
      x: G.W / 2 - largo / 2, y: cima, w: largo,
      h: (pb ? q.coppa + G.PB_ICON / 2 : q.nome + corpo * 0.24) - cima
    };
    scritta(nome, G.W / 2, q.nome, {
      size: G.NAME_SIZE * q.scalaNome, weight: 700, track: 0, colore: "#fff", allinea: "center", ombra: 18,
      ruolo: "titolo", sfuma: true
    });
  }

  function coppa(x, centro) {
    var scala = G.PB_ICON / 24;
    ctx.save();
    ctx.translate(x, centro - G.PB_ICON / 2);
    ctx.scale(scala, scala);
    // Nel colore delle scritte: nero, bianco, o il gradiente scelto lungo la sua larghezza.
    if (sfumata(inchiostro)) {
      var sfumatura = ctx.createLinearGradient(0, 0, 24, 0);
      var tappe = tappeDi(inchiostro);
      tappe.forEach(function (rgb, i) { sfumatura.addColorStop(i / (tappe.length - 1), "rgb(" + rgb + ")"); });
      ctx.strokeStyle = sfumatura;
      ctx.shadowColor = "rgba(" + tappe[0] + ", 0.55)";
    } else {
      ctx.strokeStyle = inchiostro === "nero" ? "rgb(" + NERO + ")" : "#fff";
      ctx.shadowColor = inchiostro === "nero" ? "rgba(255,255,255,.7)" : "rgba(0,0,0,.85)";
    }
    ctx.shadowBlur = 12;
    ctx.lineWidth = 2;
    ctx.lineCap = "round";
    ctx.lineJoin = "round";
    ctx.stroke(new Path2D(COPPA));
    ctx.restore();
  }

  /** Due filetti e una riga: hybrx.it dello stesso colore del resto, senza sfumature colorate. */
  function piede() {
    // Lo spazio fra la frase e il marchio lo mette qui e non il file dei messaggi: uno spazio in
    // fondo a un valore di un .properties e' invisibile a chi legge il file e sopravvive solo
    // finche' nessuno riallinea la riga.
    var testo = sheet.dataset.foot + " ";
    var marca = sheet.dataset.footBrand;
    var largoTesto = misura(testo, G.FOOT_SIZE, 400, 0);
    var largaMarca = misura(marca, G.FOOT_SIZE, 600, 0);
    var totale = G.FOOT_RULE + G.FOOT_GAP + largoTesto + largaMarca + G.FOOT_GAP + G.FOOT_RULE;
    var x = (G.W - totale) / 2;
    var y = G.FOOT_BASE;

    filetto(x, y - 5, G.FOOT_RULE, false);
    x += G.FOOT_RULE + G.FOOT_GAP;
    scritta(testo, x, y, { size: G.FOOT_SIZE, weight: 400, track: 0,
      colore: "rgba(255,255,255,.86)", allinea: "left" });
    x += largoTesto;
    scritta(marca, x, y, { size: G.FOOT_SIZE, weight: 600, track: 0,
      colore: "rgba(255,255,255,.86)", allinea: "left" });
    x += largaMarca + G.FOOT_GAP;
    filetto(x, y - 5, G.FOOT_RULE, true);
  }

  function filetto(x, y, larghezza, versoSinistra) {
    var tinta = inchiostro === "nero" ? NERO : "255,255,255";
    var sfumatura = ctx.createLinearGradient(x, 0, x + larghezza, 0);
    sfumatura.addColorStop(0, "rgba(" + tinta + "," + (versoSinistra ? ".42" : "0") + ")");
    sfumatura.addColorStop(1, "rgba(" + tinta + "," + (versoSinistra ? "0" : ".42") + ")");
    ctx.fillStyle = sfumatura;
    ctx.fillRect(x, y, larghezza, 1.5);
  }

  /* ---------------- testo ---------------- */

  /*
   * La spaziatura fra le lettere si fa a mano, lettera per lettera.
   *
   * ctx.letterSpacing esiste, ma non su ogni Safari che questa applicazione incontra, e quando
   * manca non da' errore: assegna e ignora. Il risultato sarebbe una scritta piu' stretta del
   * previsto dentro un'immagine gia' salvata, cioe' un difetto che si scopre guardando.
   */
  /*
   * Il carattere dipende da cosa si scrive, non solo da quanto e' grande.
   *
   * Con il pennello i NUMERI prendono Knewave e le ETICHETTE Kanit corsivo, come sul riferimento;
   * il nome dell'allenamento prende Knewave come i numeri, perche' l'ha scritto l'atleta; il claim e
   * il piede restano Poppins in tutte e due le scelte, perche' sono la voce del marchio. Knewave ha un peso solo, quindi il peso chiesto
   * si ignora - chiedergliene un altro farebbe inventare al browser un grassetto finto.
   */
  function carattere(size, weight, ruolo) {
    if (carattereScelto === "pennello" && ruolo === "numero") {
      // Un quinto piu' grande: il pennello ha le cifre piu' basse di Poppins alla stessa misura,
      // e sul riferimento i numeri sono la cosa piu' grande della cartolina dopo la foto. Misurato
      // accanto al riferimento, non a occhio: allo stesso corpo le cifre venivano i quattro quinti.
      return "400 " + Math.round(size * G.PENNELLO_SCALA) + "px Knewave, Poppins, sans-serif";
    }
    if (carattereScelto === "pennello" && ruolo === "titolo") {
      // Ingrandito come le cifre, o il nome che deve stare sopra a loro di misura finirebbe sotto.
      return "400 " + Math.round(size * G.PENNELLO_SCALA) + "px Knewave, Poppins, sans-serif";
    }
    if (carattereScelto === "pennello" && ruolo === "etichetta") {
      return "italic 700 " + size + "px Kanit, Poppins, sans-serif";
    }
    return weight + " " + size + "px Poppins, sans-serif";
  }

  function misura(testo, size, weight, track, ruolo) {
    ctx.font = carattere(size, weight, ruolo);
    if (!track) {
      return ctx.measureText(testo).width;
    }
    var totale = 0;
    for (var i = 0; i < testo.length; i++) {
      totale += ctx.measureText(testo[i]).width + track;
    }
    return totale - track;
  }

  function scritta(testo, x, base, opzioni) {
    ctx.save();
    ctx.textBaseline = "alphabetic";
    ctx.shadowBlur = opzioni.ombra || 12;
    ctx.shadowOffsetY = 2;

    var larghezza = misura(testo, opzioni.size, opzioni.weight, opzioni.track, opzioni.ruolo);
    var inizio = opzioni.allinea === "center" ? x - larghezza / 2
      : (opzioni.allinea === "right" ? x - larghezza : x);

    ctx.font = carattere(opzioni.size, opzioni.weight, opzioni.ruolo);
    ctx.fillStyle = colore(opzioni, inizio, larghezza, ctx);
    // L'ombra segue l'inchiostro: scura sotto il chiaro, chiara sotto il nero. Un'ombra nera
    // sotto una scritta nera la ingrossa invece di staccarla dalla foto.
    // L'inchiostro e' quello delle scritte, tranne dove la scritta dice il suo: il claim porta
    // quello del marchio.
    var tinta = opzioni.inchiostro || inchiostro;
    ctx.shadowColor = tinta === "nero" ? "rgba(255,255,255,.7)" : "rgba(0,0,0,.85)";
    // E il neon: con il gradiente i numeri hanno il loro bagliore, come sul riferimento. Solo su
    // quelli sfumati, non sul claim - un claim che brilla come i numeri toglie ai numeri l'unica
    // cosa che li distingue - e al posto dell'ombra scura, che sotto un colore acceso lo spegne.
    if (sfumata(tinta) && opzioni.sfuma && opzioni.bagliore !== false) {
      var primo = tappeDi(tinta)[0];
      ctx.shadowColor = "rgba(" + primo + ", 0.55)";
      ctx.shadowBlur = 22;
      ctx.shadowOffsetY = 0;
    }
    if (carattereScelto === "pennello" && opzioni.ruolo === "numero") {
      sottile(testo, inizio, base, opzioni, larghezza);
    } else if (!opzioni.track) {
      ctx.fillText(testo, inizio, base);
    } else {
      for (var i = 0; i < testo.length; i++) {
        ctx.fillText(testo[i], inizio, base);
        inizio += ctx.measureText(testo[i]).width + opzioni.track;
      }
    }
    ctx.restore();
  }

  /*
   * Il colore di una scritta secondo l'inchiostro scelto.
   *
   * Nero: lo stesso nero ovunque, con l'opacita' che la scritta aveva in bianco - il piede e le
   * etichette restano un gradino sotto ai numeri anche in nero. Gradiente: solo sui NUMERI
   * DELL'ATLETA (le colonne e il nome, quelli con sfuma), da magenta a ciano lungo la
   * larghezza di ogni scritta, come sul riferimento; il piede resta chiaro, perche' una riga di
   * servizio sfumata come i numeri toglie ai numeri l'unica cosa che li distingue. Il claim passa
   * il suo inchiostro, che e' quello del marchio.
   */
  function colore(opzioni, inizio, larghezza, c) {
    var tinta = opzioni.inchiostro || inchiostro;
    if (tinta === "nero") {
      var alfa = /rgba\([^)]*,\s*([\d.]+)\)/.exec(opzioni.colore);
      return "rgba(" + NERO + ", " + (alfa ? alfa[1] : "1") + ")";
    }
    if (sfumata(tinta) && opzioni.sfuma) {
      var sfumatura = c.createLinearGradient(inizio, 0, inizio + larghezza, 0);
      var tappe = tappeDi(tinta);
      tappe.forEach(function (rgb, i) {
        sfumatura.addColorStop(i / (tappe.length - 1), "rgb(" + rgb + ")");
      });
      return sfumatura;
    }
    return opzioni.colore;
  }

  /* Le tinte che sfumano: Retro80, il marchio com'e', e Vomer Green. */
  function sfumata(tinta) {
    return tinta === "gradiente" || tinta === "verde";
  }

  function tappeDi(tinta) {
    if (tinta === "verde") {
      return GRADIENTE_VERDE;
    }
    return carattereScelto === "pennello" ? GRADIENTE_PENNELLO : GRADIENTE_PULITO;
  }

  /*
   * Le cifre a pennello, assottigliate.
   *
   * Knewave ha un peso solo, e un peso che il carattere non ha il browser non lo sa fare piu'
   * sottile - lo sa fare solo piu' grasso, inventandolo. Quindi si toglie il bordo a mano: le cifre
   * si scrivono su una tela a parte, poi la stessa scritta si ripassa con un tratto largo il
   * doppio dell'erosione in "destination-out", che cancella quel tanto da ogni lato di ogni
   * tratto. Quello che resta si posa sulla cartolina con l'ombra o il bagliore gia' impostati, che
   * cosi' seguono la forma sottile e non quella grassa.
   *
   * Il colore si ricalcola per la tela a parte: un gradiente vive nelle coordinate della tela su
   * cui e' stato creato, e quello della cartolina qui sarebbe spostato di tutta la x della scritta.
   */
  function sottile(testo, inizio, base, opzioni, larghezza) {
    var corpo = Math.round(opzioni.size * G.PENNELLO_SCALA);
    var misure = ctx.measureText(testo);
    var sopra = Math.ceil(misure.actualBoundingBoxAscent) + 4;
    var sotto = Math.ceil(misure.actualBoundingBoxDescent) + 4;
    var margine = Math.ceil(corpo * 0.4);

    var tela = document.createElement("canvas");
    tela.width = Math.ceil(larghezza) + 2 * margine;
    tela.height = sopra + sotto + 2 * margine;
    var c = tela.getContext("2d");
    c.font = ctx.font;
    c.textBaseline = "alphabetic";
    c.fillStyle = colore(opzioni, margine, larghezza, c);
    c.fillText(testo, margine, margine + sopra);

    c.globalCompositeOperation = "destination-out";
    c.lineJoin = "round";
    c.lineWidth = 2 * G.PENNELLO_EROSIONE * corpo;
    c.strokeText(testo, margine, margine + sopra);

    ctx.drawImage(tela, inizio - margine, base - sopra - margine);
  }

  /* ---------------- uscita ---------------- */

  function nuovoFile(blob) {
    return new File([blob], "hybrx.jpg", { type: "image/jpeg" });
  }

  function immagine() {
    return new Promise(function (risolvi) {
      canvas.toBlob(risolvi, "image/jpeg", 0.92);
    });
  }

  function salva() {
    immagine().then(function (blob) {
      var url = URL.createObjectURL(blob);
      var a = document.createElement("a");
      a.href = url;
      a.download = "hybrx.jpg";
      a.click();
      // Rilasciato subito: un object URL vive finche' vive il documento, e un atleta che prova
      // cinque foto ne lascerebbe cinque interi in memoria.
      setTimeout(function () { URL.revokeObjectURL(url); }, 1000);
    });
  }

  function condividiNativo() {
    immagine().then(function (blob) {
      navigator.share({ files: [nuovoFile(blob)] }).catch(function () {
        // Annullare la condivisione non e' un errore, e non ha niente da dire all'atleta.
      });
    });
  }
})();
