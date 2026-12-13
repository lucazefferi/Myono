/*
 * La corsa dal vivo (lotto 1 dei moduli in esecuzione, 10/10): corsa, trail e bici con il GPS del telefono.
 * docs/prodotto/ALLENAMENTI-IN-ESECUZIONE.md.
 *
 * LA POSIZIONE NON LASCIA IL TELEFONO (Luca, 10/10: «resta sul telefono»). Le coordinate stanno in una variabile finche'
 * servono a misurare il tratto dopo, e basta: non vanno nella copia sul telefono, non vanno nella richiesta, non vanno
 * nella console. Al server arrivano solo i numeri finali, con «Salva allenamento»; e, dal 15/11, a START il fatto che una
 * registrazione e' aperta - la chiave, lo sport, l'inizio, la seduta in programma (openNote) -, per il promemoria in chat.
 *
 * NIENTE SI SALVA DA SOLO: allo STOP il riepilogo, e l'allenamento entra nello storico solo con «Salva allenamento».
 *
 * Le funzioni pure stanno in cima e si provano con node (mobile/tests/run.test.mjs), come health-sync.js; sotto, la pagina.
 * Ogni testo viene dalla pagina (data-run-texts) e si scrive con textContent: niente HTML dallo script, su una pagina a
 * cui il telefono da' la posizione.
 */
(function (root) {
  'use strict';

  // ---------------------------------------------------------------------------------------------------------------
  // Le funzioni pure
  // ---------------------------------------------------------------------------------------------------------------

  /** Il raggio medio della Terra, in metri: la distanza fra due punti e' un arco di cerchio massimo. */
  var EARTH_M = 6371008.8;

  /**
   * Il filtro del GPS, per sport. Un punto con una precisione peggiore di worstAccuracy si scarta: 50 metri, come
   * OpenTracks e l'esempio di Apple (Luca, 10/10: «tienile se sono coerenti con lo standard delle altre app»). Erano 25
   * (35 nel trail), piu' severi di tutti: in una via fra i palazzi buttavano punti buoni, e i chilometri con loro. Il
   * tremolio di un punto largo lo tiene fermo step(), che conta solo un passo piu' lungo della sua precisione. Un salto
   * piu' veloce di fastest metri al secondo e' un GPS impazzito, non un atleta: largo uguale per tutti e tre, perche' uno
   * sport sbagliato non deve buttare i chilometri - li giudica il server, che sa offrire di salvare senza distanza.
   */
  var RULES = {
    RUNNING: { worstAccuracy: 50, fastest: 30, still: 0.5 },
    TRAIL: { worstAccuracy: 50, fastest: 30, still: 0.5 },
    CYCLING: { worstAccuracy: 50, fastest: 30, still: 1.0 },
    // Camminata e trekking (11/10): lo stesso filtro, e lo stesso salto massimo, largo per tutti. Fermi sotto i 0,3 m/s:
    // una salita ripida a piedi va a 0,4.
    WALKING: { worstAccuracy: 50, fastest: 30, still: 0.3 },
    HIKING: { worstAccuracy: 50, fastest: 30, still: 0.3 },
    // «Altro sport» (08/11): a tempo, senza GPS (TIME_ONLY nel server), e c'e' perche' la copia sul telefono lo riconosca.
    // Dal 15/11 col GPS quando lo sport scritto si misura in distanza (byTime, sotto): il filtro di tutti, e lo stesso
    // salto massimo - 30 m/s sono 108 km/h, sopra a ogni discesa in bici o sugli sci, ed e' anche il tetto di velocita' media
    // che il server accetta per questi sport (LiveWorkoutService.FASTEST_NAMED_MPS).
    OTHER: { worstAccuracy: 50, fastest: 30, still: 0.3 }
  };

  /**
   * Gli sport che si misurano a tempo: niente GPS, niente km scritti, la riga lo dice (LiveWorkoutService.TIME_ONLY). Per
   * «Altro sport» dipende dal nome scritto: vedi byTime.
   */
  var TIME_ONLY = { OTHER: true };

  /**
   * Se questa registrazione si misura a tempo, senza GPS. «Altro sport» lo e', tranne quando il nome scritto e' di uno
   * sport che si misura in distanza (Luca, 15/11: «coach deve capire che sport è e applicare gps se ha senso» - la
   * mountain bike, lo sci di fondo, il kayak; non gli sport a motore, «nessuno gira in moto col telefono»): lo dice il server sulla pagina, dalla lettura del nome (data-by-distance), e la
   * registrazione lo tiene da START nella copia (byDistance). Si chiede alla registrazione e non alla pagina: dopo START
   * il modo non cambia piu', anche se la lettura del nome arriva a meta' e la pagina riaperta avrebbe il GPS - i km
   * partirebbero da meta' allenamento.
   */
  function byTime(run) {
    return !!TIME_ONLY[run.sport] && run.byDistance !== true;
  }

  /**
   * Come va ridisegnata la pagina per la copia che riprende: 'time' se la copia e' nata a tempo e la pagina ha il GPS,
   * 'distance' se e' nata in distanza e la pagina e' a tempo, null se sono gia' d'accordo, o non c'e' una copia di questo
   * sport. Dopo START decide la copia (byTime), nei due versi: il secondo e' una registrazione col GPS la cui seduta non
   * c'e' piu', o il cui nome non si legge piu' in distanza - la pagina a tempo diceva «GPS spento nei consensi» e il passo
   * al posto della velocita' (revisione, 15/11).
   *
   * @param pageByTime se il server ha disegnato la pagina a tempo (data-time-only)
   */
  function drawnFor(draft, pageSport, pageByTime) {
    if (!draft || draft.sport !== pageSport || !TIME_ONLY[draft.sport]) {
      return null;
    }
    var copyByTime = byTime(draft);
    return copyByTime === !!pageByTime ? null : (copyByTime ? 'time' : 'distance');
  }

  /**
   * Se una registrazione finita e' oltre quello che il server salva: piu' di limits.movingS secondi in movimento, o piu'
   * di limits.elapsedS fra START e STOP (LiveWorkoutService.LONGEST_MOVING_S e LONGEST_ELAPSED, che la pagina porta: i
   * numeri stanno la'). Da quando una registrazione non si ferma piu' da sola, una dimenticata «in corso» per un giorno
   * arriva qui: il riepilogo lo dice prima dell'invio, invece di «Questi numeri non si possono salvare» dopo. Sui secondi
   * interi, come il server. Senza i tetti - una pagina che non li porta - non dice niente, e decide il server.
   */
  function tooLong(run, limits) {
    var moving = limits && limits.movingS > 0 && Math.floor(run.movingMs / 1000) > limits.movingS;
    var elapsed = limits && limits.elapsedS > 0 &&
      Math.floor((run.stoppedAt - run.startedAt) / 1000) > limits.elapsedS;
    return !!(moving || elapsed);
  }

  /**
   * Quello che la copia ricorda dell'ultima volta che la pagina ha visto la registrazione dentro i tetti: l'istante, e il
   * tempo in movimento, i metri e le pause di quel momento. Null quando non c'e' niente da ricordare: la registrazione e'
   * finita, o e' gia' oltre i tetti (dodici ore in movimento, un giorno dall'inizio) - e allora il ricordo di prima resta
   * com'e'. E' questo che non si sposta riaprendo la pagina il giorno dopo: lastSeen si', a ogni scrittura.
   */
  function seenWhole(run, now, limits) {
    if (run.phase === 'done') {
      return null;
    }
    var moving = movingMs(run, now);
    if (tooLong({ startedAt: run.startedAt, stoppedAt: now, movingMs: moving }, limits)) {
      return null;
    }
    return { wholeAt: now, wholeMovingMs: moving, wholeMeters: run.meters || 0, wholePauses: run.pauses || 0 };
  }

  /**
   * Lo stesso ricordo per una copia scritta prima che esistesse: l'ultima volta che una pagina l'ha scritta (lastSeen),
   * con il tempo in movimento fino a li'. Null se la copia ce l'ha gia', o non e' mai stata scritta.
   */
  function wholeFromLastSeen(draft) {
    if (draft.wholeAt !== undefined || !(draft.lastSeen > 0)) {
      return null;
    }
    return { wholeAt: draft.lastSeen, wholeMovingMs: movingMs(draft, draft.lastSeen), wholeMeters: draft.meters || 0,
      wholePauses: draft.pauses || 0 };
  }

  /**
   * Una registrazione finita oltre i tetti del server, chiusa all'ultima volta che la pagina l'aveva vista dentro (Luca,
   * 15/11: «si salva fino all'ultima apertura della pagina? Sì»): null se sta nei tetti, e non c'e' niente da chiudere;
   * { run, at } con la registrazione da mostrare e da salvare - una copia, quella vera resta com'e', e la X del riepilogo
   * torna a lei - e l'istante a cui e' chiusa, per la frase; { run: null } quando resta solo «Elimina»: non c'e' un
   * momento a cui tornare, o anche cosi' e' oltre i tetti, o di quel momento resta meno del minuto che si salva.
   */
  function closedWhole(run, limits) {
    if (!tooLong(run, limits)) {
      return null;
    }
    if (!(run.wholeAt > run.startedAt)) {
      return { run: null };
    }
    var closed = {};
    Object.keys(run).forEach(function (key) { closed[key] = run[key]; });
    closed.stoppedAt = run.wholeAt;
    closed.movingMs = run.wholeMovingMs || 0;
    closed.meters = run.wholeMeters || 0;
    closed.pauses = run.wholePauses || 0;
    // Il passo si ferma allo stesso momento: un punto dopo la chiusura il server lo rifiuterebbe, con tutto il passo.
    if (isTrail(run.trail)) {
      closed.trail = run.trail.filter(function (point) {
        return run.startedAt + point[0] * 1000 <= closed.stoppedAt && point[1] <= closed.meters;
      });
    }
    if (tooLong(closed, limits) || closed.movingMs < SHORTEST_MOVING_MS) {
      return { run: null };
    }
    return { run: closed, at: run.wholeAt };
  }

  /**
   * Quello che la pagina dice al server di una registrazione aperta, o null quando non ce n'e' una (15/11): la chiave, lo
   * sport, l'inizio e la seduta in programma, perche' passata la mezzanotte il coach possa scrivere in chat che e' rimasta
   * aperta (open_live_recordings, V234). E' tutto: niente posizione - la regola di sempre -, e nemmeno i metri, il tempo
   * o il nome scritto, che restano sul telefono fino a «Salva allenamento». Con l'«adesso» del telefono (sentAt), come il
   * salvataggio: il server ci corregge l'orologio, e non lo tiene.
   */
  function openNote(run, now) {
    if (run.phase === 'ready' || typeof run.key !== 'string' || !run.key || !(run.startedAt > 0)) {
      return null;
    }
    var note = { key: run.key, sport: run.sport, startedAt: String(Math.round(run.startedAt)),
      sentAt: String(Math.round(now)) };
    if (isSessionId(run.session)) {
      note.seduta = run.session;
    }
    return note;
  }

  /** Quante volte, e ogni quanto, la pagina chiede al server se lo sport scritto si misura in distanza (measureAgain). */
  var MEASURE_TRIES = 5;
  var MEASURE_EVERY_MS = 3000;

  /**
   * Se la pagina chiede ancora al server come si misura lo sport scritto: una pagina aperta con il nome non ancora letto
   * nasce a tempo, mentre la lettura parte in sottofondo e arriva in pochi secondi. Solo prima di START, e al piu'
   * MEASURE_TRIES volte: un nome che non si legge (il modello che non risponde, uno sport che non e' uno sport) non tiene
   * la pagina a chiedere per sempre.
   */
  function measureAgain(asked, phase) {
    return phase === 'ready' && asked < MEASURE_TRIES;
  }

  /**
   * Fermi, secondo il telefono: la velocita' che misura da se' (coords.speed, dall'effetto Doppler: giusta anche quando la
   * posizione balla) sotto la soglia dello sport (rules.still, in m/s). Null quando il telefono non la da' - certi browser,
   * o da fermo su iPhone -: allora decide il filtro di sempre. Luca, 12/10: «il gps segna incrementi di 10 metri a volte
   * anche restando fermi».
   */
  function standingStill(fix, rules) {
    return !!fix && typeof fix.speed === 'number' && fix.speed >= 0 && fix.speed < rules.still;
  }

  /**
   * Uno sport dell'elenco qui sopra, e nient'altro. Non RULES[sport]: un nome che ogni oggetto eredita («constructor»,
   * «__proto__») passava, e una copia scritta cosi' sul telefono mandava la pagina della corsa a ricaricarsi senza fine
   * (revisione di sicurezza del lotto 1b).
   */
  function isSport(sport) {
    return typeof sport === 'string' && Object.prototype.hasOwnProperty.call(RULES, sport);
  }

  /** Sotto questo passo un movimento e' il tremolio del GPS da fermi, e non si conta. */
  var JITTER_M = 10;

  /**
   * Oltre questo silenzio fra due punti il telefono non stava misurando: lo schermo si e' spento, o la pagina era dietro a
   * un'altra. Il tratto si conta in linea retta, se la velocita' che ne esce e' possibile, e la pagina lo dice.
   */
  var GAP_MS = 60000;

  /** Tre salti di fila non sono un salto: e' il punto di prima a essere sbagliato, e si riparte da qui. */
  var JUMPS_BEFORE_REANCHOR = 3;

  /** Quanto vive la copia sul telefono: quanto il server accetta l'inizio di una corsa (LiveWorkoutService.OLDEST_START). */
  var DRAFT_LIFE_MS = 48 * 3600 * 1000;

  // Una registrazione «in corso» resta in corso finche' l'atleta non preme PAUSA o STOP (15/11, Luca: «Il tempo non si deve
  // fermare dopo un minuto, utente deve poter lasciare allenamento in corso anche cambiando app o schermata»): la regola
  // del minuto e' rimasta alle sole ripetute dal vivo, e sta la' (intervals.js, STALE_MS). I tetti sono quelli che c'erano
  // gia': la copia vive DRAFT_LIFE_MS, e oltre i tetti del server la registrazione non si salva (tooLong).

  /**
   * Un'altra scheda che ha scritto la copia da meno di questo e' viva: questa resta ferma. Ogni scheda con una corsa la
   * riscrive ogni cinque secondi, anche in pausa e sul riepilogo (DRAFT_EVERY_MS).
   */
  var OTHER_TAB_FRESH_MS = 10000;

  /** Ogni quanto la scheda con la corsa riscrive la copia: e' anche il segno che e' viva. */
  var DRAFT_EVERY_MS = 5000;

  /**
   * Dopo un gesto i comandi tacciono per questo: START, PAUSA e STOP stanno nello stesso posto, e il secondo tocco di un
   * doppio tocco cadeva sul comando appena comparso - una pausa subito dopo START, uno STOP dopo PAUSA (scan del lotto 1).
   */
  var GESTURE_QUIET_MS = 400;

  /** Il minimo per salvare: sotto, solo «Elimina» (LiveWorkoutService.SHORTEST_MOVING_S). */
  var SHORTEST_MOVING_MS = 60000;

  /** La finestra del passo istantaneo: la media degli ultimi secondi, non l'ultimo punto. */
  var PACE_WINDOW_MS = 15000;

  /**
   * E almeno questi metri, fino a PACE_LONGEST_MS: a piedi in 15 secondi si fanno 15-18 metri, sotto i 20 di paceLabel, e
   * camminando il passo restava «-:--» (Luca, 12/10, con la camminata a 1,53 km).
   */
  var PACE_MIN_M = 40;
  var PACE_LONGEST_MS = 60000;

  /** Senza un metro in piu' da tanto, si e' fermi: il passo non c'e'. */
  var STILL_MS = 45000;

  /**
   * Le sole chiavi della copia sul telefono: numeri e stato, mai una posizione (regola 1). E, dal 15/11, il nome che
   * l'atleta ha scritto per «Altro sport» (ownName, «Motocross») e la seduta in programma da cui e' partito (session, il
   * suo id): senza, la home diceva «in pausa» e non di cosa, e chi tornava dalla home riapriva la pagina senza seduta -
   * l'allenamento si salvava «Altro sport» e la seduta «Motocross» restava da fare (Luca: «non appare in home come
   * appare con le schede palestra»). Servono a ridisegnare e a riaprire, non a salvare: non stanno in SAVE_KEYS.
   */
  var DRAFT_KEYS = ['v', 'owner', 'tab', 'key', 'sport', 'phase', 'startedAt', 'stoppedAt', 'movingMs', 'segmentStart',
    'pausedAt', 'pauses', 'meters', 'lastSeen', 'targetM', 'targetS', 'phoneSeq', 'phoneGps', 'ownName', 'session',
    // Se «Altro sport» si misura in distanza (byTime): vero, o non c'e'.
    'byDistance',
    // L'ultima volta che la pagina ha visto la registrazione dentro i tetti del server (seenWhole): quando, e il tempo in
    // movimento, i metri e le pause di allora. Numeri, come il resto.
    'wholeAt', 'wholeMovingMs', 'wholeMeters', 'wholePauses',
    // Il passo (13/12): coppie [secondi da START, metri fatti], un punto ogni trailStep secondi. Numeri, mai una
    // posizione: le coordinate restano in track e se ne vanno con il GPS.
    'trail', 'trailStep'];

  /** Al piu' tanti punti del passo (LiveWorkoutService.MOST_TRAIL_POINTS): oltre, uno ogni due e il passo raddoppia. */
  var TRAIL_MOST = 1440;
  /** Un punto del passo ogni tanti secondi, all'inizio. */
  var TRAIL_STEP_S = 5;

  /**
   * Il nome scritto di «Altro sport» non e' piu' lungo di quello che il server tiene (TextLimits.OTHER_SPORT_NAME, la
   * colonna planned_sessions.sport_name). Li tiene uguali una prova (TheRunStartsFromTheHomeTest).
   */
  var OWN_NAME_MAX = 40;

  /** Un id di seduta, come lo scrive il server: nient'altro entra nell'indirizzo che riapre la pagina. */
  var SESSION_ID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;

  /**
   * Le sole chiavi del salvataggio, quelle che il server legge (LiveWorkoutController.RunBody). owner e' l'impronta
   * dell'atleta che ha fatto la corsa: il server non la salva nell'account di un altro entrato da un'altra scheda. Il
   * nome scritto e la seduta della copia non ci sono: li decide il server, dalla seduta dell'indirizzo, fra quelle
   * dell'atleta.
   */
  var SAVE_KEYS = ['key', 'sport', 'startedAt', 'stoppedAt', 'movingSeconds', 'distanceMeters', 'pauses', 'sentAt',
    'owner', 'distanceTyped', 'trailSeconds', 'trailMeters'];

  /**
   * I km scritti a mano (lotto 1b, 10/10): le soglie del server (LiveWorkoutService.FASTEST_RUN_MPS, FASTEST_RIDE_MPS,
   * LONGEST_DISTANCE_M), qui per dire «non e' possibile» sotto il campo prima dell'invio. Le tiene uguali una prova
   * (TheTypedKilometresHaveTheServersLimitsTest); a decidere resta il server.
   */
  var TYPED = { fastestRun: 6.7, fastestRide: 22.0, longest: 300000, slowJitterKmh: 3 };

  /** La forma dei km scritti: al piu' tre cifre e due decimali, sei caratteri come TextLimits.TYPED_KM (la stessa prova). */
  var TYPED_SHAPE = /^\d{1,3}([.,]\d{1,2})?$/;

  /** Il gettone si rinnova al piu' per un giorno dall'inizio: una pagina dimenticata non tiene viva la sessione. */
  var KEEP_ALIVE_MS = 24 * 3600 * 1000;

  function radians(degrees) {
    return degrees * Math.PI / 180;
  }

  /** I metri fra due punti {lat, lon}, sul cerchio massimo (haversine). */
  function metersBetween(a, b) {
    var dLat = radians(b.lat - a.lat);
    var dLon = radians(b.lon - a.lon);
    var h = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
      Math.cos(radians(a.lat)) * Math.cos(radians(b.lat)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
    return 2 * EARTH_M * Math.asin(Math.min(1, Math.sqrt(h)));
  }

  /**
   * Un punto del GPS nel tratto. Prende l'ancora (l'ultimo punto contato, o null) e il punto nuovo {lat, lon, accuracy, t},
   * e dice cosa farne: la nuova ancora, i metri da aggiungere, e i millisecondi non misurati se c'e' stato un buco.
   *
   * <ul>
   *   <li>precisione peggiore della regola: scartato, l'ancora resta;</li>
   *   <li>nessuna ancora: diventa l'ancora, zero metri;</li>
   *   <li>dopo un buco oltre GAP_MS: la linea retta se possibile, altrimenti si riparte da qui;</li>
   *   <li>un salto oltre fastest: scartato, e dopo tre di fila si riparte da qui (era l'ancora a essere sbagliata);</li>
   *   <li>sotto il tremolio (il piu' grande fra JITTER_M e la precisione): l'ancora resta, cosi' i passi piccoli si
   *       sommano finche' non superano la soglia invece di perdersi uno a uno;</li>
   *   <li>fermi per il telefono (standingStill): l'ancora resta e niente si conta, anche se il punto e' saltato oltre il
   *       tremolio. Ripartendo, il tratto dall'ancora si conta tutto: un passo lento non si perde.</li>
   * </ul>
   */
  function step(track, fix, rules) {
    var anchor = track.anchor;
    if (!fix || !(fix.accuracy >= 0) || fix.accuracy > rules.worstAccuracy) {
      return { anchor: anchor, jumps: track.jumps, add: 0, gapMs: 0, used: false };
    }
    if (!anchor) {
      return { anchor: fix, jumps: 0, add: 0, gapMs: 0, used: true };
    }
    var elapsed = fix.t - anchor.t;
    if (!(elapsed > 0)) {
      return { anchor: anchor, jumps: track.jumps, add: 0, gapMs: 0, used: false };
    }
    var meters = metersBetween(anchor, fix);
    var speed = meters / (elapsed / 1000);
    if (elapsed > GAP_MS) {
      return { anchor: fix, jumps: 0, add: speed <= rules.fastest ? meters : 0, gapMs: elapsed, used: true };
    }
    if (speed > rules.fastest) {
      var jumps = track.jumps + 1;
      return jumps >= JUMPS_BEFORE_REANCHOR
        ? { anchor: fix, jumps: 0, add: 0, gapMs: 0, used: true }
        : { anchor: anchor, jumps: jumps, add: 0, gapMs: 0, used: false };
    }
    if (meters < Math.max(JITTER_M, fix.accuracy) || standingStill(fix, rules)) {
      return { anchor: anchor, jumps: 0, add: 0, gapMs: 0, used: true };
    }
    return { anchor: fix, jumps: 0, add: meters, gapMs: 0, used: true };
  }

  /** Il tempo in movimento di una corsa, in millisecondi, all'istante now: quello chiuso piu' il tratto in corso. */
  function movingMs(run, now) {
    var open = run.phase === 'running' && run.segmentStart ? Math.max(0, now - run.segmentStart) : 0;
    return run.movingMs + open;
  }

  /** «32:14», o «1:02:05» oltre l'ora. */
  function clockLabel(ms) {
    var total = Math.max(0, Math.floor(ms / 1000));
    var h = Math.floor(total / 3600);
    var m = Math.floor((total % 3600) / 60);
    var s = total % 60;
    var two = function (n) { return (n < 10 ? '0' : '') + n; };
    return h > 0 ? h + ':' + two(m) + ':' + two(s) : two(m) + ':' + two(s);
  }

  /**
   * Il tempo come lo scrive la carta della palestra in corso sulla home, con le ore davanti: «0:54:46». La stessa forma
   * del contatore di app.js (durata), che fa scorrere la cifra finche' la registrazione e' in corso: scritta in un altro
   * modo, a ogni secondo fermo e a ogni ripartenza la cifra cambierebbe forma. Sono due funzioni perche' sono due file,
   * e app.js conta ogni contatore della pagina: le tiene uguali una prova, che le confronta (run.test.mjs).
   */
  function counterLabel(ms) {
    var total = Math.max(0, Math.floor(ms / 1000));
    var two = function (n) { return (n < 10 ? '0' : '') + n; };
    return Math.floor(total / 3600) + ':' + two(Math.floor((total % 3600) / 60)) + ':' + two(total % 60);
  }

  /** «5:01» al chilometro, o null quando non c'e' un passo (troppo pochi metri, o oltre un'ora al chilometro). */
  function paceLabel(meters, ms) {
    if (!(meters >= 20) || !(ms > 0)) {
      return null;
    }
    var perKm = Math.round(ms / 1000 / (meters / 1000));
    if (perKm > 3600) {
      return null;
    }
    return Math.floor(perKm / 60) + ':' + (perKm % 60 < 10 ? '0' : '') + (perKm % 60);
  }

  /**
   * I punti del passo istantaneo, dal piu' vecchio che serve: si toglie il primo finche' quelli che restano coprono ancora
   * PACE_WINDOW_MS e PACE_MIN_M, o quando e' piu' vecchio di PACE_LONGEST_MS. Correndo la finestra resta di 15 secondi
   * e segue i cambi di ritmo; camminando si allunga quanto serve ai 40 metri. Ne restano sempre almeno due.
   */
  function trimPace(points, now) {
    while (points.length > 2) {
      var last = points[points.length - 1];
      var tooOld = now - points[0].t > PACE_LONGEST_MS;
      var enoughWithout = now - points[1].t > PACE_WINDOW_MS && last.meters - points[1].meters >= PACE_MIN_M;
      if (!tooOld && !enoughWithout) {
        break;
      }
      points.shift();
    }
    return points;
  }

  /**
   * I metri da mostrare, di 10 in 10 (Luca, 12/10: «Incremento distanza ogni 10m»). Il GPS conta un tratto solo oltre la
   * sua precisione (step), e con 30 m di precisione la cifra saltava di 30 in 30: fra un punto e l'altro avanza col passo
   * del momento (speedMps, da sinceMs dall'ultimo punto contato), mai oltre cap - il tratto non ancora contato -, mai
   * indietro rispetto a before e mai piu' di cap oltre quelli contati. Da fermi (speedMps 0) non si muove. Solo la cifra:
   * si salvano i metri contati.
   */
  function shownMeters(counted, speedMps, sinceMs, cap, before) {
    var ahead = speedMps > 0 && sinceMs > 0 ? Math.min(cap, speedMps * sinceMs / 1000) : 0;
    var meters = Math.floor((counted + ahead) / 10) * 10;
    return Math.max(Math.min(before || 0, Math.floor((counted + cap) / 10) * 10), meters);
  }

  /**
   * I metri e i millisecondi della finestra del passo (trimPace) all'istante now, o null: meno di cinque secondi di punti, o
   * fermi da piu' di STILL_MS. La finestra parte dall'ultimo punto prima di lei, cosi' un GPS che manda un punto ogni mezzo
   * minuto ha lo stesso un passo. La leggono il passo, la velocita' e la cifra della distanza, della corsa e delle ripetute.
   */
  function paceWindow(points, now) {
    trimPace(points, now);
    var first = points[0];
    var last = points[points.length - 1];
    if (!first || !last || now - last.t > STILL_MS || last.t - first.t < 5000) {
      return null;
    }
    return { meters: last.meters - first.meters, ms: last.t - first.t };
  }

  /** Per quanto l'ultimo punto del telefono dice se si e' fermi (stoppedNow); la velocita' vale SPEED_STALE_MS. */
  var STILL_FIX_MS = 5000;

  /**
   * Se si e' fermi adesso, secondo l'ultimo punto del telefono (standingStill, da meno di STILL_FIX_MS). Ferma la cifra
   * della distanza, che fra due punti avanzava col passo di prima - la finestra del passo resta viva fino a STILL_MS dopo
   * l'ultimo tratto, e da fermi la cifra saliva ancora di 10 in 10 (Luca, 12/10) -, e toglie il passo.
   */
  function stoppedNow(fix, rules, now) {
    return !!fix && now - fix.t < STILL_FIX_MS && standingStill(fix, rules);
  }

  /**
   * Un punto del GPS come la pagina lo usa: le coordinate, la precisione, la velocita' del telefono, e l'istante in cui il
   * telefono l'ha misurato (position.timestamp), non quello in cui e' arrivato alla pagina (13/10). Con l'arrivo, punti
   * consegnati insieme dopo un attimo di schermo spento avevano lo stesso istante - salti impossibili, scartati - e il
   * passo fra due punti misurava il ritardo della consegna. Senza timestamp, o con uno nel futuro, l'arrivo.
   */
  function fixOf(position, now) {
    var coords = position.coords;
    var t = position.timestamp;
    return { lat: coords.latitude, lon: coords.longitude, accuracy: coords.accuracy,
      t: t > 0 && t <= now + 1000 ? Math.min(t, now) : now, speed: coords.speed };
  }

  /** Su quanti millisecondi si smussa la velocita' del telefono: un passo che segue il ritmo, senza ballare. */
  var SPEED_SMOOTH_MS = 6000;

  /**
   * Per quanto la velocita' del telefono vale ancora dopo l'ultima arrivata (04/12): su iPhone un punto puo' arrivare senza
   * velocita' per qualche secondo, e dopo cinque secondi il passo passava alla finestra dei punti, che va a scatti (40 o 60
   * metri contati in quindici secondi sono 6:15 o 4:10). Oltre, decide la finestra; da fermi lo dice stoppedNow.
   */
  var SPEED_STALE_MS = 10000;

  /**
   * La velocita' del telefono smussata (13/10, Luca: «il passo istantaneo sballa totalmente rispetto al mio Garmin»): il
   * passo veniva dalla media fra i punti contati, pochi e a istanti irregolari - una corsa a 5:33 leggeva 4:46 e 6:40.
   * La velocita' che il telefono misura da se' (coords.speed, dall'effetto Doppler, quella degli orologi) balla meno, e
   * una media esponenziale su SPEED_SMOOTH_MS la tiene ferma. Un punto senza velocita', o troppo vago per contare, lascia
   * com'era; dopo un silenzio oltre STILL_FIX_MS si riparte dal punto nuovo.
   * Il 04/12 e' stata provata al suo posto la media degli ultimi dieci secondi senza gli estremi: piu' pronta ai cambi di
   * ritmo e ai valori sballati, ma piu' nervosa sul rumore di ogni giorno, col telefono fermo e in mano - e Luca, lo stesso
   * giorno, sulle ripetute con questa: «era abbastanza preciso». E' rimasta questa (DECISIONI 2026-12-04 (8)).
   *
   * @return {mps, t}, o prev
   */
  function doppler(prev, fix, rules) {
    if (!fix || typeof fix.speed !== 'number' || !(fix.speed >= 0) || !(fix.accuracy <= rules.worstAccuracy)) {
      return prev;
    }
    if (!prev || !(fix.t > prev.t) || fix.t - prev.t > STILL_FIX_MS) {
      return { mps: fix.speed, t: fix.t };
    }
    var keep = Math.exp(-(fix.t - prev.t) / SPEED_SMOOTH_MS);
    return { mps: prev.mps * keep + fix.speed * (1 - keep), t: fix.t };
  }

  /** La velocita' smussata se e' di adesso (meno di SPEED_STALE_MS), o null: allora decide la finestra del passo. */
  function speedNow(smooth, now) {
    return smooth && now - smooth.t < SPEED_STALE_MS ? smooth.mps : null;
  }

  /** «5:33» al chilometro da una velocita' in metri al secondo, o null (ferma, o oltre un'ora al chilometro). */
  function paceOfSpeed(mps) {
    return mps > 0 ? paceLabel(1000, 1000000 / mps) : null;
  }

  /** Ogni quanto si riscrive il passo (Luca, 12/10: «aggiornamento passo ogni 2 secondi»): ogni 250 ms ballava. */
  var PACE_EVERY_MS = 2000;

  /** La velocita' in km/h, un numero, o null. */
  function kmPerHour(meters, ms) {
    if (!(meters >= 20) || !(ms > 0)) {
      return null;
    }
    return meters / (ms / 1000) * 3.6;
  }

  /**
   * Quanto dell'anello e' pieno, da 0 a 1: verso il bersaglio della seduta (i metri, o i secondi), e senza un bersaglio
   * a ogni chilometro. Senza GPS e senza un bersaglio di tempo, vuoto.
   */
  function ringShare(run, now) {
    if (run.targetM > 0) {
      return Math.min(1, run.meters / run.targetM);
    }
    if (run.targetS > 0) {
      return Math.min(1, movingMs(run, now) / 1000 / run.targetS);
    }
    return run.meters > 0 ? (run.meters % 1000) / 1000 : 0;
  }

  /**
   * Il bersaglio della seduta in parole, «8 km» o «45 min», o null: dalla corsa e non dalla pagina, perche' una corsa
   * ripresa da «Riprendi» arriva su una pagina senza la seduta e porta il bersaglio nella copia (scan del lotto 1).
   */
  function targetText(run, language) {
    if (run.targetM > 0) {
      return new Intl.NumberFormat(language, { maximumFractionDigits: 2 }).format(run.targetM / 1000) + ' km';
    }
    return run.targetS > 0 ? Math.round(run.targetS / 60) + ' min' : null;
  }

  /** Quanto del bersaglio e' fatto, nella sua unita': «6,42» (km) o «32» (minuti), o null senza bersaglio. */
  function doneText(run, now, language) {
    if (run.targetM > 0) {
      return new Intl.NumberFormat(language, { minimumFractionDigits: 2, maximumFractionDigits: 2 })
        .format(Math.floor(run.meters / 10) / 100);
    }
    return run.targetS > 0 ? String(Math.floor(movingMs(run, now) / 60000)) : null;
  }

  /** Se il bersaglio della seduta e' raggiunto. */
  function targetReached(run, now) {
    return (run.targetM > 0 && run.meters >= run.targetM) ||
      (run.targetS > 0 && movingMs(run, now) / 1000 >= run.targetS);
  }

  /**
   * La copia da scrivere sul telefono: solo le chiavi di DRAFT_KEYS, qualunque cosa ci sia nella corsa. Una posizione
   * aggiunta un giorno alla corsa per sbaglio non arriva nella memoria del browser (regola 1, provata da node).
   */
  function draftOf(run) {
    var draft = {};
    DRAFT_KEYS.forEach(function (key) {
      if (run[key] !== undefined) {
        draft[key] = run[key];
      }
    });
    return draft;
  }

  /** Il nome scritto di una copia: del testo, non vuoto, lungo al piu' quanto il database ne tiene. */
  function isOwnName(name) {
    return typeof name === 'string' && name.trim().length > 0 && name.length <= OWN_NAME_MAX;
  }

  /** La seduta di una copia: un id come li scrive il server. */
  function isSessionId(id) {
    return typeof id === 'string' && SESSION_ID.test(id);
  }

  /**
   * La copia letta dal telefono, o null quando non va ripresa: di un altro atleta, scaduta, o malformata. «Da cancellare»
   * dice se va anche tolta: quella di un altro atleta si cancella, non si ignora (revisione di sicurezza del lotto 1).
   * Il nome scritto e la seduta possono mancare (una corsa libera non li ha); se ci sono e non hanno la loro forma la
   * copia e' rotta come le altre: e' memoria del browser, la scrive chiunque, e la seduta finisce in un indirizzo.
   */
  function readDraft(text, owner, now) {
    var draft;
    try {
      draft = JSON.parse(text);
    } catch (unreadable) {
      return { draft: null, forget: true };
    }
    if (!draft || draft.v !== 1 || typeof draft.key !== 'string' || !isSport(draft.sport) ||
        ['running', 'paused', 'done'].indexOf(draft.phase) < 0 || !(draft.startedAt > 0)) {
      return { draft: null, forget: true };
    }
    if ((draft.ownName !== undefined && !isOwnName(draft.ownName)) ||
        (draft.session !== undefined && !isSessionId(draft.session)) ||
        (draft.byDistance !== undefined && draft.byDistance !== true) ||
        ['wholeAt', 'wholeMovingMs', 'wholeMeters', 'wholePauses'].some(function (key) {
          return draft[key] !== undefined && !(typeof draft[key] === 'number' && draft[key] >= 0);
        })) {
      return { draft: null, forget: true };
    }
    if (draft.owner !== owner || now - draft.startedAt > DRAFT_LIFE_MS) {
      return { draft: null, forget: true };
    }
    // Un passo rotto si toglie, la corsa no: senza, si salva con i soli totali.
    if (draft.trail !== undefined && !isTrail(draft.trail)) {
      delete draft.trail;
    }
    if (draft.trailStep !== undefined && !(Number.isInteger(draft.trailStep) && draft.trailStep >= TRAIL_STEP_S)) {
      delete draft.trailStep;
    }
    return { draft: draftOf(draft), forget: false };
  }

  /** Un passo come lo scrive addToTrail: al piu' TRAIL_MOST coppie di interi non negativi. */
  function isTrail(trail) {
    return Array.isArray(trail) && trail.length <= TRAIL_MOST && trail.every(function (point) {
      return Array.isArray(point) && point.length === 2 && Number.isInteger(point[0]) && point[0] >= 0 &&
        Number.isInteger(point[1]) && point[1] >= 0;
    });
  }

  /**
   * Un punto del passo (13/12, il grafico del passo vero accanto al battito dell'orologio): i secondi da START e i metri
   * fatti, al piu' uno ogni trailStep secondi. Oltre TRAIL_MOST punti se ne tiene uno ogni due, l'ultimo compreso, e il
   * passo raddoppia: una corsa di cinque ore sta nello stesso corpo di una di due.
   */
  function addToTrail(run, at) {
    var second = Math.floor((at - run.startedAt) / 1000);
    if (!(second >= 0)) {
      return;
    }
    var trail = run.trail || (run.trail = []);
    var step = run.trailStep || TRAIL_STEP_S;
    var last = trail.length ? trail[trail.length - 1] : null;
    if (last && second - last[0] < step) {
      return;
    }
    var meters = Math.max(Math.floor(run.meters), last ? last[1] : 0);
    trail.push([second, meters]);
    if (trail.length > TRAIL_MOST) {
      run.trail = trail.filter(function (point, index) { return index % 2 === 0; });
      run.trailStep = step * 2;
    }
  }

  /**
   * La corsa non salvata, per la riga che la riapre (in cima a «Scegli la scheda» e sulla home, lotto 1b): la copia
   * letta, lo stato della corsa - in corso, in pausa, da salvare: quello della copia, e basta (dal 15/11 una corsa in
   * corso lasciata senza la sua pagina resta in corso, e il suo tempo continua) - e il tempo di adesso. Senza impronta non legge e non cancella niente: una pagina resa senza
   * l'attributo avrebbe cancellato la corsa. «forget» dice se la copia andrebbe tolta; lo fa solo la scelta.
   */
  function unsavedRun(stored, owner, now) {
    if (!owner || !stored) {
      return { draft: null, forget: false };
    }
    var read = readDraft(stored, owner, now);
    if (!read.draft) {
      return { draft: null, forget: read.forget };
    }
    var draft = read.draft;
    return { draft: draft, forget: false, state: draft.phase, movingMs: movingMs(draft, now) };
  }

  /**
   * Se la home mostra la corsa non salvata: non una corsa finita sotto il minuto, che riaprendola dice «niente da
   * salvare» - sulla home era «Corsa da salvare · 00:12» (scan del lotto 1b). La scelta la mostra lo stesso: li' «Riprendi»
   * porta a «Elimina».
   */
  function worthGoingBackTo(found) {
    return !(found.state === 'done' && found.movingMs < SHORTEST_MOVING_MS);
  }

  /** «ieri», o il giorno e il mese, per una corsa partita prima di oggi; niente per una di oggi. */
  function dayOf(startedAt, now, texts) {
    var started = new Date(startedAt);
    var today = new Date(now);
    if (started.toDateString() === today.toDateString()) {
      return null;
    }
    var yesterday = new Date(now - 24 * 3600 * 1000);
    if (started.toDateString() === yesterday.toDateString()) {
      return texts['home.yesterday'] || null;
    }
    return (started.getDate() < 10 ? '0' : '') + started.getDate() + '/' +
      (started.getMonth() < 9 ? '0' : '') + (started.getMonth() + 1);
  }

  /** Un numero con le sue cifre decimali, nella lingua della pagina: «5,20» km, «12,3» km/h. */
  function decimals(value, digits, language) {
    return new Intl.NumberFormat(language, { minimumFractionDigits: digits, maximumFractionDigits: digits })
      .format(value);
  }

  /**
   * Quello che la carta della home scrive di una registrazione non salvata (unsavedRun), pezzo per pezzo come la carta
   * della palestra in corso (15/11): lo stato con il nome scritto dall'atleta, o lo sport («Motocross in corso»); accanto,
   * dove la palestra ha il nome della scheda, i km e «ieri»; il tempo nella forma del contatore («0:54:46»). started e'
   * l'istante da cui il contatore di app.js conta, solo finche' la registrazione e' in corso - in pausa e da salvare il
   * tempo e' fermo. Una registrazione in corso non si ferma da sola (15/11), quindi la carta non ha niente da
   * ricontrollare: resta com'e' finche' la pagina non cambia. Il nome entra nella frase come testo: «$&» in un nome non
   * e' un comando.
   */
  function homeCard(found, texts, now, language) {
    var draft = found.draft;
    var name = draft.ownName || texts['sport.' + draft.sport] || '';
    var day = dayOf(draft.startedAt, now, texts);
    var extra = [];
    if (draft.meters > 0) {
      extra.push(decimals(draft.meters / 1000, 2, language) + ' km');
    }
    if (day) {
      extra.push(day);
    }
    var running = found.state === 'running';
    return {
      state: (texts['home.' + found.state] || '').replace('{0}', function () { return name; }),
      extra: extra.join(' · '),
      clock: counterLabel(found.movingMs),
      started: running ? now - found.movingMs : null
    };
  }

  /**
   * L'indirizzo che riapre la registrazione di una copia: lo sport dall'elenco chiuso, la seduta in programma se la copia
   * ce l'ha (un id, e solo quello: readDraft), e il ritorno alla home per chi parte da li'.
   */
  function draftAddress(base, draft, home) {
    return base + '?sport=' + encodeURIComponent(isSport(draft.sport) ? draft.sport : 'RUNNING') +
      (isSessionId(draft.session) ? '&seduta=' + draft.session : '') + (home ? '&da=home' : '');
  }

  /**
   * La fine di una corsa fermata con STOP, che si preme dalla pausa: l'istante della pausa, non quello del tocco. Una corsa
   * ripresa il giorno dopo da «Riprendi» finiva il giorno dopo - con una durata di ore, un orologio che non si univa piu',
   * e oltre le 24 ore un salvataggio rifiutato (scan del lotto 1).
   */
  function endOf(run, now) {
    return run.phase === 'paused' && run.pausedAt > 0 ? run.pausedAt : now;
  }

  /**
   * Se un'altra scheda ha la corsa: ha scritto la copia da meno di OTHER_TAB_FRESH_MS, in qualunque fase. La scheda che
   * se ne va scrive tab null (pagehide), cosi' la stessa pagina ricaricata non si crede un'altra (scan del lotto 1).
   */
  function anotherTabHasIt(draft, tab, now) {
    return !!draft && !!draft.tab && draft.tab !== tab && now - draft.lastSeen < OTHER_TAB_FRESH_MS;
  }

  /**
   * Se la copia e' passata a un'altra scheda dopo l'ultima scrittura di questa: un browser che ferma i timer di una scheda
   * dietro le altre la fa sembrare chiusa, e una seconda scheda riprende la corsa. Quella di prima, tornando, la lascia.
   */
  function takenOver(draft, run) {
    return !!draft && !!draft.tab && draft.tab !== run.tab && draft.lastSeen > run.lastSeen;
  }

  /**
   * Se il riepilogo chiede i km a mano: il GPS non ha misurato una corsa - zero metri, o solo il tremolio di un telefono
   * al chiuso, sotto i 3 km/h di media (lotto 1b, Luca: «anche col tremolio»). Non nel trail ne' nel trekking: li' sotto
   * i 3 km/h c'e' una salita ripida, e i metri sono del GPS (scan del lotto 1b; il trekking dall'11/10); chiedono i km solo
   * senza distanza. La camminata si': al chiuso e' il tapis roulant.
   */
  function asksForTypedKm(run) {
    if (TIME_ONLY[run.sport]) {
      return false;
    }
    var speed = kmPerHour(run.meters, run.movingMs);
    var climbs = run.sport === 'TRAIL' || run.sport === 'HIKING';
    return speed === null || (!climbs && speed < TYPED.slowJitterKmh);
  }

  /**
   * I metri da salvare e da mostrare nel riepilogo: quelli scritti, o - dove il riepilogo li chiede - nessuno. Non il
   * tremolio che ha fatto comparire il campo: con il campo vuoto si salvava come una distanza del GPS, sotto la frase
   * «vuoto, si salva senza distanza» (scan del lotto 1b).
   */
  function distanceOf(run, typed) {
    if (typed > 0) {
      return typed;
    }
    var meters = Math.round(run.meters);
    return asksForTypedKm(run) || !(meters > 0) ? null : meters;
  }

  /**
   * I km scritti nel campo, in metri: «8», «8,5», «8.5»; null per un campo vuoto o zero (si salva senza distanza), NaN
   * per qualcosa che non e' un numero o non e' possibile in quel tempo per lo sport - le soglie del server, sui secondi
   * interi che legge lui (movingSeconds e' troncato).
   */
  function typedMeters(text, run) {
    var value = String(text || '').trim();
    if (!value) {
      return null;
    }
    if (!TYPED_SHAPE.test(value)) {
      return NaN;
    }
    var meters = Math.round(Number(value.replace(',', '.')) * 1000);
    if (meters === 0) {
      return null;
    }
    var fastest = run.sport === 'CYCLING' ? TYPED.fastestRide : TYPED.fastestRun;
    if (meters > TYPED.longest || meters / Math.floor(run.movingMs / 1000) > fastest) {
      return NaN;
    }
    return meters;
  }

  /** Cosa non va nel campo dei km, per la frase sotto: 'format' (non e' un numero), 'impossible', o null. */
  function typedProblem(text, run) {
    var value = String(text || '').trim();
    if (value && !TYPED_SHAPE.test(value)) {
      return 'format';
    }
    return Number.isNaN(typedMeters(value, run)) ? 'impossible' : null;
  }

  /**
   * Il corpo di «Salva allenamento», con le sole chiavi che il server legge (SAVE_KEYS): interi, la distanza in metri o
   * null (distanceOf: senza GPS, zero metri, o il tremolio dove il riepilogo chiede i km). Con i km scritti a mano
   * (typed, in metri) quelli al posto del GPS, e distanceTyped vero.
   */
  function saveBody(run, now, withoutDistance, typed) {
    var meters = distanceOf(run, typed);
    var body = {
      key: run.key,
      sport: run.sport,
      startedAt: Math.round(run.startedAt),
      stoppedAt: Math.round(run.stoppedAt),
      // Per difetto: il server tronca la durata, e un tempo in movimento arrotondato per eccesso la superava - uno STOP
      // mezzo secondo dopo la pausa era un 400 (scan del lotto 1).
      movingSeconds: Math.floor(run.movingMs / 1000),
      distanceMeters: withoutDistance ? null : meters,
      pauses: run.pauses,
      sentAt: Math.round(now),
      owner: run.owner,
      distanceTyped: !withoutDistance && typed > 0,
      // Il passo, solo con i metri del GPS: senza distanza, o con i km scritti, non c'e' un passo da mostrare.
      trailSeconds: null,
      trailMeters: null
    };
    if (!withoutDistance && !(typed > 0) && meters !== null && isTrail(run.trail) && run.trail.length >= 2) {
      body.trailSeconds = run.trail.map(function (point) { return point[0]; });
      body.trailMeters = run.trail.map(function (point) { return Math.min(point[1], meters); });
    }
    var only = {};
    SAVE_KEYS.forEach(function (key) { only[key] = body[key]; });
    return only;
  }

  /**
   * La pagina della corsa per lo sport della copia, quando quella aperta e' di un altro sport. Tiene il ritorno alla home
   * (lotto 1b: «Inizia» sulla bici di oggi, con una corsa non salvata, riapriva la corsa senza «da=home», e la X portava a
   * /allenamento); non la seduta dell'indirizzo, perche' la corsa ripresa e' quella della copia: la seduta e' la sua
   * (session, dal 15/11), o nessuna.
   */
  function reopenedFor(pathname, search, sport, session) {
    var home = /(?:^\?|&)da=home(?:&|$)/.test(search || '');
    return draftAddress(pathname, { sport: sport, session: session }, home);
  }

  /**
   * Se la pagina aperta non e' quella della copia: un altro sport, o la seduta della copia che l'indirizzo non chiede
   * («Riprendi» di una pagina in cache, un segnalibro, «Inizia» su un'altra seduta). Si guarda l'indirizzo e non la
   * pagina: se la seduta e' chiesta e il server non l'ha data - chiusa nel frattempo, o di due giorni fa: il server tiene
   * quella di oggi e quella di ieri ancora aperta - chiederla ancora non finirebbe mai, e la registrazione si salva senza.
   */
  function wrongPageFor(draft, pageSport, search) {
    if (draft.sport !== pageSport) {
      return true;
    }
    return isSessionId(draft.session) &&
      !new RegExp('(?:^\\?|&)seduta=' + draft.session + '(?:&|$)').test(search || '');
  }

  /** Se la risposta del server e' una seduta salvata: un indirizzo nostro, e solo quello. */
  function savedRedirect(json) {
    return json && typeof json.redirect === 'string' && /^\/sessions\/[0-9a-f-]{36}$/.test(json.redirect)
      ? json.redirect : null;
  }

  // ---------------------------------------------------------------------------------------------------------------
  // Gli attrezzi del browser, comuni alla corsa e alle ripetute (intervals.js, lotto 2): li usa solo una pagina, mai node.
  // ---------------------------------------------------------------------------------------------------------------

  /** La chiave dell'allenamento, generata alla partenza: un doppio «Salva» ritrova la stessa seduta. */
  function newKey() {
    if (root.crypto && typeof root.crypto.randomUUID === 'function') {
      return root.crypto.randomUUID();
    }
    var bytes = new Uint8Array(16);
    root.crypto.getRandomValues(bytes);
    bytes[6] = (bytes[6] & 0x0f) | 0x40;
    bytes[8] = (bytes[8] & 0x3f) | 0x80;
    var hex = Array.prototype.map.call(bytes, function (b) { return (b < 16 ? '0' : '') + b.toString(16); }).join('');
    return hex.slice(0, 8) + '-' + hex.slice(8, 12) + '-' + hex.slice(12, 16) + '-' + hex.slice(16, 20) + '-' +
      hex.slice(20);
  }

  function csrf() {
    var doc = root.document;
    var token = doc.querySelector('meta[name="_csrf"]');
    var header = doc.querySelector('meta[name="_csrf_header"]');
    return token && header && token.content && header.content ? { header: header.content, token: token.content } : null;
  }

  /** Quanto si aspetta il server prima di dire «nessuna connessione»: con poco campo «Salvataggio…» restava per minuti. */
  var SAVE_TIMEOUT_MS = 20000;
  function timeLimit() {
    return root.AbortSignal && typeof root.AbortSignal.timeout === 'function'
      ? root.AbortSignal.timeout(SAVE_TIMEOUT_MS) : undefined;
  }

  /**
   * Un gettone nuovo, per una sessione scaduta (trenta minuti senza richieste, o un rilascio). Con «Mantieni l'accesso»
   * la richiesta rientra da sola; senza, risponde con un rimando, e lo script lo legge come «rientra». Il gettone
   * va nel meta della pagina, dove lo legge chi lo usa dopo.
   */
  function refreshToken(tokenUrl) {
    var doc = root.document;
    return root.fetch(tokenUrl, {
      method: 'GET', credentials: 'same-origin', cache: 'no-store', redirect: 'manual', signal: timeLimit(),
      headers: { Accept: 'application/json' }
    }).then(function (response) {
      if (response.type === 'opaqueredirect' || !response.ok) {
        return false;
      }
      return response.json().then(function (json) {
        if (!json || typeof json.token !== 'string' || typeof json.header !== 'string') {
          return false;
        }
        doc.querySelector('meta[name="_csrf"]').setAttribute('content', json.token);
        doc.querySelector('meta[name="_csrf_header"]').setAttribute('content', json.header);
        return true;
      });
    }).catch(function () { return false; });
  }

  /**
   * Lo schermo acceso mentre si corre: una pagina non riceve posizioni a schermo spento. La strada e' quella di tutta
   * l'applicazione, in app.js (myonoSchermoAcceso: il pezzo nativo nell'app, il Wake Lock nel browser), che dal 23/10
   * serve anche al microfono. Restituisce la funzione che lo accende e lo spegne; onFail si chiama quando non si puo' (la
   * riga «lo schermo puo' spegnersi»).
   */
  function screenKeeper(onFail) {
    return function keepScreenOn(on) {
      if (typeof root.myonoSchermoAcceso === 'function') {
        root.myonoSchermoAcceso(on, onFail);
      } else if (on) {
        onFail();
      }
    };
  }

  /** Un punto del telefono come lo da' il GPS della pagina: lo legge onFix, con il suo istante. */
  function positionOf(fix) {
    return { coords: { latitude: fix.lat, longitude: fix.lon, accuracy: fix.acc,
      speed: typeof fix.spd === 'number' && fix.spd >= 0 ? fix.spd : null }, timestamp: fix.t };
  }

  /** Ogni quanto la pagina chiede al telefono i punti nuovi, quando e' davanti. */
  var PHONE_PULL_MS = 1000;

  /**
   * Il GPS della corsa, anche a schermo spento e con un'altra app davanti (lotto 5, 15/10). Luca: «il gps e il timer delle
   * corse deve funzionare in background anche quando telefono bloccato o altre app avviate come la musica».
   *
   * Una pagina non riceve posizioni quando non e' davanti: il telefono la ferma, e a volte la chiude. Nell'app, mentre
   * l'attivita' corre, la posizione la segue il pezzo nativo (startRunTracking: un servizio in primo piano su Android, la
   * posizione in sottofondo su iPhone) e tiene i punti in ordine, numerati; la pagina se li fa dare (runFixes) ogni
   * secondo quando e' davanti, e tutti quelli persi quando torna o riapre, e li conta con le stesse regole di onFix - la
   * distanza vera, non la linea retta del buco. Fuori dall'app, o con un'app di prima senza il pezzo, e' il GPS della
   * pagina, come prima. I punti non lasciano il telefono: al server vanno solo i totali.
   *
   * Prima di partire («pronto») e' sempre il GPS della pagina: e' lui che fa chiedere il permesso.
   *
   * @param onFix(position, quiet) un punto; quiet quando ne seguono altri della stessa consegna (si disegna alla fine)
   * @param onError(error) l'errore del GPS della pagina
   * @param onSeq(seq) l'ultimo punto contato, da tenere nella copia per riprendere da li'
   */
  function gpsSource(onFix, onError, onSeq) {
    // Il GPS spento in «I tuoi consensi» (23/10): la pagina lo dice con data-gps-off, e qui non si chiede niente - ne' alla
    // pagina ne' al telefono. Si corre a tempo, come senza permesso.
    var off = !!(root.document && root.document.querySelector && root.document.querySelector('[data-gps-off]'));
    var watchId = null;
    var plugin = null;
    var phoneOn = false;
    var key = null;
    var seq = 0;
    var pulling = false;
    var timer = null;

    function phone() {
      var capacitor = root.Capacitor;
      var found = capacitor && capacitor.Plugins && capacitor.Plugins.MyonoHealth;
      return found && typeof found.startRunTracking === 'function' && typeof found.runFixes === 'function'
        ? found : null;
    }
    function watch() {
      if (off) {
        return false;
      }
      if (watchId !== null) {
        return true;
      }
      if (!root.navigator.geolocation) {
        return false;
      }
      watchId = root.navigator.geolocation.watchPosition(onFix, onError,
        { enableHighAccuracy: true, maximumAge: 0, timeout: 30000 });
      return true;
    }
    function unwatch() {
      if (watchId !== null && root.navigator.geolocation) {
        root.navigator.geolocation.clearWatch(watchId);
      }
      watchId = null;
    }
    function pull() {
      if (!phoneOn || pulling) {
        return;
      }
      pulling = true;
      var asked = key;
      plugin.runFixes({ key: asked, after: seq }).then(function (answer) {
        pulling = false;
        if (!phoneOn || asked !== key) {
          return;
        }
        var fixes = answer && Array.isArray(answer.fixes) ? answer.fixes : [];
        fixes.forEach(function (fix, i) {
          // In ordine, una volta sola: un punto gia' contato non torna.
          if (!(fix.seq > seq)) {
            return;
          }
          seq = fix.seq;
          onFix(positionOf(fix), i < fixes.length - 1);
        });
        if (fixes.length && onSeq) {
          onSeq(seq);
        }
        if (answer && answer.more) {
          pull();
        }
      }, function () {
        pulling = false;
      });
    }
    return {
      /** Spento dall'atleta: chi lo usa dice «GPS spento», non «questo browser non la condivide». */
      off: off,
      /** Il GPS per vedere se c'e' segnale, prima di partire: quello della pagina. */
      ready: function () {
        return watch();
      },
      /**
       * Il GPS di un'attivita' che corre: il telefono se sa farlo, la pagina altrimenti. after e' l'ultimo punto gia'
       * contato (la copia); una registrazione nuova nel telefono (fresh: l'app era stata chiusa) riparte da zero.
       *
       * @return 'phone', 'page', o 'none'
       */
      run: function (runKey, after) {
        if (off) {
          return 'none';
        }
        plugin = phone();
        key = runKey;
        seq = after > 0 ? after : 0;
        if (!plugin) {
          return watch() ? 'page' : 'none';
        }
        unwatch();
        phoneOn = true;
        plugin.startRunTracking({ key: runKey }).then(function (answer) {
          if (answer && answer.fresh) {
            seq = 0;
          }
          pull();
        }, function () {
          // Il telefono non puo' (il permesso, un'app di prima): la pagina, come prima.
          phoneOn = false;
          watch();
        });
        if (timer === null) {
          timer = root.setInterval(pull, PHONE_PULL_MS);
        }
        return 'phone';
      },
      /** Ferma il GPS. forget: la corsa e' finita (salvata o buttata), il telefono butta i suoi punti. */
      stop: function (forget) {
        unwatch();
        if (plugin && key && typeof plugin.stopRunTracking === 'function') {
          plugin.stopRunTracking({ key: key, forget: !!forget }).catch(function () {});
        }
        phoneOn = false;
        if (timer !== null) {
          root.clearInterval(timer);
          timer = null;
        }
      },
      /** La pagina se ne va (pagehide): il suo GPS si ferma, quello del telefono no. */
      leave: function () {
        unwatch();
      },
      /** I punti arrivati mentre la pagina era dietro, adesso. */
      pull: pull,
      /**
       * Se il telefono sta ancora seguendo questa attivita': la ripresa di una pagina chiusa. Senza il pezzo, o con
       * un'altra attivita', no.
       */
      following: function (runKey, then) {
        var found = phone();
        if (!found) {
          then(false);
          return;
        }
        found.runFixes({ key: runKey, after: 0, peek: true }).then(function (answer) {
          then(!!(answer && answer.active));
        }, function () {
          then(false);
        });
      }
    };
  }

  /**
   * Una vibrazione che dice cosa e' successo, con il telefono in tasca. La fa app.js (myonoVibra), che sa quale strada ha
   * il telefono; i bottoni che vibrano da se' portano data-haptic-own, e il tic di casa li salta.
   */
  function vibrate(times) {
    if (typeof root.myonoVibra === 'function') {
      root.myonoVibra(times);
    }
  }

  if (typeof module === 'object' && module.exports) {
    module.exports = { metersBetween: metersBetween, step: step, movingMs: movingMs, clockLabel: clockLabel,
      paceLabel: paceLabel, kmPerHour: kmPerHour, ringShare: ringShare, targetText: targetText, doneText: doneText,
      trimPace: trimPace, paceWindow: paceWindow, standingStill: standingStill, stoppedNow: stoppedNow,
      fixOf: fixOf, doppler: doppler, speedNow: speedNow, paceOfSpeed: paceOfSpeed, gpsSource: gpsSource,
      positionOf: positionOf, shownMeters: shownMeters, asksForTypedKm: asksForTypedKm, typedMeters: typedMeters, typedProblem: typedProblem, distanceOf: distanceOf,
      worthGoingBackTo: worthGoingBackTo, TYPED: TYPED,
      targetReached: targetReached, draftOf: draftOf, readDraft: readDraft, unsavedRun: unsavedRun,
      endOf: endOf,
      anotherTabHasIt: anotherTabHasIt, takenOver: takenOver, saveBody: saveBody, addToTrail: addToTrail,
      TRAIL_MOST: TRAIL_MOST, savedRedirect: savedRedirect,
      reopenedFor: reopenedFor, wrongPageFor: wrongPageFor, homeCard: homeCard, draftAddress: draftAddress,
      counterLabel: counterLabel, decimals: decimals, byTime: byTime, measureAgain: measureAgain,
      drawnFor: drawnFor, tooLong: tooLong, seenWhole: seenWhole, wholeFromLastSeen: wholeFromLastSeen,
      closedWhole: closedWhole, openNote: openNote,
      MEASURE_TRIES: MEASURE_TRIES,
      RULES: RULES, DRAFT_KEYS: DRAFT_KEYS, SAVE_KEYS: SAVE_KEYS, GAP_MS: GAP_MS, DRAFT_LIFE_MS: DRAFT_LIFE_MS,
      OTHER_TAB_FRESH_MS: OTHER_TAB_FRESH_MS, JITTER_M: JITTER_M, STILL_MS: STILL_MS,
      isSport: isSport };
    return;
  }

  // Il nucleo, per le ripetute dal vivo (intervals.js, lotto 2): il filtro del GPS, il passo, la cifra di 10 in 10, e gli
  // attrezzi del browser. Una copia sola di ognuno, qui.
  root.myonoRunCore = { step: step, metersBetween: metersBetween, clockLabel: clockLabel, paceLabel: paceLabel,
    trimPace: trimPace, paceWindow: paceWindow, stoppedNow: stoppedNow, shownMeters: shownMeters,
    fixOf: fixOf, doppler: doppler, speedNow: speedNow, paceOfSpeed: paceOfSpeed,
    savedRedirect: savedRedirect,
    isSport: isSport, RULES: RULES, anotherTabHasIt: anotherTabHasIt, takenOver: takenOver,
    JITTER_M: JITTER_M, STILL_MS: STILL_MS, GAP_MS: GAP_MS, DRAFT_LIFE_MS: DRAFT_LIFE_MS,
    OTHER_TAB_FRESH_MS: OTHER_TAB_FRESH_MS, DRAFT_EVERY_MS: DRAFT_EVERY_MS, GESTURE_QUIET_MS: GESTURE_QUIET_MS,
    SHORTEST_MOVING_MS: SHORTEST_MOVING_MS, PACE_EVERY_MS: PACE_EVERY_MS, KEEP_ALIVE_MS: KEEP_ALIVE_MS,
    newKey: newKey, csrf: csrf, timeLimit: timeLimit, refreshToken: refreshToken, screenKeeper: screenKeeper,
    vibrate: vibrate, gpsSource: gpsSource };

  // ---------------------------------------------------------------------------------------------------------------
  // La pagina
  // ---------------------------------------------------------------------------------------------------------------

  var doc = root.document;
  var DRAFT_STORE = 'myono.corsa';

  /** La memoria del browser puo' mancare o rifiutare (privata, piena): una corsa senza copia funziona lo stesso. */
  function storedDraft() {
    try {
      return root.localStorage.getItem(DRAFT_STORE);
    } catch (unavailable) {
      return null;
    }
  }
  function storeDraft(run) {
    try {
      root.localStorage.setItem(DRAFT_STORE, JSON.stringify(draftOf(run)));
    } catch (unavailable) { /* la corsa continua, senza copia */ }
  }
  function forgetDraft() {
    try {
      root.localStorage.removeItem(DRAFT_STORE);
    } catch (unavailable) { /* niente da togliere */ }
  }

  function textsOf(page) {
    var texts = {};
    var list = page.querySelector('[data-run-texts]');
    if (list) {
      Array.prototype.forEach.call(list.querySelectorAll('[data-k]'), function (item) {
        texts[item.getAttribute('data-k')] = item.textContent.trim();
      });
    }
    return texts;
  }

  var language = doc.documentElement.getAttribute('lang') || 'it';

  // ---------- La corsa non salvata: in cima a «Scegli la scheda» e sulla home ----------

  /**
   * Le righe della corsa non salvata, dalla copia sul telefono (unsavedRun). Sulla scelta: «Allenamento non salvato», lo
   * sport o il nome scritto, i km e il tempo, e una copia di un altro atleta, scaduta o rotta si cancella (come sulla
   * corsa). Sulla home (lotto 1b, e 15/11): la carta della palestra in corso (homeCard) - lo stato con il nome, i km
   * accanto, il tempo che scorre finche' la registrazione e' in corso, contato da app.js come quello della palestra
   * (data-session-running e data-session-started sulla carta) - e non si cancella niente: la pagina piu' aperta non decide
   * la vita della copia. L'indirizzo e' fisso, con lo sport dall'elenco chiuso e la seduta della copia, un id
   * (draftAddress); dalla home la corsa torna alla home. Si riguarda a ogni scambio (la home arriva senza ricaricare) e
   * tornando dalla cache del browser, dove una corsa appena salvata lascerebbe la sua riga.
   */
  function showUnsavedRuns(scope) {
    Array.prototype.forEach.call(scope.querySelectorAll('[data-live-draft]'), function (row) {
      var holder = row.closest('[data-draft-owner]');
      var home = row.hasAttribute('data-live-draft-home');
      var now = Date.now();
      var found = unsavedRun(storedDraft(), holder ? holder.getAttribute('data-draft-owner') : null, now);
      row.hidden = !found.draft || (home && !worthGoingBackTo(found));
      if (row.hidden) {
        if (found.forget && !home) {
          forgetDraft();
        }
        return;
      }
      var draft = found.draft;
      var texts = textsOf(row.querySelector('[data-run-texts]') ? row : holder);
      if (home) {
        var card = homeCard(found, texts, now, language);
        row.querySelector('[data-live-draft-state]').textContent = card.state;
        var extra = row.querySelector('[data-live-draft-extra]');
        extra.textContent = card.extra;
        extra.hidden = !card.extra;
        row.querySelector('[data-session-clock]').textContent = card.clock;
        if (card.started === null) {
          row.removeAttribute('data-session-running');
          row.removeAttribute('data-session-started');
        } else {
          row.setAttribute('data-session-started', String(Math.round(card.started)));
          row.setAttribute('data-session-running', 'yes');
        }
      } else {
        var bits = [draft.ownName || texts['sport.' + draft.sport] || ''];
        if (draft.meters > 0) {
          bits.push(decimals(draft.meters / 1000, 2, language) + ' km');
        }
        bits.push(clockLabel(found.movingMs));
        row.querySelector('[data-live-draft-sub]').textContent = bits.join(' · ');
      }
      var base = row.getAttribute('data-base') || row.getAttribute('href');
      row.setAttribute('data-base', base);
      row.setAttribute('href', draftAddress(base, draft, home));
    });
  }

  // Una volta per documento: la home arriva anche senza ricaricare (app.js, SCRIPT_NOTI), e questo file con lei.
  if (!root.myonoUnsavedRuns) {
    root.myonoUnsavedRuns = true;
    doc.addEventListener('htmx:afterSwap', function () { showUnsavedRuns(doc); });
    root.addEventListener('pageshow', function (event) {
      if (event.persisted) {
        showUnsavedRuns(doc);
      }
    });
  }
  showUnsavedRuns(doc);

  // ---------- «Scegli la scheda» (23/10) ----------

  /**
   * Una disciplina alla volta: le pastiglie sono radio («disciplina»), e quella spuntata dice quale gruppo di carte si
   * vede. Le carte sono collegamenti (alla scheda, o alla corsa per l'attivita' libera, dal 26/10): non c'e' niente da
   * scegliere qui, e niente INIZIA da riscrivere. Senza script la pagina mostra tutte le discipline.
   */
  function openDiscipline(holder, sport) {
    Array.prototype.forEach.call(holder.querySelectorAll('[data-start-panel]'), function (panel) {
      panel.classList.toggle('is-open', panel.getAttribute('data-start-panel') === sport);
    });
  }

  var startHolder = doc.querySelector('[data-start] .start-form');
  if (startHolder) {
    startHolder.addEventListener('change', function (event) {
      if (event.target.name === 'disciplina') {
        openDiscipline(startHolder, event.target.value);
      }
    });
    // Tornando indietro dalla scheda il browser rimette i radio com'erano lasciati: la disciplina aperta segue il radio,
    // non il markup.
    var reopen = function () {
      var chip = startHolder.querySelector('input[name="disciplina"]:checked');
      if (chip) {
        openDiscipline(startHolder, chip.value);
      }
    };
    reopen();
    root.addEventListener('pageshow', reopen);
  }

  // ---------- La corsa ----------

  var page = doc.querySelector('[data-run]');
  if (!page) {
    return;
  }
  var t = textsOf(page);
  function el(selector) {
    return page.querySelector(selector);
  }
  var ui = {
    title: el('[data-run-title]'),
    stateLabel: el('[data-run-state-label]'),
    gps: el('[data-run-gps]'),
    gpsLabel: el('[data-run-gps-label]'),
    clock: el('[data-run-clock]'),
    arc: el('[data-run-arc]'),
    ring: el('[data-run-ring]'),
    of: el('[data-run-of]'),
    distance: el('[data-run-distance]'),
    pace: el('[data-run-pace]'),
    note: el('[data-run-note]'),
    summary: el('[data-run-summary]'),
    summaryTitle: el('[data-run-summary-title]'),
    summaryTime: el('[data-run-summary-time]'),
    summaryPace: el('[data-run-summary-pace]'),
    summaryPauses: el('[data-run-summary-pauses]'),
    summaryNote: el('[data-run-summary-note]'),
    typed: el('[data-run-typed]'),
    typedKm: el('[data-run-typed-km]'),
    typedError: el('[data-run-typed-error]'),
    error: el('[data-run-error]'),
    signIn: el('[data-run-signin]'),
    saveWithout: el('[data-run-save-without]'),
    save: el('[data-run-save]'),
    discard: el('[data-run-discard]')
  };
  var owner = page.getAttribute('data-draft-owner');

  // La pagina si disegna per la copia che sta per riprendere (drawnFor), prima che qualcuno ne legga gli attributi - la
  // sorgente del GPS guarda data-gps-off quando nasce, e le cifre guardano data-bike.
  (function drawnForTheCopy() {
    var stored = storedDraft();
    var how = stored ? drawnFor(readDraft(stored, owner, Date.now()).draft, page.getAttribute('data-sport'),
      page.hasAttribute('data-time-only')) : null;
    if (how === 'time') {
      // Partita a tempo, e a tempo resta: se la lettura del nome e' arrivata dopo START la pagina e' disegnata con il GPS,
      // e qui torna quella di uno sport a tempo (data-time-only: niente km, niente velocita', niente GPS).
      page.setAttribute('data-time-only', 'yes');
    } else if (how === 'distance') {
      // Partita in distanza: i km e la velocita' tornano, e il GPS pure - tranne quando e' spento dai consensi, che la
      // pagina dice a parte (data-location-off): solo allora «GPS spento nei consensi» e' vero.
      page.removeAttribute('data-time-only');
      page.setAttribute('data-bike', 'yes');
      if (!page.hasAttribute('data-location-off')) {
        page.removeAttribute('data-gps-off');
      }
      el('[data-run-pace-label]').textContent = t.speed || '';
      el('[data-run-pace-unit]').textContent = 'km/h';
      el('[data-run-pace-avg-label]').textContent = t.speedAvg || '';
    }
  })();
  var bike = page.getAttribute('data-bike') === 'yes';
  // I tetti del salvataggio, dal server (tooLong).
  var limits = { movingS: Number(page.getAttribute('data-longest-moving-s')) || 0,
    elapsedS: Number(page.getAttribute('data-longest-elapsed-s')) || 0 };
  var tab = Math.random().toString(36).slice(2);
  var ARC = 628.32;

  function numberOrZero(value) {
    var number = Number(value);
    return number > 0 ? number : 0;
  }

  var run = {
    v: 1, owner: owner, tab: tab, key: null, sport: page.getAttribute('data-sport'), phase: 'ready',
    startedAt: 0, stoppedAt: 0, movingMs: 0, segmentStart: null, pauses: 0, meters: 0, lastSeen: 0,
    targetM: numberOrZero(page.getAttribute('data-target-m')), targetS: numberOrZero(page.getAttribute('data-target-s')),
    // «Altro sport» che si misura in distanza (byTime): lo dice la pagina, e da START lo tiene la copia.
    byDistance: page.getAttribute('data-by-distance') === 'yes' ? true : undefined
  };
  // Le coordinate, solo qui: l'ultimo punto contato, e i metri degli ultimi secondi per il passo.
  var track = { anchor: null, jumps: 0 };
  var recent = [];
  var lastGoodFix = 0;
  // L'ultimo punto buono da pronta: a START diventa l'ancora, o il primo tratto della corsa si perdeva.
  var readyFix = null;
  var watchId = null;
  var watchingSince = 0;
  var gpsState = 'waiting';
  var gpsProblem = null;
  // La riga sotto i numeri, in quest'ordine: un'altra scheda ha la corsa; la ripresa, il bersaglio, il buco (per un po');
  // il GPS che manca, perche' dice cosa fare; lo schermo che puo' spegnersi, che resta. La nota dello schermo copriva il
  // GPS per sempre, dove il Wake Lock non c'e' (scan del lotto 1).
  var note = null;
  var noteUntil = 0;
  var screenWarning = false;
  var passive = false;
  var otherTab = false;
  var targetDone = false;
  // La cifra della distanza (shownMeters) e la precisione dell'ultimo punto, che dice quanto puo' avanzare fra due punti.
  var shown = 0;
  var lastAccuracy = JITTER_M;
  // L'ultimo punto buono, per la sua velocita' (stoppedNow): mai salvato, e se ne va con la pagina.
  var lastFix = null;
  // La velocita' del telefono smussata (doppler), per il passo: se ne va con la pausa, come i punti.
  var smooth = null;
  // Quando si e' scritto il passo: si riscrive ogni PACE_EVERY_MS.
  var paceAt = 0;
  var lastGesture = 0;
  // Il passo dell'ultimo istante prima di PAUSA: in pausa resta li', fermo, come nel mock 1c.
  var pausedPace = null;
  // I km scritti a mano nel riepilogo, in metri (lotto 1b): null finche' il campo e' vuoto, o non c'e'.
  var typed = null;
  // La registrazione che il riepilogo mostra e che «Salva» manda: lei stessa, o chiusa all'ultima volta vista dentro i
  // tetti (closedWhole, in openSummary).
  var closing = run;

  // Lo schermo acceso (screenKeeper): prima della ripresa della copia, che un giorno potrebbe chiamarlo (scan del lotto 2).
  var keepScreenOn = screenKeeper(function () { showScreenWarning(); });
  // Il GPS (lotto 5): l'ultimo punto contato va nella copia, cosi' una pagina riaperta riprende da li'.
  var gps = gpsSource(function (position, quiet) { onFix(position, quiet); }, function (error) { onGpsError(error); },
    function (seq) { run.phoneSeq = seq; });

  /** Una frase per la riga: per forMs millisecondi, o finche' la corsa riparte. */
  function say(text, forMs) {
    note = text || null;
    noteUntil = forMs ? Date.now() + forMs : Infinity;
  }

  // ---------- la copia sul telefono ----------

  (function resumeIfThereIsOne() {
    var stored = storedDraft();
    if (!stored) {
      return;
    }
    var now = Date.now();
    var read = readDraft(stored, owner, now);
    if (read.forget) {
      forgetDraft();
      return;
    }
    var draft = read.draft;
    if (anotherTabHasIt(draft, tab, now)) {
      // Un'altra scheda ha la corsa, anche in pausa: due GPS sulla stessa copia, e la seconda poteva eliminare la corsa
      // della prima, o riscriverla dopo il suo «Salva».
      passive = true;
      otherTab = true;
      return;
    }
    if (wrongPageFor(draft, page.getAttribute('data-sport'), root.location.search)) {
      // La pagina e' disegnata per uno sport (il passo o la velocita', il filtro del GPS) e per una seduta (il nome, e
      // dove si salva): si riapre quella della copia.
      root.location.replace(reopenedFor(root.location.pathname, root.location.search, draft.sport, draft.session));
      passive = true;
      return;
    }
    var pageTargetM = run.targetM;
    var pageTargetS = run.targetS;
    // La corsa e' quella della copia, com'era: in corso resta in corso, per quanto tempo la pagina sia stata chiusa o
    // dietro a un'altra app, e il tempo passato nel frattempo e' suo (Luca, 15/11). Fino ad allora, dopo un minuto senza
    // la pagina ripartiva in pausa dall'ultima volta vista, con una frase che lo diceva. Il GPS riparte in fondo
    // (startWatching): nell'app dal punto dove il telefono e' arrivato, nel browser da quello dove la pagina torna.
    run = draftOf(draft);
    run.tab = tab;
    // Una copia di prima del ricordo: l'ultima volta che una pagina l'ha scritta, presa adesso, prima che questa pagina
    // la riscriva (wholeFromLastSeen).
    var whole = wholeFromLastSeen(draft);
    if (whole) {
      Object.keys(whole).forEach(function (key) { run[key] = whole[key]; });
    }
    // Un bersaglio gia' passato prima della ricarica non torna a vibrare: con RIPRENDI partivano due vibrazioni e poi tre
    // (scan del lotto 1b), e la riga «8 km fatti» tornava.
    targetDone = targetReached(run, now);
    if ((run.targetM || 0) !== pageTargetM || (run.targetS || 0) !== pageTargetS) {
      // La pagina e' stata disegnata per un'altra seduta, o per nessuna (la riga «Riprendi» porta solo lo sport): il
      // titolo dice la corsa della copia.
      var target = targetText(run, language);
      ui.title.textContent = (t['sport.' + run.sport] || '') + (target ? ' · ' + target : '');
    }
  })();

  // ---------- lo sport scritto non ancora letto ----------

  /**
   * La pagina e' nata a tempo perche' il nome dello sport non era ancora stato letto (data-measure-url): prima di START
   * lo richiede al server, qualche volta (measureAgain), e se la lettura dice «in distanza» si riapre - da pronta non c'e'
   * niente da perdere - e arriva con il GPS. Una risposta che non e' la nostra (la sessione scaduta, un errore) ferma le
   * domande: resta a tempo, com'era.
   */
  var measureUrl = page.getAttribute('data-measure-url');
  var measureAsked = 0;
  function askTheMeasure() {
    if (passive || !measureAgain(measureAsked, run.phase)) {
      return;
    }
    measureAsked += 1;
    root.fetch(measureUrl, { credentials: 'same-origin', redirect: 'manual', headers: { Accept: 'application/json' } })
      .then(function (response) { return response.ok ? response.json() : null; })
      .then(function (answer) {
        if (!answer) {
          return;
        }
        if (answer.byDistance === true && run.phase === 'ready') {
          root.location.reload();
          return;
        }
        if (answer.read === true) {
          // Letto, e non in distanza: non c'e' altro da aspettare.
          return;
        }
        root.setTimeout(askTheMeasure, MEASURE_EVERY_MS);
      })
      .catch(function () { /* senza rete resta a tempo */ });
  }
  if (measureUrl) {
    root.setTimeout(askTheMeasure, MEASURE_EVERY_MS);
  }

  // ---------- il server sa che una registrazione e' aperta ----------

  /**
   * Manda al server un modulo piccolo, in sottofondo, e non aspetta la risposta: se non parte - senza rete, la sessione
   * scaduta - la registrazione va avanti lo stesso, e manca solo il promemoria in chat. keepalive, perche' «Elimina»
   * lascia la pagina subito dopo.
   */
  function tellTheServer(url, fields) {
    var token = csrf();
    if (!url || !token || typeof root.fetch !== 'function') {
      return;
    }
    var headers = { 'Content-Type': 'application/x-www-form-urlencoded' };
    headers[token.header] = token.token;
    var body = Object.keys(fields).map(function (name) {
      return encodeURIComponent(name) + '=' + encodeURIComponent(fields[name]);
    }).join('&');
    try {
      root.fetch(url, { method: 'POST', credentials: 'same-origin', redirect: 'manual', keepalive: true,
        headers: headers, body: body }).catch(function () { /* resta senza promemoria */ });
    } catch (unavailable) { /* lo stesso */ }
  }

  /** La registrazione aperta, detta al server (openNote): a START, e ogni volta che una pagina la riprende. */
  function tellItIsOpen() {
    var note = passive ? null : openNote(run, Date.now());
    if (note) {
      tellTheServer(page.getAttribute('data-open-url'), note);
    }
  }

  /** La copia letta adesso, o null. */
  function currentDraft() {
    return readDraft(storedDraft(), owner, Date.now()).draft;
  }

  /**
   * Scrive la copia, e il segno che questa scheda e' viva. Se un'altra scheda l'ha presa nel frattempo, questa si ferma
   * invece di riscriverla.
   */
  function saveDraft() {
    if (passive || run.phase === 'ready') {
      return;
    }
    if (takenOver(currentDraft(), run)) {
      yieldToTheOtherTab();
      return;
    }
    var now = Date.now();
    // L'ultima volta dentro i tetti (seenWhole): si aggiorna finche' la registrazione ci sta, e poi resta ferma.
    var whole = seenWhole(run, now, limits);
    if (whole) {
      Object.keys(whole).forEach(function (key) { run[key] = whole[key]; });
    }
    run.lastSeen = now;
    storeDraft(run);
  }

  function yieldToTheOtherTab() {
    passive = true;
    otherTab = true;
    stopWatching();
    keepScreenOn(false);
    if (ui.summary.open) {
      ui.summary.close();
    }
    render();
  }

  // ---------- lo schermo acceso ----------

  function showScreenWarning() {
    screenWarning = true;
    render();
  }

  // ---------- il GPS ----------

  function rules() {
    return isSport(run.sport) ? RULES[run.sport] : RULES.RUNNING;
  }

  function onFix(position, quiet) {
    var fix = fixOf(position, Date.now());
    if (fix.accuracy > 500) {
      // Una posizione approssimativa (il permesso «approssimativo» di Android e di iPhone): metri di centinaia di
      // metri non sono una distanza.
      gpsProblem = 'noGps.coarse';
      gpsState = 'none';
      render();
      return;
    }
    if (fix.accuracy <= rules().worstAccuracy) {
      lastGoodFix = fix.t;
      gpsProblem = null;
      lastAccuracy = fix.accuracy;
      lastFix = fix;
    }
    if (run.phase === 'running') {
      smooth = doppler(smooth, fix, rules());
      var next = step(track, fix, rules());
      track = { anchor: next.anchor, jumps: next.jumps };
      if (next.add > 0) {
        run.meters += next.add;
        recent.push({ t: fix.t, meters: run.meters });
        addToTrail(run, fix.t);
      }
      if (next.gapMs > 0) {
        // Lo schermo spento, la pagina dietro a un'altra, una galleria: il tratto in linea retta se era possibile, o niente.
        say((t[next.add > 0 ? 'gap.straight' : 'gap.dropped'] || '')
          .replace('{0}', String(Math.max(1, Math.round(next.gapMs / 60000)))), 30000);
      }
      if (fix.accuracy <= rules().worstAccuracy) {
        // Verde solo con un punto che conta: con tutti i punti scartati per la precisione «GPS» restava verde (scan).
        gpsState = 'on';
      }
    } else if (run.phase === 'ready') {
      gpsState = fix.accuracy <= rules().worstAccuracy ? 'ready' : 'waiting';
      readyFix = gpsState === 'ready' ? fix : readyFix;
    }
    // I punti ripresi dal telefono tutti insieme (lotto 5) si disegnano una volta, all'ultimo.
    if (!quiet) {
      render();
    }
  }

  function onGpsError(error) {
    if (error && error.code === 1) {
      gpsProblem = 'noGps.denied';
      gpsState = 'none';
      stopWatching();
    } else if (!lastGoodFix) {
      gpsProblem = 'noGps.missing';
      gpsState = 'none';
    }
    render();
  }

  /**
   * Il GPS: prima di partire quello della pagina, mentre la corsa corre quello del telefono quando l'app lo sa fare,
   * anche a schermo spento e con un'altra app davanti (gpsSource, lotto 5).
   */
  function startWatching() {
    if (watchId !== null || passive) {
      return;
    }
    // Uno sport a tempo non chiede il GPS, nemmeno su una pagina che lo avrebbe (byTime).
    var timed = byTime(run);
    var how = timed ? 'none' : run.phase === 'running' ? gps.run(run.key, run.phoneSeq || 0) : (gps.ready() ? 'page' : 'none');
    if (how === 'none') {
      gpsProblem = timed ? 'noGps.timeOnly' : gps.off ? 'noGps.off' : 'noGps.unsupported';
      gpsState = 'none';
      render();
      return;
    }
    run.phoneGps = how === 'phone';
    watchingSince = Date.now();
    watchId = how;
  }

  /** forget: la corsa e' finita, salvata o buttata, e il telefono butta i suoi punti. */
  function stopWatching(forget) {
    gps.stop(!!forget);
    watchId = null;
    // Le coordinate se ne vanno con il GPS: la ripresa riparte da un punto nuovo, e il tratto della pausa non si conta.
    track = { anchor: null, jumps: 0 };
    recent = [];
    smooth = null;
  }

  // ---------- i gesti ----------

  /**
   * Un gesto, se i comandi non tacciono: dopo ognuno GESTURE_QUIET_MS di silenzio, perche' il comando dopo compare sotto
   * lo stesso dito.
   */
  function gesture(action) {
    return function () {
      var now = Date.now();
      if (passive || now - lastGesture < GESTURE_QUIET_MS) {
        return;
      }
      lastGesture = now;
      action();
    };
  }

  // Le vibrazioni della corsa (vibrate, sopra): una a PAUSA, due a RIPRENDI, tre al bersaglio (lotto 1b, Luca 10/10).
  // Partono dal cambio di stato, non dal tocco: un tocco nella quiete non vibra. PAUSA e RIPRENDI portano data-haptic-own.

  function start() {
    if (currentDraft()) {
      // Una copia comparsa mentre questa pagina era pronta e' la corsa di un'altra scheda: si riapre quella, non la si
      // sovrascrive con una nuova.
      root.location.reload();
      return;
    }
    var now = Date.now();
    run.key = newKey();
    run.startedAt = now;
    run.segmentStart = now;
    run.phase = 'running';
    // Il nome scritto e la seduta in programma, dalla pagina: da qui in poi li porta la copia (DRAFT_KEYS). Solo se hanno
    // la loro forma, o la copia appena scritta sarebbe una copia rotta.
    var ownName = page.getAttribute('data-own-name');
    var session = page.getAttribute('data-session-id');
    if (isOwnName(ownName)) {
      run.ownName = ownName;
    }
    if (isSessionId(session)) {
      run.session = session;
    }
    if (readyFix && now - readyFix.t < 15000) {
      track = { anchor: readyFix, jumps: 0 };
      recent = [{ t: now, meters: 0 }];
    }
    readyFix = null;
    if (gpsState === 'ready') {
      gpsState = 'on';
    }
    keepScreenOn(true);
    // Il GPS di «pronto» lascia il posto a quello della corsa: il telefono, quando l'app lo sa fare.
    gps.leave();
    watchId = null;
    startWatching();
    saveDraft();
    tellItIsOpen();
    render();
  }

  function pause() {
    var now = Date.now();
    pausedPace = currentPace(now);
    run.movingMs = movingMs(run, now);
    run.segmentStart = null;
    run.phase = 'paused';
    run.pausedAt = now;
    run.pauses += 1;
    vibrate(1);
    keepScreenOn(false);
    stopWatching();
    saveDraft();
    render();
  }

  function resumeRun() {
    run.segmentStart = Date.now();
    run.phase = 'running';
    run.pausedAt = null;
    say(null);
    vibrate(2);
    keepScreenOn(true);
    startWatching();
    saveDraft();
    render();
  }

  function stop() {
    run.stoppedAt = endOf(run, Date.now());
    run.phase = 'done';
    saveDraft();
    render();
    openSummary();
  }

  /** La X del riepilogo, ed Escape: si torna alla pausa, e lo STOP non c'e' stato. */
  function backToPause() {
    if (run.phase !== 'done') {
      return;
    }
    run.phase = 'paused';
    run.stoppedAt = 0;
    saveDraft();
    render();
  }

  function discard() {
    // Eliminata: il server toglie il suo promemoria (il salvataggio lo fa da se').
    if (run.key) {
      tellTheServer(page.getAttribute('data-closed-url'), { key: run.key });
    }
    forgetDraft();
    stopWatching(true);
    keepScreenOn(false);
    run.phase = 'ready';
    root.location.replace(page.getAttribute('data-leave-url'));
  }

  // ---------- il riepilogo e il salvataggio ----------

  function openSummary() {
    // Un salvataggio lasciato a meta' dalla X non lascia «Salva» spento alla riapertura: la chiave rende innocuo un secondo
    // invio.
    busy(false);
    // Oltre i tetti del server: una registrazione dimenticata aperta. Si mostra e si salva chiusa all'ultima volta che la
    // pagina l'aveva vista dentro i tetti (closedWhole), e la frase lo dice con l'ora; se nemmeno cosi' ci sta, come sotto
    // il minuto: solo «Elimina», e la frase dice perche'.
    var whole = closedWhole(run, limits);
    var over = !!whole && !whole.run;
    closing = whole && whole.run ? whole.run : run;
    var tooShort = closing.movingMs < SHORTEST_MOVING_MS;
    // I km a mano solo se il GPS non ha misurato una corsa (lotto 1b); il campo tiene quello che c'era scritto.
    ui.typed.hidden = tooShort || over || !asksForTypedKm(closing);
    readTyped();
    ui.summaryPauses.textContent = String(closing.pauses);
    ui.summaryNote.textContent = over ? t.tooLong : tooShort ? t.tooShort
      : whole ? (t.closedWhole || '').replace('{0}', function () { return whenLabel(whole.at, Date.now()); }) : t.notSaved;
    ui.save.hidden = tooShort || over;
    showError(null);
    if (typeof ui.summary.showModal === 'function' && !ui.summary.open) {
      ui.summary.showModal();
    }
  }

  /** «18:05», o «14/11 18:05» per un altro giorno: quando una registrazione e' stata chiusa (closedWhole). */
  function whenLabel(at, now) {
    var when = new Date(at);
    var two = function (n) { return (n < 10 ? '0' : '') + n; };
    var time = two(when.getHours()) + ':' + two(when.getMinutes());
    return when.toDateString() === new Date(now).toDateString() ? time
      : two(when.getDate()) + '/' + two(when.getMonth() + 1) + ' ' + time;
  }

  /** Il titolo, il tempo e il passo del riepilogo, con i km scritti a mano al posto del GPS quando ci sono. */
  function paintSummary() {
    var meters = distanceOf(closing, typed);
    var time = clockLabel(closing.movingMs);
    // «Altro sport» col nome scritto dall'atleta, che la pagina porta (data-own-name): «Motocross», non «Altro sport».
    var own = TIME_ONLY[run.sport] && root.document.querySelector('[data-own-name]');
    var name = (own && own.getAttribute('data-own-name')) || t['sport.' + run.sport] || '';
    ui.summaryTitle.textContent = name + ' · ' + (meters > 0 ? decimals(meters / 1000, 2, language) + ' km' : time);
    ui.summaryTime.textContent = time;
    var speed = kmPerHour(meters, closing.movingMs);
    ui.summaryPace.textContent = bike ? (speed === null ? '--' : decimals(speed, 1, language) + ' km/h')
      : (paceLabel(meters, closing.movingMs) || '-:--');
  }

  /**
   * Il campo dei km a mano: vuoto (o zero) vuol dire senza distanza, un numero possibile prende il posto del GPS, e uno
   * che non lo e' lo dice sotto il campo e tiene spento «Salva» - le soglie del server, che decide comunque. Quello che
   * non e' un numero ha la sua frase: «otto» non e' «impossibile in questo tempo» (scan del lotto 1b).
   */
  function readTyped() {
    var problem = ui.typed.hidden ? null : typedProblem(ui.typedKm.value, closing);
    var wrong = problem !== null;
    var meters = ui.typed.hidden || wrong ? null : typedMeters(ui.typedKm.value, closing);
    typed = meters > 0 ? meters : null;
    ui.typedError.textContent = problem === 'format' ? (t['error.typedFormat'] || '') : (t['error.typedImpossible'] || '');
    ui.typedError.hidden = !wrong;
    ui.save.disabled = wrong || ui.save.classList.contains('is-saving');
    paintSummary();
    return !wrong;
  }

  function showError(key, offerWithout, offerSignIn) {
    ui.error.hidden = !key;
    ui.error.textContent = key ? (t[key] || '') : '';
    ui.saveWithout.hidden = !offerWithout;
    ui.signIn.hidden = !offerSignIn;
  }

  function busy(on) {
    ui.save.classList.toggle('is-saving', on);
    ui.save.disabled = on;
    ui.saveWithout.disabled = on;
  }

  /**
   * «Salva allenamento». Una richiesta sola; la copia sul telefono si cancella solo quando il server risponde con la
   * seduta salvata - un 200 con l'indirizzo giusto - e mai su un rimando, che fetch seguirebbe fino alla pagina
   * d'accesso con un 200 (revisione di sicurezza del lotto 1: redirect 'manual').
   */
  function save(withoutDistance, retried) {
    if (!withoutDistance && !readTyped()) {
      return;
    }
    var token = csrf();
    if (!token) {
      showError('error.session', false, true);
      return;
    }
    busy(true);
    var headers = { 'Content-Type': 'application/json', Accept: 'application/json' };
    headers[token.header] = token.token;
    root.fetch(page.getAttribute('data-save-url'), {
      method: 'POST', credentials: 'same-origin', cache: 'no-store', redirect: 'manual', headers: headers,
      signal: timeLimit(), body: JSON.stringify(saveBody(closing, Date.now(), withoutDistance, typed))
    }).then(function (response) {
      if (response.type === 'opaqueredirect' || response.status === 401 || response.status === 403) {
        if (retried) {
          busy(false);
          showError('error.session', false, true);
          return null;
        }
        return refreshToken(page.getAttribute('data-token-url')).then(function (fresh) {
          if (fresh) {
            return save(withoutDistance, true);
          }
          busy(false);
          showError('error.session', false, true);
          return null;
        });
      }
      if (response.status === 422) {
        busy(false);
        // Con i km scritti a mano la frase e' sui km, non sul GPS saltato (revisione funzionale del lotto 1b).
        showError(typed > 0 ? 'error.typedImpossible' : 'error.implausible', true, false);
        return null;
      }
      if (response.status === 409) {
        // La sessione e' di un altro atleta, entrato da un'altra scheda: la corsa non va nel suo storico.
        busy(false);
        showError('error.owner', false, true);
        return null;
      }
      if (response.status === 429) {
        busy(false);
        showError('error.limit');
        return null;
      }
      if (response.status === 400 || response.status === 413) {
        busy(false);
        showError('error.invalid');
        return null;
      }
      if (!response.ok) {
        busy(false);
        showError('error.server');
        return null;
      }
      return response.json().then(function (json) {
        var to = savedRedirect(json);
        if (!to) {
          busy(false);
          showError('error.server');
          return;
        }
        forgetDraft();
        stopWatching(true);
        keepScreenOn(false);
        run.phase = 'ready';
        // replace: il tasto indietro non torna a una corsa gia' salvata.
        root.location.replace(to);
      });
    }).catch(function () {
      busy(false);
      showError('error.network');
    });
  }

  // ---------- disegnare ----------

  function render() {
    var now = Date.now();
    page.setAttribute('data-run-state', run.phase);
    if (ui.stateLabel) {
      ui.stateLabel.textContent = t['state.' + run.phase] || '';
    }
    var moving = movingMs(run, now);
    var clock = clockLabel(moving);
    ui.clock.textContent = clock;
    ui.clock.classList.toggle('is-hours', clock.length > 5);
    // Di 10 in 10 metri mentre si corre; ferma, i metri contati (quelli che si salvano).
    var since = recent.length ? now - recent[recent.length - 1].t : 0;
    shown = run.phase === 'running'
      ? shownMeters(run.meters, currentSpeed(now), since, Math.max(JITTER_M, lastAccuracy), shown)
      : shownMeters(run.meters, 0, 0, 0, 0);
    ui.distance.textContent = decimals(shown / 1000, 2, language);
    if (run.phase !== 'running') {
      paceAt = 0;
      ui.pace.textContent = run.phase === 'paused' && pausedPace ? pausedPace : currentPace(now);
    } else if (now - paceAt >= PACE_EVERY_MS) {
      paceAt = now;
      ui.pace.textContent = currentPace(now);
    }
    ui.arc.setAttribute('stroke-dashoffset', String(ARC * (1 - ringShare(run, now))));
    // «Tempo · 6,42 di 8 km», come il mock 1b; da pronta solo «Tempo», come l'1a. Il bersaglio e' quello della corsa.
    var target = targetText(run, language);
    ui.of.hidden = run.phase === 'ready' || !target;
    ui.of.textContent = ui.of.hidden ? ''
      : ' · ' + (t.of || '').replace('{0}', doneText(run, now, language)).replace('{1}', target);
    if (!targetDone && run.phase === 'running' && targetReached(run, now)) {
      targetDone = true;
      ui.ring.classList.add('is-target-done');
      say((t['targetDone.line'] || '').replace('{0}', target || ''), 30000);
      vibrate(3);
    }
    // gpsShown e non shown (13/10): una «var shown» qui oscurava in tutta la funzione la cifra della distanza qui sopra,
    // che non ricordava piu' quella di prima e poteva tornare indietro di qualche decina di metri.
    var gpsShown = gpsState;
    if (run.phase === 'paused' || run.phase === 'done') {
      gpsShown = gpsState === 'none' ? 'none' : 'paused';
    } else if (run.phase === 'running' && gpsState !== 'none' && now - Math.max(lastGoodFix, watchingSince) > 30000) {
      // Mezzo minuto senza un punto buono, anche senza averne mai avuto uno: la distanza e' ferma, e la riga lo dice.
      gpsShown = 'lost';
    }
    ui.gps.setAttribute('data-gps', gpsShown);
    ui.gpsLabel.textContent = t['gps.' + gpsShown] || '';
    var gpsLine = gpsProblem ? t[gpsProblem] : (gpsShown === 'lost' ? t['noGps.lost'] : null);
    var line = (otherTab ? t.otherTab : null) || (now < noteUntil ? note : null) || gpsLine ||
      (screenWarning ? t['screen.off'] : null);
    ui.note.hidden = !line;
    ui.note.textContent = line || '';
    Array.prototype.forEach.call(page.querySelectorAll('[data-run-start], [data-run-pause], [data-run-resume], [data-run-stop]'),
      function (button) { button.disabled = passive; });
  }

  /**
   * Il passo (o la velocita', in bici) degli ultimi secondi: la media sui punti di trimPace (PACE_WINDOW_MS e almeno
   * PACE_MIN_M), non l'ultimo punto (paceWindow). Fermi da piu' di STILL_MS il passo non c'e'.
   */
  function currentPace(now) {
    var none = bike ? '--' : '-:--';
    if (run.phase !== 'running' || stoppedNow(lastFix, rules(), now)) {
      return none;
    }
    // La velocita' del telefono, quando c'e' (13/10): e' quella dell'orologio. Senza, la finestra dei punti.
    var mps = speedNow(smooth, now);
    if (mps !== null) {
      return mps < rules().still ? none : bike ? decimals(mps * 3.6, 1, language) : (paceOfSpeed(mps) || none);
    }
    var span = paceWindow(recent, now);
    if (!span) {
      return none;
    }
    if (bike) {
      var speed = kmPerHour(span.meters, span.ms);
      return speed === null ? none : decimals(speed, 1, language);
    }
    return paceLabel(span.meters, span.ms) || none;
  }

  /** La velocita' degli ultimi secondi in metri al secondo, sulla finestra del passo; 0 da fermi o senza punti. */
  function currentSpeed(now) {
    if (stoppedNow(lastFix, rules(), now)) {
      return 0;
    }
    var mps = speedNow(smooth, now);
    if (mps !== null) {
      return mps < rules().still ? 0 : mps;
    }
    var span = paceWindow(recent, now);
    return span ? span.meters / (span.ms / 1000) : 0;
  }

  // ---------- gli ascolti ----------

  el('[data-run-start]').addEventListener('click', gesture(start));
  el('[data-run-pause]').addEventListener('click', gesture(pause));
  el('[data-run-resume]').addEventListener('click', gesture(resumeRun));
  el('[data-run-stop]').addEventListener('click', gesture(stop));
  el('[data-run-back]').addEventListener('click', function () { ui.summary.close(); });
  ui.summary.addEventListener('close', backToPause);
  ui.save.addEventListener('click', function () { save(false, false); });
  ui.typedKm.addEventListener('input', readTyped);

  // La X degli avvisi della corsa pronta (11/10): li chiude per questa corsa, senza ricordarsene - alla corsa dopo tornano.
  // Nasce nascosta: senza script non chiuderebbe niente.
  Array.prototype.forEach.call(page.querySelectorAll('[data-run-tips-close]'), function (close) {
    close.hidden = false;
    close.addEventListener('click', function () {
      close.closest('[data-run-tips]').hidden = true;
    });
  });
  ui.saveWithout.addEventListener('click', function () { save(true, false); });
  // Dopo il «si'» della conferma della casa (data-confirm): il modulo non va da nessuna parte, butta la copia.
  ui.discard.addEventListener('submit', function (event) {
    event.preventDefault();
    discard();
  });

  root.setInterval(function () {
    if (run.phase === 'running') {
      render();
    }
  }, 250);
  // La copia, e il segno che questa scheda e' viva: anche in pausa e sul riepilogo, o una seconda scheda la prendeva.
  root.setInterval(function () {
    if (run.phase !== 'ready') {
      saveDraft();
    }
  }, DRAFT_EVERY_MS);
  // Una scheda ferma riparte da sola quando l'altra se ne va: prima restava ferma fino a una seconda ricarica.
  root.setInterval(function () {
    if (otherTab && !anotherTabHasIt(currentDraft(), tab, Date.now())) {
      root.location.reload();
    }
  }, 2000);
  // La sessione non scade a meta' corsa: un gettone ogni dieci minuti mentre la corsa c'e', al piu' per un giorno.
  root.setInterval(function () {
    if (run.phase !== 'ready' && Date.now() - run.startedAt < KEEP_ALIVE_MS) {
      refreshToken(page.getAttribute('data-token-url'));
    }
  }, 10 * 60 * 1000);

  doc.addEventListener('visibilitychange', function () {
    if (doc.visibilityState === 'visible' && run.phase === 'running') {
      keepScreenOn(true);
      // I punti del telefono arrivati mentre la pagina era dietro: tutti, subito (lotto 5).
      gps.pull();
      render();
    }
    if (doc.visibilityState === 'hidden') {
      saveDraft();
    }
  });
  // Uscendo dalla pagina, le coordinate se ne vanno con il GPS; tornando dalla cache del browser, si riparte dalla copia.
  // La copia resta senza scheda: la stessa pagina ricaricata (Indietro e «Riprendi», il trascinamento in giu') si credeva
  // un'altra scheda viva, e restava ferma su «aperta in un'altra scheda» (scan del lotto 1).
  root.addEventListener('pagehide', function () {
    if (!passive && run.phase !== 'ready') {
      if (takenOver(currentDraft(), run)) {
        passive = true;
      } else {
        run.tab = null;
        run.lastSeen = Date.now();
        storeDraft(run);
      }
    }
    // Il GPS del telefono continua (lotto 5): la pagina che riapre riprende i suoi punti. Quello della pagina si ferma.
    gps.leave();
    watchId = null;
    track = { anchor: null, jumps: 0 };
    recent = [];
    smooth = null;
    keepScreenOn(false);
  });
  root.addEventListener('pageshow', function (event) {
    if (event.persisted) {
      root.location.reload();
    }
  });

  if (run.phase === 'running') {
    keepScreenOn(true);
  }
  if (!passive && run.phase !== 'paused' && run.phase !== 'done') {
    startWatching();
  }
  render();
  // Una registrazione ripresa: il server lo risente, cosi' lo sa anche di una partita senza rete o prima di oggi.
  tellItIsOpen();
  if (run.phase === 'done') {
    openSummary();
  }
})(typeof window !== 'undefined' ? window : globalThis);
