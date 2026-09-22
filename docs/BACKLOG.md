# Deciso, concordato, non ancora fatto

Lavoro che è stato discusso e approvato **come direzione**, ma non avviato — perché è grosso, perché
aspetta una conferma, o perché è stato rimandato a ragion veduta.

Non è una lista di idee. Qui ci finisce solo quello che qualcuno ha deciso che va fatto, con scritto
**perché** e **cosa succede se non si fa**. Una voce senza quelle due cose è un'idea, e va altrove.

Quando una voce viene fatta, si toglie da qui e la ragione finisce in `docs/DECISIONS.md`.

---

## 1. Un registro dei fatti, invece di frasi nel prompt

**Stato:** proposto il 13/09, non avviato. In attesa di conferma.

**Perché.** In due giorni sono stati riferiti quattro difetti che hanno tutti la stessa forma: *un
dato con due significati, o una regola scritta in due posti, e la disambiguazione che vive lontano da
dove il dato viene letto.* Il passo (calcolato in un punto, ricavabile da tre coppie
distanza/durata), l'appaiamento delle discipline (fra i fatti ma non fra le regole), la domanda
finale (regola condivisa che concedeva, blocco per-scheda che vietava), le due settimane.

`DashboardCommentService` assembla il prompt da **ventuno blocchi indipendenti**, scritti in momenti
diversi per rispondere a segnalazioni diverse, e **niente li confronta fra loro**: 2400 righe,
quarantaquattro frasi imperative, "la settimana" nominata in cinquantacinque punti. Nessuna riga dice
*"il passo si dichiara qui e in nessun altro posto"*, quindi ogni correzione **aggiunge una frase**
invece di spostare un fatto, e la frase nuova può contraddirne una vecchia senza che nulla se ne
accorga.

**Cosa sarebbe.** I blocchi non scrivono più testo: dichiarano fatti tipizzati (`Pace`, `WeekTarget`,
`PlannedSession` — ciascuno con la sua unità e la sua settimana), e un solo componente li rende in
testo. Un fatto dichiarato due volte con due valori diventa un **errore di costruzione** invece di
una frase in più.

**Se non si fa.** La quinta occorrenza della stessa forma di difetto arriva, e la si scopre da uno
screenshot come le prime quattro.

**Stima:** due giornate circa. Tocca il file più delicato dell'applicazione.

**Attenzione.** Una riscrittura *totale* è stata valutata e **sconsigliata**: il codice non è confuso,
ogni blocco è corretto e sa perché esiste. Riscrivere produrrebbe ventuno blocchi nuovi con lo stesso
difetto strutturale — il difetto non sta nella forma dei blocchi ma nel fatto che nessuno li tiene in
riga — e si porterebbe via ogni riga di quei commenti, che sono l'unico posto dove è scritto il
perché delle cose.

---

## 2. Un database nei test

**Stato:** proposto il 13/09, non avviato. Indipendente dalla voce 1.

**Perché, e non è un'ipotesi.** Il 12/09 una colonna aggiunta alle due metà di una UNION e
dimenticata nella `SELECT` esterna ha fatto rispondere **500** a ogni lettura dello storico — fra cui
`POST /dashboard/comment/load`, che riscrive il commento sotto l'anello. HTMX non sostituisce il
frammento su una risposta non-2xx, quindi: nessun errore a schermo, il commento fermo a un'ora e
mezza prima, e tre correzioni spedite nel frattempo che non potevano arrivare. Millesettecento test
verdi per tutto il tempo.

**La causa strutturale.** Nessun test di questo progetto esegue SQL. Una query sintatticamente valida
che nomina una colonna inesistente passa tutta la suite e fallisce solo davanti all'atleta.

`MappedColumnsExistTest` copre **una** forma di quell'errore — la colonna che il mapper chiede e la
SELECT non produce — e non copre le altre: un tipo sbagliato, un nome di tabella cambiato da una
migrazione, un `AT TIME ZONE` dimenticato, un `ON DELETE` che non fa quello che il commento dice.

**Cosa sarebbe.** Testcontainers con PostgreSQL + TimescaleDB + pgvector, le migrazioni eseguite
davvero, e i repository provati contro uno schema vero.

**Se non si fa.** Il prossimo errore SQL arriva in produzione con la suite verde, e resta invisibile
finché non lo si cerca nei log.

**Stima:** una giornata per l'impianto, poi cresce da sola.


---

## 3. Il generatore orientato all'obiettivo — le tappe dopo la prima

**Stato:** tappa 1 fatta il 14/09 (vedi `docs/DECISIONS.md`, voce 33). Le quattro sotto sono
approvate come direzione e **non avviate**. Sono in ordine di dipendenza, non di importanza: la 3.1
è il collo di bottiglia di tutte le altre.

### 3.1 La seduta strutturata — *il collo di bottiglia*

**Perché.** `planned_sessions` è piatta: sport, data, chilometri, minuti, nota. *«Sostituisci i campi
generici Chilometri e Minuti con un'interfaccia a blocchi impilabili: Riscaldamento, Fase Attiva (con
target di passo, watt o BPM e numero di ripetizioni), Recupero, Defaticamento.»* Non c'è dove
metterli.

**Cosa sarebbe.** Una tabella di blocchi ordinati appesa alla seduta: tipo (warm-up, active,
recovery, cool-down), ripetizioni, distanza o durata, bersaglio (passo, watt, BPM), recupero,
etichetta della stazione. Una struttura sola per la corsa e per la forza — è ciò che permette la card
ibrida di Hyrox, che *«abbandona la separazione rigida fra scarpa e manubrio»* e impila fasce azzurre
e magenta nella stessa giornata.

**Se non si fa.** Niente di quello che segue si può fare. La griglia delle ripetute, i tag cromatici,
il *pace drop*, i timer a circuito: tutti leggono una struttura che non esiste. Costruire quelle
interfacce sulla seduta piatta vuol dire scriverle due volte.

**Stima:** due giornate. Tabella, modello, migrazione additiva, e il vecchio percorso manuale che
resta in piedi accanto al nuovo.

### 3.2 ~~L'onboarding invertito, e il generatore che scrive le settimane~~ — fatto il 14/09

Il modulo, il generatore e il feedback ci sono (voce 34 di `docs/DECISIONS.md`), e dal 14/09 il
programma **atterra sull'agenda**: il comando in fondo alla settimana scrive le dodici settimane in
`planned_sessions`, marcate con l'id del blocco così che ripremerlo sostituisca invece di aggiungere
(voce 39, migrazione `V84`).

**Resta fuori il dettaglio della seduta, e dipende dalla 3.1.** Una riga di `planned_sessions` è
piatta — sport, data, km, minuti, nota — e non può contenere «6×1000 m @ 4:15 con 90″ di recupero»
come struttura: per ora quel dettaglio finisce nella nota, in parole, con le stesse chiavi di
messaggio della pagina del programma. Leggibile sì, interrogabile no.

**Se non si fa.** Il programma governa la settimana ma nessuno può contare sopra le sue ripetute: il
*pace drop*, i timer a circuito e la rimodulazione adattiva leggono una struttura che nella nota non
c'è.

### 3.3 La rimodulazione adattiva

**Perché.** È la richiesta con più sostanza dentro, ed è quella che *«nessun tracker lineare può
eguagliare»*: **le due gare reagiscono in modo opposto allo stesso imprevisto.** Un lungo da 28 km
saltato, in maratona, si spezza in due sedute medie nei due giorni seguenti — non si posticipa al
lunedì distruggendo il recupero. La stessa sala pesi saltata, in maratona si registra come persa e si
va avanti, in Hyrox rimodula la settimana sacrificando volume di corsa.

**Come.** Una tabella di regole per gara, in Java e verificabile, non un paragrafo nel prompt. La
tabella nella richiesta dell'atleta è già la specifica.

**Se non si fa.** L'AI continua a spostare le sedute in avanti accumulando fatica, che è il difetto da
cui è partita tutta la richiesta.

**Stima:** due giornate, e dipende dalla 3.1 e dalla 3.2.

### 3.4 Il *pace drop* dal file `.FIT`

**Perché.** *«Se il file .FIT mostra che l'atleta crolla a 5:30 al km dopo la stazione dei burpees,
l'AI riprogramma la settimana aumentando i circuiti di tolleranza lattacida, piuttosto che aggiungere
chilometri vuoti.»* I campioni per-secondo ci sono già (`telemetry_samples`, l'importatore Garmin
funziona): manca il calcolo del decadimento frazione per frazione, e il confronto con il bersaglio.

**Se non si fa.** Hyrox resta un piano scritto sui numeri dichiarati invece che su quelli corsi, che
per la corsa compromessa è il dato che conta di più.

**Stima:** una giornata e mezza, dopo la 3.1 (serve sapere dove finisce una frazione e comincia una
stazione).


---

## 4. Quello che resta dell'audit di sicurezza di settembre 2026

Il report è `docs/SECURITY-AUDIT-2026-09.md`; tutto il resto è stato chiuso in due lotti il
2026-09-20, con il dettaglio in `docs/DECISIONS.md`. Queste due voci non sono state chiuse perché
nessuna delle due si chiude scrivendo codice.

### 4.1 La dichiarazione scritta sulla cifratura a riposo (B-11)

**Stato:** aperto, dipende da una risposta del fornitore.

**Perché.** Nel database stanno in chiaro peso, check-in, chat, note, misure, sesso; su `/data/fit`
stanno le tracce GPS. Sono dati dell'art. 9. L'unica contromisura dichiarata per il dato a riposo
era *«cifratura at rest a livello volume»*, che è una proprietà dell'infrastruttura di Railway e non
è deducibile dalla repository — e la documentazione pubblica di Railway la afferma per le credenziali
dei registry privati, non per volumi e database.

**Cosa fare.** Chiedere a Railway la dichiarazione scritta (supporto o DPA), citarla accanto alla
riga A02 di `docs/SPEC.md` §7.14 con data e fonte, e rimettere la riga com'era. Se la risposta è che
non c'è, la riga resta com'è adesso e la decisione da prendere è se cifrare in colonna i campi
sanitari — che è lavoro vero, non una riga.

**Se non si fa.** La riga adesso dice il vero, quindi non si mente più a nessuno; ma alla prima
domanda seria di un utente o di un avvocato la risposta è «non lo sappiamo», che su dati sanitari è
una risposta cara.

### 4.2 La riga di quota nel database, prima di una seconda istanza (M-7)

**Stato:** aperto per scelta, non serve finché l'istanza è una.

**Perché.** I tetti dell'AI contano e scrivono sotto un lock **dentro un processo**. Con due istanze
ognuna concede l'intera quota giornaliera, e il tetto della piattaforma — quello che limita la
bolletta — diventa il doppio di quello che dice. È lo stesso vincolo dei job notturni, che non hanno
uno scheduler distribuito, ed è per questo che `DEPLOYMENT.md` dice che l'istanza singola è il
default sicuro.

**Cosa sarebbe.** Una riga per atleta e giorno con il contatore, aggiornata con un
`UPDATE … WHERE speso < tetto` che ritorna il numero di righe toccate: il database diventa l'arbitro,
e il lock in memoria resta solo come scorciatoia.

**Se non si fa.** Niente, finché nessuno scala orizzontalmente. Il giorno che qualcuno lo fa per
sbagliare in fretta un venerdì sera, i tetti valgono la metà di quello che dicono e nessun test lo
dice.

**Stima:** mezza giornata, più una migrazione.

### 4.3 La pubblicazione sugli store, che non è codice

**Stato:** il codice è pronto, il resto dipende da account e da prove su dispositivi veri.

**Perché.** Tutto quello che si poteva fare dalla repository è fatto: build di release firmata
dall'ambiente, manifesto privacy di Apple dentro al progetto, associazione dei link verificata dai
due sistemi operativi, informativa allineata a quello che il codice manda davvero. Quello che manca
non si scrive qui: gli account sviluppatore Apple e Google, un keystore Android **che deve esistere
e restare** — perderlo significa non poter più aggiornare la scheda dello store, mai —, la
dichiarazione Data Safety di Play e il questionario privacy di Apple, che devono concordare parola
per parola con `PrivacyInfo.xcprivacy` e con l'informativa, e la matrice di prove su dispositivi
firmati elencata in `docs/MOBILE.md`.

**Cosa fare.** Nell'ordine: generare il keystore e metterlo dove stanno gli altri segreti del
deploy; fare una release firmata e leggerne l'impronta SHA-256; metterla in
`MOBILE_ANDROID_FINGERPRINTS` insieme a `MOBILE_ANDROID_PACKAGE` e `MOBILE_APPLE_APP_ID`, così i
due file di associazione smettono di rispondere 404; provare il ritorno OAuth su un dispositivo
firmato e verificare che non compaia più la scelta «apri con»; poi la matrice salute, poi
`HEALTH_SYNC_ENABLED=true` su staging, poi la sottomissione.

**Se non si fa.** Il pilota resta quello che è: un contenitore che funziona, con la manopola spenta
e nessuno che possa installarlo se non compilandolo. Non è uno stato pericoloso — è solo uno stato
in cui il lavoro fatto non serve a nessuno.

### 4.4 Le prove end-to-end del pilota girano solo dove c'è Docker

**Stato:** aperto, e lo stesso vale per le altre sette `IT` del progetto.

**Perché.** `HealthSyncIT` è l'unica prova che attraversa filtri, sicurezza, Flyway e PostgreSQL
veri: isolamento fra due atleti, ticket scaduto, upsert idempotente, limiti. È `@RequiresDocker`,
quindi dove Docker non c'è si salta — e si salta in silenzio, che è la parte da sapere: una suite
verde su una macchina senza Docker non dice niente su quelle righe.

**Cosa fare.** Far girare `mvn verify` con Docker prima di ogni attivazione del flag, e dirlo nella
lista di controllo di `docs/MOBILE.md` invece di fidarsi del verde locale.

**Se non si fa.** Il giorno che una di quelle proprietà si rompe, a trovarlo è un atleta.



---

## 5. ~~Quello che resta dell'audit del 22/09/2026~~ — fatto il 22/09, nel commit dopo

**Chiuso.** Era stato tenuto fuori dal commit della correzione di proposito, e ci è rimasto il tempo
di un commit: metodi, regole e markup tolti, suite verde su build pulito. Quello che segue resta
scritto perché è il resoconto di cosa c'era e di cosa ha insegnato toglierlo — in particolare le
**quattro prove che erano rosse dopo**, che sono la parte che non si poteva prevedere leggendo.
Vedi `docs/DECISIONS.md`, voce del 22/09.

L'audit di quella notte ha trovato cinque cose. Quattro sono state corrette nello stesso giro — la
regressione sulle date passate, sei attributi di modello calcolati e letti da nessuno, una frase di
`CLAUDE.md` diventata falsa, una chiave di messaggio senza traduzione italiana. **Resta il codice
morto**, tenuto fuori di proposito: è una pulizia che tocca una dozzina di file fra Java, foglio di
stile e markup, e mescolarla alla correzione di un difetto avrebbe reso impossibile dire quale delle
due metà ha rotto qualcosa, se qualcosa si rompe. Va in un commit suo, con il suo giro di prove.

### ~~5.1 Metodi Java che nessuno chiama~~ — fatto

**Stato:** chiuso — ma **quattro di quelli elencati qui sotto erano vivi**, e il setaccio non li
vedeva: `WorkoutExerciseLogView.wasTrained`, `AthleteGoal.impliesRunningAndGym`,
`ImportJob.releaseUnstartedClaim` e `WorkoutSession.adoptionAnswered` sono usati come **riferimento
a metodo** (`AthleteGoal::impliesRunningAndGym`), che non ha parentesi — e il setaccio cercava le
parentesi. Se ne è accorto il compilatore, non io. Sono rimasti; gli altri sono stati tolti, più
`PlanExerciseView.uniformRestSeconds` e `BoxAdvice.changeSuggested` che nel primo elenco mancavano.

La lezione vale più dell'elenco: **un setaccio che cerca una forma sola trova una forma sola.** Per
dire che un metodo Java è morto servono tre ricerche, non una — la chiamata `nome(`, l'accesso per
proprietà di Thymeleaf `${x.nome}`, e il riferimento a metodo `::nome`.

| Dove | Cosa |
|---|---|
| `DietPlanStore.keep(...)` | un percorso di **scrittura** mai invocato: salva un piano alimentare che nessuno salva |
| `ProgrammeService.feedbackFor(userId)` | legge una tabella e butta il risultato |
| `MacroCycle.raceMovedTo`, `getTargetTimeSeconds` | |
| `ImportJob.releaseUnstartedClaim` | rilascia una prenotazione che nessuno rilascia |
| `PlanExerciseView.describeSets`, `uniformRestSeconds` | |
| `WorkoutSetLogView.describePlanned`, `isUnplanned` | |
| `WorkoutExerciseLogView.wasTrained` | |
| `WorkoutSession.adoptionAnswered` | |
| `PlannedDay.weekdayName` | |
| `AthleteGoal.impliesRunningAndGym` | |
| `BoxAdvice.changeSuggested` | |
| `DailyCheckInTrendView.startLabel`, `middleLabel`, `endLabel` | |
| `PlannedSessionService.month(UUID)` | la versione senza offset: in produzione non la chiama più nessuno, la tiene in vita un test soltanto |

**Cosa fare.** Toglierli, e per i due che leggono o scrivono il database (`keep`, `feedbackFor`)
guardare prima se erano il residuo di una funzione mai finita: un percorso di scrittura morto è
diverso da un getter morto, perché qualcuno l'aveva progettato.

**Se non si fa.** Niente si rompe. Costa il tempo di chi legge, e ogni tanto un'ora a qualcuno che
prova a capire perché un piano alimentare non viene mai salvato.

### ~~5.2 Regole di foglio di stile che nessun elemento porta~~ — fatto

**Stato:** chiuso. 29 regole, ~152 righe sulle 15.068 del foglio (l'1%).

`.week-km`, `.magic-write` + `.magic-write-form`, `.plan-inline`, `.plan-save-bar`,
`.plan-title-input`, `.plan-new-form`, `.session-set-add`, `.plan-card-delete` + `-btn`,
`.write-confirm`, `.week-rest-word`, `.plan-builder-exercise-draft`.

**Cosa fare.** Toglierle. E **attenzione a una sola cosa**, che in questo foglio è già costata:
togliere un selettore da un elenco condiviso lascia il vicino senza blocco — `.a, .b { ... }` meno
`.b` diventa `.a,` penzolante che si mangia la regola successiva, le graffe restano in pari e la
pagina si rende lo stesso. Controllare a cosa è attaccato ogni elenco toccato.

**Quello che NON va toccato**, perché sembra morto e non lo è: `.day-ahead/-done/-missed`,
`.programme-easy/-hard/-moderate/-rest`, `.bar-*`, `.fill-*`, `.line-*`, `.lights-*`, `.swatch-*`,
`.vol-c*`. Non compaiono in nessun template perché il nome della classe si costruisce a runtime
(`"day-" + state.name()`, `'programme-' + intensityClass()`). Sono vive.

### ~~5.3 Markup irraggiungibile e un nome che nessuno chiama~~ — fatto

**Stato:** chiuso, tutti e due.

- In `fragments/athlete-events.html`, le righe che disegnano l'elenco delle date dipendono da
  `${athleteEvents}`, che nessun controller mette più nel modello della pagina che rende quel
  frammento: **38 righe che non si rendono mai**, e dentro c'è anche la chiamata a `eventEdit` —
  che invece è viva, perché la usa la riga della gara. Vanno tolte le righe, non il frammento.
- `th:fragment="weeks"` in `fragments/week-strip.html` è un **nome che nessuno chiama**: il blocco
  si rende perché sta dentro a `strip`, non perché qualcuno lo includa. È senza parametri, quindi
  innocuo — ma è la stessa forma che il 21/09 ha troncato `/planned` per sei cicli, e un nome che
  non ha chiamanti è un nome che qualcuno un giorno chiama credendo che sia previsto.

**Se non si fa.** Il primo è markup che qualcuno leggerà come se disegnasse qualcosa. Il secondo è
un invito.
