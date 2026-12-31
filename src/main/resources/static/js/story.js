/*
 * La cartolina: la foto dell'atleta, i suoi numeri sopra, e niente che esca dal telefono.
 *
 * O UN VIDEO, dal 05/12 (Luca: «basta mettere video sullo sfondo anziché foto [...] Il logo e il resto rimane uguale, basta
 * aggiungere un livello e via»). Il video prende il posto della foto, sulla stessa tela e con la stessa posa: si ridipinge a
 * ogni fotogramma (scorri), e le scritte, il marchio e i veli sopra sono quelli di sempre. All'uscita la cartolina si
 * registra mentre il video scorre (filmato), fino a quindici secondi e senza audio. Come la foto, non va al server.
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

  /*
   * The way out of a picture for another page (27/12, «Il tuo 2026»): its script draws the picture and passes `make`, a
   * function that promises the blob, and this file shares it as it does the card's; `tint` gives the logo in one colour. Above the guard below, because that page
   * has no #story-slot.
   */
  window.myonoImmagine = { can: canShareImage, share: shareMade, save: downloadMade, rename: rename, tint: tingi };

  var slot = document.getElementById("story-slot");
  // Una volta sola per documento. Dal 01/10 la Home arriva anche senza ricaricare (app.js, myonoPagina), e
  // questo file arriva con lei: caricato due volte, aggancerebbe due volte il foglio. Il contenitore si
  // riprende a ogni apertura, perche' quello della prima Home non c'e' piu'.
  if (!slot || window.myonoStoria) {
    return;
  }
  window.myonoStoria = true;

  /* ---- le misure, in un posto solo ---- */
  var G = {
    W: 1080,
    H: 1920,
    MARGIN: 60,

    // Il marchio e' il PNG del marchio, gia' ritagliato al suo inchiostro: niente frazioni da
    // misurare, il riquadro disegnato e' il disegno. Era l'SVG del sito, che ha un margine attorno
    // e un alone suo - "il logo e' diverso", detto guardandolo.
    // Dal 09/11 e' la parola «myono» (myono-story.png, da tools/render-myono.mjs), e il file e' uno per i quattro posti: il
    // marchio con il cerchio e la sola parola erano due disegni del nome di prima, e myono il cerchio non ce l'ha. Dal 23/11 e' lo
    // stesso con ogni carattere: il logo dell'app.
    LOGO_RATIO: 312 / 1800,
    // 300 e non 344: "il logo in alto diminuisce un pelo". Un pelo e' un ottavo: abbastanza da
    // lasciare piu' foto, abbastanza poco da restare la firma della cartolina. Dal 09/11 360: «myono» e' una parola sola,
    // lunga e bassa (5,8 a 1), e a 300 le sue lettere erano alte due terzi di quelle del nome di prima. Dal 23/11 180 (Luca:
    // «diminuisci dimensione del logo dalle card», poi «più piccolo del 50% anziché del 25%»): la meta', la firma e non il titolo.
    LOGO_W: 180,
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
    // Dall'08/10 le cifre sono grandi come il titolo (Luca: «numeri grandi come il titolo di default»): 80 invece di 60, le
    // etichette 24 invece di 20, l'unita' meta' delle cifre come prima, e l'etichetta 82 sopra alla riga delle cifre perche'
    // le cifre piu' alte non la tocchino (66 a 60 pixel).
    LABEL_BASE: 1743,
    LABEL_SIZE: 24,
    LABEL_TRACK: 6,
    VALUE_BASE: 1825,
    VALUE_SIZE: 80,
    // L'unita' dopo le cifre, «kg» e «km»: piu' piccola, come sul riferimento (DA-FARE §10).
    UNIT_SIZE: 40,
    // I tre centri cadono a 213/471/746 su 941: non sono terzi uguali, e' una riga centrata con
    // le colonne larghe quanto il loro contenuto e 88 px fra l'una e l'altra (104 qui).
    COL_GAP: 104,
    // In colonna (numeriInColonna, 07/11): da una cifra alla cifra della voce sotto. 82 vanno all'etichetta sopra la cifra,
    // e restano 68 fra la cifra e l'etichetta dopo: le voci si leggono una per una, e non come due righe di testo.
    STACK_STEP: 150,

    // Il nome dell'allenamento, scritto dall'atleta (Luca, 01/10: «Ripetute, Easy Run, Spalle»), centrato sotto alle cifre,
    // dove stava la frequenza media. Una riga sola: il campo ha un tetto di caratteri, e se la riga
    // non ci sta comunque si stringe, come quella delle cifre.
    // Era piu' grande delle cifre (Luca, 01/10: «il titolo deve essere piu' grande delle info come misura font»): 80 contro
    // 60. Dall'08/10 sono grandi uguale, 80 (col pennello 96), e ognuno si ingrandisce o si stringe col dito (trascina).
    NAME_SIZE: 80,
    // La coppa del record, piccola, sotto al nome (o al suo posto, se il nome non c'e'): era una pastiglia con la frase.
    // PB_GAP e' dalla riga di base del nome alla cima della coppa.
    PB_ICON: 44,
    PB_GAP: 40,
    // Dove finisce il blocco, dove dal 01/10 al 23/11 cominciava il piede (la riga «Allenamento adattivo AI • Scopri di più su
    // myono.it», tolta: Luca, «togli la scritta sotto»); e lo spazio fra la riga delle cifre e la cima di quello che sta
    // sotto - il nome o la coppa.
    BLOCK_BOTTOM: 1835,
    STACK_GAP: 44,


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
   * I COLORI DELLE SCRITTE (23/11, Luca: «i colori bianco, nero, verde fluo, giallo fluo, arancione atomico, magenta, ciano e
   * Tiffany per le informazioni e i titoli»): otto tinte piene, senza sfumatura. Quelle che una tavolozza dell'app ha, con il suo
   * codice (TheStoryColoursAreTheAppsTest le confronta con app.css): il verde del neon, l'arancio dell'atomic, il magenta e il
   * ciano del rosa, il Tiffany. Fino al 23/11 erano quattro, e due sfumate (Retro80 e Vomer Green).
   */
  var TINTE = {
    bianco: "255, 255, 255",
    nero: NERO,
    verde: "57, 255, 20",
    giallo: "240, 255, 0",
    arancio: "255, 92, 35",
    magenta: "255, 0, 159",
    ciano: "57, 205, 254",
    tiffany: "20, 200, 191"
  };
  var MAGENTA = "245, 59, 240";
  var CIANO = "43, 217, 240";
  /*
   * IL LOGO NEI COLORI DELLE TAVOLOZZE (23/11, Luca: «per il logo le rispettive varianti con sfumatura tra accenti e dettaglio
   * come appaiono nell'app cambiando palette»): l'accento e il dettaglio di ognuna, come li scrive app.css, e la sfumatura del
   * marchio in alto nell'app (.logo-mark): pieno nell'accento fino a meta', il dettaglio dai tre quarti. Il viola cromato e'
   * quello schiarito che l'app usa come testo (--accent-ink), perche' cosi' il marchio appare sul fondo scuro. Oltre a
   * queste, il bianco e il nero pieni.
   */
  var TAVOLOZZE = {
    pink: ["255, 0, 159", "57, 205, 254"],
    atomic: ["255, 92, 35", "200, 243, 255"],
    chrome: ["167, 139, 255", "223, 246, 255"],
    neon: ["57, 255, 20", "45, 123, 255"],
    tiffany: ["20, 200, 191", "255, 138, 122"]
  };
  /* Dove la sfumatura del marchio passa dall'accento al dettaglio, in frazione della larghezza: le tappe di .logo-mark. */
  var SFUMA_DA = 0.4938;
  var SFUMA_A = 0.7294;

  /*
   * Le due maschere (Luca, 01/10): «aloni», quella di sempre - i veli, gli aloni d'angolo, il marchio con il cerchio e il
   * claim - e «trasparente»: la foto e basta, senza veli ne' aloni di nessun colore, il marchio solo con la parola,
   * senza cerchio e senza claim, e una vignettatura. Si passa dall'una all'altra toccando un fianco della cartolina.
   *
   * Questo elenco e' quelle che si possono scegliere. «aloni» e' nascosta dal 01/11, per tutti (Luca: «Per ora nascondi la
   * maschera con gli aloni colorati, rendila inaccessibile a tutti ma non eliminarla dal codice»): il suo disegno resta
   * (aloni(), i veli, il marchio con il cerchio e il claim), e torna rimettendola qui davanti. Con una maschera sola il tocco
   * sui fianchi non fa niente, e la cornice non mostra le due mani ne' «tocca per cambiare maschera» (has-one-mask).
   */
  var MASCHERE = ["trasparente"];

  /* Quanto si stringe un pezzo tenuto sopra al cestino, attorno a dove sta (posa). */
  var SOPRA_IL_CESTINO = 0.55;
  var maschera = MASCHERE[0];
  /*
   * Le informazioni e il titolo si spostano col dito (Luca, 01/10: «e' possibile rendere informazioni e titolo spostabili […]
   * come con i testi nelle storie IG?», e poi «basta spostarle toccando normalmente»). Due pezzi, ognuno col suo scarto dal
   * posto in cui il blocco lo mette, in pixel della tela, e dall'08/10 la sua misura (s) e se e' nel cestino (via): le cifre,
   * tutte insieme, e il nome con la coppa sotto. Le cifre sono un pezzo solo e non tre (Luca, 08/10, sul mockup: «i numeri
   * devono essere considerati un blocco unico non spostabili singolarmente altrimenti si perde allineamento»). Ripartono da
   * zero a ogni foglio aperto, e non vanno da nessuna parte: come la foto, restano su questo telefono.
   */
  /*
   * «info2» is the right column of «Minimale» (19/12, Luca: «Le informazioni piccole devono essere spostabili [...] dimensione e
   * posizione libera per entrambe»): in that layout the left and the right blocks move and resize on their own; in every
   * other layout it is empty.
   */
  var PEZZI = ["info", "info2", "titolo", "muscoli"];
  /*
   * The muscle figures of a gym workout (18/12, Luca: «anche l'anteprima silouette, doppia o solo fronte o solo retro,
   * ridimensionabile e spostabile»): a third piece, off until chosen. The server writes the map in the sheet (data-story-body):
   * per side the flat figure, its size and each worked muscle's outline and colour, the same as the card's preview.
   */
  var corpi = {};
  var sagome = "nessuna";
  /*
   * How tall the figures stand, and the air between the two sides and above the numbers, in canvas pixels: small, to sit on
   * a photo (18/12, Luca: «di default più piccole, pensate per essere messe in sovrapposizione a una foto»); the fingers
   * make them as large as they like.
   */
  var BODY_H = 260;
  var BODY_GAP = 24;
  var BODY_ABOVE = 48;
  /*
   * The workout's card (18/12, Luca: «condividere questa card dell'allenamento con tonnellaggio»): the face the server wrote
   * in the sheet (data-story-face), read once, with its icons made into images. Drawn as the numbers' piece when «Le
   * informazioni» is «carta». The sizes are the card's on the phone times CARD_K, in canvas pixels.
   */
  var faccia = null;
  /* Which card (the Racing one, or a black-and-white one) and the figures of the latter in a grid or a row. */
  var cardLook = "racing";
  var cardFigures = "griglia";
  /* The Racing card's palette (the athlete's is checked), the black-and-white cards' face, and the figures in colour or not. */
  var cardPalette = "pink";
  var cardInk = "nero";
  var figureTone = "colori";
  var CARD_K = 2.4;
  var CARD_W = 760;
  /* Il nome della foto quando e' lei sotto al dito, e quanto si stringe e si ingrandisce. */
  var FOTO = "foto";
  var FOTO_MIN = 0.5;
  var FOTO_MAX = 4;
  /*
   * Quanto si stringono e si ingrandiscono i pezzi, con due dita o con la rotella. Fino al 20/12 non scendevano sotto la meta'
   * (Luca: «gli elementi sono ridimensionabili fino a un certo punto poi si blocca, devono poter essere messi anche più
   * piccoli»): ora fino a un quinto, che sulla cartolina e' ancora una scritta che si legge.
   */
  var PEZZO_MIN = 0.2;
  var PEZZO_MAX = 3;
  var spostamenti = nuoviSpostamenti();
  /*
   * La foto si sposta e si ingrandisce come le scritte (Luca, 12/10, cerchiandosi nella foto: «anche le foto della card devono
   * essere spostabili e ridimensionabili come i dati»). Uno scarto dal centro, in pixel della tela, e una misura rispetto a
   * quella che riempie la cartolina: 1 e' la foto che la copre tutta, da 0,5 a 4. Sta su una tela sua SOTTO alla cartolina
   * (fotoTela): il dito ridisegna solo quella, una drawImage per fotogramma, e i veli, gli aloni e il marchio restano dove
   * sono. I veli si dipingono sopra con la composizione normale, quindi l'immagine composta e' la stessa di quando la foto
   * stava nella cartolina. Riparte da zero a ogni foto scelta, e come la foto resta su questo telefono.
   */
  var fotoPosa = { x: 0, y: 0, s: 1 };
  var fotoTela = null;
  /* The dark under the Racing card, between the photo and the postcard (showShade). */
  var shadeLayer = null;
  /*
   * Ogni pezzo e' una tela sua sopra alla cartolina, e il dito muove la tela, non il disegno (08/10: «ora il movimento delle
   * informazioni e' poco fluido e molto grezzo»). Fino ad allora ogni movimento del dito ridisegnava tutta la cartolina -
   * foto, veli, marchio, scritte - e su un telefono non stava in un fotogramma. Ora la cartolina sotto e le due scritte si
   * disegnano quando cambia qualcosa che le riguarda (la foto, una scelta, il nome), e il dito sposta e ingrandisce le due
   * tele con un transform, che il telefono muove da se'. All'uscita le tre si compongono in un'immagine sola (composta).
   */
  var strati = {};
  /* A che misura e' disegnata ogni tela: il dito la ingrandisce col transform, e quando si stacca la tela si riscrive. */
  var disegnata = {};
  /*
   * Where each piece's centre is drawn on its layer: its own centre at its size, the middle of the layer once enlarged (18/12:
   * the figures enlarged near the foot ran past the layer's edge, and the preview cut them while the saved image had them).
   */
  var drawnAt = {};
  /* Dove sta ogni pezzo, senza scarto: lo scrivono numeri() e titoloECoppa() a ogni disegno, e lo legge il dito. */
  var scatole = { info: null, info2: null, titolo: null, muscoli: null };
  /* Un trascinamento appena finito: il clic che il browser manda subito dopo non deve cambiare la maschera. */
  var appenaTrascinato = false;
  var parola = null;
  /* La coppa del record, dal set di icone dell'applicazione: stesso disegno, in un box 0..24. */
  var COPPA = "M8 21h8M12 17v4M7 4h10v5a5 5 0 0 1-10 0V4Z M7 6H5a2 2 0 0 0 0 4h2M17 6h2a2 2 0 0 1 0 4h-2";

  var sheet;
  var canvas;
  var ctx;
  var logo = null;
  /* Il marchio nei colori scelti, fatto una volta per colore e tenuto: una tela da 1800 px, non un file da scaricare. */
  var tinteLogo = {};
  /* Vero solo se il marchio non e' arrivato: allora la cartolina non si disegna affatto. */
  var senzaMarchio = false;
  /* La foto, o il video quando l'atleta ne sceglie uno: tutti e due si dipingono con drawImage, alla stessa posa. */
  var photo = null;
  /*
   * Il video scelto (05/12), con il suo indirizzo blob: e il fotogramma che lo ridipinge; null con una foto. Il video sta nel
   * documento sotto alle tele, coperto e grande quanto la cartolina: WebKit non fa partire un video che per lui non si vede.
   */
  var video = null;
  var videoUrl = null;
  /* Il file del video scelto, com'e': nell'app lo monta il telefono (videoFromThePhone), e lo riceve intero. */
  var videoFile = null;
  var videoGiro = 0;
  /* Una registrazione alla volta: due tocchi su «Salva il video» erano due registrazioni dello stesso video. */
  var registrando = false;
  /* La registrazione in corso, con il suo modo di annullarla: chiuso il foglio o scelto altro, non esce niente (revisione). */
  var registrazione = null;
  /*
   * L'ultimo video registrato, con la firma della cartolina che l'ha dato (firmaDelVideo): un secondo tocco con la cartolina
   * uguale lo riusa subito, dentro il tocco. E' la strada per condividere nel browser, che vuole il tocco «vivo»: dopo quindici
   * secondi di registrazione il primo tocco non vale piu' (revisione del 05/12).
   */
  var ultimoVideo = null;
  /* Quale scelta di file e' l'ultima: una foto che finisce di leggersi dopo un video scelto dopo di lei non lo sostituisce. */
  var sceltaFile = 0;
  /* Quanto esce, al piu': una storia di Instagram ne tiene sessanta, ma la registrazione dura quanto il video, ed e' l'attesa. */
  var VIDEO_MAX_S = 15;
  /*
   * Il flusso del video che esce (05/12, Luca: «video girati in 60 fps escono a tipo 24 fps, pessimo»). Era 6 Mbit/s, con un
   * tetto di 30 fotogrammi al secondo: il tetto non c'e' piu' (filmato, captureStream senza numero), e a sessanta fotogrammi
   * sei megabit sfaldavano l'immagine.
   */
  var VIDEO_BITS = 10000000;
  var posizione = "destra";
  /*
   * Le altre due scelte della cartolina: il carattere e il colore delle scritte.
   *
   * "Le maschere devono poter essere scelte sia coi due font che con colori delle scritte" - dal 23/11 tre caratteri e
   * otto tinte (TINTE) - e "mostrando stesse informazioni". Quindi nessuna
   * delle due tocca COSA c'e' scritto, che resta deciso dal server: cambiano solo come si dipinge.
   */
  var carattereScelto = "pulito";
  var inchiostro = "bianco";
  /*
   * E il colore del marchio, separato da quello delle scritte: "sdoppia la selezione del colore,
   * una sceglie il colore delle scritte, l'altra il colore del logo". Parte da Chiaro (12/11, Luca: le
   * impostazioni di partenza della sua cattura; era il gradiente); dal 23/11 bianco, nero o una delle cinque tavolozze
   * dell'app (TAVOLOZZE). Il valore vero lo dice il pallino acceso nel foglio (apri).
   */
  var inchiostroMarchio = "bianco";
  /*
   * E come stanno le informazioni (07/11, Luca: «informazioni orizzontali o verticali [...] con le
   * informazioni elencate verticalmente»): «orizzontali», le colonne di sempre in fondo; «verticali», una sotto l'altra sul
   * lato destro (numeriInColonna).
   */
  var disposizione = "orizzontali";
  /*
   * E da che parte stanno le informazioni (07/11 sera, Luca: «la possibilità di scegliere come centrare i testi, cioè come
   * allinearli. Allineate a sinistra, al centro o a destra»): allinea le righe DENTRO al blocco, come un paragrafo, e il
   * blocco resta dove sta (23/11, Luca: «non deve modificarne la posizione nello spazio ma solo allineamenti del
   * "paragrafo"»). In colonna le etichette e le cifre si mettono in fila al bordo o al centro della colonna, in riga
   * l'etichetta si allinea alla cifra di ogni colonna. Il nome e la coppa no: sono un pezzo a se'.
   */
  var allineamento = "centro";
  /* The photo, or the video, in black and white: drawn so by the phone, nothing leaves it. */
  var fotoBn = false;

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
    fotoTela = sheet.querySelector("[data-story-photo-layer]");
    shadeLayer = sheet.querySelector("[data-story-shade]");
    lasciaIlVideo();
    photo = null;
    fotoPosa = { x: 0, y: 0, s: 1 };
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
    inchiostroMarchio = tintaMarchio ? tintaMarchio.value : "bianco";
    var comeStanno = sheet.querySelector("[data-story-layout]:checked");
    disposizione = comeStanno ? comeStanno.value : "orizzontali";
    var daCheParte = sheet.querySelector("[data-story-align]:checked");
    allineamento = daCheParte ? daCheParte.value : "centro";
    var tono = sheet.querySelector("[data-story-photo-tone]:checked");
    fotoBn = !!tono && tono.value === "bn";
    sheet.querySelectorAll("[data-story-photo-tone]").forEach(function (input) {
      input.addEventListener("change", function () {
        fotoBn = input.value === "bn";
        disegnaFoto();
      });
    });
    var figure = sheet.querySelector("[data-story-bodies]:checked");
    sagome = figure ? figure.value : "nessuna";
    corpi = readBodies();
    faccia = readFace();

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
    sheet.querySelectorAll("[data-story-layout]").forEach(function (input) {
      input.addEventListener("change", function () {
        disposizione = input.value;
        numbersBack();
        disegna();
      });
    });
    sheet.querySelectorAll("[data-story-align]").forEach(function (input) {
      input.addEventListener("change", function () {
        allineamento = input.value;
        disegna();
      });
    });
    var look = sheet.querySelector("[data-story-card-look]:checked");
    cardLook = look ? look.value : "racing";
    cardsShowTheLook();
    var figuresIn = sheet.querySelector("[data-story-card-figures]:checked");
    cardFigures = figuresIn ? figuresIn.value : "griglia";
    [["story-card-palette", "pink"], ["story-card-ink", "nero"], ["story-card-tone", "colori"]].forEach(function (pair) {
      var on = sheet.querySelector("input[name=\"" + pair[0] + "\"]:checked");
      var value = on ? on.value : pair[1];
      if (pair[0] === "story-card-palette") { cardPalette = value; }
      if (pair[0] === "story-card-ink") { cardInk = value; }
      if (pair[0] === "story-card-tone") { figureTone = value; }
    });
    sheet.querySelectorAll("[data-story-card-look], [data-story-card-figures], [data-story-card-palette], "
        + "[data-story-card-ink], [data-story-card-tone]").forEach(function (input) {
      input.addEventListener("change", function () {
        if (input.hasAttribute("data-story-card-look")) {
          cardLook = input.value;
        } else if (input.hasAttribute("data-story-card-figures")) {
          cardFigures = input.value;
        } else if (input.hasAttribute("data-story-card-palette")) {
          cardPalette = input.value;
          cardLook = "racing";
          var racing = sheet.querySelector("[data-story-card-look][value=\"racing\"]");
          if (racing) { racing.checked = true; }
        } else if (input.hasAttribute("data-story-card-ink")) {
          cardInk = input.value;
        } else {
          figureTone = input.value;
        }
        cardsShowTheLook();
        showTheCard();
        numbersBack();
        disegna();
      });
    });
    sheet.querySelectorAll("[data-story-bodies]").forEach(function (input) {
      input.addEventListener("change", function () {
        sagome = input.value;
        // Chosen again after the bin, the figures come back where they were put.
        spostamenti.muscoli.via = false;
        disegnaPezzo("muscoli");
        assesta();
        cestinati();
      });
    });
    maschera = MASCHERE[0];
    spostamenti = nuoviSpostamenti();
    strati = {};
    disegnata = {};
    sheet.querySelectorAll("[data-story-layer]").forEach(function (tela) {
      strati[tela.dataset.storyLayer] = tela;
    });
    sheet.querySelectorAll("[data-story-restore]").forEach(function (bottone) {
      bottone.addEventListener("click", function () { rimetti(bottone.dataset.storyRestore); });
    });
    var daCapo = sheet.querySelector("[data-story-reset]");
    if (daCapo) {
      daCapo.addEventListener("click", function () {
        PEZZI.forEach(function (nome) { spostamenti[nome] = freshPiece(); });
        fotoPosa = { x: 0, y: 0, s: 1 };
        disegnaFoto();
        PEZZI.forEach(disegnaPezzo);
        assesta();
        cestinati();
      });
    }
    var nome = sheet.querySelector("[data-story-name]");
    if (nome) {
      nome.addEventListener("input", disegna);
    }
    editorTabs();
    tocco(sheet.querySelector(".story-frame"));
    trascina(sheet.querySelector(".story-frame"));
    sheet.querySelector("[data-story-photo]").addEventListener("change", scegliFoto);
    sheet.querySelector("[data-story-close]").addEventListener("click", chiudi);
    sheet.querySelector("[data-story-save]").addEventListener("click", salva);
    // In cattura: il video riparte dentro al tocco, prima che il bottone toccato cominci a registrare.
    sheet.addEventListener("click", wakeTheVideo, true);
    sheet.addEventListener("touchend", wakeTheVideo, { capture: true, passive: true });

    var condividi = sheet.querySelector("[data-story-share]");
    // Solo dove esiste davvero: su un portatile navigator.share o non c'e' o non accetta file, e
    // un bottone che non fa niente e' peggio di un bottone che non c'e'. Nell'app c'e' sempre: lo fa il telefono.
    if (canShareImage()) {
      condividi.hidden = false;
      condividi.addEventListener("click", condividiNativo);
    }

    // Esc chiude la finestra da solo, e senza questo il foglio resterebbe nel DOM: la prossima
    // condivisione ne troverebbe due, e aggancerebbe i comandi a quello vecchio.
    sheet.addEventListener("close", function () { lasciaIlVideo(); slot.innerHTML = ""; });
    if (typeof sheet.showModal === "function") {
      sheet.showModal();
    }
    pronti().then(disegna);
  }

  function chiudi() {
    lasciaIlVideo();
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
    // Anche quelli del pennello e del racing, sempre e non solo quando sono scelti: si cambia carattere dopo
    // aver aperto il foglio, e un ridisegno che trova il carattere non ancora arrivato dipinge con
    // quello di sistema senza dirlo.
    var caratteri = ["400 20px Jost", "500 20px Jost", "600 34px 'Inter Tight'", "800 34px 'Inter Tight'", "400 16px Poppins", "500 20px Poppins", "600 20px Poppins",
                     "600 24px 'Inter Tight'", "800 80px 'Inter Tight'",
                     "400 60px Knewave", "italic 700 20px Kanit",
                     "italic 700 20px 'Barlow Condensed'", "italic 800 20px 'Barlow Condensed'"];
    var attese = caratteri.map(function (f) {
      return document.fonts ? document.fonts.load(f) : Promise.resolve();
    });
    attese.push(carica(sheet.dataset.wordmark, function (img) { parola = img; }, function () { return parola; }));
    attese.push(bodiesReady().then(faceReady));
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
   * Il marchio da disegnare, nel colore della sua scelta. E' sempre quello dell'app, qualunque sia il carattere (23/11, Luca:
   * «per il logo ora rimane fisso quello del logo in app»): fino ad allora il pennello aveva un marchio suo, che con il nome
   * nuovo era lo stesso file. Bianco e nero lo tingono pieno, una tavolozza con la sua sfumatura. Le tinte si fanno una volta
   * e si tengono per coppia.
   */
  function marchioScelto() {
    var trasparente = maschera === "trasparente";
    var base = trasparente ? parola : logo;
    if (!base) {
      return base;
    }
    var chiave = (trasparente ? "parola-" : "") + inchiostroMarchio;
    if (!tinteLogo[chiave]) {
      tinteLogo[chiave] = TAVOLOZZE[inchiostroMarchio]
        ? tingiSfumato(base, inchiostroMarchio)
        : tingi(base, TINTE[inchiostroMarchio] || TINTE.bianco);
    }
    return tinteLogo[chiave];
  }

  /* Il marchio tinto di un colore solo, con la sua trasparenza: source-in tiene la forma e cambia il colore. */
  function tingi(img, colore) {
    var tela = document.createElement("canvas");
    tela.width = img.naturalWidth;
    tela.height = img.naturalHeight;
    var c = tela.getContext("2d");
    c.drawImage(img, 0, 0);
    c.globalCompositeOperation = "source-in";
    c.fillStyle = "rgb(" + colore + ")";
    c.fillRect(0, 0, tela.width, tela.height);
    return tela;
  }

  /* Il marchio tinto con la sfumatura di una tavolozza, da sinistra a destra, come il marchio in alto nell'app. */
  function tingiSfumato(img, tavolozza) {
    var tela = document.createElement("canvas");
    tela.width = img.naturalWidth;
    tela.height = img.naturalHeight;
    var c = tela.getContext("2d");
    c.drawImage(img, 0, 0);
    c.globalCompositeOperation = "source-in";
    c.fillStyle = sfumaturaDi(c, tavolozza, 0, tela.width);
    c.fillRect(0, 0, tela.width, tela.height);
    return tela;
  }

  /* La sfumatura di una tavolozza su un tratto orizzontale: l'accento fino a SFUMA_DA, il dettaglio da SFUMA_A. */
  function sfumaturaDi(c, tavolozza, da, larghezza) {
    var due = TAVOLOZZE[tavolozza];
    var sfumatura = c.createLinearGradient(da, 0, da + larghezza, 0);
    sfumatura.addColorStop(0, "rgb(" + due[0] + ")");
    sfumatura.addColorStop(SFUMA_DA, "rgb(" + due[0] + ")");
    sfumatura.addColorStop(SFUMA_A, "rgb(" + due[1] + ")");
    sfumatura.addColorStop(1, "rgb(" + due[1] + ")");
    return sfumatura;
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
    cornice.dataset.maschera = maschera;
    cornice.classList.toggle("has-one-mask", MASCHERE.length < 2);
    cornice.addEventListener("click", function (event) {
      if (appenaTrascinato) {
        appenaTrascinato = false;
        return;
      }
      if (MASCHERE.length < 2) {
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
   * Una scritta sulla sua tela, alla misura che ha. Le funzioni che la disegnano scrivono su ctx, quindi ctx diventa per un
   * momento la tela del pezzo, e poi torna quella della cartolina. Ingrandita, si scrive due volte: la prima dice dov'e' il
   * suo centro (scatole), la seconda la scrive grande attorno a quel centro - una tela ingrandita col transform e basta,
   * a tre volte, ha le lettere morbide.
   */
  function disegnaPezzo(nome) {
    var tela = strati[nome];
    // Anche un pezzo da solo («Rimetti», il pizzico) non si dipinge su una cartolina senza marchio: si ferma come disegna.
    if (senzaMarchio) {
      return;
    }
    if (!tela) {
      return;
    }
    var cartolina = ctx;
    var o = spostamenti[nome];
    ctx = tela.getContext("2d");
    ctx.clearRect(0, 0, G.W, G.H);
    scriviPezzo(nome);
    var c = centro(nome);
    drawnAt[nome] = c;
    if (c && o.s !== 1) {
      ctx.clearRect(0, 0, G.W, G.H);
      ctx.save();
      ctx.translate(G.W / 2, G.H / 2);
      ctx.scale(o.s, o.s);
      ctx.translate(-c.x, -c.y);
      scriviPezzo(nome);
      ctx.restore();
      drawnAt[nome] = { x: G.W / 2, y: G.H / 2 };
    }
    disegnata[nome] = o.s;
    ctx = cartolina;
  }

  function scriviPezzo(nome) {
    if (nome === "info") {
      numeri("left");
    } else if (nome === "info2") {
      numeri("right");
    } else if (nome === "muscoli") {
      bodies();
    } else {
      titoloECoppa();
    }
  }

  function nuoviSpostamenti() {
    return { info: freshPiece(), info2: freshPiece(), titolo: freshPiece(), muscoli: freshPiece() };
  }

  /* The workout's card the server wrote: the sport's icon, the name, the day, the Racing figures, the tiles of the others. */
  function readFace() {
    var face = sheet.querySelector("[data-story-face]");
    if (!face) {
      return null;
    }
    var icon = face.querySelector("[data-face-icon] svg");
    var tiles = [];
    face.querySelectorAll(".metric-grid > li").forEach(function (li) {
      if (li.classList.contains("metric-muscles")) {
        tiles.push({ kind: "muscles" });
        return;
      }
      var label = li.querySelector(".metric-label");
      // The line, not the heart icon of the label: the line's drawing is the one that stretches.
      var heart = li.classList.contains("metric-heart") ? li.querySelector("svg[preserveAspectRatio] path") : null;
      var value = li.querySelector(".metric-value");
      tiles.push({
        hero: li.classList.contains("metric-volume") || li.classList.contains("metric-distance"),
        kind: heart ? "heart" : "metric",
        label: label ? label.textContent.trim().toUpperCase() : "",
        value: value ? value.textContent.trim() : "",
        missing: !!(value && value.classList.contains("metric-missing")),
        path: heart ? new Path2D(heart.getAttribute("d")) : null,
        box: heart ? heart.ownerSVGElement.getAttribute("viewBox").split(" ").map(Number) : null
      });
    });
    return {
      icon: icon,
      img: null,
      title: (face.querySelector("[data-face-title]") || {}).textContent || "",
      racing: Array.prototype.map.call(face.querySelectorAll("[data-face-racing] li"), function (li) {
        return { label: li.dataset.label.toUpperCase(), value: li.dataset.value };
      }),
      heart: (function () {
        var line = face.querySelector("svg[data-face-heart] path");
        var data = line ? line.ownerSVGElement.dataset : {};
        return line ? { kind: "heart", label: (data.label || "").toUpperCase(),
          path: new Path2D(line.getAttribute("d")),
          box: line.ownerSVGElement.getAttribute("viewBox").split(" ").map(Number) } : null;
      })(),
      muscles: Array.prototype.map.call(face.querySelectorAll("[data-face-muscles] li"), function (li) {
        return { name: li.dataset.name, percent: Number(li.dataset.percent) || 0 };
      }),
      tiles: tiles
    };
  }

  /* An icon of the page as an image for the canvas, in one colour: the SVG with its currentColor written in. */
  function iconImage(svg, colour) {
    return new Promise(function (done) {
      if (!svg) {
        done(null);
        return;
      }
      var copy = svg.cloneNode(true);
      copy.setAttribute("xmlns", "http://www.w3.org/2000/svg");
      copy.setAttribute("width", "96");
      copy.setAttribute("height", "96");
      copy.setAttribute("color", colour);
      var img = new Image();
      img.addEventListener("load", function () { done(img); });
      img.addEventListener("error", function () { done(null); });
      img.src = "data:image/svg+xml;charset=utf-8," + encodeURIComponent(new XMLSerializer().serializeToString(copy));
    });
  }

  /* The colour of the Racing card's icon, line and bars: the chosen palette's accent. */
  function cardAccent() {
    return CARD_ACCENTS[cardPalette] || CARD_ACCENTS.pink;
  }

  function faceReady() {
    if (!faccia) {
      return Promise.resolve();
    }
    return iconImage(faccia.icon, "#ffffff").then(function (img) { faccia.img = img; });
  }

  function roundedRect(x, y, w, h, r) {
    ctx.beginPath();
    ctx.moveTo(x + r, y);
    ctx.arcTo(x + w, y, x + w, y + h, r);
    ctx.arcTo(x + w, y + h, x, y + h, r);
    ctx.arcTo(x, y + h, x, y, r);
    ctx.arcTo(x, y, x + w, y, r);
    ctx.closePath();
  }

  /* A line of text cut with an ellipsis to the room it has. */
  function fitted(text, room) {
    if (ctx.measureText(text).width <= room) {
      return text;
    }
    var cut = text;
    while (cut.length > 1 && ctx.measureText(cut + "…").width > room) {
      cut = cut.slice(0, -1);
    }
    return cut + "…";
  }

  /* The workout's card, as the numbers' piece: it stands where the numbers stand, above the name the athlete writes. */
  function workoutCard() {
    if (cardLook === "editoriale") {
      editorialCard();
    } else if (cardLook === "biglietto") {
      ticketCard();
    } else if (cardLook === "tecnica") {
      specCard();
    } else {
      racingCard();
    }
  }

  /* The letters of a big number: the app's, or the Racing card's. */
  var PLAIN = { before: "", unit: 600, family: "'Inter Tight'" };
  var RACING = { before: "italic ", unit: 700, family: "'Barlow Condensed'" };

  /*
   * How dark it gets under the Racing card, and its colour: white words stay readable on snow. It adds up with vignetta():
   * at 0.82 over the old vignette the foot of the photo was black (23/12).
   */
  var SHADE = 0.72;
  var SHADE_INK = "5, 7, 14";
  /* The black at the foot of the Racing card (26/12: «rimetti il nero sfumato in basso»): it adds up with SHADE at the edge. */
  var FOOT = 0.8;

  function onRacing() {
    return disposizione === "carta" && !!faccia && cardLook === "racing";
  }

  /*
   * The dark under the Racing card (22/12, Luca: «molto sfumato come nell'esempio», then «rimpicciolita non deve mostrare
   * contorni»). It has no sides: always as wide as the postcard. It fades in above the card, and runs to the foot while the card
   * stands in the lower part, darker and darker to the edge (FOOT, 26/12); moved up, it fades out below. It follows the card's
   * place, size and turn.
   */
  function racingShade(c) {
    var box = scatole.info;
    var o = spostamenti.info;
    if (!onRacing() || !box || o.via) {
      return;
    }
    var tall = (box.h * Math.abs(Math.cos(o.r || 0)) + box.w * Math.abs(Math.sin(o.r || 0))) * o.s;
    var top = box.y + box.h / 2 + o.y - tall / 2;
    var bottom = top + tall;
    var from = top - 160 - tall * 0.4;
    // Below the card: all the dark down to the edge within a quarter of the postcard, and less and less over the next quarter.
    var quarter = G.H / 4;
    var end = Math.min(G.H, bottom + 2 * quarter);
    var left = 1 - softStep((G.H - bottom - quarter) / quarter);
    var full = top + tall * 0.25;
    var shade = c.createLinearGradient(0, from, 0, end);
    function stop(y, strength) {
      shade.addColorStop(Math.max(0, Math.min(1, (y - from) / (end - from))),
        "rgba(" + SHADE_INK + ", " + (SHADE * strength).toFixed(3) + ")");
    }
    for (var i = 0; i <= 8; i++) {
      stop(from + (full - from) * i / 8, softStep(i / 8));
    }
    for (var j = 0; j <= 8; j++) {
      stop(bottom + (end - bottom) * j / 8, 1 - (1 - left) * softStep(j / 8));
    }
    c.fillStyle = shade;
    c.fillRect(0, from, G.W, end - from);
    // The foot: from the middle of the card it darkens to the edge, as long as the card stands low.
    var footFrom = Math.min(top + tall / 2, G.H - 160);
    if (left <= 0 || footFrom >= G.H) {
      return;
    }
    var foot = c.createLinearGradient(0, footFrom, 0, G.H);
    for (var k = 0; k <= 8; k++) {
      foot.addColorStop(k / 8, "rgba(" + SHADE_INK + ", " + (FOOT * left * softStep(k / 8)).toFixed(3) + ")");
    }
    c.fillStyle = foot;
    c.fillRect(0, footFrom, G.W, G.H - footFrom);
  }

  /* From 0 to 1 without a corner at either end: a straight ramp shows where it starts and where it stops. */
  function softStep(t) {
    var x = Math.max(0, Math.min(1, t));
    return x * x * (3 - 2 * x);
  }

  /*
   * The dark on the screen: a small canvas stretched as large as the postcard - it only changes from top to bottom - painted
   * again at every move of the finger, under the postcard so the logo stays lit.
   */
  function showShade() {
    if (!shadeLayer) {
      return;
    }
    var on = onRacing() && !!scatole.info && !spostamenti.info.via;
    shadeLayer.classList.toggle("is-on", on);
    if (!on) {
      return;
    }
    var c = shadeLayer.getContext("2d");
    c.setTransform(shadeLayer.width / G.W, 0, 0, shadeLayer.height / G.H, 0, 0);
    c.clearRect(0, 0, G.W, G.H);
    racingShade(c);
  }

  /* A line in the Racing letters, smaller until it fits its room; returns how wide it came out. */
  function racingWords(text, x, y, size, room, colour, weight) {
    var s = size;
    function set() {
      ctx.font = RACING.before + (weight || 700) + " " + Math.round(s) + "px " + RACING.family;
    }
    set();
    while (s > size * 0.6 && ctx.measureText(text).width > room) {
      s -= 1;
      set();
    }
    var shown = fitted(text, room);
    ctx.fillStyle = colour;
    ctx.fillText(shown, x, y);
    return ctx.measureText(shown).width;
  }

  /*
   * The Racing card (22/12, Luca: «Racing, al posto della carta App», «Anche le corsa e altri sport»), without a box, straight on
   * the photo: the sport, the figure that counts large, and at the foot the heart line with time and pace beside it, or the
   * muscles that worked most with the other figures in a row. Icon, bars and line in the palette's colour. In canvas pixels.
   * Every word and number starts on the chosen edge, left or right (31/12, Luca: «tutti i numeri e font allineati al bordo dx o
   * al bordo sx uguali»); the heart line still runs left to right. No day since 26/12, no average heart rate and no calories
   * beside the line since 31/12.
   */
  /** The height of the Racing card's heart line, in canvas pixels: 80 until 26/12, when it read as a straight line. */
  var RACING_HEART_H = 128;
  /* The room between time and pace and the heart line (31/12: «stessi margini»). */
  var RACING_GAP = 72;
  /*
   * Where the big figure stands under the sport's name, and, with the heart line, how far the rule sits under it and the foot under
   * the rule; nothing is left under the foot (31/12: «la linea è attaccata a km e c'è troppo margine sotto», then «abbassa i km e
   * metti meno margine sopra e sotto linea»).
   */
  var RACING_HERO = 228;
  var RACING_RULE = 40;
  var RACING_UNDER_RULE = 40;
  /* How far the slanted letters lean past their box: on the right edge a figure ends this much inside, so «km» does not stick out. */
  var RACING_SLANT = 8;

  function racingCard() {
    var white = "#ffffff";
    var soft = "rgba(255, 255, 255, 0.74)";
    var accent = cardAccent();
    var hero = faccia.racing[0];
    var muscles = faccia.muscles.slice(0, 4);
    var heart = muscles.length ? null : faccia.heart;
    // With the heart line, the calories go and time and pace stand beside it (31/12); without it they stay in a row.
    var aside = heart ? faccia.racing.slice(1).filter(function (f) { return !isCalories(f); }).slice(0, 2) : [];
    var row = heart ? [] : faccia.racing.slice(1, 4);
    var stackW = racingStackWidth(aside);
    var footH = muscles.length ? 48 + Math.ceil(muscles.length / 2) * 80
      : (heart ? RACING_RULE + 2 + RACING_UNDER_RULE + Math.max(RACING_HEART_H + 48, aside.length * 128 - 16) : 0);
    var w = G.W - 2 * G.MARGIN;
    var h = 88 + (hero ? RACING_HERO : 0) + (row.length ? 168 : 0) + footH;
    var x = G.MARGIN;
    var y = q.value + 16 - h;
    scatole.info = { x: x, y: y, w: w, h: h };
    var right = allineamento === "destra";
    var edge = right ? x + w : x;
    ctx.save();
    ctx.textBaseline = "alphabetic";
    // The sport on the card's edge and the icon on its inner side, so that every word and number starts on one edge (31/12).
    ctx.textAlign = right ? "right" : "left";
    var titleW = racingWords(faccia.title.toUpperCase(), edge, y + 64, 80, w - 96, white, 800);
    iconIn(faccia.img, accent, right ? edge - titleW - 96 : edge + titleW + 24, y + 2, 72);
    var top = y + 88;
    if (hero) {
      // No label over the big figure since 31/12 («togli distanza»): its unit says what it is.
      ctx.textAlign = "left";
      numberWithUnit(hero.value, right ? edge - RACING_SLANT : x - 4, top + RACING_HERO, 240, w, white, white, 800, RACING, right);
      top += RACING_HERO;
    }
    row.forEach(function (figure, i) {
      var cx = right ? x + (i + 1) * w / 3 : x + i * w / 3;
      ctx.textAlign = right ? "right" : "left";
      racingWords(figure.label, cx, top + 72, 32, w / 3 - 24, soft);
      ctx.textAlign = "left";
      numberWithUnit(figure.value, right ? cx - RACING_SLANT : cx, top + 152, 88, w / 3 - 24, white, soft, 700, RACING, right);
    });
    top += row.length ? 168 : 0;
    if (footH) {
      ctx.fillStyle = "rgba(255, 255, 255, 0.24)";
      ctx.fillRect(x, top + (heart ? RACING_RULE : 32), w, 2);
    }
    if (muscles.length) {
      racingMuscles(muscles, x, top + 48, w, accent, white, soft);
    } else if (heart) {
      racingHeart(heart, aside, stackW, x, top + RACING_RULE + 2 + RACING_UNDER_RULE, w, right, accent, white, soft);
    }
    ctx.textAlign = "left";
    ctx.restore();
  }

  /*
   * The foot of the Racing card with a heart line (31/12, Luca's sketches): time over pace on the card's edge, the line in the
   * rest with as much room between them as under them, and the line's label on the far edge, opposite the figures.
   */
  function racingHeart(heart, aside, stackW, x, y, w, right, accent, white, soft) {
    var edge = right ? x + w : x;
    var lineW = aside.length ? w - stackW - RACING_GAP : w;
    var lineX = right || !aside.length ? x : x + stackW + RACING_GAP;
    var tall = Math.max(RACING_HEART_H + 48, aside.length * 128 - 16);
    ctx.textAlign = right ? "left" : "right";
    racingWords(heart.label, right ? lineX : lineX + lineW, y + 26, 32, lineW, soft);
    heartLine(heart, lineX, y + 48, lineW, tall - 48, accent);
    aside.forEach(function (figure, i) {
      var ty = y + i * 128;
      ctx.textAlign = right ? "right" : "left";
      racingWords(figure.label, edge, ty + 26, 32, stackW, soft);
      ctx.textAlign = "left";
      numberWithUnit(figure.value, right ? edge - RACING_SLANT : edge, ty + 104, 88, stackW, white, soft, 700, RACING, right);
    });
  }

  /* How wide time and pace come out beside the heart line, in the Racing letters, capped at a third of the card. */
  function racingStackWidth(aside) {
    var widest = 0;
    aside.forEach(function (figure) {
      ctx.font = RACING.before + "700 32px " + RACING.family;
      widest = Math.max(widest, ctx.measureText(figure.label).width, valueWidth(figure.value, 88, 700, RACING));
    });
    return Math.min(Math.ceil(widest), (G.W - 2 * G.MARGIN) / 3);
  }

  /* The calories, told by their unit: the server writes «712 kcal», in every language. */
  function isCalories(figure) {
    return / kcal$/.test(figure.value || "");
  }

  /* The muscles that worked most, two by two: the name, its share, and the bar under them. */
  function racingMuscles(muscles, x, y, w, accent, white, soft) {
    var gap = 56;
    var col = (w - gap) / 2;
    var most = barScaleTop(muscles.reduce(function (top, m) { return Math.max(top, m.percent); }, 0));
    muscles.forEach(function (m, i) {
      var mx = x + (i % 2) * (col + gap);
      var my = y + Math.floor(i / 2) * 80;
      ctx.textAlign = "right";
      var share = racingWords(m.percent + "%", mx + col, my + 44, 36, col / 3, soft);
      ctx.textAlign = "left";
      racingWords(m.name.toUpperCase(), mx, my + 44, 36, col - share - 16, white);
      ctx.fillStyle = "rgba(255, 255, 255, 0.2)";
      roundedRect(mx, my + 56, col, 8, 4);
      ctx.fill();
      ctx.fillStyle = accent;
      roundedRect(mx, my + 56, Math.max(8, col * Math.min(1, m.percent / most)), 8, 4);
      ctx.fill();
    });
  }

  /* ---- The three black-and-white cards (18/12, Luca: «monocromatici [...] bianco e nero», «anche versioni con informazioni
     in riga anziché tabella 2x2»). Sizes in the phone's points times CARD_K, as the app's card. ---- */

  var MONO = { white: "#f5f5f2", ink: "#0b0b0b" };

  /*
   * The two faces of the black-and-white cards (18/12, Luca: «entrambe devono essere selezionabili sia bianche che nere»):
   * black with white ink, or white paper with black ink. Every colour of the three cards comes from here.
   */
  var INKS = {
    nero: { face: "rgba(0, 0, 0, 0.9)", edge: "rgba(255, 255, 255, 0.4)", ink: "#f5f5f2", grey: "#9a9a96",
      line: "rgba(255, 255, 255, 0.14)", rule: "rgba(255, 255, 255, 0.24)", soft: "#dddddd",
      track: "rgba(255, 255, 255, 0.12)", dash: "rgba(255, 255, 255, 0.3)" },
    bianco: { face: "#f5f5f2", edge: "rgba(0, 0, 0, 0.25)", ink: "#0b0b0b", grey: "#666666",
      line: "rgba(0, 0, 0, 0.16)", rule: "rgba(0, 0, 0, 0.3)", soft: "#333333",
      track: "rgba(0, 0, 0, 0.12)", dash: "rgba(0, 0, 0, 0.3)" }
  };

  /*
   * The accent of each of the app's palettes, as app.css writes it (18/12, Luca: «selezionabile con palette dell'app»; 22/12, on
   * the Racing card: «linea battito [...] colore della palette selezionata e anche icona alta»).
   */
  var CARD_ACCENTS = { pink: "#ff009f", atomic: "#ff5c23", chrome: "#a78bff", neon: "#39ff14", tiffany: "#14c8bf" };

  /* The figures that are numbers on the card, without the muscles and the heart line. */
  function figuresOf() {
    return faccia.tiles.filter(function (t) { return t.kind === "metric" && !t.missing; });
  }

  /* The big figure: the volume of a gym workout, the distance of the rest, or the first. */
  function heroOf() {
    var figures = figuresOf();
    return figures.filter(function (t) { return t.hero; })[0] || figures[0] || null;
  }

  function hasMuscles() {
    return faccia.tiles.some(function (t) { return t.kind === "muscles"; }) && chosenAll().length > 0;
  }

  function heartOf() {
    return faccia.tiles.filter(function (t) { return t.kind === "heart"; })[0] || faccia.heart || null;
  }

  function chosenAll() {
    return ["front", "back"].filter(function (v) { return corpi[v] && corpi[v].img; });
  }

  /* «9.480 kg» as the number and its unit, drawn in two sizes; a value without a number stays whole. */
  function splitUnit(value) {
    var m = /^([0-9][0-9.,:]*)\s*(.*)$/.exec(value || "");
    return m ? { n: m[1], u: m[2] } : { n: value || "", u: "" };
  }

  /*
   * A number with its unit, at most `room` wide: both shrink together until they fit. In the letters given, or the app's. It
   * starts at x; with `endsAtX` it ends there, the unit first and the number on the edge («km 7,00»).
   */
  function numberWithUnit(value, x, y, size, room, colour, unitColour, weight, letters, endsAtX) {
    var parts = splitUnit(value);
    var s = size;
    var type = letters || PLAIN;
    function setNumber() {
      ctx.font = type.before + weight + " " + Math.round(s) + "px " + type.family;
    }
    function setUnit() {
      ctx.font = type.before + type.unit + " " + Math.round(s * 0.42) + "px " + type.family;
    }
    function unitWidth() {
      setNumber();
      var w = ctx.measureText(parts.n).width;
      if (parts.u) {
        setUnit();
        w += s * 0.1 + ctx.measureText(parts.u).width;
      }
      return w;
    }
    while (s > size * 0.5 && unitWidth() > room) {
      s -= 1;
    }
    var at = endsAtX ? x - unitWidth() : x;
    if (endsAtX && parts.u) {
      // Ending on the edge, the unit comes first and the number touches the edge (31/12: «allineati a dx metti km e poi il numero»).
      setUnit();
      ctx.fillStyle = unitColour;
      ctx.fillText(parts.u, at, y);
      var uw = ctx.measureText(parts.u).width;
      setNumber();
      ctx.fillStyle = colour;
      ctx.fillText(parts.n, at + uw + s * 0.1, y);
      return s;
    }
    setNumber();
    ctx.fillStyle = colour;
    ctx.fillText(parts.n, at, y);
    if (parts.u) {
      var nw = ctx.measureText(parts.n).width;
      setUnit();
      ctx.fillStyle = unitColour;
      ctx.fillText(parts.u, at + nw + s * 0.1, y);
    }
    return s;
  }

  /* A small label in spaced capitals, shrunk to its room. */
  function spacedLabel(text, x, y, size, room, colour) {
    var s = size;
    var spacing = 0.24;
    while (s > size * 0.6 && spacedWidth(text, s) > room) {
      s -= 0.5;
    }
    ctx.fillStyle = colour;
    var at = x;
    ctx.font = "500 " + Math.round(s) + "px Jost";
    for (var i = 0; i < text.length; i++) {
      ctx.fillText(text[i], at, y);
      at += ctx.measureText(text[i]).width + s * spacing;
    }
  }

  /* One side of the figure in black and white: the body dark (or light, on paper), the worked muscles white (or black), the
     more worked the brighter. The body is shaded on a canvas of its own: a canvas filter is not on every phone. */
  var shaded = {};
  function drawSideMono(body, x, y, h, onPaper) {
    var key = body.src + (onPaper ? "|paper" : "|dark");
    var tinted = shaded[key];
    if (!tinted) {
      tinted = document.createElement("canvas");
      tinted.width = body.img.naturalWidth || body.w;
      tinted.height = body.img.naturalHeight || body.h;
      var t = tinted.getContext("2d");
      t.drawImage(body.img, 0, 0, tinted.width, tinted.height);
      t.globalCompositeOperation = "source-atop";
      t.fillStyle = onPaper ? "rgba(255, 255, 255, 0.55)" : "rgba(0, 0, 0, 0.7)";
      t.fillRect(0, 0, tinted.width, tinted.height);
      shaded[key] = tinted;
    }
    var scale = h / body.h;
    ctx.drawImage(tinted, x, y, body.w * scale, h);
    ctx.save();
    ctx.translate(x, y);
    ctx.scale(scale, scale);
    var n = body.shapes.length;
    body.shapes.forEach(function (shape, i) {
      ctx.globalAlpha = 0.35 + 0.65 * (i + 1) / n;
      ctx.fillStyle = onPaper ? MONO.ink : MONO.white;
      ctx.fill(shape.path);
    });
    ctx.restore();
    ctx.globalAlpha = 1;
  }

  /* How wide both sides are, standing h tall. */
  function figuresWidth(h) {
    var sides = chosenAll();
    return sides.reduce(function (a, v) { return a + corpi[v].w * h / corpi[v].h; }, 0)
      + 10 * CARD_K * Math.max(0, sides.length - 1);
  }

  /* Both sides, standing h tall and centred on cx; returns how wide they are. */
  function figuresAt(cx, y, h) {
    var mono = figureTone === "bn";
    var onPaper = cardInk === "bianco";
    var sides = chosenAll();
    var gap = 10 * CARD_K;
    var widths = sides.map(function (v) { return corpi[v].w * h / corpi[v].h; });
    var total = widths.reduce(function (a, b) { return a + b; }, 0) + gap * Math.max(0, sides.length - 1);
    var x = cx - total / 2;
    sides.forEach(function (v, i) {
      if (mono) {
        drawSideMono(corpi[v], x, y, h, onPaper);
      } else {
        drawSide(corpi[v], x, y, h);
      }
      x += widths[i] + gap;
    });
    return total;
  }

  /* The heart line in a box, in one colour. */
  function heartLine(tile, x, y, w, h, colour) {
    var b = tile.box;
    // The path is stretched, not the pen: a pen stretched with it drew a line thicker where it climbs.
    var line = new Path2D();
    line.addPath(tile.path, new DOMMatrix([w / b[2], 0, 0, h / b[3], x - b[0] * w / b[2], y - b[1] * h / b[3]]));
    ctx.save();
    ctx.strokeStyle = colour;
    ctx.lineWidth = 1.8 * CARD_K;
    ctx.lineJoin = "round";
    ctx.lineCap = "round";
    ctx.stroke(line);
    ctx.restore();
  }

  /* An icon of the face in one colour: the image made once, repainted. */
  var mono = {};
  function iconIn(img, colour, x, y, size) {
    if (!img) {
      return;
    }
    var key = img.src.length + "|" + colour + "|" + img.src.slice(-40);
    var tinted = mono[key];
    if (!tinted) {
      tinted = document.createElement("canvas");
      tinted.width = 96;
      tinted.height = 96;
      var t = tinted.getContext("2d");
      t.drawImage(img, 0, 0, 96, 96);
      t.globalCompositeOperation = "source-in";
      t.fillStyle = colour;
      t.fillRect(0, 0, 96, 96);
      mono[key] = tinted;
    }
    ctx.drawImage(tinted, x, y, size, size);
  }

  /*
   * The figures as a table: two by two with hairlines, or one row with a hairline between them. Returns the height used.
   * `look` gives the colours and sizes.
   */
  function figureTable(values, x, y, w, look, filler) {
    var k = CARD_K;
    if (!values.length) {
      return 0;
    }
    var inRow = cardFigures === "riga";
    var cols = inRow ? values.length : 2;
    var rows = Math.ceil(values.length / cols);
    var cellW = w / cols;
    var cellH = (inRow ? look.rowH : look.cellH) * k;
    var row = inRow ? rowCells(values, w, look) : null;
    values.forEach(function (v, i) {
      var cx = row ? x + row.at[i] : x + (i % cols) * cellW;
      var cy = y + Math.floor(i / cols) * cellH;
      var cw = row ? row.w[i] : cellW;
      var inset = (i % cols === 0 ? 0 : look.inset) * k;
      spacedLabel(v.label, cx + inset, cy + look.labelAt * k, look.label * k * (row ? row.scale : 1), cw - inset - 8 * k,
        look.labelColour);
      numberWithUnit(v.value, cx + inset, cy + look.valueAt * k, (inRow ? look.rowValue * row.scale : look.value) * k,
        cw - inset - 12 * k, look.valueColour, look.unitColour, look.weight);
      ctx.fillStyle = look.lineColour;
      if (i % cols !== 0) {
        ctx.fillRect(cx, cy + 6 * k, 2, cellH - 12 * k);
      }
      if (look.rowLines && Math.floor(i / cols) < rows) {
        ctx.fillRect(cx, cy + cellH - 1, cw, 2);
      }
    });
    // The cell a grid leaves empty takes the heart line, when there is one and it is not drawn elsewhere (18/12).
    if (filler && !inRow && values.length % 2 === 1) {
      var ex = x + cellW;
      var ey = y + (rows - 1) * cellH;
      var inset = look.inset * k;
      spacedLabel(filler.label, ex + inset, ey + look.labelAt * k, look.label * k, cellW - inset - 8 * k, look.labelColour);
      heartLine(filler, ex + inset, ey + (look.labelAt + 8) * k, cellW - inset - 8 * k,
        cellH - (look.labelAt + 16) * k, look.valueColour);
      ctx.fillStyle = look.lineColour;
      ctx.fillRect(ex, ey + 6 * k, 2, cellH - 12 * k);
      if (look.rowLines) {
        ctx.fillRect(ex, ey + cellH - 1, cellW, 2);
      }
    }
    return rows * cellH;
  }

  /*
   * The cells of a row of figures, each as wide as its label or its value needs (31/12: «Zona 4 · 147 bpm» ran off the card and
   * «Passo medio» shrank on its own until it touched «Zona FC»). What is left over is shared out; when the row does not fit,
   * every label and value shrinks by the same scale, so the row stays even. Returns the cells' starts, widths and the scale.
   */
  function rowCells(values, w, look) {
    var k = CARD_K;
    var need = values.map(function (v, i) {
      var inset = (i === 0 ? 0 : look.inset) * k;
      return inset + Math.max(spacedWidth(v.label, look.label * k) + 8 * k,
        valueWidth(v.value, look.rowValue * k, look.weight) + 12 * k) + 8 * k;
    });
    var total = need.reduce(function (a, b) { return a + b; }, 0);
    var scale = Math.min(1, w / total);
    var spare = Math.max(0, w - total) / values.length;
    var at = [];
    var widths = [];
    var from = 0;
    need.forEach(function (n) {
      at.push(from);
      widths.push(n * scale + spare);
      from += n * scale + spare;
    });
    return { at: at, w: widths, scale: scale };
  }

  /* How wide a label in spaced capitals comes out at this size, as spacedLabel draws it. */
  function spacedWidth(text, size) {
    ctx.font = "500 " + Math.round(size) + "px Jost";
    var total = 0;
    for (var j = 0; j < text.length; j++) {
      total += ctx.measureText(text[j]).width + size * 0.24;
    }
    return total;
  }

  /* How wide a value with its unit comes out at this size, as numberWithUnit draws it (the plain letters unless told). */
  function valueWidth(value, size, weight, letters) {
    var type = letters || PLAIN;
    var parts = splitUnit(value);
    ctx.font = type.before + weight + " " + Math.round(size) + "px " + type.family;
    var width = ctx.measureText(parts.n).width;
    if (parts.u) {
      ctx.font = type.before + type.unit + " " + Math.round(size * 0.42) + "px " + type.family;
      width += size * 0.1 + ctx.measureText(parts.u).width;
    }
    return width;
  }

  /* A: black, the big figure, the figures or the heart line in the middle, the rest in a row (or two by two) under a rule. */
  function editorialCard() {
    var k = CARD_K;
    var P = INKS[cardInk] || INKS.nero;
    var w = CARD_W;
    var pad = 24 * k;
    var hero = heroOf();
    var rest = figuresOf().filter(function (t) { return t !== hero; });
    var heart = heartOf();
    var artH = hasMuscles() ? 150 * k : (heart ? 72 * k : 0);
    var look = { label: 10, labelAt: 12, value: 24, rowValue: 22, valueAt: 46, cellH: 64, rowH: 60, inset: 16,
      labelColour: P.grey, valueColour: P.ink, unitColour: P.grey, lineColour: P.line, weight: 600 };
    var tableH = rest.length ? ((cardFigures === "riga" ? 1 : Math.ceil(rest.length / 2)) *
      (cardFigures === "riga" ? look.rowH : look.cellH) * k) : 0;
    var h = pad + 36 * k + (hero ? 80 * k : 0) + (artH ? artH + 16 * k : 0) + (tableH ? 24 * k + tableH : 0) + pad;
    var x = (G.W - w) / 2;
    var y = q.value + 16 - h;
    scatole.info = { x: x, y: y, w: w, h: h };
    ctx.save();
    roundedRect(x, y, w, h, 24 * k);
    ctx.fillStyle = P.face;
    ctx.fill();
    ctx.lineWidth = 4;
    ctx.strokeStyle = P.edge;
    ctx.stroke();
    ctx.textAlign = "left";
    ctx.textBaseline = "alphabetic";
    var top = y + pad;
    ctx.fillStyle = P.ink;
    ctx.font = "400 " + Math.round(30 * k) + "px Jost";
    ctx.fillText(fitted(faccia.title, w - 2 * pad - 48 * k), x + pad, top + 28 * k);
    iconIn(faccia.img, P.ink, x + w - pad - 32 * k, top, 32 * k);
    top += 36 * k;
    if (hero) {
      numberWithUnit(hero.value, x + pad, top + 72 * k, 64 * k, w - 2 * pad, P.ink, P.grey, 800);
      top += 80 * k;
    }
    if (artH) {
      top += 16 * k;
      if (hasMuscles()) {
        figuresAt(x + w / 2, top, artH);
      } else {
        heartLine(heart, x + pad, top, w - 2 * pad, artH, P.ink);
      }
      top += artH;
    }
    if (tableH) {
      top += 12 * k;
      ctx.fillStyle = P.rule;
      ctx.fillRect(x + pad, top, w - 2 * pad, 2);
      top += 12 * k;
      figureTable(rest, x + pad, top, w - 2 * pad, look, hasMuscles() ? heart : null);
    }
    ctx.restore();
  }

  /* B: a paper ticket, black ink on white, the stub with the sport's icon behind a dashed line, the figures in a table. */
  function ticketCard() {
    var k = CARD_K;
    var P = INKS[cardInk] || INKS.nero;
    var w = CARD_W;
    var stub = 72 * k;
    var pad = 16 * k;
    var values = figuresOf();
    var heart = heartOf();
    var look = { label: 9, labelAt: 18, value: 24, rowValue: 22, valueAt: 48, cellH: 62, rowH: 60, inset: 12,
      labelColour: P.grey, valueColour: P.ink, unitColour: P.ink, lineColour: P.line, weight: 800,
      rowLines: true };
    var inRow = cardFigures === "riga";
    var tableH = (inRow ? 1 : Math.ceil(values.length / 2)) * (inRow ? look.rowH : look.cellH) * k;
    var h = pad + 64 * k + 2 * k + tableH + pad;
    var x = (G.W - w) / 2;
    var y = q.value + 16 - h;
    scatole.info = { x: x, y: y, w: w, h: h };
    ctx.save();
    roundedRect(x, y, w, h, 20 * k);
    ctx.fillStyle = P.face;
    ctx.fill();
    ctx.lineWidth = 4;
    ctx.strokeStyle = P.edge;
    ctx.stroke();
    // The stub: a dashed line and the icon.
    ctx.strokeStyle = P.dash;
    ctx.lineWidth = 2 * k;
    ctx.setLineDash([6 * k, 5 * k]);
    ctx.beginPath();
    ctx.moveTo(x + stub, y);
    ctx.lineTo(x + stub, y + h);
    ctx.stroke();
    ctx.setLineDash([]);
    iconIn(faccia.img, P.ink, x + stub / 2 - 16 * k, y + h / 2 - 16 * k, 32 * k);
    var mx = x + stub + 20 * k;
    var mw = w - stub - 20 * k - pad;
    ctx.textAlign = "left";
    ctx.textBaseline = "alphabetic";
    ctx.fillStyle = P.ink;
    var artW = hasMuscles() ? figuresWidth(58 * k) + 8 * k : (heart ? 80 * k : 0);
    ctx.font = "500 " + Math.round(26 * k) + "px Jost";
    ctx.fillText(fitted(faccia.title, mw - artW - 8 * k), mx, y + pad + 40 * k);
    if (hasMuscles()) {
      figuresAt(mx + mw - artW / 2, y + pad, 58 * k);
    } else if (heart) {
      heartLine(heart, mx + mw - artW, y + pad + 8 * k, artW, 40 * k, P.ink);
    }
    var top = y + pad + 64 * k;
    ctx.fillStyle = P.ink;
    ctx.fillRect(mx, top, mw, 2 * k);
    figureTable(values, mx, top + 2 * k, mw, look, hasMuscles() ? heart : null);
    ctx.restore();
  }

  /*
   * The end of the muscle bars' scale: the highest share rounded up to the next five (19/12, Luca: «messa sul 100% c'è troppa
   * poca differenza e le barre sono troppo vuote»; 24% fills a scale of 25, 38% one of 40, the others in proportion).
   */
  function barScaleTop(most) {
    return Math.max(5, Math.ceil(most / 5) * 5);
  }

  /* C: a spec sheet, black with hairlines: the icon in a circle and the name, the figures in cells, then the figures of the
     body with the bars of the four muscles that worked most, or the heart line. */
  function specCard() {
    var k = CARD_K;
    var P = INKS[cardInk] || INKS.nero;
    var w = CARD_W;
    var pad = 16 * k;
    var values = figuresOf();
    var heart = heartOf();
    var muscles = hasMuscles();
    var look = { label: 10, labelAt: 26, value: 32, rowValue: 24, valueAt: 66, cellH: 88, rowH: 78, inset: 16,
      labelColour: P.grey, valueColour: P.ink, unitColour: P.grey, lineColour: P.line,
      weight: 600, rowLines: true };
    var inRow = cardFigures === "riga";
    var tableH = (inRow ? 1 : Math.ceil(values.length / 2)) * (inRow ? look.rowH : look.cellH) * k;
    var footH = muscles ? 152 * k : (heart ? 96 * k : 0);
    var headH = 72 * k;
    var h = headH + tableH + footH;
    var x = (G.W - w) / 2;
    var y = q.value + 16 - h;
    scatole.info = { x: x, y: y, w: w, h: h };
    ctx.save();
    roundedRect(x, y, w, h, 20 * k);
    ctx.fillStyle = P.face;
    ctx.fill();
    ctx.lineWidth = 4;
    ctx.strokeStyle = P.edge;
    ctx.stroke();
    ctx.save();
    roundedRect(x, y, w, h, 20 * k);
    ctx.clip();
    // The head: the icon in a circle and the name.
    ctx.beginPath();
    ctx.arc(x + pad + 20 * k, y + headH / 2, 20 * k, 0, Math.PI * 2);
    ctx.lineWidth = 2;
    ctx.strokeStyle = P.rule;
    ctx.stroke();
    iconIn(faccia.img, P.ink, x + pad + 10 * k, y + headH / 2 - 10 * k, 20 * k);
    ctx.textAlign = "left";
    ctx.textBaseline = "middle";
    ctx.fillStyle = P.ink;
    ctx.font = "500 " + Math.round(20 * k) + "px Jost";
    ctx.fillText(fitted(faccia.title, w - 2 * pad - 56 * k), x + pad + 52 * k, y + headH / 2);
    ctx.textBaseline = "alphabetic";
    ctx.fillStyle = P.line;
    ctx.fillRect(x, y + headH, w, 2);
    var top = y + headH;
    // The cells, with their hairlines from edge to edge.
    var inner = { x: x + pad, w: w - 2 * pad };
    figureTable(values, inner.x, top, inner.w, look, muscles ? heart : null);
    top += tableH;
    if (muscles) {
      var figsW = 112 * k;
      figuresAt(x + pad + figsW / 2, top + 16 * k, 120 * k);
      var bx = x + pad + figsW + 16 * k;
      var bw = x + w - pad - bx;
      var shown = faccia.muscles.slice(0, 4);
      var scaleTop = barScaleTop(shown.reduce(function (most, m) { return Math.max(most, m.percent); }, 0));
      shown.forEach(function (m, i) {
        var by = top + 36 * k + i * 26 * k;
        ctx.fillStyle = P.soft;
        ctx.font = "400 " + Math.round(11 * k) + "px Jost";
        ctx.fillText(fitted(m.name, 76 * k), bx, by);
        var trackX = bx + 84 * k;
        var trackW = bw - 84 * k - 40 * k;
        ctx.fillStyle = P.track;
        roundedRect(trackX, by - 7 * k, trackW, 4 * k, 2 * k);
        ctx.fill();
        ctx.fillStyle = P.ink;
        roundedRect(trackX, by - 7 * k, Math.max(4 * k, trackW * Math.min(1, m.percent / scaleTop)), 4 * k, 2 * k);
        ctx.fill();
        ctx.fillStyle = P.grey;
        ctx.textAlign = "right";
        ctx.fillText(m.percent + "%", bx + bw, by);
        ctx.textAlign = "left";
      });
    } else if (heart) {
      spacedLabel(heart.label, x + pad, top + 26 * k, 10 * k, w - 2 * pad, P.grey);
      heartLine(heart, x + pad, top + 36 * k, w - 2 * pad, 48 * k, P.ink);
    }
    ctx.restore();
    ctx.restore();
  }

  /* The figures the server wrote, by side: the image's address and size, and each muscle as a Path2D with its colour. */
  function readBodies() {
    var read = {};
    sheet.querySelectorAll("[data-story-body] svg[data-story-view]").forEach(function (svg) {
      var image = svg.querySelector("image");
      var box = (svg.getAttribute("viewBox") || "").split(" ").map(Number);
      if (!image || box.length !== 4 || !box[2] || !box[3] || typeof Path2D !== "function") {
        return;
      }
      read[svg.dataset.storyView] = {
        src: image.getAttribute("href"),
        w: box[2],
        h: box[3],
        img: null,
        shapes: Array.prototype.map.call(svg.querySelectorAll("path"), function (path) {
          return { path: new Path2D(path.getAttribute("d")), fill: path.getAttribute("fill") };
        })
      };
    });
    return read;
  }

  /* The figure images, before drawing; one that does not arrive leaves its side out, and the card is drawn anyway. */
  function bodiesReady() {
    return Promise.all(Object.keys(corpi).map(function (view) {
      var body = corpi[view];
      return new Promise(function (done) {
        if (body.img) {
          done();
          return;
        }
        var img = new Image();
        img.addEventListener("load", function () { body.img = img; done(); });
        img.addEventListener("error", function () { done(); });
        img.src = body.src;
      });
    }));
  }

  /* The sides the athlete chose, in order, among those that arrived. */
  function chosenSides() {
    var wanted = sagome === "doppia" ? ["front", "back"] : sagome === "fronte" ? ["front"] : sagome === "retro" ? ["back"] : [];
    return wanted.filter(function (view) { return corpi[view] && corpi[view].img; });
  }

  /*
   * The figures, on the piece's own layer: above the numbers in a row, beside them in a column, at the middle of the card
   * without numbers. Each side is its flat image with the worked muscles filled on it, as on the card's preview.
   */
  function bodies() {
    var sides = chosenSides();
    if (!sides.length) {
      scatole.muscoli = null;
      return;
    }
    var widths = sides.map(function (view) { return corpi[view].w * BODY_H / corpi[view].h; });
    var total = widths.reduce(function (a, b) { return a + b; }, 0) + BODY_GAP * (sides.length - 1);
    var info = bothBlocks();
    var x;
    var y;
    if (info && disposizione === "verticali") {
      x = Math.max(G.MARGIN, (info.x - total) / 2);
      y = info.y + info.h / 2 - BODY_H / 2;
    } else if (info) {
      x = (G.W - total) / 2;
      y = info.y - BODY_ABOVE - BODY_H;
    } else {
      x = (G.W - total) / 2;
      y = (G.H - BODY_H) / 2;
    }
    scatole.muscoli = { x: x, y: y, w: total, h: BODY_H };
    sides.forEach(function (view, i) {
      drawSide(corpi[view], x, y, BODY_H);
      x += widths[i] + BODY_GAP;
    });
  }

  /* One side of the figure, its flat image with the worked muscles filled on it, standing h tall from (x, y). */
  function drawSide(body, x, y, h) {
    var scale = h / body.h;
    ctx.drawImage(body.img, x, y, body.w * scale, h);
    ctx.save();
    ctx.translate(x, y);
    ctx.scale(scale, scale);
    body.shapes.forEach(function (shape) {
      ctx.fillStyle = shape.fill;
      ctx.fill(shape.path);
    });
    ctx.restore();
  }

  /*
   * Un pezzo al suo posto: nessuno scarto, misura uno, dritto (r, in radianti: la rotazione a due dita, 03/12 - Luca: «non
   * permette di ruotare le informazioni usando le due dita come IG, deve farlo»), e non nel cestino.
   */
  function freshPiece() {
    return { x: 0, y: 0, s: 1, r: 0, via: false };
  }

  /* Il centro di un pezzo al suo posto, senza scarto, in pixel della tela. */
  function centro(nome) {
    var s = scatole[nome];
    return s ? { x: s.x + s.w / 2, y: s.y + s.h / 2 } : null;
  }

  /*
   * Ogni tela di un pezzo al suo posto: spostata del suo scarto e ingrandita attorno al proprio centro. In percentuale della
   * tela, che e' grande quanto la cartolina: cosi' non serve sapere quanto e' grande sullo schermo.
   */
  function posa(nome) {
    (nome ? [nome] : PEZZI).forEach(function (n) {
      var tela = strati[n];
      var c = centro(n);
      if (!tela) {
        return;
      }
      var o = spostamenti[n];
      tela.hidden = o.via || !c;
      if (!c) {
        return;
      }
      // Sopra al cestino si stringe qui, nel transform, attorno a dove sta: con la proprieta' `scale` si stringeva attorno al
      // suo posto di partenza, e scappava dal dito.
      var stretto = tela.classList.contains("is-over-trash") ? SOPRA_IL_CESTINO : 1;
      var d = drawnAt[n] || c;
      tela.style.transformOrigin = (d.x / G.W * 100) + "% " + (d.y / G.H * 100) + "%";
      // La rotazione sta nello stesso transform, attorno al centro del pezzo come la scala: con la proprieta' `rotate` girava
      // attorno all'origine prima dello spostamento, e il pezzo scappava dal dito (src/main/resources/static/CLAUDE.md,
      // `scale` e `translate`).
      tela.style.transform = "translate(" + ((c.x + o.x - d.x) / G.W * 100) + "%, " + ((c.y + o.y - d.y) / G.H * 100)
        + "%) rotate(" + (o.r || 0) + "rad) scale(" + (o.s / (disegnata[n] || 1) * stretto) + ")";
    });
    if (!nome || nome === "info") {
      showShade();
    }
  }

  /* Un pezzo che torna al suo posto, o che riappare, ci arriva con un piccolo rimbalzo invece di saltarci. */
  function assesta() {
    PEZZI.forEach(function (n) {
      var tela = strati[n];
      if (!tela) {
        return;
      }
      tela.classList.add("is-settling");
      setTimeout(function () { tela.classList.remove("is-settling"); }, 400);
    });
    posa();
  }

  /*
   * Il cestino (Luca, 08/10: «un piccolo cestino nel quale spostando l'informazione questa si cancella e comandi sotto per
   * rigenerarla nel caso di eliminazione erronea»). Il pezzo lasciato sul cestino ci scivola dentro e sparisce; sotto alla
   * cartolina compare il suo «Rimetti», e «Rimetti tutto com'era» riporta posizioni, misure e pezzi tolti. Un pezzo nel
   * cestino non finisce nell'immagine (composta).
   */
  function cestina(nome, verso) {
    var tela = strati[nome];
    var o = spostamenti[nome];
    var c = centro(nome);
    o.via = true;
    if (tela && c && verso) {
      var d = drawnAt[nome] || c;
      tela.classList.add("is-trashing");
      tela.style.transform = "translate(" + ((verso.x - d.x) / G.W * 100) + "%, " + ((verso.y - d.y) / G.H * 100)
        + "%) rotate(" + (o.r || 0) + "rad) scale(" + (o.s / (disegnata[nome] || 1) * 0.15) + ")";
      setTimeout(function () {
        tela.classList.remove("is-trashing");
        o.x = 0;
        o.y = 0;
        o.s = 1;
        o.r = 0;
        disegnaPezzo(nome);
        posa(nome);
      }, 260);
    } else {
      posa(nome);
    }
    cestinati();
  }

  /*
   * Choosing a card shows it: «Dati» goes to «Carta». True when it was not the card yet. Opening the «Carta» tab does it too
   * (26/12: «quando tocco icona card non la mostra ma devo toccare un colore»).
   */
  function showTheCard() {
    var asCard = sheet.querySelector("[data-story-layout][value=\"carta\"]");
    if (!asCard || asCard.checked) {
      return false;
    }
    asCard.checked = true;
    disposizione = "carta";
    return true;
  }

  /* The «Carta» tab shows only the choices of the card on: the palettes, or the figures, black or white and the tone. */
  function cardsShowTheLook() {
    var panel = sheet.querySelector("[data-story-panel=\"carta\"]");
    if (panel) {
      panel.dataset.look = cardLook === "racing" ? "racing" : "bn";
    }
  }

  /*
   * THE TABS UNDER THE POSTCARD (26/12, the approved mock, in place of the column of icons and its trays): one panel at a
   * time, with the fields of before; their «change» is what the drawing listens to. «Carta» shows the card as it opens.
   */
  function editorTabs() {
    sheet.querySelectorAll("[data-story-tab]").forEach(function (tab) {
      tab.addEventListener("click", function () {
        var name = tab.dataset.storyTab;
        showTab(name);
        if (name === "carta" && showTheCard()) {
          numbersBack();
          disegna();
        }
      });
    });
    var field = sheet.querySelector("[data-story-name]");
    if (field) {
      field.addEventListener("focus", startNaming);
      // «Fatto» on the keyboard closes it, and so do the tick over iOS's keyboard and a touch elsewhere, which take the focus.
      field.addEventListener("keydown", function (e) {
        if (e.key === "Enter") {
          e.preventDefault();
          field.blur();
        }
      });
      field.addEventListener("blur", doneNaming);
    }
  }

  function showTab(name) {
    sheet.querySelectorAll("[data-story-tab]").forEach(function (tab) {
      var on = tab.dataset.storyTab === name;
      tab.classList.toggle("is-on", on);
      tab.setAttribute("aria-selected", on ? "true" : "false");
    });
    sheet.querySelectorAll("[data-story-panel]").forEach(function (panel) {
      panel.hidden = panel.dataset.storyPanel !== name;
    });
  }

  /*
   * The name is a field of the «Testo» tab (26/12): the keyboard brings it up like any field of the sheet. Closed, the sheet
   * and the page go back where they were, with the whole postcard in view (23/11, Luca: «dopo aver cliccato conferma o aver
   * cliccato fuori deve tornare a mostrare tutta la card»).
   */
  var beforeNaming = null;

  function startNaming() {
    if (!beforeNaming) {
      beforeNaming = { sheet: sheet.scrollTop, page: window.scrollY };
    }
  }

  function doneNaming() {
    var where = beforeNaming;
    beforeNaming = null;
    if (!where) {
      return;
    }
    // Twice: at once, and when the keyboard has gone down, which on iPhone still moves the view while it closes.
    function putTheViewBack() {
      sheet.scrollTop = where.sheet;
      window.scrollTo({ top: where.page, behavior: "instant" });
    }
    putTheViewBack();
    setTimeout(putTheViewBack, 350);
  }

  /*
   * Choosing how the numbers look brings them back from the bin (18/12, Luca: «se metto una scheda, la elimino e poi tocco
   * per rimetterla non appare»): a choice made after the bin is a wish to see them, where they were put.
   */
  function numbersBack() {
    if (spostamenti.info.via || spostamenti.info2.via) {
      spostamenti.info.via = false;
      spostamenti.info2.via = false;
      setTimeout(function () { assesta(); cestinati(); }, 0);
    }
  }

  /* The figures' place, both blocks of «Minimale» together: the muscles stand above them. */
  function bothBlocks() {
    var a = scatole.info;
    var b = scatole.info2;
    if (!a || !b) {
      return a || b;
    }
    var x = Math.min(a.x, b.x);
    var y = Math.min(a.y, b.y);
    return { x: x, y: y, w: Math.max(a.x + a.w, b.x + b.w) - x, h: Math.max(a.y + a.h, b.y + b.h) - y };
  }

  function rimetti(nome) {
    spostamenti[nome] = freshPiece();
    disegnaPezzo(nome);
    assesta();
    cestinati();
  }

  /* The «Rimetti» under the tabs: one per piece in the bin, and the row is there only when there is something to put back. */
  function cestinati() {
    var riga = sheet.querySelector("[data-story-trashed]");
    var qualcuno = false;
    sheet.querySelectorAll("[data-story-restore]").forEach(function (bottone) {
      var via = spostamenti[bottone.dataset.storyRestore].via;
      bottone.hidden = !via;
      qualcuno = qualcuno || via;
    });
    if (riga) {
      riga.hidden = !qualcuno && !fotoMossa() && !PEZZI.some(function (n) {
        var o = spostamenti[n];
        return o.x || o.y || o.s !== 1 || o.r;
      });
    }
  }

  function fotoMossa() {
    return !!photo && (fotoPosa.x !== 0 || fotoPosa.y !== 0 || fotoPosa.s !== 1);
  }

  /*
   * La foto alla sua posa tiene sempre almeno un quarto della cartolina, per lato: spostata o stretta, non se ne va del tutto
   * fuori, dove il dito non la ritroverebbe piu'.
   */
  function tieniLaFoto() {
    if (!photo) {
      return;
    }
    fotoPosa.s = Math.max(FOTO_MIN, Math.min(FOTO_MAX, fotoPosa.s));
    var m = misuraFoto();
    var dx = G.W / 4 + m.w / 2;
    var dy = G.H / 4 + m.h / 2;
    fotoPosa.x = Math.max(-dx, Math.min(dx, fotoPosa.x));
    fotoPosa.y = Math.max(-dy, Math.min(dy, fotoPosa.y));
  }

  /*
   * Trascinare un pezzo, come nelle storie: un dito lo sposta, due lo ingrandiscono o lo stringono (dal 08/10), da meta' a tre
   * volte, e lo girano (dal 03/12, turnOf). Sotto i sei punti di movimento non e' un trascinamento, e' un tocco, che resta quello dei fianchi (tocco). Il
   * centro del pezzo resta dentro la cartolina e si aggancia alla mezzeria quando ci passa vicino, con la riga che lo dice
   * (Luca, 08/10: «ottimo il meccanismo di centratura»); mentre si trascina compare il cestino in fondo. Col dito il gesto si
   * prende con i touch e non con i pointer: e' l'unico modo di fermare lo scorrimento della pagina SOLO quando il dito e'
   * partito su un pezzo (preventDefault sul primo touchmove); un touch-action sulla cornice lo fermerebbe ovunque, anche per
   * chi vuole solo scorrere il foglio. Il movimento si scrive una volta per fotogramma (requestAnimationFrame), e sposta solo
   * la tela del pezzo. Dal 12/10 un dito che parte fuori dalle scritte prende la foto, se c'e' (muoviFoto): senza foto la
   * pagina scorre come prima, con la foto il foglio scorre da sopra e da sotto la cartolina.
   */
  /* Quanto vicino al dritto, o a un quarto di giro, la rotazione a due dita si aggancia: 5 gradi. */
  var STRAIGHT_SNAP = 5 * Math.PI / 180;
  /* How near the other block's size, and its foot, the blocks of «Minimale» stop: 4% of a size, 20 pixels of the postcard. */
  var SIZE_SNAP = 0.04;
  var LINE_SNAP = 20;

  function trascina(cornice) {
    if (!cornice) {
      return;
    }
    var preso = null;
    var fotogramma = 0;
    var rotella = 0;
    var guida = cornice.querySelector("[data-story-guide]");
    var cestino = cornice.querySelector("[data-story-trash]");

    function punto(clientX, clientY) {
      var r = canvas.getBoundingClientRect();
      var scala = G.W / r.width;
      return { x: (clientX - r.left) * scala, y: (clientY - r.top) * scala, scala: scala };
    }

    function pezzoSotto(p) {
      for (var i = PEZZI.length - 1; i >= 0; i--) {
        var nome = PEZZI[i];
        var s = scatole[nome];
        var o = spostamenti[nome];
        if (!s || o.via) {
          continue;
        }
        var c = centro(nome);
        var aria = 24;
        var mezzoW = s.w / 2 * o.s + aria;
        var mezzoH = s.h / 2 * o.s + aria;
        // Il dito si guarda nel verso del pezzo: girato, la sua scatola gira con lui.
        var dx = p.x - (c.x + o.x);
        var dy = p.y - (c.y + o.y);
        var cos = Math.cos(-(o.r || 0));
        var sin = Math.sin(-(o.r || 0));
        if (Math.abs(dx * cos - dy * sin) <= mezzoW && Math.abs(dx * sin + dy * cos) <= mezzoH) {
          return nome;
        }
      }
      return null;
    }

    function inizia(clientX, clientY) {
      // Al primo tocco la frase «tocca… trascina…» se ne va: ha detto la sua, e restava sopra alle scritte spostate.
      cornice.classList.add("has-touched");
      var p = punto(clientX, clientY);
      var nome = pezzoSotto(p);
      if (!nome) {
        // Fuori dalle scritte il dito prende la foto, se c'e'. Senza foto la pagina scorre, come prima.
        if (!photo) {
          return false;
        }
        preso = { nome: FOTO, da: p, o: { x: fotoPosa.x, y: fotoPosa.y, s: fotoPosa.s }, mosso: false, dito: p,
                  pizzico: null, agganciato: false, sopraCestino: false };
        return true;
      }
      var o = spostamenti[nome];
      preso = { nome: nome, da: p, o: { x: o.x, y: o.y, s: o.s }, mosso: false, dito: p, pizzico: null,
                agganciato: false, sopraCestino: false };
      return true;
    }

    /*
     * The two blocks of «Minimale» stop at each other's size and line, like the middle (19/12, Luca: «voglio un blocco per
     * ognuno quando raggiunge stessa dimensione dell'altro, poi eventualmente superabile se continui a ridimensionare, stessa
     * logica degli allineamenti automatici»): within SIZE_SNAP of the other's size the block takes it, with a tic when it
     * arrives, and a pinch that goes on leaves it; dragged, its foot lines up with the other's within LINE_SNAP.
     */
    function otherBlock(nome) {
      var other = nome === "info" ? "info2" : nome === "info2" ? "info" : null;
      return other && scatole[other] && !spostamenti[other].via ? other : null;
    }

    function sameSizeAs(held, size) {
      var other = otherBlock(held.nome);
      var same = !!other && Math.abs(size - spostamenti[other].s) < SIZE_SNAP;
      if (same !== !!held.sameSize) {
        held.sameSize = same;
        if (same) {
          vibra();
        }
      }
      return same ? spostamenti[other].s : size;
    }

    function sameLineAs(held, o, c) {
      var other = otherBlock(held.nome);
      if (!other) {
        return;
      }
      var mine = scatole[held.nome];
      var theirs = scatole[other];
      var t = spostamenti[other];
      var theirFoot = theirs.y + theirs.h / 2 + t.y + theirs.h / 2 * t.s;
      var myFoot = c.y + o.y + mine.h / 2 * o.s;
      var same = Math.abs(myFoot - theirFoot) < LINE_SNAP;
      if (same) {
        o.y += theirFoot - myFoot;
      }
      if (same !== !!held.sameLine) {
        held.sameLine = same;
        if (same) {
          vibra();
        }
      }
    }

    function pizzica(a, b) {
      if (!preso) {
        return;
      }
      var pa = punto(a.clientX, a.clientY);
      var pb = punto(b.clientX, b.clientY);
      var o = preso.nome === FOTO ? fotoPosa : spostamenti[preso.nome];
      preso.pizzico = { d0: Math.hypot(pa.x - pb.x, pa.y - pb.y) || 1, s0: o.s,
                        a0: Math.atan2(pb.y - pa.y, pb.x - pa.x), r0: o.r || 0, straight: !o.r,
                        m0: { x: (pa.x + pb.x) / 2, y: (pa.y + pb.y) / 2 }, o0: { x: o.x, y: o.y } };
      preso.mosso = true;
      tieni();
    }

    /*
     * La rotazione a due dita, come nelle storie (03/12): il pezzo gira quanto gira la riga fra le due dita. A meno di
     * STRAIGHT_SNAP dal dritto (o da un quarto di giro) ci si mette sopra, con un tic quando ci arriva, cosi' tornare dritti
     * non chiede una mano ferma.
     */
    function turnOf(pinch, angle) {
      var r = pinch.r0 + angle - pinch.a0;
      r = Math.atan2(Math.sin(r), Math.cos(r));
      var quarter = Math.round(r / (Math.PI / 2)) * (Math.PI / 2);
      var straight = Math.abs(r - quarter) < STRAIGHT_SNAP;
      if (straight) {
        r = quarter;
      }
      if (straight !== pinch.straight) {
        pinch.straight = straight;
        if (straight) {
          vibra();
        }
      }
      return r;
    }

    /*
     * Il pezzo preso compare il cestino, e resta com'e' sotto al dito: si alzava del 4%, e l'alzata lo spostava e lo faceva
     * tornare giu' lasciandolo (01/11, app.css, .story-layer). La foto no: non va nel cestino, la cambia «Cambia foto».
     */
    function tieni() {
      if (preso.nome === FOTO) {
        return;
      }
      cornice.classList.add("is-dragging");
    }

    function muovi(clientX, clientY, secondo) {
      if (!preso) {
        return false;
      }
      var p = punto(clientX, clientY);
      preso.dito = p;
      if (preso.nome === FOTO) {
        return muoviFoto(p, secondo);
      }
      var o = spostamenti[preso.nome];
      if (preso.pizzico && secondo) {
        var q2 = punto(secondo.clientX, secondo.clientY);
        var m = { x: (p.x + q2.x) / 2, y: (p.y + q2.y) / 2 };
        o.s = sameSizeAs(preso, Math.max(PEZZO_MIN, Math.min(PEZZO_MAX, preso.pizzico.s0 * Math.hypot(p.x - q2.x, p.y - q2.y)
            / preso.pizzico.d0)));
        o.x = preso.pizzico.o0.x + m.x - preso.pizzico.m0.x;
        o.y = preso.pizzico.o0.y + m.y - preso.pizzico.m0.y;
        o.r = turnOf(preso.pizzico, Math.atan2(q2.y - p.y, q2.x - p.x));
      } else {
        var dx = p.x - preso.da.x;
        var dy = p.y - preso.da.y;
        if (!preso.mosso && Math.hypot(dx, dy) < 6 * p.scala) {
          return false;
        }
        if (!preso.mosso) {
          preso.mosso = true;
          tieni();
        }
        o.x = preso.o.x + dx;
        o.y = preso.o.y + dy;
      }
      // Il centro del pezzo resta dentro la cartolina.
      var c = centro(preso.nome);
      var bordo = 24;
      o.x = Math.max(bordo - c.x, Math.min(G.W - bordo - c.x, o.x));
      o.y = Math.max(bordo - c.y, Math.min(G.H - bordo - c.y, o.y));
      // Il centro attira: a meno di venti pixel dalla mezzeria il pezzo ci si mette sopra, e la riga lo dice.
      var agganciato = Math.abs(c.x + o.x - G.W / 2) < 20;
      if (agganciato) {
        o.x = G.W / 2 - c.x;
      }
      if (agganciato !== preso.agganciato) {
        preso.agganciato = agganciato;
        if (guida) {
          guida.classList.toggle("is-on", agganciato);
        }
        if (agganciato) {
          vibra();
        }
      }
      sameLineAs(preso, o, c);
      // Il cestino si accende quando il dito gli arriva vicino; con due dita no, si sta ridimensionando.
      var sopra = !preso.pizzico && vicinoAlCestino(preso.dito);
      if (sopra !== preso.sopraCestino) {
        preso.sopraCestino = sopra;
        if (cestino) {
          cestino.classList.toggle("is-hot", sopra);
        }
        if (strati[preso.nome]) {
          strati[preso.nome].classList.toggle("is-over-trash", sopra);
        }
        if (sopra) {
          vibra();
        }
      }
      if (!fotogramma) {
        fotogramma = requestAnimationFrame(function () {
          fotogramma = 0;
          if (preso) {
            posa(preso.nome);
          }
        });
      }
      return true;
    }

    /*
     * La foto sotto al dito: un dito la sposta, due la ingrandiscono attorno al punto fra le dita - quello che sta sotto alle
     * dita resta sotto alle dita, come in una galleria di foto. Si ridisegna una volta per fotogramma, e solo la sua tela.
     */
    function muoviFoto(p, secondo) {
      if (preso.pizzico && secondo) {
        var q2 = punto(secondo.clientX, secondo.clientY);
        var m = { x: (p.x + q2.x) / 2, y: (p.y + q2.y) / 2 };
        var z = preso.pizzico;
        fotoPosa.s = Math.max(FOTO_MIN, Math.min(FOTO_MAX, z.s0 * Math.hypot(p.x - q2.x, p.y - q2.y) / z.d0));
        var k = fotoPosa.s / z.s0;
        fotoPosa.x = m.x - G.W / 2 - (z.m0.x - G.W / 2 - z.o0.x) * k;
        fotoPosa.y = m.y - G.H / 2 - (z.m0.y - G.H / 2 - z.o0.y) * k;
      } else {
        var dx = p.x - preso.da.x;
        var dy = p.y - preso.da.y;
        if (!preso.mosso && Math.hypot(dx, dy) < 6 * p.scala) {
          return false;
        }
        preso.mosso = true;
        fotoPosa.x = preso.o.x + dx;
        fotoPosa.y = preso.o.y + dy;
      }
      tieniLaFoto();
      if (!fotogramma) {
        fotogramma = requestAnimationFrame(function () {
          fotogramma = 0;
          disegnaFoto();
        });
      }
      return true;
    }

    function centroDelCestino() {
      if (!cestino) {
        return null;
      }
      var r = cestino.getBoundingClientRect();
      return punto(r.left + r.width / 2, r.top + r.height / 2);
    }

    function vicinoAlCestino(p) {
      var c = centroDelCestino();
      return !!c && Math.hypot(p.x - c.x, p.y - c.y) < 56 * p.scala;
    }

    function vibra() {
      if (navigator.vibrate) {
        try { navigator.vibrate(8); } catch (e) { /* un telefono che non vibra non ha niente da dire */ }
      }
    }

    function lascia() {
      if (!preso) {
        return;
      }
      var nome = preso.nome;
      if (nome === FOTO) {
        if (preso.mosso) {
          appenaTrascinato = true;
          setTimeout(function () { appenaTrascinato = false; }, 400);
          disegnaFoto();
          cestinati();
        }
        preso = null;
        return;
      }
      cornice.classList.remove("is-dragging");
      if (guida) {
        guida.classList.remove("is-on");
      }
      if (cestino) {
        cestino.classList.remove("is-hot");
      }
      if (strati[nome]) {
        strati[nome].classList.remove("is-over-trash");
      }
      if (preso.mosso) {
        appenaTrascinato = true;
        // Se il clic non arriva (il dito e' uscito dalla cornice), il segno non deve mangiarsi il tocco dopo.
        setTimeout(function () { appenaTrascinato = false; }, 400);
        if (preso.sopraCestino) {
          cestina(nome, centroDelCestino());
        } else {
          if (spostamenti[nome].s !== disegnata[nome]) {
            disegnaPezzo(nome);
          }
          posa(nome);
          cestinati();
        }
      }
      preso = null;
    }

    cornice.addEventListener("touchstart", function (e) {
      if (e.touches.length === 1) {
        inizia(e.touches[0].clientX, e.touches[0].clientY);
      } else if (e.touches.length === 2 && preso) {
        pizzica(e.touches[0], e.touches[1]);
      }
    }, { passive: true });
    cornice.addEventListener("touchmove", function (e) {
      if (preso) {
        // Partito su un pezzo: la pagina non scorre, anche sotto la soglia, o il primo movimento se lo prende lei.
        if (e.cancelable) {
          e.preventDefault();
        }
        muovi(e.touches[0].clientX, e.touches[0].clientY, e.touches.length > 1 ? e.touches[1] : null);
      }
    }, { passive: false });
    cornice.addEventListener("touchend", function (e) {
      if (preso && preso.pizzico && e.touches.length === 1) {
        // Dal pizzico a un dito senza salti: il dito rimasto riparte da dove sta.
        var o = preso.nome === FOTO ? fotoPosa : spostamenti[preso.nome];
        preso.pizzico = null;
        preso.da = punto(e.touches[0].clientX, e.touches[0].clientY);
        preso.o = { x: o.x, y: o.y, s: o.s };
        return;
      }
      if (e.touches.length === 0) {
        lascia();
      }
    });
    cornice.addEventListener("touchcancel", function () {
      if (preso) {
        preso.sopraCestino = false;
        lascia();
      }
    });

    cornice.addEventListener("mousedown", function (e) {
      if (e.button === 0 && inizia(e.clientX, e.clientY)) {
        e.preventDefault();
      }
    });
    window.addEventListener("mousemove", function (e) {
      if (preso) {
        muovi(e.clientX, e.clientY, null);
      }
    });
    window.addEventListener("mouseup", lascia);
    // Sul computer la rotella sopra a un pezzo lo ingrandisce o lo stringe: le due dita del mouse.
    cornice.addEventListener("wheel", function (e) {
      var sotto = punto(e.clientX, e.clientY);
      var nome = pezzoSotto(sotto);
      if (!nome && photo) {
        // Fuori dalle scritte la rotella ingrandisce la foto, attorno al puntatore.
        e.preventDefault();
        var prima = fotoPosa.s;
        fotoPosa.s = Math.max(FOTO_MIN, Math.min(FOTO_MAX, prima * (e.deltaY < 0 ? 1.06 : 1 / 1.06)));
        var k = fotoPosa.s / prima;
        fotoPosa.x = sotto.x - G.W / 2 - (sotto.x - G.W / 2 - fotoPosa.x) * k;
        fotoPosa.y = sotto.y - G.H / 2 - (sotto.y - G.H / 2 - fotoPosa.y) * k;
        tieniLaFoto();
        disegnaFoto();
        cestinati();
        return;
      }
      if (!nome) {
        return;
      }
      e.preventDefault();
      var o = spostamenti[nome];
      o.s = Math.max(PEZZO_MIN, Math.min(PEZZO_MAX, o.s * (e.deltaY < 0 ? 1.06 : 1 / 1.06)));
      posa(nome);
      cestinati();
      // Quando la rotella si ferma la tela si riscrive alla misura nuova.
      clearTimeout(rotella);
      rotella = setTimeout(function () { disegnaPezzo(nome); posa(nome); }, 160);
    }, { passive: false });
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
    var questa = ++sceltaFile;
    // Il tipo, o l'estensione dove il telefono non lo dice.
    if (/^video\//.test(file.type) || (!file.type && /\.(mp4|m4v|mov|webm)$/i.test(file.name))) {
      scegliVideo(file);
      return;
    }
    var lettore = new FileReader();
    lettore.addEventListener("load", function () {
      var img = new Image();
      img.addEventListener("load", function () {
        if (questa !== sceltaFile) {
          return;
        }
        lasciaIlVideo();
        photo = img;
        fotoPosa = { x: 0, y: 0, s: 1 };
        disegna();
        cestinati();
      });
      img.src = lettore.result;
    });
    lettore.readAsDataURL(file);
  }

  /*
   * Il video riparte dentro a un tocco (05/12, la seconda registrazione dall'iPhone, con il risparmio energetico acceso: lo
   * sfondo fermo sul primo fotogramma e «Non riuscito, riprova» mezzo secondo dopo «Salva il video»). Con il risparmio
   * energetico WebKit fa partire un video solo dentro a un tocco, anche muto: il play() dopo la scelta del file e quello
   * dopo il salto a capo della registrazione erano rifiutati, in silenzio il primo e con la registrazione fallita il secondo.
   * Ogni tocco nel foglio lo fa ripartire, prima che il bottone toccato faccia la sua parte; la registrazione poi non lo
   * ferma piu' (filmato).
   */
  function wakeTheVideo() {
    if (!conVideo() || !video.paused || registrando) {
      return;
    }
    var parte = video.play();
    if (parte && typeof parte.catch === "function") {
      parte.catch(function () {});
    }
  }

  /*
   * Il video scelto dall'atleta, come sfondo al posto della foto (05/12). Si legge come blob: - un data: URI terrebbe tutto il
   * video in una stringa - e per questo la CSP ha «media-src 'self' blob:» (SecurityConfig). Muto, in loop e dentro la pagina
   * (playsinline: su iPhone, senza, si apre a tutto schermo). Al primo fotogramma prende il posto della foto, con la posa da
   * capo, e da li' si ridipinge da solo (scorri).
   */
  function scegliVideo(file) {
    lasciaIlVideo();
    var v = document.createElement("video");
    v.className = "story-video";
    v.muted = true;
    v.loop = true;
    v.playsInline = true;
    v.setAttribute("playsinline", "");
    v.setAttribute("aria-hidden", "true");
    v.preload = "auto";
    // Un video che il telefono non sa aprire lo dice nel riquadro, invece di lasciare la cartolina vuota senza una parola (Luca,
    // 05/12, dall'iPhone: scelto il video, non succedeva niente). Anche quando il primo fotogramma non arriva entro otto secondi.
    var nonSiApre = function () {
      if (video !== v || photo === v) {
        return;
      }
      lasciaIlVideo();
      videoNonSiApre();
    };
    var attesa = setTimeout(nonSiApre, 8000);
    v.addEventListener("error", nonSiApre, { once: true });
    // Il primo dei due: WebKit puo' dire «canplay» senza «loadeddata».
    var pronto = function () {
      if (video !== v || photo === v || v.readyState < 2) {
        return;
      }
      clearTimeout(attesa);
      photo = v;
      fotoPosa = { x: 0, y: 0, s: 1 };
      disegna();
      cestinati();
      scorri();
    };
    v.addEventListener("loadeddata", pronto);
    v.addEventListener("canplay", pronto);
    video = v;
    videoFile = file;
    videoUrl = URL.createObjectURL(file);
    // Prima della cartolina, dentro la cornice: sotto alle tele, grande quanto loro (CSS .story-video).
    var cornice = sheet.querySelector(".story-frame");
    cornice.insertBefore(v, cornice.firstChild);
    v.src = videoUrl;
    v.load();
    var parte = v.play();
    if (parte && typeof parte.catch === "function") {
      // Un telefono che non lo fa partire da solo lo mostra fermo al primo fotogramma: resta uno sfondo.
      parte.catch(function () {});
    }
  }

  /* Il riquadro del vuoto dice che il video non si apre; la scelta di una foto lo rimette com'era (disegna). */
  function videoNonSiApre() {
    var riquadro = sheet.querySelector("[data-story-empty]");
    var testo = riquadro.querySelector(".story-empty-text");
    if (!testo.dataset.before) {
      testo.dataset.before = testo.textContent;
    }
    testo.textContent = sheet.dataset.videoFailed;
    riquadro.hidden = false;
  }

  /* Il video sulla sua tela, un fotogramma alla volta, finche' e' lui lo sfondo. */
  function scorri() {
    videoGiro = 0;
    if (!video || photo !== video) {
      return;
    }
    // Mentre si registra la cartolina resta ferma: il video disegnato due volte per fotogramma, qui e nella registrazione,
    // era la meta' del lavoro del telefono, e i fotogrammi persi finivano nel video (05/12).
    if (!registrando) {
      disegnaFoto();
    }
    videoGiro = requestAnimationFrame(scorri);
  }

  /*
   * Via il video: chiuso il foglio, o scelta un'altra foto o un altro video. Fermato, staccato e il suo blob: rilasciato - un
   * object URL vive quanto il documento, e la Home non si ricarica.
   */
  function lasciaIlVideo() {
    if (registrazione) {
      registrazione.annulla();
    }
    ultimoVideo = null;
    if (videoGiro) {
      cancelAnimationFrame(videoGiro);
      videoGiro = 0;
    }
    if (video) {
      video.pause();
      video.removeAttribute("src");
      video.load();
      video.remove();
      if (photo === video) {
        photo = null;
      }
      video = null;
    }
    if (videoUrl) {
      URL.revokeObjectURL(videoUrl);
      videoUrl = null;
    }
    videoFile = null;
  }

  /* La larghezza e l'altezza vere dello sfondo: un video le ha in videoWidth, una foto in width. */
  function larghezzaFoto() {
    return photo === video ? video.videoWidth : photo.width;
  }

  function altezzaFoto() {
    return photo === video ? video.videoHeight : photo.height;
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
    disegnaFoto();
    if (maschera === "aloni") {
      veli();
      aloni();
    } else {
      vignetta();
    }
    marchio();
    q = quote();
    PEZZI.forEach(disegnaPezzo);
    posa();
    sheet.querySelector(".story-frame").classList.toggle("is-card", disposizione === "carta");
    sheet.querySelector(".story-frame").classList.toggle("is-empty", !photo);
    sheet.querySelector("[data-story-empty]").hidden = !!photo;
    // Dopo «questo video non si apre», una foto o un altro video riportano la frase di sempre.
    var vuoto = sheet.querySelector("[data-story-empty] .story-empty-text");
    if (photo && vuoto.dataset.before) {
      vuoto.textContent = vuoto.dataset.before;
      delete vuoto.dataset.before;
    }
    // "Scegli una foto" dopo che ne hai scelta una non e' sbagliato, e' la frase di prima rimasta
    // li'. Il nome nuovo arriva dal markup: qui dentro non c'e' nessuna parola in nessuna lingua.
    var scelta = sheet.querySelector(".story-pick");
    if (photo && scelta.dataset.again) {
      scelta.textContent = scelta.dataset.again;
    }
    // «Salva il video» con un video sotto, «Salva l'immagine» con una foto: la prima parola la tiene il bottone.
    var salvaBottone = sheet.querySelector("[data-story-save]");
    if (salvaBottone.dataset.storyVideo && !salvaBottone.dataset.storyBusy && !registrando) {
      if (!salvaBottone.dataset.storyImage) {
        salvaBottone.dataset.storyImage = salvaBottone.textContent;
      }
      var parole = conVideo() ? salvaBottone.dataset.storyVideo : salvaBottone.dataset.storyImage;
      // Se il bottone sta dicendo com'e' andata (sayOnTheButton), torna alle parole nuove e non a quelle di prima.
      if (salvaBottone.dataset.storyWords) {
        salvaBottone.dataset.storyWords = parole;
      } else {
        salvaBottone.textContent = parole;
      }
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

  /*
   * Il fondo della cartolina senza foto. Con la foto la cartolina resta trasparente, e sotto si vede la sua tela (disegnaFoto):
   * i veli e gli aloni le si dipingono sopra.
   */
  function sfondo() {
    if (!photo && !groundUnderTheShade()) {
      ctx.fillStyle = fondoColore();
      ctx.fillRect(0, 0, G.W, G.H);
    }
  }

  /*
   * Racing without a photo: the ground goes on the photo's layer, under the shade, or the postcard would cover the dark
   * (26/12). The saved image has it the same way: dipingiFoto, then racingShade, then the postcard.
   */
  function groundUnderTheShade() {
    return !photo && !!shadeLayer && !!fotoTela && onRacing();
  }

  /* Light only under black words: the Racing card's are always white. */
  function fondoColore() {
    return inchiostro === "nero" && !onRacing() ? "#e9ebf2" : "#0b0f1d";
  }

  /* La foto alla sua misura: 1 la fa riempire il riquadro, ritagliata e mai deformata. */
  function misuraFoto() {
    var scala = Math.max(G.W / larghezzaFoto(), G.H / altezzaFoto()) * fotoPosa.s;
    return { w: larghezzaFoto() * scala, h: altezzaFoto() * scala };
  }

  /* La foto sulla sua tela, alla sua posa; dove una foto stretta o spostata non arriva, il fondo della cartolina. */
  function dipingiFoto(c) {
    c.fillStyle = fondoColore();
    c.fillRect(0, 0, G.W, G.H);
    if (!photo) {
      return;
    }
    var m = misuraFoto();
    c.drawImage(photo, (G.W - m.w) / 2 + fotoPosa.x, (G.H - m.h) / 2 + fotoPosa.y, m.w, m.h);
    // In black and white on the phone (18/12, Luca: «creare bianco e nero direttamente in app senza usare modello»): a
    // grey laid on with the saturation blend, which every phone's canvas has (a canvas filter is not everywhere), and cheap
    // enough for every frame of a video.
    if (fotoBn) {
      c.save();
      c.globalCompositeOperation = "saturation";
      c.fillStyle = "#808080";
      c.fillRect(0, 0, G.W, G.H);
      c.restore();
    }
  }

  function disegnaFoto() {
    if (!fotoTela) {
      return;
    }
    var c = fotoTela.getContext("2d");
    c.clearRect(0, 0, G.W, G.H);
    dipingiFoto(c);
    var under = !!photo || groundUnderTheShade();
    fotoTela.hidden = !under;
    canvas.classList.toggle("has-photo", under);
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
    // L'altezza dal disegno vero: il marchio approvato ha il rapporto misurato, una sua tinta (una tela) il
    // suo, e un rapporto unico potrebbe schiacciarne uno.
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
     */
    scritta(sheet.dataset.claim, x + G.LOGO_W / 2, baseClaim, {
      size: G.CLAIM_SIZE, weight: 500, track: G.CLAIM_TRACK,
      colore: "rgba(255,255,255,.92)", allinea: "center",
      inchiostro: inchiostroMarchio, sfuma: true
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
  function numeri(part) {
    var voci = Array.prototype.map.call(sheet.querySelectorAll("[data-story-stat]"), function (li) {
      return { label: li.dataset.label.toUpperCase(), value: li.dataset.value };
    });
    if (part === "right") {
      if (disposizione === "minimale" && voci.length) {
        minimalFigures(voci, "right");
      } else {
        scatole.info2 = null;
      }
      return;
    }
    if (disposizione === "carta" && faccia) {
      workoutCard();
      return;
    }
    if (!voci.length) {
      scatole.info = null;
      return;
    }
    if (disposizione === "verticali") {
      numeriInColonna(voci);
      return;
    }
    if (disposizione === "minimale") {
      minimalFigures(voci, "left");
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

    // La riga resta al centro; l'allineamento mette in fila l'etichetta e la cifra di ogni colonna (la sera, Luca: «che non
    // fa altro che allineare il titolo delle informazioni al numero sotto, a sinistra, al centro o a destra»).
    var x = (G.W - totale) / 2;
    var cima = q.label - G.LABEL_SIZE * scala - 14;
    scatole.info = { x: x, y: cima, w: totale, h: q.value + 16 - cima };
    voci.forEach(function (v, i) {
      var punto = puntoDi(x, larghezze[i]);
      scritta(v.label, punto, q.label, {
        size: G.LABEL_SIZE * scala, weight: 500, track: G.LABEL_TRACK,
        colore: "rgba(255,255,255,.82)", allinea: comeCanvas(), ruolo: "etichetta", sfuma: true
      });
      valoreDa(v.value, inizioValore(v.value, punto, scala), q.value, scala);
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
   * Le cifre, e l'unita' piu' piccola sulla stessa riga di base, dal loro inizio a sinistra (inizioValore lo calcola
   * dall'allineamento): la riga in fondo e la colonna.
   *
   * L'unita' prende il colore delle cifre.
   */
  function valoreDa(testo, inizio, base, scala) {
    var d = divisa(testo);
    var largheCifre = misura(d.cifre, G.VALUE_SIZE * scala, 700, 0, "numero");
    scritta(d.cifre, inizio, base, {
      size: G.VALUE_SIZE * scala, weight: 700, track: 0, colore: "#fff", allinea: "left", ombra: 18,
      ruolo: "numero", sfuma: true
    });
    if (!d.unita) {
      return;
    }
    scritta(d.unita, inizio + largheCifre, base, {
      size: G.UNIT_SIZE * scala, weight: 700, track: 0, allinea: "left", ombra: 18, ruolo: "numero",
      colore: "#fff", sfuma: true
    });
  }

  /*
   * LE INFORMAZIONI IN COLONNA (07/11, Luca, con tre segni sul lato destro della foto: «[...] le informazioni elencate
   * verticalmente»). Una voce sotto l'altra, l'etichetta sopra la cifra, la colonna al centro della cartolina; l'ultima
   * cifra sulla riga dove stava la riga delle colonne, cosi' il nome e la coppa restano sotto come prima. Gli stessi corpi della riga, e se la voce piu' larga non ci sta nei margini si stringono tutte insieme.
   * Il pezzo si trascina e si ingrandisce col dito come l'altro (scatole.info).
   */
  /*
   * «Minimale» (18/12, Luca, with a photo of his shoes and small figures at its foot: «Anche un'opzione così per tutte le
   * discipline»): the figures small at the bottom, two rows to a column - the word, then the value - in up to three columns,
   * left, centre and right. In the colour of the words, with a soft shadow, and the name up at the top between quotes
   * (titoloECoppa).
   */
  var MIN_SIZE = 34;
  var MIN_ROW = 52;
  var MIN_GAP = 36;
  function minimalFigures(voci, part) {
    var cols = [];
    for (var i = 0; i < voci.length; i += 2) {
      cols.push(voci.slice(i, i + 2));
    }
    cols = cols.slice(0, 3);
    // The left piece draws every column but the last, the right piece the last; one column alone is the left piece's.
    var box = part === "right" ? "info2" : "info";
    var mine = cols.map(function (col, c) {
      return cols.length === 1 ? part !== "right" : (part === "right") === (c === cols.length - 1);
    });
    if (!mine.some(Boolean)) {
      scatole[box] = null;
      return;
    }
    var colour = "rgb(" + (TINTE[inchiostro] || TINTE.bianco) + ")";
    var bottom = G.H - 96;
    var rows = Math.max.apply(null, cols.filter(function (c, k) { return mine[k]; }).map(function (c) { return c.length; }));
    var top = bottom - (rows - 1) * MIN_ROW - MIN_SIZE;
    ctx.save();
    ctx.shadowColor = "rgba(0, 0, 0, 0.45)";
    ctx.shadowBlur = 12;
    ctx.fillStyle = colour;
    ctx.textBaseline = "alphabetic";
    var left = G.W;
    var right = 0;
    cols.forEach(function (col, c) {
      if (!mine[c]) {
        return;
      }
      ctx.font = "600 " + MIN_SIZE + "px 'Inter Tight'";
      var labelW = Math.max.apply(null, col.map(function (v) { return ctx.measureText(minimalLabel(v.label)).width; }));
      ctx.font = "800 " + MIN_SIZE + "px 'Inter Tight'";
      var valueW = Math.max.apply(null, col.map(function (v) { return ctx.measureText(v.value).width; }));
      var w = labelW + MIN_GAP + valueW;
      var x = cols.length === 1 ? (G.W - w) / 2
        : c === 0 ? G.MARGIN + 40
        : c === cols.length - 1 ? G.W - G.MARGIN - 40 - w
        : (G.W - w) / 2;
      col.forEach(function (v, r) {
        var y = bottom - (col.length - 1 - r) * MIN_ROW;
        ctx.textAlign = "left";
        ctx.font = "600 " + MIN_SIZE + "px 'Inter Tight'";
        ctx.fillText(minimalLabel(v.label), x, y);
        ctx.textAlign = "right";
        ctx.font = "800 " + MIN_SIZE + "px 'Inter Tight'";
        ctx.fillText(v.value, x + w, y);
      });
      left = Math.min(left, x);
      right = Math.max(right, x + w);
    });
    ctx.restore();
    scatole[box] = { x: left, y: top, w: right - left, h: bottom - top + 12 };
  }

  /* The word as it is written, not in capitals: the labels arrive in capitals for the other layouts. */
  function minimalLabel(label) {
    return label.charAt(0) + label.slice(1).toLowerCase();
  }

  function numeriInColonna(voci) {
    function piuLarga(scala) {
      return Math.max.apply(null, voci.map(function (v) {
        return Math.max(
          misura(v.label, G.LABEL_SIZE * scala, 500, G.LABEL_TRACK, "etichetta"),
          larghezzaValore(v.value, scala));
      }));
    }
    var scala = Math.min(1, (G.W - 2 * G.MARGIN) / piuLarga(1));
    var largo = piuLarga(scala);
    var sopra = (G.VALUE_BASE - G.LABEL_BASE) * scala;   // dalla riga dell'etichetta a quella della cifra
    var passo = G.STACK_STEP * scala;                    // da una cifra alla cifra sotto
    var primo = q.value - (voci.length - 1) * passo;
    var cima = primo - sopra - G.LABEL_SIZE * scala - 14;
    // La colonna sta al centro qualunque sia l'allineamento, che sposta solo le righe dentro di lei. Fino al 23/11 il blocco
    // andava al margine scelto, e lo spostamento fatto col dito si sommava a quello: una colonna gia' portata verso un lato,
    // allineata da quella parte, usciva dalla cartolina («a volte finiscono fuori dalla card»).
    var x = (G.W - largo) / 2;
    var punto = puntoDi(x, largo);
    scatole.info = { x: x, y: cima, w: largo, h: q.value + 16 - cima };
    voci.forEach(function (v, i) {
      var base = primo + i * passo;
      scritta(v.label, punto, base - sopra, {
        size: G.LABEL_SIZE * scala, weight: 500, track: G.LABEL_TRACK,
        colore: "rgba(255,255,255,.82)", allinea: comeCanvas(), ruolo: "etichetta", sfuma: true
      });
      valoreDa(v.value, inizioValore(v.value, punto, scala), base, scala);
    });
  }

  /* Il punto a cui si appoggia una scritta dentro a un blocco: il suo bordo sinistro, il centro o il bordo destro. */
  function puntoDi(x, largo) {
    return allineamento === "sinistra" ? x : (allineamento === "destra" ? x + largo : x + largo / 2);
  }

  /* L'allineamento come lo chiede scritta(). */
  function comeCanvas() {
    return allineamento === "sinistra" ? "left" : (allineamento === "destra" ? "right" : "center");
  }

  /* Dove comincia una cifra con la sua unita', appoggiata al punto come le etichette. */
  function inizioValore(testo, punto, scala) {
    var largo = larghezzaValore(testo, scala);
    return allineamento === "sinistra" ? punto : (allineamento === "destra" ? punto - largo : punto - largo / 2);
  }

  /** Un filetto verticale fra due colonne, che sfuma in alto e in basso come quelli del piede. */
  function filettoVerticale(x, alto, basso) {
    var tinta = tintaDi(inchiostro);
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
   * The vignette of the mask without veils: the middle stays the photo as it is, the corners darken so the logo reads.
   * Lighter since 23/12 (Luca: «La maschera sembra avere troppa vignettatura»): it starts at 42% of the radius and reaches
   * 50% in the corners; from 08/10 it was 28% and 85%, and it dulled the whole sky.
   */
  function vignetta() {
    var raggio = Math.hypot(G.W / 2, G.H / 2);
    var buio = ctx.createRadialGradient(G.W / 2, G.H / 2, raggio * 0.42, G.W / 2, G.H / 2, raggio);
    buio.addColorStop(0, "rgba(0,0,0,0)");
    buio.addColorStop(0.5, "rgba(0,0,0,.12)");
    buio.addColorStop(1, "rgba(0,0,0,.5)");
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
    if (disposizione === "minimale") {
      minimalTitle(nome);
      return;
    }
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
    // Al centro, e l'allineamento non lo tocca: il nome e' slegato dalle informazioni, e si sposta col dito per conto suo
    // (07/11 sera, Luca: «devo poterlo spostare, metterlo, toglierlo dove voglio»).
    scatole.titolo = {
      x: G.W / 2 - largo / 2, y: cima, w: largo,
      h: (pb ? q.coppa + G.PB_ICON / 2 : q.nome + corpo * 0.24) - cima
    };
    scritta(nome, G.W / 2, q.nome, {
      size: G.NAME_SIZE * q.scalaNome, weight: 700, track: 0, colore: "#fff", allinea: "center", ombra: 18,
      ruolo: "titolo", sfuma: true
    });
  }

  /* The name in «Minimale»: small, between quotes, up at the top on the side away from the logo. */
  function minimalTitle(nome) {
    if (!nome) {
      return;
    }
    var text = "\u201C" + nome + "\u201D";
    var size = 36;
    ctx.save();
    ctx.font = "600 " + size + "px 'Inter Tight'";
    var w = Math.min(ctx.measureText(text).width, G.W - 2 * G.MARGIN - 300);
    var right = posizione === "sinistra";
    var x = right ? G.W - G.MARGIN - 40 - w : G.MARGIN + 40;
    var y = G.LOGO_TOP + 44;
    ctx.shadowColor = "rgba(0, 0, 0, 0.45)";
    ctx.shadowBlur = 12;
    ctx.fillStyle = "rgb(" + (TINTE[inchiostro] || TINTE.bianco) + ")";
    ctx.textAlign = "left";
    ctx.textBaseline = "alphabetic";
    ctx.fillText(fitted(text, w), x, y);
    ctx.restore();
    scatole.titolo = { x: x, y: y - size, w: w, h: size + 12 };
  }

  function coppa(x, centro) {
    var scala = G.PB_ICON / 24;
    ctx.save();
    ctx.translate(x, centro - G.PB_ICON / 2);
    ctx.scale(scala, scala);
    // Nel colore delle scritte, con l'ombra che lo stacca dalla foto: chiara sotto il nero, scura sotto il resto.
    ctx.strokeStyle = "rgb(" + tintaDi(inchiostro) + ")";
    ctx.shadowColor = inchiostro === "nero" ? "rgba(255,255,255,.7)" : "rgba(0,0,0,.85)";
    ctx.shadowBlur = 12;
    ctx.lineWidth = 2;
    ctx.lineCap = "round";
    ctx.lineJoin = "round";
    ctx.stroke(new Path2D(COPPA));
    ctx.restore();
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
   * il piede restano Poppins in ogni scelta, perche' sono la voce del marchio. Con il racing le cifre e il nome in Kanit corsivo. Knewave ha un peso solo, quindi il peso chiesto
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
    // Il racing (23/11, Luca, dal mock della card: «aggiungi anche la possibilità di selezionare lo stile di font presente
    // qua»; poi «pulito, pennello, racing»): le cifre e il nome in Kanit corsivo grassetto, le etichette come il pulito. Kanit 700 corsivo c'e' gia', e' quello
    // delle etichette a pennello: nessun file in piu'.
    if (carattereScelto === "racing" && (ruolo === "numero" || ruolo === "titolo")) {
      return "italic 700 " + size + "px Kanit, Poppins, sans-serif";
    }
    // Il pulito: cifre, etichette e titolo in Inter Tight (Luca, 08/10, dal mockup: «font ok»); il claim e il piede restano
    // Poppins, la voce del marchio, che non cambia.
    if (ruolo === "numero" || ruolo === "titolo") {
      return "800 " + size + "px 'Inter Tight', Poppins, sans-serif";
    }
    if (ruolo === "etichetta") {
      return "600 " + size + "px 'Inter Tight', Poppins, sans-serif";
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
   * Una tinta piena, con l'opacita' che la scritta ha in bianco: le etichette restano un gradino sotto ai numeri in ogni
   * colore. Il claim passa il suo inchiostro, che e' quello del marchio: con una tavolozza, sfumato come lui lungo la sua
   * larghezza. Le scritte dell'atleta, mai: le loro tinte sono piene.
   */
  function colore(opzioni, inizio, larghezza, c) {
    var tinta = opzioni.inchiostro || inchiostro;
    // Sfuma solo l'inchiostro che la scritta porta, quello del marchio: «tiffany» e' anche una tinta delle scritte, e chiesto
    // alle tavolozze con quello delle scritte le informazioni in Tiffany uscivano sfumate di corallo (23/11, Luca: «Tiffany
    // non è pieno ma è sfumato nelle info»).
    if (TAVOLOZZE[opzioni.inchiostro] && opzioni.sfuma) {
      return sfumaturaDi(c, opzioni.inchiostro, inizio, larghezza);
    }
    var alfa = /rgba\([^)]*,\s*([\d.]+)\)/.exec(opzioni.colore);
    return "rgba(" + tintaDi(tinta) + ", " + (alfa ? alfa[1] : "1") + ")";
  }

  /* Il colore pieno di una tinta; una tavolozza, che e' del marchio, lo da' col suo accento. */
  function tintaDi(tinta) {
    return TINTE[tinta] || (TAVOLOZZE[tinta] ? TAVOLOZZE[tinta][0] : TINTE.bianco);
  }

  /*
   * Le cifre a pennello, assottigliate.
   *
   * Knewave ha un peso solo, e un peso che il carattere non ha il browser non lo sa fare piu'
   * sottile - lo sa fare solo piu' grasso, inventandolo. Quindi si toglie il bordo a mano: le cifre
   * si scrivono su una tela a parte, poi la stessa scritta si ripassa con un tratto largo il
   * doppio dell'erosione in "destination-out", che cancella quel tanto da ogni lato di ogni
   * tratto. Quello che resta si posa sulla cartolina con l'ombra gia' impostata, che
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

  /* The file of a blob. A picture that already has a name, one made by another page, keeps it. */
  function nuovoFile(blob) {
    if (blob && /^video\//.test(blob.type)) {
      return new File([blob], /mp4/.test(blob.type) ? "myono.mp4" : "myono.webm", { type: blob.type });
    }
    return new File([blob], (blob && blob.name) || "myono.jpg", { type: "image/jpeg" });
  }

  /* Lo sfondo e' un video: allora esce un video. */
  function conVideo() {
    return !!video && photo === video;
  }

  /*
   * L'immagine che esce: la cartolina, e sopra le due scritte dove e grandi come le ha lasciate il dito. Un pezzo nel
   * cestino non c'e'.
   */
  function composta() {
    var tela = document.createElement("canvas");
    tela.width = G.W;
    tela.height = G.H;
    var c = tela.getContext("2d");
    // La foto alla sua posa sotto, poi la cartolina con i veli e il marchio, poi le scritte.
    dipingiFoto(c);
    c.drawImage(sopraLaFoto(), 0, 0);
    return tela;
  }

  /*
   * Tutto quello che sta sopra la foto, trasparente dove la foto si vede: la cartolina con i veli e il marchio, e le scritte
   * alla loro posa. Una volta per l'immagine, e una volta sola per il video: i fotogrammi cambiano solo sotto.
   */
  function sopraLaFoto() {
    var tela = document.createElement("canvas");
    tela.width = G.W;
    tela.height = G.H;
    var c = tela.getContext("2d");
    racingShade(c);
    c.drawImage(canvas, 0, 0);
    PEZZI.forEach(function (nome) {
      var o = spostamenti[nome];
      var centroPezzo = centro(nome);
      if (!strati[nome] || o.via || !centroPezzo) {
        return;
      }
      // Riscritto alla sua misura, non ingrandito: la tela del pezzo e' grande quanto la cartolina, e ingrandita tre volte
      // le lettere uscivano sfocate. Le funzioni che disegnano scrivono su ctx, come in disegna().
      c.save();
      c.translate(centroPezzo.x + o.x, centroPezzo.y + o.y);
      c.rotate(o.r || 0);
      c.scale(o.s, o.s);
      c.translate(-centroPezzo.x, -centroPezzo.y);
      var cartolina = ctx;
      ctx = c;
      scriviPezzo(nome);
      ctx = cartolina;
      c.restore();
    });
    return tela;
  }

  function immagine() {
    return new Promise(function (risolvi) {
      composta().toBlob(risolvi, "image/jpeg", 0.92);
    });
  }

  /*
   * Il formato del video che esce: MP4 dove il telefono lo registra (iPhone; Chrome e la WebView di Android recenti), che e'
   * quello che Instagram e WhatsApp prendono; altrimenti WebM. Null dove non si registra niente.
   */
  function formatoVideo() {
    if (typeof MediaRecorder === "undefined" || typeof MediaRecorder.isTypeSupported !== "function"
      || typeof HTMLCanvasElement.prototype.captureStream !== "function") {
      return null;
    }
    var tipi = ["video/mp4;codecs=avc1", "video/mp4", "video/webm;codecs=vp9", "video/webm;codecs=vp8", "video/webm"];
    for (var i = 0; i < tipi.length; i++) {
      if (MediaRecorder.isTypeSupported(tipi[i])) {
        return tipi[i];
      }
    }
    return null;
  }

  /*
   * Il video della cartolina (05/12): una tela come quella dell'immagine, ridipinta a ogni fotogramma - il video alla sua posa
   * sotto, la cartolina con le scritte sopra, fatta una volta (sopraLaFoto) - e registrata dal telefono (captureStream e
   * MediaRecorder) mentre il video scorre da capo, fino alla fine o a VIDEO_MAX_S. Dura quanto il video: per questo il
   * bottone dice «Preparo il video…». Senza audio: la cartolina e' quella delle storie, dove la musica si sceglie dopo.
   *
   * Finisce sempre (revisione del 05/12: un registratore che non parte lasciava i bottoni spenti per sempre): una scadenza
   * armata prima di tutto, un errore del video o del registratore, o l'annullamento (registrazione.annulla, da lasciaIlVideo)
   * la chiudono. Rifiuta con un codice: NO_VIDEO dove il telefono non registra, CANCELLED se il foglio si e' chiuso o si e'
   * scelto altro, FAILED se non e' uscito niente - o quasi niente: un video che non e' ripartito (iPhone col risparmio energetico, se il tocco non l'ha svegliato: wakeTheVideo).
   * La posa e il fondo sono quelli del tocco: un dito sulla cartolina durante la registrazione non entra nel video.
   */
  function filmato() {
    var tipo = formatoVideo();
    if (!tipo) {
      return Promise.reject({ code: "NO_VIDEO" });
    }
    var v = video;
    var posa = { x: fotoPosa.x, y: fotoPosa.y, s: fotoPosa.s };
    var inchiostroAllInizio = inchiostro;
    var durata = Math.min(VIDEO_MAX_S, isFinite(v.duration) && v.duration > 0 ? v.duration : VIDEO_MAX_S);
    return new Promise(function (risolvi, rifiuta) {
      var finito = false;
      var annullato = false;
      var giro = 0;
      var flusso = null;
      var registratore = null;
      var pezzi = [];
      var arrivato = 0;
      var tela = document.createElement("canvas");
      tela.width = G.W;
      tela.height = G.H;
      var c = tela.getContext("2d");
      var sopra = sopraLaFoto();
      var scadenza = setTimeout(basta, (durata + 5) * 1000);
      var aOgniFotogramma = typeof v.requestVideoFrameCallback === "function";
      var fotogrammiVisti = 0;
      var riserva = 0;

      function fotogramma() {
        // La posa e il fondo del tocco, rimessi subito: e' tutto nello stesso giro, e nessun altro li legge nel mezzo.
        var adesso = fotoPosa;
        var tinta = inchiostro;
        fotoPosa = posa;
        inchiostro = inchiostroAllInizio;
        dipingiFoto(c);
        fotoPosa = adesso;
        inchiostro = tinta;
        c.drawImage(sopra, 0, 0);
      }
      function chiudi() {
        if (aOgniFotogramma) {
          v.cancelVideoFrameCallback(giro);
        } else {
          cancelAnimationFrame(giro);
        }
        clearTimeout(scadenza);
        clearTimeout(riserva);
        v.removeEventListener("error", basta);
        v.removeEventListener("ended", basta);
        if (flusso) {
          flusso.getTracks().forEach(function (t) { t.stop(); });
        }
        if (registrazione && registrazione.di === v) {
          registrazione = null;
        }
        v.loop = true;
      }
      function esito() {
        chiudi();
        if (annullato) {
          rifiuta({ code: "CANCELLED" });
          return;
        }
        if (video === v) {
          var riparte = v.play();
          if (riparte && typeof riparte.catch === "function") {
            riparte.catch(function () {});
          }
        }
        if (!pezzi.length || arrivato < Math.min(0.5, durata / 2)) {
          rifiuta({ code: "FAILED" });
          return;
        }
        risolvi(new Blob(pezzi, { type: tipo.split(";")[0] }));
      }
      function basta() {
        if (finito) {
          return;
        }
        finito = true;
        arrivato = v.currentTime || arrivato;
        if (registratore && registratore.state !== "inactive") {
          registratore.stop();
          return;
        }
        esito();
      }
      function passo() {
        if (finito) {
          return;
        }
        fotogrammiVisti++;
        fotogramma();
        arrivato = Math.max(arrivato, v.currentTime);
        if (v.ended || v.currentTime >= durata) {
          basta();
          return;
        }
        prossimo();
      }
      // Un disegno per ogni fotogramma del video, quando arriva, e non uno per giro dello schermo: un video a 60 li ha tutti,
      // uno a 30 non ne disegna due uguali. Dove il telefono non lo sa fare, il giro dello schermo.
      // E se i fotogrammi del video non arrivano a dirlo (revisione del 05/12: la tela resterebbe sul primo, e il video fermo
      // uscirebbe come buono), dopo mezzo secondo senza un fotogramma si torna al giro dello schermo.
      function prossimo() {
        if (!aOgniFotogramma) {
          giro = requestAnimationFrame(passo);
          return;
        }
        giro = v.requestVideoFrameCallback(passo);
        if (!riserva && !fotogrammiVisti) {
          riserva = setTimeout(function () {
            if (finito || fotogrammiVisti) {
              return;
            }
            v.cancelVideoFrameCallback(giro);
            aOgniFotogramma = false;
            giro = requestAnimationFrame(passo);
          }, 500);
        }
      }

      registrazione = { di: v, annulla: function () { annullato = true; basta(); } };
      v.addEventListener("error", basta);
      // Alla fine del video non arriva piu' un fotogramma che lo dica: lo dice lui.
      v.addEventListener("ended", basta);
      try {
        // Senza un numero: ogni disegno e' un fotogramma, e il ritmo lo da' il video. Con un tetto (era 30, poi 60) la tela si
        // prende a tempo, e un disegno che cade fra due prese si perde: sul banco 43 al secondo contro 53, e 14 contro 29 col
        // processore rallentato (05/12).
        flusso = tela.captureStream();
        registratore = new MediaRecorder(flusso, { mimeType: tipo, videoBitsPerSecond: VIDEO_BITS });
      } catch (e) {
        registratore = null;
        basta();
        return;
      }
      registratore.addEventListener("dataavailable", function (e) {
        if (e.data && e.data.size) {
          pezzi.push(e.data);
        }
      });
      registratore.addEventListener("stop", esito);
      registratore.addEventListener("error", basta);
      // Da capo, senza loop: la registrazione finisce dove finisce il video. Senza fermarlo: un play() qui, fuori dal tocco,
      // WebKit con il risparmio energetico lo rifiuta (wakeTheVideo). Riparte solo se era fermo.
      v.loop = false;
      v.addEventListener("seeked", function () {
        if (finito) {
          return;
        }
        try {
          fotogramma();
          registratore.start(250);
        } catch (e) {
          basta();
          return;
        }
        if (v.paused) {
          var parte = v.play();
          if (parte && typeof parte.catch === "function") {
            parte.catch(basta);
          }
        }
        prossimo();
      }, { once: true });
      v.currentTime = 0;
    });
  }

  /*
   * La firma della cartolina che un video registrato rappresenta: il video, la sua posa, le scritte e ogni scelta. Uguale, il
   * video gia' fatto e' ancora quello giusto.
   */
  function firmaDelVideo() {
    var nome = sheet.querySelector("[data-story-name]");
    return JSON.stringify([videoUrl, fotoPosa, spostamenti, carattereScelto, inchiostro, inchiostroMarchio, posizione,
      disposizione, allineamento, maschera, sagome, fotoBn, cardLook, cardPalette, cardFigures, cardInk, figureTone,
      nome ? nome.value : ""]);
  }

  /*
   * Mentre il video si prepara: i due bottoni dicono «Preparo il video…» e non si toccano, e nemmeno la scelta di un altro file.
   * Restituisce chi rimette tutto com'era. Le parole di prima sono quelle del bottone, non un «Video salvato» rimasto li'.
   */
  function preparando() {
    registrando = true;
    var bottoni = sheet.querySelectorAll("[data-story-save], [data-story-share]");
    var scelta = sheet.querySelector("[data-story-photo]");
    scelta.disabled = true;
    bottoni.forEach(function (b) {
      clearTimeout(b.storyTimer);
      b.dataset.storyBefore = b.dataset.storyWords || b.textContent;
      delete b.dataset.storyWords;
      b.disabled = true;
      if (b.dataset.storyPreparing) {
        b.textContent = b.dataset.storyPreparing;
      }
    });
    return function () {
      registrando = false;
      scelta.disabled = false;
      bottoni.forEach(function (b) {
        b.disabled = false;
        if (b.dataset.storyBefore) {
          b.textContent = b.dataset.storyBefore;
          delete b.dataset.storyBefore;
        }
      });
    };
  }

  /*
   * Il video, con i bottoni che lo dicono mentre si registra; dove non si registra, il bottone lo dice e basta. Con la
   * cartolina uguale a quella dell'ultimo video, quello, subito.
   */
  function preparaIlVideo(button) {
    if (registrando) {
      return Promise.reject({ code: "BUSY" });
    }
    if (!formatoVideo()) {
      sayOnTheButton(button, "storyNoVideo");
      return Promise.reject({ code: "NO_VIDEO" });
    }
    var firma = firmaDelVideo();
    if (ultimoVideo && ultimoVideo.firma === firma) {
      return Promise.resolve(ultimoVideo.blob);
    }
    var fine = preparando();
    return Promise.resolve().then(filmato).then(function (blob) {
      fine();
      ultimoVideo = { firma: firma, blob: blob };
      return blob;
    }, function (errore) {
      fine();
      if (!errore || errore.code !== "CANCELLED") {
        sayOnTheButton(button, "storyFailed");
      }
      throw errore && errore.code ? errore : { code: "FAILED" };
    });
  }

  /* Gli scarti che il bottone ha gia' detto, o che non hanno niente da dire. */
  function giaDetto(errore) {
    var code = errore && errore.code;
    return code === "NO_VIDEO" || code === "BUSY" || code === "CANCELLED" || code === "FAILED";
  }

  /*
   * «Salva l'immagine» (01/11, Luca dall'iPhone: «non permette di salvare l'immagine nel telefono, non la fa scaricare»). Un
   * <a download> non porta l'immagine fra le foto: nell'app non succede niente, e in Safari su iPhone finisce, se ci arriva,
   * fra i file scaricati.
   *
   * NELL'APP lo fa il telefono (27/11, Davide: «ancora non fa salvare né condividere storie dalla versione app mobile»): il
   * comando shareImage del plugin di casa salva nelle Foto, o apre il foglio di condivisione di iOS e di Android, con
   * l'immagine che gli diamo. Fino ad allora passava da navigator.share di WKWebView, che vuole il tocco ancora «vivo»
   * quando parte: dopo la composizione della cartolina (toBlob, asincrona) il tocco non c'era piu', e WKWebView rifiutava
   * in silenzio - il catch qui sotto lo prendeva per un «annulla». Un'app di prima, senza il comando, rifiuta e si ricade
   * sulla strada del browser.
   *
   * NEL BROWSER, su iPhone e iPad si salva dal foglio di condivisione del telefono, che ha «Salva immagine» in cima e la
   * mette nelle Foto; altrove (il computer, Android nel browser) lo scaricamento di sempre.
   */
  function salva(event) {
    var bottone = event && event.currentTarget;
    if (nativeImage()) {
      shareFromThePhone("save", bottone, function () { saveFromTheBrowser(bottone); });
      return;
    }
    saveFromTheBrowser(bottone);
  }

  function saveFromTheBrowser(button) {
    if (salvaDalFoglio()) {
      shareFromTheBrowser(button);
      return;
    }
    var fatto = conVideo() ? preparaIlVideo(button) : immagine();
    fatto.then(function (blob) {
      var url = URL.createObjectURL(blob);
      var a = document.createElement("a");
      a.href = url;
      a.download = nuovoFile(blob).name;
      document.body.appendChild(a);
      a.click();
      a.remove();
      // Rilasciato subito: un object URL vive finche' vive il documento, e un atleta che prova
      // cinque foto ne lascerebbe cinque interi in memoria.
      setTimeout(function () { URL.revokeObjectURL(url); }, 1000);
    }).catch(function () {
      // Il bottone l'ha gia' detto (preparaIlVideo, sayOnTheButton), o era un secondo tocco.
    });
  }

  /* Dove si salva dal foglio di condivisione: iPhone e iPad (anche quelli che si dicono Mac), e l'app, se sa condividere un file. */
  function salvaDalFoglio() {
    var capacitor = window.Capacitor;
    var nellApp = !!(capacitor && typeof capacitor.isNativePlatform === "function" && capacitor.isNativePlatform());
    var ios = /iPhone|iPad|iPod/.test(navigator.userAgent)
      || (navigator.platform === "MacIntel" && navigator.maxTouchPoints > 1);
    var prova = conVideo() ? new Blob([], { type: (formatoVideo() || "video/mp4").split(";")[0] }) : new Blob();
    return (nellApp || ios) && !!navigator.canShare && navigator.canShare({ files: [nuovoFile(prova)] });
  }

  function condividiNativo(event) {
    var bottone = event && event.currentTarget;
    if (nativeImage()) {
      shareFromThePhone("share", bottone, function () { shareFromTheBrowser(bottone); });
      return;
    }
    shareFromTheBrowser(bottone);
  }

  /* A page with a picture of its own (`make`) has said nothing yet when making it fails, so here the button says it. */
  function shareFromTheBrowser(button, make) {
    // La WebView di Android non ha navigator.share: senza, un TypeError fuori dal catch (revisione del 27/11).
    if (typeof navigator.share !== "function") {
      return;
    }
    var fatto = conVideo() ? preparaIlVideo(button) : (make || immagine)();
    fatto.then(function (blob) {
      var file = nuovoFile(blob);
      // Safari vuole il tocco ancora «vivo»: dopo la registrazione non c'e' piu', e rifiuta. Il video resta pronto
      // (ultimoVideo), e il bottone dice di toccare ancora: il secondo tocco lo condivide subito, dentro il tocco.
      return navigator.share({ files: [file] }).catch(function (errore) {
        if (errore && errore.name === "NotAllowedError" && file.type.indexOf("video/") === 0) {
          sayOnTheButton(button, "storyAgain");
        } else if (make && errore && errore.name !== "AbortError" && errore.name !== "InvalidStateError") {
          sayOnTheButton(button, "storyFailed");
        }
        // Annullare la condivisione non e' un errore, e non ha niente da dire all'atleta.
      });
    }).catch(function () {
      // Il bottone l'ha gia' detto (preparaIlVideo), o era un secondo tocco.
      if (make) {
        sayOnTheButton(button, "storyFailed");
      }
    });
  }

  /* Whether this device can hand a picture to another app: the phone's command in the app, the share sheet in the browser. */
  function canShareImage() {
    return !!nativeImage() || (!!navigator.canShare && navigator.canShare({ files: [nuovoFile(new Blob())] }));
  }

  /*
   * Shares the picture another page made, phone first. An older Android app has neither the command nor navigator.share:
   * there the button says it did not work, instead of staying silent.
   */
  function shareMade(button, make) {
    if (!nativeImage()) {
      shareFromTheBrowser(button, make);
      return;
    }
    shareFromThePhone("share", button, function () {
      if (typeof navigator.share !== "function") {
        sayOnTheButton(button, "storyFailed");
        return;
      }
      shareFromTheBrowser(button, make);
    }, make);
  }

  /* Downloads the picture another page made, where nothing can share it: a computer. */
  function downloadMade(button, make) {
    make().then(function (blob) {
      var url = URL.createObjectURL(blob);
      var link = document.createElement("a");
      link.href = url;
      link.download = nuovoFile(blob).name;
      document.body.appendChild(link);
      link.click();
      link.remove();
      setTimeout(function () { URL.revokeObjectURL(url); }, 1000);
    }).catch(function () {
      sayOnTheButton(button, "storyFailed");
    });
  }

  /* Il comando del telefono, nell'app; null nel browser. Il ponte risponde a qualunque nome: un'app di prima rifiuta. */
  function nativeImage() {
    var capacitor = window.Capacitor;
    var inTheApp = !!(capacitor && typeof capacitor.isNativePlatform === "function" && capacitor.isNativePlatform());
    var plugin = inTheApp && capacitor.Plugins && capacitor.Plugins.MyonoHealth;
    return plugin && typeof plugin.shareImage === "function" ? plugin : null;
  }

  /*
   * La cartolina al telefono, in JPEG e in base64 (il ponte porta testo). «save» la mette nelle Foto, «share» apre il foglio
   * di condivisione. Il bottone dice com'e' andata per due secondi, con le frasi che il server ha scritto sul bottone; un
   * annullamento nel foglio non dice niente. UNIMPLEMENTED (un'app di prima) ricade sulla strada del browser. `make` e'
   * l'immagine di un'altra pagina (shareMade); senza, la cartolina.
   */
  function shareFromThePhone(mode, button, otherwise, make) {
    var plugin = nativeImage();
    // Un tocco alla volta: due tocchi su «Salva» erano due copie nelle Foto, e su iPhone due fogli uno sopra l'altro.
    if (button && button.dataset.storyBusy) {
      return;
    }
    if (button) {
      button.dataset.storyBusy = "1";
    }
    var isVideo = conVideo();
    var fatto;
    if (isVideo) {
      // Il video lo monta il telefono (videoFromThePhone). Un'app di prima non sa montarlo (UNIMPLEMENTED), un video che il
      // telefono non sa leggere (VIDEO) nemmeno, e un montaggio che non riesce (MONTAGE_FAILED: un codificatore che non regge
      // un 4K a 60, per esempio) si riproverebbe uguale: li' la registrazione nella pagina, come prima, con il suo comando
      // shareVideo - e un'app ancora piu' vecchia, che non ha nemmeno quello, risponde di nuovo UNIMPLEMENTED, come sotto.
      fatto = videoFromThePhone(plugin, mode).catch(function (error) {
        var code = error && error.code;
        if (code !== "UNIMPLEMENTED" && code !== "VIDEO" && code !== "MONTAGE_FAILED") {
          throw error;
        }
        return preparaIlVideo(button).then(base64Of).then(function (data) {
          return plugin.shareVideo({ mode: mode, data: data });
        });
      });
    } else {
      fatto = (make || immagine)().then(base64Of).then(function (data) {
        return plugin.shareImage({ mode: mode, data: data });
      });
    }
    fatto.then(function (answer) {
      if (mode === "save" && answer && answer.done) {
        sayOnTheButton(button, isVideo ? "storyVideoSaved" : "storySaved");
      }
    }).catch(function (error) {
      var code = error && error.code;
      // Il bottone ha gia' detto com'e' andata la registrazione, o era un secondo tocco, o il foglio si e' chiuso. Solo per il
      // video: per un'immagine FAILED e' il telefono che non l'ha salvata, e nessuno l'ha ancora detto.
      if (isVideo && giaDetto(error)) {
        return;
      }
      if (code === "UNIMPLEMENTED") {
        // Un'app di prima non sa salvare un video: la strada del browser nell'app non lo salva (Android) o vuole un tocco che
        // non c'e' piu' (iPhone), quindi il bottone dice di aggiornare l'app invece di registrare una seconda volta.
        if (isVideo) {
          sayOnTheButton(button, "storyOldApp");
          return;
        }
        otherwise();
        return;
      }
      // UNAVAILABLE e' Android 9 e prima: li' la strada del browser nell'app non c'e', e il bottone lo dice invece di tacere.
      sayOnTheButton(button, code === "DENIED" ? "storyDenied" : code === "UNAVAILABLE" ? "storyUnavailable" : "storyFailed");
    }).then(function () {
      if (button) {
        delete button.dataset.storyBusy;
      }
    });
  }

  /* Un blob in base64, senza la testa del data: URI: il ponte con il telefono porta testo. */
  function base64Of(blob) {
    return new Promise(function (resolve, reject) {
      var reader = new FileReader();
      reader.onload = function () { resolve(String(reader.result).split(",")[1] || ""); };
      reader.onerror = reject;
      reader.readAsDataURL(blob);
    });
  }

  /*
   * Il video della cartolina montato dal telefono (05/12, Luca, sul video salvato dall'iPhone: «Fa pena come fps e condivisa
   * direttamente su ig ancora peggio»; scelto «Montaggio sul telefono»). La registrazione nella pagina dipinge ogni fotogramma
   * del video su una tela, e su iPhone copiare un fotogramma 4K HDR nella pagina costa piu' di un giro dello schermo: usciva a
   * 17,5 fotogrammi al secondo, a scatti, e Instagram li peggiorava ricomprimendo. Qui il telefono monta il video com'e' -
   * i suoi fotogrammi, la sua qualita', il suo audio - con la cartolina sopra come immagine, con l'hardware, e piu' veloce
   * del video stesso.
   *
   * Al telefono vanno tre cose: il file del video, a pezzi da 4 MB (il ponte porta testo, e un video da cento megabyte in
   * una stringa sola non ci sta); la cartolina senza il video, in PNG con il buco dove il video si vede (sopraLaFoto); e il
   * rettangolo dove il video sta sulla cartolina da 1080 per 1920, alla posa del tocco, con il colore del fondo dove un
   * video spostato non arriva. Il file resta nell'app solo il tempo del montaggio, come quello che esce.
   */
  var VIDEO_PIECE = 4 * 1024 * 1024;
  function videoFromThePhone(plugin, mode) {
    if (registrando) {
      return Promise.reject({ code: "BUSY" });
    }
    var file = videoFile;
    if (!file) {
      return Promise.reject({ code: "VIDEO" });
    }
    var id = videoId();
    var m = misuraFoto();
    var place = { x: (G.W - m.w) / 2 + fotoPosa.x, y: (G.H - m.h) / 2 + fotoPosa.y, w: m.w, h: m.h };
    var overlay = sopraLaFoto().toDataURL("image/png").split(",")[1] || "";
    var background = fondoColore();
    var done = preparando();
    function send(offset) {
      // Chiuso il foglio, o scelto un altro file, il video non si manda piu'.
      if (videoFile !== file) {
        return Promise.reject({ code: "CANCELLED" });
      }
      if (offset >= file.size) {
        return Promise.resolve();
      }
      return base64Of(file.slice(offset, offset + VIDEO_PIECE)).then(function (data) {
        return inTime(plugin.videoChunk({ id: id, offset: offset, data: data }), VIDEO_PIECE_S);
      }).then(function () {
        return send(offset + VIDEO_PIECE);
      });
    }
    return send(0).then(function () {
      // Salvare o condividere aspetta l'atleta (il permesso delle Foto, il foglio aperto): la scadenza e' larga.
      return inTime(plugin.composeVideo({ id: id, mode: mode, overlay: overlay, x: place.x, y: place.y, w: place.w, h: place.h,
        background: background, seconds: VIDEO_MAX_S }), VIDEO_MONTAGE_S);
    }).then(function (answer) {
      done();
      return answer;
    }, function (error) {
      done();
      // FAILED, qui, e' il telefono: il bottone non l'ha ancora detto (giaDetto lo prenderebbe per la registrazione).
      throw error && error.code === "FAILED" ? { code: "MONTAGE_FAILED" } : error;
    });
  }

  /*
   * Una risposta del telefono con una scadenza (revisione del 05/12): un comando che non risponde - un montaggio bloccato -
   * lasciava i bottoni spenti per sempre, come la registrazione prima della sua scadenza. Il bottone dice «riprova».
   */
  var VIDEO_PIECE_S = 30;
  var VIDEO_MONTAGE_S = 300;
  function inTime(promise, seconds) {
    return new Promise(function (resolve, reject) {
      var timer = setTimeout(function () { reject({ code: "TIMEOUT" }); }, seconds * 1000);
      promise.then(function (value) {
        clearTimeout(timer);
        resolve(value);
      }, function (error) {
        clearTimeout(timer);
        reject(error);
      });
    });
  }

  /* Il nome del video in arrivo al telefono: un UUID, l'unica forma che il telefono accetta. */
  function videoId() {
    if (window.crypto && typeof window.crypto.randomUUID === "function") {
      return window.crypto.randomUUID();
    }
    var b = new Uint8Array(16);
    window.crypto.getRandomValues(b);
    b[6] = (b[6] & 0x0f) | 0x40;
    b[8] = (b[8] & 0x3f) | 0x80;
    var h = Array.prototype.map.call(b, function (x) { return (x + 0x100).toString(16).slice(1); }).join("");
    return h.slice(0, 8) + "-" + h.slice(8, 12) + "-" + h.slice(12, 16) + "-" + h.slice(16, 20) + "-" + h.slice(20);
  }

  /*
   * Where the words of a button are: its last piece with some text. Writing textContent on the button would take away the
   * icon beside the words («Condividi l'immagine» of the year has one).
   */
  function wordsOf(button) {
    var texts = Array.prototype.filter.call(button.childNodes, function (node) {
      return node.nodeType !== Node.COMMENT_NODE && !(node instanceof SVGElement) && node.textContent.trim();
    });
    return texts[texts.length - 1] || button;
  }

  function rename(button, words) {
    wordsOf(button).textContent = words;
  }

  function sayOnTheButton(button, key) {
    var words = button && button.dataset[key];
    if (!words) {
      return;
    }
    if (!button.dataset.storyWords) {
      button.dataset.storyWords = wordsOf(button).textContent;
    }
    rename(button, words);
    clearTimeout(button.storyTimer);
    button.storyTimer = setTimeout(function () {
      rename(button, button.dataset.storyWords);
      // Via, o ogni cambio dopo (una foto al posto del video) troverebbe le parole di allora (revisione del 05/12).
      delete button.dataset.storyWords;
    }, 2500);
  }
})();
