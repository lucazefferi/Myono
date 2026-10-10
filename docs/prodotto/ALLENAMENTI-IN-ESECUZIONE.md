# Allenamenti in esecuzione

*Le sedute registrate dal vivo nell'app: corsa, trail e bici con il GPS del telefono (lotto 1), poi ripetute, Hyrox e
CrossFit. Fonte: il «Documento Funzionale Allenamenti» di Luca e i suoi mockup (10/10), approvati con gli adattamenti
della casa; le decisioni sono in `docs/DECISIONI.md` 2026-10-10 (11). I lotti dopo il primo stanno in
`docs/lavoro/DA-FARE.md` §40.*

## Le regole

1. **La posizione non lascia il telefono.** Distanza e passo si calcolano sul telefono; al server arrivano solo numeri
   (inizio, fine, tempo in movimento, metri, pause). Le coordinate stanno in una variabile dello script finché servono a
   misurare il tratto dopo, e non si scrivono da nessuna parte: né nel database, né nei log, né nella memoria del browser.
   Luca, 10/10: «resta sul telefono». Le prove in `mobile/tests/run.test.mjs` la fanno rispettare sulle due uscite che lo
   script ha, la copia e il salvataggio.
2. **Niente si salva da solo.** Allo STOP si vede il riepilogo, e l'allenamento entra nello storico solo con «Salva
   allenamento». «Elimina» lo butta, con una conferma, e non si annulla.
3. **Lo schermo resta acceso** mentre si corre: una pagina non riceve posizioni a schermo spento, ed è così per regola dei
   browser. Lo schermo spento arriverà con un pezzo nativo dell'app (lotto 5).
4. **I numeri del telefono non sono fidati:** il server controlla che siano possibili (tempi, data, distanza, velocità per
   sport), e calcola lui passo, calorie e carico.
5. **Un doppio tocco su «Salva» fa un allenamento solo:** il telefono dà a ogni allenamento una chiave, e il server la
   riconosce.

## Lotto 1: corsa, trail e bici

### Per chi si allena

- **«Che allenamento fai?»** (`/allenamento`), dalla riga «Inizia un allenamento», la prima del foglio «Aggiungi attività»
  della home. A schermo intero come nel mock, con la X in alto che torna alla home. In cima la seduta di oggi ancora da
  fare, se una modalità la fa (la corsa, il trail, la bici senza scheda; una scheda di corsa, Hyrox o CrossFit), già
  scelta; sotto le quattro modalità e INIZIA, verde. «Corsa, trail, bici» apre la corsa dal vivo; Ripetute, Hyrox e
  CrossFit portano per ora alla scheda della seduta di oggi o alle schede di quello sport, che si eseguono con «Esegui»,
  finché i loro lotti non arrivano; senza nessuna scheda di quello sport, alla scheda nuova di quello sport. Una corsa non
  salvata sul telefono compare in cima, «Allenamento non salvato · Riprendi», con lo sport, i km e il tempo di adesso.
- **La corsa** (`/allenamento/corsa`), a schermo intero, senza la barra in alto e quella in basso:
  - *al via*: 00:00, «GPS pronto» quando il primo punto è buono, START verde, la X per uscire, e senza una seduta di oggi
    le pastiglie Corsa · Trail · Bici; sopra START l'avviso dell'orologio («Avvialo con START e fermalo con STOP: Hybrx
    unisce le due registrazioni») e la riga «La posizione resta sul telefono». Il GPS parte, e il telefono chiede il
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
- **Dopo «Salva»** si arriva alla seduta salvata: «Cosa hai fatto» (distanza, passo, pause, e come è stata misurata), il
  tempo in movimento in testa, la carta «Dall'orologio» se un dispositivo si unisce, la festa con la sagoma della corsa.
  Nello storico, sulla home e nel prompt del coach la corsa ha i suoi km, il tempo in movimento e il passo; la seduta di
  oggi di quello sport è fatta.

### Come funziona

- **Sul telefono** (`static/js/run.js`, `static/css/live.css`): lo stato è una macchina a quattro fasi; il tempo si conta
  da istanti (`Date.now()`), mai a scatti. Il GPS passa da un filtro: punti con precisione peggiore di 50 m scartati (come
  OpenTracks e l'esempio di Apple; erano 25, e in città buttavano punti buoni), salti oltre 30 m/s scartati e tre di fila che spostano l'ancora, il tremolio sotto il più
  grande fra 10 m e la precisione ignorato; dopo un silenzio di oltre un minuto (lo schermo spento, la pagina dietro a
  un'altra, una galleria) il tratto si conta in linea retta se è possibile, e la riga dice se l'ha contato o no. Il passo è la media degli ultimi quindici
  secondi; fermi da più di 45 secondi non c'è.
- **La copia sul telefono** (`localStorage`, `hybrx.corsa`): solo numeri e stato, e un'impronta dell'atleta (SHA-256 di
  una costante e dell'id, tagliato a 128 bit, scritta dal server sulla pagina). Si aggiorna ogni cinque secondi; si
  cancella a «Salva», a «Elimina», all'uscita dall'account (Clear-Site-Data), e quando ha più di 48 ore la prima volta che
  si riapre la corsa o la scelta (solo quelle due pagine leggono la copia). Una copia di un altro atleta si
  cancella. Una corsa «in corso» non toccata da più di un minuto riparte in pausa all'ultima volta che il telefono l'ha
  vista, e STOP la chiude lì (`pausedAt`). **Una scheda sola ha la corsa**: la scheda con una corsa riscrive la copia
  ogni cinque secondi, anche in pausa e sul riepilogo, e una seconda scheda aperta mentre la prima scrive resta ferma, lo
  dice, e riparte da sola quando la prima smette; uscendo, la pagina scrive la copia senza la sua scheda, così la stessa
  pagina ricaricata la riprende; una scheda che trova la copia riscritta da un'altra dopo di lei si ferma.
- **Lo schermo acceso**: nell'app il comando `keepScreenOn` del plugin di casa (`FLAG_KEEP_SCREEN_ON` su Android, il timer
  dello spegnimento su iPhone), lasciato andare quando la pagina cambia; nel browser il Wake Lock, richiesto di nuovo
  quando la pagina torna davanti. Dove nessuno dei due c'è, la pagina dice che lo schermo può spegnersi.
- **Il salvataggio** è una richiesta sola, `POST /api/allenamento/corsa` (al più 20 secondi, poi «nessuna connessione»),
  con la chiave dell'allenamento e l'«adesso» del telefono: il server riporta gli istanti sul suo orologio (al più un giorno di differenza), controlla i numeri
  (`LiveWorkoutService`) e scrive una **seduta già finita** (`workout_sessions`, V158: `moving_s`, `distance_m`, `pauses`,
  `client_key`), e da lì l'allenamento dello storico come per ogni seduta dell'app (`InAppWorkoutHistory`): passo,
  calorie e carico da `ManualEffort`, sul tempo in movimento. Il nome è lo sport («Corsa», «Trail», «Bici»), senza titolo:
  un orologio che si unisce tiene il suo.
- **Il corpo** si legge con un tetto di 4 KiB prima di Jackson (`BoundedBody`), con un lettore severo: un campo in più o
  in meno, una chiave doppia, un decimale, un null sono un 400. Zero metri sono «senza GPS». Dieci salvataggi in dieci
  minuti e venti al giorno per atleta.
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
  unisce se parte entro venti minuti e ha in comune almeno metà della registrazione più corta, così un riscaldamento
  registrato a parte resta un allenamento suo e uno STOP premuto tardi non separa la corsa dal suo orologio. Hybrx porta
  lo sport. Lo storico, la cartolina e la corona del record leggono l'allenamento, quindi i numeri dell'orologio, e la
  carta «Dall'orologio» della seduta lo dice. Una riga dello storico prende distanza, tempo e passo da una fonte sola:
  l'allenamento, o la seduta quando l'allenamento non c'è (con il passo entro l'ora al chilometro).

### Cosa non fa, di proposito

- Non salva una traccia, e non c'è una mappa (`docs/lavoro/DA-FARE.md` §13.2).
- Non segue il GPS a schermo spento (lotto 5).
- Non salva i parziali al chilometro, né una serie secondo per secondo.
- La bici è solo una corsa libera: le schede e i piani di bici restano il loro lotto (DA-FARE §37, decisione 10), e non
  conta negli obiettivi della settimana.
- Un trail scelto sul telefono e una corsa dell'orologio restano due allenamenti (DA-FARE §40, da decidere).
- La palestra non è fra le modalità: si fa dalle schede, come sempre.
- Un orologio dimenticato acceso per ore e una corsa dal vivo dentro quelle ore si uniscono, con il tempo dell'orologio: è
  il prezzo di unire le sedute chiuse tardi, che sono il caso frequente.
- «Rientra», dopo una sessione scaduta, porta all'accesso e poi alla home: la frase dice da dove si ritrova la corsa.
