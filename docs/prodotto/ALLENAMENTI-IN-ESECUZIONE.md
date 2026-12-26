# Allenamenti in esecuzione

*Le sedute registrate dal vivo nell'app: corsa, trail e bici con il GPS del telefono (lotto 1), poi ripetute, Hyrox,
CrossFit e OCR. Fonte: il «Documento Funzionale Allenamenti» di Luca e i suoi mockup (10/10), approvati con gli adattamenti
della casa; le decisioni sono in `docs/DECISIONI.md` 2026-10-10 (11). I lotti dopo il primo stanno in
`docs/lavoro/DA-FARE.md` §40.*

## Le regole

1. **La posizione non lascia il telefono.** Distanza e passo si calcolano sul telefono; al server arrivano solo numeri
   (inizio, fine, tempo in movimento, metri, pause; con le ripetute anche il tempo, i metri e il recupero di ogni serie). Le coordinate stanno in una variabile dello script finché servono a
   misurare il tratto dopo, e non si scrivono da nessuna parte: né nel database, né nei log, né nella memoria del browser.
   Luca, 10/10: «resta sul telefono». Le prove in `mobile/tests/run.test.mjs` la fanno rispettare sulle due uscite che lo
   script ha, la copia e il salvataggio.
2. **Niente si salva da solo.** Allo STOP si vede il riepilogo, e l'allenamento entra nello storico solo con «Salva
   allenamento». «Elimina» lo butta, con una conferma, e non si annulla.
3. **Lo schermo resta acceso** mentre si corre: una pagina non riceve posizioni a schermo spento, ed è così per regola dei
   browser. **Nell'app, dal lotto 5 (15/10), il GPS segue la corsa anche a schermo bloccato e con un'altra app davanti**
   (la musica): lo tiene un pezzo nativo, e la pagina riprende i suoi punti quando torna (sotto, «Il GPS a schermo
   spento»). Lo schermo acceso resta, e lo si può bloccare.
4. **I numeri del telefono non sono fidati:** il server controlla che siano possibili (tempi, data, distanza, velocità per
   sport), e calcola lui passo, calorie e carico.
5. **Un doppio tocco su «Salva» fa un allenamento solo:** il telefono dà a ogni allenamento una chiave, e il server la
   riconosce.

## Lotto 1: corsa, trail e bici

### Per chi si allena

- **«Scegli la scheda»** (`/allenamento`, dal 23/10; DECISIONI 2026-10-23 (15)), dalla riga «Inizia un allenamento», la
  prima del foglio «Aggiungi attività» della home, dal bottone grande «Inizia un allenamento» della home e dal menu. È la
  soluzione A del mock di Luca (`docs/lavoro/mock-mobile/inizia/`), al posto di «Che allenamento fai?» e delle pagine a cui
  portava («Che disciplina fai?», `/allenamento/disciplina`, e le schede di uno sport, `/plans?sport=`), tolte. Con la X in
  alto che torna alla home; dal 24/10 con la barra in alto (il logo, il menu) e quella in basso, senza piè di pagina (era a
  schermo intero):
  - in cima **«In programma oggi»**, la prima seduta di oggi ancora da fare che non è un riposo, con la foto della
    disciplina come la carta della home;
  - **le discipline in pastiglie** che scorrono di lato, con il numero delle schede: tutte quelle delle schede, e la bici
    (col GPS, senza schede). Si apre su quella chiesta dall'indirizzo (`?sport=`, da «Inizia l'attività» della carta di
    oggi), o su quella della scheda di oggi, o su quella della seduta di oggi, o sulla prima che ha schede; quella aperta
    è la prima della fila;
  - **le schede di quella disciplina**, da scegliere con un tocco: il nome, i conti senza lo sport («6 esercizi · 18
    serie», «6 km · ~28 min») e «Ultima volta 8 giorni fa» (o «Mai fatta»), dalla seduta finita più recente di quella
    scheda, nel giorno dell'atleta. Dal 24/10 la penna accanto a INIZIA apre la scheda scelta, per leggerla o modificarla (spenta sull'attività libera). Nelle discipline col GPS (corsa, trail, bici, camminata, trekking) la prima carta è
    **l'attività libera**, «Corsa libera · Senza scheda · col GPS» (col GPS spento in «I tuoi consensi»: «GPS spento ·
    Solo il tempo: i km li scrivi alla fine»). In fondo «+ Nuova scheda di …»; una disciplina senza
    schede né GPS è una carta (dal 24/10): la sua sagoma, «Ancora nessuna scheda», le tre strade per crearne una e il
    comando pieno «+ Nuova scheda di …», e INIZIA non c'è;
  - **nella palestra, dal 14/11, la prima carta è «Palestra libera»** («Senza scheda · a esercizi», il ▶), anche senza
    schede: apre il tracker vuoto, dove gli esercizi si aggiungono e le serie si scrivono come in una scheda, e a «Termina»
    chiede se tenerla come scheda (il foglio «Fine allenamento», che chiede lo stesso a una scheda cambiata in palestra;
    DECISIONI 2026-11-14 (5) e (6));
  - **già scelta**: la scheda della seduta di oggi (segno «Oggi»); se no, in una disciplina col GPS, l'attività libera;
    se no **quella che tocca a lei**, la fatta meno di recente - mai fatta prima di tutte, a pari merito la prima
    nell'ordine delle schede (quello lasciato nella libreria, tolta il 24/10), mai una scheda vuota - col segno «Tocca a lei» quando le schede sono almeno due;
  - **INIZIA**, verde, in fondo (24/10): sul bordo dello schermo quando le schede sono tante, subito sopra al piè di
    pagina quando sono poche - mai sopra al piè di pagina e mai a metà fra le carte; accanto la penna. Dice cosa parte («Inizia · Gambe») e sotto i suoi conti; spento se non c'è niente
    da far partire. Una scheda la esegue «Esegui» (`POST /allenamento` la inoltra a `/plans/{id}/execute`): il tracker,
    o le ripetute dal vivo per un'attività di corsa o di trail; un allenamento già aperto torna qui con «Hai già … in
    corso · Aprilo». L'attività libera apre la corsa dal vivo di quella disciplina, con la seduta di oggi se è quella che
    la corsa chiude. Cambiando disciplina si sceglie la sua (quella toccata l'ultima volta, o quella già scelta).
  Senza script si vedono tutte le discipline una sotto l'altra, e INIZIA dice solo «Inizia». Una corsa non salvata sul
  telefono compare in cima, «Allenamento non salvato · Riprendi», con lo sport, i km e il tempo di adesso.
- **La corsa** (`/allenamento/corsa`), a schermo intero, senza la barra in alto e quella in basso:
  dal 12/10 l'anello grande col tempo, e sotto distanza e passo impilati, centrati, grandi; la distanza sale di 10 in 10
  metri fra un punto del GPS e l'altro (si salvano i metri contati) e il passo si riscrive ogni 2 secondi, anche a piedi
  (DECISIONI 2026-10-12 (1));
  - *al via*: 00:00, «GPS pronto» quando il primo punto è buono, START verde, la X per uscire (le pastiglie Corsa · Trail ·
    Bici, che c'erano senza una seduta di oggi, sono uscite l'11/10: la schermata è pulita, la disciplina si sceglie prima);
    sopra START l'avviso dell'orologio («Avvialo con START e fermalo con STOP: Myono
    unisce le due registrazioni») e la riga «La posizione resta sul telefono», dall'11/10 in un riquadro col bordo e la X,
    che lo chiude per quella corsa (alla corsa dopo torna). Il GPS parte, e il telefono chiede il
    permesso, quando si apre la pagina: il primo punto buono deve esserci prima di START;
  - *in corso*: l'anello bianco su nero che si riempie verso il bersaglio della seduta (i metri, o i minuti) o a ogni
    chilometro, con dentro il tempo in movimento e sotto quanto del bersaglio è fatto («Tempo · 6,42 di 8 km»; al via
    solo «Tempo»); la distanza e il passo degli ultimi secondi (in bici la velocità in km/h); PAUSA arancione. Al bersaglio l'anello diventa verde, il
    telefono vibra dove sa farlo, e una riga lo dice. Il bersaglio è quello della corsa, anche ripresa da «Riprendi»;
  - *in pausa*: tempo e GPS fermi, il passo di prima della pausa, «In pausa»; RIPRENDI verde e STOP rosso. Dopo ogni
    gesto i comandi tacciono 400 ms: stanno sotto lo stesso dito, e un doppio tocco su START metteva subito in pausa;
  - *riepilogo*, dal basso: distanza, tempo, passo medio, pause; «Salva allenamento» ed «Elimina», e «Ferma anche
    l'orologio». La X (o Indietro) torna alla pausa. Sotto il minuto c'è solo «Elimina». La corsa finisce all'istante
    della pausa, non a quello dello STOP: una corsa ripresa il giorno dopo non dura un giorno.
- **Senza GPS** (permesso negato, posizione approssimativa, al chiuso, segnale perso, mezzo minuto senza un punto buono) si
  misura il tempo, e una riga dice perché e cosa fare. La riga ha un ordine: un'altra scheda; la ripresa, il bersaglio e
  il buco del GPS, per mezzo minuto; il GPS che manca; lo schermo che può spegnersi, che resta. «GPS» è verde solo con
  un punto che conta. Lo sport si sceglie prima di START e non si cambia dopo; partendo dalla seduta di oggi è il suo.
- **Dopo «Salva»** si arriva alla seduta salvata: «Cosa hai fatto» (distanza, passo, pause e, dal 15/11, le calorie
  dell'allenamento, «stima» se le ha contate l'app; due per due dal 16/11; e come è stata misurata), il
  tempo in movimento in testa, la carta «Dall'orologio» se un dispositivo si unisce, la festa con la sagoma della corsa.
  Nello storico, sulla home e nel prompt del coach la corsa ha i suoi km, il tempo in movimento e il passo; la seduta di
  oggi di quello sport è fatta.

### Come funziona

- **Sul telefono** (`static/js/run.js`, `static/css/live.css`): lo stato è una macchina a quattro fasi; il tempo si conta
  da istanti (`Date.now()`), mai a scatti. Il GPS passa da un filtro: punti con precisione peggiore di 50 m scartati (come
  OpenTracks e l'esempio di Apple; erano 25, e in città buttavano punti buoni), salti oltre 30 m/s scartati e tre di fila che spostano l'ancora, il tremolio sotto il più
  grande fra 10 m e la precisione ignorato; dopo un silenzio di oltre un minuto (lo schermo spento, la pagina dietro a
  un'altra, una galleria) il tratto si conta in linea retta se è possibile, e la riga dice se l'ha contato o no. **Ogni punto
  ha l'istante in cui il telefono l'ha misurato** (`position.timestamp`), non quello in cui arriva alla pagina (13/10).
  **Il passo istantaneo è la velocità del telefono** (`coords.speed`, dall'effetto Doppler, quella degli orologi), smussata
  (`doppler`; dal 04/12 vale dieci secondi, «Il passo col telefono in mano» sotto); dove il telefono non la dà, la media degli ultimi quindici secondi di punti. Fermi da più di
  45 secondi non c'è. Era sempre la media dei punti, e a istanti irregolari: Luca, 13/10, con il Garmin al polso, «a volte
  è molto più veloce, a volte è troppo lento» (`docs/DECISIONI.md`, 2026-10-13 (7)).
- **La copia sul telefono** (`localStorage`, `myono.corsa`; con il nome di prima fino al 12/11, che si legge ancora quando la nuova manca): solo numeri e stato, e un'impronta dell'atleta (SHA-256 di
  una costante e dell'id, tagliato a 128 bit, scritta dal server sulla pagina). Si aggiorna ogni cinque secondi; si
  cancella a «Salva», a «Elimina», all'uscita dall'account (Clear-Site-Data), e quando ha più di 48 ore la prima volta che
  si riapre la corsa o la scelta (solo quelle due pagine la cancellano; la home, dal lotto 1b, la legge e non la tocca). Una copia di un altro atleta si
  cancella. **Una corsa «in corso» resta in corso** per quanto la pagina resti chiusa o dietro a un'altra app, e il tempo
  continua (Luca, 15/11: «Il tempo non si deve fermare dopo un minuto, utente deve poter lasciare allenamento in corso
  anche cambiando app o schermata»; fino ad allora, non toccata da più di un minuto, ripartiva in pausa all'ultima volta
  che il telefono l'aveva vista). La ferma solo PAUSA o STOP, e STOP dalla pausa la chiude all'istante della pausa
  (`pausedAt`). I tetti sono quelli di sempre: le 48 ore della copia, e le dodici ore in movimento oltre le quali il server
  non salva. Una registrazione dimenticata in corso oltre quelle, o oltre un giorno dall'inizio, **si salva chiusa
  all'ultima volta che la pagina l'aveva vista dentro i tetti** (la copia tiene quel momento: `wholeAt` e i suoi numeri), e
  il riepilogo lo dice con l'ora: «Era rimasta aperta troppo a lungo per salvarla intera: l'ho chiusa all'ultima volta che
  l'avevi aperta (14/11 18:05). Controlla e correggi se serve.» Se nemmeno così sta nei tetti, o non c'è un momento a cui
  tornare, resta solo da eliminare, con la frase che dice perché («Più di 12 ore in movimento, o più di 24 ore
  dall'inizio…»; le ore sono quelle del server, passate alla pagina). Il GPS: nell'app il telefono
  segue i punti anche a pagina chiusa (lotto 5); nel browser si ferma con la pagina dietro, e i km ripartono dal punto in
  cui la pagina torna. **Una scheda sola ha la corsa**: la scheda con una corsa riscrive la copia
  ogni cinque secondi, anche in pausa e sul riepilogo, e una seconda scheda aperta mentre la prima scrive resta ferma, lo
  dice, e riparte da sola quando la prima smette; uscendo, la pagina scrive la copia senza la sua scheda, così la stessa
  pagina ricaricata la riprende; una scheda che trova la copia riscritta da un'altra dopo di lei si ferma.
- **Il GPS a schermo spento** (lotto 5, 15/10; Luca: *«il gps e il timer delle corse deve funzionare in background anche
  quando telefono bloccato o altre app avviate come la musica»*). Prima di START il GPS è quello della pagina, che fa
  chiedere il permesso; da START, nell'app, è il telefono (`gpsSource` in `run.js`, per la corsa e per le ripetute): un
  servizio in primo piano con la notifica «Corsa in corso» su Android, la posizione in sottofondo con l'indicatore blu su
  iPhone. Il telefono tiene i punti in ordine, numerati, in memoria; la pagina se li fa dare ogni secondo quando è davanti,
  e tutti quelli persi quando torna o riapre, e li conta con le stesse regole: la distanza vera, non la linea retta del
  buco. La copia porta l'ultimo punto contato (`phoneSeq`), mai una posizione. **Il tempo** si conta dagli istanti
  (partenza, pause), quindi non si ferma con lo schermo. **Una pagina che il telefono ha chiuso** riprende in corso, sempre (dal 15/11:
  fino ad allora, se anche l'app era stata chiusa, ripartiva in pausa all'ultima volta vista); il telefono le ridà i punti
  che ha tenuto, e se non la seguiva più i km ripartono da dove la pagina torna. **Le ripetute**: una
  serie a metri si chiude al punto che ci arriva, all'istante di quel punto, anche fra quelli ripresi; il recupero e la
  serie dopo aspettano START, come sempre. PAUSA spegne il GPS del telefono, RIPRENDI lo riaccende, STOP lo spegne, «Salva»
  ed «Elimina» buttano i punti; dopo dodici ore si spegne da solo.
- **Lo schermo acceso**: nell'app il comando `keepScreenOn` del plugin di casa (`FLAG_KEEP_SCREEN_ON` su Android, il timer
  dello spegnimento su iPhone), lasciato andare quando la pagina cambia; nel browser il Wake Lock, richiesto di nuovo
  quando la pagina torna davanti. Dove nessuno dei due c'è, la pagina dice che lo schermo può spegnersi.
- **Il salvataggio** è una richiesta sola, `POST /api/allenamento/corsa` (al più 20 secondi, poi «nessuna connessione»),
  con la chiave dell'allenamento e l'«adesso» del telefono: il server riporta gli istanti sul suo orologio (al più un giorno di differenza), controlla i numeri
  (`LiveWorkoutService`) e scrive una **seduta già finita** (`workout_sessions`, V158: `moving_s`, `distance_m`, `pauses`,
  `client_key`), e da lì l'allenamento dello storico come per ogni seduta dell'app (`InAppWorkoutHistory`): passo,
  calorie e carico da `ManualEffort`, sul tempo in movimento. Il nome è lo sport («Corsa», «Trail», «Bici»), senza titolo:
  un orologio che si unisce tiene il suo.
- **Il corpo** si legge con un tetto di 32 KiB (4 fino al 13/12) prima di Jackson (`BoundedBody`), con un lettore severo: un campo in più o
  in meno, una chiave doppia, un decimale, un null sono un 400. Zero metri sono «senza GPS». Dieci salvataggi in dieci
  minuti e venti al giorno per atleta.
- **La traccia** (13/12): con la distanza del GPS il corpo porta anche i metri ogni cinque secondi (`trailSeconds`,
  `trailMeters`, al più 1440 punti, **mai una posizione**); il server ne fa il grafico del passo e lo unisce al battito
  dell'orologio che arriva dopo (DECISIONI 2026-12-13 (8)). Una traccia che non regge si lascia fuori, e la corsa si salva.
  Dal 26/12 la mandano anche le ripetute (lotto 2, sotto).
- **Le risposte**: la seduta da aprire; 422 `IMPLAUSIBLE` (la distanza non è possibile per lo sport: «Salva senza
  distanza»); 409 `OWNER` (la corsa è di un altro atleta: il corpo porta l'impronta di chi l'ha fatta, e su un browser
  condiviso un'altra atleta può essere entrata da un'altra scheda); 400 (un corpo che una pagina vera non manda, o che non
  è JSON); 429. La copia si cancella solo su un 200 con l'indirizzo di
  una seduta.
- **La sessione**: la pagina chiede un gettone (`GET /api/allenamento/gettone`) ogni dieci minuti mentre la corsa c'è, al
  più per un giorno dall'inizio, così la sessione non scade a metà. Se scade lo stesso (un rilascio), il salvataggio chiede un gettone e riprova una
  volta; con `redirect: 'manual'`, perché su `/api` una sessione scaduta risponde con un rimando alla pagina d'accesso, che
  seguito sarebbe un 200. Senza «Mantieni l'accesso» la pagina dice di rientrare, e la corsa resta sul telefono.
- **La posizione solo qui** (`PagePermissions`): `geolocation=(self)` sul solo `GET /allenamento/corsa`, la regola di
  sempre su ogni altra risposta. La pagina si apre e si chiude con un caricamento intero: un collegamento htmx la
  lascerebbe con le regole della pagina di prima.
- **L'orologio**, se c'era: vince lui su durata, distanza, passo, battito, calorie e carico (`DuplicateWorkoutMerge`); si
  unisce se parte a meno di un'ora con lo stesso sport (dal 20/11; prima, entro venti minuti e con almeno metà della
  registrazione più corta in comune), così uno STOP premuto tardi non separa la corsa dal suo orologio. Un riscaldamento
  registrato a parte si unisce anche lui, ma non prende i numeri della corsa: con lunghe molto diverse contano quelli della
  più lunga. Myono porta lo sport. Lo storico, la cartolina e la corona del record leggono l'allenamento, quindi i numeri dell'orologio, e la
  carta «Dall'orologio» della seduta lo dice. Una riga dello storico prende distanza, tempo e passo da una fonte sola:
  l'allenamento, o la seduta quando l'allenamento non c'è (con il passo entro l'ora al chilometro).

### Cosa non fa, di proposito

- Non salva una traccia, e non c'è una mappa (`docs/lavoro/DA-FARE.md` §13.2).
- **Nel browser** non segue il GPS a schermo spento né con la pagina dietro a un'altra: lo fa solo l'app (lotto 5). Lì il
  tratto senza punti si conta in linea retta, e in un'andata e ritorno la linea retta è quasi niente: il 13/10 una corsa
  di 33 minuti è arrivata al riepilogo sotto i 3 km/h di media, e il riepilogo ha chiesto i km del tapis roulant
  (`docs/DECISIONI.md`, 2026-10-13 (7)). Anche nell'app, **le vibrazioni e i suoni** (PAUSA, il bersaglio, i cinque secondi
  delle ripetute) vengono dalla pagina: a schermo spento arrivano quando la si riapre, non prima.
- Non salva i parziali al chilometro, né una serie secondo per secondo.
- La bici è solo una corsa libera: le schede e i piani di bici restano il loro lotto (DA-FARE §37, decisione 10), e non
  conta negli obiettivi della settimana.
- Un trail scelto sul telefono e una corsa dell'orologio restano due allenamenti (DA-FARE §40, da decidere).
- ~~La palestra non è fra le modalità: si fa dalle schede, come sempre.~~ Dall'11/10 c'è, in fondo (DECISIONI 2026-10-11 (6)).
- Un orologio dimenticato acceso per ore e una corsa dal vivo dentro quelle ore si uniscono, con il tempo dell'orologio: è
  il prezzo di unire le sedute chiuse tardi, che sono il caso frequente.
- «Rientra», dopo una sessione scaduta, porta all'accesso e poi alla home: la frase dice di toccare «Torna
  all'allenamento» (lotto 1b; «Torna alla corsa» fino al 15/11).

## Lotto 1b: la corsa dalla home, la vibrazione, i km del tapis roulant

Deciso da Luca il 10/10, dopo lo scan del lotto 1, alle domande (`docs/DECISIONI.md` 2026-10-10 (13)).

### Per chi si allena

- **La vibrazione**: una a PAUSA (lunga), due a RIPRENDI (corte), tre quando il bersaglio della seduta e' raggiunto, dove il
  telefono sa vibrare - un tocco in tasca fermava il tempo in silenzio. Niente audio, che in cuffia si mescola alla musica.
  Parte dal cambio di stato, non dal tocco: un tocco nei 400 ms di quiete non fa niente, e non vibra (STOP, che non porta una
  vibrazione sua, ha il tic di ogni bottone). Nel browser dell'iPhone un tic solo, e solo dentro a un tocco - PAUSA e
  RIPRENDI; il bersaglio arriva senza un tocco e li' non vibra -, mai verificato su un telefono; nell'app su iPhone e su
  Android vibra (con l'app nuova). Una corsa ripresa dopo una ricarica con il bersaglio gia' passato non lo rifesteggia.
- **La registrazione non salvata sulla home** («Corsa in corso», il tempo, «Torna all'allenamento»), nella carta di oggi
  sotto l'anello, quando sul telefono c'e' una corsa non salvata: «Corsa in corso», «in pausa» (PAUSA premuto; fino al
  15/11 anche una corsa «in corso» che il telefono non toccava da piu' di un minuto) o «da salvare» (STOP premuto); Trail o Bici al posto di Corsa; «ieri» o
  il giorno, se e' partita prima di oggi, nell'occhiello. *Fino al 15/11 era «Corsa in corso · Torna alla corsa», con i km
  e il tempo fermi in una riga sotto l'occhiello («Corsa in pausa · ieri» sopra, «5,20 km · 27:00» sotto); com'e' adesso e'
  scritto qui sotto.* Una
  corsa fermata sotto il minuto non c'e': non ha niente da salvare (la scelta la mostra, per «Elimina»). Il tocco riapre la
  corsa, che torna alla home.
  **Dal 15/11 si legge come la carta della palestra in corso** (Luca, con un «Motocross» aperto: «non appare in home come
  appare con le schede palestra»; DECISIONI 2026-11-15 (6)): nell'occhiello lo stato con il nome scritto dall'atleta, o lo
  sport («Motocross in corso», «Altro sport in pausa», «Trail da salvare»), e accanto, più quieti, i km e «ieri»; il tempo
  è la cifra grande, nella forma della palestra («0:54:46»), e **scorre finché la registrazione è in corso**, cioè finché
  l'atleta non preme PAUSA o STOP: non si ferma più da sola dopo un minuto; in pausa e da salvare è fermo. Occhiello,
  tempo e comando sono in grassetto (500). Il comando è «Torna all'allenamento», per ogni sport. La copia
  sul telefono tiene il nome scritto e l'id della seduta in programma (mai nel corpo del salvataggio: li decide il server
  dall'indirizzo), e il tocco riapre la pagina **con la sua seduta**: l'allenamento si salva con il suo nome e chiude la
  seduta in programma, non un «Altro sport» in più. **Anche se la seduta è di ieri**, purché ancora aperta: un allenamento
  iniziato ieri e salvato oggi.
- **Un allenamento rimasto aperto dopo la mezzanotte, in chat** (15/11; DECISIONI 2026-11-15 (6)). Se il giorno dopo c'è
  ancora una seduta di palestra aperta, o una registrazione dal vivo non salvata, il coach lo scrive in chat una volta -
  «Hai ancora un'attività in corso: «Push day», iniziata sabato 14. Tocca il collegamento per chiuderla e, se serve,
  correggere i dati», la stessa frase per i due casi - con il bottone «Apri l'attività». Per questo la pagina dal vivo, a START e ogni volta che riprende una
  registrazione, dice al server che c'è: la chiave, lo sport, l'inizio e la seduta in programma, e nient'altro (mai la
  posizione, i metri o il tempo). Il server lo dimentica al salvataggio, a «Elimina», o dopo 48 ore. Il bottone della
  registrazione apre la pagina dal vivo: la registrazione c'è sul telefono dove è stata fatta.
- **«Altro sport» in distanza, col GPS** (15/11; DECISIONI 2026-11-15 (6)). Chiesto da Luca per il motocross e ritirato
  lo stesso giorno per gli sport a motore («nessuno gira in moto col telefono»): vale per gli sport all'aperto a forza
  umana, come la mountain bike, lo sci di fondo, il kayak. Un «Motocross» resta a tempo. «Altro sport» dal vivo è a tempo dall'08/11; dal 15/11 una seduta il cui nome scritto è di
  uno sport che si misura in distanza - lo dice la lettura del nome, una per nome, la stessa che dice cosa carica - apre
  la pagina con il GPS: i km e la velocità in km/h (non il passo), come la bici. I giri ad anello sommano i km come ogni
  tracciato. Nell'app il telefono segue i punti a schermo spento, come per la corsa; il GPS spento da «I tuoi consensi»
  resta spento. Dopo START il modo non cambia: una registrazione partita a tempo resta a tempo. Un nome non ancora letto
  quando si apre la pagina: nasce a tempo, e prima di START la pagina chiede al server al più cinque volte se la lettura
  è arrivata; se sì si riapre con il GPS. Il server salva i km solo se è lui a leggere lo sport in distanza, fino a 108
  km/h di media (altrimenti il telefono offre «Salva senza distanza»); nello storico l'allenamento ha i km e non un passo,
  nemmeno davanti al coach, e i suoi km non entrano nel volume della settimana (non sono chilometri di allenamento).
  Senza GPS (al chiuso, permesso negato) si salva il tempo: per questi sport non ci sono i km scritti a mano.
- **«Inizia» nella carta di oggi** della home, aperta (dall'11/10 si chiama «Inizia l'attività», piccolo, lo stesso per ogni
  sport: con la scheda la esegue, senza scheda apre «Scegli la scheda» su quello sport - dal 23/10; erano le schede di
  quello sport -; DECISIONI 2026-10-11 (6)), su una corsa, un trail o una bici in
  programma senza scheda (un fondo, un lungo, o senza tipo): apre la corsa con il nome e il bersaglio della seduta. Non sulle
  sedute di qualita' (il lotto 2) ne' sulle gare. Con due corse oggi, solo sulla prima ancora da fare: e' quella che la corsa
  salvata chiude; fatta quella, compare sulla seconda. Per lo stesso motivo, se la prima corsa ancora da fare oggi e' di
  qualita' o una gara, la corsa libera dopo non ha «Inizia» finche' la prima non e' fatta o saltata. La X (prima di START)
  ed «Elimina» tornano alla home, anche quando sul telefono c'era una corsa non salvata di un altro sport e «Inizia» ha
  riaperto quella.
- **Il menu**: «Allenamento › Inizia un allenamento» apre «Scegli la scheda» (dal 25/10, con il menu nuovo, dal mock B:
  `docs/DECISIONI.md` 2026-10-25). Dal 24/10 era «I miei piani › Le mie schede», al posto di «I tuoi allenamenti», la
  libreria, tolta lo stesso giorno con il riordino delle schede: `/plans` porta qui, e «Indietro» da una scheda torna qui
  sul suo sport. È la sola voce che ci porta; dalla home il bottone resta.
- **I km del tapis roulant, dei rulli o della cyclette** nel riepilogo, «Km fatti», quando il GPS non ha misurato una
  corsa: zero metri, o il tremolio di un telefono al chiuso (sotto i 3 km/h di media; non nel trail, dove sotto i 3 km/h
  c'e' una salita ripida e i metri sono del GPS). Si scrivono con la virgola o il punto; titolo e passo medio si aggiornano;
  vuoto, o zero, si salva senza distanza, mai con i metri del tremolio. Km impossibili in quel tempo per lo sport lo dicono
  sotto il campo, con le soglie del server, e «Salva» resta spento; quello che non e' un numero ha la sua frase («Scrivi i
  km in cifre, come 8,5.»). La seduta salvata dice «Km scritti a mano, senza GPS.»; nei record sono «scritto a mano»,
  finche' un orologio non porta i suoi.

### Come funziona

- **La vibrazione** passa da `window.myonoVibra(volte)` in `app.js`: nell'app, su iPhone e dal 02/11 anche su Android, il
  comando `haptic` del plugin di casa (stile da un elenco chiuso, solo per la pagina fidata; un'app di prima rifiuta, e
  Android ricade su `navigator.vibrate`); nel browser di Android `navigator.vibrate` con il suo ritmo (l'app dichiara
  `VIBRATE`), nel browser dell'iPhone il tic dell'interruttore, che scatta solo dentro a un gesto. PAUSA e RIPRENDI
  portano `data-haptic-own`, e il tic di casa li salta. Dal 02/11 vibra cosi' anche la fine del recupero della scheda.
- **Lo schermo resta acceso per tutta la scheda in esecuzione** (02/11, Luca: *«deve rimanere acceso sempre durante la scheda
  di esecuzione, non solo nel riposo»*): finche' la pagina ha la testata di una seduta che corre, `myonoSchermoAcceso(true)`
  (nell'app il pezzo nativo, nel browser il Wake Lock, richiesto di nuovo quando la pagina torna davanti).
- **La riga della home** la scrive `run.js`, caricato anche sulla home (una volta per documento, `SCRIPT_NOTI`; la parte
  che chiede la posizione parte solo sulla pagina della corsa). L'impronta dell'atleta sta dentro al contenuto della pagina,
  non nella testata: uno scambio senza ricarica cambia il contenuto, e dopo un cambio d'account la testata avrebbe portato
  l'impronta di prima. Senza impronta non legge e non cancella niente. Si riguarda a ogni scambio e tornando dalla cache.
- **«Inizia»** viene da una regola sola (`PlannedSessionService.closedByALiveRun`, accanto a `openSessionClosedBy` che
  chiude la seduta al salvataggio; gli indirizzi li scrive `LiveWorkoutController.liveStartsOf`), la stessa che la pagina
  della corsa usa per tenere la seduta: la prima seduta ancora da fare di quello sport, nell'ordine in cui la corsa salvata
  la chiude. Le due query hanno lo stesso ordine (ora, poi id): prima, per lo stesso giorno, non ne avevano uno, e la corsa
  partita da una seduta poteva chiuderne un'altra. Il ritorno e' `da=home`, un valore chiuso e mai un indirizzo.
- **I km scritti a mano** viaggiano nel salvataggio con `distanceTyped` e si salvano in `workout_sessions.distance_typed`
  (V159). Il server non sa se il GPS c'era: controlla i km come quelli del GPS (velocita' per sport sui secondi interi, 300
  km), e «scritti a mano» senza km lo rifiuta `LiveWorkoutService.check`, in un posto solo. I record li riconoscono dalla
  seduta dietro all'allenamento, finche' l'allenamento ha ancora quei km (un indice parziale, `idx_workout_sessions_typed`,
  tiene la domanda corta): un orologio che si unisce porta i suoi e il record torna rilevato, senza una copia del segno da
  tenere allineata. Il corpo di prima (senza `distanceTyped`) si legge ancora, per le pagine aperte prima del rilascio, e
  ogni volta lo dice una riga nel registro; si toglie 48 ore dopo il deploy, quando la riga non compare piu'
  (`OPERAZIONI.md`).

### Cosa non fa, di proposito

- La home non cancella la copia della corsa: ne' una di un altro atleta, ne' una scaduta. La cancellano la scelta e la corsa.
- ~~Il tempo della riga sulla home non cammina: li' non misura nessuno.~~ Dal 15/11 cammina, finche' la registrazione e'
  in corso: lo conta il contatore della carta della palestra (DECISIONI 2026-11-15 (6)).
- Nessun bip: solo la vibrazione.
- I km a mano non si scrivono su una corsa con il GPS: si correggono, se servono, unendo l'orologio.
- I km scritti non stanno nella copia sul telefono: ricaricando la pagina il campo torna vuoto, e vuoto si salva senza
  distanza. Riscriverli costa un numero; la copia resta fatta dei soli numeri della corsa.

## Lotto 2: le ripetute dal vivo

Fatto il 12/10 sui mock 2a-2f di Luca, con le scelte della corsa dal vivo (l'anello grande, le caselle centrate e impilate,
il passo arancione e la distanza azzurra); le decisioni in `docs/DECISIONI.md` 2026-10-12 (3).

### Per chi si allena

- **Ci si arriva da «Esegui»** su un'attività di corsa o di trail a blocchi (prima apriva il tracker della palestra: *«me la
  fa eseguire come una scheda palestra»*), da «Inizia l'attività» sulla carta di oggi che ha quell'attività, e da «Scegli la
  scheda» con INIZIA su quell'attività (la X e i rifiuti tornano lì). Dal 03/12 anche l'Hyrox (sotto, «L'Hyrox dal vivo»), dal 04/12 il
  CrossFit e l'OCR (sotto, «Il CrossFit e l'OCR dal vivo»); il nuoto resta al tracker. **Senza GPS, sul tapis roulant**, la riga in basso da pronte apre il tracker di sempre.
- **Una serie alla volta**, nell'ordine della scheda: il riscaldamento, le ripetute, il defaticamento, ogni serie con la sua
  misura. In alto le tre parti della seduta e una tacca per ripetuta; **STOP rosso in alto, sempre**. Sopra il comando, grande,
  la parte in corso: «RISCALDAMENTO», «RIPETUTA 2 DI 4», «RECUPERO», «DEFATICAMENTO» (Luca, 12/10: «scritto grosso che sezione
  è»).
- **L'anello conta il blocco** (Luca: «Come i mock»): i metri verso il bersaglio della serie («720 m di 1.000 m»; il
  riscaldamento e il defaticamento in km, «1,70 km di 2 km · 10:12»), o il tempo di una serie a tempo con i metri fatti
  («2:26 · di 3:00 · 540 m»), o il recupero che scende. Sotto la parte in corso, due caselle grandi (12/10): il passo
  obiettivo in bianco, quando la serie ne scrive uno, e il passo effettivo arancione, più grosso.
- **Come si recupera** (12/10, V161): la scheda di corsa o di trail lo dice per blocco - da fermo, camminando, corsa lenta -
  e nel recupero la pagina lo scrive grande sotto «RECUPERO».
- **I bottoni come nei mock**: START verde fa partire ogni serie; FINE RIPETUTA (o FINE RISCALDAMENTO) arancione la chiude, e
  scatta da sola quando la serie arriva ai suoi metri o al suo tempo, con il suono e tre vibrazioni. L'ultima serie non si
  chiude da sola: al bersaglio lo dice, e il bottone grande è STOP.
- **Il recupero** (mock 2c): il fondo diventa blu, l'anello arancione si svuota, sotto «Ripetuta 2 · 1.000 m in 4:34» e
  «Prossima · 3 di 4». A cinque secondi dalla fine bip-bip e due vibrazioni; la ripetuta dopo parte con START verde («Start ·
  3»), anche prima della fine. Il recupero si salva quanto è durato davvero, anche oltre. **Un recupero a distanza**
  (V179, 26/10): l'anello si svuota con i metri del GPS contati dalla fine della serie, la cifra dice quanti ne mancano, e
  il bip-bip arriva a venticinque metri; si salva in secondi come gli altri.
- **Fra due serie senza recupero** (mock 2a): la carta bianca «Riscaldamento fatto · Quando sei pronto, parte la ripetuta 1»
  e START RIPETUTA 1.
- **Il riepilogo** (mock 2f): le serie una per riga, con il tempo, il passo e il recupero; il totale; «Salva allenamento» o
  «Elimina». La X torna alla serie dov'eri: lo STOP non c'è stato, e il tempo non si è mai fermato. Dopo un'interruzione o con
  l'attività cambiata non c'è una serie a cui tornare: la X lascia il riepilogo aperto, con la frase che dice perché.
- **Lo storico** ha l'allenamento con i km del GPS e il nome dell'attività; la seduta ha le serie con i loro numeri, come
  quelle del tracker. Un orologio che si unisce dopo sostituisce i tempi del telefono con i suoi giri.

### Come funziona

- **La pagina** è `GET /allenamento/ripetute?scheda=<id>` (`LiveWorkoutController.intervals`), solo lettura: la scheda
  dell'atleta (`TrainingPlanService.liveIntervals`), corsa o trail, con almeno una serie e al più duecento. I passi li scrive
  il server (`RunSteps`), con un'impronta di tipo, misura e recupero di ogni serie.
- **Da fermi niente metri** (12/10, anche nella corsa libera): quando la velocità che il telefono misura da sé (`coords.speed`)
  è sotto la soglia dello sport, il GPS non conta tratti, la cifra della distanza non avanza e il passo sparisce. Senza quella
  velocità resta il filtro di prima (la precisione del punto).
- **Lo script** è `intervals.js`, sopra il nucleo di `run.js` (`window.myonoRunCore`: il filtro del GPS, la finestra del
  passo, la cifra di 10 in 10, lo schermo acceso, il gettone), una copia sola di ognuno. Le fasi sono funzioni pure, provate
  da `mobile/tests/intervals.test.mjs`. La copia sul telefono sta in `myono.ripetute` (con il nome di prima fino al 12/11, che si legge ancora quando la nuova manca), con l'impronta della scheda; una copia
  ferma da più di un minuto si chiude dove il telefono l'ha vista l'ultima volta (le ripetute non hanno pausa; la corsa
  libera dal 15/11 non ha più questa regola, le ripetute sì), e una copia
  di un'altra scheda riapre quella.
- **Il salvataggio** è `POST /api/allenamento/ripetute` (`LiveWorkoutController.saveIntervals`): il lettore severo della
  corsa, quarantotto KiB (sedici fino al 26/12), gli stessi limiti e la stessa impronta dell'atleta. **Dal 26/12 porta il passo**,
  come la corsa (`addToTrail` del nucleo, `trailSeconds` e `trailMeters`, mai una posizione), e l'allenamento ha il grafico del
  passo (DECISIONI 2026-12-26 (2)). `LiveWorkoutService.saveIntervals` fa i controlli
  della corsa, poi quelli delle serie (`checkSteps`: ogni numero nei limiti della sua colonna, la somma dei tempi e dei
  recuperi dentro il tempo, quella dei metri dentro la distanza); rilegge la scheda e, se è
  ancora quella della pagina, copia i suoi blocchi (`WorkoutSession.copyBlocksFrom`, lo stesso di «Esegui») e mette i numeri
  sulle righe (`WorkoutBlockRep.measuredByPhone`, `from_phone`, V160); una serie oltre 10,5 m/s (il GPS largo su un allungo)
  perde i suoi metri e tiene il tempo. Una scheda cambiata o tolta salva la corsa con i soli totali. Lo sport della seduta è
  quello della scheda.

### Cosa non fa, di proposito

- **Niente pausa**: il recupero è il riposo delle ripetute, e STOP chiude. Un'interruzione lunga (telefono spento) chiude le
  ripetute dove si erano fermate.
- **Le ripetute non salvate non compaiono sulla home** come la corsa: si riaprono premendo di nuovo «Esegui» sulla stessa
  attività.
- **Una serie a metri senza GPS non finisce da sola**: la chiude FINE, e la riga sotto lo dice. Il tapis roulant ha il tracker.
- **Un tocco subito dopo una serie chiusa da sola non fa niente** per un secondo e mezzo: il dito che andava su FINE cadeva
  sullo START comparso sotto, e la ripetuta dopo partiva senza recupero.
- **Il passo obiettivo non si confronta col passo corso** a schermo: lo dice la riga sotto la cifra, e il confronto resta del
  trend dei tempi della seduta salvata.

## L'Hyrox dal vivo (03/12)

Sulla pagina delle ripetute, con le regole del lotto 2 e tre differenze (DECISIONI 2026-12-03 (8)). Luca: *«Scheda Hyrox deve avere
esecuzione live come le ripetute coi blocchi e il tempo che cresce negli esercizi e m/tempo nei blocchi di corsa, salvare gli
intertempi durante l'esecuzione di ogni singolo blocco»*.

- **Un blocco alla volta, con il suo nome grande**: «Corsa», «SkiErg», «Wall balls»; in testa «Hyrox · 5 di 18».
- **La corsa** conta i metri del GPS verso la sua distanza, con il passo, e finisce da sola alla distanza; al chiuso, senza GPS, la
  chiude «Fine blocco».
- **Una stazione o un esercizio** ha il tempo che cresce e, nella casella «Da fare», quello che chiede («25 m · 101 kg», «50 × 6
  kg»): finisce con un tocco su «Fine blocco». Niente metri del GPS e niente passo corrente.
- **Fra due blocchi non si aspetta START**: il blocco dopo parte dall'istante in cui il primo è finito, e il cambio (la Roxzone)
  conta nel suo tempo. Dal 03/12 una scheda di Hyrox non ha recuperi (DECISIONI 2026-12-03 (10)); quelle salvate prima con un
  recupero lo tengono finché non si salvano di nuovo, e lì c'è il recupero delle ripetute.
- **Salvando, ogni blocco ha il suo tempo**: gli intertempi stanno nella seduta come le ripetute, e lo storico li mostra blocco per
  blocco.

*Non c'è ancora*: il conto delle ripetizioni dal vivo (l'anello verso i 50 wall ball dei mock 3a-3d).

## Il CrossFit e l'OCR dal vivo (04/12)

Luca, 04/12: *«fai CrossFit e ocr»*. La stessa pagina e le stesse regole dell'Hyrox (DECISIONI 2026-12-04 (4)), con il nome dello sport
in testa («CrossFit · 2 di 8»):

- **Un esercizio o un ostacolo** si chiude con un tocco su «Fine blocco», con il tempo che cresce e quello che chiede nella casella
  «Da fare» («21 × 12 kg»); se il blocco ha una durata («Vogatore · 5:00») conta verso quella e finisce da solo.
- **Nel CrossFit un blocco a tempo senza esercizio è la finestra di un AMRAP**: niente GPS, «di 12:00» sotto la cifra, e finisce al
  suo tempo. A metri è una corsa (il Murph), col GPS, e si chiama «Corsa». **Nell'OCR** un blocco senza esercizio è sempre una
  corsa, a metri o a tempo.
- **Fra due blocchi senza recupero non si aspetta START**, come nell'Hyrox: gli esercizi di un WOD si fanno uno dopo l'altro. Un
  recupero scritto (il CrossFit lo ha, a tempo) resta un recupero.
- **Salvando, ogni blocco ha il suo tempo**, come le ripetute e l'Hyrox. Sotto il minuto non c'è niente da salvare.

## AMRAP ed EMOM (04/12)

Luca, 04/12: *«Fai 40 lotto 4»*. Un blocco a tempo dei WOD e dei circuiti porta il suo formato, «Come si usa il tempo» nella scheda
(V273; il catalogo lo scrive da sé), e dal vivo cambia così (DECISIONI 2026-12-04 (5)):

- **Più giri possibile (AMRAP)**: la finestra si chiama «Più giri possibile», sotto il nome il giro - i blocchi dopo di lei, con
  quello che chiedono -, e il bottone è **«Giro completato»**, che conta i giri («di 12:00 · Giri: 3»). Allo scadere finisce da sola
  e dice «Tempo scaduto · giri: 3»; se è l'ultimo blocco, l'allenamento finisce lì. I blocchi del giro non si eseguono uno per uno
  (si ripetono dentro la finestra) e non si contano in testa; salvando, la finestra e il giro hanno i giri, e la seduta li dice al
  posto di «1/1» («3 giri»). Il giro sono i blocchi dello stesso tipo dopo la finestra, fino a un blocco con un formato suo.
- **Ogni minuto (EMOM)**: il bottone è **«Fatto»**, che chiude il lavoro e lascia correre il minuto come riposo («Fatto in 0:40 ·
  riposo»); il minuto dopo parte allo scoccare. Un secondo tocco, «Fine blocco», chiude il minuto prima. Il tempo salvato del
  minuto è il lavoro.

*Non c'è ancora*: il conto delle ripetizioni dentro un giro, e un EMOM a corsa (un blocco di corsa ogni minuto).

## Le sedute del piano, sempre pronte (04/12)

Luca, 04/12: *«ogni tipo di allenamento che mette a piani deve avere una controparte eseguibile live, se non c'è la crea per
l'occasione»*. «Inizia l'attività» su una seduta del piano senza scheda la scrive in quel momento dai numeri della seduta e la apre
(`PlannedSessionCards`, DECISIONI 2026-12-04 (7)):

- **Corsa**: soglia (15' facile, le ripetizioni al passo con 1' di corsa lenta, 10'), ripetute (15' con 4 allunghi, i metri, 10'),
  progressivo (i km al passo d'inizio, gli ultimi 10' al passo di fine), corri e cammina, test (15', i km a tutta, 10'), pre-gara.
  Si aprono con le ripetute dal vivo, col GPS.
- **Nuoto**: facile e lungo, tecnica, ritmo, velocità, test. **Camminata e escursione**: a ritmo, salite, test. **Hyrox, CrossFit,
  OCR**: WOD e metcon (con la finestra AMRAP), aerobico, corsa compromessa (corsa e wall ball), test. Si aprono con i blocchi dal vivo.

La scheda è nascosta come quelle del catalogo, e la stessa seduta con gli stessi numeri la riusa. Il lento e il lungo partono come
prima con la corsa dal vivo; la palestra ha la sua scheda dal coach. *Non c'è ancora*: la mobilità, il condizionamento e il test
«Altro», che non hanno numeri da cui scrivere blocchi.

## Il passo col telefono in mano (04/12)

Luca, 04/12, con l'iPhone in mano nelle ripetute a 5:00: il passo istantaneo andava da 4:30 a 7:00 (DECISIONI 2026-12-04 (8)).

- **Nella serie il passo grande è quello della serie**: «Passo serie» (nel riscaldamento e nel defaticamento «Passo medio»), i
  metri diviso il tempo dal primo tratto contato dopo START, letto all'ultimo tratto; sotto, piccolo, «adesso 5:01». Compare dopo
  15 secondi e 50 metri. Nel recupero e fra due serie resta il passo di adesso.
- **Il passo di adesso** (ripetute e corsa) è quello di prima, la velocità del telefono smussata su sei secondi e riscritta ogni
  due, e vale fino a dieci secondi senza un valore nuovo (erano cinque); solo dopo decidono i metri fra i punti.

*Non c'è ancora*: il passo dall'accelerometro dell'iPhone, che va con la prossima build (DA-FARE §64).
