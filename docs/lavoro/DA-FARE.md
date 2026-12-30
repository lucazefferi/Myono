# Deciso, concordato, non ancora fatto

Lavoro che è stato discusso e approvato **come direzione**, ma non avviato — perché è grosso, perché
aspetta una conferma, o perché è stato rimandato a ragion veduta.

Non è una lista di idee. Qui ci finisce solo quello che qualcuno ha deciso che va fatto, con scritto
**perché** e **cosa succede se non si fa**. Una voce senza quelle due cose è un'idea, e va altrove.

Quando una voce viene fatta, si toglie da qui e la ragione finisce in `docs/DECISIONI.md`.

> **⚠ IN EVIDENZA (Luca, 30/09): §25 — LA SEDUTA DI DOMANI, ADATTATA. La piramide di priorità decisa dal server, con le soglie di
> Davide; il modello scrive solo il messaggio; una proposta da accettare, mai una modifica da sola. Si sblocca con le soglie di Davide.**
>
> **⚠ IN EVIDENZA (Luca, 30/09): §26 — IL MASTER PLAN. Obiettivi con la priorità scelta dall'atleta, la griglia degli orari (allenamento
> e lavoro, a fasce di due ore, giorno e notte), la settimana tipo ripetuta o i turni settimana per settimana, e ogni modifica valutata
> dal coach. Il calendario lo scrive il server; il modello spiega e propone; niente si scrive senza l'atleta. Assorbe §21 e §25.**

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

**Stato:** tappa 1 fatta il 14/09 (vedi `docs/DECISIONI.md`, voce 33). Le quattro sotto sono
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

Il modulo, il generatore e il feedback ci sono (voce 34 di `docs/DECISIONI.md`), e dal 14/09 il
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

> **[23/09] Il motore c'è, la tabella per gara no.** Chiesto con tre schermate: *«dovrebbe sapere
> che io corro e faccio palestra in giorni diversi e riadattare tutta la settimana»*. Fatto:
> `WeekRearranger` riorganizza il resto della settimana tutta insieme, con le regole dello sport
> (mai due giorni duri di fila, niente due corse nello stesso giorno, salta prima la camminata poi il
> lento, le ripetute si spostano o passano alla settimana dopo al posto di un lento) e quelle
> dell'atleta (corsa e palestra separate, giorni senza, giorni saltati spesso); la chat lo usa con
> una conferma sola e si può tornare indietro (DECISIONS 23/09 (5)). **Resta quello che questa
> sezione chiede davvero:** le reazioni *diverse per gara* - il lungo di maratona spezzato in due
> sedute medie, la palestra saltata che in Hyrox toglie volume di corsa. Il posto dove vanno è
> `WeekRearranger`, come trasformazioni oltre che come costi. E due cose più piccole: la stessa
> riorganizzazione dalla pagina della settimana, senza passare dalla chat; e il costo di far saltare
> una seduta che non guarda quante ne restano di quella disciplina.
>
> **[23/09, sera] Il tipo di scheda si legge.** Ogni esercizio sa cosa carica (V107, DECISIONS
> 23/09 (8)) e la palestra il giorno prima delle ripetute costa solo se carica le gambe. Resta, da
> questo lotto: **la correzione «non carica le gambe» esiste solo nel riquadro della seduta** - dalla
> pagina della scheda non si vede cosa è stato letto e non si corregge. Il posto è la carta
> dell'esercizio nel costruttore, con lo stesso comando. Se non si fa, un nome letto male si
> corregge solo il giorno in cui fa scattare l'avviso.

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

Il report è `docs/archivio/2026-09-22-audit-sicurezza.md`; tutto il resto è stato chiuso in due lotti il
2026-09-20, con il dettaglio in `docs/DECISIONI.md`. Queste due voci non sono state chiuse perché
nessuna delle due si chiude scrivendo codice.

### 4.1 La dichiarazione scritta sulla cifratura a riposo (B-11)

**Stato:** aperto, dipende da una risposta del fornitore.

**Perché.** Nel database stanno in chiaro peso, check-in, chat, note, misure, sesso (le tracce GPS no:
dal 23/09 i `.FIT` si buttano dopo l'importazione). Sono dati dell'art. 9. L'unica contromisura dichiarata per il dato a riposo
era *«cifratura at rest a livello volume»*, che è una proprietà dell'infrastruttura di Railway e non
è deducibile dalla repository — e la documentazione pubblica di Railway la afferma per le credenziali
dei registry privati, non per volumi e database.

**Cosa fare.** Chiedere a Railway la dichiarazione scritta (supporto o DPA), citarla accanto alla
riga A02 di `docs/prodotto/SPECIFICA.md` §7.14 con data e fonte, e rimettere la riga com'era. Se la risposta è che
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
uno scheduler distribuito, ed è per questo che `OPERAZIONI.md` dice che l'istanza singola è il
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
> **[19/10]** Per iPhone c'è **TestFlight dalla CI** (`docs/DECISIONI.md` 2026-10-19 (8)): il job c'è e non ha ancora
> girato. Aspetta Luca: i passi su developer.apple.com e App Store Connect, i segreti in GitHub (`docs/prodotto/APP-MOBILE.md`,
> «TestFlight») e i minuti di GitHub Actions. L'icona c'è (la stessa della schermata Home del sito).
> **[19/10]** È uscito il ritorno OAuth dell'app (`docs/DECISIONI.md` 2026-10-19 (9)): niente più file di
> associazione dei link, né `MOBILE_ANDROID_FINGERPRINTS`, `MOBILE_ANDROID_PACKAGE` e `MOBILE_APPLE_APP_ID`. Il profilo iOS
> chiede solo HealthKit. I passi qui sotto che li nominano non valgono più.

**Perché.** Tutto quello che si poteva fare dalla repository è fatto: build di release firmata
dall'ambiente, manifesto privacy di Apple dentro al progetto, informativa allineata a quello che il codice manda davvero. Quello che manca
non si scrive qui: gli account sviluppatore Apple e Google, un keystore Android **che deve esistere
e restare** — perderlo significa non poter più aggiornare la scheda dello store, mai —, la
dichiarazione Data Safety di Play e il questionario privacy di Apple, che devono concordare parola
per parola con `PrivacyInfo.xcprivacy` e con l'informativa, e la matrice di prove su dispositivi
firmati elencata in `docs/prodotto/APP-MOBILE.md`.

**Cosa fare.** Nell'ordine: generare il keystore e metterlo dove stanno gli altri segreti del
deploy; fare una release firmata; poi la matrice salute, poi
`app.health.enabled=true` su staging, poi la sottomissione.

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
lista di controllo di `docs/prodotto/APP-MOBILE.md` invece di fidarsi del verde locale.

**Se non si fa.** Il giorno che una di quelle proprietà si rompe, a trovarlo è un atleta.



---

## 5. ~~Quello che resta dell'audit del 22/09/2026~~ — fatto il 22/09, nel commit dopo

**Chiuso.** Era stato tenuto fuori dal commit della correzione di proposito, e ci è rimasto il tempo
di un commit: metodi, regole e markup tolti, suite verde su build pulito. Quello che segue resta
scritto perché è il resoconto di cosa c'era e di cosa ha insegnato toglierlo — in particolare le
**quattro prove che erano rosse dopo**, che sono la parte che non si poteva prevedere leggendo.
Vedi `docs/DECISIONI.md`, voce del 22/09.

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

---

## 6. La lista del 22/09 divisa in sessioni

**Stato:** l'ordine e il metodo sono decisi (l'analisi è nella conversazione del 22/09); nessuna
delle voci è avviata. Questa sezione esiste per una ragione sola: **la prossima sessione legge
quaranta righe invece di rifare l'analisi.** È lì che si spende, non nello scrivere il codice.

### Il principio: una sessione, un'area

Il costo di una sessione è dominato dal carico di contesto, non dalle righe scritte. Quattro voci
che toccano gli stessi file costano poco più di una; due voci in due aree diverse costano quasi
come due sessioni intere. Quindi si raggruppa per **file condivisi e stesso modello mentale**, non
per dimensione.

Tre regole che vengono da difetti veri di questo progetto:

- **Dentro la sessione, le dipendenze per prime e l'indipendente per ultima.** Se la sessione
  finisce a metà, quello che è entrato è comunque coerente e la voce in coda si sposta senza
  rimaneggiare niente.
- **Un commit resta una cosa sola, anche dentro una sessione da quattro voci.** Quattro voci
  scollegate in un commit sono un diff che nessuno rilegge e che non si può tornare indietro a
  pezzi — il 22/09 la correzione dell'audit e la rimozione del codice morto sono state divise
  apposta, perché la prima doveva restare piccola abbastanza da rileggerla.
- **Ogni sessione chiude cancellando la propria riga da qui** e scrivendo la ragione in
  `docs/DECISIONI.md`. Una sessione che non lo fa obbliga la prossima a ricostruire da sola dove
  si era arrivati, ed è il modo più caro di cominciare.

E la regola che vale più di tutte le altre messe insieme: **si verifica nel modo in cui il guasto
si manifesta.** Il trascinamento sull'agenda è costato **sei cicli** — sei sessioni — perché la
prova rendeva un frammento invece della pagina, e la pagina si troncava con stato 200. Non è un
consiglio di qualità, è la voce di spesa più grossa che questo repository abbia mai avuto.

### Le sessioni, in ordine

**S1 — L'onboarding, dall'inizio alla fine.** *Quattro voci, stessi file:* `onboarding/*`,
`DisciplineChoice`, `GymPlanWriter`, `OnboardingController`, un solo pacchetto di messaggi.

1. il bottone che crea la scheda palestra — **è un difetto, non una funzione**: chi si registra
   oggi si ferma lì. Primo perché, se la sessione muore, questo è già uscito;
2. il profilo atleta negli step `SPORTS`/`GYM` (passo, km, sedute, da quanto) — si estendono gli
   step esistenti, non se ne apre uno nuovo: uno step in più è un abbandono in più. I massimali si
   chiedono dopo, alla prima scheda di forza;
3. la scheda palestra su N giorni con lo split — **anche qui dentro, non solo su `/plans`**: è
   il posto dove un atleta senza scheda ne ottiene una, quindi è qui che la domanda "quanti giorni
   e che divisione" deve essere fatta. Dipende dalla 2;
4. *«tue considerazioni»* come frammento unico, chiuso di default — indipendente, quindi ultima:
   si taglia senza conseguenze se il budget finisce.

**S2 — Le fondamenta dei dati.** *Due migrazioni consecutive, e questo è il motivo per tenerle
insieme:* due migrazioni scritte in due rami diversi si prendono lo stesso numero e **il deploy
viene su morto**. Nello stesso ramo, quel difetto non esiste.

1. la tabella delle prestazioni — gara, test, infortunio: ciò che oggi non ha casa. **Non** una
   seconda copia degli allenamenti: i record si calcolano leggendo `activities` e
   `workout_sessions`;
2. l'ora e la durata sulla gara, e l'avviso *«registra il risultato»* a gara finita — con una
   finestra che si chiude (tre giorni, poi va nello storico come «non registrata»), altrimenti è
   arredamento;
3. i record, calcolati e non copiati.

**S3 — Il piano, senza modello.** *Tre voci, zero chiamate all'AI, quindi zero bill e prove
deterministiche.*

1. la distribuzione dei giorni — è un vincolo, non un problema da AI: massimizzare la distanza
   minima fra sedute, rispettare i giorni non disponibili (`setUnavailable` esiste), tenere lontane
   le sedute dure. Lunedì+domenica non deve poter uscire **nemmeno una volta**;
2. l'ordine variabile o costante — stessa forma, stessa prova;
3. il check-up: vista settimanale di default, pallini piccoli su una linea mediana, tangente con
   `SmoothPath` che esiste già. Indipendente, quindi in coda.

**S4 — La seduta strutturata (§3.1), da sola.** È il collo di bottiglia, e la lista del 22/09 non
ne teneva conto: il rimescolamento adattivo, il *pace drop* e la griglia delle ripetute leggono
tutti una struttura che non c'è. Da sola perché è una migrazione, un modello e un'interfaccia, ed è
la sessione in cui non conviene avere altro in testa.

**S5 — Il coach.** *Due voci, stessa dottrina:* una classe di fatti più una prova che **ogni**
coach la chiami — la strada di `EnergyBalanceFacts` e `RecoveryFacts`, non un blocco di prompt
privato, che è già stato pagato una volta.

1. il coach legge gli esercizi della scheda: la mappa esercizio→gruppi muscolari si scrive in Java.
   È un dizionario, non un giudizio, e al modello non si fa derivare un numero;
2. il rimescolamento adattivo (§3.3) — dipende dalla 1, dalla S3 e dalla S4. **Propone, non
   riscrive:** `PlanProposal` esiste e ha già il giro accetta/scarta. Un piano che cambia da solo è
   un piano di cui non ci si fida. *(09/10: `PlanProposal` non c'è più, L7; il giro accetta/scarta di una
   settimana riorganizzata è quello del coach, `proposeWeekRearrangement`.)*

Tutte e due passano da `AiBudgetGuard`. Una funzione che chiama il modello e non ci passa è un
buco, non un'ottimizzazione.

**S6 — Due anelli, non tre.** Dipende da S1 e S2. *Ipotesi del 22/09, accettata con tre
correzioni.*

Sopra la home vanno **due** anelli — non tre:

1. **Condizione**, come si comporta oggi: sale e scende, è la forma di adesso;
2. **Prestazione**, e per ora **solo il livello**, stimato da quello che l'atleta dichiara in
   onboarding secondo le tabelle note delle discipline.

L'**aderenza alla settimana non diventa un terzo anello**: diventa l'anello della tile *«questa
settimana»* che esiste già — percentuale dentro, e sotto restano i contatori per disciplina («0 / 3
Corsa», «e altre 3») esattamente come stanno. Non è una carta nuova, è un anello dietro a
`.tile-value` in `fragments/readiness-hero.html`: la tile **è già** quel dato
(`summary.weekPercent()`, con `isAgainstPlan()` che decide il denominatore e lo dichiara).

**Correzione 1 — il livello si stima da una prestazione, non da un volume.** Oggi
`DisciplineChoice` porta `weeklyKm` e `weeklySessions`: quanto ti alleni, non quanto vai forte.
Cinquanta chilometri a settimana non dicono se li corri a 4:30 o a 6:30, quindi da lì un livello
**non si ricava**. Perché S6 sia possibile, **S1 deve chiedere almeno una prestazione per
disciplina** — un tempo recente su una distanza nota, un carico su uno o due fondamentali. È un
vincolo su S1, e va saputo prima di costruirla, non dopo.

**Correzione 2 — un livello dichiarato non è un livello dimostrato, e si dice.** Le tabelle
(fasce di passo per distanza, carichi relativi al peso, tempi Hyrox) sono un **dizionario in
Java**: deterministico, verificabile, e soprattutto non chiesto al modello — è la regola che qui è
già costata un difetto («non far derivare un numero al modello»). Ma il numero che esce è una
**stima di ciò che l'atleta ha detto**, e va etichettata così finché non c'è una misura. Il
cricchetto — *il livello non scende mai* — vale sul **dimostrato**: parte dalla prima prestazione
misurata. Quello dichiarato resta provvisorio e **può scendere una volta**, quando i dati veri lo
smentiscono. Senza questa distinzione, chi dichiara 4:00/km e poi non scende mai sotto 5:30 si
tiene una bugia inchiodata sulla home per sempre, e il cricchetto la protegge.

**Correzione 3 — l'anello dell'aderenza deve distinguere «non ancora dovuto» da «saltato».**
La schermata da cui nasce l'ipotesi è un **lunedì mattina, settimana 1 di 13**, e dice `0%`: è
vero, e non è una colpa. Oggi è un numero piccolo in un angolo; dentro a un anello diventa la cosa
più grande della home, cioè un rimprovero alle 10:32 di lunedì. Servono **due archi** — quello
pieno per le sedute fatte, uno più spento per quelle già dovute e non fatte — così un anello vuoto
di lunedì legge «la settimana deve ancora cominciare» e non «sei a zero». È anche l'unica cosa che
l'anello aggiunge a una percentuale: *in ritardo* contro *in orario*, che il numero piatto non sa
dire. E resta la regola di prima: **non si accende prima di due settimane**, e lo dice («si accende
fra 9 giorni»).

**E una cosa da guardare prima di disegnare.** Due anelli in cima spingono giù *«Myono dice»*, che
oggi è la prima cosa della home. È lo spazio più caro dell'applicazione: la scelta va fatta
guardandola resa su un telefono, non decisa qui.

**S7 — Contatori beta.** Aggregati pseudonimi con un tetto, non una traccia per persona; «per cosa
lo usano» si ricava da `AppSection`, che esiste. Serve una voce nell'informativa, quindi non è una
sessione di solo codice.

### Cosa sposta, invece di affiancare

**«Storico allenamenti» nel menu nuovo non affianca l'elenco delle sedute: lo sposta.** Due elenchi
delle stesse sedute è esattamente il difetto già riferito una volta come *«questa schermata è un
casino, ripete le stesse cose»*. Stessa regola per il rimescolamento adattivo, che atterra su
`/planned/propose` e non apre una seconda proposta.

**Se non si fa questa divisione.** Si lavora a voci sparse, ogni sessione ricarica un'area diversa
e paga il contesto da capo, e le due migrazioni della S2 finiscono in rami diversi con lo stesso
numero — che è l'unico difetto di questa lista capace di lasciare il deploy morto.

---

## 7. La seduta cronometrata: stima, confronto, riapertura

**Stato:** proposto il 22/09 in chat. **Il timer del recupero è fatto** (stessa giornata, vedi
`docs/DECISIONI.md`); il resto è qui.

**Perché.** *«Stima del tempo della scheda sommando tempo per i vari esercizi, recupero + x margine.
Utile per capire se tempo stimato e tempo effettivo sono simili: se c'è troppo scarto significa che
cazzeggi troppo o devi alzare i recuperi.»* La domanda vera che risolve non è la curiosità sulla
singola seduta: è che **una scheda da settanta minuti proposta a chi ne ha quarantacinque è una
scheda che non verrà fatta**, e oggi né l'atleta né il coach hanno modo di saperlo prima.

**Cosa sarebbe.**

1. **Stima prima di cominciare**, sulla carta della scheda: serie × ripetizioni × secondi per
   ripetizione, più i recuperi (che sono una colonna, quindi non si stimano: si sommano), più il
   margine fra un esercizio e l'altro.
2. **Confronto a fine seduta**, con la scomposizione: quanto sotto il bilanciere, quanto di
   recupero, quanto fermo.
3. **Riapertura di un allenamento chiuso**, per correggere o aggiungere una serie.

**Tre cose da decidere prima di scriverlo**, e sono la ragione per cui la voce sta qui e non è già
fatta:

- **La stima è un intervallo, non un numero.** Metà è misurata (i recuperi) e metà è indovinata: i
  secondi per ripetizione non li sa nessuno — dieci di panca stanno fra i 25 e i 45 secondi a
  seconda del tempo di esecuzione. Su ~52 minuti, ~31 sono dato e ~21 sono ipotesi al ±40%. Un
  numero solo è sbagliato per costruzione e fa sembrare colpa dell'atleta uno scarto che è per metà
  dello stimatore.
- **Il margine va imparato, non scritto.** Il tempo fra un esercizio e l'altro cambia fra la stessa
  scheda alle 7:00 e alle 19:00. Dopo tre o quattro sedute l'applicazione sa il margine di
  *quell'atleta*; una percentuale fissa è una costante messa dove nessuna misura la raggiunge. Il
  dato per impararlo c'è già: ogni spunta di serie ha un `created_at` (V104).
- **Lo scarto ha tre cause e vanno separate, o il verdetto è un giudizio.** «Cazzeggi troppo»,
  «recuperi lunghi» e «serie lente perché il carico è alto» sono tre cose diverse, e i timestamp
  delle spunte le distinguono: recupero reale fra due spunte dello stesso esercizio, tempo morto fra
  un esercizio e l'altro, tempo dentro la serie. Il recap deve mostrare la scomposizione e dire cosa
  ha misurato — non dare una pagella.

**Cosa NON va fatto:** un conto alla rovescia della seduta intera in cima alla schermata. Mettere
fretta a chi è sotto un bilanciere fa tagliare i recuperi, cioè peggiora l'allenamento per far
tornare una stima. E **uno scarto negativo è più sospetto di uno positivo**: finire molto prima
quasi sempre vuol dire serie saltate.

**Sulla riapertura, una decisione da prendere:** se riaprendo il cronometro riparte, un allenamento
riaperto la mattina dopo segna quattordici ore — e quella riga poi inquina la statistica su cui si
misura la stima. Proposta: **riaprire per correggere non tocca la durata registrata**; solo un
«riprendi» esplicito rimette in moto il tempo.

**Se non si fa.** Il coach continua a proporre settimane senza sapere quanto durano davvero, e
l'atleta scopre che la seduta era troppo lunga mentre è in palestra.

---

## 8. Obiettivi da sbloccare, e il percentile

**Stato:** proposto il 22/09 in chat, non avviato. **La seconda metà ha un problema che va risolto
prima di scriverne una riga** (sotto).

**Perché.** *«Magari metterei degli obiettivi da sbloccare: "tipo hai sollevato 1000 kg!!!", "corri
10 km", "corri 1000 km", ecc. Con trofei tipo PlayStation.»* È la cosa che fa tornare qualcuno il
martedì quando non ne ha voglia, e i dati per farla ci sono già tutti: il volume sollevato sta nelle
serie spuntate, i chilometri nelle attività. **Nessuna tabella nuova per i numeri**, solo una per
ricordare cosa è già stato sbloccato e quando.

**Cosa sarebbe.** Una manciata di traguardi cumulativi (volume totale, chilometri totali, sedute
consecutive, primo 10 km, primo massimale…), ognuno con la sua soglia, calcolati da quello che c'è.
Si sbloccano una volta sola e restano; la notifica è una riga sulla home, non un popup.

**Il problema della seconda metà.** *«Percentuale come si gioca online: "sei nel top 14% globale in
questo esercizio, aggiungi 3 kg per salire nel 13%"»* — e la risposta nella chat stessa: *«non
teoria, c'è vincolo sui dati degli utenti»*, *«sì, fittizio»*.

**Un percentile fittizio è un numero falso presentato come un fatto**, e l'atleta ci agisce sopra:
«aggiungi 3 kg per salire al 13%» è un'istruzione di allenamento. Se il 14% è inventato, quella è
una bugia che cambia cosa fa una persona in palestra. Le tre vie, in ordine di onestà:

1. **Tabelle di riferimento pubbliche** (standard di forza per peso corporeo, sesso ed età: esistono
   e sono citabili). Il confronto è vero, la fonte è dichiarata, e funziona **dal primo utente**.
   È la via consigliata.
2. **Percentile sugli utenti veri, solo quando sono abbastanza**, con una soglia minima sotto la
   quale non si mostra niente — e comunque sono aggregati, mai una riga di un altro atleta. Da
   incrociare con §7 (contatori beta) e con l'informativa.
3. **Fittizio.** Da non fare.

**Se non si fa.** Niente si rompe: è la voce più rimandabile dell'elenco. Ma i traguardi (la prima
metà) costano poco e sono la parte che si vede.

---

## 9. L'andamento del carico non vede la seduta che stai facendo

**Stato:** domanda del 22/09 — *«il trend è in tempo reale o devo chiudere la scheda per farlo
entrare nel pool?»* — e la risposta è la seconda. Messo in lista, non avviato.

**Com'è oggi.** Le due query dell'andamento (`WorkoutSessionRepository.loadTrendOfPlan` e
`loadHistoryOfExercise`) hanno `AND s.finishedAt IS NOT NULL`: la seduta aperta è fuori dal pool
qualunque cosa si spunti o si scriva. Premendo «termina allenamento» entra subito — nessuna cache,
il foglio arriva con un `hx-get` a ogni apertura — ma non un minuto prima.

**Perché cambiarlo.** Il confronto con la volta scorsa serve **mentre si è sotto il bilanciere**
(«l'altra volta 60, oggi?»), ed è esattamente lì che il foglio risponde ignorando le due serie
appena spuntate. Chi apre l'andamento durante la seduta non sta guardando uno storico: sta
decidendo il carico della serie dopo.

**Cosa sarebbe.** La seduta in corso compare come **ultimo punto, marcato come in corso** — non
confuso con i giorni finiti — e si aggiorna alla spunta. Il foglio è già dentro a `#trend-slot`
fuori da ogni bersaglio di scambio, quindi il pezzo da decidere non è il markup.

**Le tre cose da decidere prima di scriverlo**, e sono la ragione per cui la voce sta qui:

- **Cosa fare di una seduta abbandonata a metà.** Oggi non sporca niente proprio perché non ha
  `finished_at`: chi apre il tracker, spunta una serie e chiude l'applicazione lascia una riga che
  il pool non vede. Includere le sedute aperte vuol dire decidere quando una seduta aperta smette
  di essere «in corso» — e un massimale preso da una seduta mai finita è un massimale che l'atleta
  non riconosce.
- **Quanti posti leggono lo stesso pool.** `finishedAt IS NOT NULL` non è solo nel foglio: il
  verdetto di fine seduta, il suggerimento di aumento e quello che finisce nel prompt del coach
  leggono le stesse serie. Un punto «in corso» che entrasse anche lì farebbe dire al coach cosa hai
  sollevato in un allenamento che stai ancora facendo. **Va deciso dove vale e dove no**, non
  cambiato in un posto solo.
- **Il punto in corso si vede come diverso, o è peggio di non averlo.** Un giorno che cambia valore
  a ogni spunta, disegnato come gli altri, si legge come un dato sbagliato — è la stessa forma del
  calendario che diceva «oggi ho corso, perché l'icona è cancellata?».

**Cosa NON va fatto:** togliere il filtro e basta. È una riga in due query, ed è anche il motivo
per cui oggi nessuna schermata mostra numeri che cambiano sotto gli occhi.

**Se non si fa.** Chi vuole sapere quanto ha caricato la volta scorsa ce l'ha (il pool precedente è
giusto); quello che non ha è il confronto con quello che sta facendo adesso, e continuerà a
ricavarlo scorrendo le proprie serie sulla pagina.

---

## 10. ~~La maschera condivisibile con il tonnellaggio~~ — fatta il 25/09

Gli ultimi due dettagli del riferimento, il «kg» più piccolo delle cifre e i filetti verticali fra le
colonne, sono nella cartolina dal 25/09 (`docs/DECISIONI.md`, 2026-09-25 (5)). Resta valida, come
per tutta la cartolina, la regola della foto: si compone nel browser e non si carica da nessuna parte.

---

## 11. La frase del giorno

**Stato:** chiesto il 22/09 come direzione, non avviato.

**Perché.** Una riga che accoglie chi apre l'applicazione la mattina, prima dei numeri. È la cosa
che fa tornare qualcuno il martedì quando non ne ha voglia — la stessa ragione dei trofei della §8 —
e costa molto meno di loro.

**Le tre cose da decidere prima**, e la prima decide le altre due.

- **Chi la scrive: un elenco o il modello.** Un elenco di frasi nei due pacchetti di messaggi costa
  zero, non sbaglia mai e si ripete; il modello scrive una frase nuova ogni giorno e **costa una
  chiamata per atleta per giorno**, che è esattamente la forma contro cui esiste il tetto di
  piattaforma: *«un limite per atleta non fa niente contro un difetto che scorre una lista di
  atleti chiamando il modello per ognuno, che è la forma di ogni lavoro notturno qui dentro»*. Se è
  il modello, passa da `AiBudgetGuard` come tutto il resto e la frase si calcola **una volta al
  giorno e si tiene**, non a ogni visita della home.
- **Se sa o non sa come stai.** Una frase generica («non mollare!») accanto a numeri veri stona: è
  l'unica cosa sulla schermata che non guarda l'atleta. Ma una che guarda i dati è più pericolosa,
  non meno — *«dai, oggi si spacca»* a chi ha un infortunio aperto o ha saltato la settimana si
  legge come una presa in giro. Se legge i fatti, deve leggerli **tutti**, compresi gli infortuni
  aperti e il fatto che la settimana sia andata male; se non li legge, deve restare neutra per
  costruzione.
- **Dove sta, e cosa spinge in basso.** La home è già piena, e quello che si mette in cima sposta in
  giù le tre cose che uno apre l'applicazione per vedere. Una riga sola, sopra o sotto la barra del
  saluto, e non una carta.

**Quello che NON va fatto.**

- **Una tabella con una riga per atleta per giorno.** Cresce con gli atleti moltiplicato per il
  tempo e non la legge più nessuno dal giorno dopo: se la frase si genera, si tiene **una riga per
  atleta** sovrascritta, con la data — non uno storico di frasi motivazionali.
- **La stessa frase per tutti nello stesso giorno.** Con un elenco basta scegliere l'indice dalla
  data *e* dall'id dell'atleta: costa una riga e toglie l'effetto «messaggio di sistema».
- **Farla dire al coach.** Il coach ha già cinque riquadri che parlano dei dati, e sono la cosa
  buona che questa applicazione fa: una frase motivazionale che prova a essere anche un consiglio
  diventa il sesto riquadro, più debole.

**Se non si fa.** Niente si rompe: è l'unica voce di questo file che non ripara niente. Va fatta se
e quando si decide che serve un motivo in più per aprire l'applicazione un giorno di riposo.

---

## 12. Il paragone sotto al volume (fino al 22/12 «tonnellaggio»)

**Stato:** spunto del 22/09, non avviato. Il come si decide quando si fa.

**L'idea.** «7.082 kg» non dice niente finché non gli si mette accanto una cosa che si può
immaginare: *«un piccolo commento sotto — "un piccolo aereo", "l'equivalente di un elefante
adulto", cazzate del genere, anche divertenti»*. Sotto al volume, sulla cartolina.

**La direzione decisa:** *«non farei fare ad AI, farei un set enorme predefinito — 500 frasi, o
10k divise in fasce — in base al tonnellaggio ne pesca una»*. Un elenco scritto una volta (anche
generato una volta e riletto, purché non a runtime): la frase si mostra sempre uguale e non costa
niente. Una generata al momento cambierebbe a ogni riapertura e uscirebbe non verificata proprio
sull'immagine che l'atleta sta per pubblicare.

**Le due cose da non sbagliare**, perché si scoprono tardi:

- **La scelta deve essere stabile** — stesso allenamento, stessa frase: l'indice dal volume
  più l'id dell'allenamento, mai dal momento in cui si guarda.
- **I paragoni devono reggere**: un elefante adulto sta sulle cinque o sei tonnellate. Un'equivalenza
  sbagliata è l'applicazione che dice una cosa falsa con la faccia simpatica. *(Un modo di averlo
  giusto per costruzione: una tabella di oggetti con il loro peso, e la frase composta sul più
  vicino — «sette pianoforti a coda». Da valutare allora, non adesso.)*

E niente paragoni con il peso di persone, né frasi che giudichino chi ha sollevato poco.

**Se non si fa.** Il numero resta giusto e muto.

---

## 14. Sette temi, per l'applicazione e per le foto condivise

**Stato:** chiesto il 23/09 come direzione, non avviato. *«7 temi app, 7 temi wrapper foto, stessi
colori, stessa maschera, cambia solo colore»* — e sono una cosa sola: *«fanno riferimento alla
stessa cosa, temi foto condivise»*.

**L'idea.** Sette temi di colore per l'applicazione, e gli stessi sette per la cartolina da
condividere. Un tema è una tavolozza e nient'altro: la maschera resta quella (marchio, claim, riga
dei numeri, piede, veli), cambiano solo i colori. Chi usa l'applicazione in un tema pubblica foto
dello stesso tema.

**Da dove si parte.** Oggi l'applicazione ha due temi, scuro e chiaro, scritti come variabili CSS
(`data-theme`); la cartolina ha le sue tre scelte di colore, Chiaro, Scuro e Retro80, disegnate su
una tela da `story.js` con colori scritti nello script. Sono due tavolozze che oggi non si
conoscono.

**La cosa da non sbagliare: una sorgente sola.** «Stessi colori» vuol dire che un tema è scritto una
volta, e l'applicazione e la tela lo leggono dallo stesso posto. Due copie, una nel foglio di stile
e una nello script, vanno fuori passo al primo ritocco, e nessuno se ne accorge finché qualcuno non
mette una foto accanto allo schermo. La tela non legge le variabili CSS gratis: il server può
scriverle sul foglio come attributi (come fa già con le stringhe della cartolina), oppure lo script
può leggere lo stile calcolato. Qualunque sia la strada, serve una prova che tenga le due in passo.

**Da decidere prima.**

- **Quali sette**, e se Chiaro, Scuro e Retro80 sono tre di quei sette o una scelta che resta a
  parte. Il gradiente Retro80 è misurato sui PNG del marchio: un tema che cambia i colori del
  marchio vuol dire un marchio tinto, e il marchio approvato ha la sua impronta
  (`TheMaskAlwaysCarriesTheLogoTest`).
- **Se la cartolina parte dal tema dell'applicazione** e si può cambiare lì, o lo segue sempre.
- **Le superfici.** La tessera di domino (`--metal-face`, `--lift-edge`, `--edge-lit`,
  `--shadow-card`) è stata tarata guardandola in due temi, e *«su fondo bianco una rampa che regge
  sul nero diventa un buco»*. Sette temi sono sette controlli a occhio, non uno.

**Se non si fa.** Restano due temi nell'applicazione e tre colori sulla cartolina, che non si
parlano.

---

## 16. Memo per Luca: chiudere lo scan di produzione, e poi rifarlo

**Chiesto così, il 23/09:** *«Production Scan ovviamente deve essere poi sistemato tutto e rifatto lo
Scan, mettilo in future impl come memo da fare per Luca»* - e *«ovviamente aggiornalo nel caso
qualcosa cambi»*.

**Cosa.** Due passi, in quest'ordine:

1. **Correggere tutte le voci ancora aperte di `docs/lavoro/SCAN-PRODUZIONE.md`**, a lotti, come quelle già
   chiuse: un lotto approvato, una prova vista fallire prima, la documentazione nello stesso commit,
   un commit per lotto. Prima la critica, poi le alte, poi il resto. Alcune chiedono una decisione
   prima del codice e non solo il codice: S-002 (la CI rossa e Railway che pubblica lo stesso), S-007
   (il tetto giornaliero), S-008, S-021 (fatto il 19/10).
2. **Rifare lo scan da capo (giro 2)**, su una nuova istantanea del codice: tutte le aree del giro 1,
   più il controllo che ogni voce chiusa sia ancora chiusa - lo stato `VERIFICATO (giro 2)` che il
   registro prevede già. I riferimenti a riga del giro 1 sono sull'istantanea `924325d` e molti si
   sono spostati: si rileggono, non si copiano. **Fatto il 24/09** su `a5fe61b`: il registro ha le
   voci nuove e le riaperture. Il passo dopo, chiesto da Luca lo stesso giorno: correggere su un ramo
   staccato da `main`, senza merge, e rifare lo scan finché un giro è pulito; il merge si decide alla
   fine.

**Lo stato di adesso.** Le righe qui sotto non si scrivono a mano: `TheScanMemoIsCurrentTest` le
ricalcola dal registro e va rossa quando non tornano. Chi chiude una voce dello scan aggiorna queste
due righe nello stesso commit.

<!-- scan-memo:start -->
**Aperte: 29** — CRITICO 0 · ALTO 2 · MEDIO 6 · BASSO 17 · altre 4
**Critiche e alte ancora aperte:** S-002, S-131
<!-- scan-memo:end -->

**Se non si fa.** Il registro invecchia: le voci aperte restano difetti veri in produzione, e uno scan
che nessuno rifà non dice più quali delle chiuse si sono riaperte. La 500 della home di stamattina
(S-001, riaperto per tutti i riquadri da una correzione del giorno stesso) è esattamente quella forma.

## 17. ~~La migrazione a Spring Boot 4 e Spring AI 2~~ — *fatta (18/10)*

**Stato: fatta il 18/10** (Luca: *«Fai la migrazione di Spring adesso»*; `docs/DECISIONI.md` 2026-10-18 (1), scan S-093
`CORRETTO`). Spring Boot 4.1.1 e Spring AI 2.0.1, che corregge la CVE-2026-59318; non la 2.1, ancora in prova. Il client
nostro della Responses API resta (§34). Il resto di questa voce è la storia.

Messa in lista il 24/09: *«migrazione spring in lista»*. Voce dello scan: `docs/lavoro/SCAN-PRODUZIONE.md` S-093.

**Perché serve.** Spring Boot 3.5.16 è l'ultima versione libera della linea 3.5 (`pom.xml`, il commento
sul parent). Spring AI 1.1.8 porta una vulnerabilità nota, CVE-2026-59318, che qui è contenuta - ogni
`@Tool` fallisce chiuso senza un atleta, `EveryToolFailsClosedWithoutAnAthleteTest` - ma non corretta:
la correzione libera è Spring AI 2, che vuole Boot 4 (`docs/DECISIONI.md`, M-9). Il giorno che esce un
avviso di sicurezza su Spring Framework 6.2 o Spring Security 6.5 raggiungibile da qui - il login, il
«mantieni l'accesso» - non ci sarà una 3.5.17 su cui mettere un pin, e Dependabot proporrà il parent
4.0: una migrazione, non un aggiornamento.

**Cosa comporta.** Versioni maggiori di Spring Framework e Spring Security sotto l'applicazione, e con
Spring AI 2 le interfacce del client del modello e degli strumenti del coach. Qualche giorno di lavoro,
più la suite intera, le `*IT` su PostgreSQL vero e un giro dell'interfaccia (skill `controllo-ui`).
Una sessione sola, in un ramo suo: niente altro dentro. La chat ragiona con i suoi strumenti già dal 16/10, con un
client nostro per la Responses API (§34): con Spring AI 2.1 si potrà guardare se il suo prende il posto del nostro.

**Intanto.** Dependabot tiene le patch della stessa linea (S-094), e il `pom.xml` dice perché il parent
è fermo lì.

**Quando si riguarda.** Entro la fine del 2026, o subito se esce un avviso raggiungibile da qui senza
una correzione sulla linea 3.5.

**Se non si fa.** Il giorno dell'avviso la scelta è fra una migrazione d'urgenza e un'esposizione senza
correzione, su dati sanitari.

---

## 18. La documentazione funzionale e tecnica, a 360 gradi

**Stato:** messa in lista il 25/09, da fare **quando il resto è a posto** - chiesto così: *«aggiungi
nel da fare quando sarà tutto a puntino, una dettagliata documentazione funzionale e tecnica»*.

**Cosa sarebbe.** Un manuale di come funziona Myono, per chi arriva nuovo - un socio, uno sviluppatore,
un revisore, un'autorità - scritto per essere capito senza aver letto il codice, e con esempi facili
(un atleta che si registra, carica una corsa, chiede al coach, cancella l'account). Dentro:
- **i flussi**, uno per uno, dall'inizio alla fine: registrazione e consenso, onboarding, importazione
  (`.FIT`, telefono), il piano e la settimana, la seduta in palestra, la nutrizione e il peso,
  il check-up, la cancellazione e l'export;
- **il modello**: cosa gli si manda e perché, le finestre di contesto (quanto entra nel prompt, cosa si
  riassume, cosa si recupera dalla memoria), i controlli del server su domande e risposte, i tetti e
  quanto costa una chiamata;
- **la conservazione dei dati**: per ogni tabella, cosa tiene, per quanto, chi la cancella e quando
  (le pulizie notturne, i file buttati, i registri che scadono);
- **la sicurezza**: chi vede cosa, sessioni e cookie, limiti per rete e per atleta, segreti, CSP;
- **le prestazioni e i costi**: quante query costa una pagina, quanto costa un atleta al mese, dove
  sono le soglie e cosa fare quando si superano;
- **il GDPR**: basi giuridiche, consensi e loro versione, diritti dell'atleta e come si esercitano.

**Come.** Un file per area in `docs/manuale/`, con un indice, e ogni fatto con il puntatore al codice
o alla prova che lo tiene vero: un manuale che dice cose che nessuna prova controlla invecchia in
silenzio, ed è il difetto che ha fatto nascere la regola in cima a `CLAUDE.md`. Non ricopia
`docs/DECISIONI.md` (il perché) né `OPERAZIONI.md` (cosa fa chi gestisce Railway): li cita.

**E dopo.** Si aggiorna **a ogni commit che cambia quello che descrive**, come il resto della
documentazione: la riga va nella tabella «dove va cosa» del `CLAUDE.md` in radice il giorno che il
manuale esiste. La costante del progetto - sicurezza, costi, prestazioni e GDPR - è il filo che lo
tiene insieme.

**Se non si fa.** Il sapere su come funziona l'app resta sparso fra quaranta documenti e un registro
delle decisioni di ventimila righe: chi arriva nuovo lo ricostruisce leggendo il codice, e ogni
domanda di un revisore («per quanto tenete il battito?») costa una ricerca invece di una pagina.

---

## 19. Il contesto del coach: il ritratto dell'atleta, e la prova di qualità

**Stato:** in lista il 25/09. Dall'analisi del contesto del coach Luca ha deciso *«fai 1 e 2 subito,
poi il 3»*: la misura della cache, l'ordine del prompt e gli strumenti che mancavano sono fatti
(`docs/DECISIONI.md`, 25/09 (7) e (8)). Questi sono il 4 e il 5, che l'analisi consigliava di
tenere in lista **finché i numeri del passo 1 non dicono quanto valgono**.

**Passo 4: un ritratto dell'atleta, compresso.** Al massimo 1.500 caratteri, riscritti una volta a
settimana (o dopo una gara) da tutta la sua storia: come risponde ai carichi, i record, le abitudini,
gli infortuni che tornano. Esempio: *«Regge due giorni duri di fila, al terzo il passo cala; il lungo
lo fa la domenica; polpaccio sinistro fragile in salita (marzo e settembre)»*. Entra in ogni prompt:
il coach ricorda mesi di storia pagando mille token. Costo stimato: circa un decimo di centesimo per
atleta a settimana. Passa dagli stessi controlli di ogni risposta del modello, e l'atleta lo vede e lo
corregge, come le note. Da decidere prima di scriverlo: dove si vede, e se entra nell'export.

**Passo 5: una prova di qualità prima di ogni cambio del prompt.** Trenta situazioni vere (l'atleta
infortunato, quello in scarico, quello che non ha segnato niente, la gara domani…) e le loro domande,
fatte girare sul modello vero prima di pubblicare un cambio: pochi centesimi a giro. Oggi un cambio
del prompt si prova solo sui controlli del server, non su come risponde il coach. È anche quello che
serve per decidere cose come l'ordine dei messaggi dopo quello di sistema (DECISIONI, 25/09 (7)).

**Se non si fa.** Il passo 4: il coach vede i dettagli recenti e la storia solo quando chiede uno
strumento, quindi una domanda generica («come sto andando rispetto all'anno scorso?») riceve una
risposta dai soli dati recenti. Il passo 5: ogni cambio del prompt si pubblica senza sapere se le
risposte sono migliorate o peggiorate.

## 20. La sezione «Analitica»

**Stato:** in lista il 25/09, deciso da Davide con la conservazione di passi e sonno (S-188): *«la
sezione "Analitica" va messa in lista come funzionalità nuova»*.

**Cos'è.** Una pagina per le tendenze lunghe, che oggi non hanno un posto: passi e sonno si vedono
come ultime notti e ultimi giorni, e da oggi il sonno ha una media dei dodici mesi in Connessioni. Le
tendenze di un anno - il sonno che cala nelle settimane di carico, i passi che crescono in scarico,
il peso accanto al volume - chiedono una pagina loro.

**Da decidere prima di scriverla.** Cosa mostra, e con quali grafici; se è per tutti o per chi ha
il telefono collegato; se il coach la legge (oggi passi e sonno gli arrivano solo per l'ultima
settimana). **I dati arrivano al più a dodici mesi**: è la conservazione decisa per passi e sonno.

**Se non si fa.** Passi e sonno restano numeri di questa settimana e una media, e le tendenze di un
anno non si vedono da nessuna parte.

## 21. Gli orari consigliati degli allenamenti

**Stato:** in lista il 25/09, deciso da Luca (*«mettilo in lista»*). Le regole sono di Davide:
- corsa e palestra nello stesso giorno: almeno 6 ore fra le due;
- il lungo va in un orario libero lungo almeno la durata prevista più mezz'ora;
- dopo un turno di notte, almeno 8 ore prima di una seduta dura;
- nessuna seduta dura che finisca dopo le 22;
- gli ultimi due valori (le 8 ore e le 22) li può cambiare l'atleta.

**Cosa c'è oggi, e cosa manca.** L'ora di una seduta (`planned_sessions.planned_at`) c'è solo se
l'atleta la scrive a mano: il programma, il coach e il riordino della settimana (`WeekRearranger`) la
lasciano vuota, e ragionano per giorno, non per ora. Il lungo ha la distanza e non la durata. Non
esiste un posto in cui l'atleta dica i suoi orari liberi o i turni di notte: oggi sono solo note a
parole.

**Le due strade.**
- **A, circa mezza giornata:** le regole dove l'ora c'è già. Corsa e palestra a meno di 6 ore nello
  stesso giorno, o una seduta dura che finisce dopo le 22 (ora che l'atleta può cambiare): un avviso
  sulla seduta, e la regola nelle istruzioni del coach. Non copre il turno di notte né la finestra
  del lungo.
- **B, più giorni:** una pagina «I miei orari» con le finestre libere per giorno e i turni di notte;
  l'app propone l'ora di ogni seduta con le quattro regole, e il lungo si colloca per durata stimata
  dal passo più mezz'ora. Sono dati nuovi da conservare, con la loro risposta a «chi cancella e
  quando».

**Se non si fa.** Le regole restano fuori dall'app: un atleta può pianificare palestra alle 18 e
corsa alle 20, o una seduta dura alle 22, senza che niente lo dica.

## 22. I grafici dal telefono: Apple Salute e Health Connect

**Stato:** in lista il 25/09, deciso da Luca: Google e Apple *«devono importare i grafici»*, e poi *«teniamo a mente
Apple e Google»*.

**Fatto il 13/12: tutte le serie** (Luca: *«tutti quei grafici [...] da Salute o da Health Connect»*, da qualunque orologio):
battito, passo, cadenza, potenza, distanza, la dinamica di corsa su iPhone, la quota dal percorso senza le coordinate e la
pendenza calcolata dal server (`readWorkoutSeries`, `docs/DECISIONI.md` 2026-12-13 (5)). Arriva con la versione nuova
dell'app. Resta: la quota su Android (il permesso del percorso è della libreria 1.2) e il percorso con la mappa (§13.2).

**Il battito è fatto (05/12, ramo `battito-da-salute`; Luca: *«Battito e grafici da Salute strada A»*).** I due plugin
leggono il battito di un allenamento come medie di cinque secondi o più, al più 3.600 punti, e solo degli allenamenti che il
server chiede rispondendo ai riepiloghi (senza una serie misurata, i più recenti, tre per lettura); il server lo manda a
`TelemetryIntake` da `POST /api/health/series` (`HealthSeriesService`, `docs/DECISIONI.md` 2026-12-05 (3)). Arriva ai
telefoni con la versione nuova dell'app. **Resta qui**: la potenza e la cadenza secondo per secondo (lo stesso cammino, un
elenco in più nell'invio), e il passo, che vuole il permesso nuovo. Le domande «Da decidere prima» qui sotto hanno avuto la
loro risposta per il battito: 3.600 punti diradati sul telefono, e gli allenamenti dell'ultimo mese che non hanno una serie,
non solo quelli nuovi.

**Da dove viene.** Guardando la corsa di oggi, importata: *«l'attività è di oggi, perché dice
che i grafici non sono disponibili?»*. I grafici si disegnano dai valori secondo per secondo
(`telemetry_samples`), e oggi li scrive solo il caricamento di un file `.FIT` (`FitImportService`).
Il telefono manda totali e medie di ogni allenamento.

**Cosa c'è già.**
- **Android** (`MyonoHealthPlugin.kt`): il permesso di leggere battito, potenza e cadenza (passi e
  pedalata) c'è già, ma per ogni sessione si chiede solo l'aggregato - medie, massimi, totali.
- **iPhone** (`MyonoHealthPlugin.swift`): il permesso per battito, potenza di corsa (iOS 16), potenza
  e cadenza in bici (iOS 17) c'è già, e si leggono solo le statistiche dell'allenamento.
- **Il server** (`HealthWorkoutService`) salva il riepilogo. I grafici leggono `telemetry_samples`,
  la stessa tabella dei `.FIT`, tenuta 13 mesi (V5).

**Cosa c'è già, dal 25/09: la porta sul server.** Ogni serie entra da `TelemetryIntake` - il `.FIT`
ci passa già - con le stesse regole per tutti: dentro all'allenamento, al più 3.600 punti,
niente valori impossibili, una serie sola per allenamento (vince la prima fonte arrivata), e solo la
dinamica dell'allenamento: `ParsedSample` non ha la posizione né niente della persona. Il telefono
dovrà solo arrivarci.

**Cosa serve.**
- Nei due plugin, leggere le serie dentro l'intervallo di ogni allenamento e non solo l'aggregato, e
  mandarle al server. I lap fanno già questa strada dal 25/09 (`docs/DECISIONI.md`, 2026-09-25 (26)):
  stesso plugin, stessa app nuova, e lo stesso codice nativo da compilare prima.
- Il passo vuole un permesso nuovo, la velocità (`SpeedRecord` su Android, `runningSpeed` su iPhone da
  iOS 16): l'atleta rivede la schermata dei permessi.
- Sul server, un invio nuovo con i campioni di un allenamento, controllato come ogni input che
  arriva dal telefono, che li passa a `TelemetryIntake`. **Una richiesta sua**: quella dei riepiloghi
  è limitata a 64 KiB (decisione del 19/09), e un'ora al secondo non ci sta - un allenamento per
  richiesta, diradato già sul telefono. I doppioni con un `.FIT` li evita la porta.
- Una versione nuova dell'app su Play Store e App Store (con la revisione di Apple), e le prove del
  protocollo in `mobile/tests`.

**Lasciato fuori, di proposito.**
- **La quota**: dal telefono vorrebbe il percorso GPS (`ExerciseRoute`, `HKWorkoutRoute`), cioè la
  posizione - il motivo per cui i `.FIT` si buttano dopo l'import (§13.3) e la mappa è ferma (§13.2).

**Da decidere prima.** Quanti punti per allenamento: un'ora al secondo sono 3.600 righe, e i grafici
ne disegnano al più 1.200 (`TelemetryQueryService.MAX_POINTS`), quindi il telefono può mandarne meno.
E se leggere anche gli allenamenti già importati o solo quelli nuovi.

**Se non si fa.** Chi si allena con l'orologio collegato al telefono vede i grafici
solo caricando a mano il `.FIT`.

---

## 23. L'applicazione più da telefono: il mock completo, dalla proposta C

**Stato:** in corso dal 25/09: **il primo taglio, la pagina C, è fatto** (sotto), **il secondo, la
home, il 26/09** (sotto anche lui), **il terzo, l'agenda, lo stesso giorno** (sotto), **e la prima metà
del quarto, le schede (4a), lo stesso giorno** (sotto), **e la seconda metà, il tracker (4b), lo stesso
giorno** (sotto: prima i difetti, poi il ridisegno), **e il quinto, lo storico e le attività, lo stesso
giorno** (sotto, anche lui in due passi), **e il sesto, corpo e cibo, lo stesso giorno** (sotto, in due
passi), **e il settimo, check-up e coach, lo stesso giorno** (sotto, in due passi: DECISIONI 2026-09-26 (12) e
(13)), **con le correzioni dopo le quattro verifiche il 27/09** («Dopo le verifiche» in tutte e due). **I tagli 1-7
sono su `main` e in produzione dal 27/09** (Luca, 27/09: *«quando hai finito 7 fai merge»*; `ced9c9d`, deploy
`870b221d` SUCCESS). **L'ottavo, storico e record, è fatto il 27/09 sul ramo** (sotto, in due passi: DECISIONI
2026-09-27 (1) e (2)), con il metodo semplice; le verifiche indipendenti vengono dopo. **Il nono, l'account, è fatto
il 27/09 sul ramo** (sotto, in due passi: DECISIONI 2026-09-27 (3) e (4)), con il metodo semplice anche lui; il 10
(l'ingresso) con il metodo completo (PIANO): **fatto il 27/09 sul ramo**, i difetti e il ridisegno (DECISIONI
2026-09-27 (5) e (6)); le sue verifiche vengono dopo. **L'8 e il 9 sono su `main` e in produzione dal 27/09** (Luca: *«Ok
porta in main»*, *«8 e 9»*; `d17a35b`, deploy `138a0b2f` SUCCESS); il 10 resta sul ramo finché Luca non lo dice (*«punto 10 no»*). **Su `main` e in produzione dal
27/09 anche** lo stile di bottoni e riquadri, il monitor del cibo sulla home con «Registra un pasto» e la carta
«Ultima sessione» (DECISIONI 2026-09-27 (7), (8), (9); Luca: *«Carta e monitor push su main»*; `216508c`, deploy
`3e44b35b` SUCCESS).

**Aspettano una decisione di Luca (riepilogo del 27/09).** Chiesto così: *«le cose che aspettano una mia decisione
mettile in da fare»*. Ognuna ha la sua voce più sotto, con il perché e il «se non si fa»; qui c'è l'elenco, perché
sparse in quaranta voci non si vedono.
- **Per quanto si tengono le copie di sicurezza del database**, da scrivere nel foglio di «Elimina l'account» e
  nell'informativa §7 (sotto, «In lista dopo le verifiche dell'account»).
- **T9-D11, la copia dei dati**: per email com'è oggi, o un modulo nell'app (una funzione nuova).
- **Le tre query in lettura del taglio 8** (i record scritti due volte, i nuoti salvati come 0,15 m, i risultati di
  oltre 24 ore: §13, riga «§23, taglio 8»), e dopo di loro se cancellare i doppioni e mettere l'indice unico.
- ~~**Lo stile di bottoni e riquadri** (DECISIONI 2026-09-27 (7))~~: **chiuse tutte**, da Luca il 27/09:
  - ~~l'allenamento in corso e la carta dell'esercizio nel costruttore si premono ma sono disegnati come
    riquadri: diventano bottoni?~~ *«Anche allenamento e carta esercizio 4px»* - sono bottoni, da quattro come
    tutti (DECISIONI 2026-09-27 (7), «Gli spessori»);
  - ~~il pannello del giorno sotto la settimana: di metallo come le carte?~~ *«Pannelli del giorno velato di
    metallo»* - metallo con la velatura dell'accento sopra, fianco da due (DECISIONI 2026-09-27 (7), «Le carte
    di nuovo metalliche»);
  - ~~pastiglie di scelta e «‹ Precedente / Successiva ›» restano piatti?~~ *«pastiglie con bordo 2px, presente
    e successiva piatti»* - le pastiglie hanno il fianco da due, i passi restano piatti; e *«carta esercizio
    aperta con faccia piatta»* (stessa parte);
  - ~~il «?» delle testate e le frecce delle settimane su una tessera?~~ *«? e frecce senza tessera»* - restano
    come sono (DECISIONI 2026-09-27 (7), «Gli spessori»).
  E le carte hanno di nuovo la luce del metallo: *«le schede contenenti informazioni prima avevano effetto
  metallico ora sono piatte, adeguare sennò i bottoni ora risultano fuori luogo»* (stessa parte).
- **Con Davide**: quello che il coach ha ricavato dai dati importati, che resta dopo «Elimina i dati importati» (sotto, stesso
  elenco). Le «limitazioni» dell'iscrizione se ne vanno con «Ricomincia da zero» dal 25/12.
- **Le decisioni dell'ingresso (taglio 10)**, sul ramo (sotto, «In lista dopo i difetti dell'ingresso»):
  - **i valori ×10 già salvati dalla configurazione** («39,5» kg salvato 395, «12,5» km 125): correggerli a mano o
    chiederli all'atleta; le query in lettura sono in `OPERAZIONI.md` §1.1, non eseguite. La soglia dei km è di **Davide**;
  - **una guardia nel server sulle note doppie** (senza script un doppio tocco le salva e le paga due volte);
  - **«Esci» durante la configurazione** (T10-D22): oggi finché le due domande obbligatorie sono aperte non si esce
    dall'account;
  - **S-238 dello scan, la parte che resta**: dal 02/10 una pagina pubblica con un cookie morto lo cancella e non apre
    una sessione; restano i `POST` senza cookie (una sessione ciascuno) e un `POST` da un altro sito che forse chiude la
    sessione di un'atleta, da provare in un browser;
  - **T10-D20, le note oltre la decima**: tornano nella casella con la frase del tetto; il numero dieci è di **Davide**;
  - **R16**: la prova sullo stato premuto dei bottoni, che `Cascade` non sa leggere (`:active`).
- **Dallo scan, giro 10 (03/10)**, cose che si fanno solo dalle console o che sono decisioni (le voci in
  `docs/lavoro/SCAN-PRODUZIONE.md`):
  - **S-239, i crediti del fornitore del modello**: finiti il 01/10 per qualche ora, coach spento per tutti. **Deciso da
    Luca il 03/10: *«assolutamente nessuna ricarica automatica ma soglia di avviso»***. Il credito prepagato resta il
    tetto della spesa; da fare: una soglia d'avviso sulla console del fornitore (un'email a Luca quando il credito scende
    sotto la cifra che sceglie), e nel codice riconoscere «crediti finiti» (parte del lotto 2, fermo). *Se non si fa:* il
    giorno che il credito finisce il coach si spegne per tutti senza che nessuno lo sappia, come il 01/10;
  - **S-002, «Wait for CI»**: la CI è di nuovo verde dal 02/10, si può riaccendere su Railway;
  - **S-249, Dependabot**: accendere gli avvisi di sicurezza su GitHub (`OPERAZIONI.md` §6.3bis) e chiudere o unire le
    cinque richieste ferme dal 20/09;
  - ~~**S-243, `SUPPORT_EMAIL`** da impostare su Railway~~: **impostata da Luca il 03/10**; **S-246**, l'informativa che non nomina gli orari; ~~**S-266**, la
    pagina di prova della vibrazione da togliere o tenere~~: **tolta nel lotto 1b (10/10)**;
  - ~~**il lotto 2** (il costo del modello)~~: il tetto in token per atleta **fatto il 23/10** (500.000), e il fusibile
    **resta a 10 milioni** (Luca, 23/10), da alzare quando gli attivi si avvicinano a 40.
- **Le domande dei tagli** (S5-D, S6-D, T7-D, S8-D, T9-D, T10-D) hanno già il loro default,
  preso senza fermarsi: vale finché Luca non dice altro.

**Difetti di produzione corretti sul ramo, in produzione dal 27/09** (Luca, 26/09: *«no per ora
non portare su main»*; 27/09: *«quando hai finito 7 fai merge»*; su `main` con i tagli 1-7, deploy `870b221d`): la spunta di una serie persa se si tocca subito dopo aver scritto il carico
(DECISIONI 2026-09-26 (7)); «62,5» che diventa 625 nei carichi e «1,5» che diventa 15 nel recupero
(5), (7); «62,5» che diventa 625 nel peso e nel peso target, e «12,5» km che diventano 125 (10); il pasto
della scheda alimentare perso fra due modifiche nello stesso istante (10); un carico cancellato da un valore
sbagliato, nel tracker (5) e nel foglio della scheda (4);
«Chiedi al coach» pagato su una seduta già chiusa (5); «Esegui» su una scheda vuota (4); «Rimuovi
esercizio» che raddoppia la pagina (5); il tempo effettivo che porta alla pagina «non trovata» (8); la
domanda della chat rifiutata al tetto che spariva, e quella scritta durante l'attesa; «Sì» su una proposta
scaduta che pagava il modello; «Nuova conversazione» che riapriva l'ultima; la nota rifiutata che perdeva il
testo; il check-up che rileggeva e ripagava le stesse parole (12); dopo le verifiche del 7 (27/09), «Salva» su una
nota non cambiata o d'altri che pagava un embedding e una domanda, la didascalia di una foto senza tetto, la foto
senza testo che pagava una lettura delle note (12), e la carta «Nuove note» della home (13).
**In produzione dal 27/09 anche quelli del taglio 8** (`d17a35b`, deploy `138a0b2f`; DECISIONI 2026-09-27 (1)): il «+» dei record che salvava un
nuoto da 1500 m come 0,15 m e perdeva un carico con i decimali, il risultato di una gara cancellato da un numero
illeggibile, «1.0» nelle ore della durata che era una pagina 404, i due doppi tocchi che erano una pagina d'errore;
dopo le verifiche (DECISIONI 2026-09-27 (2)), il doppio tocco su «Salva» del «+» dei record e degli infortuni che
scriveva due righe anche con lo script.
**E quelli del taglio 9** (DECISIONI 2026-09-27 (3)): il consenso ai dati della salute ritirato che una pagina
rimasta aperta ridava, «Elimina i dati importati» che senza script non faceva niente e mancava a chi aveva dati
senza un consenso al testo di oggi, la cancellazione del telefono fatta a metà, un `.FIT` a metà che sopravviveva
a «Ricomincia da zero», la seconda cancellazione dell'account su «Non trovato» o su un 500, il gettone CSRF
rifiutato su «Non trovato», le pagine d'errore senza l'aspetto dell'atleta, la virgola del profilo, i rifiuti del
profilo fuori schermo, le frasi false davanti al reset e all'eliminazione dell'account.
**Sul ramo, e non ancora su `main`, quelli del taglio 10** (DECISIONI 2026-09-27 (5)): la registrazione con il gettone scaduto che finiva
sull'accesso e perdeva tutto, l'indirizzo perso a ogni accesso sbagliato, il sospeso che leggeva di aspettare, tre
errori di battitura che chiudevano la registrazione della rete per un'ora, i sedici anni muti nella configurazione e
contati nel fuso della macchina, la virgola della configurazione («39,5» kg salvato 395), i campi che fermavano
«Avanti» senza una parola dentro un'area chiusa, «Analizza» lanciato da Invio, le note rifiutate che sparivano, le
frasi false dell'ingresso, «I tuoi dati» che dalle pagine anonime portava all'accesso, «Account eliminato» che sfumava.
Se non si fa: quelli del 10 restano in produzione finché Luca non porta il 10 su `main`. In lista il 25/09 con la
direzione scelta; il via con i default del piano lo stesso giorno. Luca, sui tre
mock della pagina «Gare, eventi e obiettivi»: *«tieniti in memoria questa attività perché il mock C
mi piace molto»*, e subito dopo il mock di tutta l'applicazione, *«più user friendly, gradevole
all'occhio, meno esperienza gestionale ma più esperienza mobile»*.

**Cos'è la proposta C.** La pagina mostra solo quello che c'è - le gare, i piani - e un bottone solo,
«Fissa una gara o un evento». Il modulo si apre nel foglio dal basso che l'app ha già (quello del
check-up), **a tre passi** - cosa e quando, il programma, da dove parti - con «Avanti» fermo in
fondo. Rientro, intervento e altro finiscono al primo passo con «Fissa la data». Sostituisce anche il
foglio «Aggiungi una gara, evento o obiettivo», quindi di moduli per una data ne resta uno.

**Il mock completo** è in `docs/lavoro/mock-mobile/`: le regole del disegno e cosa si tiene e cosa
si cambia nel `README.md`, ogni schermata in `SCHERMATE.md`, le immagini in `img/`. Com'erano le
pagine prima è fotografato in `docs/archivio/2026-09-25-pagine-prima-del-mock.md`, e il loro codice
è il commit `fececa7` di `main`.

**Il piano di lavoro** è [`mock-mobile/PIANO.md`](mock-mobile/PIANO.md) (25/09): il ramo staccato da `main`, l'ordine dei tagli, i default decisi. Luca, 25/09: *«vanno bene i default, procedi con la home dopo»*.

**Come si farebbe.** Una pagina alla volta, non tutto insieme: ogni pagina è un commit con la sua
prova e il suo controllo a occhio nei due temi (skill `controllo-ui`), perché riscrivere trenta
template in un colpo vuol dire non sapere più quale ha rotto cosa. Si parte dalla C (la pagina già
scelta), poi le regole del kit entrano in `app.css` e in `src/main/resources/CLAUDE.md`, poi la home,
che è la pagina dove il guadagno si vede di più (da circa 4.800 punti di altezza a circa 1.800).

**Da decidere prima.** L'ordine è deciso: la home dopo la C (`mock-mobile/PIANO.md`). Restano:
- ~~**Il menu**: pagina di riquadri, come nel mock, o cassetto laterale con gli stessi gruppi.~~ **Deciso da Luca il
  27/09**, «Menù laterale usa i blocchi, ok»: il cassetto laterale con i gruppi del mock (T9-D1, sotto).
- ~~**Cosa si toglie dalla home**~~: con il taglio 2 non si toglie niente e non si piega niente di
  nuovo (sotto). Il monitor nutrizionale è passato a `/diet` con il taglio 6 (26/09), e sulla home
  resta una porta; volume e sette giorni restano finché la loro pagina non c'è.
- **Le funzioni nuove** che il mock disegna (segnate «Nuovo» in `SCHERMATE.md`): una per una, e
  nessuna di rimbalzo con il ridisegno.
- **«Termina allenamento» in basso** nel tracker, contro lo spostamento in alto chiesto da Davide: il
  mock lo rende possibile mettendo il recupero dentro l'esercizio. Si decide con lui. (Il 4b ha preso il
  default: «Termina» resta in alto e il recupero sopra la barra; è D2 sotto.)

**Se non si fa.** L'applicazione resta com'è: funziona, ma ogni pagina si apre con un paragrafo di
istruzioni, i moduli stanno dentro le pagine, e la home si scorre per quindici riquadri.

**Primo taglio, fatto il 25/09: «Gare, eventi e obiettivi».** La pagina `/programma` mostra e il
foglio modifica: il titolo con una riga, un comando «Fissa una gara o un evento», il foglio a tre
passi (`fragments/athlete-events :: eventSheet`) con due indirizzi (`/events` e `/programma/apri`,
stessi nomi dei campi), la carta delle gare come prima, i piani come righe con la X. Il perché e i
compromessi sono in `docs/DECISIONI.md`, 2026-09-25 (28). Con i default del piano: «Salva la data»
come secondo comando, il comando nel flusso e non fisso sopra la barra, la X sulla riga del piano
(non «Elimina» nel foglio), la data in sola lettura arrivando da una gara, il riepilogo senza
articolo, home e storico con le loro parole di oggi.

**Chiuso nella verifica del primo taglio (26/09):** il limite di frequenza su `/programma/apri`, che
ora conta nel secchio di `/events` (prima un rientro mandato lì scriveva la data senza nessun limite);
il 500 aprendo un secondo blocco con uno già aperto; il giorno di una gara già segnata, che il server
ora rilegge dalla riga. Il perché in `docs/DECISIONI.md`, 2026-09-25 (28).

**In lista dopo il primo taglio**, ognuna con il perché e cosa succede se non si fa:
- **I valori scritti non tornano dopo un rifiuto.** Il foglio si riapre al passo giusto con la frase,
  ma i campi sono vuoti (o al ripiego): nome, giorni no, passo. *Se non si fa:* chi sbaglia la data
  al passo 3 riscrive tutto.
- **I dettagli su una riga riusata.** «Costruisci» passa da `markOnce`, che una gara con lo stesso
  giorno e lo stesso nome la riusa com'è: disciplina, ora, durata e nota scritte nella piega non
  arrivano. *Se non si fa:* si correggono dalla penna della riga, a mano.
- ~~**Gli errori di correzione e di risultato aprono il foglio d'aggiunta.**~~ **Chiusa il 24/10** (sotto). `eventError` lo usano
  anche la correzione di una gara e il risultato (solo in casi rari: un nome di soli spazi, una gara
  che non c'è più), e riapre il foglio «Fissa una gara» al passo 1 con quella frase. *Se non si fa:*
  in quei due casi la frase giusta compare nel foglio sbagliato; toccarli cambia anche la home.
  **Chiusa a metà il 27/09 (taglio 8, D1):** il risultato respinto torna nel foglio di quella gara sullo
  storico e nella sua piega su `/programma`, con i valori; la correzione respinta dallo storico nel foglio della
  gara; una gara che non c'è più lo dice sotto la testata, sulle due pagine. **Il 24/10 anche la correzione respinta
  su `/programma`**: la correzione ora è un foglio dal basso, e il rifiuto torna lì con la frase (`docs/DECISIONI.md`,
  2026-10-24 (19)). Resta che i campi tornano con i valori salvati, non con quelli scritti, come sullo storico.
- **«Preparala» con un blocco aperto.** L'offerta compare anche a chi ha già un programma in corso, e
  porta a una pagina dove il foglio non ha i passi del programma. *Se non si fa:* un tocco che non
  porta dove promette.
- ~~**Le parole dello storico.**~~ Chiusa il 27/09 (taglio 8): lo storico gare dice «Fissa una gara o un
  evento», come la home e `/programma`. DECISIONI 2026-09-27 (2).
- ~~**La riga di un piano, a 360 e anche a 390 punti.**~~ Fatto il 25/09 come nel mock (Luca: *«ok
  come nel mock»*): la data e il conto nella riga piccola, lo stato a destra. DECISIONI 2026-09-25
  (28), in fondo.

**Secondo taglio, fatto il 26/09: la home.** L'ordine del mock 01 dove le richieste scritte non dicono
altro: la data e il saluto come testata; l'anello in una carta con accanto cosa misura, lo stato e la
pastiglia del check-up, sotto l'allenamento in corso e poi il coach con il suo campo; «I tuoi
numeri»; «Oggi» (il check-up, «Com'è andata?»); la settimana, con sotto la prossima data e «+ altre
N»; e in fondo tutto come prima. La riga di una gara è la stessa su `/programma`. Il perché, le misure
e i compromessi in `docs/DECISIONI.md`, 2026-09-26 (2), con le correzioni dopo le quattro verifiche
(«Dopo le verifiche»: la prossima data tornata sotto la settimana, la riga a 360 punti, i bersagli,
la gara di oggi finita); il percorso del polling che rinfrescava l'anello, morto, tolto a parte
(2026-09-26 (1)).

**In lista dopo il secondo taglio**, ognuna con il perché e cosa succede se non si fa:
- ~~**Il flash della nutrizione, senza script.**~~ Corretto il 26/09 con i difetti del taglio 6
  (DECISIONI 2026-09-26 (10)): `putOn` non scrive più sopra quello che il flash ha messo, e un rifiuto
  della carta torna com'era scritto, nella sua piega.
- **Le frecce della settimana: senza script tornano in cima, e il bersaglio è 24×22.**
  `/dashboard?week=N` non ha l'ancora `#next`, e la settimana adesso sta sotto l'anello, i numeri e
  «Oggi»; e le due frecce sono segni da 24 punti, sotto la misura di un dito (verifiche del 26/09).
  C'erano già prima del taglio. *Se non si fa:* senza script ogni freccia fa scorrere di nuovo fino
  alla carta, e col dito la freccia si manca.
- **Tre classi per lo stato nell'accento** (`programme-plan-now`, `history-open`, e `injury-open` che
  è nell'avviso): la home non ne ha aggiunta una quarta (decisione 12). Unirle vuol dire prima dire
  che cosa significa l'accento sullo stato di una riga («in corso»? «chiede un gesto»?), per la regola
  «uno stato non risponde a due domande». *Se non si fa:* tre nomi per un colore.
- **Quello che il mock 01 propone e che la home non fa** - «Nuovo» o contro una richiesta scritta,
  ognuno da decidere per conto suo: **il peso e le calorie** fra i numeri (Luca; il peso è una lettura
  nuova, le calorie arrivano con il taglio 6); **la seduta di oggi in «Oggi»** (Luca; oggi la dice il
  riquadro del giorno, con le ripetute e la nota); **il coach in una carta sua** dopo i numeri (Luca;
  oggi «un coach, un posto, in alto»); **l'allenamento in corso sopra l'anello** (Davide; oggi sta
  dentro alla carta dell'anello, subito sotto il disegno); **la prossima data in «Oggi»** (il mock;
  dopo le verifiche è tornata sotto la settimana per due frasi di Luca: *«elimina il commento sotto
  al calendario e sostituiscilo col reminder del prossimo evento salvato»*, *«il reminder dell'evento
  sotto la settimana»*; se Luca la vuole in «Oggi» si sposta il frammento, `week-strip :: nextDates`);
  **i sette giorni piegati** (Davide li ha voluti aperti); **l'avviso del profilo con la X** e il
  comando in coda alla frase (Luca: oggi gli avvisi restano finché la cosa non è fatta); **la
  correzione di una gara in un foglio dal basso** invece che sotto la riga; **la penna o la «›» al
  posto di «Modifica»** sulla riga di una gara (dopo le verifiche «Modifica» sta in coda alla riga
  piccola, e il nome ha 186 punti a 360). *Se non si fa:* la home resta quella del 26/09, che fa tutto
  quello che faceva prima.
- ~~**`/check-up` senza script, arrivando dal menu.**~~ Corretto dopo le verifiche del 26/09: «Inizia
  il check-up» è un collegamento a `?compila=true`, e un salvataggio respinto torna con il foglio
  aperto. DECISIONI 2026-09-26 (2), «Dopo le verifiche».

**In lista dopo le verifiche del secondo taglio (26/09)**, ognuna con il perché e cosa succede se non
si fa. Le correzioni fatte sono in DECISIONI 2026-09-26 (2), «Dopo le verifiche»; queste no:
- ~~**L'errore htmx in console sulla home.**~~ Chiuso con il taglio 6 (26/09, DECISIONI 2026-09-26 (11)):
  il monitor non è più sulla home, e su `/diet` ogni modulo spegne i suoi bottoni (`find .meal-log-save,
  find .meal-analyse`, `find .checkin-submit`, `this`); nessun errore in console, con e senza pasti.
- **La disciplina `TRAINING` letta come vuota nel modulo di modifica.** «Hyrox Milano» nei dati di
  prova ha `TRAINING`, che non è fra le scelte del modulo: il menu dice «Nessuna in particolare», e
  salvare senza toccarlo la cambierebbe. *Se non si fa:* correggendo il nome di una gara si perde la
  disciplina, in silenzio.
- **`/dashboard?week=abc` risponde 404.** Un parametro illeggibile dovrebbe riportare alla settimana
  di oggi. *Se non si fa:* un indirizzo sbagliato a mano è una pagina d'errore invece della home.
- **I comandi morti senza script.** Sulla home «+ Inserisci attività manualmente» e «Condividi questo
  allenamento», su `/programma` la riga di un piano: senza script non fanno niente. (Lo storico di gare,
  infortuni e record risponde senza script dal 27/09, taglio 8, D3.) *Se non si fa:*
  chi non ha lo script vede comandi che non rispondono (le porte del check-up, invece, adesso
  rispondono).
- **La X senza script cancella senza chiedere.** La conferma è quella dell'applicazione, fatta dallo
  script (`data-confirm`); senza, la data si toglie al primo tocco. Vale per tutta l'app. *Se non si
  fa:* senza script una data tolta per sbaglio si riscrive a mano.
- **`AthleteResultService.record` accetta un risultato per una gara futura.** La pagina non lo offre
  più prima della fine della gara, ma una POST scritta a mano sì: la regola va nel server (rifiutare
  le gare che non sono ancora finite). Riguarda solo i dati dell'atleta stesso. *Se non si fa:* un
  risultato scritto prima della gara resta, e il coach lo legge come vero.
- **I tre avvisi in cima spingono giù la home.** Con i tre avvisi del profilo, l'anello comincia a
  553 punti e l'allenamento in corso finisce a 830, sotto il primo schermo. È la pila degli avvisi
  (decisione 9: in questo taglio non si tocca). *Se non si fa:* chi ha tre cose da completare vede
  l'anello a metà schermo.
- ~~**Lo spazio nel foglio del check-up** fra il suggerimento e la scala 1-5 di ogni voce, circa 45
  punti.~~ Chiusa con il taglio 7 (26/09): era il margine delle etichette della casa sulle scelte, tolto; ora 26
  punti, misurato a 390 il 27/09 (DECISIONI 2026-09-26 (13)).
- **Due gettoni che non esistono e due regole del programma nel secondo colore nudo.** `var(--card2)`
  e `var(--txt)` (app.css, fuori dalla home) valgono `inherit`, come valeva `--muted`;
  `EveryVarHasItsTokenTest` li tiene in un elenco che può solo accorciarsi. E
  `.programme-chip[data-phase="deload"]` e un anello di `/programma` sono in `--accent-2` nudo, bianco
  su bianco con volt nel chiaro. *Se non si fa:* un colore che non è quello scritto, e un'etichetta
  che con volt nel chiaro non si legge.

**Terzo taglio, fatto il 26/09: l'agenda.** `/planned` come la schermata 03 dove le richieste scritte
non dicono altro: la testata con una riga, la settimana di prima (piega, promemoria, frecce da 44, il
`+` su ogni giorno), la scheda di una seduta ridisegnata come il foglio 03b **ma rimasta un pannello**
sotto la settimana (il cerchio acceso e «sposta l'icona» la vogliono viva), gli allenamenti
registrati come righe con la X, le righe dei piani, delle abitudini (il cui foglio ora si apre anche
senza script) e di «Chiedi una settimana», il mese, «Fuori da questa settimana» come righe. Su
`/programmazione` il modulo lungo è il foglio «Nuova seduta» a due passi (04), dove portano il `+` e il
mese. Il perché, le misure e i compromessi in `docs/DECISIONI.md`, 2026-09-26 (3).

**In lista dopo il terzo taglio**, ognuna con il perché e cosa succede se non si fa:
- **Le domande del taglio per Luca** (default presi senza fermarsi): **il nome «Agenda»** al posto di
  «Attività programmate» (`planned.heading`, `planned.title`, `nav.agenda`, il cassetto); **il foglio
  «Nuova seduta» anche sull'agenda**, come nel mock, contro la divisione chiesta il 14/09; **«Le
  sedute»**, l'elenco della settimana sotto la griglia (da chiedere anche a Davide, che l'ha chiamato
  «un casino»); **«3 di 5 sedute fatte»** sotto il titolo e **«31 di 50 km»**; **il passo** nella
  scheda della seduta e sulle righe; **«Elimina» in rosso in fondo** e «Modifica» nella fila; **i
  giorni passati fra le pastiglie**. *Se non si fa:* l'agenda resta quella del 26/09, che fa tutto
  quello che faceva prima.
- **Le pastiglie del foglio «Nuova seduta» sono i giorni di questa settimana**, anche arrivando dal
  `+` di una settimana più avanti: il giorno è scelto nel campo data, e nessuna pastiglia è accesa.
  Mostrare la settimana del giorno arrivato vuol dire contare la settimana in Java. *Se non si fa:*
  arrivando dalla settimana prossima le pastiglie parlano di un'altra settimana.
- **Le frecce della home** restano 24×22 (in lista sopra): l'agenda ha le sue a 44, la home no.
  *Se non si fa:* sulla home le frecce della settimana si prendono di sbieco, e un tocco a due punti
  dal disegno va a vuoto.
- ~~**Due strade per togliere dall'indirizzo il parametro di un foglio aperto**~~: chiusa con il taglio 7 (26/09):
  `checkin.js` non toglie più `?compila` per conto suo, e la strada è una sola, quella generica
  (`data-sheet-autoopen-drop`, app.js). DECISIONI 2026-09-26 (13).
- **Una seduta di un giorno passato di questa settimana, aperta dalla home, non apre niente.** La
  griglia disegna il consuntivo (nessun cerchio, nessun pannello), e l'elenco fuori settimana esclude
  la settimana di oggi. C'era già prima. *Se non si fa:* dalla home «modifica, elimina o sposta» su
  una seduta di ieri arriva all'agenda senza la seduta aperta.
- **La X di un allenamento registrato torna alla settimana di oggi**: `back=/planned` perde
  `settimana` e `mese` (è un elenco chiuso in `ActivityController`). *Se non si fa:* eliminando da una
  settimana sfogliata si torna alla settimana di oggi.
- ~~**`intake` e `load` si leggono anche su `/planned`**, che non li usa (`load` serve a
  `/programmazione`): è lo «da decidere» di SCAN-PRODUZIONE. *Se non si fa:* due letture in più per
  pagina.~~ *Risolto il 09/10 con L7: le due letture sono andate con la pagina della settimana proposta.*
- **Il cerchio di una seduta resta 30×30 e il `+` 39×42** a 360 punti: la colonna è larga 40, e un
  cerchio più grande allargherebbe la zona in cui la pagina non scorre. *Se non si fa:* il cerchio si
  prende come adesso.

**In lista dopo le verifiche del terzo taglio** (26/09; le correzioni fatte sono in DECISIONI
2026-09-26 (3), «Dopo le verifiche»):
- **Cambiare settimana con uno spostamento non salvato lo perde senza chiedere.** Trascinata una seduta
  (la barra «Non salvato» c'è), la freccia della settimana porta via la pagina e lo spostamento. C'era
  già prima del taglio. La correzione è una domanda prima di lasciare la pagina, o le frecce che
  salvano. *Se non si fa:* chi sposta due sedute e poi guarda la settimana dopo ricomincia da capo.
- **Senza script il cerchio della seduta aperta non si accende.** L'evidenziazione la fa `app.js`
  (`is-editing`): il radio sta sotto la griglia e nessun selettore CSS guarda all'indietro. Si potrebbe
  con `:has()` sulla pagina. *Se non si fa:* senza script, con due corse lo stesso giorno, il pannello
  dice il giorno e l'ora ma non quale dei due cerchi.
- **Aprendo un pannello la pagina non scorre ai comandi**: a 390 punti Sposta, Salta ed Elimina finiscono
  sotto la barra in basso, e si scorre a mano (anche arrivando dalla home). Farla scorrere da sola è
  la pagina che si muove sotto il dito, la cosa che il ripristino della posizione ha imparato a non
  fare: da decidere guardandola. *Se non si fa:* un gesto in più per arrivare ai comandi.
- **Le righe alte 67,2 e 66 punti**: quelle con la X (registrati, fuori settimana) e quelle dei
  collegamenti. La regola vuole tutte le righe alte uguale. *Se non si fa:* due elenchi, uno sopra
  l'altro, a scalini di un punto.
- **Sfogliando, le sedute di questa settimana si vedono solo nel mese**: su +1 e -1 la griglia mostra
  un'altra settimana e l'elenco fuori settimana esclude quella di oggi, e il titolo «Fuori da questa
  settimana» si legge come «fuori dalla settimana mostrata». *Se non si fa:* dalla settimana prossima,
  domani non è da nessuna parte fuori dal calendario del mese.
- **I fogli aperti dal server su `/programma`** non seguono ancora la regola di
  `src/main/resources/CLAUDE.md` (la X-collegamento senza script, `data-sheet-autoopen-drop`,
  `openSheet`): `fragments/athlete-events.html` (`?aggiungi`, `?evento`). Il foglio del check-up (`?compila`) la
  segue dal taglio 7 (26/09), e `checkin.js` non toglie più il parametro per conto suo. *Se non si fa:* senza
  script quei fogli arrivati aperti non si chiudono dalla X, e ricaricando `/programma?aggiungi` si riaprono.
- **Il giorno d'arrivo del trascinamento, con volt nel chiaro**, ha il bordo e la tinta dell'accento
  come il giorno di oggi (prima era `--tiffany` per tutti): sul bianco il volt è pallido, e la seduta
  presa resta un quadrato trasparente sopra la sagoma del giorno. *Se non si fa:* nel chiaro con volt
  il giorno sotto il dito si vede poco.

**Quarto taglio, seconda metà (4b), il tracker: prima i difetti, fatti il 26/09.** Prima del ridisegno,
i difetti che perdevano dati o rompevano la pagina, ognuno riprodotto sull'app di prova e corretto
(`docs/DECISIONI.md`, 2026-09-26 (5)): un carico che diventava NULL uscendo dalle ripetizioni (e la
premessa falsa di S-159), la virgola che faceva 625 di 62,5, un recupero da 20 s che fermava la spunta, il
recupero che partiva su una spunta rifiutata e continuava dopo «Termina», una seduta chiusa o sparita
sotto la pagina, «Rimuovi esercizio» che raddoppiava la pagina, la data e la durata respinte, il rifiuto
del coach che non si vedeva, la domanda di fine seduta senza la scheda.

**E il ridisegno, fatto lo stesso giorno** (`docs/DECISIONI.md`, 2026-09-26 (6)): `/sessions/{id}` come le
schermate 11 e 10 dove le richieste scritte non dicono altro. La testata con l'occhiello, il nome una
volta, il tempo grande, «3 / 15 serie» e la barra, in corso e finita; il disco con il numero su ogni
esercizio e nel riepilogo (1..N di seguito, D8); la carta «La seduta», con «Elimina» in fondo a seduta
finita; il riepilogo come righe, con un segno per serie; la spunta alta come le scatole; il carico nella
scatola con la virgola della lingua; i segni del tracker che si leggono con volt nel chiaro. La 11b, il
foglio della serie, non è portata (D3).

**In lista dopo i difetti del tracker (4b)**, con il perché e il «se non si fa»:
- **Una sessione HTTP scaduta mette la pagina di accesso dentro alla carta.** È la forma di P8 fuori dal
  controller: Spring Security risponde con un redirect a `/login?expired` (e `staleFormOr403` con la sua
  pagina), l'XHR di htmx lo segue e la pagina di accesso finisce nel bersaglio. La correzione è un punto
  d'ingresso che conosce htmx e risponde `HX-Redirect`, come `OnboardingGate`. *Se non si fa:* dopo una
  sessione scaduta a metà allenamento la spunta mostra un modulo di accesso dentro alla carta, invece di
  portare alla pagina di accesso (l'atleta con «mantieni l'accesso» non lo vede).
- **La nota della seduta salvata su una seduta chiusa dice «Salvato».** Risponde con il tracker (con la
  frase «già chiuso»), che il suo `hx-swap="none"` butta via; il segnalino guarda solo che la richiesta
  sia riuscita. Il ritarget varrebbe anche qui, ma sposterebbe la pagina sotto le dita a ogni nota
  salvata su una seduta aperta: va fatto solo per la seduta chiusa. Senza script, dal 26/09, dice «già
  chiuso». *Se non si fa:* con lo script, su una pagina lasciata aperta dopo la chiusura, una nota della
  seduta sembra salvata e non lo è.
- **Senza la scheda** (eliminata a seduta aperta), `session.exercise.addHint` («alla fine ti chiederò
  quali tenere») promette una domanda che non arriva più, e un esercizio tolto per oggi dalle gambe
  pesanti non si rimette (il riquadro vuole la scheda). *Se non si fa:* una frase che mente e un esercizio
  che resta tolto, solo in quel caso raro.
- **Due carichi sbagliati sono due frasi uguali**, sotto la griglia, senza il numero della serie (i campi
  sono segnati in rosso). *Se non si fa:* con più campi sbagliati si cerca il rosso invece di leggerlo.

**In lista dopo il ridisegno del tracker (4b)**: le domande del taglio, con il default preso senza
fermarsi, il perché e il «se non si fa».
- **D1, la testata ferma mentre si scorre** (Davide), come nel mock 11. **Fatta il 29/09**, chiesta da
  Luca: ferma sotto la barra mentre l'allenamento corre, bassa (160 punti), senza «Quando si è svolto»
  (DECISIONI 2026-09-29 (18)). La pillola del recupero sta in basso, lontana.
- **D2, «Termina» fermo in basso e il recupero dentro all'esercizio** (Davide), come nel mock 11. No:
  *«sposta fine allenamento o termina in alto»* e *«altrimenti devo vedere timer sopra, scomodo»*; e un
  recupero dentro alla carta si azzererebbe a ogni spunta (la carta si scambia). *Se non si fa:* resta
  com'è, «Termina» sotto «Quando si è svolto» e la pillola sopra la barra.
- **D3, il foglio della serie (11b)**, con − e + da 2,5 kg e il recupero a pastiglie (Davide). Non
  portato: cambierebbe il gesto centrale (si scrive nella riga e si salva uscendo dal campo), il recupero
  a valori fissi è Nuovo, e il passo di 2,5 kg è una regola di allenamento. *Se non si fa:* le serie si
  correggono scrivendo nelle scatole, come oggi.
- **D4, «il 2 di 5» accanto a «Esercizi» e la serie dopo accesa** (Davide). Fuori: uno stato nuovo da
  calcolare. *Se non si fa:* l'esercizio in corso lo dice la carta aperta, e la serie dopo si trova per
  la spunta spenta.
- **D5, il conto «2 / 3» di un esercizio** (Davide). Fuori: *«togli il numero di fianco ai titoli»*. La
  domanda è se lo vuole in coda a una riga piccola sotto il nome. *Se non si fa:* il conto di un
  esercizio si legge dalle spunte.
- **D6, il disco pieno nell'accento sull'esercizio aperto** (Luca). Tenue come la scheda: *«quindici
  dischi pieni gridano»*. *Se non si fa:* l'esercizio aperto si riconosce perché è aperto.
- **D7, il punto che pulsa accanto a «In esecuzione»** (Luca). Fermo: *una pillola che pulsa sopra a una
  seduta di un'ora è un difetto, non un avviso*. *Se non si fa:* niente si muove nella testata tranne il
  tempo.
- **D9, sulla seduta finita: il volume, il confronto con la volta prima, «Carichi saliti», Condividi e il
  `⋯`** (Luca, Davide). Nuovi: conti nuovi e una porta nuova. *Se non si fa:* il riepilogo dice cosa si è
  fatto, non quanto rispetto all'altra volta; si condivide dallo storico.
- **D11, la spunta 56 × 56 del mock**. È 44 × 56 (la faccia 52 e il fianco della tessera 4): alta come le
  scatole, larga come la sua colonna, perché allargarla stringerebbe le tre scatole e «102,5» non starebbe
  intero a 360. *Se non si fa:* resta 44 di larghezza, che è la misura di un bersaglio.
- ~~**Il campo del carico nel foglio della scheda scrive ancora «62.5»**~~ **Fatto il 05/10 per la scheda**: il
  foglio non c'è più, e le scatole della scheda scrivono il carico come si legge, «62,5» (DECISIONI 2026-10-05 (12)).
  ~~**Resta la creazione guidata** (`/plans/new`), che scrive ancora il punto.~~ **Fatto la sera stessa**: le sue
  serie sono la riga del tracker, e il carico si scrive «62,5» (`ScannedSet.weightForInput`, DECISIONI 2026-10-05
  (12)).
- **La barra delle serie è un `<progress>`** disegnato con le pseudo-parti di Chromium, Safari e Firefox;
  provato solo in Chromium. *Se non si fa:* su un iPhone la barra potrebbe avere l'aspetto di sistema;
  il ripiego è un `<svg>` con la larghezza come attributo.
- **D12, «max 62,5 kg» o il solo numero** a destra di ogni esercizio nel riepilogo (Davide). Resta «max»:
  la parola dice quale serie è quel numero, il carico più alto e non l'ultimo né una media. *Se non si fa:*
  il riepilogo dice «MAX 62,5 KG», come adesso.
- ~~**La virgola nella scatola del tracker, da confermare con Luca.**~~ **Confermata da Luca il 26/09:**
  *«virgola ok»*. La scatola scrive il carico come si legge, «62,5», come il numero del piano sopra
  (DECISIONI 2026-09-26 (6)). La creazione guidata, l'ultima che scriveva il punto, dal 05/10 (la voce sopra).

**In lista dopo le verifiche del tracker (4b, 26/09)**, con il perché e il «se non si fa»:
- ~~**Un secondo tocco sulla stessa spunta mentre la prima richiesta viaggia parte, e la rigira**~~: fatto il 29/12
  (DECISIONI 2026-12-29 (11)). In volo un tocco può solo completare, e aspetta la carta.
- **Con due schede aperte i numeri li scrive l'ultima.** La scheda che non ha visto il carico scritto
  nell'altra, spuntando o uscendo da un campo, rimanda il suo (2 volte su 10 nella prova del 26/09; la
  spunta mai, dalla (7)). Lo chiude un controllo di versione sulla serie: una colonna, una migrazione, il
  numero nel modulo. *Se non si fa:* chi segna la stessa seduta da due telefoni vede vincere l'ultimo che
  salva, come in ogni modulo dell'app.
- **La spunta «gira» invece di dire lo stato voluto**: da una scheda vecchia, che mostra spenta una serie già
  spuntata altrove, un tocco la spegne. Cambiarla vuol dire un nome per lo stato nel bottone, lo script del
  recupero e le prove. *Se non si fa:* il tocco da una pagina vecchia fa il contrario, e la carta che torna
  lo dice.
- **La casella dei minuti ha `min="0"`** (il frammento `time-box`) e il server ne prende da 1 a 600: uno 0
  parte e torna con la frase nella piega. E **una data malformata su `/when`** (scritta a mano: il campo
  `datetime-local` non la manda) è un 400 prima del gestore, senza la frase. *Se non si fa:* lo 0 costa un
  giro al server e si legge la frase; la data malformata arriva solo da una richiesta scritta a mano.
- **La carta «Gambe pesanti» è alta ~560 punti** e tiene la prima spunta a 1275 punti a 360 (1581 con
  l'aumento del coach in attesa): due schermi pieni prima di cominciare. Accorciarla vuol dire rimettere i
  suoi comandi in fila su una riga, cioè toccare le sue regole (i bersagli da 44, i nomi che vanno a capo).
  *Se non si fa:* si scorre fino al primo esercizio, come adesso; la carta sparisce appena si decide.
- **La nota dell'esercizio nel riepilogo non ha più l'etichetta sopra** («Nota»): nel riepilogo a righe è
  una riga grigia sotto i segni delle serie. Era stata chiesta con l'etichetta (*«nuda … non si capiva cosa
  fosse»*): da confermare con chi l'aveva chiesta. *Se non si fa:* la nota si legge come un testo sotto
  l'esercizio.

**Quarto taglio, prima metà (4a), fatto il 26/09: le schede.** `/plans` come la schermata 06 dove le
richieste scritte non dicono altro: la testata con una riga, «Crea una nuova scheda» sotto, le schede
come righe con la presa a sinistra e «Esegui» in coda, la riga «Me la scrive Myono». `/plans/new`
resta una pagina, con le tre strade del mock 07 (la foto è la terza, e non sta più nella libreria).
`/plans/{id}` come la 08 per la testata e il disco del numero, ma con una riga per serie, numerata da 1
e con «60» e «62,5», e «Modifica scheda» che apre il foglio anche senza script. Il perché, le misure e i
compromessi in `docs/DECISIONI.md`, 2026-09-26 (4), con le correzioni dopo le quattro verifiche (il
salva del foglio che cancellava un carico, «Esegui» su una scheda vuota, «Crea una nuova scheda» tessera
da 54). Il 4b, il tracker, è il prossimo, con le voci «4b» delle due critiche del piano.

**In lista dopo il quarto taglio (4a)**, ognuna con il perché e cosa succede se non si fa:
- **Le domande del taglio per Luca** (default presi senza fermarsi): **il foglio dal basso** aperto
  dal `+` per una scheda nuova, al posto della pagina `/plans/new`; **«Gli ultimi allenamenti»** e
  **«In corso»** sulla libreria (Nuovi); **«Esegui scheda» fermo sopra la barra**, la penna e il `⋯`
  sulla scheda (contro «run it, edit it, delete it … belong together» e «modifica scheda in basso»);
  **la riga «Fotografa una scheda» su `/plans`**; **l'icona della palestra** sulle righe della libreria.
  *Se non si fa:* le schede restano quelle del 26/09, che fanno tutto quello che facevano prima.
- **«3 × 8» in una riga**, come il mock 08: è una regola di allenamento, quindi di Davide, e va contro
  «ogni serie deve essere esplicita anche se sono uguali». *Se non si fa:* la scheda resta una tabella
  con una riga per serie.
- **[05/10: in parte fatto]** Il foglio non c'è più: la scheda si modifica dove si legge, e senza script «+ Aggiungi
  serie» e la × di una serie sono invii del modulo della carta, che salvano prima quello che c'è scritto (DECISIONI
  2026-10-05 (12)). **Resta la × dell'esercizio**, che senza script non chiede conferma. Il testo di prima:
  **Senza script i «+» e le «×» del foglio di una scheda buttano via quello che si è scritto e non
  salvato, e si salvano subito.** I campi appartengono al modulo del salva (`form="plan-save"`) e i
  moduli dei comandi mandano solo se stessi; con lo script `hx-include` li porta, senza no. E ogni
  comando è un POST vero: la X del foglio non lo annulla, e **«× esercizio» non chiede conferma** (la
  conferma di casa, `data-confirm`, è uno script: vale per ogni «Elimina» dell'applicazione, e una
  conferma senza script - una pagina o un passo in mezzo - non c'è da nessuna parte da riusare). La
  correzione è far mandare ai comandi il modulo del salva (`formaction`) e dare a «× esercizio» un passo
  di conferma lato server, con le loro prove: è un cambio dentro al costruttore. Prima del 26/09 senza
  script la scheda non si modificava affatto. *Se non si fa:* senza script si salva prima di aggiungere
  una serie o un esercizio, e un tocco sulla × di un esercizio lo cancella con le sue serie.
- **Senza script «+ Aggiungi esercizio» non dice «Esercizio aggiunto»** (verifica del server, D6): la
  chiave va nel modello, che un redirect ignora; il salva la mette in flash. C'era già prima. *Se non si
  fa:* senza script l'esercizio nuovo compare, aperto, ma senza la frase.
- **Gli altri campi decimali dell'applicazione con la virgola.** Il carico di una serie si scrive con la
  virgola dal 26/09 (il tracker, il foglio della scheda, la creazione guidata: `SetFields.WEIGHT_PATTERN`,
  DECISIONI 2026-09-26 (5)), e dallo stesso giorno il peso di `/weight`, il peso target e i km degli
  obiettivi (`BodyWeightField`, `DisciplineChoice.KM_PATTERN`, DECISIONI 2026-09-26 (10)). Restano
  `type="number"`, dove Chromium in italiano perde la virgola scritta con la tastiera («70,5» diventa
  705), ~~il peso del corpo dell'iscrizione, il peso target dell'iscrizione, i km
  dell'iscrizione~~ (**la configurazione guidata l'ha avuta il 27/09, taglio 10, D6**: peso, altezza, circonferenze,
  km, sedute, anni e peso target, DECISIONI 2026-09-27 (5)), e il passo; ~~il recupero della creazione guidata~~
  (**di testo dal 05/10**, con `SetFields.REST_PATTERN` come il tracker e la scheda: DECISIONI 2026-10-05 (12)). La correzione è la stessa - un campo di testo con
  `inputmode="decimal"`, una forma scritta una volta per la pagina e il server, il rifiuto di quello che
  non si legge - modulo per modulo, ognuno con il suo limite (il profilo l'ha avuta il 27/09, taglio 9, D2:
  peso, altezza e circonferenze, `BodyWeightField` e `BodyMeasureField`), e guardata su un telefono vero (Safari su
  iPhone non è stato provato nemmeno per i carichi). *Se non si fa:* chi scrive la virgola in quei campi
  si ritrova un numero decuplicato, che vede nel campo solo se lo guarda, o un campo che lo ferma sul
  limite senza dire che era la virgola.
- **[05/10]** Il foglio non c'è più, e la carta della scheda si disegna come quella del tracker, che ha i segni in
  `--accent-text` dal 26/09: da guardare con volt nel chiaro solo la riga «Tocca un nome…». Il testo di prima:
  **Volt nel chiaro sul foglio della scheda**: la freccia della piega e il bordo dell'esercizio aperto
  sono giallo chiaro su bianco, quasi invisibili (`--accent` e `--accent-line`). La correzione tocca i
  gettoni dell'accento di un pezzo del foglio condiviso col tracker. *Se non si fa:* con volt nel chiaro
  l'esercizio aperto si distingue poco da quelli chiusi. (Nel tracker i segni sono in `--accent-text` dal
  26/09, taglio 4b: l'anello e il bordo della pillola, il fuoco, la serie fatta, il filo della carta fatta,
  il segno del coach, la barra e il punto. Resta il foglio della scheda.)
- **I record della palestra scrivono «62.5 kg»** (`GymRecord.loadAsWritten`, `RecordMeasure.format`)
  mentre la scheda, il tracker e il trend scrivono «62,5»: la riga di un record la scrive il servizio
  senza una lingua, e va anche allo strumento del coach. **Sulla pagina dei record fatto il 27/09** (taglio 8,
  `RecordRow.valueFor`, «16,5 kg», anche nel campo del foglio). **Resta lo strumento del coach**, che legge
  `value()` con il punto, di proposito: lì il numero va al modello e non a una persona, e una virgola sarebbe un
  separatore d'elenco. *Se non si fa:* nessuno lo vede; se un giorno il coach ricopia il numero in una risposta,
  lo scrive col punto.
- **«Trend carichi» senza script non si vede** (è un `hx-get` senza indirizzo). La pagina del trend
  senza script vorrebbe dire un indirizzo che la rende intera. *Se non si fa:* senza script il trend
  di un esercizio non si legge da nessuna parte.
- **Senza script le carte-radio del primo passo scelgono senza che cambi niente**, e la presa degli
  esercizi nel foglio non fa niente (l'ordine senza script non si cambia). *Se non si fa:* due comandi
  che senza script non fanno niente, e che non si possono nascondere senza nascondere la scelta.
- **Senza script una riga della libreria con due frecce è alta 106 punti** e le altre 67: le frecce da
  44 in colonna, con sei punti sopra e sotto perché i cerchi non tocchino i bordi (misurato a 360 e 390
  il 26/09; erano 94, con i cerchi a un punto dal bordo). *Se non si fa:* senza script la libreria si
  legge a scalini.
- **Un nome lungo si taglia sulla riga della libreria a 360 punti** («Spinta e trazioni lunga» chiede
  173 punti e ne ha 165, accanto a «Esegui»): deciso il 26/09 (toccando, il nome è intero nel titolo).
  *Se non si fa:* resta così; la domanda a Luca è se «Esegui» debba scendere nella riga piccola.

**Quinto taglio (5), storico e attività: prima i difetti, fatti il 26/09.** Prima del ridisegno, ognuno
riprodotto sull'app di prova e corretto (`docs/DECISIONI.md`, 2026-09-26 (8)): «Inserisci attività
manualmente» dallo storico che finiva sulla home e un rifiuto che perdeva i valori; il tempo effettivo
respinto che tornava vuoto con la frase fuori schermo, e «5.0» che apriva la pagina non trovata; l'icona
condividi invisibile nel chiaro; una pagina dello storico oltre la fine che diceva «nessun allenamento»;
«Attività eliminata.» che non si vedeva sullo storico e sulla home.

**In lista dopo i difetti dello storico (5)**, con il perché e il «se non si fa». **La prima è da dire a
Luca**, ed è la più grave trovata nel taglio:
- **`Activity` senza `@DynamicUpdate`.** `ActivityService.setEffectiveTime` salva l'entità intera, e
  `fillGaps` (un secondo invio che riempie i buchi) anche: le due transazioni sulla stessa riga nello stesso
  istante si riscrivono a vicenda, la forma della spunta persa del 4b (`src/main/java/CLAUDE.md`). Rara (una
  pagina, un gesto), va fatta dopo la voce sopra, con una IT che intreccia le due come
  `ATickIsNotLostToTheFieldLeftIT`. *Se non si fa:* il tempo effettivo salvato mentre arriva lo stesso
  allenamento da un'altra sorgente può sparire, o togliere quello che l'altra ha scritto.
- **`/activities/manual` non ha un limite di richieste**, e ogni salvataggio pubblica
  `ActivityImportedEvent` (chiude una seduta programmata, invecchia i commenti della home). È così da prima,
  e il taglio non cambia la frequenza. *Se non si fa:* una richiesta ripetuta a mano scrive quante attività
  vuole e fa lavorare gli ascolti a ogni riga.

**E il ridisegno, fatto lo stesso giorno** (`docs/DECISIONI.md`, 2026-09-26 (9)): `/sessions` come la schermata
09, `/activities/{id}` come la 12, la 12c e la 13, `/import` come la 26, dove le richieste scritte non dicono
altro. La testata con una riga; «Inserisci attività manualmente» sotto, un collegamento che senza script apre il
foglio; le righe della casa con condividi e la X in una colonna loro; il nome dell'attività come titolo; il tempo
effettivo in vista; «Elimina attività» quieto in fondo; l'area da toccare e gli import come righe. La 12b non è
portata.

**In lista dopo il ridisegno dello storico (5)**: le domande del taglio, con il default preso senza fermarsi, e
quello che resta; ognuna con il «se non si fa». Si chiamano `S5-D1…S5-D8`: nel codice del taglio «D1…D5» sono
i difetti della (8), un'altra cosa.
- **S5-D1, condividi e la X sulla riga dello storico.** Il mock li porta nel dettaglio; restano sulla riga per due
  richieste scritte, in una colonna loro. Dopo le verifiche (26/09) **ogni punto della riga risponde**: i comandi
  sono alti quanto la riga, e dove un comando manca il posto lo prende condividi (senza la X) o il collegamento
  (senza condividi; senza script la colonna è la X o niente). **La colonna non si stringe dove la X manca**, con lo
  script: il nome guadagnerebbe 44 punti su quelle righe, e la loro cifra finirebbe 44 punti più in là delle
  altre - provato, le cifre a zig-zag, contro *«i bordi destri devono stampare lo stesso numero su ogni riga»*.
  Con i dati di prova, con lo script si tagliano 6 nomi su 10 a 360 e 4 a 390 (senza script 2 e nessuno).
  **Decisa da Luca il 26/09 la colonna:** *«Cifre allineate»* - la colonna dei comandi resta larga uguale su
  ogni riga, e le cifre stanno in una colonna sola: chiusa la domanda (b), le cifre in due colonne. **Resta
  aperta la (a)**, la proposta del mock: condividi e la X nel dettaglio, e i 44 (o 88) punti al nome su ogni
  riga - con le cifre ancora allineate. *Se non si fa:* i comandi restano sulla riga, e i nomi lunghi si leggono
  aprendo la riga. Vale anche per i pasti di `/diet` (taglio 6): dopo le verifiche il nome ha 138 punti a 360
  (16 caratteri; «Pane e marmellata» perde l'ultima lettera), 168 a 390 (20); la X nel dettaglio ne darebbe 44
  in più.
- **S5-D2, la carta dei numeri del mock** (la cifra grande, tre caselle per riga). Non portata: «Tempo effettivo»
  non sta in una casella da 90 punti, e le caselle sono quelle della home. *Se non si fa:* la pagina di
  un'attività tiene le caselle due per riga.
- **S5-D3, le righe raggruppate per settimana, l'allenamento aperto fermo in cima, il filtro e i totali** (il
  filtro e i totali sono Nuovi). *Se non si fa:* lo storico resta un elenco unico dal più recente, dieci per
  pagina.
- **S5-D4, il tempo effettivo nel foglio 12b.** *Se non si fa:* resta la carta in vista che Luca ha chiesto.
- **S5-D5, «Schede» fuori dalla testata dello storico** (nella schermata vuota e nel cassetto). *Se non si fa:*
  chi ha già allenamenti va alle schede dal cassetto.
- **S5-D6, «Elimina attività» quieto, in fondo** (il README del mock lo vuole rosso, nel `⋯`): scelto come la
  seduta finita del 4b. *Se non si fa:* resta così.
- ~~**S5-D7, lo storico prima dei suoi fratelli di «Storico e record»**~~: chiusa il 27/09, il taglio 8 porta gare,
  record e infortuni allo stesso disegno (DECISIONI 2026-09-27 (2)).
- ~~**S5-D8, il record nella riga piccola dello storico.**~~ Chiusa dopo le verifiche (26/09): dopo il giorno e
  l'ora, «RECORD 10K» a 360 e a 390 non ci stava mai, e sul telefono lo storico non mostrava nessun record
  (la frase «si legge aprendo l'allenamento» era falsa: la pagina non lo mostrava). Ora sulla riga con un
  record la corona con «Record» prende il posto dell'ora, e il giorno segue se ci sta (con lo script, sul
  telefono non ci sta: la riga dice «Record», e il giorno lo dice la pagina); la pagina dell'attività lo dice
  sotto il titolo, con la frase intera. DECISIONI 2026-09-26 (9), «Dopo le verifiche».
- **«Quella sera», la pastiglia della sorgente, il titolo e i km negli import recenti, caricare appena scelti**
  (Nuovi o letture nuove; la carta dei numeri è S5-D2). Il titolo e i km non sono più una lettura nuova: dal 04/10
  l'elenco degli import legge le sue attività, in una query, per il giorno dell'allenamento (DECISIONI 2026-10-04
  (12)). *Se non si fa:* le pagine dicono quello che dicono oggi.
- **Il «+» della home è alto 37**, dentro alla carta della settimana (sullo storico 44). *Se non si fa:* sulla home
  resta un bersaglio più piccolo di un dito.
- **`.alert-error` ha i colori scritti a mano** (`rgba(255, 92, 92, …)`): a gettoni cambierebbe il colore di ogni
  errore dell'applicazione nel tema chiaro, dove `--danger` è più scuro. *Se non si fa:* resta così, ed è l'ultimo
  colore a mano di una classe di tutta l'app.
- **`/sessions?page=abc` risponde 404** (come `?week=abc` sulla home); **la prima pagina in un browser nuovo scrive
  le ore in UTC** finché lo script non ha messo il fuso; **«Indietro» è alto 36**: di tutta l'applicazione. *Se
  non si fa:* un indirizzo scritto a mano dà la pagina non trovata; la prima visita mostra le ore sbagliate di
  due; il ritorno è più piccolo di un dito.
- **I colori delle linee dei grafici sono scritti a mano in `app.js`** (`#2ee6ff` e compagni, anche nel chiaro), e
  **la carta «Grafici» resta con il titolo e le due frasi quando Chart.js non arriva**: non toccati, i grafici sono
  un'eccezione dichiarata. *Se non si fa:* nel chiaro una linea chiara su bianco; senza la libreria una carta
  vuota sotto il titolo.
- **Lo stato `DUPLICATE` di un import e la sua chiave** (`import.status.duplicate`): oggi non li scrive
  nessuno, un doppione non fa nascere un job. **È la voce S-162 J12 dello scan** (`SCAN-PRODUZIONE.md`), con la
  sua condizione: prima di toglierli si contano le righe `DUPLICATE` in produzione, perché righe di prima
  possono esserci. Finché il conteggio non è fatto, una riga così si legge «Duplicato», quieta
  (`.job-state-duplicate`, dopo le verifiche del 26/09: prima usciva nel colore del testo). *Se non si fa:*
  un valore dell'enum e una chiave che restano, e il giorno che si tolgono senza contare una riga vecchia
  perde la parola.

**In lista dopo le verifiche dello storico (5)**, viste nel browser e fuori da quello che il taglio corregge;
ognuna con il «se non si fa». (L'errore htmx di `nutrition-card.html`, in lista dal secondo taglio, è chiuso
con il taglio 6.)
- **Senza script, i cinque riquadri dei grafici di una corsa restano vuoti**: 5 tele da 210 punti (circa 1.050
  punti di vuoto) e nessuna frase (`shots/corsa-nojs-360.png` della verifica). I grafici sono uno script, e il
  loro codice è un'eccezione dichiarata del taglio. *Se non si fa:* senza script la pagina di una corsa ha un
  buco lungo quanto uno schermo e mezzo, senza dire perché.
- **La frase dei grafici si contraddice su una palestra arrivata da un .FIT** senza campioni («Forza A»): *«Per
  ora non importiamo i grafici tramite sincronizzazione, ma solo tramite file .FIT»*, su un'attività che è un
  .FIT. *Se non si fa:* una frase falsa su quella pagina, per chi importa la palestra dall'orologio.
- **La X dello storico non dice niente**: con e senza script toglie la riga in silenzio, mentre «Elimina
  attività» dice «Attività eliminata.». *Se non si fa:* una seduta sparisce senza una parola, e chi ha sbagliato
  riga se ne accorge dopo.
- **«Elimina attività» senza script parte senza conferma** (la conferma è uno script). *Se non si fa:* senza
  script un tocco cancella un'attività e i suoi dati, senza una domanda.
- **L'import di un'attività eliminata resta «Importata»**, senza collegamento (il job ha `activity_id` null);
  ricaricare lo stesso file funziona. *Se non si fa:* l'elenco dice «Importata» di una cosa che non c'è più.
- **Il nome del file scelto, sotto l'area di `/import`, perde `.fit`** («corsa-verifica», non «corsa-verifica.fit»):
  è lo script della foto delle schede, che toglie l'estensione. *Se non si fa:* il nome sotto l'area non è quello
  del file, e due file con lo stesso nome e un'altra estensione non si distinguono.

**In lista dopo i difetti del corpo e del cibo (6, 26/09)**, letti nel codice e non corretti in quel commit;
ognuna con il «se non si fa». Le correzioni sono in DECISIONI 2026-09-26 (10).
- **Il doppio tocco su «Salva» del peso in un giorno nuovo**: due `INSERT` sulla stessa chiave
  `(user_id, weighed_on)`, e il secondo è un 500. Letto nel codice, non riprodotto: la correzione costa una
  riga (`INSERT … ON CONFLICT (user_id, weighed_on) DO UPDATE` in una query nativa), con la sua IT vista rossa
  prima. *Se non si fa:* chi tocca due volte «Salva» la mattina della prima pesata del giorno può vedere la
  pagina d'errore; la pesata è salvata dal primo tocco.
- **`/weight/reminders?days=FOO` risponde 404**: solo a mano (le caselle mandano i nomi dei giorni). *Se non
  si fa:* una richiesta scritta a mano riceve «Non trovato» invece di un rifiuto.

**In lista dopo il ridisegno del corpo e del cibo (6, 26/09)**: le domande del taglio, con il default preso
senza fermarsi (DECISIONI 2026-09-26 (11)), e quello che resta; ognuna con il «se non si fa». Si chiamano
`S6-D1…S6-D24`, perché nel codice del taglio «D1…D10» sono i difetti della (10). Le ultime tre (S6-D22…D24) e
le voci dopo S6-D21 marcate «dopo le verifiche» vengono dalle quattro verifiche indipendenti del 26/09
(DECISIONI 2026-09-26 (10) e (11), «Dopo le verifiche»).
- ~~**S6-D1, la porta del cibo sulla home**~~: decisa da Luca il 27/09, *«E rimetti il monitor nutrizionale
  esteso in homepage»*: il monitor intero su tutte e due le pagine (DECISIONI 2026-09-27 (8)). Sopra al monitor
  della home resta la riga «Alimentazione», senza la cifra: porta a `/diet`. Il `+` che apriva il foglio del
  pasto se n'è andato lo stesso giorno: *«Registra un pasto deve rimanere in home col monitor come era prima»*, la
  piega in fondo alle cifre (DECISIONI 2026-09-27 (8), «Registra un pasto»).
- **S6-D2, «Alimentazione»** come nome di `/diet`, e «Pasti e scheda alimentare» nel cassetto (Luca). *Se non
  si fa:* restano questi; «Scheda alimentare» non diceva più cosa c'è nella pagina.
- **S6-D3, «Monitoraggio peso»** resta il nome di `/weight` (il mock dice «Peso»; Luca). *Se non si fa:* il nome
  del cassetto, come negli altri tagli.
- **S6-D4, i numeri di un pasto scritti a mano** (15b, Nuovo; **Davide**). No: *«i macro deve poi ricalcolarli
  lui»*. *Se non si fa:* le calorie e i macro di un pasto li stima sempre il modello.
- **S6-D5, Scrivi / Fotografa a segmenti** nel foglio del pasto (Luca e Davide). No: il campo è uno, con la foto
  nel segnaposto, come chiesto. *Se non si fa:* resta il campo con la macchina fotografica accanto.
- **S6-D6, − e + da un etto** nel foglio del peso (Luca). No: un componente nuovo con uno script; il campo prende
  la virgola. *Se non si fa:* il peso si scrive con la tastiera.
- **S6-D7, le pesate come righe** sotto il grafico (14, Nuovo; Luca). *Se non si fa:* le pesate si vedono solo
  nel grafico, e una pesata sbagliata di un altro giorno non si corregge da lì.
- **S6-D8, «Registra il peso» fermo in fondo** (il mock) o nel flusso sotto il titolo (il default del PIANO,
  preso; Luca). *Se non si fa:* resta sotto il titolo.
- **S6-D9, gli obiettivi a riquadri e a gruppi** (18; **Davide**). No: *«lascia visualizzazione esattamente così
  come è ora»*. *Se non si fa:* gli obiettivi restano nelle pieghe delle loro discipline.
- **S6-D10, un'icona agli obiettivi di peso** (Luca: la richiesta «tutte le icone… e obiettivi» contro
  l'eccezione scritta). *Se non si fa:* restano senza, come ora.
- **S6-D11, tutti i pasti in vista** su `/diet`, senza «e altri N» (Luca, e Davide che l'aveva chiesto per la
  home). *Se non si fa:* il più nuovo in vista e gli altri dietro un tocco.
- **S6-D12, la data sotto il titolo di `/diet`** (15; Luca). No. *Se non si fa:* la data sta solo nei sette
  giorni; il foglio del pasto dice «Oggi».
- **S6-D13, il messaggio di Davide sul piano, accorciato** (15; **Davide**). No: resta com'è, intero. Non è
  però parola per parola, come diceva questa voce: vedi S6-D22. *Se non si fa:* la carta resta alta com'è.
- **S6-D14, le macro sulla riga di un pasto** («C 55 · P 28 · G 9»; **Davide**). No: la riga compressa che ha
  chiesto. *Se non si fa:* le macro di un pasto si leggono nelle barre e nella stima.
- **S6-D15, il monitor senza piega su `/diet`** (Luca): sulla sua pagina è il contenuto. *Se non si fa:*
  resta aperto.
- **S6-D16, il pasto della scheda alimentare in una piega**, non in un foglio (Luca): è un documento, e il
  foglio sarebbe un secondo cambiamento sulla scheda. *Se non si fa:* resta la piega.
- **S6-D17, il parere del coach sul cibo anche sulla home** (Luca; rifatta il 27/09 con il monitor tornato sulla
  home). Il default preso: la carta del coach è nel monitor, e la home chiede il parere del mattino con la stessa
  regola di `/diet` e lo stesso ricontrollo prima di pagare - **una chiamata al giorno, sulla prima delle due
  pagine aperta**; chi apre solo la home ora lo paga, come prima del 26/09. L'altra strada: la home mostra il
  parere se c'è e non lo chiede mai (una riga: niente `NUTRITION` fra i riquadri da scrivere della home), e la
  mattina, prima di aprire «Alimentazione», la carta del coach sulla home è vuota. *Se non si fa:* resta il
  default, al più una chiamata al giorno per atleta, dentro al tetto dei riquadri.
- **S6-D18, il foglio del peso parte dall'ultima pesata** (Luca): un «Salva» per sbaglio scrive oggi il peso di
  ieri. *Se non si fa:* resta così, come prima e come il mock.
- **S6-D19, le barre con tiffany e ghiaccio**, calorie e proteine dello stesso colore (DECISIONI 2026-09-25 (21),
  **Davide**). Non in questo taglio. *Se non si fa:* con quelle due tavolozze due barre hanno lo stesso colore.
- **S6-D20, i pasti più vecchi senza il binario delle pieghe** (Luca): aperta «e altri N», le righe restano
  nella colonna del pasto sopra. *Se non si fa:* resta così; il binario le spostava di 16 punti.
- **S6-D21, le parole corte**: la riga del promemoria «Promemoria» con sotto «Un avviso in Home» (Luca): a 360
  punti quelle lunghe si tagliavano. *Se non si fa:* restano corte. (La porta della home diceva «Assunte» /
  «Effettive»: dal 27/09 non ha più la cifra, che dice il monitor sotto di lei.)
- **S6-D22, il messaggio di Davide sul piano, com'è scritto** (**Davide**; dopo le verifiche). Lui ha scritto:
  *«un piano alimentare è una questione seria, rivolgiti a un nutrizionista per non rischiare conseguenze sulla
  tua salute»*. La pagina dice, dal primo commit della storia: «Un piano alimentare è una **cosa** seria:
  rivolgiti a un nutrizionista **o a un dietista**, per non rischiare conseguenze sulla tua salute.» Il testo
  non si è cambiato: la domanda è sua - le sue parole, o quelle di oggi. *Se non si fa:* resta il testo di oggi,
  e `TheFoodPageHoldsTheMonitorTest` lo tiene così com'è sulla pagina, finché lui non risponde.
- **S6-D23, la carta del piano senza la lettura delle foto** (**Davide**; dopo le verifiche). Diceva, una sotto
  l'altra, «Qui puoi caricare o fotografare il piano…» e «La lettura delle foto non è disponibile su questa
  installazione». La frase sul caricare non è del suo messaggio: ora è una chiave sua
  (`diet.professional.upload`) e c'è solo dove il caricare c'è; il suo messaggio resta sopra, uguale. Da
  chiedergli se va bene, o se vuole un'altra frase per le installazioni senza lettura. *Se non si fa:* resta
  così, e la carta non si contraddice.
- **S6-D24, la cifra sotto zero** (**Davide**, se è una regola del netto; dopo le verifiche). Con un
  allenamento che costa più di quanto si è mangiato, la testata del monitor (su `/diet` e, dal 27/09, sulla
  home) dice «Effettive −498 / 2200»: le effettive sono assunte meno consumate, come chiesto, e sotto zero sono
  un numero negativo. Le strade: il numero com'è, zero, o una frase («498 sotto») - ognuna dice una cosa diversa
  del netto, e il netto è suo. *Se non si fa:* resta il numero negativo, uguale sulle due pagine
  (`TheHomeHoldsTheMonitorTest`).
- **Senza script, i pareri dei riquadri restano «Myono sta guardando…»** (anche sulla home): li chiede HTMX, e
  il `POST` senza HTMX risponde con il frammento nudo. *Se non si fa:* senza script nessun parere automatico si
  legge, e la frase dice che sta guardando.
- **Il parere del cibo arriva 4,2 secondi dopo la pagina** (`loadDelay` del riquadro, pensato per scaglionare
  i riquadri della home; su `/diet` è solo). *Se non si fa:* chi apre «Alimentazione» la prima volta del giorno
  aspetta quattro secondi il parere.
- **Lo strumento della chat che suggerisce le pagine** descrive `DIET` come «the eating plan»
  (`AiCoachToolCatalog.suggestSections`): con il monitor la pagina ha anche i pasti di oggi. È testo che legge
  il modello: si cambia con `docs/prodotto/MODELLO.md`. *Se non si fa:* il coach può non proporre
  «Alimentazione» a chi parla dei pasti di oggi.
- **La chiave del monitor piegato, con il nome di prima, resta nei telefoni** che lo avevano piegato (lo script non la
  legge più). *Se non si fa:* una chiave morta nel browser, nessun effetto.
- **Una foto oltre il limite del server nel foglio del pasto** risponde con l'errore prima del controller,
  come prima e come ogni altro caricamento. *Se non si fa:* chi sceglie una foto enorme vede la pagina d'errore
  invece della frase nel foglio.
- **Le chiamate al modello che falliscono consumano la riserva** (dopo le verifiche; `AiBudgetGuard` conta la
  chiamata prima di farla, com'è sempre stato). Sul banco con il fornitore irraggiungibile ogni tentativo ha
  scritto una riga in `ai_calls`: venti in mezz'ora, e la home di Giulia diceva «I commenti automatici di oggi
  finiscono qui» senza che un parere fosse mai arrivato. Contarle è anche quello che protegge il tetto della
  piattaforma da un ciclo che ritenta. *Se non si fa:* con il fornitore giù ogni visita consuma la corsia dei
  pareri del giorno (e ogni pasto una delle 25 domande), e il giorno dopo si riparte.
- **Due richieste automatiche del parere del cibo nello stesso istante pagano due volte** (dopo le verifiche):
  il segno `auto=true` fa ricontrollare la riga, e due richieste che la leggono prima che una la scriva la
  trovano tutte e due da scrivere. Serve un lucchetto sulla riga del riquadro, o una scrittura «prenotata». *Se
  non si fa:* due schede aperte nello stesso secondo pagano due completamenti; il tetto del riquadro ferma alla
  sesta.
- ~~**Sei regole `[hidden]` per classe sono codice morto**~~ — **fatto il 03/10** (giro 10 dello scan, S-262): le
  cinque rimaste (`.menu-avatar-photo` era uscita con il suo markup), tre nuove del 30/09 e cinque di
  `health-sync.css`, tredici in tutto, `docs/DECISIONI.md` 2026-10-03 (9).
- **«Oggi mangi» scende sotto il monitor** (dopo le verifiche; Davide, R14, lo voleva sopra la scheda, e sopra la
  scheda sta): per chi ha una scheda è circa 1800 punti più giù di prima, dopo il cibo di oggi. *Se non si fa:*
  chi apre la pagina per sapere cosa mangia adesso scorre fino al piano.
- **Fra mezzanotte e le 04:00 il foglio del pasto dice «Oggi»** (dopo le verifiche), e la porta la cifra di una
  giornata che l'atleta chiama ieri: la giornata alimentare va dalle 04:00 alle 04:00 (Davide), e il «?» della
  carta lo dice. *Se non si fa:* chi registra la cena all'una legge «Oggi» su quello che per lui è ieri sera.
- **Il foglio del peso dice due volte l'ultima pesata** (dopo le verifiche): nel campo, che parte da lì (S6-D18),
  e nella riga sotto (`weight.log.last`). *Se non si fa:* una ripetizione in un foglio di tre righe.
- **La X che toglie la foto nel campo del pasto è 26 per 26** (dopo le verifiche; chiesta «piccola X grigia»
  da Davide): sotto i 44 della casa. Uno pseudo-elemento trasparente allarga il bersaglio senza cambiare il
  disegno. *Se non si fa:* il dito la manca, e tocca il campo.

**In lista dopo i difetti del check-up e del coach (7, 26/09)**, letti e non corretti in quel lavoro; ognuna con il
«se non si fa». Le correzioni sono in DECISIONI 2026-09-26 (12).
- **Il doppio tocco senza script paga due volte** (per **Luca**; critica del server al piano, E6). Con lo script la
  freccia si spegne in volo e i moduli della chat sono un gruppo solo; senza, due POST della stessa domanda sono due
  domande (due chiamate, due righe), due «Ricorda questo» due note e due embedding, due «Leggi la foto» due letture
  della corsia delle foto. La strada: in `ask`, se l'ultimo messaggio dell'atleta nella stessa conversazione ha lo
  stesso testo ed è di pochi secondi fa, si ridà il filo senza chiamare (la query c'è già); per le note un
  confronto esatto sul testo. *Se non si fa:* chi usa l'app senza script e tocca due volte paga due domande (e
  consuma due delle 25).
- ~~**Il valore del tetto di piattaforma su Railway**~~ (per **Luca**): chiusa il 23/10. Luca ha confermato `1000`, e da
  quel giorno il valore sta in `application-prod.properties` invece che su Railway (§44).
- ~~**«No» su una proposta sparita fra il controllo e l'annullamento**~~: corretta il 27/09, e non era solo il «No».
  Questa voce diceva «niente si scrive»: si scrivevano due righe per sempre, e con il «Sì» doppio senza script la
  frase era «Non ho potuto applicare la proposta. Chiedimi di prepararla di nuovo.» sotto una proposta appena
  applicata (verifica del server, D1). Ora la proposta chiusa fra il controllo e il lucchetto è come una che non
  c'è: nessuna riga, e la frase fissa non invita a richiederla. DECISIONI 2026-09-26 (12), «Dopo le verifiche».
- ~~**SPECIFICA dice ancora «RAG memoria top-5»**~~: corretta il 27/09 anche nel disegno del turno (§9.1), nella
  composizione del prompt (§9.3) e nell'Appendice E, con la nota [v4.37].

**In lista dopo il ridisegno del check-up e del coach (7, 26/09)**: le domande del taglio, con il default preso
senza fermarsi (DECISIONI 2026-09-26 (13)), e quello che resta; ognuna con il «se non si fa». Si chiamano
`T7-D1…T7-D21` (le prime dodici sono quelle del piano, le altre le hanno aggiunte le due critiche, il lavoro e le
verifiche del 27/09).
Tutte di **Luca**, salvo dove è scritto.
- **T7-D1, i toni si salvano con «Salva»** e la barra con «Annulla» (la richiesta scritta), non al tocco come nel
  mock. *Se non si fa:* un tocco in più per cambiare il tono.
- **T7-D2, il foglio del check-up resta una colonna**, non una domanda per passo (02b; Luca e **Davide**): *«The
  twenty-second interaction remains five explicit taps»* (DECISIONI 2026-08-26); a passi sarebbero dieci tocchi,
  o cinque con l'avanzamento automatico alla scelta. *Se non si fa:* il foglio è lungo una schermata e mezzo.
- **T7-D3, la casella della chat nel flusso sotto il filo**, non ferma sopra la barra (la tastiera coprirebbe
  una casella ferma insieme alla barra). *Se non si fa:* in un filo lungo la casella è in fondo, e ci porta il
  salto.
- **T7-D4, i punti del grafico del check-up** restano com'erano, con il bersaglio di 20 punti: un'eccezione ai 44,
  come la presa della libreria. L'altra strada è un cerchio trasparente più grande sui 7 giorni. *Se non si fa:*
  toccare un punto della curva a 30 e 90 giorni chiede precisione.
- **T7-D5, nessuna icona nuova** (i cinque segnali, l'orologio delle conversazioni, lo scudo dei limiti): il testo
  dove manca il glifo, `info` per i limiti. *Se non si fa:* i cerchi del check-up hanno solo il nome, e le
  conversazioni un collegamento a parole.
- **T7-D6, «Cosa ricorda» non sta su `/coach`**: costerebbe un conteggio, e il menu porta alle note. *Se non si
  fa:* dal coach alle note si passa dal menu.
- **T7-D7, «Uso di oggi» resta in cima al menu** (*«mettilo nel menu laterale in cima»*), non anche su `/coach`;
  il taglio 9 decide il menu (27/09: resta in cima al cassetto, che tiene l'aspetto di sempre). *Se non si fa:*
  quanto resta del giorno si legge nel menu, non dove si sceglie il tono.
- **T7-D8, la chat senza fornitore non lo dice prima di scrivere**: in produzione il fornitore c'è, e il testo non
  si perde più (la (12)). *Se non si fa:* se il fornitore manca, lo si scopre dopo aver scritto.
- **T7-D9, la nota intera sulla riga**, non tagliata a due righe: è la trasparenza dovuta all'atleta. *Se non si
  fa:* con note lunghe la pagina è lunga.
- **T7-D10, le tre domande suggerite** della chat (Nuovo) non entrano. *Se non si fa:* la chat vuota non propone
  niente.
- **T7-D11, il pager delle note**: fino a 500 note sono tutte su una pagina (ora righe, non caselle). *Se non si
  fa:* chi ha centinaia di note ha una pagina molto lunga.
- **T7-D12, il riepilogo della proposta in un riquadro**: no, il testo del server com'è. *Se non si fa:* la
  proposta è una bolla come le altre, con «Sì» e «No» sotto.
- **T7-D13, la casella a due piani** (il testo su tutta la prima riga, la foto e la freccia sotto), con il bordo e
  il fondo del mock e gli angoli a 24, non la pillola: *«largo quanto il messaggio precedente»*. *Se non si fa:*
  la casella è più alta di quella del mock.
- **T7-D14, i cerchi della carta di oggi nell'accento**, non nei colori di significato delle scale (cinque colori
  in fila dicevano cinque cose). *Se non si fa:* un valore alto di stanchezza si legge dal numero, non dal colore.
- **T7-D15, le note dalla più vecchia**, come prima: la nota appena scritta è l'ultima, e la pagina ci arriva. *Se
  non si fa:* le note recenti stanno in fondo.
- **T7-D16, «Nuova conversazione» anche in fondo alla pagina**, oltre al `+` in testata (il mock ha solo il `+`).
  *Se non si fa:* due comandi per la stessa cosa.
- **T7-D17, le spiegazioni nel «?»**: quella del check-up, dei toni e delle note (prima due paragrafi in vista).
  *Se non si fa:* chi arriva la prima volta legge solo la riga sotto il titolo, finché non tocca il «?».
- **T7-D18, «STANCHEZZA» intera sotto il suo cerchio**: a 360 esce di qualche punto dalla colonna (66 su 55),
  centrata, invece di «STANCHE…». L'altra strada è un nome corto («Fatica»), che non è la parola del foglio. *Se
  non si fa:* il nome è più largo del cerchio.
- **T7-D19, «Tue considerazioni» chiusa anche quando ha un valore** (la richiesta scritta: *«chiuso di default ed
  espandibile»*); dentro c'è il testo, e dopo un rifiuto la frase sta fuori. *Se non si fa:* chi corregge il
  check-up non vede le sue parole finché non apre.
- **T7-D20, «Modifica» su una nota apre un foglio mandato dal server** (`?nota=<id>`), cioè anche con lo script **un
  caricamento intero della pagina per ogni correzione**; prima era una piega dentro la riga. Le altre strade: la
  piega nella riga (il mock ha il foglio), o il foglio riempito dallo script con htmx senza ricaricare. Il default è
  il più semplice e lo stesso con e senza script. *Se non si fa:* toccare «Modifica» ricarica la pagina, e con
  molte note si aspetta un attimo (dopo le verifiche, regole M1).
- **T7-D21, la chat tiene il margine di 12**, contro il 16 di ogni altra pagina. Nato quando la conversazione stava
  in una carta, per dare caratteri alla bolla; la carta non c'è più, e 12 dà ora 7-8 punti di riga, circa un
  carattere (misurato il 27/09: 325 punti di testo a 390 e 297 a 360, contro 318 e 289 con 16). Le strade: 16
  dappertutto, o 16 per la testata e per l'elenco e 12 per il filo. *Se non si fa:* titolo, righe e bolle della
  chat stanno 4 punti a sinistra del logo e dell'avviso del profilo, e aprendo `/chat` si spostano (dopo le
  verifiche, regole M5 e browser 5).

E quello che resta fuori, visto nel lavoro:
- **Le conversazioni sono dieci, senza pager** (`chat.previous.cap` lo dice quando sono dieci). *Se non si fa:*
  l'undicesima conversazione non si riapre dalla pagina.
- **Il sommario di «Tue considerazioni» è alto 20 punti** (nel foglio del check-up e ovunque ci sia `your-take`,
  che è un campo uguale su ogni pagina: `YourTakeIsOneFieldEverywhereTest`). *Se non si fa:* un bersaglio più
  piccolo di un dito, su tutte le pagine che lo hanno.
- **«Myono sta scrivendo…» compare dopo lo scorrimento**: la pagina porta la casella sopra la barra, poi l'attesa
  la spinge giù di 42 punti, e la riga «Puoi scrivere un messaggio…» finisce sotto la barra (la freccia no:
  misurato a 390 e 360 con un filo lungo). *Se non si fa:* la riga piccola sotto la freccia è coperta finché la
  risposta non arriva.
- **Senza script la X di una nota toglie senza chiedere**: la domanda è il dialogo dell'applicazione, che è uno
  script (come per ogni X dell'app). *Se non si fa:* senza script un tocco dimentica una nota.
- **L'occhiello di `/check-up` è il giorno del check-up**, che comincia al risveglio: fra mezzanotte e il
  risveglio dice ancora ieri, come il foglio. *Se non si fa:* alle due di notte la pagina dice «sabato» di
  domenica.
- **«Indietro» dopo un modulo mandato**: il segno che ferma il secondo invio lo toglie `pageshow` quando la pagina
  torna dalla cache del browser; nel Chromium di prova le pagine con la sessione non ci tornano (si ricaricano),
  quindi il ramo non si è visto col dito. *Se non si fa:* niente, finché un browser non tiene quelle pagine in
  cache; se lo fa, il ramo c'è.

**In lista dopo le verifiche del taglio 7 (27/09)**, lette e non corrette in quel lavoro; ognuna con il «se non si
fa». Le correzioni sono in DECISIONI 2026-09-26 (12) e (13), «Dopo le verifiche».
- **La domanda rimessa nella casella dopo un errore di rete può essere pagata due volte** (server, D3). Se la rete
  cade mentre il coach risponde ma la richiesta era arrivata, il server salva la domanda, paga e risponde; il
  browser vede solo l'errore e rimette il testo nella casella, e l'atleta lo rimanda: due domande pagate, la
  stessa due volte nel filo. È il rovescio scelto per non perdere mai quello che si è scritto o dettato (D1 della
  (12), SPECIFICA RF-10). La strada: dopo un `sendError` rileggere il filo (`GET /chat/{id}`) e rimettere il testo
  solo se l'ultima domanda non è quella. *Se non si fa:* con la rete che cade a metà, a volte una domanda in più
  pagata, e doppia nel filo.
- **La stessa conversazione letta più volte per un messaggio** (server, D8): `requireOwned` del controller, poi
  `ask` o `decide` che la risolvono di nuovo; sul ramo del «Sì» anche la proposta e il lucchetto. Non è una query
  per riga, e a 300 messaggi al giorno pesa poco; la strada è passare a `ask` e a `decide` la conversazione già
  letta, e tocca una ventina di prove. *Se non si fa:* una o due letture per chiave primaria in più per messaggio.
- **La tastiera aperta su iOS e la risposta che arriva** (regole, M2; critica della pagina E7): arrivata la
  risposta, la pagina porta la casella in vista con `toBottom` sulla finestra d'impaginazione, e su iOS con la
  tastiera aperta la casella in cui si scrive può finire dietro la tastiera. Il Chromium di prova non lo
  riproduce (ridimensiona la finestra visiva, non quella d'impaginazione), e il piano diceva di non cambiare il
  comportamento senza poterlo provare. **Da guardare su un telefono.** *Se non si fa:* su iPhone, scrivendo la
  domanda dopo mentre arriva la risposta, a volte si scrive alla cieca finché non si scorre.
- **La barra «Salva» e un campo di testo** (dopo le verifiche, browser 1): la pagina sale sopra la barra quando la
  barra compare su una pillola, una casella o un menu appena toccati; per un campo di testo no, perché con la
  tastiera la finestra si muove da sola e non si è visto su un telefono. *Se non si fa:* scrivendo in un campo
  basso di `/goals`, al primo tasto la barra può coprire il campo finché non si scorre (`/profile` non ha più la
  barra dal taglio 9: ogni foglio ha il suo salva).
- **Un «sì» scritto nella casella che perde la corsa** con un altro «sì» (due schede): come per i bottoni prima
  del 27/09, il secondo scrive «Non ho potuto applicare la proposta. Chiedimi di prepararla di nuovo.». I bottoni
  non lo fanno più; per la parola scritta la strada è la stessa (una proposta chiusa sotto il lucchetto è come
  nessuna), ma allora la parola proseguirebbe come domanda, pagata. *Se non si fa:* in quella corsa rara la frase
  è sbagliata, e invita a pagare.
- **«È tornato» sulle note chiuse è alto circa 30 punti** (un `link-button`): nessuna versione dell'app ha mai
  chiuso una nota (S-100, aperta), quindi la sezione «Non più vere» oggi non compare. *Se non si fa:* se S-100
  decide che il coach chiude le note, il comando è sotto i 44.
- **A 90 giorni i punti del grafico del check-up sono 450 fermate di tabulazione** (regole B5; T7-D4 non lo
  dice). *Se non si fa:* con la tastiera per arrivare alla carta dopo si passa per ogni punto.
- **Due titoli e le note del mock non scritti fra le differenze** (browser): la pagina dice «Check-up giornaliero» e
  «Note automatiche AI» dove il mock dice «Check-up» e «Note AI» (a 390 «AI» va a capo da sola), e le note non
  hanno «Attive / Non più vere» come segmenti. *Se non si fa:* i titoli lunghi di sempre.
- **Senza il fornitore la freccia della chat sta a sinistra** nel piano di sotto (senza la graffetta, il margine
  automatico non ha niente da spingere): c'era già; in produzione il fornitore c'è. *Se non si fa:* solo su
  un'installazione senza modello.

**In lista dopo i difetti dello storico e dei record (8, 27/09)**, letti e non corretti in quel lavoro; ognuna con il
«se non si fa». Le correzioni sono in DECISIONI 2026-09-27 (1). **Le prime due sono per Luca: toccano dati di
produzione.**
- **S8-D8 (D9), un record scritto due volte, per Luca.** `athlete_records` non ha un indice unico per atleta, area e
  nome: il doppio tocco su «Salva» senza script, o lo stesso nome riaggiunto dal «+», sono due righe (con lo
  script il «+» e il foglio di un record calcolato partono una volta dal 27/09, dopo le verifiche: fino ad allora
  il doppio tocco scriveva due righe anche con lo script). Su corsa e
  palestra se ne vede una sola (la mappa tiene l'ultima) e **togliendola ricompare l'altra**. La correzione vera è
  un indice unico `(user_id, area, lower(btrim(label)))`, cioè una migrazione che prima deve togliere i doppioni
  che ci sono: cancellare dati è di Luca. Per contarli, **una query in lettura** (conta e basta, niente di
  personale):
  ```sql
  SELECT count(*) AS gruppi_doppi, coalesce(sum(righe - 1), 0) AS righe_in_piu
  FROM (SELECT count(*) AS righe FROM athlete_records
        GROUP BY user_id, area, lower(btrim(label)) HAVING count(*) > 1) doppi;
  ```
  *Se non si fa:* chi ha un doppione toglie un record e se lo ritrova; il coach li legge tutti e due.
- **I record di nuoto salvati come 0,15 m dal «+», prima del 27/09, per Luca** (critica al piano, E1). Il foglio
  d'aggiunta mandava `value` due volte, e Spring univa i valori: una distanza scritta dal «+» (l'unica area a
  distanza è il nuoto) si salvava divisa per mille e più, 1500 m come 0,15 m; un carico con i decimali si perdeva
  (quelli non ci sono da contare). **Una query in lettura, da far girare a Luca e non da qui**:
  ```sql
  SELECT count(*) AS record_sospetti, count(DISTINCT user_id) AS atleti
  FROM athlete_records WHERE area = 'SWIM' AND measure = 'DISTANCE' AND value < 1;
  ```
  Una distanza sotto il metro non è un record di nessuno. Correggerli (moltiplicare, o chiedere agli atleti di
  riscriverli) è una decisione sua. *Se non si fa:* quei record restano sulla pagina e nel coach come 0,15 m.
- **Il doppio tocco su «Fissa la data» senza script scrive due gare uguali** (critica, R8): con lo script il
  modulo parte una volta (`data-send-once`), senza no - `POST /events` non cerca doppioni, di proposito (due date
  uguali a mano sono una scelta dell'atleta). *Se non si fa:* senza script, un doppio tocco lascia un doppione
  da togliere con la X.
- **Il doppio tocco sul «+» degli infortuni senza script apre due infortuni uguali** (verifica del codice, 27/09):
  con lo script il modulo parte una volta dal 27/09 (`data-send-once`; fino ad allora ne scriveva due anche con lo
  script), senza no - `POST /storico/infortuni` non cerca doppioni. *Se non si fa:* senza script un doppio tocco
  lascia un doppione che il coach conta due volte, e che occupa due dei dieci posti degli aperti, finché non lo si
  toglie con la X.
- **Una correzione respinta sullo storico riapre la piega con i valori salvati**, non con quelli scritti
  (critica, R9): `eventEdit` rilegge la riga. Col `pattern` sul nome e sulla durata ci si arriva solo scrivendo
  la richiesta a mano. *Se non si fa:* in quel caso raro la frase è giusta e i campi tornano com'erano.

**In lista dopo il ridisegno dello storico e dei record (8, 27/09)**: le domande del taglio, con il default preso senza
fermarsi (DECISIONI 2026-09-27 (2)), e i Nuovi del mock. Ognuna con il «se non si fa».
- **S8-D1, la riga di una gara come `/programma`** (il tempo in coda alla riga piccola) o come il mock (il tempo grande
  a destra e il passo sotto). Come `/programma`: *«il box deve essere identico»*, *«tutte le sezioni sotto storico e
  record devono avere quello stile»*. *Se non si fa:* il tempo sta in coda, a 13 punti, non grande a destra.
- **S8-D2, «Com'è andata?» anche sulla riga di `/programma`** al posto di «senza tempo». No: il taglio non tocca la
  riga di `/programma`. *Se non si fa:* le due pagine dicono la stessa mancanza con due parole.
- **S8-D3, il segno da 40 a sinistra** su infortuni (un cerotto, una spunta) e record (la distanza). No: toglie 48
  punti al nome a 360, e il cerotto non c'è fra le icone. *Se non si fa:* le righe di infortuni e record non hanno un
  segno, quelle delle gare hanno la casella del giorno.
- **S8-D4, l'infortunio aperto in cima, in una carta sua** (il mock). No: l'ordine resta per data (la query non
  cambia), e l'aperto si riconosce dalla coda e dalla cifra nell'avviso. *Se non si fa:* con molti guariti recenti,
  l'aperto può stare a metà elenco.
- **S8-D5, il foglio d'aggiunta dello storico con i soli Gara e Test.** No: tutti i tipi; quello che lo storico non
  mostra (futuro, oggi, un intervento) va su `/programma` con l'offerta. *Se non si fa:* dallo storico si può segnare
  un intervento, che finisce su un'altra pagina.
- **S8-D6, un giorno d'inizio o di guarigione nel futuro.** Resta accettato, come prima; un inizio nel futuro conta
  zero giorni sulla riga. *Se non si fa:* un infortunio segnato «da domani» è aperto da oggi per il coach.
- **S8-D7, la X-collegamento e il parametro tolto anche sui fogli di `/programma`** (`?aggiungi`, `?evento`). Non
  qui: è la voce «I fogli aperti dal server su `/programma`» del taglio 3. *Se non si fa:* senza script su
  `/programma` quel foglio non si chiude.
- **S8-D8, una riga a mano per nome e area, con l'indice unico e i doppioni tolti**: la voce D9 qui sopra, per Luca.
- **S8-D9, la conferma della X senza script.** Resta la voce di tutta l'app («La X senza script cancella senza
  chiedere»).
- **S8-D10, i titoli corti del mock** («Gare e test», «Infortuni», «Record») con l'occhiello «Storico». No: i nomi
  del cassetto, come «Storico allenamenti» nel taglio 5. *Se non si fa:* i titoli lunghi di sempre.
- **I Nuovi del mock, non portati**: il passo sotto il tempo di una gara (un conto nuovo, dal tempo e dai km); la riga
  del coach sotto l'infortunio aperto (una chiamata al modello per pagina: da decidere con il suo costo); «È già
  passato» e la data di guarigione nel foglio d'aggiunta (20b); il record più recente in evidenza con lo scarto dal
  precedente (l'app non conserva il record di prima); la riga della distanza che manca («La prima: Verona»). *Se non
  si fa:* le pagine dicono quello che dicevano, nel disegno nuovo.
- **Le proposte del disegno non portate**: le gare per anno (la casella porta l'anno), «In programma» in fondo alle
  gare, i segmenti dei record (vince *«compresse di default»*), il `+` in alto (il default del piano: il comando sotto
  la testata), eliminare solo nel foglio (la X resta sulla riga). *Se non si fa:* restano le forme di oggi.
- **Un infortunio guarito a cavallo di due anni** a 360 punti: «28 DIC 2025 → 17 GEN» ci sta, ma due date di un altro
  anno e «guarito» chiedono circa 200 punti su 186, e le date finiscono coi puntini (l'anno è scritto una volta sola).
  *Se non si fa:* in quel caso la riga piccola si taglia; il foglio ha le date intere.

**In lista dopo le verifiche dello storico e dei record (8, 27/09)**: trovate dalle due verifiche (il codice e il
browser col dito) e non corrette in quel giro; le correzioni sono in DECISIONI 2026-09-27 (2), «Dopo le verifiche».
Ognuna con il «se non si fa».
- **Un rifiuto il cui foglio non è più sulla pagina si perde senza frase.** Il flash (`recordTyped`, `resultTyped`)
  si lega alla sua riga per nome o per id; se fra la resa e l'invio la riga è passata di pagina (una
  sincronizzazione, una gara aggiunta in un'altra scheda), `HistoryController` non trova il foglio (`NO_SHEET`) e la
  pagina arriva senza la frase e senza i valori scritti. Non si scrive niente. *Se non si fa:* in quel caso raro il
  salvataggio sembra andato, e non lo è.
- **La correzione di un record tolto in un'altra scheda torna alla carta muta** (`rewrite` →
  `RecordOutcome.NOT_FOUND`, senza frase), mentre la gara tolta lo dice (E4). *Se non si fa:* la correzione sembra
  salvata e il record non c'è più; ricaricando si vede.
- **Un risultato di oltre 24 ore blocca il salvataggio del suo foglio.** La colonna tiene fino a sette giorni, e dal
  campo unico di prima del taglio un tempo così si poteva scrivere: le ore tornano nella casella (25 e oltre) e il
  `pattern` delle ore (0-24) ferma ogni salvataggio di quel foglio, anche solo della frequenza. Non è una
  regressione (la casella numerica di prima aveva `max=24`). Per contarli, **una query in lettura**, da far girare a
  Luca: `SELECT count(*) FROM athlete_results WHERE duration_s >= 90000;` *Se non si fa:* chi ha un risultato così
  deve riscrivere il tempo per salvare il resto.
- **Il doppio tocco su un salva in fondo a un foglio può finire sul microfono della barra** (`/chat`): in locale la
  pagina nuova arriva in meno di 30 ms, e il secondo tocco a 60 ms cade sul bottone del microfono che nella pagina
  nuova sta sotto al dito. Con la latenza di un telefono (600 ms) non succede. Riguarda ogni foglio, non il taglio
  8. *Se non si fa:* su una rete molto veloce un doppio tocco su «Salva» porta alla chat.

**In lista dopo i difetti dell'account (9, 27/09)**, letti e non corretti in quel lavoro; ognuna con il «se non si
fa». Le correzioni sono in DECISIONI 2026-09-27 (3).
- **La home si svuota dentro la transazione che cancella** (D10, seconda metà). `ImportCacheInvalidator` pulisce la
  cache della home a un `ActivityRemovedEvent` con un `@EventListener`, non dopo il commit: una home resa in quello
  stesso istante si riempie dalle righe che stanno per sparire, per un quarto d'ora al più. È lo schema di S-178, e
  tocca ogni strada che cancella un'attività, non solo questa. *Se non si fa:* per un quarto d'ora la home può
  mostrare un allenamento appena cancellato.
- **L'età della frequenza massima stimata usa il giorno del server** (`effectiveMaxHr`, `LocalDate.now()`): sbaglia
  di un anno per poche ore attorno al compleanno. *Se non si fa:* per qualche ora l'anno del compleanno la stima è
  di un battito.
- **Una cancellazione dell'account fallita a metà dice «Qualcosa è andato storto»** (critica al piano). ~~I `.FIT` in coda
  già cancellati~~: **dopo le verifiche (27/09) non più** - i file vengono dopo il commit, e una cancellazione che fallisce lascia tutto com'era; e il caso che la faceva fallire davvero, il deadlock
  con un `.FIT` o un caricamento a metà, non c'è più (DECISIONI (3), «Dopo le verifiche»). Resta la frase: una sua
  («Non è stato eliminato niente») è una pagina in più. *Se non si fa:* nel caso raro in cui il database fallisce
  l'atleta legge l'errore generico, e riprova.
- **Un file che arriva mentre la cartella si cancella** (`FitFileStorage.deleteAllFor`, un caricamento in un'altra
  scheda, o due reset insieme): la cartella non si toglie. **Dopo le verifiche (27/09)** i file si cancellano dopo il
  commit e un fallimento non è più un 500: resta la cartella, e il registro `SECURITY` la nomina per il gestore
  (`OPERAZIONI.md` §1.1). Raro. *Se non si fa:* una cartella da togliere a mano, che il prossimo reset o la
  cancellazione portano via.
- **La prova del gettone con il cookie «mantieni l'accesso»** (critica al piano, §0): la pagina rimasta aperta con
  la sessione scaduta e il cookie valido. Ferma tutto il `CsrfFilter`, che viene prima di remember-me, e la prova c'è
  con una sessione vera (`TheErasuresNeedTheTokenIT`); quella con il cookie no. *Se non si fa:* nessuna differenza
  per l'atleta; manca una prova.
- **«Ricomincia da zero» su un account cancellato da un altro dispositivo** risponde «Non trovato» (la sessione di
  quel dispositivo cade al tocco dopo). *Se non si fa:* nel caso raro, una pagina d'errore invece dell'accesso.
- ~~**`DELETE /api/health/imports` resta dietro il pilota**~~ — **tolta** con T9-D7 (27/09): la cancellazione è il
  modulo della pagina, anche a pilota spento.

**In lista dopo il ridisegno dell'account (9, 27/09)**: le domande del taglio, con il default preso senza fermarsi
(DECISIONI 2026-09-27 (4)), e quello che resta; ognuna con il «se non si fa». Si chiamano `T9-D1…T9-D17`, quelle del
piano. Tutte di **Luca**, salvo dove è scritto.
- ~~**T9-D1, il cassetto con i gruppi del mock e l'aspetto di sempre**~~ — **decisa da Luca il 27/09**, «Menù laterale usa i blocchi, ok»: resta
  com'è sul ramo. Home, Check-up e Attività programmate in cima;
  «Allenamenti» con le schede dentro e senza il sottogruppo del piano AI; «Corpo e cibo»; le note con il coach; lo
  storico con gli infortuni; l'account singolo. *Alternativa*: com'era (due gruppi per l'allenamento, le note da
  sole). *Se non si fa:* undici righe chiuse, due gruppi per l'allenamento.
- **T9-D2, la pagina di riquadri del mock al posto del cassetto**: no (il 23/09 Luca ha annullato un ridisegno del
  menu). *Se non si fa:* il menu resta il cassetto.
- **T9-D3, il profilo durante la configurazione guidata** porta al passo dopo solo dal foglio che completa l'ultimo
  dato richiesto (Luca e **Davide**). *Se non si fa:* chi completa il profilo a fogli resta sul profilo finché non
  ha finito.
- **T9-D4, «Obiettivi» e «Il tono del coach» senza valore a destra**: costerebbero una lettura in più. *Se non si
  fa:* le due righe dicono dove portano, non cosa c'è.
- **T9-D5, una riga «Nome» nell'account**: il nome è richiesto e il mock non ha un posto per cambiarlo.
  *Alternativa*: toccare il nome nella testata. *Se non si fa:* una riga in più.
- **T9-D6, «Tema e colore» non sta nel profilo** (sta nella barra in alto). *Se non si fa:* il colore si cambia solo
  dall'alto.
- ~~**T9-D7, `DELETE /api/health/imports`, `GET /api/health/steps` e `GET /api/health/sleep` restano come API**~~ —
  **decisa da Luca il 27/09**, *«Ok togli le api salute»*: **tolte** (l'alternativa). Nessuna pagina le chiamava dal
  taglio 9 e nessun codice nativo le ha mai chiamate; restano le strade che scrivono (consenso, contesto, passi,
  notti, allenamenti), e le tre rispondono 405 e 404 (`HealthSyncIT`). DECISIONI 2026-09-27 (4), «Dopo le verifiche».
- **T9-D9, «Indietro» su `/privacy` porta al profilo** (il mock), non alla home.
- ~~**T9-D10, l'abbonamento «In arrivo» senza «Il tuo piano»**~~ — **decisa da Luca il 27/09**, *«Carta abbonamento
  deve dire che abbonamento sei»*: la carta dice «Il tuo piano» con il piano di chi guarda, letto dal suo account
  (`users.plan`: «Gratuito» solo per chi lo è, «Con abbonamento» per un `PAID` scritto a mano). Il resto com'era: «In
  arrivo», nessun prezzo, niente da premere, nessun rinnovo né scadenza. Ogni valore del piano ha la sua parola, e uno
  nuovo senza parola fa rosso (`TheSubscriptionDoesNotLookLikeItWorksTest`). I termini e l'informativa dicono che un
  piano diverso da quello gratuito lo scriviamo noi, senza un pagamento.
- **T9-D11, la copia dei dati si chiede per email** (`mailto:` all'indirizzo dell'informativa, con l'oggetto), nessun
  download. *Se si vuole un modulo di richiesta nell'app*, è una funzione nuova.
- **T9-D12, passi e sonno nelle caselle**: l'ultimo giorno dei passi, la media dei dodici mesi del sonno (**Davide**);
  niente barre dei 21 giorni. *Se non si fa:* niente tendenza a colpo d'occhio.
- **T9-D13, «Sincronizza ora» nella carta del telefono**, non come segno tondo nella testata.
- **T9-D14, le parole della 404 anche per 400, 405, 413 e 415.** *Se non si fa:* un caricamento troppo grosso dice
  «Qui non c'è niente».
- **T9-D15, il 403 con il numero grande come il 404; il 500 senza.**
- **T9-D16, «Termini di servizio» come riga di `/privacy`** verso `/terms` (che ora passa anche il cancello della
  configurazione).
- **T9-D17, l'importazione a metà durante il reset** (D9): fatta in questo taglio (la IT regge).
- ~~**La riga «Consensi» del mock**~~ — **fatta il 23/10**: la pagina «I tuoi consensi», con un interruttore per ogni
  lettura del telefono e per il GPS, aperta solo da Sincronizzazioni (Luca: «non da i tuoi dati») (`docs/DECISIONI.md`, 2026-10-23 (14)).
- **«Quanto ti muovi» al posto di «Attività nella settimana»**, e la stima della frequenza nella riga piccola: a 360 i
  nomi del mock finivano nei puntini. *Se non si fa:* nessuna differenza; si torna alle parole del mock se Luca le
  preferisce con i puntini.
- **I fogli del profilo senza script arrivano in fondo alla pagina**: sono scritti dopo le righe, e senza script un
  foglio aperto è un pannello nel flusso; l'indirizzo porta alla sua ancora, sotto la barra. *Se non si fa:* senza
  script, salvando si torna in cima.

**In lista dopo le verifiche dell'account (9, 27/09)**, lette e non corrette in quel giro; ognuna con il «se non si
fa». Le correzioni sono in DECISIONI 2026-09-27 (3) e (4), «Dopo le verifiche».
- **Per quanto si tengono le copie di sicurezza del database** (**Luca**). `OPERAZIONI.md` §4 non lo scrive, e un account
  cancellato oggi è nelle copie fatte prima: il foglio di «Elimina l'account» e l'informativa §7 lo dicono **senza un
  numero di giorni**. *Se non si fa:* le due frasi restano vere ma vaghe, e una copia tenuta per sempre tiene per
  sempre ogni account cancellato.
- **Quello che il coach ha ricavato dai dati del telefono resta** dopo «Elimina i dati importati» (**Luca**, **Davide**):
  le note della memoria e i commenti della home scritti leggendo passi e sonno. La promessa è «quello che è arrivato dal
  telefono», e i dati ricavati non lo sono. *Se non si fa:* dopo il ritiro del consenso il coach può ancora ricordare
  una frase sul sonno.
- **Un 400 del firewall è la «Whitelabel Error Page» di Spring** (`/profile;x=1`): senza tema, senza barra, in inglese.
  Non passa da `GlobalMvcExceptionHandler`, e `error/4xx` non c'è. *Se non si fa:* un indirizzo scritto male a mano
  mostra una pagina in inglese; nessun collegamento dell'app ci porta.
- **«Elimina i dati importati» ripetuta a vuoto dice di nuovo «eliminati».** Vero quanto basta. *Se non si fa:*
  nessuna differenza.
- **Il foglio della foto del profilo senza `data-send-once`**: un doppio tocco carica la stessa foto due volte, e la
  seconda sostituisce la prima. *Se non si fa:* nessun danno, un caricamento in più.

**In lista dopo i difetti dell'ingresso (10, 27/09)**, letti e non corretti in quel lavoro; ognuna con il «se non si
fa». Le correzioni sono in DECISIONI 2026-09-27 (5).
- **I valori ×10 già salvati dalla configurazione** (**Luca**; la soglia dei km, **Davide**; critica del server E13):
  fino al 27/09 «39,5» kg si salvava 395 (anche come pesata del giorno), «12,5» km 125, un peso target fino a 39,9
  come 399. Il rilascio non tocca i dati: `OPERAZIONI.md` §1.1 ha le query in lettura, **non eseguite in produzione**.
  *Da decidere*: correggere a mano o chiederlo all'atleta. *Se non si fa:* un peso di 395 kg resta nel profilo, nel
  grafico e nel prompt del coach, e le percentuali della settimana contano 125 km.
- *(Superata dal 28/12: l'ingresso non chiede più note.)* **Una guardia nel server per le note doppie** (**Luca**, proposta della critica del server, E17): con lo script le
  note partono una volta (`data-send-once`); senza script un doppio tocco, e dopo il PRG di D10 niente più il
  ricarica, le salva due volte, e ogni riga costa un'interazione. La proposta: in `saveNotes` una riga uguale (senza
  spazi e maiuscole) a una nota scritta dall'atleta, o ripetuta nello stesso invio, si salta - una query per indice
  con la sua IT. *Se non si fa:* senza script un doppio tocco raddoppia le note e il loro costo.
- **La password di 72 caratteri con lettere accentate** è rifiutata come «troppo lunga (massimo 72 caratteri)»: il
  server conta i byte (BCrypt), la pagina i caratteri. Raro. *Se non si fa:* chi sceglie una frase lunghissima con
  molte accentate legge un numero che non torna.
- **Un `POST` senza cookie apre una sessione, e da un altro sito può chiudere quella dell'atleta**: S-238 dello scan
  (critica del server, E5), da verificare in un browser e decidere a parte. *Se non si fa:* mille `POST` senza cookie
  sono mille sessioni per mezz'ora; e forse un sito terzo può far uscire un'atleta senza «Mantieni l'accesso».
- **«Esci» durante la configurazione**: il cassetto non si apre (il suo comando sta nella barra in basso, che durante
  la configurazione non c'è) e il profilo rimanda alla domanda obbligatoria, quindi finché le due obbligatorie sono
  aperte non c'è un modo di uscire dall'account; «Elimina l'account» c'è (dal piè di pagina, `/privacy`). T10-D22.
  *Se non si fa:* su un dispositivo condiviso, chi lascia a metà resta dentro fino alla scadenza della sessione.

**In lista dopo il ridisegno dell'ingresso (10, 27/09)**: le domande del taglio, con il default preso senza fermarsi
(DECISIONI 2026-09-27 (6)), e quello che resta; ognuna con il «se non si fa». Si chiamano `T10-D1…T10-D25`: le venti del
piano e le cinque aggiunte dalla critica della pagina. Tutte di **Luca**, salvo dove è scritto.
- **T10-D1, la barra in alto durante la configurazione** (il mock la toglie): **resta**, con il marchio, l'aspetto e il
  profilo; il guscio non ripete il marchio. Il cassetto non si apre (T10-D22). *Se non si fa:* nessuna differenza.
- **T10-D2, il corpo su una schermata**, i tre facoltativi sotto un divisore (il mock ne fa due). *Se non si fa:* resta
  una schermata in meno da cui uscire.
- **T10-D3, niente − e + su peso, altezza e km**: il campo di testo con la virgola (taglio 6). *Se non si fa:* nessuna
  differenza; i segni sarebbero un componente nuovo.
- *(Superata dal 28/12, DECISIONI 2026-12-28 (17).)* **T10-D4, le sedute come numero 0-21** e non pastiglie 1-7 (**Davide**): un valore salvato oltre 7 si perderebbe al
  primo salvataggio. *Se non si fa:* resta il numero.
- *(Superata dal 28/12, DECISIONI 2026-12-28 (17).)* **T10-D5, il livello in vista** sotto la disciplina scelta e non dietro a un foglio (**Davide**; la richiesta del
  22/09, «una domanda che non si vede è una domanda che non è stata fatta»). *Se non si fa:* resta in vista.
- **T10-D6, «Indietro» e «Avanti» in colonna e nel flusso**, non affiancati e fermi in fondo (DECISIONI 30/08). *Se non
  si fa:* resta la colonna.
- *(Superata dal 28/12, DECISIONI 2026-12-28 (17).)* **T10-D7, il benvenuto a tre righe** con i titoli fissi e i nomi dei passi veri. *Se non si fa:* resta così.
- **T10-D8, «Cosa hai impostato» con i valori che il modello ha già** (corpo, allenamento, obiettivi) e «Fatto» per gli
  altri; le schede per nome e la prima nota costerebbero una lettura in più. *Se non si fa:* resta «Fatto».
- **T10-D9, «Mantieni l'accesso» spento**, con la casella di sempre (il mock: interruttore acceso). *Se non si fa:*
  resta spento; acceso, un telefono prestato resterebbe dentro trenta giorni.
- **T10-D10, niente tessera intorno ai moduli** dell'ingresso (il precedente di `/chat`); le liste in una carta. *Se
  non si fa:* resta come il mock.
- **T10-D11, il piè di pagina resta** sulle pagine anonime e in configurazione (il mock non lo mostra): dice dove stanno
  i dati di salute (§7.12 della specifica). *Se non si fa:* resta.
- **T10-D12, i consensi dopo un rifiuto** tornano come li ha lasciati la persona in quell'invio, mai dopo un gettone
  scaduto. *Se non si fa:* resta così.
- **T10-D13, la frase del consenso sanitario mancante**: «Senza questo consenso non possiamo aprire l'account: Myono
  lavora con dati di salute.» *Se non si fa:* resta questa.
- **T10-D14, l'accesso di un account sospeso**: «Questo account è sospeso.» e, se c'è `SUPPORT_EMAIL`, a chi scrivere;
  solo con la password giusta. *Se non si fa:* resta.
- **T10-D15, la settimana già proposta**: «Avanti» pieno, «Chiedine un'altra» secondario; nessuna guardia nuova nel
  server. *Se non si fa:* una seconda richiesta costa un'interazione, come sulla pagina del piano.
- **T10-D16, la nota della beta** con le parole che la pagina dice già dopo l'invio («ti contattiamo all'indirizzo che
  ci lasci»); il mock dice «ti scriviamo noi»: vero solo se chi attiva scrive davvero (OPERAZIONI §1.1). *Se non si
  fa:* la frase promette un messaggio che dipende da chi attiva.
- **T10-D17, il limite delle registrazioni contato solo sui moduli che arrivano al database** (con un tetto di venti
  rifiuti all'ora per rete): è la correzione D4, una scelta di sicurezza da confermare. *Se non si fa:* resta così.
- **T10-D18, chi è già dentro e apre `/login`** vede la pagina di accesso invece della home: non in questo taglio. *Se
  non si fa:* un accesso in più, senza danno.
- **T10-D19, `?error` resta nell'indirizzo**, e ricaricando si rilegge l'avviso. *Se non si fa:* nessuna differenza.
- *(Superata dal 28/12, DECISIONI 2026-12-28 (17).)* **T10-D20, le note oltre la decima** tornano nella casella con la frase del tetto (**Davide** per il numero, Luca); dal 02/10 la frase dice di riprovare tra un minuto (Luca: *«riprova tra un minuto»*, D-2 delle verifiche). *Se
  non si fa:* resta.
- **T10-D21, «Nel tuo profilo» chiude la configurazione** come ogni uscita della fine (era un collegamento che la
  lasciava aperta). *Se non si fa:* resta così; tornare indietro sarebbe riaprire il difetto.
- **T10-D22, «Esci» durante la configurazione**: sopra, nei difetti.

**Dopo le verifiche dell'ingresso (02/10)** chiuse con le parole di Luca: D-2 (*«riprova tra un minuto»*), D-3 (*«1 si»*:
marchio e profilo chiudono la fine), D-8 (*«scrivi solo "qualche domanda"»*), D-10 (*«fai passare anche il tema»*: già
vero, il tema segue la tavolozza dal 29/09). Resta in lista:
- **Il `summary` «Tavolozza dei colori» della barra senza script è 34×44**, sotto i 44 della casa: è di tutta l'app.
  *Se non si fa:* senza script il colore si sceglie con un bersaglio un po' stretto.
- **T10-D23, le tessere delle discipline in una colonna**, con la carta sotto la tessera scelta (il mock: 3+2 con le
  carte dopo). *Se non si fa:* resta la colonna; il 3+2 chiede un ordine a schermo diverso da quello della tastiera.
- *(Superata dal 28/12, DECISIONI 2026-12-28 (17).)* **T10-D24, «Analizza» accanto alla sua casella**, con un «Avanti» invisibile primo nel modulo (per Invio). *Se non si
  fa:* resta.
- *(Superata dal 28/12, DECISIONI 2026-12-28 (17).)* **T10-D25, il pieno della fine è «Vai alla home»** anche con una settimana proposta, che è la prima riga in evidenza.
  *Alternativa*: il pieno porta alla settimana. *Se non si fa:* resta come il mock.
- **Un nome e una data di nascita rifiutati nella piega del corpo** riaprono la piega; un campo della piega scritto e
  poi richiuso parte lo stesso con «Avanti». *Se non si fa:* nessuna differenza; è voluto.
- **Il sesso nel foglio «Età e sesso» del profilo** ha la stessa etichetta senza regola che la registrazione aveva nel
  primo giro (`<p class="field-label">`, trovata qui e fuori da questo taglio): si legge come testo e non come
  etichetta. *Se non si fa:* una parola scritta diversa dalle altre etichette del foglio.
- **Il conto del benvenuto cambia dopo lo sport**: «8 domande» diventa «Passo 4 di 9» se si spunta la palestra (il
  passo della scheda si aggiunge). Vero ogni volta, ma il numero si muove. *Se non si fa:* nessun danno.

**Il lotto 2 del giro 10 dello scan, il costo del modello: in lista** (Luca, 03/10: *«Lotto due fermo»*, *«Devo capire
bene come farlo»*, poi *«lotto due mettilo in da fare»*). Iniziato e fermato prima di un commit: si riparte da capo. Le
voci sono in `docs/lavoro/SCAN-PRODUZIONE.md`.
- ~~**S-251, un tetto in token per atleta**~~: **fatto il 23/10** (Luca: *«Abbassa i token per user alla metà»*: 500.000,
  `AI_DAILY_ATHLETE_TOKEN_CAP`; DECISIONI 2026-10-23 (9)); il fusibile resta a 10 milioni (Luca, 23/10: *«Lascialo a 10
  milioni»*), da alzare quando gli attivi si avvicinano a 40. Com'era: oggi i tetti per atleta contano le chiamate, non quanto
  costano: un'atleta dentro le sue 25 domande, facendole tutte «pesanti» (il coach che usa i suoi strumenti per sette
  giri, con le foto), arriva a 7-8 milioni di token, e il fusibile di tutta l'app è 10 milioni: due così spengono il
  coach a tutti per 24 ore. La proposta: contare anche i token di ogni atleta nella sua finestra, in `AiBudgetGuard`,
  con lo stesso messaggio degli altri tetti. **Due numeri da decidere (Luca)**: il tetto per atleta (proposta **1
  milione di token al giorno**: più di quattro volte l'uso tipico di ~230.000, al più ~0,20 € al giorno per atleta), e
  il fusibile di piattaforma (`app.ai.daily-platform-token-cap`, oggi 10 milioni, che regge ~40-50 atleti attivi; 30
  milioni ~130, 100 milioni ~430). *Se non si fa:* con pochi atleti nessun effetto; aprendo la beta, il coach si spegne
  per tutti a metà giornata appena gli attivi passano i 40-50, o prima se un'atleta lo usa molto.
- **S-252**: il secondo controllo della settimana proposta e della scheda di palestra parte dopo che la chiamata ha
  liberato il suo posto (misurate 30 chiamate in volo con il tetto a 20). *Se non si fa:* il tetto delle chiamate in
  parallelo si supera nei picchi.
- **S-253**: «Come sto andando finora?» supera il suo limite di 6 al giorno con tocchi veloci (12 tocchi, 8 commenti
  pagati): conto e prenotazione nello stesso gesto. *Se non si fa:* qualche commento pagato in più.
- **S-239, la parte di codice**: riconoscere «crediti finiti» del fornitore, una riga chiara e un contatore, e non
  togliere la domanda all'atleta quando il fornitore non ha risposto per questo (la parte del conto è decisa: nessuna
  ricarica automatica, una soglia d'avviso, voce sopra). *Se non si fa:* il giorno che il credito finisce, il registro
  dice solo «errore», e ogni tentativo costa all'atleta una delle sue domande.
- **S-254, S-255, S-256**: due documenti che dicono il falso sul costo della corsia dei controlli; il voto della seduta
  che paga un controllo su una parola che l'atleta non legge; la prova del perimetro che riconosce le chiamate al
  modello solo da come sono scritte. *Se non si fa:* documenti sbagliati e qualche centesimo; nessun danno visibile.

**Dal giro 10 dello scan, lotto 5 (03/10, le sessioni)**, default preso senza fermarsi:
- **La pagina che vede chi riceve un modulo da un altro sito** è la 403 che c'è («Questa pagina non è tua… ricaricala
  e riprova», con il bottone che torna alla propria pagina), senza sessione e senza cookie (S-238). *Alternativa*: una
  frase sua, «Questa richiesta non è partita da Myono: riprova dall'app». *Se non si fa:* il testo è approssimativo per
  quel caso, e l'atleta resta dentro come deve.

**Dal giro 10 dello scan, lotto 3 (03/10)**, due domande per Luca, con il default più prudente già in produzione al
prossimo rilascio (`docs/DECISIONI.md` 2026-10-03 (6)):
- **Il tetto delle foto per richiesta è sceso da 60 a 40 MiB** (quattro foto da 10 MiB invece di sei) per stare sotto i
  48 MB del servlet, che stanno sotto i 61 MB di `/dev/shm` su Railway (S-241). Sei pagine di una scheda alimentare
  passano se pesano in media meno di 6,6 MB, dieci di una programmazione sotto i 4. *Alternativa*: più memoria
  condivisa al container, se Railway la dà, e i due tetti di nuovo su. *Se non si fa:* una scheda di sei foto pesanti
  dal telefono risponde «Immagine troppo grande» e si rifà con meno pagine.
- **Ridurre le foto nel browser prima dell'invio** (chiuderebbe alla radice S-241, S-048 e S-140: meno memoria, meno
  spool, meno attesa sul telefono). *Se non si fa:* restano i tetti, e la frase quando si superano; con htmx (pasto e
  chat) il 413 non mostra la frase, il modulo resta com'era.

---

## 24. ~~Potare il tema chiaro~~ — fatto il 03/10 (giro 10 dello scan, S-260), tranne la colonna

Tolti `Theme.LIGHT`, le regole `[data-theme="light"]` di `app.css`, i rami del chiaro nelle pagine e nello script, il parametro `theme`
di `/appearance` e la metà «chiaro» delle prove (`docs/DECISIONI.md`, 2026-10-03 (9)). **Resta la colonna `users.preferred_theme`**,
scritta sempre «dark» (`UserService.updateAppearance`) e letta da nessuno. **Come:** due rilasci, come V113/V114 - prima il codice smette
di scriverla e di mapparla (`UserAccount.preferredTheme`, `setPreferredTheme`), e va in produzione; poi una migrazione la toglie con il
suo `CHECK`. In un rilascio solo, il vecchio container che serve durante il deploy scriverebbe una colonna che la migrazione ha appena
tolto. **Se non si fa:** una colonna di sei lettere per atleta, sempre uguale; niente di rotto. Più a fondo, tutto l'asse «tema»
(`AthleteProfile.preferredTheme`, `Accent.theme()`, la metà «tema» del cookie dell'aspetto, `ThemeAdvice.currentTheme`, `data-theme`) è
una costante: toglierlo è una riscrittura, non una potatura, e va deciso a parte.

## 25. **LA SEDUTA DI DOMANI, ADATTATA: DECISA DAL SERVER, RACCONTATA DAL MODELLO** — *in lista (30/09), in evidenza*

**Cos'è.** Luca ha proposto il 30/09 un prompt di sistema per un «coach adattivo e predittivo»: una piramide di priorità (sicurezza e
infortuni; fatica e carico; tecnica; calendario, gare e vita; e solo alla fine la progressione) che decide se la seduta di domani resta,
si abbassa o salta, e un messaggio in italiano che lo spiega. Parere dato, e *«metti in da fare»*. L'idea regge; il modo proposto no,
per tre ragioni:
- **la decisione la prendeva il modello**, con soglie fisse (rapporto di carico oltre 1,5, HRV sotto il 15%, asimmetria oltre il 3%): a
  parità di dati può decidere diverso, e nessuna prova lo tiene fermo;
- **chiedeva dati che non ci sono**: HRV e frequenza a riposo di base, storia medica, voli e ore di lavoro, asimmetria del passo dai
  `.FIT` (solo con sensori che la misurano), massimali veri. Un campo assente, senza una regola, il modello lo immagina;
- **le soglie scattavano sempre**: nell'esempio un bilanciamento 48/52 del contatto a terra - una variazione comune - fermava le
  corse di Davide quattro giorni prima della gara.

**Come si farebbe.**
- **La piramide nel codice**: una classe che decide il livello e l'azione (resta / si abbassa / riposo) con i dati che l'app ha già -
  il carico della settimana (`DashboardSummary`, `isLoadSpiking`), le gare e lo scarico prima della gara, gli infortuni segnati, il
  check-up (sonno, fatica, dolori dichiarati), le gambe pesanti (`HeavyLegs`) - e le sue prove. **Le soglie le fissa Davide.**
- **Il modello scrive solo il messaggio**: riceve la decisione già presa, i fatti che la giustificano e i dati mancanti marcati come
  «non so», e scrive in italiano nel tono scelto dall'atleta. Passa dai controlli di sempre (`CoachTopicPolicy`, `SecureCoachPrompt`,
  `AiBudgetGuard`): niente diagnosi, niente correlazioni presentate come scienza.
- **Un elenco chiuso di azioni**, non istruzioni in testo libero «per il backend»; un eventuale moltiplicatore d'intensità limitato dal
  server, e **mai sopra 1** deciso dal modello.
- **Una proposta, non una modifica**: la seduta cambia se l'atleta la accetta, come le altre proposte del coach.
- **Più avanti** HRV, frequenza a riposo e passo, quando arrivano davvero (Apple Salute, §22; `app.health.enabled`), con soglie scelte
  da Davide su dati veri.

**Cosa serve prima.** Le soglie e le regole di Davide (come per la §21); e una decisione di Luca su quando gira (ogni sera, o
all'apertura dell'app) e quanto costa per atleta.

**Se non si fa.** Il coach continua a leggere il carico e a scriverne nella home, ma nessuno dice all'atleta, la sera prima, che la seduta
di domani va abbassata; e la versione del prompt proposto, se entrasse com'era, darebbe falsi allarmi e decisioni che cambiano da una
chiamata all'altra.

## 26. **IL MASTER PLAN: GLI OBIETTIVI, GLI ORARI DELL'ATLETA, E UN CALENDARIO CHE IL SERVER SCRIVE E IL COACH SPIEGA** — *in lista (30/09), in evidenza*

**Cos'è.** Luca ha proposto il 30/09 un «Master Plan Engine»: l'atleta dice cosa vuole ottenere e quando può allenarsi, e l'app
costruisce il calendario e lo tiene in piedi quando la vita cambia. Chiesto prima come lo si farebbe (*«non fate nulla, dimmi solo come
implementereste il tutto»*), poi deciso: *«fai menu ora e salva il resto come da fare sempre in grassetto»*. Il menu è fatto
(DECISIONI 2026-09-30 (6)); qui c'è il resto, con le decisioni già prese da Luca.

**Le decisioni di Luca, 30/09.**
- **La priorità degli obiettivi la sceglie l'atleta**, non Davide e non il modello: *«la priorità deve sceglierla l'atleta»*.
- **La griglia degli orari**: una pagina «Stile di vita e orari», **fasce standard di due ore** (*«poi vediamo»*), **due colori**, uno
  per quando ci si può allenare e uno per il lavoro; **vuoto vuol dire non disponibile** (*«basta il vuoto»*), e il sonno arriverà da
  Apple e Google, non si segna. **Un selettore in alto** passa dalla griglia **diurna (8-22, icona sole, «Ore diurne»)** alla **notturna
  (22-8, icona luna, «Ore notturne»)**: dodici fasce non stanno in una schermata. Il mock è stato mandato il 30/09, adattato all'app e
  con meno numeri possibile (solo l'ora d'inizio della fascia a sinistra).
- **La settimana tipo**: chi ha orari fissi ne compila una e la **ripete per un tot di settimane, di mesi, o per tutto l'anno**.
- **I turni che cambiano**: chi fa mattine, notti e pomeriggi che cambiano ogni settimana compila **fasce diverse, giorno per giorno e
  settimana per settimana** (*«come me»*).
- **Ogni modifica a posteriori la valuta il coach**, che propone le modifiche al piano che ne seguono.
- **Nel menu** «Stile di vita e orari» è in «I miei piani» dal 30/09.
- **FATTA IL 30/09: LA PAGINA DEGLI ORARI** (`/orari`, DECISIONI 2026-09-30 (8)): la griglia, l'interruttore giorno/notte - *«un
  selettore con pallino [...] bordo bianco, pallino bianco, interno accentato»*, la scritta della fascia scelta che si accende di
  bianco, *«si cambiano ore cliccando il selettore»* -, i due colori, la settimana tipo con la durata, i turni settimana per settimana,
  salvati (V126); la sera, una griglia per settimana, le settimane salvate cerchiate di bianco e che si aprono con i loro blocchi
  (DECISIONI 2026-09-30 (10) e (11)). **Resta**: la priorità degli obiettivi, il calendario scritto dal server che legge gli orari, e il
  coach che valuta le modifiche.
- **La base del disegno sono le catture mandate da Luca il 30/09** (*«usa queste come base»*): la carta «Disponibilità · Quando
  puoi allenarti?» con fasce, ore alla settimana e giorni, la griglia con l'ora d'inizio e di fine, un giorno che si seleziona tutto
  toccandone il nome, «Azzera»; sotto, «Ripeti · Su quali settimane?» con il mese, e in fondo «N fasce · N settimane» e il salva, senza
  spazio vuoto sotto.
- **Nel mese le settimane sono blocchi selezionabili**, da lunedì a domenica: una settimana che finisce il 2 o il 3 del mese dopo, o
  comincia il 28 o il 29 del mese prima, **si seleziona intera, con quei giorni**, e resta accesa anche sfogliando il mese accanto
  (una settimana è una chiave sola, il suo lunedì).

**Come si farebbe.**
- **Il calendario lo scrive il server, in modo deterministico**: una classe che mette le sedute nelle fasce libere con le regole di
  Davide della §21 (6 ore fra corsa e palestra, il lungo in una finestra abbastanza lunga, 8 ore dopo un turno di notte, niente seduta
  dura che finisca dopo le 22) e la priorità degli obiettivi scelta dall'atleta. Stessi dati, stesso calendario; le prove lo tengono
  fermo.
- **Il modello spiega e propone**, non decide: racconta perché il calendario è così e, quando un orario cambia, propone lo spostamento
  come una proposta da accettare - la stessa forma della §25, che qui diventa l'adattamento del giorno dopo.
- **Niente si scrive senza l'atleta**, e le sedute scritte a mano sono bloccate: il motore ci gira intorno.
- **I dati nuovi** (la griglia, la settimana tipo e la sua durata, i turni per settimana) sono dati da conservare: con la risposta a «chi
  cancella e quando» (`src/main/resources/db/CLAUDE.md`) e l'owner nella query, come tutto.

**Assorbe** la §21 (gli orari consigliati: questa è la sua strada B) e la §25 (la seduta di domani adattata: è il pezzo che reagisce
ogni giorno).

**Cosa serve prima.** Le regole e le soglie di Davide (§21, §25); il via di Luca sul mock della griglia; una decisione su cosa succede
alle sedute già in calendario quando una settimana tipo nuova le contraddice.

**Se non si fa.** Il calendario resta scritto a mano o dal coach giorno per giorno, senza sapere quando l'atleta lavora: una seduta
proposta durante un turno di notte continua a essere possibile, e nessuno lo dice.

**La settimana adattiva (26/10, Luca).** Luca ha portato un documento: «Il coach propone, tu decidi», con i dati del telefono, il
check-up, il testo libero e un ricalcolo che propone la settimana con una carta da approvare al mattino. È questa voce vista
dall'atleta. Alla domanda «È molto complesso?» Claude ha diviso il lavoro così, e Luca ha chiesto la voce breve. I requisiti
funzionali e tecnici, con sicurezza, prestazioni e production ready, li scrive Claude quando Luca lo chiede.
- **C'è già**: gare e obiettivi; il check-up con il testo libero, che va nel prompt; il dolore che toglie carico per 7 giorni
  (`PainAdaptation`, in Java); la proposta da confermare della settimana (`WeekRearrangementService`, ma solo in chat); i dati
  del telefono all'apertura dell'app; `/orari` come contesto del modello.
- **Primo blocco, in quest'ordine**:
  1. i minuti per giorno, come limite che Java fa rispettare a ogni proposta;
  2. la carta con «Approva», fuori dalla chat (§3.3);
  3. il ricalcolo all'apertura dell'app al mattino, invece che di notte. Di notte sarebbe una chiamata per atleta: con mille
     atleti, metà del tetto della piattaforma (2000 al giorno).
- **Secondo blocco**: l'HRV e la frequenza a riposo nel plugin del telefono, e le notifiche push. Tutte e due chiedono una nuova
  versione dell'app negli store, e le notifiche anche l'informativa. **Fatti tutti e due** (le notifiche il 28/11; HRV e battito a
  riposo il 09/12, solo al coach: nella condizione aspettano le soglie di Davide, `docs/DECISIONI.md` 2026-12-09 (5)). Intervals.icu (CTL, ATL, TSB) viene per ultimo.
- **Cambiato rispetto al documento**: il testo libero **propone**, non azzera da solo. Decide Java, il modello racconta, e nel
  calendario niente cambia senza il tocco dell'atleta.
- **Aspetta**: le soglie di Davide (sonno, HRV, stress: quanto carico togliere); Luca su ogni notte o all'apertura dell'app.
- **Il piano** (29/10, *«Fai un piano per implementare tutto»*): `docs/lavoro/SETTIMANA-ADATTIVA.md`, con le decisioni di Luca dello
  stesso giorno - fuori Intervals.icu e le notifiche; le soglie (la stanchezza di un distretto vale come un dolore, nelle fasce di oggi:
  allenato il giorno prima e condizione sotto il 35% → salta; nei due giorni prima e sotto il 50%, o il giorno prima e sopra il 50% →
  il 20% in meno; nei due giorni prima e sopra il 50% → niente); il ricalcolo
  all'apertura dell'app; i minuti per giorno dai sette giorni di «Stile di vita e orari», che sostituiscono la griglia (mock
  approvato: minuti, momenti a scelta multipla, disciplina facoltativa; la settimana copiata, e non confermata vale come copiata);
  la condizione che considera sempre anche sonno, check-up, andamento dei passi e macro assunti (fase B0, **fatta il 29/10**); i
  sette giorni (fase A, **fatta il 29/10**, V180; le tabelle della griglia di prima tolte con la V181, e i giorni fissi di
  `/planned` passati negli orari con la V182, tutti e due il 29/10 con il via di Luca); la
  settimana che si riconcilia sempre con i piani a lungo termine, e quando non può lo dice e propone soluzioni (fase B2: **la prima
  parte fatta il 29/10**, il piano messo nei giorni degli orari con «Va bene così»; restano il volume come obiettivo e il conflitto
  con le quattro soluzioni); il motore e la carta del mattino (fasi B e C, **fatte il 29/10**, V183: la stanchezza di una zona
  accorcia o salta la seduta di oggi, con «Approva» o «Lascia com'è» sulla home); e la seconda parte della B2 (**fatta il 29/10**,
  V184: i km persi ripresi sui lenti, lo scarico fermo, «Il piano non torna» con le soluzioni, la ripianificazione del blocco).
  Restano D (aspetta Davide) ed E (una versione dell'app negli store). Le fasi dalla A alla E, e lo stato di ognuna nella §8 del piano.
- **Il punto di ripristino** (Luca, 29/10: *«salva questa branch come backup_pre_adattivita così lo possiamo recuperare»*): il ramo
  `backup_pre_adattivita` su GitHub è `main` com'era prima di cominciare questa voce (`79591c5a`, le spaziature in multipli di 8). Per
  tornarci si parte da lì (`git checkout -b <ramo> origin/backup_pre_adattivita`); il ramo non si cancella finché la settimana
  adattiva non è in produzione e provata.

## 27. L'impronta del contenuto anche per le immagini

**Cos'è.** CSS e JavaScript arrivano con l'impronta del contenuto nell'indirizzo, le immagini di `/img` no, e tutto si tiene in cache un
anno: un'immagine ridisegnata con lo stesso nome non arriva ai telefoni che l'hanno già (30/09, l'onda del saluto: DECISIONI 2026-09-30
(13)). Oggi la regola è a mano, «un'immagine che cambia, cambia nome» (`src/main/resources/static/CLAUDE.md`).

**Come si farebbe.** Aggiungere `/img/**` a `spring.web.resources.chain.strategy.content.paths`, e verificare con l'applicazione avviata
che il foglio di stile arrivi con gli `url('/img/...')` riscritti con l'impronta - anche quelli dentro alle variabili, come
`--greeting-wave` - e che le immagini chiamate dallo script o dai template senza `@{}` si carichino ancora.

**Se non si fa.** Si continua con la regola a mano; chi la dimentica rivede il difetto del 30/09.

## 28. Piani di allenamento, fase 2: le regole che mancano a un piano che non è un blocco verso una gara — *fatta (03/10); le tappe e le sedute dure di due piani nella §31*

**Cos'è.** Dal 03/10 un piano sta in piedi da solo, un evento anche, e dopo ognuno si chiede se collegarli
(DECISIONI 2026-10-03 (24)). La fase 1 è fatta: le pagine, gli scopi, la durata, i legami, la fusione di due piani, un
solo blocco verso una gara aperto. Restano le parti che sono regole di allenamento, e quindi di Davide.

**Cosa resta, e di chi è.**
- **Il contenuto dei piani senza gara, e tutte le settimane scritte alla creazione** - *FATTO il 03/10*
  (DECISIONI 2026-10-03 (33)). Luca: *«quando approvo un piano [...] deve già creare tutte le settimane [...] e metterli
  nel calendario»*, e *«decidi tutto tu in base alle regole sportive migliori»*. Le regole sono quelle qui sotto, decise
  da Claude su quella delega e scritte in `PlanWriter`; Davide le può rivedere, ed è una costante da cambiare.
- **Cosa fa una tappa, e due sedute dure di due piani attaccate**: spostate nella §31, una voce sua (Luca, 03/10).
- **Il passo dell'onboarding** («Vuoi partire con un piano?», facoltativo, ultimo passo): sta con l'onboarding, §29.

**I piani «Migliorare»: i parametri proposti da Claude e approvati da Luca (03/10), in `PlanWriter` dal 03/10.** Luca: *«valuta te i parametri
migliori»*, e poi *«i parametri vanno bene»*. Valgono per «Migliorare in uno sport» (che dal 03/10 comprende «in una
disciplina»), non per gli altri: quelli sono sotto, ancora una proposta. In Java, come `Periodisation`: il calendario lo scrive il server,
il coach lo racconta.
1. **Blocchi: 3 settimane di carico + 1 di scarico** (3+1). 2+1 per chi ha meno di sei mesi di allenamento continuo o
   meno di tre sedute a settimana nella disciplina. Lo scarico toglie il 30-40% del volume e tiene l'intensità. Contati
   dalla fine, come le gare: l'ultima settimana del piano è scarico più test.
2. **Volume: +5-10% a settimana di carico** sulla disciplina da migliorare (corsa e camminata in km, nuoto in metri,
   palestra in serie per gruppo muscolare: +1-2). **Tetto: mai oltre +10% in una settimana, e la settimana di picco di un
   blocco al più +25% (nuoto +30%) sulla settimana tipo dichiarata.** Il blocco dopo riparte dalla seconda settimana del
   precedente. Le altre discipline restano al volume della settimana tipo.
3. **Sedute di qualità: 1 se la disciplina ha fino a tre sedute a settimana, 2 se ne ha quattro o più**, mai in due giorni
   di fila; il resto è facile (circa 80/20).
   - **Corsa**: una soglia (3×10' o 2×15' a passo soglia) e, se sono due, una VO2max (5×1000 o 6×800, recupero pari).
   - **Nuoto**: una aerobica a ritmo (10×100 con 15" di recupero) e, se sono due, una di velocità (8×50 forte, recupero
     lungo); tecnica nel riscaldamento di tutte.
   - **Palestra**: una pesante sui fondamentali (3-5 ripetizioni all'80-87% del massimale) e, se sono due, una di volume
     (8-12 ripetizioni a RPE 7-8); progressione doppia (prima le ripetizioni, poi il carico).
   - **Camminata e trail**: una salita a intervalli (6-8×3' in salita) o un lungo a passo sostenuto.
4. **Test all'inizio (settimana 1) e alla fine (dopo lo scarico)**, come date «Test» collegate al piano, per mostrare il
   miglioramento: **corsa** 5 km cronometrati (3 km per chi ne corre meno di 15 a settimana); **nuoto** 400 m stile libero
   (200 m per chi nuota meno di 2 km a settimana); **palestra** 5RM su squat, panca e stacco (o le trazioni), con il
   massimale stimato; **camminata** 3 km a passo veloce; **trail** una salita fissa cronometrata.
5. **Sport esterni, cinque famiglie**; lo sport si gioca come sempre (la sua seduta resta all'atleta, non la scrive il
   piano), e il piano lo sostiene con le sedute della settimana tipo che restano:
   - **racchetta** (tennis, padel, squash): agilità e cambi di direzione, potenza rotazionale, spalla e gomito;
   - **squadra** (calcio, basket, rugby, pallavolo): sprint ripetuti, forza delle gambe, pliometria, prevenzione di
     ginocchio e caviglia (Nordic, riscaldamento tipo FIFA 11+);
   - **resistenza** (ciclismo, canottaggio, sci di fondo): forza massima e core, corsa o camminata facile;
   - **combattimento** (boxe, arti marziali): condizionamento a intervalli, forza e potenza, collo e core;
   - **montagna e arrampicata**: forza di trazione e presa, forza eccentrica delle gambe, mobilità.
   Una settimana di supporto: **2 sedute di forza e potenza** (palestra), **1 di condizionamento specifico** (intervalli
   di corsa o a circuito), **10-15' di prevenzione** dentro a ognuna; **niente di duro il giorno prima della partita**:
   per saperlo il piano chiede in che giorni si gioca. Lo sport scritto dall'atleta si associa alla famiglia con un elenco
   chiuso in Java; quello che non si riconosce va a «resistenza» e il coach lo dice.

**Gli altri scopi: decisi da Claude su delega di Luca (03/10), in `PlanWriter`.** Luca ha chiesto se i parametri valgono
per tutti i piani: no. Com'è stato scritto (DECISIONI 2026-10-03 (33)):
- **Gara** verso maratona, mezza o Hyrox: resta `ProgrammeWriter`. Verso un'altra distanza: le fasi di `Periodisation` con
  una settimana di scarico, quella della gara, e mai oltre +10% di volume da una settimana all'altra.
- **Rientro a un'attività**: parte al 60% e sale di dieci punti a settimana fino al pieno, blocchi 2+1, nessuna seduta
  dura le prime due settimane e poi una morbida (progressivo o medio), un test alla fine. Non chiede da quanto ci si è
  fermati: era nella proposta, e una domanda in più nel modulo non cambiava abbastanza.
- **Rientro da un infortunio**: parte al 40%, blocchi 2+1, sedute dolci sotto l'80% (cammino e corsa da 10×1'+1' a 5×4'+1'),
  una o due sedute di rinforzo a settimana, la seduta morbida solo dopo due settimane intere a volume pieno, nessun test.
  La spiegazione dice la regola del dolore (sopra 3 su 10 ci si ferma e si ripete la settimana): il piano non la sa
  applicare da solo, perché le settimane sono scritte in anticipo.
- **Più scopi insieme** (solo in un piano fuso da «collegali»: il modulo ne fa scegliere uno): comanda il più prudente -
  rientro da un infortunio, poi rientro a un'attività, poi gara, poi migliorare.

**Se non si fa** (quello che resta). Una tappa dentro un piano non scarica i giorni attorno; due sedute dure di due piani
possono cadere attaccate; due gare lontane fra loro si preparano in un piano solo; e un rientro da un infortunio non si
lega all'infortunio dello storico né chiede il via del medico (la proposta lo prevedeva: è un passo del modulo da fare).

## 29. L'onboarding: la settimana tipo, «Che atleta sei» a più scelte, il passo in due caselle — *in lista (03/10), lavoro a metà su un ramo*

> **31/10, superata in parte** dall'ingresso rifatto (DECISIONI 2026-10-31 (9)): la settimana tipo è un passo suo
> («Quando puoi allenarti»), «Cosa alleni» resta con discipline e livello, alla fine c'è «Crea il tuo primo piano», e
> «Che atleta sei» non è più nell'ingresso (solo nel profilo). **Resta aperto**: «Che atleta sei» a più scelte nel
> profilo e il passo in due caselle, minuti e secondi. Il ramo `claude/sistemare-onboarding` non va più ripreso così:
> parte da un ingresso che non c'è più.

**Cos'è.** Chiesto da Luca il 03/10, con tre schermate: nell'onboarding «Cosa alleni?» diventa **«La tua settimana
tipo»** (anche su «Obiettivi», `/goals`); sotto «Parlami di te» la domanda facoltativa **«Che atleta sei»** si risponde
con **più scelte** insieme (oggi una sola); il **passo sul km secco** e il **passo sui 5 km** si scrivono in **due
caselle, minuti e secondi**, con i segnaposto come la durata di un esercizio. La migrazione che serve «non ci interessa,
siamo in test». Il mock è stato pubblicato il 03/10 e aspetta il via di Luca.

**Dov'è.** Sul ramo `claude/sistemare-onboarding` (commit `41d8f481`, su GitHub): il lavoro di un agente fermato a metà
quando Luca ha detto *«vai su main, dimentica l'onboarding per ora»*. Tocca `OnboardingController`, `ProfileController`,
`AthleteType` (diventa un insieme), `DisciplineChoice`, `UserAccount`, `CoachPrompt`, i template `onboarding/body.html`,
`onboarding/sports.html`, `user/profile.html`, `user/goals.html`, e porta prove nuove. **Non è finito né provato**: va
ripreso, rivisto e verificato prima di qualunque unione, mai su `main` così.

**Due cose da sapere prima di riprenderlo.**
- **La sua migrazione si chiama V128**, e su `main` la V128 è «un piano sta in piedi da solo», la V129 le abitudini e la
  V130 «quattro scopi, uno per volta» (DECISIONI 2026-10-03 (24), (26) e (32)): va rinumerata dopo l'ultima di `main` (`TwoMigrationsCannotShareANumberTest`; una build
  non pulita lo nasconde).
- **Il passo «Vuoi partire con un piano?»**, facoltativo e ultimo dell'onboarding (mock «Myono, eventi e piani», 3b), si
  aggiunge qui: apre «Nuovo piano» (§28).

**Cosa serve.** Il via di Luca sul mock dell'onboarding; poi il ramo riportato sopra `main`, finito, provato da pulito e
guardato nel browser.

**Se non si fa.** L'onboarding chiede ancora «Cosa alleni?», una sola risposta a «Che atleta sei», e il passo in una
casella sola; e chi si iscrive non incontra la strada per un piano di allenamento.

## 30. ~~**IL CONTESTO DEL COACH: FINESTRE VERE, ABITUDINI DERIVATE DAI DATI, MENO TOKEN**~~ — *fatta il 03/10, lo stesso giorno*

**Fatta** (Luca: *«procedi»*, *«devi solo implementare il tutto»*): tutti i lotti del piano, con il perché in
`DECISIONI.md` 2026-10-03 (25)-(28) e lo stato per lotto in fondo a [`CONTESTO-E-ABITUDINI.md`](CONTESTO-E-ABITUDINI.md).
**Restano**, dette lì: le soglie della correlazione per Davide (default 3, 60%, 30%); i quattro default da confermare
(seduta saltata in colonna, riassunto e «Ricorda questo» restano, abitudine caduta in silenzio, frase da Java); la
misura dei token dopo una settimana in produzione; la pagina della memoria da guardare con `controllo-ui`.

**Cos'è.** Il 03/10 Luca ha incollato una nota su come un'app di palestra deve dare contesto al modello (quattro strati: profilo,
stato, dettaglio recente, storico aggregato calcolato in codice; niente database vettoriale) e ha chiesto uno scan del repo. Lo scan
ha detto che la logica è già quella di Myono, con quattro difetti: quattro «finestre» di 7, 14 giorni e 4 settimane che leggono una
pagina da 10 righe; il coach della palestra che non vede la volta prima; chi scrive le schede senza carichi né storico; e note che
copiano tabelle («ha una gara il 3 maggio»). Poi quattro regole, di Luca: **una nota è un fatto derivato dai dati, mai la copia di una
riga**; **le abitudini entrano sempre nel contesto e il coach ne tiene conto anche quando agisce**; **si rimettono in discussione**;
**chi scrive un piano o una scheda tiene conto di tutto, abitudini e dati strutturati**. E lo scopo: *«consumare meno token»*.

**Il piano, lotto per lotto, con file, righe, costanti, prove e documenti, e un flusso completo di una settimana con i token prima e
dopo, è in [`CONTESTO-E-ABITUDINI.md`](CONTESTO-E-ABITUDINI.md).** In breve: le finestre per data (A); le abitudini a chiave scritte da
Java ogni notte, che sostituiscono le 60 note e cadono da sole quando i dati non le reggono (B1-B4), con la pagina in due sezioni (B5),
lo strumento che chiude una nota dell'atleta (B6), la prima correlazione «due corse di fila, poi dolore» (B7), le abitudini come costi
in `WeekRearranger` e come fatti per la piramide della §25 (B8); la palestra con misura (C1-C3); le date segnate da 30 giorni indietro
(D); la misura prima e dopo (E); il ritratto completo a chi scrive un piano o una scheda (F).

**Cosa serve prima.** La conferma di Luca sui default marcati nel piano (le parole della seduta saltata in una colonna; il riassunto
della chat che resta; l'abitudine caduta che sparisce in silenzio; la frase scritta da Java, che è quello che tiene ferma la cache dei
riquadri); le soglie di Davide per la correlazione (3 ricorrenze, 60 %, 30 %).

**Se non si fa.** Il coach continua a leggere fino a 60 note di cui molte copiano tabelle, una abitudine nuova per notte pagata al
modello, «4 settimane» di schema costruite su dieci righe, e le schede scritte senza sapere quanto l'atleta solleva.


## 31. Piani di allenamento: le tappe, e le sedute dure di due piani — *in lista (03/10)*

**Cos'è.** Due cose che il generatore delle settimane (DECISIONI 2026-10-03 (33)) lascia aperte di proposito. Luca, il
03/10: *«metti in da fare»*.

1. **Le tappe.** Una gara dentro un piano verso una gara più lontana - la mezza a novembre nel piano della maratona di
   marzo - oggi è solo una data del piano: le settimane restano contate verso il traguardo, e i giorni attorno alla tappa
   hanno le sedute di sempre. Chi corre la mezza come tappa ci arriva con le ripetute del giovedì e il lungo della
   domenica prima, e il lunedì dopo ha la sua seduta dura.
   - **Proposta di Claude, da decidere:** la settimana della tappa perde la seconda seduta dura e un quarto del volume;
     i due giorni prima sono facili o liberi, come per la gara vera; dopo, il primo giorno è di riposo e niente sedute
     dure per un giorno ogni tre chilometri di gara (un 10 km tre giorni, una mezza sette). Una tappa fino al 10 km non
     tocca il lungo della settimana dopo; una mezza o più lo accorcia di un terzo.
   - **Dove:** `ProgrammeWriter` e `PlanWriter` leggono le date del piano (`plan_events`) oltre al traguardo; le sedute
     si riscrivono quando una data si collega o si scollega (`PlanCalendar.write`).
2. **Le sedute dure di due piani.** Dal 03/10 un giorno ha le sedute di un piano solo, ma la regola «mai due sedute dure
   attaccate» vale dentro un piano: le ripetute del piano di corsa il martedì e la forza pesante del piano di palestra il
   mercoledì sono due giorni duri di fila, e nessuno lo dice.
   - **Proposta di Claude, da decidere:** il piano nuovo tratta il giorno prima e il giorno dopo una seduta dura di un
     altro piano come vietati per le sue sedute dure (non per quelle facili); se la settimana non ha un altro posto, la
     sua seduta dura diventa facile, e la pagina lo conta come oggi conta le sedute che non ci stavano. Lo stesso per il
     blocco di una gara quando sposta una seduta. Più avanti, lo stesso controllo in `WeekRearranger` quando l'atleta
     sposta una seduta a mano.

**Di chi è.** Le regole di allenamento sono di Davide; il resto è un lavoro di qualche ora, con le prove su ogni scopo come
`APlanWritesEveryWeekTest`.

**Se non si fa.** Una tappa si corre con le gambe di una settimana normale, e il giorno dopo si fa una seduta dura; e chi
segue due piani può trovarsi due giorni duri di fila senza che l'app lo dica.

## 32. Tutto quello che resta aperto dopo il 03/10, in un posto — *in lista (03/10)*

**Cos'è.** Luca, il 03/10: *«tutte le cose aperte mettile in da fare»*. Le cose nuove sono qui; quelle che avevano già una
voce sono elencate con il rimando, così da qui si vede tutto.

**Nuove.**
- **Le regole del generatore delle settimane, da far rivedere a Davide.** Le ha decise Claude su delega di Luca
  (DECISIONI 2026-10-03 (33)): da dove riparte un rientro (60% e 40%), quanto sale un piano per migliorare (+7% a settimana,
  tetto +25%), quante sedute dure, i test. Sono costanti con il perché accanto, in `PlanWriter`. *Davide.* *Se non si fa:*
  i piani seguono regole che nessun allenatore ha confermato.
- **Il rientro da un infortunio non sa da quale infortunio.** Non si lega a una riga dello storico infortuni e non chiede
  se un medico o un fisioterapista ha dato il via; la regola del dolore sta solo nella spiegazione delle sedute. Un passo
  del modulo «Nuovo piano» (scegliere l'infortunio aperto, una casella «ho il via»). *Luca* sul modulo, *Davide* su cosa
  succede senza il via. *Se non si fa:* il piano di rientro tratta allo stesso modo una caviglia e un ginocchio operato.
- **«Wait for CI» su Railway, adesso con un caso vero.** Il 03/10 il commit `c61c4070` è andato in produzione con la CI
  rossa (due prove; corrette nel commit dopo): la voce S-002 qui sopra non è più una precauzione. *Luca, dalla console.*
- **I rami remoti già uniti**: `claude/piani-ed-eventi`, `claude/mock-pagina-3-sistemare-t1p01b` e quelli delle sessioni
  passate, tutti dentro `main`. Da cancellare su GitHub, tranne `claude/sistemare-onboarding` (lavoro a metà, §29). *Luca.*
- **Il tetto delle foto per richiesta**: l'applicazione si ferma a 40 MiB per richiesta (`PhotoLimits`), e
  `OPERAZIONI.md` dice quando abbassare anche `SPRING_SERVLET_MULTIPART_MAXREQUESTSIZE` a `40MB` su Railway: se nel registro
  il WARN `Upload could not be received` si ripete. Da guardare nel registro una volta a settimana; accanto a un 408
  dopo minuti è un telefono con la rete ferma, non lo spool (05/10, `OPERAZIONI.md`). *Luca.*

**Già in lista, con la loro voce.**
- **Le tappe e le sedute dure di due piani**: §31. *Davide.*
- **L'onboarding**: §29, il mock aspetta il via di Luca, la migrazione del ramo va rinumerata a V131 o dopo.
- ~~**Il lotto 2**~~ (il costo del modello: tetto per atleta fatto, fusibile deciso, 23/10) e **i crediti del fornitore** (S-239,
  la soglia d'avviso sulla console): voci dello scan, giro 10, qui sopra.
- **Dependabot** (S-249), **l'informativa sugli orari** (S-246): stesse voci, qui sopra. La
  pagina di prova della vibrazione (S-266) è tolta (lotto 1b, 10/10).

**Se non si fa.** Le cose decise a voce il 03/10 si perdono fra una sessione e l'altra.

## 33. Il catalogo degli esercizi, e la scheda costruita come la costruirebbe un personal trainer — *in corso (04/10), piano rivisto con un architetto*

**Cos'è.** Luca, il 04/10, dopo il rilascio del builder (DECISIONI 2026-10-04 (20)): gli esercizi da
[free-exercise-db](https://github.com/yuhonas/free-exercise-db), *«scegli tu quelli più famosi, non tutti e 800,
non importare le foto»*; un algoritmo che sceglie gli esercizi dal contesto dell'atleta, dai campi del builder e da
fonti affidabili, con il modello dove Java non basta; *«le schede devono seguire la logica di costruzione che
userebbe un PT professionale, tenendo conto anche delle abitudini e del contesto generale dello user»*; tutto
sicuro e scalabile; *«le barre di avanzamento devono essere tutte a trattini»*; e *«gli esercizi che scegli devono
tenere conto anche delle varie discipline che abbiamo nella nostra app»*; e *«gli esercizi devono avere sia nome
italiano che inglese a seconda della lingua impostata, ovviamente la ricerca deve funzionare a prescindere dalla
lingua»*.

**Il piano** è in [`CATALOGO-ESERCIZI.md`](CATALOGO-ESERCIZI.md): la fonte e la selezione (152 esercizi più 17
nostri, verificati sul dataset), le discipline dell'app (la palestra per la corsa, il trail, la bici, il nuoto, il
trekking, l'Hyrox, l'OCR, il CrossFit, §5.9), i due nomi di ogni esercizio con la ricerca in tutte e due le lingue (§4.4), la chat che trova «il record di panca piana» anche chiesto in inglese, e che dice quando trova solo un simile (§4.5), il testo libero fuori dalla lista come esercizio a sé con un consiglio sopra il campo, il catalogo in un file del jar con una tabella per le chiavi e la ricerca in memoria, le regole di un PT con le fonti (ACSM
2026 e 2009, NSCA, Schoenfeld, l'interferenza fra corsa e forza), l'algoritmo (Java fa scheletro, filtri e
candidati; il modello legge le parole libere e sceglie fra quattro candidati per spazio, con il ripiego senza
modello), il collegamento dei nomi scritti a mano, «Sostituisci», le barre a trattini, e sette lotti.

**In implementazione dal 04/10** (Luca: *«quando hai tutto, inizia l'implementazione, finita quella fai uno scan per
verificare che sia tutto ok, infine push»*), lotto per lotto sul ramo; lo stato è nella §13 del piano. Le regole della
§5 le scrive Claude dalle fonti, su delega di Luca, come quelle dei piani del 03/10 (§32). Fatti: il lotto 0, le barre
a trattini (DECISIONI 2026-10-04 (21)); il lotto 1, il catalogo con la ricerca nelle due lingue (DECISIONI 2026-10-04
(22)); il lotto 1b, il collegamento, la chat che dice esatto o simile, e il menu a tendina (DECISIONI 2026-10-04 (23) e
(24)); il lotto 2, lo scheletro e i candidati da personal trainer in Java (DECISIONI 2026-10-05); il lotto 3, il
builder che scrive le schede dal catalogo, con il modello che sceglie fra quattro e il ripiego senza (DECISIONI
2026-10-05 (2)); il lotto 4, «Sostituisci» sulla scheda (DECISIONI 2026-10-05 (4)); il lotto 6, lo storico e i record per
esercizio (DECISIONI 2026-10-05 (5)); il lotto 5 senza il modello: collega, cambia, scollega, e le righe di prima con i
sinonimi (DECISIONI 2026-10-05 (6)); lo scan del ramo, con i rilievi corretti (DECISIONI 2026-10-05 (7)). Su `main` dal
05/10, con il via di Luca.

**Decisi da Luca il 05/10** (DECISIONI 2026-10-05 (8)): il modello sui nomi liberi (lotto 5b) non si fa - un
collegamento sbagliato unirebbe in silenzio due record, e l'atleta collega da sé con «Collega al catalogo»; i nomi
restano nella lingua in cui sono nati, senza cambiare con la lingua del momento - la ricerca e la chat nelle due lingue
bastano.
E poi (DECISIONI 2026-10-05 (11)): un nome libero è un esercizio a sé, e il collegamento all'avvio delle righe di
prima è tolto; un nome che il catalogo riconosce, con qualunque maiuscola, si salva con il nome standard (`V140` per
quelli già salvati).
E infine (DECISIONI 2026-10-05 (13)): «Collega al catalogo», «Scollega» e «collegato a» sono tolti - *«lo user non deve
sapere collegato a»*: il collegamento lo decide il nome, scelto dalla lista o scritto uguale a un nome o a un sinonimo
del catalogo; `V140` scioglie i collegamenti fatti a mano. La pagina della scheda si modifica dove si legge (DECISIONI
2026-10-05 (12)).

**Quello che lo scan del ramo ha lasciato, di proposito** (DECISIONI 2026-10-05 (7)):
- **Un record calcolato tolto può tornare** quando lo stesso esercizio arriva da un'altra scheda con un altro nome:
  il «togli» si ricorda per nome, e la riga mostra il nome dell'ultima seduta. Serve ricordarlo per esercizio (una
  colonna, o una chiave nel nome tolto). Raro: due schede con nomi diversi collegate allo stesso esercizio, e un record
  tolto.

**Chi deve muoversi.** *Davide*: la selezione e i nomi italiani, che dal lotto 1 sono un file solo
(`src/main/resources/catalogo/esercizi.json`, si rivede in un diff); le tabelle di serie, ripetizioni, recuperi e
volume, e la palestra per ogni disciplina (§5 e §5.9 del piano), che dal lotto 3 scrivono le schede del builder; e i
testi fissi del ripiego (`plan.fixed.*`), le sedute tipo per chi scrive solo i chilometri (`GymBuilder.KM_PER_SESSION`).
*Davide* anche: la regola degli esercizi a un lato (DECISIONI 2026-10-05 (9)), e i chili che la scheda propone quando
rimetti un esercizio già fatto - l'ultima seduta, serie per serie, senza gli zeri (DECISIONI 2026-10-05 (17)): una regola
scritta da Claude con l'architetto, da confermare. Contano solo le serie spuntate e con un carico: se l'ultima volta la
seconda serie non era spuntata (o era a corpo libero), il carico della terza finisce nella seconda casella. *Luca*: i due punti lasciati dallo scan, qui sopra.
> **[10/10 (4)]** ~~Le tre domande qui sotto~~ (la spalla, i muscoli discutibili, «girata e slancio»): decise da Claude su
> delega di Luca (*«Decidi tu sulla base di ragionamenti sulla base della letteratura sportiva»*), DECISIONI 2026-10-10 (4).
> Restano a Davide, se vuole, la rilettura delle 35 voci nuove e dei muscoli.
> **[10/10]** *Davide*, in più: le 35 voci aggiunte per l'Hyrox e il CrossFit (DECISIONI 2026-10-10; l'elenco nella nota
> del 10/10 di `CATALOGO-ESERCIZI.md`, appendice A) - nomi italiani, livello, tecnica, ruolo e discipline, scritti da Claude
> dalle fonti; tre voci di prima che portano le braccia sopra la testa e non si tolgono a chi ha una spalla da proteggere
> (estensioni dei tricipiti sopra la testa, slam con la palla medica, burpee): vanno in `GymCandidates.OVERHEAD`?; e il
> sinonimo «girata e slancio» di «Girata e spinta» (Clean and press), che in italiano è un altro esercizio (lo slancio è il
> clean and jerk).
> **[10/10, (2)]** *Davide*, anche: i muscoli principali e secondari di ogni voce (DECISIONI 2026-10-10 (2)) - quelli di
> free-exercise-db per le sue voci, quelli scritti da Claude per «Air Bike» e le 35 nostre; i discutibili della fonte
> (la girata al petto con i femorali come principale, lo slancio con le spalle).

> **[14/10]** *Davide*, in più (DECISIONI 2026-10-14 (1)): le ripetizioni fisse al posto degli intervalli
> (`GymSkeleton.dosage`), gli accessori che completano una seduta quando l'atleta chiede più esercizi
> (`GymSkeleton.COMPLETES`), e quanto costa un giorno di palestra quando i giorni li sceglie Myono (`GymBuilder.chooseDays`:
> un'altra seduta lo stesso giorno, il giorno prima delle ripetute o del lungo, nessuna fascia scritta, due giorni di fila).

> **[28/11]** Il posto è cambiato. Dal 28/11 le schede le progetta il modello (DECISIONI 2026-11-28 (9); §112): `GymSkeleton`,
> `GymPlanFromCatalog`, `GymPlanWriter`, `GymBuilder.chooseDays`, i punteggi di `GymCandidates` e i testi fissi del ripiego
> (`plan.fixed.why.*`) non ci sono più. Quello che in questa sezione è «di Davide» - serie, ripetizioni, recuperi, volume,
> la palestra per ogni disciplina, gli accessori, i giorni - si rilegge e si cambia in **un testo solo, `GymRules.TEXT`**;
> gli esercizi tolti a chi ha una spalla da proteggere sono in `GymCatalogue.OVERHEAD` (era `GymCandidates.OVERHEAD`); chi
> progetta è `GymDesigner`. Di `GymCandidates` resta quello che serve a «Sostituisci».

**Se non si fa.** Le schede restano scritte dal modello a nomi liberi: lo stesso esercizio con nomi diversi, lo
storico che non li riconosce, le istruzioni di esecuzione riscritte ogni volta, e una struttura della scheda che
nessun allenatore ha confermato.

## 34. ~~Accendere il ragionamento di gpt-6-luna (`medium`)~~ — *fatta (16/10)*

**Stato: fatta il 16/10** (Luca: *«Fai punto 34»*; `docs/DECISIONI.md` 2026-10-16 (2)). Un client nostro per la
Responses API dietro la stessa interfaccia, con gli strumenti della chat; le chiamate da almeno 400 token ragionano a
`APP_AI_REASONING` (`medium`), le più corte restano a `none`. Quello che resta da guardare: la spesa e i tempi in
`ai_calls` dopo i primi giorni (`OPERAZIONI.md`). Il resto di questa voce è la storia.

Messa in lista il 05/10 da Luca: *«metti in da fare il potenziale passaggio a medium per accendere il
ragionamento»*. Dal 05/10 il modello è `gpt-6-luna` con il ragionamento `none` su ogni superficie
(`docs/DECISIONI.md`, 2026-10-05 (18)).
> **[06/10]** Luca: un promemoria il **13/10**, una settimana dopo, con i costi e le risposte della settimana e la
> domanda se partire. È fissato nella sessione di lavoro, non nel codice.
> **[15/10]** Il confronto con un altro assistente al ragionamento più alto, sulla stessa corsa (`docs/DECISIONI.md`
> 2026-10-15 (3)), dice il contrario di «in chat serve meno»: è la chat che legge una corsa e la lega ai dolori. Quel
> giro ha dato al coach i dati e lo spazio che mancavano; il ragionamento è la differenza che resta, e passa dalla
> Responses API.

**Perché.** Con `medium` il modello, prima di rispondere, ragiona per conto suo: prova i passaggi e controlla i conti. È
quello che i confronti pubblicati misurano quando dicono che Luna è *«nettamente migliore»*. Dove può servire di più:
la lettura delle foto (scheda, pasto, dieta del nutrizionista), la stima di un pasto, la scheda di palestra che sceglie fra
i candidati. In chat serve meno, perché i conti (date, chili, passo, settimana) li fa già Java.

**Cosa comporta.**
- **La chat.** Su Chat Completions, l'unica strada di Spring AI 1.1.8, gpt-6-luna accetta gli strumenti solo a `none`: a
  `medium` ogni messaggio della chat tornerebbe in errore. Per averla a `medium` serve la Responses API: in Spring AI 2.1
  (oggi non ancora stabile, e Spring AI 2 vuole Boot 4: la §17), oppure un client nostro, che rifaccia il giro degli
  strumenti con il tetto (`BoundedToolRounds`), i farmaci tolti dai risultati, il registro dei token, i ritentativi e
  l'attesa. Le altre superfici non hanno strumenti, e si possono accendere prima, una alla volta.
- **I tetti della risposta.** Il ragionamento si conta dentro `max_completion_tokens`: il secondo controllo ha 5 token,
  l'obiettivo 200, il pasto 400, e a `medium` il ragionamento li consumerebbe tutti, con una risposta vuota. Vanno
  rifatti superficie per superficie.
- **La temperatura** a `medium` è rifiutata, e va tolta per le superfici accese (`ModelParameters`).
- **L'attesa.** Il ragionamento allunga ogni risposta: i 60 secondi di `AiConfig.READ_TIMEOUT` vanno misurati, prima
  sulla lettura della dieta (6.000 token).
- **Il costo.** Il ragionamento si paga come uscita (0,50 dollari per milione): poco, rispetto all'entrata. Si misura nel
  registro (`ai_calls`) dopo una settimana di `none`, per avere il confronto.

**Quando si riguarda.** Dopo una settimana di gpt-6-luna a `none`, guardando le risposte delle foto e della palestra; o
subito, se una superficie senza strumenti sbaglia in un modo che il ragionamento correggerebbe.

**Se non si fa.** Il modello resta a `none`: costa un quarto di gpt-4.1-mini, ma la qualità in più del ragionamento resta
non usata dove servirebbe di più.

## 35. Le altre foto come il pasto e la chat: l'invio che si vede, e la frase se non arriva — *fatta (06/10)*

**Stato:** messa in lista il 05/10 da Luca: *«in da fare di allineare anche le altre foto»*. Il pasto e la chat lo
fanno dal 05/10 (`docs/DECISIONI.md`, 2026-10-05 (21)). **Fatta il 06/10**, scelta da Luca come la prossima dopo il
dolore: i quattro moduli partono con HTMX e il server risponde `HX-Redirect` (`docs/DECISIONI.md`, 2026-10-06 (19)).

**Perché.** Tutte le foto partono già piccole dal telefono, ma solo il pasto e la chat dicono «Sto inviando la foto…
40%» e chiudono un invio fermo da 30 secondi con «La foto non è arrivata». Gli altri quattro moduli con foto sono
invii normali, non HTMX, e su una rete lenta mostrano solo l'attesa del browser:
- la dieta del nutrizionista (`diet/index.html`, `/diet/scan`, con l'attesa `scan-wait`);
- la scheda da importare (`plan/new.html`, `/plans/import`, con `plan-import-wait`);
- la foto del profilo (`user/profile.html`, `/profile/photo`);
- la foto dell'ingresso (`onboarding/photo.html`, `/welcome/photo`).

**Cosa comporta.** Mandarli con HTMX (`hx-post`, `hx-encoding="multipart/form-data"`, e la risposta che il
controller dà oggi a un invio normale da rivedere: un `redirect:` a una richiesta HTMX non si manda mai, si risponde
`HX-Redirect`) e segnarli come il pasto: `data-photo-watch`, le due frasi, il posto `data-photo-lost-here`.
`ThePhotoLeavesSmallTest` li chiederà da sola appena hanno `hx-post`. Le due letture (dieta e scheda) hanno già
un'attesa con l'animazione, a cui dare la frase dell'invio; profilo e ingresso non ne hanno. Si provano col banco del
05/10: la pagina resa dalle prove, un server che resta fermo, prima con lo script di oggi.

**Se non si fa.** Le foto partono piccole lo stesso, quindi un blocco come quello del 05/10 è molto più raro; ma
dove capita, su questi quattro moduli la pagina aspetta senza dire niente.

## 36. Il dolore e i DOMS che adattano le sedute: i lotti 2 e 3 — *fatti tutti e tre (05-06/10); soglie confermate (06/10)*

**Stato:** deciso con Luca il 05/10, *«adesso, a lotti»*, dopo i mock e una revisione di un architetto. Il **lotto 1**
c'è (`docs/DECISIONI.md`, 2026-10-05 (27)): il dolore detto alla chat, la domanda «quanto, da 1 a 10» con le pillole,
e la proposta per corsa, trail, camminata, escursione, bici, nuoto, Hyrox, OCR e CrossFit, con il perché su ogni riga.
Qui le decisioni che valgono per i due lotti dopo, prese il 05/10 e da non rifare.

**Le decisioni, tutte.**
- Il coach guarda **7 giorni**, oggi compreso.
- Un dolore dura **finché l'atleta non dice «passato»** (o tocca «È passato»).
- «Sì» cambia **solo gli allenamenti in calendario, mai la scheda**.
- I **DOMS** contano dal **check-up** e dalla **chat**.
- I numeri vengono **dalla letteratura** (Silbernagel 2007 per le fasce, Cheung 2003 per le 72 ore); Davide può
  rivederli.
- **Ogni riduzione dice il perché** («Perché: …»). *Dal 02/11 la causa a parole e mai la regola, senza «Perché:» (Luca:
  «segreti industriali»; `docs/DECISIONI.md` 2026-11-02 (29)).*
- Con 6/10 il coach **consiglia di togliere o di ridurre, e niente cambia senza un tocco** (*«consiglia di toglierle
  ma non le toglie senza il consenso dello user, o consiglia di ridurle»*).
- **Le pillole sono tutte uguali.**
- **Ogni giorno nominato ha la sua data** («mercoledì 07/10»).
- **Tutti gli sport** (06/10: *«tutta questa logica dei 3 lotti deve funzionare per tutti gli sport che abbiamo in
  app»*): quello che vale per la corsa vale per ogni disciplina, DOMS compresi. Dove mancano i dati per capire se il
  dolore tocca una seduta o una gara, **si dice** (*«semplicemente dire non ho dati a sufficienza»*), si consiglia di
  stare attenti e si chiede di scriverlo in chat: fatto il 06/10 (DECISIONI 2026-10-06 (9)).

**Lotto 2 — la palestra, esercizio per esercizio.**
- Sul **tracker**, **sopra l'esercizio** che carica la zona (non in cima alla pagina), un avviso con il perché e due
  bottoni: **«Usa 50 kg»** / **«Tieni 62,5 kg»**; dopo averlo usato, **«Rimetti 62,5 kg»**. Niente «salta
  esercizio»: basta non spuntare le serie. Niente «Togli per oggi» (Luca: *«cosa significa?»*).
- Una **riga sulla carta della scheda** e **una sulla home**, il giorno della palestra.
- Quale esercizio carica quale zona: lo **schema di movimento del catalogo** (`CatalogExercise.Pattern`) più
  l'**attrezzo** per polso, avambraccio, collo e zona lombare (la presa e la tenuta non sono schemi). Per un esercizio
  scritto a mano e non collegato al catalogo, **«sconosciuto non è leggero»**, come `HeavyLegs`: niente avviso su un
  nome che nessuno ha letto.
- Il tracker legge il dolore aperto **quando si apre**, non un segno lasciato sulla seduta: un segno resterebbe lì
  dopo «passato».
- **Non generalizzare `HeavyLegs`**: risponde a un'altra domanda (pesante, non «carica»), ha tre lettori e sta
  nella trappola dei cicli fra bean. Se ne copia la forma: una query per tutte le schede, vero/falso/non si sa,
  l'evento `UnreadExercisesSeen`.
- La home legge già le sedute di oggi per `HeavyLegs`: la lettura si condivide, non si raddoppia.
- Quando arriva, la riga «Palestra di giovedì 08/10: non la cambio io…» della proposta cambia con lui.

**Lotto 3 — il tempo.**
- Dopo **2-3 giorni**, **«Come va?» sulla home**, con le stesse pillole: il numero nuovo passa da
  `CoachOperations.ratePain` (si chiama già per zona e lato).
- Dopo **7 giorni** il coach propone di **segnarlo come infortunio**. Da decidere allora: se zona e lato passano in
  `athlete_injuries` (una colonna nuova). Se no, il consiglio si ferma al giorno 7, perché Java non sa leggere un
  infortunio per zona.
- I **DOMS dal check-up**: un `sorenessLevel` 4-5 negli ultimi 3 giorni porta un consiglio più leggero.
  `SorenessArea` prende allora `Set<BodyArea> parts()` con uno `switch` completo, così le due liste restano allineate
  dal compilatore. **Non allargare la maschera di bit** del check-up: il suo `CHECK` è un numero (`0 AND 511`) e il
  primo bit nuovo sarebbe un 500.

**Cosa resta fuori, scritto.**
- Una fascia che scende non rimette niente: lo fa «annulla» (7 giorni).
- Un programma riscritto da `PlanCalendar` rimette i km ridotti: vale già per le riorganizzazioni.
- ~~Un dolore detto alla chat diventa anche una nota~~: non succede, `SelfReportNotes.IN_CHAT` esclude «an injury or a
  pain» dal 03/10 (verificato il 06/10). Diventa una nota solo un dolore scritto nel check-up, dove non c'è nessuno che
  proponga altro.
- ~~Un «annulla» dopo «passato» riapre una seduta di un giorno passato~~: corretto il 06/10, l'annulla tocca solo da
  oggi in avanti (`WeekRearrangementService.fromToday`, DECISIONI 2026-10-06 (4)).
- ~~Una seduta senza km né minuti, un corso, una gara si tacevano~~, e la risposta diceva «nessuna seduta carica questa
  zona»: dal 06/10 si dice cosa manca, con il consiglio di stare attenti e di scrivere in chat (DECISIONI 2026-10-06 (9)).

**Il piano dei lotti 2 e 3** (06/10, con un architetto e un analista funzionale, chiesto da Luca: *«sviscera lotto 2 e
3 e parti»*). Nessuna chiamata al modello in più, nessuna istruzione SQL nuova a parte due colonne.
- **Quale esercizio carica quale zona**: lo schema di movimento del catalogo, più tre regole sull'attrezzo:
  - polso: un peso libero in mano, una trazione o un trasporto, una spinta a corpo libero;
  - collo: spinte sopra la testa, scrollate, trasporti, squat con bilanciere;
  - zona lombare: stacchi, esercizi esplosivi e trasporti, più gli esercizi con il peso libero.

  Un esercizio non collegato al catalogo conta solo se la lettura dice «gambe pesanti» (anca, gluteo, quadricipite,
  ginocchio) o «core»; il resto è «non si sa» e non ha avviso. Il lato non conta in palestra. La tabella la rivede
  Davide.
- **Quanto meno**: le stesse costanti del lotto 1.
  - Da 3 a 5: −20%.
  - Da 6 a 10, nei tre giorni dall'ultimo numero dato: metà, o saltarlo non spuntando le serie. Dopo: −20%.
  - L'arrotondamento è in giù al mezzo chilo (il disco più piccolo di `LoadProgression`).
  - Un esercizio senza kg ha l'avviso senza bottoni.
- **Il tracker**: l'avviso in cima alla carta dell'esercizio, sopra le serie. Ha «Usa 50 kg» / «Tieni 62,5 kg», poi
  «Rimetti 62,5 kg», con il perché, e un segno nella testa della carta («Alleggerito»).
  - Tocca solo le serie non spuntate e non toccate.
  - La scelta resta sulla riga dell'esercizio della seduta (`pain_eased`: non risposto, usa, tieni).
  - Un esercizio alleggerito **non conta per la scheda**: né il carico che si riscrive a «Termina», né la
    progressione, né «l'ultima volta» del coach.
  - Sotto un dolore la domanda dell'aumento del coach non compare.
- **La proposta della chat guarda dentro la scheda**: un ginocchio e un giorno di petto non nominano più la palestra.
  Una scheda che carica la zona, o di cui non si sa, la nomina.
- **La riga sulla home e sulla pagina della scheda**, il giorno della palestra: quali esercizi caricano la zona.
- **«Come va?» sulla home** due giorni dopo l'ultimo numero, con le stesse pillole (un frammento solo per chat e
  home).
  - La risposta va nella chat, come tre righe della conversazione, e una proposta che nasce lì si conferma in chat.
  - Un dolore che non è dell'atleta, o già passato, non scrive niente.
- **Il giorno 7**: sulla carta «Come va?» il bottone «Segnalo fra gli infortuni», se l'ultimo numero è almeno 3.
  - L'infortunio prende zona e lato (due colonne nuove) e la riga del dolore se ne va.
  - Gli infortuni con una zona continuano il consiglio in palestra (−20%) finché non sono guariti.
  - Con dieci infortuni aperti il dolore resta, e la frase porta alla pagina degli infortuni.
- **I DOMS dal check-up**: il check-up più recente delle ultime 48 ore con DOMS 4-5 e una zona.
  - 48 ore dal check-up, che si compila la mattina dopo, sono circa le 72 ore dalla seduta.
  - Le zone del check-up diventano zone del corpo (`SorenessArea.parts()`), solo muscoli.
  - Nel tracker −20%, con il perché; nessuna riga in `pain_reports`. Un dolore sulla stessa zona vince.
  - **Per tutti gli sport** (06/10), non solo in palestra: il −20% anche sulle sedute di corsa, bici, nuoto e Hyrox che
    caricano la zona indolenzita. Dal check-up non c'è una chat: la proposta va sulla home, da mostrare sul mock.

**Deciso da Luca il 06/10** (le risposte consigliate):
- L1: **zona e lato passano all'infortunio, e il consiglio in palestra continua** finché non è guarito (la colonna
  nuova, V145). Altrimenti segnarlo spegnerebbe l'aiuto.
- L2: **le proposte nate sulla home si confermano in chat**: il tocco sulla home scrive nella conversazione, e Sì/No e
  «annulla» sono quelli che ci sono già.
- DOMS: **48 ore dal check-up**, circa le 72 ore dalla seduta.
- L3: **il «Togli per oggi» del riquadro «Gambe pesanti» resta com'è**: è delle gambe pesanti, non del dolore, e si
  rivede quando si tocca quel riquadro.
- Il **metcon dei programmi Hyrox conta come un Hyrox**, tutto il corpo (fatto il 06/10, DECISIONI 2026-10-06 (9)).

**Da rivedere (Davide):** la tabella schema → zone, e quella disciplina → zone (il nuoto oggi non conta il ginocchio, e
la rana lo carica); −20% e metà portati ai kg; un esercizio senza kg (oggi senza bottoni, l'analista propone −20% delle
ripetizioni). Il metcon dei programmi lo ha deciso Luca il 06/10: come un Hyrox.
> **[06/10]** Chiuse: *«Soglie ok»*. Le tabelle, i tagli e l'esercizio senza bottoni restano come sono (DECISIONI
> 2026-10-06 (5)).

**L'ordine**: lotto 2 in quattro commit, poi lotto 3 (DOMS, «Come va?», l'infortunio). Le interfacce nuove si
mostrano prima di `main`.
1. ~~La proposta che guarda la scheda~~: fatto il 06/10 (DECISIONI 2026-10-06 (5)).
2. ~~L'avviso nel tracker~~ e 3. ~~«Usa» con la colonna~~: fatti il 06/10 (DECISIONI 2026-10-06 (7)).
4. ~~La riga sulla home e sulla scheda~~: fatta il 06/10 (DECISIONI 2026-10-06 (11)); la frase della chat che rimanda
   all'allenamento il 06/10 (DECISIONI 2026-10-06 (9)). **Il lotto 2 è finito**; resta il lotto 3.
5. Lotto 3: ~~i DOMS in palestra~~, fatti il 06/10 (DECISIONI 2026-10-06 (12)); ~~«Come va?» sulla home~~, fatto il
   06/10 (DECISIONI 2026-10-06 (13)); ~~l'infortunio al giorno 7~~, fatto il 06/10 (DECISIONI 2026-10-06 (14), V145);
   ~~i DOMS sulle altre discipline~~, fatti il 06/10 (DECISIONI 2026-10-06 (15)). **Il lotto 3 è finito.** I mock li ha
   approvati Luca il 06/10.

**Se non si fa** (il lotto 3). I lotti 1 e 2 reggono da soli, ma nessuno richiede com'è andata: un dolore resta aperto,
con il suo consiglio, finché l'atleta non dice «passato»; dopo sette giorni nessuno propone di segnarlo come
infortunio; e i DOMS del check-up non cambiano niente, in nessuno sport.

## 37. Le schede per tutti gli sport, e il piano fatto di schede — *deciso (08/10), L1-L4, L6 e L7 fatti (09/10)*

**Stato:** chiesto da Luca l'08/10: *«vorrei estendere il concetto di scheda a tutti gli sport [...] e vorrei fare sì che un
piano di allenamento non sia altro che una o più schede protratte nel tempo per x settimane o per un tempo indefinito e
che volendo possano portare ad un obiettivo»*. Quattro mock (la libreria di tutti gli sport, una scheda di corsa a
blocchi, «Nuovo piano» con le schede nei giorni, la pagina del piano in corso), poi le domande di un architetto e di un
analista funzionale (sola lettura sul codice) e dodici risposte di Luca, tutte sulla raccomandazione; la tredicesima decisione è sua, lo stesso giorno. È anche la §3.1
(«la seduta strutturata»), che finora non era partita.

**Il disegno.** I quattro mock dell'08/10 sono la direzione dell'interfaccia (Luca: *«il mock che avevi fatto era molto
bello»*): la libreria con il filtro degli sport e «Esegui» in coda, la scheda a blocchi con il totale in fondo, «Nuovo
piano» con le schede nei giorni, la durata a quattro scelte e l'obiettivo, la pagina del piano con «Settimana N di M» e lo
stato di ogni seduta. Ogni lotto li rifà sui dati veri e li mostra prima di `main`.

**Le decisioni (08/10).**
1. **I piani convivono.** «Nuovo piano» chiede «Lo compongo con le mie schede» o «Me lo scrive Myono» (il generatore di
   oggi, che resta com'è). Stessa lista e stessa tabella (`macro_cycles` con un tipo in più); il generatore che scrive
   schede è un lotto dopo.
2. **Modificare una scheda cambia le sedute future non fatte**; il passato resta com'era. Una scheda usata da un piano
   attivo non si elimina finché non la si toglie dal piano.
3. **Una scheda non di palestra è fatta di blocchi semplici, un livello**: tipo (riscaldamento, lavoro, recupero,
   defaticamento), ripetizioni, distanza o tempo, bersaglio, recupero; al più ~20 blocchi. Hyrox: corsa più stazioni da
   un elenco chiuso. Ordine: corsa, nuoto, Hyrox, il resto. La palestra resta a esercizi e serie.
4. **«Esegui» su una corsa:** la scheda si legge, la chiude l'orologio come oggi, e c'è «Fatta» a mano. Il confronto
   blocco per blocco con i giri del `.FIT` è un lotto dopo; niente tracker GPS. *Cambiata il 09/10: «Esegui» apre il
   tracker delle schede a blocchi, e «Fatta» se n'e' andato (DECISIONI 2026-10-09 (12)). E il 10/10: il GPS nell'app c'è,
   per la corsa dal vivo, per chi non ha un orologio (§40, DECISIONI 2026-10-10 (11)).*
5. **La settimana tipo**, ripetuta: ogni giorno zero, una o due schede. Settimane A/B e rotazioni dopo.
6. **«Sempre» è una finestra mobile:** quattro settimane scritte in calendario, le successive aggiunte all'apertura
   dell'app e di notte, a fette, senza modello; il piano si ferma da solo dopo qualche settimana senza sedute fatte.
7. **Un solo piano di schede attivo per volta** (può avere più sport); i giorni occupati si saltano e la pagina lo dice;
   le sedute scritte a mano non si cancellano mai.
8. **La pausa toglie le sedute future non fatte**; alla ripresa si riscrivono da oggi, le settimane restano ferme e la
   fine si sposta (una gara no). «Modifica il piano» cambia solo il futuro e non tocca le sedute spostate, saltate o fatte.
9. **L'obiettivo è una data segnata (gara o evento):** il piano finisce lì, l'ultima settimana è di scarico e i due
   giorni prima facili; per maratona, mezza e Hyrox Myono suggerisce anche il suo piano. Il risultato senza data dopo.
10. **La bici diventa una disciplina vera, in un lotto suo** dopo corsa, nuoto e Hyrox.
11. **Le schede che propone Myono le scrive Java** da modelli fissi (lento, ripetute, soglia, lungo, vasche) con i passi
   dell'atleta: costo zero di modello. Dopo: la foto di una scheda di corsa; il modello che sceglie fra candidati.
12. **«Carico che cresce» usa i numeri già approvati il 03/10** (`PlanWriter`: +7% a settimana, blocchi 3+1, tetto +25%,
   nuoto +30%), arrotondati per unità, finché Davide non li rivede; in palestra resta la progressione per esercizio.

13. **«Programma una settimana» se ne va: si fa tutto con i piani** (Luca, 08/10: *«voglio togliere la funzione programma
   settimana, si fa tutto tramite piani»*). Escono la pagina `/programmazione` con la settimana proposta dal coach
   (chiedila, accettala, spostala, scartala: `/planned/propose*`), lo strumento del coach che la propone in chat, il
   passo della settimana proposta nell'ingresso e gli inviti a «pianificare la settimana» (il riepilogo della domenica e
   del lunedì). **Resta** il foglio «Nuova seduta» per una seduta sola, che oggi vive su `/programmazione`: si sposta nel
   calendario, e il «+» di un giorno e «Aggiungi attività» della home ci portano lì (default, da confermare). Lotto L7,
   dopo L2: prima deve esserci il piano di schede che ne prende il posto. Codice, dati e chiavi della proposta escono
   insieme (niente codice morto), la tabella delle proposte con una migrazione che la svuota e la toglie. *Fatto il
   09/10 senza la migrazione: le tabelle restano finché Luca non decide di toglierle (DECISIONI 2026-10-09 (7)).*

**Da decidere dopo, con un default:** i dati di oggi restano come sono (le schede esistenti diventano «Palestra» e si
possono cambiare; i piani generati e le sedute del builder non si convertono); i bersagli sono fissi per le schede
scritte a mano e relativi (zona, passo calcolato da Java) per quelle di Myono.

**Già deciso dal repo, vale per ogni lotto.** Ownership nella query e l'atleta in ogni chiave di cache; il legame
piano→scheda porta `user_id` con una chiave composta, come `activity_laps` (serve `UNIQUE(user_id, id)` su
`training_plans`). Migrazioni in avanti su tabelle piene, `lock_timeout`, la riga dei checksum, ogni valore nuovo di un
enum nel suo `CHECK`, ogni chiave esterna indicizzata, «chi cancella e quando» scritto; nessun rinomino (`training_plans`
resta la scheda, `macro_cycles` il piano). Il calendario sono le righe di `planned_sessions`, scritte da `PlanCalendar`
e idempotenti; i tetti restano (200 sedute aperte, 366 giorni, 50 schede). Ogni tabella nuova in
`AccountResetRepository.TABLES` e in `scripts/export-athlete.sql`. Java decide, il modello non calcola numeri; ogni
chiamata passa da `AiBudgetGuard`. Prova vista fallire, `*IT` per ogni query, documenti nello stesso commit, mock prima di
`main`.

**I lotti, ognuno rilasciabile da solo.**
- ~~**L1 — Le schede per tutti gli sport.**~~ *Fatto (08-09/10): lo sport della scheda e i blocchi (V149), l'editor, la
  libreria con il filtro, «Nuova scheda», la seduta legata a una scheda del suo sport e «Fatta» a mano (DECISIONI
  2026-10-08 (19) e 2026-10-09 (1)).* `training_plans.sport` (default palestra) e `training_plan_blocks`; l'editor a
  blocchi; la libreria con il filtro e il riassunto calcolato in Java; una seduta di qualunque sport legata a una
  scheda; «Fatta» a mano. Niente modello.
- ~~**L2 — Il piano di schede a durata fissa.**~~ *Fatto (09/10): V150, `/piani/schede/nuovo` e la pagina del piano dai mock 3
  e 4 (DECISIONI 2026-10-09 (3)).* Il tipo del piano, la settimana tipo (giorno → schede), la scrittura in
  calendario con i giorni occupati, la gara con lo scarico, la pagina «Settimana N di M» con una query per data.
- ~~**L3 — Il carico che cresce.**~~ *Fatto (09/10): V151, `LoadGrowth`, la riga e il «(+1)» sulla pagina (DECISIONI
  2026-10-09 (4)); i numeri restano da rivedere con Davide.* Una classe senza database con le regole (quelle approvate, poi
  Davide), le sue prove, il «(+1)» sulla pagina.
- ~~**L4 — «Sempre», pausa e modifica.**~~ *Fatto (09/10): V152, la finestra mobile di notte e all'apertura, la pausa, «Modifica
  il piano», le sedute toccate (DECISIONI 2026-10-09 (5)).* La finestra mobile (all'apertura e di notte, in `OPERAZIONI.md`),
  `PAUSED` nel `CHECK`, la riscrittura che rispetta le sedute toccate (serve sapere quali ha spostato l'atleta).
- **L5 — Esecuzione e dolore.** *In parte (09/10): la scheda nel prompt in forma compatta (L1), e la seduta accorciata che
  il coach non confonde con la scheda intera (DECISIONI 2026-10-09 (6)). Il tracker «Esegui scheda» per gli altri sport
  e' fatto (09/10, V154, DECISIONI 2026-10-09 (12): una carta per blocco, una riga per ripetuta, la seduta fatta con
  «Termina»). «Trend tempi» e «Chiedi al coach» sul blocco sono fatti anche loro (09/10 sera, V155, DECISIONI
  2026-10-09 (13): Luca, *«Tutti e due subito»*; «Chiedi al coach» tolto il 02/11, DECISIONI 2026-11-02 (20)). Il confronto con i giri e' fatto anche lui (09/10 sera, V156, DECISIONI 2026-10-09 (17)); restava cosi', messo in lista da Luca il 09/10 (*«Dopo, in lista»*): a fine seduta l'attivita'
  dell'orologio (.FIT o telefono) si abbina alla seduta, i giri riempiono i tempi non scritti (quelli scritti restano) e una
  riga dice quante ripetute sono state nel passo; il mock e' lo scatto «corsa finita con i giri». Se non si fa, i tempi si
  scrivono a mano. E resta la regola di Davide su quando una scheda vale come fatta e su come il dolore accorcia i
  blocchi.* Il confronto con i giri, il
  dolore sui blocchi, la scheda della seduta nel prompt in forma compatta.
- **Il confronto con la scheda senza «Esegui», per gli sport di distanza** (in lista per decisione di Luca, 09/10 sera:
  *«Lascia com'è»*, *«In lista»*). Il ragionamento di Luca: per corsa, trail, camminata, trekking e nuoto chi ha battito e
  cadenza fa partire l'allenamento sull'orologio o sull'app che li registra, e Myono lo pesca e lo interpreta; la palestra
  invece si usa senza niente di esterno. La proposta: l'allenamento dell'orologio, nel giorno di una scheda a blocchi, crea
  da solo la seduta riempita dai giri e la carta «Dall'orologio», senza aprire il tracker; «Esegui» resta per palestra,
  Hyrox, CrossFit e OCR, dove l'orologio non misura le stazioni. Il codice c'è quasi tutto (`WatchLaps`): cambia chi apre
  la seduta. Se non si fa, il confronto con i giri c'è solo per chi ha premuto «Esegui scheda». Il GPS nell'app non serve
  a questo (DECISIONI 2026-10-09 (17)); dal 10/10 c'è per la corsa dal vivo, e le ripetute dal vivo sono il lotto 2 della §40.
- ~~**Le serie dentro ai blocchi**~~ *Fatto (09/10, V157): ogni blocco ha le pastiglie «Distanza | Tempo» e una riga per
  serie con i metri o il tempo, il passo e il recupero, «+ Aggiungi serie» e la X; «Esegui» scrive una ripetuta per serie con
  il suo piano, e trend, giri, storico e coach lo leggono (DECISIONI 2026-10-09 (18)).*
  - **Togliere le colonne vecchie dei blocchi** (`training_plan_blocks.repeats`, `distance_m`, `duration_s`, `target`,
    `recovery_s`): da V157 non si scrivono più, e restano solo perché il contenitore di prima le legge durante il rilascio.
    Una migrazione sola, quando V157 è in produzione da qualche giorno (OPERAZIONI.md, V157). Se non si fa, cinque colonne
    ferme a com'erano l'09/10 che chi legge il database prende per vere.
- **L6 — Myono propone schede.** *I modelli in Java fatti il 09/10 (DECISIONI 2026-10-09 (2)); la foto fatta il 09/10,
  con lo sport come primo passo di «Nuova scheda» (DECISIONI 2026-10-09 (10)); resta il modello che sceglie, che per gli
  sport a blocchi e' la carta «Me la scrive Myono», oggi «A breve».* I modelli in Java; poi la foto, poi il modello che sceglie. Dopo, la bici (lotto suo).
  - **«Me la scrive Myono» per gli sport a blocchi** (in lista per decisione di Luca, 09/10: *«In DA-FARE»*). **Fatta il 25/11
    per Hyrox e CrossFit**, dal catalogo degli allenamenti (DECISIONI 2026-11-25 (9)); quello che segue resta per corsa, nuoto e
    gli altri. Oggi la carta
    c'e', spenta e «A breve», nel passo «Come» di corsa, nuoto, OCR e degli altri. Il primo giro sarebbe come la palestra:
    Java imposta la scheda (i modelli di L6, adattati al livello e ai passi dichiarati), il modello sceglie e spiega, e
    l'atleta la vede nel passo «Scheda» prima di crearla. **Prima servono le regole di Davide**: per livello e per sport,
    quante ripetute e di che lunghezza, a che ritmo rispetto al chilometro secco o alla soglia, quanto recupero, e quanto
    dura una seduta. Se non si fa, chi corre o nuota ha solo i modelli fissi e la foto, e la carta resta «A breve».
- ~~**L7 — Via «Programma una settimana».**~~ *Fatto (09/10): la pagina, la proposta, lo strumento del coach, il passo
  dell'ingresso e l'avviso della domenica e del lunedì sono usciti; «Nuova seduta» sta sull'agenda (`/planned?nuova=`), con
  la riga «Programma una seduta» (DECISIONI 2026-10-09 (7)). Le tabelle `plan_proposals` e `plan_proposal_sessions` e la
  colonna `user_disciplines.same_day_as` se ne sono andate con V153, l'informativa è alla 1.14 e la pagina di presentazione
  dice il piano fatto di schede (DECISIONI 2026-10-09 (9)).* Dopo L2: la proposta della settimana, lo strumento del coach,
  il passo dell'ingresso e gli inviti escono; «Nuova seduta» resta, nel calendario.

**I rischi.** Lo stesso nome per due cose nel codice («plan» è la scheda, «cycle» il piano). `PlanCalendar.write`
cancella e riscrive da oggi, e perderebbe gli spostamenti dell'atleta (L4). `PlanCalendar.week` legge tutte le sedute
del piano: per «Sempre» va riscritta per data. L'abbinamento «fatta» è per giorno e sport, non per scheda. Una seduta
alleggerita dal dolore e una scheda mostrata intera direbbero due numeri: prima di mettere i blocchi in calendario serve
una regola minima.

> **[03/11]** Risposte di Luca alle domande qui sotto, e le regole proposte dove ha delegato (*«crea te una logica algoritmica
> sensata»*): `docs/lavoro/SCHEDE-A-BLOCCHI.md`. Il fartlek resta in sospeso. Nel codice non c'è ancora niente.

**Per Davide.** Come cresce il carico per sport (cosa cresce in una scheda a blocchi: volume, ripetute, mai il passo?);
lo scarico ogni 4ª; lo scarico prima della gara per distanza; le zone (dalla FC massima, dal passo di un test); cosa
misura una scheda per sport; quando una scheda vale come fatta; pausa e settimana saltata (ripeti o vai avanti); il
dolore su una seduta a blocchi (si accorcia il lavoro, o la qualità diventa un lento); il fartlek fra i modelli di corsa
(otto tratti da 2′ al passo della soglia, 2′ di corsa lenta fra uno e l'altro: i numeri provvisori del 09/10).

**Se non si fa.** La scheda resta solo della palestra, la corsa resta una riga con km e una nota, e un piano resta
qualcosa che solo Myono sa scrivere: l'atleta che ha già la sua settimana non la può mettere in Myono se non seduta per
seduta.

## 38. Le analisi: caricarle, tenerle a storico, vederne l'andamento — *in lista (09/10)*

**Stato:** proposta di Davide, il 09/10, messa in lista da Luca (*«Metti in da fare»*). Le sue parole: *«Potremmo mettere
anche una sezione in cui caricare e mettere a storico le analisi»*, *«Carichi file o foto»*, *«Registra tutto come i dati
allenamenti»*, *«E poi uno storico con grafici di andamento»*, *«Vedi come sono evoluti i valori»*. Niente è deciso oltre
a questo: la sezione, il caricamento da file o da foto, i valori a storico, i grafici.

**Cosa sarebbe.** Una pagina «Analisi» (esami del sangue e simili): si carica il referto, in PDF o in foto, e ne
escono i valori, con la data del prelievo, l'unità e l'intervallo di riferimento scritto sul referto. Ogni valore ha il
suo storico, come i pesi: un grafico per valore (la ferritina, la vitamina D, l'emoglobina…) e l'elenco dei referti.

**Già deciso dal repo, e cambia il disegno.**
- **Le foto si leggono e si buttano** (regola del `CLAUDE.md` in radice), e così il PDF: restano i valori, non il file.
  Tenere il referto è una decisione nuova di Luca, con conservazione, informativa e volume (come §13.2 per il GPS).
- **Sono dati sulla salute, la categoria più protetta**: serve un consenso esplicito suo, come quello per i dati del
  telefono (`health_consents`), l'informativa aggiornata, e l'export e il reset che li portano via.
- **Niente diagnosi, mai** (`SecureCoachPrompt.HEALTH_BOUNDARY`): l'app mostra i valori e l'intervallo che dice il
  referto, e non li giudica; il coach non li interpreta e non consiglia integratori o farmaci. Se il coach li legge
  per l'allenamento (una ferritina bassa e la fatica) è una decisione a sé, con Davide e con il controllo del server.
- **La lettura del referto costa una chiamata al modello**: passa da `AiBudgetGuard`, con un tetto suo al giorno; i
  valori letti si confermano a mano prima di salvarli, come i pasti dalla foto.

**Da decidere.** Il file si tiene o no; quali valori riconosciamo (un elenco chiuso con le unità, o qualunque riga del
referto); l'inserimento a mano oltre al caricamento; se il coach li vede; dove sta la pagina (sotto «Salute», accanto a
peso e check-up). **Per Davide:** quali valori contano per un atleta e ogni quanto si rifanno.

**Se non si fa.** Le analisi restano fuori dall'app, in una cartella o nelle foto del telefono, e l'andamento di un
valore si ricostruisce a mano confrontando i referti.

## 39. Il multisport del `.FIT` di Garmin, letto tutto — *in lista (10/10)*

**Stato:** messo in lista il 10/10, alle domande dopo la fusione della scheda con l'orologio (`docs/DECISIONI.md`,
2026-10-10 (5)): Luca ha lasciato scegliere, e delle tre letture dei dispositivi le due piccole sono state fatte subito
(l'HIIT e il trail del `.FIT`); questa è la grande.

**Cosa sarebbe.** Un file multisport ha una sessione per frazione (corsa, cambio, cardio, corsa…), e
`GarminFitParser` legge solo la prima, con la sua sola durata. Si leggerebbe la sessione intera: l'inizio della prima, la
fine dell'ultima, la durata e la distanza sommate, il battito su tutte, lo sport della frazione più lunga o un sport per
il multisport. Su Garmin un Hyrox si registra così (corsa e cardio ripetuti; dal 2026 i Forerunner 970/570 accettano
anche forza e cardio come frazioni), e così un duathlon.

**Perché.** Oggi un Hyrox in multisport caricato come `.FIT` arriva come cinque minuti di corsa: nello storico è una corsa
corta, il carico e le calorie dell'ora intera si perdono, e con la scheda Hyrox non si unisce (la frazione ha in comune un
sedicesimo della seduta, sotto la metà).

**Da decidere.** Che sport ha l'allenamento intero; se le frazioni restano come giri (`activity_laps`). **Da provare su un file
vero** prima di scrivere codice: un Hyrox in multisport di un Forerunner, caricato come `.FIT`.

**Se non si fa.** Chi registra l'Hyrox in multisport continua a vederlo come cinque minuti di corsa (dal `.FIT`), con la
scheda Hyrox accanto, separata.

## 40. Gli allenamenti in esecuzione: i moduli dal vivo — *deciso (10/10), lotti 1, 1b e 2 fatti*

**Stato:** il «Documento Funzionale Allenamenti» di Luca e i suoi mockup (10/10), in sei lotti; ognuno con l'analisi della
squadra (architetto, funzionale, sicurezza), le prove, lo scan e le correzioni prima del rilascio. Le regole e il lotto 1
in `docs/prodotto/ALLENAMENTI-IN-ESECUZIONE.md`, le decisioni in `docs/DECISIONI.md` 2026-10-10 (11).

- ~~**Lotto 1: corsa, trail e bici dal vivo**~~ *Fatto (10/10): il GPS del telefono a schermo acceso, la posizione che non
  lascia il telefono, «Salva» o «Elimina», la seduta finita con i suoi totali (V158), lo schermo acceso nell'app. Lo scan
  della squadra e le sue correzioni lo stesso giorno (DECISIONI 2026-10-10 (11), «Lo scan del lotto 1»).*
- ~~**Lotto 2: le ripetute dal vivo.**~~ *Fatto il 12/10, da rilasciare insieme all'anello grande e ai nomi (DECISIONI
  2026-10-12 (3)): un'attività di corsa o di trail serie per serie col GPS, con i bottoni dei mock 2a-2f. **Per Davide:** la
  soglia di 10,5 m/s oltre la quale i metri di una serie non sono veri, e se una serie saltata conta come fatta.*
- **Lotto 3: Hyrox dal vivo.** *Fatto in parte il 03/12 (DECISIONI 2026-12-03 (8)), sulla pagina delle ripetute: la corsa col
  GPS o chiusa con un tocco, le stazioni con il tempo che cresce e un tocco, un tempo per blocco salvato, e le ripetizioni e i chili
  nei loro campi (V272). Il cambio fra due blocchi sta dentro il blocco dopo (Luca, 03/12).* **Resta** dei mock 3a-3d di Luca
  (12/10): la stazione a ripetizioni con l'anello verso le ripetizioni, e TRANSIZIONE arancione, che con il cambio dentro il
  blocco dopo non c'è più - da confermare con Luca.
- ~~**Lotto 4: CrossFit e circuiti.**~~ *Fatto il 04/12 (DECISIONI 2026-12-04 (4) e (5)), con l'OCR, sulla pagina dell'Hyrox: gli
  esercizi a tocco con il tempo che cresce (il For Time, con STOP come «Termina WOD»), la corsa col GPS (il Murph), un tempo per
  blocco salvato; e AMRAP ed EMOM come formato del blocco (V273): l'AMRAP con «Giro completato», «Tempo scaduto» e i giri
  salvati, l'EMOM con «Fatto» e il riposo fino allo scoccare.* **Promemoria, dal 06/12**: togliere il lettore del corpo di prima
  della V273 (`IntervalsBodyBefore`, `OPERAZIONI.md` §6.1quinquies), quando il registro non lo mostra più.
- ~~**Lotto 5: lo schermo spento.**~~ *Fatto il 15/10 (DECISIONI 2026-10-15 (1)): su Android un servizio in primo piano
  senza `ACCESS_BACKGROUND_LOCATION`, su iPhone «mentre la usi» con la modalità in sottofondo; la pagina riprende i punti
  del telefono. **Arriva con un'app nuova**: da compilare (il workflow `mobile`, fermo per il pagamento di GitHub, o in
  locale), da provare su un telefono vero per lato, e da pubblicare con la dichiarazione di Play per il servizio di
  posizione e la spiegazione ad App Review per la modalità in sottofondo (`OPERAZIONI.md` §9bis).*
- **Lotto 6: la fusione, rivista per famiglie.** «Solo Myono: alcuni dati mancano; Myono e un dispositivo: si fondono; solo il
  dispositivo: i suoi dati». L'analisi del 10/10 ha trovato otto difetti della fusione di oggi, da chiudere con una regola
  sola: il passo di un Hyrox unito a un dispositivo di un altro sport; le calorie fra fusione e ricostruzione; il pareggio
  sull'ora d'osservazione; l'etichetta «Stima/Misurato» del monitor; il passo di una seduta a blocchi (metri spuntati su
  tutta la durata); trail ed escursione contro corsa e camminata, che restano due (vale anche per la corsa dal vivo: un trail
  sul telefono e una corsa dell'orologio); i giri dell'orologio che spuntano ripetute non corse; una serie del telefono che
  bloccherebbe quella dell'orologio.

- ~~**Lotto 1b: la corsa dalla home, la vibrazione, i km del tapis roulant**~~ *Fatto (10/10, DECISIONI 2026-10-10 (13)):
  una vibrazione a PAUSA, due a RIPRENDI, tre al bersaglio; «Corsa in corso · Torna alla corsa» sulla home; «Inizia» nella
  carta di oggi; la voce del menu verso la scelta; i km del tapis roulant, dei rulli o della cyclette scritti a mano (V159);
  la pagina di prova della vibrazione tolta (S-266).*
  - ~~**Promemoria, dal 13/10 alle 02:08**~~ *Superato il 13/12: `RunBodyBefore` ora legge il corpo del lotto 1b, e si toglie 48 ore
    dopo il rilascio della traccia della corsa (`OPERAZIONI.md` 6.1decies).* (48 ore dopo il deploy del lotto 1b, l'11/10 alle 02:08): togliere il corpo di prima del
    salvataggio (`LiveWorkoutController.RunBodyBefore`, `RUN_READER_BEFORE`, la riga del registro e la prova
    `theBodyOfBeforeStillSaves`), quando il registro non mostra piu' `Live run sent with the body of before lot 1b`: legge
    le pagine aperte prima del lotto 1b, e dopo 48 ore una copia di prima non c'è piu' (`OPERAZIONI.md`, V159).
  - **Un'app nuova da pubblicare** per la vibrazione nell'app (VIBRATE su Android, `haptic` su iPhone): Luca.

**Deciso da Luca dopo lo scan del lotto 1** (10/10, alle domande; DECISIONI 2026-10-10 (11)): niente riga «Palestra» fra le
modalità; la seduta di qualità senza scheda resta la corsa libera fino al lotto 2; in bici la velocità in km/h; la
precisione del GPS a 50 m come le altre app, le soglie di velocità come sono; un orologio dimenticato acceso si unisce alla
corsa; la foto di un orologio in chat vince sul GPS del telefono.

**Ancora da decidere:** niente per il lotto 1b (il menu e i km a mano sono decisi e fatti). Davide può rivedere le soglie
(oggi quelle delle altre app).

**Se non si fa.** Le ripetute, l'Hyrox e il CrossFit si eseguono con il tracker di oggi, spuntando a mano; la corsa a schermo
spento si registra con un orologio.

## 41. Dieci screenshot dai grafici di un allenamento: solo per chi ha l'abbonamento — *deciso (13/10), in attesa dell'abbonamento vero*

**Chiesto da Luca il 13/10:** *«Alza limite upload foto nei grafici a 10 ma segnati che sta solo per utenti premium»*.

**Oggi.** Dal «+» dei grafici di un allenamento (il foglio «Carica i dati dell'allenamento») si caricano fino a dieci
screenshot, **per tutti** (`ChatService.MAX_WORKOUT_PHOTOS`); in chat restano cinque (`MAX_PHOTOS`). Per tutti
perché gli abbonamenti sono un segnaposto, e la regola della casa è che non si presentano come funzionanti: legare i dieci a
un piano che nessuno può comprare vorrebbe dire darli solo a chi ha `users.plan = PAID` scritto a mano.

**Da fare quando l'abbonamento è vero.** Chi non ce l'ha torna a cinque anche dal «+»; il controllo è in un punto solo,
`ChatService.ask`, dove il tetto si sceglie da `onto`, e il piano dell'atleta si legge da lì (o lo passa il controller).
La frase del rifiuto per chi non è premium dice che con l'abbonamento sono dieci, e porta all'abbonamento.

**Se non si fa.** Dieci immagini per tutti dal «+»: costano di più nel prompt (ogni immagine è nella richiesta al
modello), ma restano una domanda sola nel conto delle foto (`AiBudgetGuard.photoAllowance`), quindi i tetti del giorno
reggono.

## 42. Le voci aperte della revisione del codice del 22/10 — *verificate e chiuse (23-24/10); resta una prova sul telefono*

**Cos'è.** Prima di portare su `main` i rami `osservazioni` e `tira-per-aggiornare` una revisione del codice ha trovato 19
problemi. Corretti prima del rilascio, il 22/10, solo i tre che rovinavano le note degli atleti senza ritorno (il filtro del
dolore che tagliava le parole e cancellava le date, e le note chieste dall'atleta riunite: DECISIONI 2026-10-22 (2));
*«gli altri se ne occuperà poi Luca»*. Il 23/10 verificati uno per uno sul codice di oggi, e corretti quelli che Luca ha
scelto (DECISIONI 2026-10-23 (12)).

**Fatto il 23/10:** ~~gli otto del cerchio che ricarica~~ (lavoro non salvato, secondo dito, menu aperto, solo nell'app,
misura al primo tiro, «riduci movimento», il controllo dei gesti, i commenti); ~~l'annulla che lascia la seduta
«spostata»~~; ~~la regola «una lettura per giorno» in query scritte a mano~~ (una prova le tiene uguali: erano sei, non
tre); ~~il javadoc della compattazione notturna~~.

**Resta, in attesa di Luca:**
- ~~**La riunione notturna delle note «una volta sola»**~~: **tolta il 23/10** (Luca: *«toglila adesso»*; DECISIONI 2026-10-23
  (13)): aveva finito il suo lavoro, e le sue tre voci si chiudono con lei. ~~La sua tabella~~: tolta il 24/10 in due
  rilasci, prima il reset e poi la V173.
- ~~**La riunione di giorno nelle 30 letture delle note**~~: **chiusa senza correggerla il 24/10** (Luca: *«Chiudila, non
  correggere»*; DECISIONI 2026-10-23 (12)).
- **Il cerchio su iPhone**: nel rimbalzo di iOS può finire dietro la barra. Da guardare su un telefono vero.

## 43. Lo storico del telefono di prima della prima sincronizzazione — *in lista (23/10)*

**Cos'è.** La pagina dell'andamento di calorie, passi e sonno (DECISIONI 2026-10-23 (4)) parte dalla prima
sincronizzazione meno una settimana: il telefono manda al più gli ultimi sette giorni per lettura. La richiesta era
*«da prima sincronizzazione (anche in base ai dati importati esternamente)»*: Apple Salute e Health Connect hanno mesi o
anni di passi, sonno e calorie.

**Cosa servirebbe.** Una lettura una tantum più lunga alla prima sincronizzazione (per esempio dodici mesi, il tetto di
quanto si tiene: S-188) nel pezzo nativo (`readSteps`, `readSleep`, `readEnergy` con un intervallo più lungo), un
caricamento a lotti verso il server (oggi un caricamento ha al più sette giorni: `validateResult`), e una build nuova
dell'app per iPhone e Android.

**Perché non adesso.** Scelto il 23/10: *«per ora i dati che ci sono»*. Vuole la build nativa, e cambia quanto si legge
dal telefono al primo consenso: l'informativa va riletta.

**Se non si fa.** La pagina si riempie da sola, una settimana alla volta; chi ha appena collegato il telefono vede una
curva corta.

## 44. ~~I valori di produzione nel file, non su Railway~~ — *fatta (23/10)*

**Cos'era.** Luca, 23/10: *«Ma non posso tenere tutto su application properties? Tranne le variabili sensibili che invece
vanno messe nel server?»*, e poi *«procedi, elimina le variabili non più usate su railway»*. I tetti, il modello e gli
interruttori di produzione erano variabili su Railway che scavalcavano il valore del codice.

**Fatto il 23/10** (`docs/DECISIONI.md` 2026-10-23 (11)). I valori sono stati letti da Railway con quello che il
connettore dà - i nomi, i log, il dominio - e i due che non si vedevano chiesti a Luca: 1000 chiamate confermato, e
`SUPPORT_EMAIL` resta su Railway (*«Ma non avevamo detto che le email rimangono su railway?»*).
- `application-prod.properties` scrive fissi i cinque valori che in produzione sono diversi (le 1000 chiamate, i 10
  milioni di token, il pilota della Salute acceso, `https://www.myono.it,https://www.‹nome-di-prima›.it`, `/data/fit`); il modello, l'orario della notte
  e la soglia delle richieste lente, uguali al codice, stanno in `application.properties`.
- Su Railway restano `OPENAI_API_KEY`, `DB_URL`, `DB_USER`, `DB_PASSWORD`, le email (`SUPPORT_EMAIL` e, dal 22/11,
  `ADMIN_ACCOUNTS` al posto di `AI_UNLIMITED_ACCOUNTS` e `AI_CONTEXT_ACCOUNTS`) e le `RAILWAY_*`.
- `TheProductionFileHoldsNothingSecretTest` rifiuta nel file di produzione una chiave, una password, un'email o una
  variabile; `TheLimitsPageIsCurrentTest` legge la colonna «Produzione» di `LIMITI.md` come la legge la produzione.
- `OPERAZIONI.md` §6.3 dice cosa sta sul server e cosa nei due file.

**E le variabili su Railway, tolte da Luca la sera stessa**, dopo il deploy: `AI_DAILY_PLATFORM_CALL_CAP`,
`AI_DAILY_PLATFORM_TOKEN_CAP`, `APP_AI_CHAT_MODEL`, `APP_AI_INSIGHT_CRON`, `APP_PUBLIC_BASE_URL`, `APP_SLOW_REQUEST_MS`,
`APP_STORAGE_PATH`, `HEALTH_SYNC_ENABLED` (rilette dal connettore: non ci sono più). Andavano tolte davvero, e non solo per
ordine: le quattro `APP_*` hanno il nome di una proprietà, e Spring le avrebbe lette ancora al posto dei file.

## 45. Il menu laterale da rivedere — *fatta (25/10)*

**Fatta il 25/10**: la home e sei gruppi, dai mock la B (`docs/DECISIONI.md`, 2026-10-25). Sotto, la voce com'era.

**Cos'è.** Nel menu, le Azioni rapide hanno solo il check-up: il 24/10 ne è uscito «Inizia un allenamento», che apre la
stessa pagina di «Le mie schede» (`docs/DECISIONI.md` 2026-10-24 (6)). Alla domanda se tenerle, toglierle o aggiungerne,
Luca: *«Menù laterale da rivedere in da fare»*. Quindi non solo le Azioni rapide: tutto il menu, voci, gruppi e ordine,
dopo che «Scegli la scheda» ha preso il posto della libreria e del passo «Che sport è?».

**Cosa servirebbe.** Un giro di mock del menu intero, con le voci di oggi raggruppate per quello che si fa (allenarsi,
mangiare, misurarsi, lo storico, l'account); la scelta di Luca; poi `AppSection` e il cassetto del layout, con le prove
del cassetto (`TheDrawerRendersTest`, `TheDrawerHasTheMockGroupsTest`).

**Perché non adesso.** Deciso così il 24/10: è un ripensamento, non una correzione, e va fatto con i mock davanti.

**Se non si fa.** Il menu funziona com'è: una sezione con una voce sola, che si legge come un avanzo.

## 46. ~~Il recupero in una riga sotto ogni sessione, a tempo o a distanza~~ — *fatta (26/10)*

Luca, 26/10: *«Il recupero mettilo in una riga a parte del blocco, così si può scegliere se a secondi o a distanza come per
le attività»*; dei due mock scelta la B, e lo stesso giorno *«Fai punti b recupero in riga»*. Fatta con la V179: la riga
«REC» sotto ogni sessione con il valore e il modo, le pastiglie «Il recupero si misura a», il recupero a distanza dal vivo
col GPS e nel tracker (`docs/DECISIONI.md` 2026-10-26 (15)).

**Resta**: togliere `training_plan_blocks.recovery_mode` con una migrazione nel rilascio dopo (`OPERAZIONI.md`, V179).

## 47. ~~Le spaziature dell'app in multipli di 8, sempre le stesse~~ — *fatta (29/10)*

**Fatta il 29/10**: dei due mock (A, solo multipli di 8; B, con il 4 per gli spazi fitti) Luca ha scelto la B, *«Implementa B»*
(`docs/DECISIONI.md` 2026-10-29 (2)). Sotto, la voce com'era.

### La voce, com'era

Luca, 28/10: *«Nell'app usa spaziature multiple di 8, sempre le stesse, fai mock prima per vedere se va bene, per ora tienilo
in da fare»*.

**Cos'è.** Oggi i margini, le imbottiture e gli spazi fra gli elementi in `app.css` sono una trentina di misure diverse:
contati il 28/10, i piu' usati sono 12, 10, 8, 6, 14, 4, 16, 2, 18 e 13 pixel, e poi 5, 3, 9, 7, 11, 12,5, 15, 22, 26, 34.
La richiesta e' una scala corta di multipli di 8 (8, 16, 24, 32, piu' forse 4 per i dettagli fitti), scritta una volta come
gettoni in `:root` (come i passi `--passo-carta` e `--passo-sezione` che ci sono gia') e usata ovunque al posto dei numeri.

**Cosa servirebbe.** Un mock della home e di una scheda a 360 e 390, prima e dopo, con la scala proposta; la scelta di
Luca; poi la sostituzione regola per regola, con una prova che rifiuta una misura fuori scala (come `TwoWeightsPerFontTest`
per i pesi), e le catture di ogni pagina, perche' 12 che diventa 8 o 16 sposta tutto.

**Perche' non adesso.** Deciso cosi' il 28/10: va visto prima nel mock.

**Se non si fa.** L'app funziona com'e'; le distanze restano quelle di oggi, diverse da carta a carta di qualche pixel.

## 48. La scheda palestra in esecuzione: il carico consigliato, i dolori, e il coach che non vede le serie — *in lista (29/10)*

Segnalate da Luca il 29/10 durante una seduta vera («Metabolico», eseguita in app), con le catture. Luca, lo stesso giorno:
*«Tutte le correzioni riguardo la scheda palestra salvale in da fare, prima finiamo adattivita che è l'importante ora»*.

1. **Il carico consigliato su un esercizio mai fatto.** «Leg curl sdraiato BFR», messo «al posto di femorali alla macchina»
   con «Sostituisci per oggi», e la carta diceva *«Il coach consiglia di salire di 2,5 kg qui, dalle tue volte precedenti»*.
   Luca: *«Esercizio nuovo sostituito, mai fatto prima non ha senso che mi consigli di alzare carico»*. Un esercizio senza
   sedute sue non ha «volte precedenti»: niente proposta di salire.
2. **Il passo del carico dallo storico dell'atleta.** Luca: *«I consigli di alzare carico devono basarsi sullo storico (se
   utente è salito in media ogni 3 sedute, alla terza col carico nuovo consiglia di salire di una percentuale simile agli
   incrementi precedenti)»*. Cioè: ogni quante sedute l'atleta sale su quell'esercizio, e di quanto in percentuale; la
   proposta arriva quando tocca, e della misura che l'atleta usa, non un passo fisso.
3. **Il carico consigliato con un dolore aperto.** Spalla destra segnata a 2/10 in chat, fastidio *«durante le croci
   soprattutto al cavo basso»*, e la carta delle croci al cavo basso consigliava *«di salire di 1 kg»*. Luca: *«Sa che mi fa
   male eppure mi consiglia di aumentare il carico sulle croci? [...] Il coach palestra deve SEMPRE interfacciarsi con note,
   dolori e carichi dell'utente, e agire con logica non così a caso»*. Un esercizio che carica una zona con un dolore aperto
   (`PainAdaptation.loadedBy`, `GymPain`) non propone di salire; e le note che nominano l'esercizio contano anche loro.
4. **Il riepilogo della seduta dice di non avere serie e carichi.** Alla domanda *«Come è andato il mio allenamento
   "Metabolico" oggi?»* la chat ha risposto *«hai completato 30 serie su 37 [...] Non ho carichi, ripetizioni effettive o una
   valutazione dello sforzo»*. Luca: *«Invece le ha eccome le serie e i carichi, le ho eseguita in app apposta! Analizza e trova
   la causa»*. La causa va trovata: cosa riceve il modello di una seduta eseguita con «Esegui» (le serie del tracker, i carichi,
   le ripetute fatte), e perché qui non arrivava.
5. **L'icona di «Myono sta scrivendo…» a volte sbiadita** (fuori dalla scheda, nella chat): Luca, con la cattura, *«A volte
   l'icona appare sbiadita, deve sempre apparire brillante come il resto due colori»*.

**Perché non adesso.** Deciso da Luca il 29/10: prima si finisce la settimana adattiva (§26).

**Se non si fa.** La carta del carico continua a proporre di salire dove non ha senso - su un esercizio mai fatto, su una zona
che fa male - e il coach risponde su una seduta come se non ne sapesse i numeri: è il genere di consiglio che fa smettere di
fidarsi di tutti gli altri.

## 49. L'adattività: un motore solo, e le fusioni e i miglioramenti dello scan del 30/10 — *F1, M1 e F3 fatte (30/10), il resto in lista*

Luca, 30/10: *«Scansiona tutte le funzioni di adattività attualmente in app, esponimele, valuta eventuali conflitti, integrazioni,
snellimenti, fusioni e miglioramenti attuabili, lato logiche, UX e UI»*, e poi *«Fai F1+M1. Il resto mettilo in da fare»*. Lo
scan intero è qui, perché le sessioni dopo lo trovino.

**Le funzioni che c'erano il 30/10** (dodici): la condizione (`Condition`); il controllo del mattino (`MorningCheck`,
`WeekAdaptation`: le sedute di oggi); il dolore (`PainAdaptation`, `PainFollowUp`, `GymPain`: 7 giorni, «Come va?», le
alternative in seduta); le gambe pesanti (`HeavyLegs`: avviso, messaggio in seduta, costo); la settimana negli orari
(`AdaptedWeekService.of`/`confirm`, carta «Come sarà la tua settimana?»); la riconciliazione col piano (`PlanReconciliation`);
«Riorganizza la settimana» (`WeekRequestReader`, `AdaptedWeekService.ofRequest`/`applyRequest`); il coach in chat
(`WeekRearrangementService.propose`, `CoachOperations`); le abitudini e le regole (`WeekHabits`, `TrainingAfterEffects`, il
foglio «Come organizzi» in `/planned`, le regole fisse in `WeekRearranger`); «Perché hai saltato?» con «Sposta a»; lo
spostamento a mano nell'agenda (`moved_by_hand`); i carichi (`LoadProgression`, `LoadGrowth`).

**I conflitti trovati.**

1. **Due motori per la stessa richiesta** (→ F1): la chat usa `propose` - sposta anche le sedute scritte a mano, manda le
   ripetute alla settimana dopo, non riconcilia col piano, non chiede delle sedute spostate a mano - mentre «Riorganizza» e
   gli orari usano `forTheWeek`. La stessa frase dà due settimane.
2. **Il piano nasce nei giorni sbagliati** (→ F2): `PlanCalendar` scrive sui giorni liberi del piano (`unavailable_days`), non
   sui riposi degli orari, e la carta degli orari corregge le stesse sedute ogni lunedì.
3. **«Conferma e riformula la settimana» fa due cose** (→ F1): con un piano la carta Java, senza un messaggio in chat al modello.
4. **Gli spostamenti a mano non passano dalle regole** (→ M2): «Sposta a» e il trascinamento mettono la palestra sulla gara o
   due corse di fila senza una parola.
5. **Una seduta saltata non si recupera** (→ M1): la riconciliazione recupera solo i km che toglie lei.
6. **La stanchezza delle zone conta solo per oggi** (→ M3): «Riorganizza» e gli orari possono mettere domani una seduta sulle
   zone di oggi.
7. **Le regole in tre posti** (→ F3): il foglio di `/planned`, «Osservazioni AI», il codice.
8. **Quattro modi di dire sì** (→ F5): «Approva / Lascia com'è», «Va bene così / Tieni il piano com'era», «Applica», «Sì / No».
9. **Fino a otto carte in home che chiedono o propongono** (→ F5).
10. ~~Già noti: l'annulla del coach non rimette `moved_by_hand`; i lenti accorciati tengono i minuti di prima.~~ *Chiusi il
    02/11* (`docs/DECISIONI.md` 2026-11-02 (2)): il primo era corretto dal 22/10, il secondo ora.

**Fatte il 30/10: F1 e M1**, sul ramo `adattivita-un-motore` (M1b resta in lista).

- ~~**F1 - Un motore, una porta.**~~ *Fatta il 30/10* (`docs/DECISIONI.md` 2026-10-30 (9)). La chat riorganizza con la stessa richiesta di «Riorganizza» (l'elenco chiuso di
  `WeekRequest`) e lo stesso calcolo (`forTheRequest`, la riconciliazione, la domanda sulle sedute spostate a mano), e
  «Conferma e riformula» senza un piano non manda più un messaggio al modello.
- ~~**M1 - La seduta saltata si recupera.**~~ *Fatta il 30/10* (`docs/DECISIONI.md` 2026-10-30 (10), V187): i km delle corse
  di un piano saltate si riprendono sui lenti, una volta sola, nell'anteprima di «Riorganizza», sotto gli orari e in chat.
- **M1b - Il resto di M1.** ~~La seduta chiave saltata che apre «Il piano non torna»~~ *fatta il 02/11* (`docs/DECISIONI.md`
  2026-11-02 (4)): rifarla in un giorno libero, o accettare la settimana più leggera. **Resta** la carta del mattino che propone
  la ripresa (oggi guarda solo le sedute di oggi), da fare con la carta UI qui sotto. *Se non si fa:* chi non apre
  «Riorganizza» o gli orari non vede la ripresa.

**Fatte il 30/10, sul ramo `organizza`: F3 e le regole di Davide** (`docs/DECISIONI.md` 2026-10-30 (13), V188).

- ~~**F3 - «Organizza».**~~ *Fatta*: il gruppo nel cassetto con gli orari e «Regole della settimana» (`/organizza`): corsa e
  palestra, «Due attività uguali di fila: Si può / Mai» (default «si può», Davide: «una settimana può reggerne 7»), le regole
  fisse scritte, le abitudini imparate. Il foglio «Come organizzi» del calendario porta lì.
- ~~**Le regole di Davide nel motore.**~~ *Fatte*: la vigilia di una gara niente della sua disciplina; il giorno dopo niente che
  pesi sulle gambe (corsa, trail, bici, nuoto, Hyrox, OCR, CrossFit, palestra con le gambe). E il coach in chat legge i giorni
  prima e dopo, nel dettaglio, e dice il collegamento.
- ~~**La vigilia: diminuire l'intensità.**~~ *Fatta il 02/11* (`docs/DECISIONI.md` 2026-11-02 (3)): la corsa facile della
  vigilia resta e diventa una sgambata, in corsa, trail, bici e nuoto (Luca: *«Sgambata vale anche per altre discipline»*).
  **Da far rivedere a Davide**: al più 20 minuti al suo passo; senza durata corsa e trail 4 km (min 2), bici 10 (min 5), nuoto
  1 (min 0,5) (`WeekRearranger.EVE_SHAKEOUT`).
- ~~**M3 ha la sua risposta, e resta da fare.**~~ *Fatta il 01/11*. Davide: *«testa stanca per tutto il giorno dopo salvo diverse comunicazioni da
  utente o da check-up»*. La zona stanca vale tutto il giorno dopo, salvo che l'atleta o il check-up dicano altro.

**In lista.**

- **L'idea, detta da Luca il 31/10** (alla spiegazione di F2): *«L'idea è che il piano crei lo scheletro a lungo termine e
  ogni settimana l'utente in base ai suoi impegni e disponibilità (che non può sapere con settimane di anticipo) faccia
  smistare gli allenamenti nel modo più efficace possibile»*. Il piano è lo scheletro (quante sedute, quali chiave, i km e la
  crescita fino alla gara) e i suoi giorni sono di partenza; il rituale della settimana li sistema sulla disponibilità vera.
  Da qui l'ordine nuovo: **F4 prima**, F2 ridotto.
- ~~**F2 - Lo scheletro su giorni di partenza ragionevoli**~~ *Fatta il 31/10* (`docs/DECISIONI.md` 2026-10-31 (4)): le
  sedute di un piano partono dai riposi dell'ultima settimana scritta negli orari, con i giorni del piano come ripiego.
- ~~**F2b - Togliere `unavailable_days`**~~ *Annullata il 03/11*: il primo rilascio (01/11, `docs/DECISIONI.md` 2026-11-01 (12))
  aveva tolto i giorni «no» dal modulo, e Luca li ha voluti di nuovo (*«rimetti selezione di giorni in cui non puoi allenarti»*,
  2026-11-03 (13)). La colonna resta, e il secondo rilascio non si fa.
- ~~**F3 - «Organizza»**~~ *Fatta il 30/10* (vedi sopra, `docs/DECISIONI.md` 2026-10-30 (13)): resta M4, le regole scelte
  lì che diventano abitudini del riorganizzatore.
- ~~**F4 - La settimana in un foglio solo.**~~ *Fatta il 31/10* (`docs/DECISIONI.md` 2026-10-31 (3): «Sistema la settimana», la carta in home, gli orari con «Qualcosa da dire?», il passo 2 con le frecce di «Riorganizza» e un sì solo). La carta della domenica apre «Riorganizza» su «La prossima», con i giorni degli orari
  toccabili, le parole e l'anteprima: una conferma sola invece di «Conferma e riformula» e «Va bene così».
- ~~**F5 - Una carta «Myono propone» in home**~~ *Fatta il 31/10* (`docs/DECISIONI.md` 2026-10-31 (5), mock B): il mattino
  aperto, i DOMS e il dolore in righe che aprono la chat; «Applica» / «Lascia com'è» al mattino e per le proposte di
  settimana. La riga «Seduta saltata» aspetta M1b.
- ~~**F6 - Un disegno solo per ogni proposta che sposta sedute**~~ *Fatta il 31/10*: le due file con le frecce in chat. Al
  mattino quando il mattino sposterà sedute (oggi alleggerisce o salta).
- ~~**F5b - I due verbi anche sotto gli orari**~~ *Fatta il 01/11* (`docs/DECISIONI.md` 2026-11-01 (11)): «Applica» e «Lascia
  com'è» anche lì.
- ~~**M2 - L'avviso sugli spostamenti a mano**~~ *Fatta il 01/11* (`docs/DECISIONI.md` 2026-11-01 (8)): dopo lo spostamento
  una riga per regola rotta («Domenica hai la gara»), senza bloccare.
- ~~**M3 - La stanchezza delle zone anche per i giorni dopo**~~ *Fatta il 01/11* (`docs/DECISIONI.md` 2026-11-01 (7)): i DOMS
  del check-up valgono il giorno e il giorno dopo, come costo nel riorganizzatore.
- ~~**M4 - Le regole scelte in «Organizza»** diventano abitudini del riorganizzatore~~ *Fatta il 02/11* (`docs/DECISIONI.md`
  2026-11-02 (1)): nel calcolo c'erano da F3; ora anche nell'avviso a mano, nella proposta in chat e nel coach.
- ~~**M5 - I compromessi detti nell'anteprima**~~ *Fatta il 01/11* (`docs/DECISIONI.md` 2026-11-01 (9)): sotto i perché, con
  le frasi della chat.
- ~~**M6 - Lo sport obbligatorio quando si segna una gara**~~ *Fatta il 01/11* (`docs/DECISIONI.md` 2026-11-01 (10)): il
  foglio, la correzione e la chat non segnano una gara senza sport; quelle di prima lo prendono alla prima correzione.
- **UI**: la carta del mattino e quella della settimana con lo stesso disegno; in home al più una carta che propone e una che
  chiede, sopra «In programma».

**L'ordine proposto**: F1 + M1, F3, F4, F2, F5 e F6 fatte; poi M2, M3, M5, M6, F2b, M1b.

**Se non si fa.** La stessa richiesta continua a dare risposte diverse secondo dove la si scrive, il volume saltato si perde in
silenzio, e le regole e le conferme restano sparse: l'adattività c'è, ma non si capisce chi decide cosa.

## 50. ~~Niente grassetto fuori dai titoli~~ — *fatta il 31/10* (`docs/DECISIONI.md` 2026-10-31 (2): i titoli a 500, tutto il resto a 400)

Luca, dopo il cassetto senza grassetto: *«Togli il grassetto da tutti i testi che non siano titoli o titoli di schede»*.
Deciso, non avviato: la sessione era alla fine, e il lavoro è largo - nel foglio di stile ci sono 208 regole con
`font-weight: 600` e una con 700, e nei template 102 `<b>` e `<strong>`.

**Come si fa.**
1. Restano a 600 i titoli: `h1`-`h3`, i titoli delle carte e delle schede (`.card-title`, gli `h2` delle carte, il nome di
   una scheda, di un esercizio in testa alla sua carta), gli eyebrow se sono titoli di sezione. Tutto il resto va a 400: le
   etichette, i bottoni, le pillole, le cifre, le righe di elenco, i `<b>` e `<strong>` dentro le frasi.
2. Regola per regola, non con un `sed`: per ognuna delle 208 si decide titolo o no, e un elenco delle rimaste a 600 va nel
   commit. `TwoWeightsPerFontTest` resta verde (400 e 600 sono ancora i due pesi).
3. **Mock prima** (regola del 30/09): la home, il calendario, una scheda, il cibo, la chat, a 390, prima e dopo. Poi il via.
4. Una prova che tiene la regola: nessun `font-weight: 600` fuori da un elenco di selettori di titoli.

**Se non si fa:** il grassetto resta dappertutto, e i titoli non si staccano dal resto - è il motivo per cui Luca l'ha chiesto.

## 51. Alleggerire il codice senza cambiare quello che fa — *deciso il 31/10, in lista*

Alla domanda *«Quanto sta diventando complessa l'app?»* (31/10): circa 359.000 righe di codice (198.000 senza le prove) e
66.000 di documenti, in tre mesi. Le prove (161.000 righe) sono più del codice e reggono i cambiamenti; ma tre punti costano di
più a ogni giro. Luca: *«Mettila in da fare»*.

1. **Il foglio di stile.** `app.css` è un file solo da 18.900 righe: ogni ritocco grafico costa, e il §50 (208 regole in
   grassetto da decidere una per una) ne è l'esempio. Si divide per parte dell'app (il telaio, la home, il calendario, le
   schede, il cibo, la chat), si tolgono le regole che non vincono più su niente (la prova con `Cascade`) e i doppioni. Il
   peso servito non deve crescere, e le prove di stile (`NoGlowTest`, `SpacingIsOnTheScaleTest`, `TwoWeightsPerFontTest`)
   leggono tutti i file.
2. **Le classi più grandi**, da spezzare per responsabilità (SOLID con buon senso, `src/main/java/CLAUDE.md`):
   `DashboardCommentService` (3.200 righe), `CoachOperations` (2.200), `WorkoutSessionService` (2.200),
   `PlannedSessionService` (2.000). Una classe nuova solo dove si dice in una riga cosa fa che le altre non fanno.
3. **Il diario delle decisioni**: `docs/DECISIONI.md` ha 39.000 righe. Le sezioni chiuse da più di un mese vanno in un
   archivio per mese, e restano il sommario per tema e i collegamenti (`TheDecisionsHaveASummaryTest`).

Ogni punto in un ramo suo, con la suite da pulito verde e niente di diverso per chi usa l'app; il primo, che cambia i file
serviti, si guarda a 360 e 390 prima del merge. Una potatura è sottrattiva: se il diff aggiunge righe, sta riscrivendo.

**Se non si fa:** l'app continua a funzionare, ma ogni modifica grafica e ogni regola nuova del coach costano di più e
rischiano di più, e la crescita è di migliaia di righe a settimana.

## 52. Rifinitura motore Ada — *deciso il 31/10, in lista; condizione per l'uscita*

Luca, 31/10: *«Non sono ancora soddisfatto, è grezza nell'adattività, non è abbastanza intelligente e commette ancora errori,
finché non risolviamo quello non possiamo uscire»*. Gli errori di ottobre hanno avuto tutti la stessa forma: la palestra sul
giorno della gara, la corsa il lunedì dopo la gara, due piani nello stesso giorno, la chat e «Riorganizza» con risposte
diverse. Ognuno corretto quando Luca l'ha visto, nessuna misura di quanti ne restano: senza un numero, «abbastanza
intelligente» non si raggiunge mai.

**Il banco di prova dell'adattività, e l'uscita decisa da un numero.**
1. **Le settimane di Davide**: 25-30 situazioni tipiche di un atleta ibrido (gara domenica e un giorno saltato, un ginocchio che
   fa male il mercoledì, un viaggio di tre giorni, due piani insieme, check-up stanco, settimana di scarico...), ognuna con la
   risposta che darebbe lui da allenatore. Le decide Davide (regole di allenamento).
2. **Ogni situazione è una prova** che passa dal motore vero - `WeekRearranger` con `AdaptedWeekService`, cioè «Riorganizza»,
   gli orari e la chat - e la suite dice quante ne fa giuste su quante.
3. **Ogni errore visto nell'uso entra nel banco prima di essere corretto**: un errore corretto non torna, e il numero dice se si
   migliora. Si parte dagli errori già noti di ottobre (DECISIONI 2026-10-30).
4. **Poi il motore, dove sbaglia**: con ogni probabilità leggere di più prima di decidere - stanchezza, check-up, dolore, sonno,
   i giorni prima e dopo (§49, M2-M6; M3 ha la risposta di Davide).
5. **Il criterio di uscita**, da decidere con Luca e Davide. Proposta: tutte le situazioni di Davide passano, e due settimane di
   uso reale di Luca e Davide senza un errore di adattività.

**Serve per partire:** gli errori che Luca vede oggi (schermate, o cosa ha fatto l'app e cosa avrebbe dovuto fare) e le
settimane di Davide.

**Se non si fa:** l'adattività resta corretta un errore alla volta, quando un atleta lo incontra, e l'uscita non ha una data -
o esce con un motore di cui nessuno sa quanto sbaglia.

## 53. La scheda in esecuzione: la percentuale fatta, e il recupero più grande — *chiesto il 27/10, in lista*

Luca, con due catture di «Spinta» in esecuzione (27/10):

1. **La percentuale della scheda** nello spazio vuoto della testata, fra il nome e «10 / 26 serie» (cerchiato): *«la
   percentuale di completamento della scheda in base alle serie spuntate sul totale delle serie della scheda, dinamica»*.
   È il conto che la testata ha già (`fragments/workout-tracker :: setsCounter`, le serie spuntate su `totalSets()`), e si
   aggiorna a ogni spunta come il contatore, con lo stesso passeggero fuori banda. A 360 si misura che il nome della scheda
   non si tagli.
2. **La pillola del recupero più leggibile**: *«Ingrandire il font del rest, box deve rimanere larga uguale ma può
   diventare più alta»*. Il tempo (1:27), il nome dell'esercizio e «Serie 1» più grandi; la larghezza resta, e con lei
   «+30s» e «Salta» a destra. Più alta vuol dire che copre un po' di più la pagina sopra la barra in basso: si misura che
   non copra la spunta della serie dopo.

Interfaccia: mock prima, poi il via. **Se non si fa:** quanto manca alla fine si legge solo come «10 / 26», e il recupero si
legge male con il telefono appoggiato a terra fra una serie e l'altra.

## 54. Il coach fa tutto quello che può fare l'atleta nell'app — *chiesto il 31/10; il 04/11 i primi cinque strumenti, i tre difetti e il secondo giro; restano l'elenco intero e la sua prova*

Luca, il 31/10, con quattro catture della chat: *«Il coach deve poter agire autonomamente per eseguire qualsiasi operazione
che è disponibile anche per l'utente nell'app, aggiungilo in da fare»*. Il caso: «È passato solo il ginocchio, la spalla
ancora fa lievemente male», poi «Segna te il ginocchio guarito». Il coach aveva proposto di chiudere una nota che teneva
insieme spalla e ginocchio; corretto, ha risposto *«Non posso segnare come guarita la voce del ginocchio da qui; chiudila
nella sezione Infortuni»*. Gli strumenti del coach coprono una parte di quello che l'atleta fa a mano: un infortunio si
apre, ma non si chiude, e una nota con due cose dentro si chiude solo intera.

Cosa vuol dire farlo bene:

1. **L'elenco, prima di tutto**: ogni gesto dell'app (pagine e fogli) messo accanto agli strumenti di `CoachOperations`, con
   quello che manca. Si parte dai più chiesti: chiudere un infortunio o un dolore, dividere una nota, segnare il risultato
   di una gara, cambiare un obiettivo, spostare o togliere una seduta, una scheda, un piano.
2. **Ogni strumento nuovo passa da una proposta e da «Applica» / «Lascia com'è»**, come gli altri (`storePending`): il coach
   propone, l'atleta conferma; i passi si ricontrollano sul dato che la proposta aveva visto. Niente che si cancella senza
   conferma.
3. **Le stesse regole del server della pagina**: lo strumento chiama il servizio che chiama la pagina, con la proprietà nella
   query, non una strada sua.
4. **Una prova che tiene l'elenco**: un gesto nuovo dell'app senza il suo strumento, o senza la riga che dice perché no, va
   rosso.

Da decidere con Luca: quali gesti restano solo a mano (eliminare l'account, i consensi, i pagamenti). **Se non si fa:** il
coach dice «fallo tu dalla pagina», che è il contrario di quello che l'atleta gli ha chiesto.

**Fatto il 04/11** (`docs/DECISIONI.md` 2026-11-04 (5) e (6)), approvato da Luca:
- ~~i primi cinque strumenti~~: `proposeInjuryHealed` (l'infortunio guarito), `proposePainGone` (il dolore passato, con le
  sedute che tornano), `proposeNoteRewrite` (la nota riscritta con quello che resta vero), `proposeRaceResult` (il risultato di
  una gara, o la sua correzione), `proposeWeighIn` (la pesata di oggi). Ognuno una proposta con «Sì» / «No», applicata con il
  servizio della pagina; «guarito» e «passato» li dice l'atleta, e il riepilogo cita le sue parole.
- ~~i tre difetti~~: la nota con due zone che si chiudeva per una sola (ora si propone riscritta: il caso di Luca); le sedute
  alleggerite per un dolore diventato infortunio, che non tornavano più (tornano quando l'infortunio guarisce); il javadoc di
  «È tornato» che diceva che il coach non chiude note. E il tetto delle 200 sedute aperte, che il coach saltava.
- ~~cosa resta solo a mano~~, deciso: cancellare l'account, i consensi, la password, i pagamenti, gli esami di laboratorio, le
  diete e gli obiettivi dei macro, i caricamenti di file, ed eliminare piani, schede, attività, note e infortuni. Il
  coach propone di chiudere o mettere in pausa, mai di cancellare. Le date (gare ed eventi) le toglie anche il coach, dal
  04/11 (Luca: *«Coach deve poter togliere una data gara o evento tramite chat»*).

**Fatto il 04/11, il secondo giro** (`docs/DECISIONI.md` 2026-11-04 (7)), chiesto da Luca («Il secondo giro di strumenti»):
- ~~una data spostata o rinominata~~ (`proposeEventChange`), ~~una seduta saltata rimessa o una da fare cambiata, anche oltre
  la settimana dopo~~ (`proposeSessionChange`), ~~un piano in pausa, ripreso o chiuso~~ (`proposePlanChange`), ~~un allenamento
  scritto senza foto~~ (`proposeManualWorkout`), ~~un esercizio di una scheda aggiunto, sostituito o tolto~~
  (`proposeCardExercise`), in una classe sua (`CoachGestures`).
- ~~togliere una data dalla chat~~, con «Sì» / «No», e dopo il «sì» di una data segnata o cambiata il bottone «Correggi la
  data» che apre il suo foglio; e del passato solo il risultato (`docs/DECISIONI.md` 2026-11-04 (8)).

**Resta:**
- il punto 1, l'elenco intero dei gesti dell'app contro gli strumenti, e il punto 4, la prova che lo tiene;
- la nota riscritta e l'infortunio guarito sono due conferme, una per volta (una proposta viva per conversazione): dopo il
  primo «sì» l'atleta deve richiedere il secondo;
- un infortunio con due zone di cui una sola è passata non si propone guarito: non c'è uno strumento che lo riscriva;
- la pesata è solo di oggi, come la pagina; il risultato di un test (con le alzate) resta dal foglio.

## 55. ~~I piani multidisciplinari: le discipline, quante volte, e il piano che le incastra~~ — *fatta il 31/10* (`docs/DECISIONI.md` 2026-10-31 (8) e (10): la palestra pesante divisa e i pesi dalla letteratura; il 01/11 il modulo con il «+» e le pastiglie, 2026-11-01 (2))

Luca, il 31/10: *«Deve essere possibile creare piani multidisciplinari (utente sceglie le discipline e quanti giorni
settimana in media, il piano deve incastrare tutti con logica, mai ripetute dopo squat pesanti, mai nuoto intenso dopo
upper body pesante ecc)»*. Oggi un piano ha una disciplina (`PlanWriter`, `ProgrammeWriter`) o è fatto di schede, e due
piani insieme si evitano solo per giorno occupato: non sanno cosa carica l'altro.

Cosa vuol dire farlo bene:

1. **Il modulo**: le discipline, per ognuna quante volte a settimana in media (e il livello, che il profilo ha già); lo scopo
   come oggi. Un piano solo, non tre piani che si scavalcano.
2. **L'incastro lo fa Java, con regole scritte**: le sedute di ogni disciplina dalla sua regola, poi i giorni dal
   riorganizzatore (`WeekRearranger`), con costi che conoscono cosa carica ogni seduta (`PainAdaptation.loadedBy`, le zone
   della palestra di `GymPain`): niente qualità di corsa il giorno dopo gambe pesanti, niente nuoto intenso dopo un upper
   body pesante, i giorni duri separati. Le regole e i pesi li rivede Davide, come §49.
3. **Lo scheletro e il rituale**: i giorni sono di partenza (F2), e la domenica «Sistema la settimana» li sistema sulla
   disponibilità vera (F4).
4. **La prova**: un atleta tipo per combinazione (corsa+palestra, nuoto+palestra, tre discipline) in una prova come
   `APlanWritesEveryWeekTest`, che controlla le regole d'incastro su ogni settimana.

Interfaccia: mock prima. Da decidere con Davide: le regole d'incastro e i loro pesi. **Se non si fa:** chi fa più sport
crea un piano per sport, e i piani si evitano solo per giorno: la corsa veloce resta possibile il giorno dopo lo squat.

## 56. Una nota per ogni dolore o infortunio, che si chiude da sola — *fatto, chiuso il 13/11*

**Chiuso il 13/11** (Luca: *«deve proporre di chiuderla, sì»*). I quattro punti qui sotto ci sono tutti: una nota per parte del
corpo (`NoteMerger.PROMPT`, DECISIONI 2026-11-09 (16)); la proposta di chiuderne una sola, che il coach fa con
`proposeNoteClosed` e l'atleta conferma (il server rifiuta una nota di un'altra parte del corpo, o una che sta solo
migliorando); le note di prima che ne contenevano due divise dal riordino (`NoteMerger.split`, V224); la prova
(`ANewNoteReplacesTheOldOnesTest`, `CoachOperationsTest`). In più il coach chiede dopo un mese se una nota vale ancora
(`NoteFollowUp`). Il testo sotto è la richiesta com'era.


Luca, il 31/10, con la cattura della chat: *«Coach deve creare una nota diversa per ogni dolore o infortunio segnalato in
modo da poterne poi chiudere una singolarmente e non tutti i dolori assieme»*. Nella cattura il ginocchio è passato e la
spalla no: la proposta di chiudere il ginocchio chiuderebbe una nota che contiene anche la spalla, e il coach stesso dice
di non confermarla. Così una cosa guarita resta aperta, o una ancora aperta si chiude con lei.

Cosa vuol dire farlo bene:

1. **Una nota per zona**: quando il coach scrive un dolore o un infortunio (le note lette dalla chat, `SelfReportNotes`, e
   `reportPain`, che ha già zona e lato in elenchi chiusi), una riga per ogni zona e lato, mai due zone nella stessa frase.
2. **Chiudere una sola**: la proposta di chiusura nomina una nota sola, e «Applica» chiude quella (come `healInjuryId` per
   gli infortuni, che lo fanno già uno per uno).
3. **Le note di prima**: una nota che oggi ne contiene due si divide alla prossima lettura, o la si propone divisa
   all'atleta; da decidere.
4. **La prova**: due dolori nello stesso messaggio fanno due note; chiuderne uno lascia l'altro.

**Se non si fa:** un dolore guarito resta fra le note finché non guarisce anche l'altro, e il coach continua a dire «niente
corsa domani» per un ginocchio passato, come nella cattura.
## 57. L'andamento delle schede a blocchi: passi e tempi di corsa e nuoto — *seguito del 31/10, da fare (Davide, 06/11: in un'altra sessione)*

Il 31/10 il coach ha imparato a leggere l'andamento degli esercizi di palestra (`ExerciseTrends`, DECISIONI 2026-10-31
(10)). Le schede a blocchi - corsa, trail, nuoto - hanno un andamento diverso: il passo delle ripetute contro quello
previsto, i recuperi, i tempi dei test. Oggi il coach ne legge i blocchi, non come stanno andando.

**Cosa serve.** La stessa forma: Java conta, per scheda e per blocco, il passo fatto su quello previsto nelle ultime sedute,
e il coach legge una riga. **Se non si fa:** sulle ripetute il coach sa cosa c'era in programma ma non se l'atleta ci sta
dentro.

## 58. I riquadri della home leggono la scheda del giorno, come la chat — *fatto il 13/11*

**Fatto il 13/11** (DECISIONI 2026-11-13 (8)): il blocco «TODAY AND TOMORROW, IN DETAIL» di `ScheduledSessions` è nel prompt di
ogni riquadro che consiglia (non sotto l'ultima sessione), le sue istruzioni nell'impronta del prompt, e una scheda modificata o
una seduta di oggi o di domani cambiata o gli esercizi letti riscrivono i riquadri (`ScheduledSessions.fingerprint`, senza
query in più sulla Home). Il testo sotto è la
richiesta com'era.


Dal 31/10 la chat ha la seduta di oggi e di domani con la scheda letta per intero: esercizi, note, andamento, distretti, e il
conflitto fra i due giorni (`ScheduledSessions`, DECISIONI 2026-10-31 (10)). I commenti dei riquadri della home no: hanno
ancora le sedute della settimana con il nome della scheda.

**Cosa serve.** Lo stesso blocco nel prompt dei riquadri, come vuole la regola «un blocco del prompt in una classe sua, e una
prova che ogni coach lo chiama» (`src/main/java/app/myono/service/CLAUDE.md`), con il suo peso in token misurato e la chiave
della cache che cambia quando cambiano la scheda o le sue note. **Se non si fa:** la home può consigliare le ripetute di
domani senza sapere che la scheda di oggi è di gambe pesanti, mentre la chat lo sa.

## 59. Le rifiniture dell'ingresso: il telefono per sistema, il benvenuto — *superata il 28/12*

**Superata dal 28/12** (DECISIONI 2026-12-28 (17)): l'ingresso sono due schermate, senza benvenuto e senza telefono; il telefono si
collega dalla prima Home, solo dentro l'app. Il testo sotto è la richiesta com'era.

Lasciate fuori di proposito dall'ingresso rifatto (DECISIONI 2026-10-31 (9)):
1. **Le righe del telefono per sistema**: oggi «Collega il telefono» mostra sia Salute di Apple sia Health Connect. Luca: *«per
   ora si mette sia Apple Health che Google Health, poi si dividerà in base all'app»*. Dentro all'app si mostra solo quella del
   sistema (il ponte nativo lo sa già, `health-sync.js`); nel browser restano tutte e due.
2. **Il benvenuto unito a «Tu»**: proposta della tabella dell'analisi, rimasta aperta. Un passo in meno, se Luca lo vuole.

**Se non si fa:** chi ha un iPhone legge anche Health Connect, e viceversa; il benvenuto resta una schermata in più.

## 60. I piani leggono il livello nuovo di ogni disciplina — *fatto il 24/11*

**Fatto il 24/11** (DECISIONI 2026-11-24 (4)): il nuoto ha i tempi dal passo sui 100 m, la corsa sotto fatica dell'Hyrox il passo
di gara dal tempo dichiarato, il circuito e il WOD di CrossFit e OCR durano secondo il livello. I numeri sono da confermare con
Davide. Il testo sotto è la richiesta com'era.

Dal 31/10 «Cosa alleni» chiede il livello di ogni disciplina: il passo sui 100 m del nuoto, i tempi di Hyrox intero e mezzo,
principiante, intermedio o avanzato per CrossFit e OCR, i km a settimana di camminata e trekking (V190, DECISIONI 2026-10-31
(9)). Il coach lo legge; i generatori dei piani (`PlanWriter`, `ProgrammeWriter`) usano ancora solo il passo della corsa e
gli anni.

**Cosa serve.** Le sedute di nuoto con i tempi dal passo sui 100 m, le sedute Hyrox con il ritmo dal tempo dichiarato, il
volume di CrossFit e OCR dal livello: costanti in `PlanWriter` con il perché, e righe in `APlanWritesEveryWeekTest`. Da far
vedere a Davide. **Se non si fa:** un nuotatore che ha scritto 1:45 sui 100 m riceve gli stessi tempi di chi non ha scritto
niente.

## 61. ~~La CI di GitHub non parte~~ — *risolta: dal 01/11 la CI parte e chiude verde su ogni commit di `main`*

Dal 31/10 i job della CI su GitHub Actions non partono: il flusso resta in coda e si chiude senza eseguire niente, su ogni
commit. Probabilmente la fatturazione o i minuti dell'account. Nel frattempo ogni commit su `main` è passato dalla suite
intera in locale, con le prove d'integrazione su PostgreSQL vero (`mvn -o clean verify`), e il deploy di Railway, che non
aspetta la CI, è andato `SUCCESS`.

**Cosa serve.** Luca controlla su GitHub, nelle impostazioni di fatturazione dell'account o dell'organizzazione, i minuti di
Actions e il metodo di pagamento. **Se non si fa:** nessuno controlla da fuori quello che va su `main`, e un difetto che la
suite in locale non vede (un'altra versione, un altro sistema) arriva in produzione.

## 62. ~~La barra in basso con «Azioni»~~ — *fatta il 02/11* (`docs/DECISIONI.md`, 2026-11-02 (9))

Luca, 02/11, cerchiando il microfono al centro della barra: *«Il bottone al centro diventa "azioni" e cliccandolo apre una
seconda barra sopra con azioni disponibili: inserisci un pasto [...], microfono [...] porta alla chat come ora, allenamento
[...]»*, poi *«Al centro usa icona del +»*, *«Al centro icona microfono come ora»*, *«Per pasto proponi icona tu e vediamo»*,
*«La seconda barra si apre sopra la prima, con stesso stile ma senza campana»*, *«Seconda barra deve avere lo stesso angolo dello
stesso raggio della principale»*, e con due icone: *«Icone da usare per registra pasto e aggiungi attività, ricreare in svg in
modo da poterle riutilizzare»*. E *«Fai mockup e salva in da fare, non committare nulla nel codice»*.

**Il mock** (`docs/lavoro/mock-mobile/azioni/`, costruito sulla home vera a 360 punti):

- `barra-chiusa.png`: la barra di sempre, con il **«+»** al centro al posto del microfono.
- `barra-aperta.png`: toccato il «+», **una seconda barra sopra la prima, più corta e centrata**, con lo stesso stile (il
  fondo e il bordo dall'accento al dettaglio) ma **senza la campana**, perché non è una pagina; **la stessa superficie
  della principale**, cioè il `::before` di `.bottom-bar` con **il raggio da 18** e lo stesso filo (misurato: 18 e 18);
  **ogni azione su una tessera** come il microfono di oggi (Luca: *«Seconda barra più corta e centrata, le icone sono in
  delle schede»*): **Pasto** a sinistra (il piatto fra forchetta e coltello), **il microfono al centro** come oggi (registra
  e porta alla chat), **Allenamento** a destra (l'atleta che corre).
- **Le due icone, in SVG da riusare**, ridisegnate dalle due mandate da Luca: `icona-pasto.svg` (il piatto fra le posate, il
  bordo del piatto che si interrompe attorno a loro con una maschera) e `icona-attivita.svg` (l'atleta che corre con le tre
  righe della velocità). Griglia 24×24 come `fragments/icons.html`, pieno in `currentColor`: prendono il colore del testo,
  quindi l'accento o il grigio come le altre. Costruendo la barra entrano in `icons.html` come `meal` e `add-activity`.
- `allenamento.png`: **Allenamento** apre il foglio «Che attività aggiungi?» di oggi - Inizia un allenamento, Programma
  un'attività, Registra un'attività - **con in più «Aggiungi una gara o un evento»** (la bandiera), che apre il foglio delle
  date.
- **Pasto** apre il foglio del pasto (`/dashboard?pasto`): testo o foto.

**Costruita il 02/11** (Luca: *«committa la seconda barra»*), com'è nel mock. Le due cose che restavano da decidere le ho
decise io, e si cambiano in un punto: la seconda barra **si chiude con il «+», toccando fuori, con Esc e cambiando pagina**
(resta aperta mentre il microfono ascolta, perché il secondo tocco manda); **nessuna parola sotto le icone**, come la barra
di oggi (le dicono `aria-label` e `title`).

## 63. La barra in basso in stile Instagram — *provata il 02/11, messa da parte da riprovare*

Luca, 02/11, con una cattura della barra di Instagram: *«Fai barra stile Instagram e mettila alla stessa identica altezza»*,
*«I bottoni color accento nella barra falli un pelo allargati lateralmente»*; poi, vista: *«Annulla lo stile Instagram (ma
memorizzalo per provarlo poi) lascia abbassamento e ridimensionamento durante scroll»*.

**Com'era** (ramo `barra-instagram`, un commit sopra la skill `rilascio` del 02/11): una pastiglia scura alta 56 con un filo
chiaro, senza la campana e senza il filo dall'accento al dettaglio; le icone su posti da 64×40; **la pagina in cui si è su una
pastiglia da 78 nel colore di dettaglio** (`--accent-2`), con l'icona nel colore del fondo; il «+» una pastiglia come le altre.
Misure prese dalla cattura di Instagram su iPhone 17: barra alta 56, margini di 21 ai lati, pastiglia accesa 78×41.

**Cosa è rimasto** in `main` (DECISIONI 2026-11-02 (16)): l'altezza dal fondo (21 punti su iPhone 17, 34 dal 23/12) e la barra che si
stringe scorrendo in giù. **Per riprovarla**: rebase del ramo su `main`, poi le prove (la campana non c'è, quindi va tolta
`TheBellIsWholeUnderEveryIconTest` con la sua misura in `SpacingIsOnTheScaleTest`), i documenti e le catture. **Se non si
fa:** resta la barra di sempre, con la campana.

## 64. Lanciare il workflow `mobile` per l'app nuova — *iPhone fatto il 02/11 (build 55 su TestFlight); Android aspetta i segreti della firma, in lista dal 04/11*

Dal 02/11 (`docs/DECISIONI.md`, 2026-11-02 (18)) le vibrazioni nell'app passano dal pezzo nativo: il comando `haptic` ha lo stile
`tap` su iPhone ed esiste anche su Android. Il sito è già in produzione, ma il pezzo nativo arriva ai telefoni solo con un'app
nuova. Luca: *«Memorizza il lancio del workflow mobile in da fare»*.

**Cosa serve.** Su GitHub, Actions, il workflow `mobile` («Mobile validation»), lanciato a mano da `main` con la casella
**testflight** spuntata: firma e carica la build iOS su TestFlight, e pubblica l'APK firmato nella release pilota di Android
(`docs/prodotto/APP-MOBILE.md`, «TestFlight»; `OPERAZIONI.md`). Poi, sul telefono, si installa la versione nuova e si prova: il
tic dei tocchi, la vibrazione alla fine del recupero, e il tic della tessera scelta tenendo premuto il «+».

**Se non si fa:** con l'app di prima tutto funziona, ma su iPhone i tocchi non vibrano, e su Android vibra solo la WebView, che
su molti telefoni non si sente.

**Il 02/11, lanciato** (Luca: *«Allora lancia anche workflow mobile in main»*). Il primo giro si è fermato su `npm audit` (`glob` e
`minimatch` con avvisi nuovi: due override esatti, `docs/prodotto/APP-MOBILE.md`); il secondo ha caricato la build 55 (0.1.55,
commit `07cd7484`) su TestFlight. **Resta Android**: la pubblicazione dell'APK firmato si è fermata perché su GitHub mancano i
segreti della chiave (`‹NOME_DI_PRIMA›_KEYSTORE_BASE64`, `‹NOME_DI_PRIMA›_KEYSTORE_PASSWORD`, `‹NOME_DI_PRIMA›_KEY_ALIAS`, `‹NOME_DI_PRIMA›_KEY_PASSWORD`): li aggiunge
Luca, poi si rilancia il workflow. Il conto dei minuti: un giro completo costa circa 35-40 centesimi dei $12 al mese del piano
gratuito, quasi tutti per la build su Mac.

**Il 16/11, un motivo in più per la build nuova su iPhone**: «Salva immagine» della cartolina chiude l'app 55, perché non dichiara
a iOS perché aggiunge alle Foto (DECISIONI 2026-11-16 (1)). La frase è in `prepare.mjs`; arriva ai telefoni solo con una build,
e dopo si prova: cartolina, «Salva l'immagine», «Salva immagine», iOS chiede il permesso una volta, l'immagine è nelle Foto.
**Lo stesso giorno lanciato e fermato**: il workflow `mobile` (giro 85, da `main` con TestFlight) si è chiuso in un secondo,
senza registri, perché i minuti di GitHub Actions del mese sono finiti (§61). Luca: *«La build mobile per ora tieni in da fare,
ci penseremo poi al rinnovo»*: si rilancia quando i minuti si rinnovano, o prima se si mette un budget di spesa su Actions.

**Il 04/12, da mettere nella prossima build: il passo dall'accelerometro dell'iPhone** (Luca: *«metti c in da fare nuovo workflow
mobile»*). Nelle ripetute col telefono in mano il passo istantaneo del GPS balla con il braccio; il 04/12 la pagina ha preso il
passo della serie grande e una media più robusta (DECISIONI 2026-12-04 (8)), che sono solo script. Il passo successivo è nativo:
`CMPedometer` (`currentPace`, `currentCadence`) in `RunTracker.swift`, mandato con ogni punto accanto alla velocità del GPS, e
in `run.js` una fusione dei due - il pedometro non sente il braccio ma sbaglia la lunghezza del passo, il GPS il contrario.
Serve il permesso «Movimento e fitness» (`NSMotionUsageDescription` in `prepare.mjs`) e la build nuova; su Android il
corrispondente è il sensore dei passi, da valutare a parte. *Cosa succede se non si fa*: il passo istantaneo resta quello del
GPS, più calmo di prima ma non quanto quello di un orologio; il passo della serie è già giusto.

## 65. Il piano di allenamento usa le schede dell'atleta e le sue sedute scritte a mano — *chiesto il 02/11; passi 0-4, R e F fatti il 02/11; il 03/11 le schede di Myono che si aprono dal piano, lo scarico applicato dal tracker, la forma che manca e la creazione guidata nel piano; resta il 5*

Luca, 02/11: *«bisogna fare in modo che la creazione del piano di allenamento riconosce le schede già caricate dall'utente, le
identifica i distretti muscolari colpiti e che tipo di schede sono, e le integra a loro volta dentro il piano. Cioè, se l'utente
crea un piano di allenamento per la palestra e ha già le sue schede di palestra, deve chiedergli se vuole creare delle nuove schede
o se vuole usare le schede che ha già presenti salvate.»* E: *«Le sedute scritte a mano devono contare come piano, e se l'utente
crea un piano di allenamento deve integrare quelle sedute se sono della stessa disciplina del piano.»*

**Le quattro risposte di Luca** (02/11, alle domande del progetto):

1. **Una strada sola**: «Me lo scrive Myono» assorbe «Lo compongo con le mie schede» (i piani `SCHEDULES`, V150).
2. **Le schede «Nuove», o quelle che mancano, le scrive Myono come schede vere** dal primo rilascio: una chiamata al modello,
   nella corsia della scheda di palestra (`GymPlanFromCatalog`, sotto `AiBudgetGuard`).
   > **[28/11]** Dal 28/11 le scrive `GymDesigner`, nella stessa corsia `gym-plan`, fino a tre chiamate (§112).
3. **Più schede che sedute di palestra**: le schede **ruotano**, settimana A e settimana B.
4. **Le sedute scritte a mano della stessa disciplina contano da sole**: quella settimana il piano ne mette di meno, le lascia
   sul loro giorno, e non le adotta né le cancella mai.

**Le regole di allenamento**, Luca il 02/11, testuali: *«Le soglie per dire forza, ipertrofia o condizionamento si basano
principalmente sul numero di rep e sui carichi utilizzati. Carichi vicini o massimali, cioè vicini al massimale dell'utente o i
carichi massimi che l'utente ha nella scheda, sono forza con basse rep. Ipertrofia invece è una via di mezzo, diciamo che forza
viaggia fino a massimo 8 rep, ipertrofia da 8 a 12 rep e condizionamento sopra le 12 rep oppure esercizio a corpo libero. Per
quanto riguarda i rest, forza deve avere dei rest che vanno in base al numero delle rep. Diciamo che per 8 rep deve avere 150
secondi di rest, sotto le 8 rep 180 secondi di rest. Per ipertrofia dei rest che vanno dai 90 secondi ai 150 secondi,
condizionamento dai 60 ai 90 secondi. La scheda che prende il giorno pesante deve analizzarlo al coach e capirlo in base a quello
che è lo scibile umano. Di norma una scheda che presenta due o più esercizi su un singolo distretto muscolare si può considerare
una scheda pesante. Lo scarico con le tue schede si può fare in modo che la tua scheda con lo scarico si porta i carichi al 70%.
Due sedute medie sullo stesso distretto possono stare in giorni vicini? Sì, ma solo se in fase di creazione di piano di
allenamento l'utente ha scelto che due discipline uguali possono stare in due giorni consecutivi [...] se ha accettato sì, se non
ha accettato no.»* Poi: *«L'otto sta nella forza.»* E, per le schede: *«I rest nelle schede devono sempre andare a intervalli di
30 secondi, da un minimo di 60 a un massimo di 320 secondi»*; il massimo, chiesto a lui il 02/11, è 300 (320 non è un
multiplo di 30).

### Come si fa: i passi

| | Passo | Cosa serve | Stato |
|---|---|---|---|
| **0** | La frase falsa e la query delle sedute a mano | il javadoc di `PlanCalendar` diceva «Le sedute scritte a mano non contano» mentre dal 30/10 occupano il loro giorno; `PlannedSessionRepository.handWrittenBetween` (da fare, di nessun piano, nella finestra, nelle discipline date), con `TheHandWrittenSessionsAreCountedIT` | **fatto (02/11)** |
| **1** | Che scheda è | `SessionLoads.ofCards`: per ogni scheda il carico, la forma (total body, parte alta, gambe, spinta, trazione), lo scopo (forza, massa, tenuta) e se è pesante, con una query per tutte; l'etichetta «GAMBE · FORZA · 6 ESERCIZI» con le chiavi che ci sono già (`plan.fixed.name.*`, `gym.focus.short.*`, `plan.exerciseCount`). Nessuno la chiama ancora: la legge il passo 3 | **fatto (02/11)** |
| **2** | Le sedute a mano contano e restano | `PlanCalendar.write` legge `handWrittenBetween` per le discipline del piano (la palestra è `STRENGTH` e `TRAINING`), e `PlanWriter.Spec` / `MixedWeeks` ricevono per ogni settimana le sedute già fissate: ne scrivono di meno, il giorno resta loro, `macro_cycle_id` resta vuoto. La pagina del piano dice «2 sedute tue contano nel piano». Righe in `APlanWritesEveryWeekTest` e `AMixedPlanFitsTogetherTest` | **fatto (02/11)**: `MixedWeeks.Extras`, le sedute a mano fissate e contate, «Scritta da te», e due palestre medie di fila solo con il sì (vuoto = «no» per il piano); il blocco di una gara no (passo 5). DECISIONI 2026-11-02 (38) |
| **3** | «Uso le mie» | la domanda nel modulo del piano quando il piano ha la palestra e l'atleta ha schede di palestra (le etichette del passo 1); una migrazione `macro_cycle_cards` (piano, scheda, posizione); il carico vero in `PlanWriter.Session` e in `MixedWeeks` al posto di «palestra di cui non si sa niente»; le righe scritte con `plan_id`. La scheda pesante (`Card.heavy`) prende il posto di `GYM_HEAVY` | **fatto (02/11)**: V193, la domanda e le righe, «Due attività uguali di fila» nel modulo, lo scarico al 70% nella nota, la pagina del piano; le schede che mancano restano del generatore fino al passo 4. DECISIONI 2026-11-02 (40) |
| **4** | Myono scrive le schede che mancano | con «Nuove», o con meno schede che sedute: la forma che manca (ha GAMBE → scrive PARTE ALTA) dallo scheletro (`GymSkeleton`), il modello sceglie fra i candidati come oggi, e le schede nuove si attaccano al piano | **fatto (02/11 e 03/11)**: scritte come schede vere dopo il piano (`GymBuilder.writeForAPlan`, corsia `gym-plan`) e attaccate, «Scritta da Myono» (02/11, DECISIONI 2026-11-02 (41)). **Il 03/11** (Luca: *«Non vanno bene le schede così [...] vere e proprie schede con l'editor, eseguibili»*): la riga della pagina del piano apre la scheda (`/plans/{id}`, da lì «Esegui scheda»), dice solo i primi esercizi, e le schede di Myono portano i chili dell'ultima volta come l'editor (DECISIONI 2026-11-03 (4)); e completano quelle spuntate, nella loro famiglia e sui distretti che mancano (`GymSkeleton.complementing`, DECISIONI 2026-11-03 (3)) |
| **5** | Hyrox, CrossFit e i blocchi verso una gara | i giorni di forza di `ProgrammeWriter` prendono le schede come il passo 3 | da fare |
| **F** | Una strada sola | «Lo compongo con le mie schede» sparisce dentro «Me lo scrive Myono»; i piani `SCHEDULES` che ci sono si leggono come prima (`ScheduleWeeks`, `GymBuilder.putOnTheCalendar`), e uno nuovo non nasce più | **fatto (02/11)**: niente foglio, `/piani/schede/nuovo` porta a «Nuovo piano», la carta della home anche; «Modifica il piano» resta per quelli che ci sono. L'ultima porta che creava un piano di schede, «Mettila anche in calendario» della creazione guidata, dal 03/11 porta le schede nel piano dell'atleta o in «Nuovo piano» (Luca: *«Mettila anche in calendario anche in guidata»*, DECISIONI 2026-11-03 (7)). Resta `SchedulePlanService.create` senza chiamanti fuori da `ASchedulePlanLandsOnTheCalendarIT`, che lo usa per preparare i piani di schede: da potare riscrivendo quelle preparazioni. DECISIONI 2026-11-02 (42) |
| **R** | La rotazione A/B | più schede che sedute: la settimana A ne usa una parte e la B il resto, nell'ordine scelto; la nota del giorno dice quale | **fatto (02/11)**, con il 3: A le prime, B le seguenti ricominciando dalla prima, al più il doppio delle palestre; la nota non dice «A» o «B», dice la scheda |

> **[28/11]** Passo 4: dal 28/11 lo scheletro e i candidati non ci sono più. Le schede che mancano le progetta il modello
> (`GymDesigner`, da `GymBuilder.writeForAPlan`), che riceve le forme delle schede spuntate e le completa seguendo
> `GymRules.TEXT`; i giorni li decide ancora il calendario del piano. DECISIONI 2026-11-28 (9), §112.

**Da mostrare prima** (i mock, 30/09: *«prima voglio i mockup»*): la domanda nel modulo («Hai già 4 schede di palestra: uso
quelle, ne scrivo di nuove, o le tue più quelle che mancano?»); l'elenco delle schede con l'etichetta e la spunta; la pagina del
piano con le sedute a mano contate; una settimana A e una B.

**Deciso da Luca, da fare nei passi 3-4:**

- **Lo scopo e il pesante** sono nel passo 1 (`SessionLoads`, le costanti con le sue parole). **Il carico vicino al massimale non
  si legge a parte**: con più di otto ripetizioni non ci si arriva (un 8RM è circa l'80% del massimale), e con otto o meno è già
  forza dalle ripetizioni. Il recupero decide solo quando le serie non dicono ripetizioni.
- **Lo scarico con le schede dell'atleta**: la settimana di scarico porta i carichi al 70%. **Fatto il 03/11** (Luca: *«la
  scheda in esecuzione deve mettere da sola i carichi al 70%»*): «Esegui» li mette da solo, per difetto sul passo
  dell'attrezzo, senza aumento, e la scheda non cambia; il tracker e la nota dicono «carichi più leggeri», senza il numero
  (dal 01/12 «Esegui» non li mette più da solo: li propone, con «Abbassa» e «Lascia così», DECISIONI 2026-12-01 (22))
  (DECISIONI 2026-11-03 (2)).
- **Due sedute medie sullo stesso distretto in giorni vicini** solo se l'atleta ha detto sì a «Due attività uguali di fila».
  Oggi quella scelta è in «Organizza» (`users.alike_days_apart`, V188; `UserService...neverAlikeBackToBack`, le scelte «Si può» e
  «Mai»), non nel modulo del piano, e **vuota vale «si può»** (Davide, 30/10: *«una settimana può reggerne 7»*). Luca dice «se non
  ha accettato no»: da chiedergli se il vuoto diventa «no» e se il modulo del piano deve chiederlo.
- **I recuperi delle schede che scrive Myono** sulla griglia di 30 secondi, da 60 al massimo che Luca conferma, e quelli per
  scopo delle sue parole (forza 150 a 8 ripetizioni e 180 sotto, massa 90-150, tenuta 60-90). Oggi `GymSkeleton.dosage` ne scrive
  fuori griglia (75, 105, 45) e la forza da 5 con 150: si corregge lì, con l'editor delle schede che propone la stessa griglia.
  **Fatto il 02/11** (DECISIONI 2026-11-02 (39)): il massimo è 300 (Luca), i recuperi dalle ripetizioni sulla griglia, la
  scheda dalla chat portata sulla griglia dal server, il campo che la propone. Resta per Luca: se il campo deve rifiutare (o
  arrotondare) un recupero fuori griglia, invece di proporla soltanto.
  > **[28/11]** `GymSkeleton.dosage` non c'è più: i recuperi li decide il modello dalle regole di `GymRules.TEXT` (F), e il
  > server li porta sulla griglia (`GymCardCheck`). §112.

**Domande ancora aperte:**

- **Per Davide**: le soglie della forma, che sono di Claude (un lato sotto un quarto delle serie è un complemento; spinta o
  trazione da sette decimi del busto); il core, il polso e il gomito tolti dal pesante (due esercizi di addominali ci sono in quasi
  ogni scheda); `STRENGTH` e `TRAINING` come la stessa disciplina per il piano di palestra.
- **Per Luca**: ~~quando due schede sono pesanti, quale prende il giorno pesante~~ (deciso il 02/11: più distretti doppi, poi
  più serie); ~~il massimo dei recuperi~~ (300, 02/11); ~~il «no» di default~~ (deciso il 02/11: per il piano il vuoto vale «no»,
  e il modulo lo chiede). Restano: se il campo del recupero della scheda deve rifiutare o arrotondare un recupero fuori
  griglia invece di proporla; se potare `SchedulePlanService.create`, che dal 03/11 non ha chiamanti fuori dalle prove.
  ~~Se «Mettila in calendario» del builder delle schede debba creare un piano scritto da Myono invece di un piano di schede~~
  (deciso il 03/11: le schede vanno nel piano dell'atleta che ha la palestra, o in «Nuovo piano» già spuntate; e i chili
  dell'ultima volta anche nella scheda sola della guidata, DECISIONI 2026-11-03 (7)). ~~Se la scheda in esecuzione debba applicare da sola il 70% della settimana di scarico~~ (deciso e
  fatto il 03/11: sì, DECISIONI 2026-11-03 (2)).
- **Da fare**: il passo 5 (Hyrox, CrossFit e i blocchi verso una gara). ~~La forma che manca nelle schede che scrive Myono~~
  (fatta il 03/11: accanto alle schede spuntate lo scheletro sceglie le sedute che le completano, DECISIONI 2026-11-03 (3)).
- **Per Davide** (03/11): i chili dell'ultima volta copiati serie per serie anche quando la scheda nuova chiede altre ripetizioni
  (la regola dell'editor, DA-FARE §33); un carico dal massimale non c'è. E la tabella delle famiglie in
  `GymSkeleton.complementing` (ha gambe e ne manca una → parte alta; ne mancano due → spinta e tirata; ha un total body →
  total body), che è una proposta di Claude.
  > **[28/11]** `GymSkeleton.complementing` non c'è più, e la tabella delle famiglie con lei: accanto alle schede spuntate
  > decide il modello che cosa manca (`GymDesigner`, con `GymRules.TEXT`). A Davide resta da rileggere quel testo (§112).

**Se non si fa:** chi ha già le sue schede e crea un piano di palestra si vede scrivere sedute «Palestra pesante» senza scheda,
accanto alle sue schede che restano fuori dal piano; le sue sedute scritte a mano occupano il giorno ma il piano ne aggiunge
altrettante, e la settimana ha una palestra in più di quelle che ha chiesto.

## 66. La pagina Tester: chi usa l'app, quanto e cosa — *decisa il 03/11, da fare in un'altra sessione*

**Cos'è.** Luca, 03/11, per il pilota con i primi coach e i loro clienti: vedere per ogni tester l'ultimo accesso, quante
volte apre l'app nel giorno, le funzioni più usate, le foto caricate, i messaggi inviati, i check-up fatti, se ha creato un
piano, se ha riorganizzato la settimana. *«Metti in da fare la pagina tester»*.

**Cosa c'è già (verificato il 03/11 su `main`).** Si conta senza scrivere niente di nuovo: i messaggi in chat
(`chat_messages`), i check-up (`daily_check_ins`), le schede e i piani con la data (`training_plans`, `macro_cycles`), gli
allenamenti con la provenienza - a mano, `.FIT`, Salute, dal vivo - (`activities`), le proposte del controllo del mattino
approvate o lasciate (`week_adaptations`, 30 giorni), e ogni funzione che chiama il modello con il suo nome - chat, foto,
schede del coach, «Ripianifica la settimana» - (`ai_calls`, 90 giorni).

**Cosa manca.** L'ultimo accesso e gli accessi del giorno (c'è solo `persistent_logins.last_used`, l'ultimo uso del
«ricordami»), le condivisioni nelle storie, le riorganizzazioni dalla chat e gli spostamenti a mano (la seduta ha solo il
segno `moved`, senza quando).

**Cosa si fa.**
- **Un registro degli eventi d'uso**: una riga per azione - app aperta (una al più ogni N minuti), check-up, messaggio,
  foto, piano o scheda creati, settimana riorganizzata (chat, «Ripianifica», a mano), proposta del mattino approvata o
  lasciata, allenamento eseguito o importato, condivisione nelle storie - con l'atleta, il tipo e il quando. **Niente
  contenuto**: né il testo, né i numeri di salute. Si tiene 90 giorni e lo cancella il lavoro notturno, a fette; se ne va con
  l'account e con il reset. Solo per le azioni che non si ricavano già dalle tabelle sopra.
- **La pagina «Tester»**, visibile solo agli account di un elenco (come `AI_CONTEXT_ACCOUNTS`: le email restano su
  Railway, mai nel repository), negata a tutti gli altri dal server - nell'app e nel browser, che sono la stessa pagina:
  - in cima i numeri del pilota: chi ha fatto il check-up 5 mattine su 7 nella prima settimana, chi ha approvato almeno una
    proposta del mattino nei primi 14 giorni, chi è attivo alla quarta settimana;
  - la lista dei tester: ultimo accesso, giorni attivi su 7, check-up su 7, messaggi, foto, piani, proposte approvate o
    lasciate, condivisioni;
  - il dettaglio di una persona, giorno per giorno: cosa ha fatto, mai cosa ha scritto.
- **Non da TestFlight**: TestFlight sceglie chi installa l'app, non chi vede cosa dentro; e l'app carica il sito, quindi la
  protezione è del server, per account.

**Due decisioni prese apposta (Luca, 03/11).**
- **È un'eccezione a «ogni atleta vede solo i suoi dati» e alla S7** (*«aggregati pseudonimi con un tetto, non una traccia
  per persona»*, §6): per il pilota, con tester che si conoscono e lo accettano, una vista per persona; dopo il lancio si
  torna ai soli aggregati. Va scritta nell'informativa e accettata dal tester al primo accesso (§67, §68), e vale per il
  periodo del test.
- **Niente dati di salute nella pagina**: quante volte e quando, sì; sonno, dolori, peso, note, chat, no.

**Se non si fa.** Il pilota si giudica a sensazione e con quello che i tester raccontano: i numeri che dicono se il servizio
crea l'abitudine (check-up, proposte approvate, attivi alla quarta settimana) non li vede nessuno.

## 67. Il messaggio per i tester, al primo accesso — *fatto il 07/11 a card, con l'NDA per prima (ramo `messaggio-tester-card`, DECISIONI 2026-11-07 (11)); aspetta il via di Luca*

**Cos'è.** Luca, 03/11: un messaggio al primo accesso, o alla prima riapertura dell'app dopo l'aggiornamento, che spieghi ai
tester cosa vogliamo che facciano, cosa provare e segnalare, e di condividere gli allenamenti nelle storie taggandoci.
*«Carica anche il testo del messaggio ok da fare così lo implemento con altra sessione»*.

**Come.** Una volta per account (si ricorda che l'ha visto), dopo le spunte della §68 e prima della home; e una voce del menu
per rileggerlo. Le parti fra parentesi quadre le fornisce Luca. La riga sui dati va solo se la pagina Tester (§66) è attiva
e scritta nell'informativa.

**Il testo:**

> **Benvenuto nel test di Myono 👋**
>
> Grazie per provare Myono prima di tutti. Myono è un coach che ogni mattina guarda come stai e sistema i tuoi allenamenti
> della settimana, per allenarti con continuità senza esagerare.
>
> **Cosa ti chiediamo, ogni giorno (2 minuti)**
> 1. **Al mattino fai il check-up**: come hai dormito, energia, dolori. Ci vogliono 30 secondi.
> 2. **Guarda il Controllo del mattino** sulla home: se ti propone un cambio, scegli **Approva** o **Lascia com'è**.
> 3. **Allenati come sempre e registra**: collega Apple Salute o Health Connect, oppure esegui una scheda o una corsa
>    dall'app, oppure scrivi l'allenamento a mano.
> 4. **Se senti un dolore, dillo al coach in chat**: ti proporrà come adattare la settimana.
>
> **Cosa ti chiediamo di provare almeno una volta**
> - creare una scheda e allenarti con quella;
> - caricare la foto di una scheda o di un pasto;
> - chiedere al coach di ripianificare la settimana («giovedì non posso, sabato ho poco tempo»);
> - condividere un allenamento nelle storie (sotto).
>
> **Cosa segnalarci**
> - **Qualcosa non funziona**: uno screenshot, cosa stavi facendo, cosa ti aspettavi.
> - **Il coach dice una cosa sbagliata o strana**: lo screenshot della risposta.
> - **Non sei d'accordo con una proposta del mattino**: dicci perché. È la segnalazione più preziosa.
> - **Qualcosa non si capisce**: anche questo è un difetto.
>
> Scrivici su [WhatsApp / email / canale].
>
> **Condividi i tuoi allenamenti 📸**
> Dopo un allenamento tocca **Condividi**: Myono prepara l'immagine per le storie. Pubblicala su Instagram taggando
> **[@account]** e usando **[#hashtag]**. Ogni storia ci aiuta a farci conoscere, e le ricondivideremo.
>
> **Da sapere**
> - Il test dura fino al **[data]**. Alla fine avrai un'offerta riservata per i primi iscritti.
> - Myono non fa diagnosi e non sostituisce il medico: per un dolore che non passa, rivolgiti a un professionista.
> - I tuoi dati restano tuoi. Durante il test guardiamo quanto vengono usate le funzioni, non cosa scrivi.
>
> Buon allenamento!
> **[Luca e Davide]**

**Se non si fa.** I tester aprono l'app senza sapere cosa ci si aspetta da loro: provano due schermate e smettono, e le
segnalazioni arrivano a caso.

### 67b. La versione a card, con «Accetta e continua» su ognuna — *fatta il 07/11: quattro card con l'NDA in testa, la tabella `agreements` (V214) al posto di `tester_acceptances`*

**Cos'è.** Luca, 04/11, visto il messaggio fatto con una spunta sola: *«Anzi il messaggio è diviso in card e in fondo a ogni
card di quelle che hai mostrato metti un bottone "accetta e continua" che apre la card successiva. Come detto, deve essere la
prima cosa che si trovano davanti dopo l'onboarding e non possono fare nessun'altra operazione finché non hanno completato
tutte le card e spuntate tutte le card con accetta e continua»*, e *«non scrivere ancora niente a codice, mettilo solo con
tutti i dettagli nel documento pronto da richiamare e implementare quando sarà»*.

**Da dove si parte.** Il ramo `messaggio-tester` (DECISIONI 2026-11-04 (23)), non ancora su `main`, ha già:
- la pagina `/il-test` a schermo intero (`fullScreen`), `user/tester-welcome.html`, `TesterWelcomeController`;
- il cancello in `OnboardingGate`: finito l'onboarding, finché manca l'accettazione, ogni pagina (anche htmx, con
  `HX-Redirect`) porta lì, e la porta aperta si ricorda in sessione solo dopo;
- la colonna `users.tester_terms_accepted_at` (V203), i testi `tester.*` in italiano e inglese, i valori dall'ambiente
  (`TESTER_CONTACT`, `TESTER_INSTAGRAM`, `TESTER_HASHTAG`, `TESTER_SIGNED`; `TESTER_ENDS_ON` non c'è più dal 07/11, e i valori
  quando la variabile manca sono in `OPERAZIONI.md`, V214);
- la voce «Account» → «Il test» per rileggerlo; le prove `TheTesterMessageTest` e `OnboardingGateTest`.
Si cambia quello, non si riscrive da capo. **Se il ramo non è ancora su `main`**, V203 non è mai partita in produzione e si
può cambiare; se è già su `main`, la tabella sotto è una migrazione nuova e la colonna resta come «tutte accettate».

**Come deve essere.**
1. **Tre card, una alla volta, nell'ordine del mock** (Luca, 04/11, con le catture del mock: *«anzi tre card uniche che sono
   queste in foto, dove vedi card doppia, uniscila in una»* - le due carte che stavano in una cattura diventano una card
   sola, con i due titoli dentro):
   1. **«Ogni giorno, 2 minuti» + «Prova almeno una volta»**, chiave `daily`: sopra, il titolo «Benvenuto nel test 👋» e le
      due righe su cos'è Myono; dentro la card i quattro passi numerati, poi il secondo titolo e i quattro punti da provare;
   2. **«Cosa segnalarci»**, chiave `report`: i quattro casi e «Scrivici su …» se c'è `TESTER_CONTACT`;
   3. **«Condividi i tuoi allenamenti» + «Da sapere»**, chiave `share`: la condivisione (con Instagram e hashtag se ci sono),
      poi il secondo titolo con la fine del test se c'è `TESTER_ENDS_ON`, il medico, i dati, «Buon allenamento!» e la firma.
   In cima un segno di dove si è, «1 di 3», e **le frecce per tornare indietro e rileggere** (Luca, 04/11: *«metti le frecce
   per tornare indietro e rileggere»*): «‹» sulla card 2 e 3 riporta alla precedente, che si rilegge con la sua accettazione
   già data (il bottone dice «Accettata» e «›» riporta avanti); tornare indietro non toglie niente. L'ordine è quello del
   mock, confermato da Luca il 04/11. Si vede la card del momento; le card già accettate non si vedono durante il
   percorso (riletto dal menu si vedono tutte, sotto).
2. **In fondo a ogni card il bottone «Accetta e continua»**, a tutta larghezza, che salva l'accettazione di quella card e apre
   la successiva. **La card scivola a sinistra e la successiva entra da destra** (Luca, 04/11: *«una volta che l'utente scrive
   accetta e continua, quella attuale scivola a sinistra e la successiva entra da destra»*): un `translate` sulle due card,
   con le durate e le curve di casa (`--motion-in`, `--ease-exit` per quella che esce, `--ease-snap` per quella che entra),
   niente con «riduci movimento»; senza script la pagina arriva già sulla card successiva.
   **Alla fine dell'ultima card** (Luca: *«Alla fine dell'ultima card metti accetto le condizioni e ci metti la spunta con la
   data e l'orario»*): la casella **«Accetto le condizioni»**, e il bottone **«Accetta ed entra»** che la richiede (il server
   la chiede davvero, come oggi). Spuntata e inviata, accanto alla spunta compaiono **la data e l'ora dell'accettazione**
   («Accettate il 4 novembre 2026 alle 16:42», nel fuso dell'atleta), e così resta quando si rilegge dal menu.
3. **Niente altro finché non sono accettate tutte**: il cancello porta alla **prima card non ancora accettata** da qualunque
   pagina (anche dopo un'uscita, un altro telefono, il giorno dopo: lo stato è sul server, non nella pagina). Nessuna barra,
   nessun menu, nessun «Indietro» verso l'app.
3b. **Prima dell'onboarding, non dopo** (Luca, 04/11: *«Prima dell'onboarding non dopo. Subito dopo primo accesso o al primo
   riaccesso ogni utente, dopo averlo pushato»*). Quindi:
   - **un account nuovo**: registrazione → **le tre card** → l'onboarding → l'app. Il cancello guarda prima le card e poi
     l'onboarding (oggi `OnboardingGate` fa il contrario: le card vanno prima di `onboarding.isOpen`), e le pagine
     dell'onboarding (`/welcome/**`) restano chiuse finché le card non sono accettate;
   - **un account che c'è già**, al primo accesso dopo il rilascio che le porta: le tre card prima di qualunque altra pagina,
     anche se ha finito l'onboarding da settimane (Luca e Davide compresi);
   - le pagine sempre aperte del cancello (l'uscita, l'informativa, i termini, gli errori, i fogli di stile) restano aperte:
     chi deve accettare delle condizioni deve poter leggere l'informativa e poter uscire.
4. **Sul server, una riga per card accettata**: tabella `tester_acceptances (user_id, card, version, accepted_at)`, chiave
   `(user_id, card, version)`, `user_id` con `ON DELETE CASCADE` e il suo indice (`EveryForeignKeyIsIndexedTest`); `card`
   una delle tre chiavi (`daily`, `report`, `share`) con il `CHECK`; `version` la versione del testo
   (`v1`). Chi cancella: va via con l'account. «Accetta e continua» è un `POST /il-test/{card}`: il server accetta solo la
   **prima card mancante** (una card fuori ordine, o già accettata, non scrive niente e riporta alla card giusta), e l'ultima
   scrive anche `users.tester_terms_accepted_at` (o la sua erede), che è quello che il cancello guarda per lasciar passare.
5. **Senza script funziona**: ogni card è un modulo con il suo bottone, e la risposta è la pagina con la card successiva.
   Con lo script, la card nuova entra con il movimento di casa (`--motion-in`), e il battito sul bottone.
6. **Riletto dal menu** («Account» → «Il test»): tutte le card una sotto l'altra, ognuna con «Accettata il …» al posto del
   bottone, e in fondo «Torna a Myono».
7. **Se il testo cambia** (una versione nuova di una card), da decidere: chi l'aveva accettata la riaccetta, o no. Proposta:
   la versione nella chiave permette di chiederlo; si decide al primo cambio.

**Le spunte della §68** (riservatezza, non concorrenza), quando Luca avrà i testi, diventano **card dello stesso percorso**,
prima di queste o dopo «Benvenuto», con lo stesso «Accetta e continua»: un meccanismo solo per tutto quello che si accetta
all'ingresso.

**Deciso il 04/11.**
- Si torna alla card prima con le frecce, solo per rileggere, senza disaccettare (sopra).
- Chi usa già l'app (Luca, Davide, i tester di oggi) fa il percorso alla prossima apertura: sì, come per la versione con la
  spunta sola.

**Le prove da scrivere**: il cancello porta alla prima card mancante da ogni pagina, **anche dall'onboarding**, e lascia
passare solo con tutte (poi l'onboarding, se non è finito); la spunta finale con la data e l'ora scritte; un `POST`
fuori ordine non scrive; l'ultima apre la home; la pagina resa con una card sola e «1 di 3»; riletta, tutte con la data;
nessun segnaposto senza i valori dell'ambiente. Poi col dito a 360 e 390: tre «Accetta e continua» (l'ultimo «Accetta ed entra») e si entra; uscire a
metà e rientrare riporta alla card giusta.

**Se non si fa.** Resta la pagina lunga con una spunta sola in fondo: si scorre fino alla spunta senza leggere, e
l'accettazione vale per un testo che nessuno ha guardato.

## 68. Le spunte di riservatezza e non concorrenza, al primo accesso — *fatte il 07/11 con l'NDA di Luca rivisto, la prima card del percorso (§67b); da far rileggere a un legale*

**Cos'è.** Luca, 03/11: *«Possiamo mettere un nda e non concorrenza da firmare/spuntare direttamente in app? Hanno già provato a
copiarci»*, e poi *«Anche la spunta nda e non concorrenza, il resto lo fornirò io»*.

**Cosa si fa.**
- Al primo accesso, prima del messaggio della §67, le **«Condizioni del programma di test»** con i testi di Luca, e due
  spunte separate:
  1. «Ho letto e accetto le condizioni del programma di test»;
  2. «Approvo specificamente le clausole [elenco con i numeri]», per quelle che la legge vuole approvate a parte
     (articoli 1341-1342 del Codice civile, e il Codice del consumo con un consumatore).
- Senza le due spunte non si entra; chi c'è già le trova al primo accesso dopo il rilascio.
- **Si registra l'accettazione**: l'atleta, l'istante, la versione del testo accettato. Una versione nuova delle condizioni si
  chiede di nuovo. La riga se ne va con l'account; è la prova, quindi non con il reset.
- I testi nelle due lingue dell'app; quello che fa fede lo decide Luca.

**Detto a Luca prima di decidere (03/11), e da sentire con un avvocato.**
- La riservatezza con la spunta regge per quello che non è pubblico, se le clausole pesanti sono approvate a parte, e deve
  lasciare libere le storie che chiediamo di condividere (§67).
- Una **non concorrenza imposta a un tester consumatore con una spunta è con ogni probabilità nulla** (articolo 2596 del
  Codice civile: per iscritto, limitata, e pensata fra imprese o con un compenso). Regge di più la clausola di non uso:
  «non usare le informazioni riservate ricevute nel test per sviluppare, o aiutare a sviluppare, un prodotto concorrente».
- Con i coach del pilota, che sono professionisti e prendono una commissione, un accordo a parte firmato con una firma
  elettronica, non una spunta: lì un limite circoscritto e pagato può reggere.
- Quello che protegge di più da chi copia non è l'app: il marchio registrato, le regole e le istruzioni al modello che
  restano sul server, l'accesso su invito, e le prove con data certa.

**Se non si fa.** I tester usano l'app senza aver accettato niente: le informazioni riservate del test non hanno la misura
che la legge chiede per proteggerle come segreto commerciale.

## 69. Le misure contro chi copia — *decise il 03/11; quasi tutte di Luca, fuori dal codice*

**Cos'è.** Luca, 03/11: *«Hanno già provato a copiarci»*, e poi *«Anche le misure preventive come la PEC a me stesso mettila in
da fare»*. L'idea e le funzioni di un'app non si proteggono; si proteggono il nome, il segreto commerciale e la prova di
esserci stati prima.

**Cosa si fa.**
- **Il marchio «Myono» registrato**, se non lo è ancora: all'UIBM per l'Italia o all'EUIPO per tutta l'Europa, nelle classi
  del software e dei servizi di allenamento. È la protezione più concreta e la meno cara contro chi imita. *Luca.*
- **Le prove con data certa**: una PEC a se stessi con i materiali chiave - la specifica, i documenti di prodotto, le
  decisioni, le schermate principali, i mock - da rifare a ogni tappa importante; la storia del repository fa già da prova
  delle date del codice. *Luca.*
- **Il segreto commerciale, con le «misure ragionevoli»** che la legge chiede per proteggerlo (articolo 98 del Codice della
  proprietà industriale): il repository resta privato; l'accesso all'app resta su invito; le regole che decidono la
  settimana, i piani e i controlli, e le istruzioni al modello, restano sul server e non arrivano mai al telefono; la vista
  del contesto intero del modello (`AI_CONTEXT_ACCOUNTS`) resta solo a Luca e Davide; le spunte della §68 per i tester e un
  accordo firmato per i coach.
- **L'accordo con i coach del pilota**, firmato con una firma elettronica: la commissione, la riservatezza, il non uso delle
  informazioni per un prodotto concorrente, ed eventualmente un limite circoscritto e pagato. *Luca, con un avvocato.*
- **Il tentativo di copia già visto**: conservare quello che c'è (messaggi, schermate, date) e sentire un avvocato sulla
  concorrenza sleale (articolo 2598 del Codice civile), che vale anche senza un accordo firmato. *Luca.*

**Se non si fa.** Chi copia il nome o l'aspetto non si ferma, e il giorno che serve dimostrare di esserci stati prima, o che
le informazioni erano riservate, mancano le prove.

## ~~70. Il pallino sul fumetto di Myono quando il coach ha scritto~~ — *fatta il 05/11 (DECISIONI 2026-11-05 (17)): ogni messaggio del coach, anche di Java; si spegne aprendo la chat; in chat «Nuovo». Le notifiche del telefono restano nella §75*

**Cos'è.** Il 04/11, guardando la barra in basso, Luca ha chiesto il mock di un'icona di avvisi; poi *«metti un'icona
identica a quella del mockup, col fumetto e la pallina che indica che il coach gli ha scritto qualcosa»*. Il calendario resta
(variante B): il pallino va sul fumetto di Myono, che c'è già. Alla domanda «adesso o in lista?», il 04/11: *«Avvisi del coach
in da fare»*. Il colore resta quello del mock, il secondo colore della tavolozza (*«Il pallino deve essere rosso e sposta
la... Niente, lascialo così»*), e di norma non c'è: compare solo quando il coach ha scritto qualcosa che l'atleta non ha
ancora letto.

**Da decidere prima di scriverlo.**
- Che cosa accende il pallino: un messaggio del coach che l'atleta non ha chiesto (il parere del mattino, una proposta di
  settimana, un risultato letto da una foto), una risposta arrivata mentre l'atleta era su un'altra pagina, o tutte e due.
- Quando si spegne: aprendo la chat, o leggendo il messaggio (la chat aperta in fondo).
- Se, nell'app, vale anche una notifica del telefono: è un altro lavoro (il permesso, il pezzo nativo, un'app nuova).

**Come.** Il server sa da sé che cosa non è letto (l'ultimo messaggio del coach contro l'ultima apertura della chat, per
atleta), e la barra lo disegna con la pagina: nessuna richiesta in più da ogni pagina. Fra Home, Calendario e Chat la pagina
non si ricarica, quindi il pallino segue lo scambio (`src/main/resources/static/CLAUDE.md`, «Home, Calendario e Chat»).

**Dal 05/11 il coach scrive da solo** (`CoachNudges`, DECISIONI 2026-11-05 (14)): le proposte, il test, il sonno, il cibo. Sono
i primi messaggi che il pallino accenderebbe.

**Se non si fa.** Quello che il coach scrive da solo si vede solo entrando in chat, e chi non ci entra non lo legge.

## 71. ~~«La tua settimana tipo» al posto di «Stile di vita e orari»~~ — *superata il 13/11: la pagina se n'è andata; resta il rilascio dopo, che toglie le colonne delle ore*

**Cos'era.** Luca, 04/11: la pagina degli orari doveva diventare «La tua settimana tipo», la base dei piani. Il 13/11 ha deciso
l'opposto: *«Togliamo la gestione degli orari [...] Stile di vita e orari è una copia di riorganizza settimana: non ha più senso
di esistere se l'utente può fare tutto tramite la funzione riorganizza la settimana»*. Fatto lo stesso giorno
(`docs/DECISIONI.md`, 2026-11-13 (25)): un giorno è sì o no, dai giorni «no» del piano e da un tocco in «Riorganizza» per quella
settimana; la pagina, il passo 2 di «Sistema la settimana» e il passo delle ore dell'ingresso non ci sono più.

**Cosa resta: il rilascio dopo** (`OPERAZIONI.md`, V227), quando questo è in produzione con il deploy `SUCCESS` e Luca dà il via:
1. una migrazione che toglie `athlete_week_days.minutes`, `moments`, `sport` e `kept_minutes` con i loro `CHECK`, toglie le righe
   con `trains` nullo e rende `trains` `NOT NULL`; e `users.never_train_days` con il suo `CHECK` (V106);
2. la voce `athlete_week_days.sport` di `EveryStoredEnumFitsItsCheckIT` (l'alias `POST /orari/giorno` è uscito il 30/11);
3. i giorni da spuntare di «Riorganizza» restano, e scrivono `athlete_week_days.trains` (il 30/11 per qualche ora erano usciti,
   poi sono tornati: DECISIONI 2026-11-30 (11)). Restano `athlete_weeks.confirmed_at`, che
   la carta «Sistema la settimana» della Home legge.

**Se non si fa.** Quattro colonne e un alias che nessuno usa restano nel database e nel codice, e chi legge lo schema crede che
le ore esistano ancora.

**13/11, Luca: togliere la pagina invece di trasformarla** (*«occupati di eliminare la sezione "stile di vita e orari"… verificando
che la rimozione non rompa nessuna logica altrimenti suggerisci come rimuoverlo»*). L'inventario: la pagina si toglie, i dati no
(`athlete_weeks`, `athlete_week_days`: li leggono «Riorganizza», il piano, la carta del mattino, i prompt, la Home e l'ingresso).
Prima di toglierla vanno spostate tre cose: il salvataggio dei giorni del foglio «Riorganizza» (`POST /orari/giorno`), il passo 1
di «Sistema la settimana», e la conferma della settimana per chi non ha un piano (l'unica è `POST /orari/conferma`). E tre
decisioni di Luca: il passo 1 dentro `/settimana` o dentro «Riorganizza»; la conferma senza piano (un bottone su `/settimana`, o
la carta che tace senza niente da smistare); la disciplina preferita (si toglie, o va nella pagina che resta). Poi due rilasci:
il codice (e una migrazione che allenta il CHECK su `moments`), e dopo il deploy le colonne morte (`moments`,
`users.never_train_days`). `AppSection.HOURS` resta come nome, con un altro indirizzo: i messaggi già salvati lo nominano.

## 72. I «?» che restano, e «Modifica» su un piano generato — *decisi il 04/11, da fare*

- **I sessanta «?» fuori dalla home** dicono a cosa serve il riquadro, in una frase, come quelli della home (2026-11-04 (22);
  la regola in `src/main/resources/CLAUDE.md`). I più lunghi stanno nel piano, nel costruttore delle schede, nella creazione
  guidata, nei dispositivi e negli import.
- **«Modifica» sulla pagina di un piano generato da Myono** (quella con il calendario): oggi solo i piani a schede si
  modificano (`/piani/{id}/modifica`). Va deciso cosa vuol dire modificarlo: cambiare i giorni e la durata e far riscrivere il
  futuro, o il nome e basta.

**Se non si fa.** I «?» restano lunghi e tecnici fuori dalla home, e un piano generato si cambia solo eliminandolo e
rifacendolo.

## 73. Due tavolozze rosa: «Synth chiaro» e «Synth scuro» — *mock del 05/11, in lista*

**Cos'è.** Luca, 05/11, cerchiando due rosa su una locandina: *«Fai un mock della palette [...] intese come due palette
diverse con accento come quei due campioni»*; visto il mock, *«Palette mettile in da fare»* (e *«Le tavolozze mettile in da
fare»*).

**Come, dal mock** (catture a 390, fatte con lo stesso CSS della tavolozza rosa di oggi):
- **Synth chiaro**: accento `#DE58A7`, inchiostro sull'accento scuro (`#14000c`);
- **Synth scuro**: accento `#C0416B`, inchiostro sull'accento bianco (`#ffffff`);
- per tutte e due il fondo blu notte e il secondo colore `#39cdfe` restano quelli della tavolozza rosa; ognuna è un blocco
  `:root[data-accent=...]` come le altre, con il suo bottone nel selettore del colore e le sue chiavi nelle due lingue.

**Da decidere prima di scriverle.** Se il logo, la scritta «Beta» e l'onda del saluto seguono l'accento della tavolozza o
restano nel rosa del marchio (nel mock restano rosa). E il contrasto del testo sull'accento si guarda con `controllo-ui`
sulle due, alla larghezza del telefono.

**Se non si fa.** Le tavolozze restano quelle di oggi: nessun danno, solo la scelta in meno.

## 74. ~~Il numero di versione conta solo l'ultimo commit di un push~~ — *chiusa il 05/11: non si corregge*

**Chiusa da Luca** lo stesso giorno: *«Numero di versione è uguale basta cambi e ci siano numeri dopo il punto»*. Il numero
cambia a ogni rilascio e ha sempre la cifra dopo il punto: basta così (`docs/DECISIONI.md`, 2026-11-05 (4)). Quello che segue
è la voce com'era.


**Cos'è.** Luca, 05/11: *«Il numero di versione che conta solo l'ultimo commit, mettilo in da fare»*. `ReleaseNumber`
legge la riga «Versione: grande» da `RAILWAY_GIT_COMMIT_MESSAGE`, cioè dal messaggio **dell'ultimo commit** del push: un push
con una funzionalità nuova in mezzo e una correzione in cima sale dopo il punto (v17.3) invece che prima (v18.0). Railway
non vede la storia di git, quindi il messaggio degli altri commit non arriva.

**Strade possibili, da scegliere.**
- **A.** Prima del push si guarda tutta la serie, e se un commit è grande la riga va anche nell'ultimo (a mano, o un controllo
  nell'hook prima del push che lo dice).
- **B.** La CI, che vede la storia, scrive nel database (o in un file della build) se fra il deploy di prima e questo c'è un
  commit grande; `ReleaseNumber` lo legge al posto del messaggio.
- **C.** Il Dockerfile riceve la storia (un `git log` fra due SHA non c'è nella build di Railway: andrebbe passato come
  argomento della build).

**Se non si fa.** Un rilascio con una funzionalità nuova a metà del push si numera come una correzione.

## 75. ~~Le notifiche del telefono per i messaggi del coach~~ — *spostata nel §101 (23/11)*

Davide, 23/11: *«Scrivi entrambi come due nuovi punti [...] (rinomina il 75)»*. Le notifiche push sono il §101, con quello che
questa voce diceva dal 05/11 e quello che serve per farle; gli allenamenti sugli orologi sono il §102.

## 76. «Riorganizza»: mai due attività lo stesso giorno senza permesso, e «annulla» toglie — *chiesta da Davide il 06/11, da fare*

**Cos'è.** Davide, 06/11: nella riorganizzazione della settimana due attività non finiscono sullo stesso giorno se l'atleta non
lo permette, e «annulla la palestra di domani» toglie quella seduta, non la sposta.

**Cosa c'è oggi, visto nel codice.**
- `WeekRequest(cannot, moves, minutes, handMoved, doubles, tests, alike)` non ha un posto per «togli»: la richiesta letta dal
  modello (`WeekRequestReader`, elenco chiuso) non sa dire un `DROP`, anche se `WeekRearranger` ha già `Op` MOVE, SHORTEN e
  DROP. Dove la richiesta diventa passi (`WeekRearrangementService`, la parte che fa di `request.moves()` delle sedute fissate)
  un «annulla» oggi finisce in uno spostamento o in niente.
- In `WeekRearranger.Search`, `placedByUs(session, day)` è falso per una seduta fissata dalla richiesta: così una seduta
  chiesta su un giorno resta accanto a un'altra già lì senza passare da `ask.doubles()`, cioè senza il permesso.

**Come, quando si fa.**
- Un campo `drops` in `WeekRequest` e nel prompt del lettore (sedute per giorno e sport, dall'elenco chiuso), mappato in passi
  `DROP` come quelli di «Toglile»; l'anteprima li mostra come tolti.
- Senza `doubles`, una seduta fissata non resta su un giorno occupato: si sposta l'altra, o si toglie se non ci sta, o
  l'anteprima chiede (la chiave di compromesso `chat.action.summary.rearrangeCompromise.run_and_gym_same_day` c'è già).
- Prove in `WeekRearrangerTest` e `TheWeekIsRearrangedAsAWholeTest` (le due regole), una per il lettore; documenti DECISIONI
  e SPECIFICA. Il ramo `riorganizza-permesso` è nato da `main` il 06/11 ed è vuoto: si può ripartire da `main`.

**Se non si fa.** «Annulla» non annulla, e la settimana riorganizzata può avere due attività lo stesso giorno contro il «no»
dell'atleta.

## 77. «Le tue schede» divise: quelle dell'atleta e quelle di Myono — *chiesta da Davide il 06/11, da fare*

**Cos'è.** Davide, 06/11: nella libreria le schede create o caricate dall'atleta da una parte, quelle scritte da Myono (dai
piani, dalla creazione guidata, la scheda del test di forza) dall'altra.

**Come, quando si fa.** Prima si guarda come si riconosce chi l'ha scritta: `macro_cycle_cards.myono_wrote` lo dice per le
schede di un piano, la scheda del test ha il suo segno (V211, `StrengthTestCard`); per le altre può servire una colonna
(migrazione, con il valore delle righe che ci sono). Poi due gruppi nella pagina, con le regole delle righe di elenco
(`src/main/resources/CLAUDE.md`), mock prima e catture a 360 e 390.

**Se non si fa.** Le schede dell'atleta si perdono fra quelle che Myono scrive da solo a ogni piano.

## 78. Il test segnato a mano si sceglie dai test di Myono — *chiesta da Davide il 06/11, da fare*

**Cos'è.** Davide, 06/11: segnando un test a mano nel calendario, il nome non si scrive libero ma si sceglie da un elenco di
test preimpostati di Myono.

**Come, quando si fa.** L'elenco c'è già nei messaggi, `planTest.title.*` (corsa, nuoto, palestra, camminata, escursione,
Hyrox, altro): il foglio «Fissa una gara o un evento» con il tipo «Test» mostra quella scelta al posto del nome libero, e il
server accetta solo quei valori (con la disciplina che ne viene, così `AthleteEventService.testsFollow` e il riorganizzatore
lo trattano come un test del piano). Prova sul modulo reso e sul rifiuto di un nome fuori elenco.

**Se non si fa.** Un test scritto a mano ha un nome qualunque, e la sua disciplina si indovina dal testo.

## 79. Il coach scrive schede anche per Hyrox e CrossFit — *approvata da Luca il 07/11, da fare*

**Chiesto.** Luca, 07/11: *«approviamo il lavoro che il coach può creare schede anche per Hyrox e CrossFit»*, con otto esempi
di schede base, *«da cui prendere spunto, non da copiare uno a uno»*.

**Cosa prendo dagli esempi** (le forme, non i testi):
- **I formati**: a tempo («nel minor tempo possibile», AFAP / For Time), AMRAP con una durata (20′, 50′), EMOM con una durata,
  a giri («5 giri, 3′ di pausa»), a scalare (21-15-9, 50-40-30-20-10, 9-7-5) e a salire e tornare (2-4-6-8-10 e ritorno).
- **I tre livelli del CrossFit**: solo corpo libero; corpo libero con attrezzi leggeri (kettlebell, wall ball, box, corda); il
  bilanciere pesante. Il carico «Rx» per uomo e donna accanto all'esercizio.
- **L'Hyrox**: le otto stazioni nell'ordine della gara con le loro misure per categoria (SkiErg 1000 m, sled push e pull, burpee
  broad jump, remoergometro, farmer carry, sandbag lunges, wall ball) e la corsa fra una e l'altra; in allenamento frazioni più
  corte (300 m di corsa, 50 m di slitta, 30 calorie) in AMRAP o a giri, e la forza in superserie (1A/1B, 4×6 e 2×10) con il
  circuito e la corsa nella stessa settimana.

**Come.** Come per la palestra (`GymSkeleton`, `GymCandidates`): Java imposta il formato, la durata e gli spazi per schema di
movimento dal livello e dallo scopo; il modello sceglie gli esercizi fra i candidati del catalogo (che ha già le 35 voci Hyrox e
CrossFit del 10/10); il server tiene il formato e i numeri. La scheda si esegue con il modulo dal vivo del suo sport (§40).

> **[28/11]** La palestra non è più fatta così: dal 28/11 la scheda la progetta il modello, con le regole come contesto e
> tutto il catalogo permesso, e Java controlla dopo (`GymDesigner`, `GymRules`, `GymCatalogue`, `GymCardCheck`; §112).
> `GymSkeleton` non c'è più. Quando si fa questa voce il modello da seguire è quello, non «Java imposta e il modello sceglie
> fra i candidati»: da ridire a Luca prima di cominciare.

**Da decidere con Davide**: le durate e i volumi per livello, e quando un WOD conta come seduta dura.

## 80. Ogni proposta di modifica degli allenamenti in Home e in chat, applicabile dalle due — *decisa da Luca il 07/11, da fare*

**Chiesto.** Luca, 07/11, con il «Myono dice» che prometteva *«il check mattutino dell'app ti proporrà la modifica con i suoi
pulsanti»* e nessuna proposta in giro: *«D'ora in poi tutti i consigli di modifica degli allenamenti, ad esclusione della modifica
dei carichi e degli esercizi interni a una scheda avviata, deve accadere con un messaggio in home e contestualmente un messaggio
in chat con la richiesta di applicare o no la modifica, sia in home sia dalla chat.»*

**Perché oggi non succede** (letto nel codice il 07/11):
- il controllo del mattino (`MorningCheck`, `WeekAdaptation`) propone solo per la stanchezza dei giorni prima: un dolore da
  solo non entra, e un dolore detto in chat diventa una riga solo quando l'atleta ne dà il numero da 1 a 10;
- nessuna proposta sa fare «il test di oggi non massimale»;
- la regola 8e del commento della Home (`DashboardCommentService`) fa promettere al modello la proposta del mattino ogni volta, che
  ci sia o no;
- il mattino e il passo nuovo di un test stanno solo in Home, le proposte del dolore e degli strumenti del coach solo in chat.

**Come.** Ogni proposta tiene il suo posto dove sta oggi, e se ne fa lo specchio dall'altra parte: un messaggio di Java in chat
(`CoachNudges`, un motivo per tipo) con «Applica» e «Lascia com'è» che chiamano gli stessi indirizzi della Home; e una riga in
«Myono propone» per le proposte nate in chat, che chiama `ChatService.decide`. Applicata da una parte, si chiude anche dall'altra.
E la regola 8e dice la proposta solo quando il server ne ha una.

## 81. La proposta del piano come calendario del mese — *fatta il 07/11 (DECISIONI 2026-11-07 (25)), su `main` dalla v1.9.5*

**Chiesto.** *«La prima schermata del piano [...] deve mostrarmi il calendario mensile, non la lista delle sedute col numero
scritto a parole [...] mi dice: io per ora l'ho fatto così, ti va bene? Sì, l'utente lo approva, no, scrivi delle modifiche.»*
**Mock** (07/11): in cima «Per ora l'ho fatto così: ti va bene?», i mesi del piano con il calendario di «Attività programmate»,
in fondo «Sì, metti a calendario» o «No, cambio qualcosa» con il riquadro per scrivere cosa: le parole rifanno la proposta, che
torna lì. **Fatta** la sera, dopo il via sul mock: i mesi dal mese d'inizio del piano, al più tre; le parole lette con
`PlanNoteReader` insieme a quelle del riquadro. **Dall'01/12** «No, cambio qualcosa» riporta al modulo, e il riquadro sotto la
proposta non c'è più (Luca: *«deve riportarmi indietro non aprire la input sotto»*; DECISIONI 2026-12-01).

## 82. Salute letta anche ad app chiusa — *per Luca (07/11)*

**Chiesto** (07/11): *«quando le apri, devono richiamare i dispositivi a cui sono sincronizzate [...] se no adesso bisogna
aspettare, bisogna manualmente andare [...] a refreshare Garmin, poi refreshare salute e poi a sua volta refreshare l'app per
vedere i dati aggiornati»*. L'app legge già Salute e Health Connect a ogni apertura e a ogni ritorno in primo piano; da quel
giorno la Home mostra subito quello che ha letto (DECISIONI 2026-11-07 (32)). Resta il ritardo che nessuna app toglie: i dati
entrano in Salute quando Garmin Connect si sincronizza con l'orologio, e Garmin Connect non si può svegliare da fuori.

**Cosa si farebbe.** Su iPhone la consegna in sottofondo di HealthKit: iOS sveglia l'app quando un'altra scrive un allenamento
in Salute, e l'app lo manda al server anche chiusa. Su Android Health Connect non avvisa: un lavoro ogni quindici minuti al
più, con il permesso di lettura in sottofondo delle versioni recenti. **Costa**: un permesso nuovo (su iPhone un profilo di
firma nuovo; oggi `native-projects.test.mjs` chiede che manchi), un modo per il telefono di parlare col server senza la pagina
aperta (un gettone del dispositivo: lavoro di sicurezza), la regola «niente si legge ad app chiusa» di `APP-MOBILE.md` da
cambiare, e il testo del consenso in una versione nuova.

**Scartata la strada di Garmin diretto** (la Health API di Garmin, che manderebbe gli allenamenti al server anche per la web
app): Luca, 07/11, *«garmin non dà più le API»*. La web app quindi non legge niente da un telefono.

**Chi.** Luca: *«tienilo da fare per Luca»*.

## 83. Le letture della Home la domenica — *il 15/11 quattro tolte, il 20/11 le doppie rimaste, il 27/12 le date segnate; tetto a 61; resta la lettura per riga*

**Trovato** l'08/11: la CI di main rossa a mezzanotte e un minuto, `TheHomeCountsItsQueriesIT` a 65 letture contro il tetto
di 60, sullo stesso numero prima e dopo il commit spinto. Il tetto era stato misurato in giorni feriali; la domenica e il
lunedì la Home propone la settimana dopo e legge di più, e quello che ha imparato dal 03/11 la porta oltre. Il tetto ora è 65,
con la misura scritta nella prova. **Da fare**: contare quali letture la domenica sono nate dal 03/11 (lo sforzo, i test, la
condizione nuova, i messaggi del coach) e togliere quelle che si possono fare in una; poi riabbassare il tetto.
**E il 09/11**, lunedì a mezzanotte e mezza di Roma, 66: rossa la CI della v1.10.0, e rosso uguale il commit di prima. Il
lunedì, con la settimana proposta e il messaggio del giorno in chat (V221), costa una lettura in più della domenica: il tetto
è 66, con la misura scritta nella prova.
**E il 15/11**, domenica, 68, anche su main da prima delle unioni del 14/11. Stampate le istruzioni con la loro pila
(DECISIONI 2026-11-15 (3)), tolte due letture di cose che la Home aveva già: gli obiettivi riletti dalla carta del cibo e
l'account riletto da «Attività recenti». Di nuovo 66, senza alzare il tetto (Luca: *«Trovo e tolgo le 2 letture»*). Poi altre due (*«Vai»*): il sesso per la carta dello
sforzo e i dolori aperti per l'impronta del coach. Misurata la settimana con l'orologio spostato: domenica e lunedì 64, gli altri
giorni 54; il tetto scende a 64. **Restano doppie**: l'ultimo check-up (i giorni stanchi della settimana proposta e la riga dei
DOMS) e le settimane degli orari con i giorni «no» dei piani (letti per settimana da tre strade), che chiedono di passare un
valore attraverso più servizi; l'account resta letto in più transazioni, una per servizio.
**Lasciate in lista il 15/11** (Luca: *«Lascia in lista»*): capitano solo la domenica e il lunedì e valgono 3-4 letture su 64,
sotto il tetto; toglierle vuol dire passare il check-up e le settimane attraverso 4-5 livelli del riorganizzatore
(`WeekRearrangementService.arrange` e i suoi rami), o tenere una memoria per richiesta nei servizi che può mostrare un valore
vecchio dopo un salvataggio. Il guadagno è piccolo e il rischio cade sulle proposte della settimana. Si riprende se la prova
torna rossa, o se il riorganizzatore si riscrive per altre ragioni.
**Tolte il 20/11** (Luca: *«Fai la fix doppia lettura home, poi porta in main»*): la settimana della carta, i giorni «no» dei
piani e l'ultimo check-up li legge una volta `OnePageReads`, creata dalla Home e passata ai servizi; senza, ognuno legge da sé
come prima (DECISIONI 2026-11-20 (7)). Domenica 63 → 59, lunedì 64 → 60, gli altri giorni 54; il tetto scende a 60.
**E il 27/12**, una domenica vera, 63 contro 62: le date segnate della settimana proposta si leggevano tre volte, ora una. 61 la
domenica e il lunedì, e il tetto scende a 61 (DECISIONI 2026-12-27 (6)).
**E una lettura per riga, trovata il 15/11** misurando la Home con uno sport «Altro» (DECISIONI 2026-11-15 (5)): la carta
delle ultime sessioni legge gli allenamenti una volta in più per ogni allenamento che disegna senza un voto, per sapere se ce
ne sono abbastanza di simili da chiederlo (`WorkoutEffectivenessService.ratingFor`), due per una corsa, che si confronta
anche con i trail. L'atleta della prova non la paga perché i suoi allenamenti non ne hanno bisogno: un'ora di corsa scritta
a mano ieri la porta da 64 a 66. **Da decidere**: una lettura sola per tutte le righe della carta, o il conto tenuto.

## 84. Ogni richiesta della Home anche in chat — *in corso (08/11)*

**Chiesto** (Luca, 08/11): *«Ti ho detto che tutti i messaggi che appaiono in home devono allo stesso tempo inviare un messaggio
e una notifica in chat.»* La regola era nata il 07/11 con «Quanto hai spinto?» ed era stata applicata solo lì. **Fatto
l'08/11**: «Pesati oggi» e «Sistema la settimana» (anche la carta degli orari senza un piano), `CoachNudges.Kind.WEIGH_TODAY` e
`WEEK_SETUP` (DECISIONI 2026-11-07 (33)). **Restano**, una per una, le carte che chiedono qualcosa e non scrivono ancora in
chat: il check-up del giorno da fare, «Come va?» dei dolori, il risultato di una gara da scrivere, la proposta di un test,
«Imposta il tuo piano», il benvenuto, il profilo da completare, gli obiettivi da scegliere, le gambe pesanti, il testo del
percorso del test cambiato. «Notifica» oggi è il pallino sul fumetto; quella del telefono è §75.

## 85. Togliere la colonna `users.notes_tidied_at` — *da fare nel rilascio dopo l'08/12*

**Perché**: il riordino di notte delle note (`NotesSaidTwice`) è tolto l'08/12 (DECISIONI 2026-12-08 (7)): per un atleta con
molte note non finiva mai, e riempiva ogni notte la corsia del servizio del giorno dopo - la chiusura delle 20 rifiutata il 07/12
e l'08/12. Il lavoro, le query, `markToTidy` e la corsia `TIDY` sono usciti con lui; resta la colonna (V219), che nessuno legge
più. **Da fare**: una migrazione che la toglie, nel rilascio dopo, così che un ritorno all'immagine di prima non trovi una
colonna mancante. Se non si fa: una colonna con un default che non serve a niente.

## 86. Niente più ricaricamenti — *in corso (08/11)*

**Chiesto** (Luca, 08/11): *«elimina tutti i ricaricamenti [...] deve essere tutto immediato e fluido senza scatto o schermate
nere»*. **Fatto l'08/11**: niente nero fra due pagine, con la transizione fra documenti (DECISIONI 2026-11-08 (4)). **Restano**, in
quest'ordine:
1. i moduli di Home, Calendario e Chat (26 fra `dashboard/index.html`, `training/planned.html`, `fragments/planned-actions.html`,
   `fragments/athlete-events.html` e gli altri frammenti delle tre pagine): partono in sottofondo e la pagina rimandata si
   scambia al suo posto, con la vista dov'era, come `data-stay`; un rimando verso un'altra pagina la carica, senza perdere il
   messaggio (il flash);
2. le altre pagine, una alla volta, nello scambio delle tre (`PAGINE` in `app.js`): ogni modulo di `app.js` che prepara una
   pagina va rifatto con `myonoPagina`, o dopo uno scambio non parte. Prima le più usate: le schede, la scheda in esecuzione,
   il peso, l'alimentazione, il profilo.
Se non si fa: la pagina non diventa nera, ma si ricarica, e la vista può tornare in cima.

## 87. Una regola fissa per una disciplina in un giorno, in «Organizza» — *mock prima (08/11)*

**Perché** (DECISIONI 2026-11-08 (2) e (5)): «domenica niente palestra» vale oggi per la settimana che si riorganizza, dalla
casella o dalla chat. Una regola per tutte le settimane («la domenica mai palestra») è un comando nuovo in «Organizza», accanto a
corsa e palestra in giorni diversi, e diventa un'abitudine del riorganizzatore (`WeekRearranger.Habits`) e un giorno da evitare
per un piano nuovo. **Da fare**: il mock, il via di Luca, poi il codice. Se non si fa: la regola si ridice ogni settimana.

## 88. La frase del mattino, nella notifica o sulla Home — *in lista (09/11)*

**Chiesto** (Luca, 09/11): *«ogni mattina possiamo inviare agli utenti una frase diversa nelle notifiche o mostrarla in home
vediamo poi per quello»*, e poi *«Mettile in da fare in modo che altri le vedano»*. **Il testo c'è**: le cinquanta frasi di
[`FRASI-DEL-MATTINO.md`](FRASI-DEL-MATTINO.md), ognuna con l'autore controllato e la fonte, e le frasi famose con l'autore
sbagliato messe fuori.

**Da decidere con Luca.**
- Dove: la notifica del mattino aspetta le notifiche del telefono (§75, un pezzo nativo); una riga sulla Home si fa già nella
  webapp.
- Come gira: una al giorno, la stessa per tutti o una per atleta, da capo dopo la cinquantesima; se l'atleta la può spegnere.
- L'inglese: l'app ha due lingue, e per le frasi nate in inglese la versione inglese è l'originale, nella tabella delle fonti.

**Prima di mandarle a tutti.** Le frasi segnate «estratto» si controllano una volta sulla pagina della fonte (dalla rete di
queste sessioni alcuni siti non si aprono); la 43, di Michael Pollan, è un consiglio di alimentazione, e la vede Davide.

**Se non si fa.** Le frasi restano un file.

## 89. Il bundle id da `app.‹nome-di-prima›.mobile` a Myono: un'app nuova, il profilo di firma e i segreti — *fatto il 23/11: l'app nuova su TestFlight e la pulizia del nome di prima; restano gli store*

**Chiesto** (Luca, 12/11): *«Ok quindi poi dovrò rifare i certificati, fare una nuova app su TestFlight e rinominare i
segreti»*, *«mettilo in da fare per Luca»*. Il 12/11 è cominciato il cambio dei nomi interni al nome nuovo (DECISIONI
2026-11-12 (1), stato nome per nome in [`REBRANDING.md`](REBRANDING.md) §3.2); l'unico nome lasciato apposta è il *bundle
id* dell'app, `app.‹nome-di-prima›.mobile`, e su Android l'`applicationId` uguale, perché cambiarlo non è una build nuova: è un'app
nuova.

**Cosa c'è da fare, quando Luca decide di cambiarlo.** Sono passi suoi, su account che ha solo lui:
- **Apple.** Un App ID nuovo su developer.apple.com con HealthKit, un **profilo** App Store nuovo fatto per lui, e un'app
  nuova su App Store Connect. Il **certificato** di distribuzione è della squadra, non dell'app: se quello di oggi non è
  scaduto (dura un anno) si riusa, e si rifà solo il profilo. I tester si invitano di nuovo, e il telefono chiede di nuovo
  i permessi di Salute, perché per iOS è un'altra app. I passi sono quelli di `docs/prodotto/APP-MOBILE.md`, «TestFlight».
- **Android.** Un'app nuova su Google Play con l'`applicationId` nuovo; la chiave di firma può restare la stessa.
- **I segreti su GitHub.** GitHub non rinomina un segreto e non ne mostra il valore: quelli con il nome `‹NOME_DI_PRIMA›_*`
  (`‹NOME_DI_PRIMA›_IOS_CERT_P12_BASE64`, `‹NOME_DI_PRIMA›_IOS_CERT_PASSWORD`, `‹NOME_DI_PRIMA›_IOS_PROFILE_BASE64`, `‹NOME_DI_PRIMA›_ASC_*`, `‹NOME_DI_PRIMA›_KEYSTORE_*`, e
  la variabile `‹NOME_DI_PRIMA›_IOS_TEAM_ID`) si ricreano con il nome nuovo incollando di nuovo i file. Quel giorno il profilo è
  comunque nuovo, quindi è il momento giusto per farlo una volta sola. Claude cambia i nomi nel workflow `mobile` nello
  stesso momento, e il valore di `‹NOME_DI_PRIMA›_APP_ID`.
- **Il server.** Riconosceva per un periodo tutte e due le app; dal 22/11, sul ramo `mobile-myono`, solo la nuova (Luca: *«sul
  branch mobile-myono non ci deve essere più [il nome di prima]»*, DECISIONI 2026-11-22 (14)). Chi ha la vecchia la disinstalla
  a mano, perché un bundle id nuovo non arriva come aggiornamento.
- **Quello che il server teneva per la build di prima: tolto il 22/11 sul ramo** (era *«lo toccheremo insieme quando faccio
  la build»*, 14/11). Erano le eccezioni della prova del nome, che ora non ne ha più per la build: il dominio di prima in `app.public-base-url` (`application-prod.properties`) e sul
  servizio di Railway; il marcatore dell'app di prima in `NativeAppAdvice.CONTAINER`; il plugin della salute di prima,
  cercato in `app.js`, `health-sync.js` e `run.js`; i due cookie di prima (`GracefulRememberMeServices.COOKIE_BEFORE`,
  `LookCookie.NAME_BEFORE`); il progetto `mobile/` e i workflow `ci.yml` e `mobile.yml`, con i nomi dei segreti.

**Il 22/11, la parte di Claude, sul ramo `mobile-myono`** (Luca: *«Crea un branch dove applichi tutta la modifica mobile di
capacitor per togliere tutti i vecchi riferimenti [...] Tienilo lì»*): l'identificativo `app.myono.mobile` (iPhone e Android),
il pacchetto Android `app.myono.mobile`, le variabili e i segreti dei workflow `MYONO_*`, e tolto dal plugin quello che portava
dentro i file del nome di prima (un'app nuova non li ha mai). `TheOldNameIsGoneTest` legge ora anche `mobile/` e i workflow.
Il ramo **resta lì** finché Luca non ha fatto i suoi passi su Apple e GitHub: unito prima, il workflow cercherebbe segreti
che non ci sono. I passi di Luca, dalla scheda nuova all'App Store e al Play Store, sono in `docs/prodotto/APP-MOBILE.md`,
«L'app nuova, dalla beta all'App Store e al Play Store». **Resta di Claude**, quando si arriva al Play Store: il lavoro del
workflow che costruisce e firma l'`.aab`, che il Play Store vuole al posto dell'`.apk` del pilota. E, quando la build 55 non
c'è più, la pulizia del server nell'elenco qui sopra.

**Il nome di prima non deve comparire più da nessuna parte** (Luca, 22/11: *«l'importante è che non compaia mai [il nome di
prima], quindi poi dobbiamo far sparire da tutte le parti [il nome di prima], anche variabili d'ambiente, segreti GitHub, su Apple»*; il certificato di distribuzione
si riusa, perché è intestato all'account e non all'app). In tre tempi:
1. **L'app nuova** (con Claude collegato a Claude desktop): la scheda vecchia su App Store Connect rinominata, l'App ID
   `app.myono.mobile`, il profilo «Myono App Store», la scheda nuova, una chiave di App Store Connect nuova chiamata «Myono»,
   la variabile e i segreti `MYONO_*` su GitHub; poi il ramo `mobile-myono` su `main` e la build su TestFlight; i tester
   installano l'app nuova e cancellano la vecchia (anche l'`.apk` di prova su Android, `app.‹nome-di-prima›.mobile`).
2. **La pulizia**: sul server è fatta il 22/11 sul ramo `mobile-myono` (il dominio in `app.public-base-url`, il marcatore, il
   plugin, i due cookie, i testi dell'accordo dei tester e i documenti: DECISIONI 2026-11-22 (14)), e arriva con l'unione;
   la build 55 si ferma lì (unito il 23/11, PR #189: la build nuova è su TestFlight e l'APK nella release «android-pilot»).
   **Fatto anche il resto, 22–23/11**: su GitHub i segreti `‹NOME_DI_PRIMA›_*` e la variabile `‹NOME_DI_PRIMA›_IOS_TEAM_ID`
   cancellati (Luca: *«cancella tutto»*), e il repository rinominato `Myono`; su Railway il dominio `www.‹nome-di-prima›.it`
   tolto dal servizio, e nessun nome di variabile con il nome di prima (i valori Claude non li legge; il nome del database dentro
   Postgres resta, come deciso il 12/11: `REBRANDING.md`); su Cloudflare il dominio di prima tolto dal widget Turnstile «Myono
   prod», che ha solo `myono.it`; su Aruba tolti i due record verso Railway (il CNAME `www` e la verifica), con i record di
   default di Aruba lasciati (il dominio non ha caselle e scade il 28/08/2027, se Luca lo lascia scadere); su Apple la chiave
   «GitHub» revocata, il profilo vecchio tolto e la scheda vecchia rimossa da App Store Connect. **L'App ID
   `app.‹nome-di-prima›.mobile` non si cancella**: Apple risponde *«appears to be in use by the App Store, so it can not be
   removed»*, perché un identificativo usato da una scheda resta legato a lei anche dopo la rimozione. Ha la descrizione «Vecchia
   app». **Via la variabile `APP_ORIGIN_AUTH_REQUIRED`, come in Fedelix: fatto il 23/11** (DECISIONI 2026-11-23 (5)), rilasciato
   dopo che Luca ha tolto il dominio di prima da Railway (23/11: su Railway resta solo `www.myono.it`), che avrebbe preso 403 (Luca, 22/11: *«su Fedelix non c'è quindi non ci deve essere nemmeno qui»*): il controllo si accende **con il profilo
   `prod`**, quello con cui l'app parte su Railway: lì il segreto è obbligatorio (senza `APP_ORIGIN_AUTH_SECRET` l'app non parte)
   e chi non lo porta prende sempre 403, tranne le pagine di salute. Senza il profilo, sul computer di sviluppo, è spento; le prove
   lo costruiscono acceso (in Fedelix `WebConfig.edgeSettings`, con i profili `test` e `production`, decisione del 7/11). Niente
   interruttore: il giorno che Cloudflare avesse un guasto, si rimedia con un rilascio.
3. **Gli store**: la beta esterna, la revisione dell'App Store, il Play Store (`APP-MOBILE.md`).

**Se non si fa.** Niente che un atleta veda: il bundle id si legge solo su App Store Connect e nelle impostazioni di firma.
Resta l'ultimo posto dove c'è scritto il nome di prima.

## 92. La password salvata nell'app nativa: il collegamento fra l'app e il sito — *iPhone fatto sul ramo `mobile-myono` (22/11); Android aspetta il §64*

**Chiesto** (Luca, 13/11): *«Sarebbe mettere ricordami e la memorizzazione della password anche per l'app nativa»*. Il
«ricordami» è fatto: nell'app «Mantieni l'accesso» parte spuntato (DECISIONI 2026-11-13 (7)). La password non dipende
dalla pagina: il campo è già `autocomplete="current-password"`. iOS propone di salvare e di riempire una password dentro
un'app solo se l'app e il sito si dichiarano a vicenda; Android lo stesso, per usare quella già salvata in Chrome.

**Fatto il 22/11 (DECISIONI 2026-11-22 (13)).** L'App ID nuovo `app.myono.mobile` è nato con HealthKit **e** Associated
Domains (*«Sì, insieme»*), e il profilo «Myono App Store» li ha tutti e due. Sul ramo `mobile-myono`: l'entitlement
`webcredentials:www.myono.it` nella build e nella firma di TestFlight, e il server che pubblica
`/.well-known/apple-app-site-association` con `X83GFRVSRX.app.myono.mobile`. Si vede funzionare con la prima build
dell'app nuova su TestFlight, dopo l'unione a `main` e il deploy.

**Cosa resta.**
- **Android, con il §64.** `/.well-known/assetlinks.json` con l'impronta SHA-256 della chiave di firma, che arriva con le
  chiavi Android.
- **La prova sul telefono**, con la build nuova: uscire, rientrare, e vedere l'iPhone proporre la password di www.myono.it.

**Se non si fa.** Nell'app si scrive la password a mano ogni volta che si esce; con «Mantieni l'accesso» spuntato succede di
rado (cambio password, un altro telefono, trenta giorni senza aprire l'app).

## 91. La CI come in Fedelix, il resto: SpotBugs a zero, la protezione di `main`, il ramo `develop` — *in lista (12/11); i controlli fatti il 13/11*

**Cos'è.** Il 12/11 la CI di Myono ha preso da Fedelix la logica: parte solo sulle pull request verso `main`, e su `main`
si arriva solo da lì, con la CI verde, la revisione e l'ok di Luca (DECISIONI 2026-11-12 (6)). Tre pezzi di Fedelix non
sono ancora qui. Luca: *«noi per ora abbiamo solo main, poi faremo anche develop in futuro»*.

**Fatto il 13/11** (Luca: *«Copia il file anche nel nostro repo»*; DECISIONI 2026-11-13 (3)): il `docker build` nella
CI, Trivy sull'immagine, Dependency-Check, Gitleaks su tutta la storia, SpotBugs con Find Security Bugs e CycloneDX nel
pom.

**Cosa resta.**
- **SpotBugs a zero e bloccante, fatto il 13/11** (Luca, 13/11: *«Prima solo rapporto, poi obbligatorio [...] Ok poi in modo
  ricorsivo correggi tutto»*): 1.067 segnalazioni sul codice di prima, **607 dopo l'eccezione per i 460 falsi allarmi
  dell'iniezione di Spring** (Luca, 13/11: *«Sì, solo per quei 460»*). A lotti, ogni lotto una pull request, nell'ordine
  di Luca (*«Prima la sicurezza»*): le query JDBC segnalate come SQL injection (31), i redirect, i cookie, le
  espressioni regolari lente, i log, le due mappature senza metodo (`SPRING_CSRF_UNRESTRICTED_REQUEST_MAPPING`) e il
  `Random` prevedibile; poi i 390 record che tengono una lista di altri (la copia nel costruttore), i 44 possibili
  `null`, le 10 entità e i 4 record con un nostro oggetto, l'`MS_EXPOSE_REP`; le 82 di stile, cattive pratiche e
  prestazioni (22 `VA_FORMAT_STRING_USES_NEWLINE`, 18 `DLS_DEAD_LOCAL_STORE`, 7 `OBL`, 6 `CT_CONSTRUCTOR_THROW` e le
  altre); da proporre come eccezioni a Luca i 17 moduli che Spring riempie, le 6 foto e file in `byte[]` e i 2
  embedding in `float[]`. A zero, via `failOnError` dal pom.
- **Le 31 query segnalate come SQL injection: 22 fatte il 13/11** (DECISIONI 2026-11-13 (4)): il testo è una
  costante e le liste di id un array. Le 9 che restano hanno un'eccezione ciascuna, approvata da Luca a una
  condizione (*«solo se usiamo dei segnaposto»*): verificata, scritta con la firma intera del metodo, e provata sul
  comportamento da `TheExceptedQueriesGlueNoTextTest`.
- **Il resto della sicurezza, fatto il 13/11** (DECISIONI 2026-11-13 (9)): sei corrette e un rimando rinforzato,
  diciotto segnalazioni false lasciate com'erano, senza eccezioni (Luca: *«Correggi tutte quelle che vale la pena correggere che sono errori»*). Il rapporto è
  a 561.
- **I record condivisi, fatti il 13/11** (DECISIONI 2026-11-13 (10)): 20 campi in 12 record, quelli in sessione e in
  cache, copiati (Luca: *«fai solo quelli condivisi»*); gli altri restano com'erano. Il rapporto è a 522.
- **I null, fatti il 13/11** (DECISIONI 2026-11-13 (12)): i 44 possibili null e i due NullPointerException presi;
  nove della stessa famiglia lasciati com'erano. Il rapporto è a 461.
- **Le entità, fatte il 13/11** (DECISIONI 2026-11-13 (13)): le 8 liste figlie delle entità si leggono da fuori ma
  non si cambiano; 7 segnalazioni false lasciate com'erano. Il rapporto è a 453.
- **I moduli, le foto e gli embedding, analizzati il 13/11** (DECISIONI 2026-11-13 (14)): 26 segnalazioni, nessuna
  da correggere (i moduli li riempie Spring dal getter, le foto copiate raddoppierebbero la memoria); lasciate senza
  eccezioni. Il rapporto resta a 453.
- **Lo stile, fatto il 13/11** (DECISIONI 2026-11-13 (15)): 25 corrette, fra cui un NullPointerException negli
  obiettivi dell'alimentazione; 25 lasciate con il perché. Il rapporto è a 428.
- **Verso lo zero, approvato da Luca il 13/11** (*«fallo»*, *«sistema»*): un lotto alla volta.
  - le ultime 13 da correggere, fatte (DECISIONI 2026-11-13 (16)): il rapporto è a 415;
  - i record, fatti (DECISIONI 2026-11-13 (17)): tutti e 134 copiano le loro collezioni, e il rapporto è a 63;
  - la sicurezza, gli a capo, la sessione e il `Boolean` a tre stati, fatti (DECISIONI 2026-11-13 (18)), tranne le tre dei
    log, che passano al lotto dopo;
  - i moduli, le foto, gli embedding e le entità: le 12 correggibili fatte (DECISIONI 2026-11-13 (19)), il rapporto è a 23;
  - le 22 che restano, un'eccezione ciascuna con il perché, approvate da Luca (DECISIONI 2026-11-13 (20));
  - a zero, `failOnError`: fatto, SpotBugs blocca.
- **SpotBugs è bloccante, fatto il 13/11** (DECISIONI 2026-11-13 (20)): Luca ha scelto le eccezioni, una per ciascuna
  delle 22 rimaste (*«Sì, tutte e bloccante»*), e non un tetto al numero.
- **I lotti li univa Claude, deroga scaduta con l'ultimo lotto** (Luca, 13/11, alla domanda «finché il conto di GitHub non è sistemato la CI non parte:
  per i prossimi lotti di SpotBugs posso unire ogni PR da solo dopo la revisione indipendente e la suite verde in locale?»:
  *«Unisci da solo i lotti»*); solo i lotti di SpotBugs, per il resto vale la regola del 12/11.
- **La protezione di `main` su GitHub** (per Luca): chiede GitHub Pro. I tre interruttori sono in `OPERAZIONI.md` §6.4b.
- **Il ramo `develop` con un ambiente di test su Railway**: le PR di lavoro verso `develop`, e una versione provata in
  produzione con una PR da `develop` a `main`. Ha un costo su Railway, e chiede di decidere quali dati usa il test.

**Se non si fa.** SpotBugs resta un rapporto che nessuno legge, e il codice nuovo aggiunge segnalazioni senza che
niente diventi rosso; un merge rosso lo ferma solo la regola, non GitHub.

**Da Luca, perché la CI giri** (13/11): il conto di GitHub (le corse dicono *«recent account payments have failed or
your spending limit needs to be increased»*). Fatti il 13/11: il segreto `NVD_API_KEY` fra quelli di Actions e di
Dependabot (Luca: *«chiavi aggiunte»*), le tre righe di `.gitleaksignore` (*«Sì, aggiungile»*) e le PR di Dependabot raggruppate (*«Sì, raggruppale»*).
**Il giro notturno e la guida, fatti il 13/11** (DECISIONI 2026-11-13 (21)). Lasciato la mattina (*«No, per ora no»*),
il lavoro su `main` che tiene la copia del database NVD l'ha chiesto Luca la sera, con la CI di Fedelix in allegato:
*«copia la logica ci di fedelix [...] ovviamente per il momento vale solo per main»*. Ora c'è `vulnerabilities.yml`, e
Dependency-Check nelle PR parte solo se cambia il pom; la guida è `docs/ci.md` (il promemoria di rileggere quella di
Fedelix è chiuso: è stata copiata).

## 95. Cloudflare davanti e l'app nuova: un passaggio unico — *deciso (14/11); dal 21/11 la zona è pronta e la porta è su main, spenta*

**Chiesto** (Luca, 14/11): *«mi devo mettere con calma e fare Cloudflare e build nativa iOS e Android, quindi poi nuova app su
TestFlight [...] eliminando la vecchia app, cambiando il bundle ID [...] facciamo tutto su un branch apposito, quando poi anch'io
ho tutto fatto su Cloudflare, avviso che ci sarà questo downtime e switchiamo»*. Viene dall'analisi del 14/11 sulle reti di
sicurezza (DECISIONI 2026-11-14 (10)): la parte che solo Cloudflare chiude, e la build 55 che tiene in vita i nomi di prima (§89).

**Prima, con calma, Luca (niente si rompe):**
1. `myono.it` su Cloudflare (Free, l'account di Fedelix). Posta (MX, TXT) a nuvola grigia, su Aruba; `www` a nuvola arancione
   verso Railway. Su Aruba i nameserver di Cloudflare (fino a 72 ore). SSL/TLS «Full», non «Full (strict)» (documenti di Railway).
2. Una Transform Rule che aggiunge `X-Origin-Auth` con un segreto lungo; un widget Turnstile per `myono.it`; la regola di limite
   del piano Free su `/login` e `/register` (20 richieste in 10 s per IP, come Fedelix); Bot Fight Mode **spento** (bloccherebbe
   l'app nativa).
3. L'app nuova: App ID con HealthKit, profilo, app su App Store Connect e Google Play con il bundle id nuovo; i segreti GitHub
   `MYONO_*` (§89). Il server riconosce la build nuova (`MyonoApp/1`, `MyonoHealth`); dal 22/11, sul ramo, solo quella: la
   build 55 si ferma all'unione.

**Il ramo, Claude (spento finché non serve):**
- il lotto A, copiato da Fedelix: `EdgeFilter` (403 senza `X-Origin-Auth`, tranne le pagine di salute di Railway),
  `ClientIpResolver` che legge `CF-Connecting-IP` solo con il segreto giusto e mai `X-Forwarded-For`, Turnstile sulla
  registrazione (Managed, `siteverify`, niente lasciapassare se Cloudflare non risponde) e sul login oltre i limiti;
- la pulizia della build 55 (§89), **fatta il 22/11 sul ramo `mobile-myono`**: via il dominio di prima, il marcatore, il plugin e i due cookie di prima; in `mobile/` il
  bundle id `app.myono.mobile` e il namespace nuovo; nei workflow i segreti `MYONO_*`; `TheOldNameIsGoneTest` senza
  `KEPT_FOR_THE_BUILD`.

**Il giorno del passaggio (mezz'ora):** copia del database; avviso ai tester; i segreti su Railway (`X-Origin-Auth`, Turnstile) e
su GitHub; unione del ramo e deploy `SUCCESS`; via da Railway `www.‹nome-di-prima›.it` e il dominio `*.up.railway.app`; prova dell'app nuova
e del sito da Cloudflare, con i log aperti. Chi aveva «Mantieni l'accesso» con il cookie di prima rifà l'accesso una volta.

**Se non si fa.** L'IP del client resta forse falsificabile, i file statici costano senza tetto, Cloudflare si aggira dall'indirizzo
di Railway, e il nome di prima resta in vita per la build 55.

**Il 21/11** (Luca: *«Iniziamo a sistemare cloudflare, come fatto per fedelix»*, e *«devi farlo tu»*): i passi 1 e 2 fatti
dall'API, con un token di Luca, tranne i nameserver su Aruba; e la porta del lotto A (`OriginGate`: il segreto e
`CF-Connecting-IP`) su `main`, **spenta finché su Railway non c'è `APP_ORIGIN_AUTH_SECRET`**, non in un ramo (Luca: *«Su main,
spento»*). Il passaggio si fa in tre passi di configurazione, in quest'ordine: il segreto su Railway, i nameserver su Aruba,
dopo 72 ore l'obbligo (dal 23/11 non è più una variabile: lo accende il profilo `prod`, DECISIONI 2026-11-23 (5)); dettagli in
`OPERAZIONI.md` §10ter e in DECISIONI 2026-11-21 (2).
**Restano:** le chiamate lunghe al modello contro il tetto di 100-125 secondi di Cloudflare; il DNSSEC
di Aruba da controllare prima e quello di Cloudflare dopo (fedelix.it fatto il 21/11; myono.it attivo il 22/11, con il DS su Aruba); ~~il controllo da fuori, da Claude desktop~~ **fatto il 22/11 dal telefono di Luca**: DNSViz vede `myono.it` delegato ai
nameserver di Cloudflare con tutti i record firmati, e `myono.it/cdn-cgi/trace` risponde da Cloudflare (`h=www.myono.it`, cioè
passato dal reindirizzamento, `colo=MXP`, `visit_scheme=https`, HTTP/3); con nessun `Origin secret did not match` nei registri,
il segreto combacia; l'obbligo (dal 23/11 il profilo `prod`, DECISIONI 2026-11-23 (5)) va in produzione solo con
`www.‹nome-di-prima›.it` tolto da Railway o dietro Cloudflare, perché da lì prende 403; la pulizia della build 55 e l'app nuova. Il piano intero, rivisto da tre revisioni il 21/11, è in `OPERAZIONI.md`
§10ter. L'informativa che nomina Cloudflare (la 1.34) è scritta e va in produzione con la PR #150, prima dei nameserver.

## 96. Il resto del lotto B: il tetto di richieste per atleta, e i rifiuti che si vedono — *fatto: il 15/11 il disco sulle foto, il conto in misura e i rifiuti che si vedono; il 22/11 il rifiuto acceso*

**Cos'è.** Il lotto B (DECISIONI 2026-11-14 (10)) ha chiuso quello che fa cadere il server o riempie il disco. Restano due cose
che il team di revisione (architetto, analista di sicurezza, sviluppatore senior) ha chiesto di fare in due passi, perché
toccano l'uso vero e l'interfaccia:
- **`AthleteRequestBudget`**, un filtro solo dopo la sicurezza: richieste in volo per atleta (12, con le pagine preparate in
  sottofondo rifiutate già da 6), ritmo (240 al minuto e 60 ogni 10 s), scritture (900 all'ora, 3.000 al giorno). La Home ne
  fa 9-10 insieme e il tracker 150-300 a seduta: **prima in modalità misura** (scrive nel registro e non rifiuta), poi si
  scelgono i numeri dai registri e si accende. Con una prova di replay che fa passare l'uso misurato e chiede zero rifiuti.
- **I rifiuti che si vedono**: oggi un 429 o un 503 a una richiesta htmx non si vede (htmx non scambia su un errore, e
  `app.js` guarda solo il 422): un salvataggio del tracker rifiutato si perderebbe in silenzio, e un riquadro del coach
  resterebbe in attesa per sempre. Un gestore unico in `app.js` per 429 e 503 («non salvato», il valore resta, riprova dopo
  `Retry-After`), `restaQui` che su un rifiuto tiene il modulo, la raccolta di foto che non riprova subito, la frase della
  corsa dal vivo per il tetto del giorno. **È interfaccia nuova: prima il mock a Luca.**
- ~~**Il tetto del disco** anche sulle foto del pasto, della scheda fotografata e delle analisi~~ — *fatto il 15/11*, in
  `PhotoIntake` (DECISIONI 2026-11-15 (1)), e **tolto lo stesso giorno con tutto il blocco del disco** (Luca: *«Toglilo»*,
  DECISIONI 2026-11-15 (9)).

**Il 15/11** il conto è acceso in misura (DECISIONI 2026-11-15 (1)), e i rifiuti si vedono nel tracker, nei riquadri del
coach e nei moduli (DECISIONI 2026-11-15 (2), dal mock approvato). Resta, **dal 22/11**: leggere una settimana di registri - la
riga di ogni ora, `Request budget (measuring), last hour` - proporre i numeri a Luca e, con il suo ok, accendere il rifiuto
(Luca, 15/11: *«Dopo una settimana»*). Cloudflare non lo sostituisce: vede gli indirizzi, non gli atleti.

**Il 22/11, fatto** (dal 25/12 il tetto in volo è 9, sotto le dieci connessioni al database). Una settimana di registri (148 riepiloghi orari dal 15/11): il più attivo ha avuto al più 8 richieste in volo
(4 in sottofondo), 22 in dieci secondi, 47 al minuto, 107 scritture in un'ora e 181 in un giorno, e nessuna richiesta sarebbe
stata rifiutata. Proposti i tetti di prima, senza cambiarli; Luca: *«Ok metti quelli»*. Il rifiuto è acceso, con l'interruttore
`APP_REQUEST_BUDGET_REFUSE` per tornare alla sola misura (DECISIONI 2026-11-22 (4)).

**Se non si fa.** Un account solo può ancora tenere le 10 connessioni del database con molte richieste insieme, e un rifiuto
dei limiti di oggi, raro, non si vede sulla pagina.

## 97. I piani nell'app: Gratuito, Pro e Premium con le loro regole — *deciso (21/11), lotti 2-7 fatti (22/11); restano i pagamenti e la fine della prova*

> **25/12, i pagamenti veri dopo la beta** (Davide, sullo studio dei concorrenti: *«pagamenti dopo la beta solo se metriche sono
> positive»*): non si fanno durante la beta, e dopo solo se i numeri della beta vanno bene. Quando si faranno, lo studio
> (`STUDIO-CONCORRENTI.md`, lamentela 1) dice cosa promettere: prezzo chiaro, disdetta in un tocco, promemoria prima del rinnovo,
> niente tolto al Gratuito dopo.

Luca, 21/11: i piani del business plan (`docs/DECISIONI.md`, 2026-11-07 (27) e 2026-11-21 (6) «I piani»). Fino al 22/11 tutti avevano tutto:
dal 22/11 `AthletePlan` ha `FREE`, `PRO` e `PREMIUM` (scritti a mano), c'è la prova di 14 giorni (lotto 3, sotto) e
ogni piano ha i suoi tetti, con il tetto di spesa al mese (lotto 4, sotto); dal 22/11 sera l'atleta vede il limite (lotto
5, sotto).

**Cosa serve.**
- ~~**Il Premium nel codice**, accanto a `FREE` e `PAID` (che diventa Pro), con la sua riga nel `CHECK` di `users.plan`.~~
  **Fatto il 22/11 (lotto 3, V245)**: `FREE`, `PRO`, `PREMIUM`, con `plan_since`, `trial_ends_at`, `trial_owed` e
  `admin_lives_plan`; il piano in vigore (`PlanInForce`: anche la prova e «Senza limiti») lo calcola `AthletePlans`, e lo
  leggono `AiBudgetGuard` e «I tuoi consensi».
- ~~**I tetti per piano** in `AiBudgetGuard` (la tabella di 2026-11-21 (8)): Pro 15 domande e 3 foto al giorno, Premium
  50 e 15, 16 commenti della Home per tutti e due; il Gratuito **5 domande a settimana**, **3 foto al mese** e nessun
  commento automatico.~~ **Fatto il 22/11 (lotto 4)**: `PlanCaps` con i gruppi `free`, `pro`, `premium` (la prova come
  il Premium), i secchi sul numero del piano, il Gratuito contato sulla settimana e sul mese del suo piano
  (`MonthlySpend`). I commenti della Home del Gratuito restano sedici: il testo del codice al loro posto è il punto sotto.
  Le 5 domande della settimana del Gratuito sono **solo i messaggi in chat** (Luca, 22/11; DECISIONI 2026-11-22 (10),
  l'ultima nota): le altre funzioni si fermano al tetto in euro.
- ~~**Il Gratuito senza AI automatica**: i commenti della Home, l'apertura e la chiusura della giornata li scrive il codice
  (`CoachNudges`, frasi `messages*.properties`), non il modello. È due terzi della spesa misurata il 21/11
  (`OPERAZIONI.md`, «Il costo misurato per utente»).~~ **Fatto il 22/11 (lotto 6)**: `PlanFeatures`; la carta «Oggi» con
  la nota di Java, nessuna chiamata dai riquadri, niente `DayBookends` (al mattino i messaggi di Java).
- **La prova di 14 giorni di Premium** per ogni iscritto nuovo, e cosa vede quando finisce. **Fatto il 22/11 (lotto 3)
  l'avvio**: all'attivazione, una volta, solo per chi si iscrive dopo la V245 (`AthletePlans`); «I tuoi consensi» dice
  «Prova Premium fino al …». Resta cosa vede quando finisce (oggi niente: torna al piano salvato); i suoi 1,50 € ci sono
  dal lotto 4.
- ~~**Le funzioni per piano**: la giornata che si adatta e Salute nel Pro, i piani gara nel Premium; analisi, referti e
  integrazione a tutti.~~ ~~**La riorganizzazione per piano** (2026-11-21 (7)): «Riorganizza la settimana» a mano per tutti;
  la carta del mattino che si riadatta da sola, i dolori e le sedute saltate dal Pro; la gara nel Premium.~~ **Fatto il
  22/11 (lotto 6)**, nel server (`PlanFeatures`; DECISIONI 2026-11-22 (10), l'ultima nota): da Pro la carta del mattino, le
  proposte per i dolori e i DOMS, le corse saltate riprese, la riorganizzazione in chat e il piano alimentare caricato; solo
  Premium un piano nuovo verso una gara. Salute si legge per tutti (nel piano entra dalla carta del mattino). Ogni funzione
  chiusa dice il piano che serve, con il collegamento a `/abbonamento` (`PlanFeatures.PLANS_PAGE`), la pagina «I piani» del
  lotto 5, che dall'unione dei due lotti risponde alla stessa costante. Restano: le «spiegazioni più approfondite» del Premium (da decidere come), e cosa vede chi
  finisce la prova.
- ~~**Il tetto di spesa al mese per atleta** (2026-11-21 (7) e (8)): 3 € Premium, **1 € Pro**, 0,20 € Gratuito, 1,50 €
  nella prova; contato in euro dai token, sul mese del rinnovo; il 25% per settimana e un settimo della settimana per
  giorno.~~ **Fatto il 22/11 (lotto 4)**, nel server: `MonthlySpend` e `RenewalMonth` (il mese dal giorno di partenza come
  Stripe, quattro settimane, il riporto dei giorni nella settimana), in `AiBudgetGuard` prima del tetto in token; i token al
  giorno per piano a tre settimi della settimana (200.000, 1.000.000, 3.000.000; 2026-11-22 (10), punto 2); al limite una
  frase che dice quando torna (`ai.plan.*`). L'avviso all'80% e la frase definitiva con il bottone: **fatti il 22/11 sera
  (lotto 5)**, sotto.
- ~~**Oltre un limite si ferma l'AI, e si vede** (2026-11-21 (8), regola 8): in chat la frase con quando torna e il
  bottone per il piano sopra; il bottone delle foto spento; i commenti della Home come testo di base, senza «Myono
  dice»; tutto quello che non chiama il modello continua. È un'interfaccia nuova: catture prima, nei due stili.~~
  **Fatto il 22/11 sera (lotto 5)**, come le catture approvate: in chat il fumetto di Myono con che cosa si è fermato, il
  giorno vero e «Vedi i piani» (non al Premium); il bottone delle foto spento sulle nove superfici che mandano una foto al
  modello, con la frase sotto; la Home al tetto dice in grigio quando il coach torna, senza «Riprova»;
  l'avviso all'80% della settimana nella casella della chat; la pagina «I piani» (`/abbonamento`, dalla chat e da «I tuoi
  consensi»), senza prezzi; «Uso adesso» nel menu solo agli admin. Scostamenti e cosa resta: `docs/DECISIONI.md`
  2026-11-22 (10), le ultime note. All'unione con il lotto 6 (22/11) la Home al limite è il testo di base del Gratuito, senza
  il consiglio di prima firmato «Myono dice», con «Il coach torna …».
- **Il fusibile di tutta l'applicazione** rialzato sul numero dei paganti, prima di aprire gli abbonamenti.
- **I tester hanno il Premium** (2026-11-21 (8)); gli account senza limiti sono gli admin (sotto).
- ~~**La pagina «Utenti» per gli admin**~~ (2026-11-21 (8), regola 9). **Fatta il 22/11 (lotto 2, V246)**, come le catture
  approvate: `/admin/utenti`, l'attivazione, il piano (e «Senza limiti» per sé), l'altro admin in sola lettura anche nel
  server, il registro `account_changes`, le aperture in `app_opens` (90 giorni), l'informativa 1.37. Dall'unione con il
  lotto 4 (22/11) la spesa e le aperture sono del mese del rinnovo di ogni atleta, sui tetti di `PlanCaps`.
- ~~**La pagina «App» per gli admin**~~ (2026-11-21 (8), regola 10). **Fatta il 22/11 (lotto 7, V246)**: `/admin/app`, le
  funzioni dalle tabelle dell'atleta, «Riorganizza», le letture riuscite delle schede, i piani aperti, il dispositivo e i
  limiti toccati da `feature_uses` (senza chi, 90 giorni), chi torna, temi e palette. È anche la S7. Dall'unione con il
  lotto 4 (22/11) i limiti toccati contano anche il mese del piano: la settimana e le foto del Gratuito, la spesa in euro.
- **Le scelte aperte, decise il 22/11** (2026-11-22 (10)): il mese dal giorno del rinnovo sui giorni del calendario, l'avanzo
  dei giorni prima che si usa, la prova dall'attivazione e solo per i nuovi, il mese di Pro e Premium dal giorno
  dell'assegnazione, la pagina «I piani» con «presto», «Rimasti oggi» solo agli admin, un admin non tocca l'altro, le
  persone della pagina «App» dalle tabelle che ci sono; il fusibile in token, PAID che diventa PRO.
- **Il ruolo admin** (2026-11-21 (8), regola 9): **fatto il 22/11 senza interfaccia** - `ADMIN_ACCOUNTS` (`AdminAccounts`)
  al posto di `AI_UNLIMITED_ACCOUNTS` e `AI_CONTEXT_ACCOUNTS`, senza ripiego: senza tetti, il menu «Uso di oggi» e il
  contesto della chat. Le due variabili vecchie le ha tolte Luca da Railway il 22/11; la pagina «Utenti» e il piano che
  un admin si dà per provarlo sono fatti il 22/11 (lotto 2).
  *Se non si fa:* ogni tester va messo nel suo piano a mano, sul database di produzione.

**Si sblocca** con i pagamenti veri (§41 dipende dalla stessa cosa). *Se non si fa:* il business plan descrive dei piani
che l'app non ha, e il costo dell'AI del Gratuito resta quello di oggi.

## 98. Gli avvisi come in Fedelix: Sentry, Healthchecks.io e UptimeRobot — *in lista (22/11)*

**Chiesto** (Luca, 22/11): *«Su Fedelix, se non sbaglio, ci sono anche delle observability, giusto? Cosa usiamo? Probabilmente
lo vorrò mettere anche su Myono. Metterlo in da fare.»*

**Cosa c'è in Fedelix** (la sua specifica, «Operatività»), tutto su piani gratuiti:
- **Sentry** (Developer, dati in Germania, `de.sentry.io`): le eccezioni del server, senza dati degli utenti, con un avviso
  per ogni errore nuovo. Gli errori del browser sono rimandati.
- **Healthchecks.io** (Hobbyist): un lavoro dell'applicazione ogni minuto manda un segnale per categoria - che il server è
  vivo, e una per ogni cosa che può fermarsi senza che nessuno se ne accorga -; se un segnale manca o dice «fail», arriva
  un'email. Un controllo per categoria, perché uno solo, rimasto giù per una cosa, nasconderebbe tutte le altre.
- **UptimeRobot** (Free, ogni 5 minuti): il sito visto da fuori - la pagina di salute e una pagina pubblica -, avviso dopo
  due errori di fila.
- **Railway**: email per un deploy fallito o un crash, e i monitor di CPU, memoria e disco.

**Cosa ha Myono oggi**: i registri su Railway, letti a mano; il monitor del disco del database (S-008); i riepiloghi nel
registro (il conto delle richieste, i costi del modello). **Nessun avviso automatico**: un errore in produzione lo vede chi
legge i registri o l'atleta che lo segnala, un lavoro notturno fermo (i consigli delle 3, la finestra dei piani delle 3:10,
le pulizie) passa inosservato, e un sito giù lo scopre un atleta. Le metriche di Actuator sono state tolte il 12/11 perché
nessuno le leggeva (DECISIONI 2026-11-12 (3)).

**Come sarebbe su Myono:**
- **Sentry** solo per le eccezioni del server, in UE, **senza niente di personale**: qui passano dati di salute, quindi
  niente utente, niente corpo delle richieste, niente parametri, e un filtro prima dell'invio (`beforeSend`) che lo
  garantisce, con la sua prova. È un fornitore nuovo che vede gli errori: un'informativa nuova, che lo nomina.
- **Healthchecks.io**, le categorie di Myono: il server vivo; gli import `.FIT` fermi; i lavori della notte; il credito e
  il tetto del modello; i riepiloghi del conto delle richieste con rifiuti.
- **UptimeRobot**: `/actuator/health/readiness`, la vetrina e `/login`, da fuori e quindi da Cloudflare. Le pagine di
  salute passano anche con l'obbligo del segreto acceso.
- **Railway**: le notifiche dei deploy e dei crash, se non sono già accese.

**Cosa serve da Luca**: gli account (quelli di Fedelix vanno bene, con un progetto nuovo ciascuno); su Railway la chiave
di Sentry (`SENTRY_DSN`) e la ping key di Healthchecks; l'ok all'informativa con Sentry.

**Se non si fa.** Si continua a sapere dei guasti dagli atleti o leggendo i registri, e un lavoro della notte che si ferma
si vede solo quando manca quello che produce.

## 99. I grafici: periodi, medie, fasce e il dito, su tutti — *fatto il 22/11: lotto 1 (il dito, il peso, il check-up con il sonno rilevato) e lotto 2 (il dito su tutti gli altri)*

Davide, 22/11, con il grafico del peso a punte: *«bisogna fare una media, perché [con] il totale ci sono troppe rilevazioni [...] e
la stessa identica cosa va fatta anche nel riepilogo delle voci del checkup [...] non deve essere tutto punte»*; poi, visti i mock:
la proposta B con le fasce e i punti delle rilevazioni nei periodi corti, il valore sopra al punto toccato che segue il dito, *«per
qualsiasi grafico in app (anche quelli creati da screen o importati)»*. La regola è in `src/main/resources/CLAUDE.md` («Ogni grafico
ha i suoi periodi, le medie, la fascia e il dito»); il mock in DECISIONI 2026-11-22 (7), il lotto 1 in 2026-11-22 (8).

**Fatto, lotto 1 (22/11).** Il modulo del dito (`app.js`, «Il dito sui grafici»); il peso con 30 G · 90 G · 180 G · Tutto, le
medie, la fascia e le pesate come puntini a 30 giorni (`WeightChart`); il check-up con 7 · 30 · 90 come prima, le medie, la fascia,
i puntini a 7 e 30, e la qualità del sonno con le ore rilevate (`DailyCheckInTrendView`, `HealthSleepRepository.nightsBetween`).

**Fatto, lotto 2 (22/11).** Il dito su Salute (calorie, passi, sonno), lo storico dell'alimentazione, gli esami, i carichi degli
esercizi e le schede a blocchi, con il fumetto comune (`fragments/chart-touch`); le sedute dei carichi e dei blocchi al loro giorno; i
grafici dell'allenamento (Chart.js) con il dito di lato e il valore sopra al punto (DECISIONI 2026-11-22 (9)). Resta da provare col
dito vero di un telefono, dopo il deploy.

*Chiusa*: la regola vale per i grafici nuovi.

## 100. Le app sugli store: il Play Store e la spedizione — *in lista (22/11)*

**Cos'è.** Luca, 22/11: *«più in là capiremo come gestire il flusso di deploy sui store»* (DECISIONI 2026-11-22 (11)). Oggi
«Run workflow» da `main` pubblica l'APK del pilota su GitHub (spunta **android**) e carica la build iOS su TestFlight
(spunta **testflight**). Per gli store mancano: **Android**, un AAB caricato nella traccia di test interno della Play Console
con una chiave di servizio di Google, al posto o accanto all'APK; **la spedizione**, che resta a mano (App Store Connect →
revisione di Apple; Play Console → promozione in produzione); e **la regola delle app vecchie** messa alla prova: il sito che
usa un plugin nuovo controlla che l'app lo abbia.
**Si sblocca** con l'account della Play Console. *Se non si fa:* le app restano per i tester (APK e TestFlight), fuori dagli
store.

## 101. Le notifiche push su iPhone e Android — *in lista (23/11); era il §75, deciso il 05/11*

**Cos'è.** Davide, 23/11: *«dimmi se sarebbe possibile iniziare a mandare notifiche push sulle build mobile iOS e android»*.
Prima Luca, 05/11, sulla carta «Myono propone» che consigliava di alleggerire per un dolore: *«può essere una buona occasione per
far mandare una notifica push e un messaggio in chat [...] Per le notifiche push aspettiamo, poi man mano che mi verranno in mente
altri messaggi te li dirò»*. I messaggi in chat ci sono (`CoachNudges`, DECISIONI 2026-11-05 (14)); la notifica è la stessa frase
sul telefono, sugli stessi motivi.

**Come.**
- **Nell'app**: un pezzo nativo che chiede il permesso delle notifiche e manda al server il gettone del telefono, come
  `mobile/health-plugin` (il plugin di Capacitor l'app non lo porta). Toccata, la notifica apre la pagina giusta (`AppSection`).
- **Sul server**: una tabella dei telefoni per atleta (gettone, sistema, ultima volta visto; si cancella con l'account e quando
  Apple o Google dicono che il gettone non vale più), l'invio ad Apple (APNs, con la chiave `.p8`) e a Google (FCM HTTP v1), e un
  giro ogni quarto d'ora che chiama `CoachNudges.due` per gli atleti nel loro fuso: i motivi oggi si scrivono all'apertura
  dell'app, con la notifica servono a un'ora loro (il mattino, le 13). Una query per motivo su tutti gli atleti, mai una per riga.
- **Una build nuova delle app** sugli store (§64, §100), perché il pezzo è nativo.

**Cosa serve da Luca** (cose che non si annullano): la chiave APNs dall'account Apple Developer e un progetto Firebase per Android,
i segreti su Railway; la voce nell'informativa; quali motivi notificano (tutti o solo le proposte), le ore di silenzio, e se
l'atleta li sceglie in «I tuoi consensi». E i minuti di GitHub Actions, senza i quali la build non esce.

**E i messaggi nuovi** che Luca dirà man mano: un motivo nuovo è una voce di `CoachNudges.Kind`, una regola in `due` con la sua
prova in `TheCoachWritesFirstTest`, le chiavi `nudge.*` nelle due lingue e il valore nel `CHECK` di `coach_nudges.kind`.

**Stima.** Due lotti, più i passi di Luca.

*Se non si fa:* il coach scrive solo a chi apre l'app, e una proposta per un dolore resta in chat finché l'atleta non entra.

## 102. Gli allenamenti sugli orologi: Garmin, Apple Watch, Suunto e gli altri — *in lista (23/11)*

**Cos'è.** Davide, 23/11: *«se si può fare in modo che appaiano le esecuzioni di palestra e allenamenti vari direttamente sui vari
Watch (soprattutto Apple Watch, Garmin, Suunto ecc) permettendo a utente di spuntare serie, verificare i recuperi e le varie fasi
delle attività cardio e miste come corsa, ripetute, test di corsa, CrossFit, Hyrox ecc»*.

**Il limite di partenza.** Una pagina web non arriva sull'orologio: ogni marca ha la sua strada, e non tutte chiedono un'app
nostra sull'orologio.

| Orologio | Strada | Cosa si ottiene | Costo |
|---|---|---|---|
| Garmin | Training API: l'allenamento va nel calendario di Garmin Connect e l'orologio lo esegue da sé | corsa, ripetute, test, bici, nuoto con passi, tempi e zone; palestra con esercizi, serie, ripetizioni e recupero guidato; il risultato torna col `.FIT` che già importiamo | medio, senza app per l'orologio; serve l'approvazione di Garmin al programma sviluppatori |
| Apple Watch, cardio | WorkoutKit (iOS 17): l'app iPhone mette l'allenamento nell'app Allenamento dell'orologio | corsa, ripetute, test con fasi, tempi, obiettivi e avvisi | basso-medio, un'aggiunta al pezzo nativo dell'iPhone |
| Apple Watch, palestra e misti | un'app watchOS nostra (SwiftUI) dentro l'app iPhone | spunta delle serie, recupero con vibrazione, fasi di Hyrox e CrossFit, battito dal vivo | alto: un'app nativa in più e build su Mac, che costano molti più minuti |
| Suunto | il programma partner (SuuntoPlus, allenamenti strutturati) | passi e fasi del cardio; la palestra in modo limitato | medio, con l'approvazione di Suunto |
| Wear OS (Samsung, Pixel) | un'app Kotlin per l'orologio | come l'app Apple Watch nostra | alto |
| COROS, Polar | le API per i partner | più limitate, da verificare marca per marca | da valutare |

Hyrox e CrossFit su Garmin e Suunto entrano come allenamento a passi (stazione, corsa, recupero), senza la logica di un WOD: un
AMRAP o un EMOM contato bene vuole un'app nostra sull'orologio.

**L'ordine proposto.**
1. Le notifiche push (§101) prima: sono il pezzo nativo e la build che servono anche qui.
2. Garmin con la Training API e Apple Watch con WorkoutKit: coprono la gran parte di chi ha un orologio senza app per l'orologio
   - su Garmin anche la palestra con le serie, su Apple Watch corsa, ripetute e test. Le sedute le scrive già Java (`PlanWriter`,
   le schede, i blocchi): si traducono nel formato della marca, e il risultato torna dall'import che c'è.
3. Suunto, dopo l'approvazione.
4. L'app Apple Watch nostra per palestra e misti, con la spunta delle serie: un progetto a sé, da valutare dopo aver visto quanti
   usano i passi 2 e 3.

**Cosa serve da Luca**: le iscrizioni ai programmi di Garmin e Suunto (come azienda), la voce nell'informativa per ogni fornitore
nuovo che riceve le sedute, e i minuti di GitHub Actions (le build iOS su Mac costano dieci volte quelle su Linux).

*Se non si fa:* l'atleta si allena con il telefono in mano o ricopia la seduta sull'orologio, e il coach legge l'allenamento solo
dopo, dall'import.

## 103. La build iPhone con Xcode 27 — *in lista (23/11), entro aprile 2027*

**Cos'è.** Il 23/11 App Store Connect ha accettato la build 100 dell'app Myono con un avviso (ITMS-90725): costruita con l'SDK
di iOS 26.2, mentre **da aprile 2027** le app si caricano su App Store Connect, e si mandano in revisione, solo se costruite
con l'SDK di iOS 27, cioè con Xcode 27. Oggi il workflow `mobile` sceglie apposta Xcode 26 sul Mac di GitHub (`macos-15`, il
passo «Use Xcode 26»), e la prova `the iOS package is built with Xcode 26` in `mobile/tests/native-projects.test.mjs` lo
tiene: si passano tutti e due a Xcode 27, con la macchina di GitHub che lo porta, e si fa una build su TestFlight per vederla
passare. Luca, 23/11: *«Sì, in lista»*.
**Si sblocca** quando GitHub mette Xcode 27 sulle sue macchine macOS. *Se non si fa:* da aprile 2027 nessuna build iPhone
nuova arriva su TestFlight o sull'App Store; quelle già pubblicate restano.

## 104. I nomi di classe scritti per esteso: sostituirli con gli import — *in lista (25/11)*

**Cos'è.** Luca, 25/11, guardando il diff della chat vocale: *«ma perché usi i pck estesi?»*, e poi *«in da fare metti
controlla i pck per verificare che non ci siano pck estesi nel caso cambiarli»*. In molte classi il codice scrive il nome
intero di una classe dentro alla riga - `app.myono.model.BodyArea`, `@org.springframework.beans.factory.annotation.Autowired`,
`java.util.Optional` - invece di importarla e usarne il nome corto. Contati su `main` il 25/11, fuori dagli import, dai
commenti e dai `{@link}`: **circa 3.100 righe in 377 file su 750** di `src/main/java` e **circa 4.100 in 716 su 1.420** di
`src/test/java`. I più carichi: `WorkoutSessionService` (151), `CoachOperations` (109), `DashboardController` (104),
`PlannedSessionService` (84), e fra le prove `CoachOperationsTest` (262).

**Come.** A lotti per cartella - `model` e `dto`, `repository`, `service`, `controller` e `config`, poi le prove - un commit
per lotto, **senza cambiare niente di quello che il codice fa**: solo righe di import in più e nomi corti. Restano per esteso,
e sono le sole eccezioni: due classi con lo stesso nome corto usate nello stesso file, e il `{@link}` di un javadoc verso una
classe che il file non usa (il compilatore lo accetta solo così: `src/main/java/CLAUDE.md`, `-Xdoclint`). Ogni lotto si
compila **da pulito** e passa dalla suite intera: una prova che legge un sorgente e ci cerca un nome per esteso diventa rossa,
e si corregge la prova. In fondo una prova che rifiuta un nome per esteso nuovo, con l'elenco delle eccezioni, perché lo stile
non torni: il codice nuovo usa già gli import dal 25/11.

**Quando.** Un lotto tocca centinaia di file: si fa quando nessun ramo aperto lavora in quella cartella, o i conflitti del
rebase costano più del lotto.

*Se non si fa:* non si rompe niente. Il codice resta più lungo da leggere, e ogni modifica nuova eredita lo stile del file
che tocca, come è successo il 25/11.

## 105. I 78 esercizi di RepDB: la revisione di Davide e le loro discipline — *aspetta Davide (24/11)*

**Cos'è.** Il 24/11 il catalogo è passato da 204 a 282 esercizi (*«Aggiungi gli 80 di CrossFit»*, `docs/DECISIONI.md`
2026-11-24 (3)): kettlebell, anelli, L-sit, muscle snatch, battle rope e alcuni a corpo libero, con il disegno di RepDB. I
nomi italiani, le istruzioni e la classificazione li ho scritti io; le discipline che ognuno serve sono vuote.

**Cosa serve da Davide**, sul foglio di revisione generato dal catalogo (un esercizio per carta, con la proposta):
1. i nomi italiani e i sinonimi, che l'atleta vede e scrive;
2. le istruzioni brevi, nelle due lingue;
3. la classificazione: tecnica, carico (le gambe pesanti il giorno prima delle ripetute), luogo, ruolo;
4. le discipline, esercizio per esercizio: la proposta è sul foglio;
5. un caso del costruttore: chi comincia a corpo libero, il terzo giorno, fa i piegamenti al muro, perché la regola non
   ripete lo stesso esercizio nella settimana finché c'è un altro candidato.

**Come, dopo il sì.** Le discipline si scrivono nel catalogo (`serves`), si toglie
`TheExerciseCatalogTest.theRepDbExercisesWaitForTheirDisciplines`, e si rifà il confronto del 24/11: le schede di
`GymCandidates.week` per gli stessi atleti tipo (i quattro luoghi, tre esperienze, due scopi, nessuna disciplina, CrossFit,
Hyrox con la corsa, corsa, OCR, nuoto, camminata, con e senza spalla da proteggere), prima e dopo, contando gli spazi il cui
primo candidato cambia e guardandoli uno per uno. Il 24/11, con le discipline proposte, erano 1.042 su 6.921, anche in
peggio: una disciplina pesa tre punti e il ruolo uno, quindi un accessorio della disciplina batte un principale che non la
serve (`GymCandidates.score`). Può darsi che la regola dei punti vada ritoccata prima, e anche questo è di Davide.

> **[28/11]** `GymCandidates.week` e `GymCandidates.score` non ci sono più: dal 28/11 le schede le progetta il modello
> (`GymDesigner`, §112), che riceve **tutto** il catalogo permesso all'atleta (`GymCatalogue`), i 78 compresi, una riga per
> esercizio con attrezzo, ruolo, tecnica e muscoli. **Le discipline (`serves`) su quella riga non ci sono**: quali esercizi
> servono a uno sport lo dice `GymRules.TEXT` (H) e lo sa il modello. Quindi il confronto «prima e dopo» qui sopra non si
> può più rifare così, la regola dei punti non c'è più da ritoccare, e il «Se non si fa» qui sotto è cambiato: la scheda
> automatica i 78 li può già proporre. A Davide restano i punti 1-3 (nomi, istruzioni, classificazione, che il modello
> legge); il 4, le discipline: dal 28/11 il campo `serves` del catalogo non lo legge più nessuno nel codice, e va deciso
> se passarlo al modello sulla riga del catalogo, se tenerlo per il filtro del §106, o se toglierlo; il 5 è superato.

**Se non si fa.** I 78 restano nella ricerca, in «Sostituisci» e nelle schede scritte a mano, ma il costruttore non li
mette mai negli spazi della disciplina: a chi fa CrossFit o Hyrox la scheda automatica non propone i loro kettlebell e
anelli. E i nomi e le istruzioni restano quelli che ho scritto io, senza la revisione che il 04/10 ha avuto ogni voce.

## 106. Il filtro Disciplina e «Altro»: le schede per ogni sport — *rimandato da Luca (25/11: «gli altri vedremo dopo»)*

**Cos'è.** Il mock dei filtri del catalogo aveva una quarta pastiglia, Disciplina (gli esercizi che servono una disciplina,
dal campo `serves`), e il 25/11 Luca ha chiesto di aggiungerle «Altro», *«che apre tendina per inserire nome a mano e
crearsi schede a mano per qualsiasi sport»*. I filtri sono andati senza tutte e due (`docs/DECISIONI.md` 2026-11-25 (5)).

**Cosa va deciso.**
1. La Disciplina adesso, sapendo che 106 esercizi su 282 non ne hanno nessuna (fra loro i 78 di RepDB, §105), o insieme
   alla revisione di Davide.
2. «Altro»: la decima pastiglia apre «Che sport fai?»; il catalogo non sa quali esercizi servono quello sport, quindi la
   lista non si restringe, e il nome va sulla scheda. Le schede di uno sport scritto a mano stanno in «Scegli la scheda»
   sotto «Altro sport» (oggi solo «Inizia» a tempo): fatte di esercizi del catalogo, come la palestra (la proposta), o a
   blocchi come corsa e nuoto. Serve una migrazione: oggi una scheda è solo di nove sport (V149) e non ha un nome di sport.
   Mock: `altro-1-tendina`, `altro-2-nome`, `altro-3-scegli-la-scheda` (25/11).

**Se non si fa.** Chi cerca gli esercizi di una disciplina li trova per zona, attrezzo e tipo, non per sport; e chi fa uno
sport che l'app non ha non può farsene una scheda: solo una sessione a tempo.

## 107. I piani e le foto: via il Premium, i tetti nuovi, un caricamento solo per referti e analisi, la landing — *deciso il 23/11, fatto il 24/11 tranne il fusibile*

**Fatti il 24/11** (DECISIONI 2026-11-24 (6), ramo `catalogo-allenamenti`): i punti 1-6 e 9 - via il Premium (V250), i tetti
nuovi, la prova del Pro con 1,17 €, le foto contate al giorno o alla settimana che ripartono al cambio di piano, le foto non lette
che non contano (in ogni lettura di foto), la landing e «I piani» con due piani. Lo stesso giorno anche il 7 (un caricamento e una lettura per referti e analisi,
`MedicalPaperReader` e `PaperUpload`) e l'8 (il rifiuto dice che cosa c'è nella foto o perché non si legge). **Resta** il 10: il
fusibile, da rileggere quando gli abbonati crescono (oggi i conti sono in `OPERAZIONI.md` §8). E «con la carta» per la prova,
che aspetta i pagamenti.

*I numeri, il 25/11: scritta come §104 su un altro ramo, poi §105 sul ramo del catalogo degli allenamenti (Luca, 24/11:
«104 coi tetti rinominalo con un altro numero e fallo ora assieme al resto dei lotti del 104 sulle schede»). Con l'unione di
`main` e del catalogo degli esercizi è il §107, il numero che quel ramo le aveva già dato; il catalogo degli allenamenti è il
§108, e il §104 di `main` sono i nomi di classe per esteso.*

**Cos'è.** Le correzioni decise da Luca il 23/11, dopo il business plan B2C (un piano solo) e la lista «Correzioni da fare:
foto, referti e analisi». Luca: *«Premium va via»*; *«Le foto rimangono 15 al giorno, le domande del Pro le portiamo a 25 al
giorno, che non dovrebbero impattare tanto sui costi»*; *«scrivi che c'è da aggiornare anche la landing page»*. Il codice non
è stato toccato: questa voce è il lavoro, tutto insieme, con i documenti nello stesso commit.

1. **Il Premium va via.** Restano il Gratuito e il Pro (più l'admin «Senza limiti», com'è). Via dal codice (`PlanFeatures`,
   `AthletePlans`, i tetti `app.ai.premium.*`), dalla pagina «I piani» (`/abbonamento`), da «Utenti» degli admin e dai testi.
   **Chi oggi ha il Premium passa al Pro**: da decidere se con una migrazione o a mano da «Utenti» (i pagamenti non sono
   attivi, nessuno l'ha comprato).
2. **I tetti nuovi**:
   | | Oggi | Dopo |
   |---|---|---|
   | Pro, domande al giorno | 15 | **25** |
   | Pro, foto al giorno | 3 | **15** |
   | Pro, spesa AI al mese (`app.ai.month-euro.pro`) | 1,00 € | **2,50 €** |
   | Gratuito, foto | 3 al mese | **3 a settimana** |
   | Gratuito, spesa AI al mese (`app.ai.month-euro.free`) | 0,20 € | **0,30 €** |
   | Gratuito, domande | 5 a settimana | 5 a settimana (uguale) |
3. **La prova di 14 giorni è del Pro, con la carta.** Oggi ha i numeri del Premium (50 domande, 15 foto, 1,50 €): prende quelli
   del Pro, con il tetto in euro in proporzione ai 14 giorni. «Con la carta» ha bisogno dei pagamenti attivi; fino ad allora la
   prova resta senza carta, e i testi non promettono niente che non c'è.
4. **Il contatore delle foto riparte al cambio di piano.** Dopo un passaggio a un piano più alto le foto ripartono piene:
   quelle usate con il piano di prima non contano più (come già il mese in euro, che parte da `plan_since`).
5. **Le letture fallite non contano.** Se il modello non legge niente, la foto torna disponibile, nel conto del giorno e in
   quello della settimana. La spesa vera della chiamata resta nel registro e pesa sul tetto in euro: si smette di contarla come
   foto, non come costo. (Oggi una chiamata fallita conta, `LIMITI.md`.)
6. **I tetti delle foto si usano tutti subito.** Oggi la corsia delle foto è un secchio (`AllowanceBucket`): tre ottavi di fila e
   poi una ogni tanto (il Pro: 2 di fila, poi una ogni 8 ore). Le 15 del Pro e le 3 del Gratuito si possono usare subito,
   anche tutte di fila. Solo le foto: le altre corsie (domande, commenti, token) restano a secchio, se non si decide altrimenti.
7. **Un caricamento solo per referti e analisi.** Lo stesso foglio si apre da «Referti» e da «Le tue analisi», e una lettura
   sola del modello smista: un referto scritto (risonanza, ecografia, visita) va in Referti, una tabella di valori in Analisi,
   tutti e due ognuno nella sua sezione. Il foglio «Controlla» mostra dove andrà ogni parte prima di salvare. Oggi sono due
   letture e due caricamenti (`LabVisionService`, `ReportVisionService`).
8. **Messaggi che dicono il vero motivo.** «Non è un referto né un'analisi», «la foto è illeggibile», oppure «ho trovato X»:
   mai più un generico «foto più luminosa».
9. **La landing page.** Oggi dice «14 giorni di Premium gratis · Nessuna carta richiesta», «Pro per l'allenamento che si
   adatta, Premium per chi prepara una gara», la carta del Premium e, nel Gratuito, «3 foto per provare»
   (`templates/landing.html`, le chiavi `landing.hero.note` e `landing.plans.*` nei due bundle). Diventa: un piano solo, il Pro,
   99 € l'anno o 12,99 € al mese; 14 giorni di prova del Pro; il Gratuito con 3 foto a settimana. Con le sue prove, e una cattura
   prima del via.
10. **Il fusibile di tutta l'app** (10 milioni di token al giorno) si rilegge con i tetti nuovi, prima che gli abbonati crescano.
11. **I documenti, nello stesso commit del codice**: `docs/prodotto/LIMITI.md` (i tetti, il contatore che riparte, le letture
    fallite, le foto senza secchio; `TheLimitsPageIsCurrentTest`), `docs/prodotto/MODELLO.md` (la lettura unica che smista),
    `docs/DECISIONI.md`, la nota in `docs/prodotto/SPECIFICA.md`, la pagina «I piani» dell'app e l'informativa se cita i piani.

**I conti.** Con il ricavo netto medio di 6,40 € al mese per abbonato, un Pro sempre al tetto di 2,50 € ha un margine del 61%
(con 1 € era circa l'84%); in media resta sopra il 90%, perché un utente regolare costa 0,26-0,30 € al mese (`OPERAZIONI.md`,
misurato il 21/11). Le 25 domande al giorno non spostano il caso peggiore: lo ferma il tetto in euro. Il business plan e la
presentazione B2C, fuori dal repository perché riservati, dicono già questi numeri.

**Se non si fa.** L'app promette tre piani e una prova Premium che il business plan non ha più; un Pro con 3 foto al giorno, di
cui due di fila e poi una ogni otto ore, non basta per fotografare i pasti di una giornata; una foto che il modello non legge
costa all'atleta una delle sue; e un referto caricato da «Analisi» non finisce in «Referti».


## 108. Il catalogo degli allenamenti di Hyrox, CrossFit e OCR — *lotti 1, 2 e 4 fatti il 24/11; resta il 3, l'OCR*

Davide, 24/11: *«Abilitare Myono a generare schede per CrossFit, Hyrox e OCR [...] un database di schede sensate da cui
attingere»*, e sulla proposta: *«Ok fai come dici te»*. Il perché e le regole sono in DECISIONI 2026-11-24 (5).

1. **Fatto il 24/11: il catalogo e l'Hyrox.** Il file `catalogo/allenamenti.json` con diciotto allenamenti di Hyrox in tre
   versioni per livello, `WorkoutCatalog` che lo legge e lo controlla all'avvio, `WorkoutBlocks` che ne fa i blocchi di una
   scheda, i due modelli di Hyrox di «Nuovo circuito» che vengono da lì, e la pagina per Davide,
   `docs/prodotto/CATALOGO-ALLENAMENTI.md`, scritta dal file. Lo stesso giorno, su richiesta di Davide: il titolo di un
   blocco è l'esercizio («Corsa», «Wall balls») con la misura sotto, e il peso di gara è in chili per il sesso dell'atleta
   («25 × 6 kg»).
2. **Fatto il 24/11: il CrossFit** (DECISIONI 2026-11-24 (7)). Un blocco di CrossFit nomina un esercizio del catalogo
   (V251: il campo «Esercizio», il titolo della carta nella scheda e nel tracker), il catalogo sa dire AMRAP ed EMOM e i
   chili per donne e uomini, e ci sono sedici allenamenti di CrossFit e tre di Hyrox a tempo, con tre modelli di CrossFit
   in «Nuovo circuito». Scritto con i soli id di oggi del catalogo degli esercizi, che il catalogo nuovo tiene tutti.
3. **Da fare: l'OCR.** Presa, trasporti, corsa su terreno vario: con il blocco del lotto 2.
4. **Fatto il 24/11: il piano sceglie dal catalogo** (DECISIONI 2026-11-24 (8)). La corsa sotto fatica e il circuito di
   un piano di Hyrox, e il WOD, il circuito e l'aerobico di uno di CrossFit, sono allenamenti del catalogo scelti da Java -
   lo stimolo del giorno, mai lo stesso finché non sono passati tutti, la simulazione solo nella seconda metà - ognuno con
   la sua scheda (V252), riusata quando torna. Sistemato qui il chilometro secco di chi ha detto il tempo di Hyrox ma non
   il passo di corsa. Il 25/11, su decisione di Luca (DECISIONI 2026-11-25 (6)): lo scarico è lo stesso allenamento a due
   terzi, il blocco verso una gara di Hyrox prende dal catalogo anche lui, e le schede del catalogo non sentono il tetto.

**Approvato da Davide il 24/11** il lotto 1 (*«Il catalogo di allenamenti va bene»*). **Deciso da Luca il 25/11:** i chili
della categoria Open vanno bene, leggero è due terzi e pesante il 110% (la Pro non c'è ancora). **Aspetta Luca:** la
rilettura degli allenamenti di CrossFit, carichi compresi (`docs/prodotto/CATALOGO-ALLENAMENTI.md`), più avanti. **Fatto il 25/11** (DECISIONI 2026-11-25 (7)): un blocco di Hyrox
nomina anche un esercizio che non è una stazione, e chi non ha la palestra completa ha i suoi allenamenti. **Dopo il
catalogo nuovo degli esercizi:** la miniatura dell'esercizio sulla carta del blocco. **Deciso da Luca il 25/11:** le simulazioni di gara a metà piano vanno bene; la rilettura dei WOD di CrossFit la fa lui più
avanti; l'OCR (lotto 3) più avanti. **Fatto il 25/11:** il profilo chiede dove si allena l'atleta, e il piano lo legge
(DECISIONI 2026-11-25 (7)). **Da decidere:** se la creazione delle schede di palestra debba partire dal luogo del profilo. *Se non si fa il lotto 3:* per l'OCR resta la riga generica.

## 109. I limiti dell'AI in dollari, e una barra di consumo per tutti — *deciso il 27/11, fatto il 28/11 (DECISIONI 2026-11-28)*

Chiesto il 27/11: *«il focus deve essere sui token, 25 domande corte possono consumare molto di meno di 10 domande
lunghissime»*, e *«l'app deve ragionare a token»*; poi *«un unica barra di consumo per tutti gli utenti, stile Claude, che ti
dice anche tra quante ore ripristina l'uso del coach»*, e *«visibile anche nel pannello admin in piccolo sotto ogni utente,
oltre al numero di dollari spesi / massimi e token spesi / massimi»*.

1. **Fatto il 28/11: un tetto solo, la spesa in dollari** (token pesati per prezzo: la cache a un decimo, l'uscita cinque volte l'entrata).
   Via i contatori per azione come quota: le 25 domande al giorno, le 5 a settimana del Gratuito, le 15 e le 3 foto, i 16
   commenti, le 30 riletture. Il tetto in token del giorno diventa doppio del giorno in dollari: si toglie, o resta solo come
   freno contro un difetto, molto più alto. Il fusibile dell'applicazione resta.
2. **Già così: l'ultima chiamata parte se c'è ancora budget, e quello che sfora si toglie dal giorno dopo** (al più una chiamata,
   1-2 centesimi): la regola del giorno i della spesa lo fa già.
3. **Fatto il 28/11: il Gratuito a sola spesa** (0,34 $ al mese, divisi in settimane), con una stima «circa N domande» nella tabella dei
   prezzi, detta come stima.
4. **Fatto: restano i limiti contro i picchi**, che non sono soldi: al minuto, le foto all'ora, le chiamate contemporanee; e, se
   serve, uno come «10 foto di pasti ogni 30 minuti».
5. **Fatto il 28/11 (DECISIONI 2026-11-28): la barra di consumo, per tutti**, nel menu al posto del contatore «Uso adesso» degli admin: quanto si è usato della
   settimana, e sotto quando si ripristina, in ore e minuti quando è ferma la parte di oggi («tra 5 h 20 min», a mezzanotte
   di Roma), il giorno quando è finita la settimana («lunedì»). **Ribalta la regola 5 di DECISIONI 2026-11-21 (8)** (*«mai
   una barra né una percentuale»*) e il punto 6 della 2026-11-22 (10) (il contatore solo agli admin).
6. **Fatto il 28/11: la pagina «Utenti» degli admin**: sotto ogni atleta la stessa barra in piccolo, con i dollari spesi / massimi e i
   token spesi / massimi.
7. **Già così dal 28/11: i messaggi al limite** dicono la spesa, non le domande (le frasi `ai.plan.limit.SPEND_*`; quelle delle
   domande e delle foto non si raggiungono più): «Hai finito l'AI di questa settimana: torna lunedì 1».

**Prima del codice**: le catture della barra nel menu e nella pagina «Utenti», a 360 e 402 (skill `controllo-ui`), e il via.
**Se non si fa:** un atleta con 25 domande corte si ferma con metà della spesa ancora da usare, e uno con domande lunghe
spende quanto vuole dentro le sue 25.

## 110. Il testo dei piani senza numeri, da approvare con Davide — *scritto il 28/11, aspetta Davide*

Con il limite in dollari (§109) le righe dei piani non possono più dire «25 domande al giorno», «15 foto al giorno», «5 domande
e 3 foto a settimana». Il 28/11, alla scelta fra senza numeri e con le stime: *«Ok 1 ma da approvare con Davide»*.

**Com'è adesso** (`messages*.properties`: `landing.plans.free.4`, `landing.plans.pro.3`, `landing.plans.pro.4`, `plans.FREE.ai`,
`plans.PRO.questions`, `plans.PRO.photos`): Pro «Il coach in chat, ogni giorno» e «Foto da far leggere al coach: schede, piani
alimentari, piatti, referti»; Gratuito «Qualche domanda al coach» e «Qualche foto da far leggere al coach».

**Da decidere con Davide**: se va bene così, o se mettere delle stime dette come stime («circa 40 domande al giorno»: dai
costi medi misurati, da rivedere se cambiano i tetti o il modello). **Se non si fa:** la landing resta vaga su quanto dà il
Pro rispetto al Gratuito, che è l'argomento per abbonarsi.

## 111. I commenti della Home: riscrivere solo il riquadro toccato, e il 25% — *in lista il 28/11; in parte fatto il 30/11, da rivedere dopo il 3/12*

Dall'analisi di Davide del 28/11 sui commenti della Home che si fermano (le altre due proposte sono fatte: DECISIONI
2026-11-28 (6); il ragionamento resta medium, Luca: *«Resta medium»*). Luca, su queste due: *«Tutto in DA-FARE»*.

- **Riscrivere solo il riquadro toccato.** Oggi un fatto nuovo - un allenamento, un check-up, una nota - cambia l'impronta
  dei fatti di tutti e cinque i riquadri (`DashboardCommentService.sharedFacts`), e si riscrivono tutti. Il lavoro è dire
  per ogni riquadro quali fatti legge, e metterli solo nella sua impronta. È il lavoro più lungo dei quattro, e il più
  delicato: un fatto tolto dall'impronta di un riquadro che lo legge lascia un commento che non lo sa.
  **Fatto il 30/11 per l'ultima sessione** (DECISIONI 2026-11-30 (12)): si riscrive per un allenamento, un dolore o il giorno,
  non per la settimana, le sedute in programma o le note; e il commento delle schede non c'è più. Resta il consiglio in testa,
  che di quei fatti parla davvero.
- **Alzare il 25% della parte automatica** (`AiBudgetGuard.UNPROMPTED_SHARE_PERCENT`): più commenti, più spesa. È una
  decisione di Luca; il 30/11 ha preferito prima consumare meno (*«l'utente potrebbe risentire del fatto che non è lui che
  sta usando il suo budget»*), e si rivede con la riga «Automatica» di «Utenti» dopo una settimana.

**Quando:** con la query dei costi per funzione della settimana del 3 dicembre, la prima intera dopo la correzione delle
fasce (`OPERAZIONI.md`, «A week after the release»). **Se non si fa:** con un mattino di check-up e allenamento la parte
automatica può finire presto, e la Home tiene i commenti di prima con la riga «I commenti della Home tornano …».

## 112. Schede di palestra: l'intensità (RIR) e quello che Davide deve rileggere — *in lista il 28/11; aspetta Davide e il rilascio*

Dal 28/11 le schede di palestra le progetta il modello, con le regole di Davide passate come contesto (`GymDesigner`,
`GymRules`, `GymCatalogue`, `GymCardCheck`; DECISIONI 2026-11-28 (9), `docs/prodotto/MODELLO.md` §6). Luca: *«è il modello che
deve progettare la scheda»*. Quello che segue è rimasto fuori da quel giro, o è nato da lì.

- **Lotto 2: l'intensità di ogni esercizio (RIR).** Quante ripetizioni tenere in riserva, esercizio per esercizio,
  scritte dal coach che progetta la scheda e mostrate sulla scheda e in esecuzione. **Perché non è nel lotto 1:** serve
  una colonna nuova sugli esercizi della scheda, cioè una migrazione, e va deciso con Davide come si scrive (RIR, o una
  parola) e dove si legge. Le regole oggi dicono solo «lontano dal cedimento» dove conta (`GymRules.TEXT`, E).
  **Se non si fa:** le schede dicono serie e ripetizioni ma non quanto forte: 4×5 «lontano dal cedimento» e 4×5 al limite
  sono la stessa riga, e la differenza resta nel perché, se il coach la scrive.
- **Davide rilegge `GymRules.TEXT`, tutto.** È il posto solo dove stanno ora le sue regole, in inglese perché è un
  pezzo del prompt; le dosi vengono dalle tabelle di prima, ma il testo è stato ritoccato fra un giro di prove e l'altro.
  Due punti in particolare:
  - **la palestra al servizio di uno sport di resistenza** (corsa, bici, triathlon, Hyrox): era 3×8 sui fondamentali, ora
    è 3-4×5 lontano dal cedimento, il lavoro di assistenza 2-3×8, e nessun isolamento per le braccia. **È una dose di
    Davide cambiata senza di lui**: se non va, si cambia quel testo e vale per ogni scheda;
  - **dai 60 anni** la settimana ha sempre un esercizio di cerniera d'anca o un ponte per i glutei, un trasporto con carico
    e un esercizio su una gamba o di equilibrio con appoggio. È una regola nuova.

  **Se non si fa:** le schede escono con regole che il capo allenatore non ha letto.
- **Guardare un campione di schede vere dopo il rilascio.** Dall'ambiente di sviluppo il modello di produzione non si
  raggiunge: il prompt è stato provato con un modello più piccolo al suo posto, su 14 atleti tipo (da 1 a 6 sedute, da 30 a
  90 minuti, i quattro luoghi, i tre livelli, massa, forza, dimagrimento, sport di resistenza, dolori, richieste a parole,
  dentro a un piano), con ogni id valido e le schede giudicate da una revisione severa contro la letteratura. Le schede di
  produzione possono essere diverse. **Da fare:** dopo il deploy, alcune schede per gli stessi casi, lette da Davide o da
  Luca; e nel log del server quante volte si chiede una sostituzione (`asking to replace`) e quante un esercizio esce
  dalla scheda (`exercise dropped after the repairs`) o una scheda si accorcia (`trimmed to its minutes`).
  **Se non si fa:** un difetto del modello vero lo trova il primo atleta.
- **Un testo di una scheda trattenuto non si riscrive prima di trattenerlo.** Nomi, perché e note passano da
  `CoachTopicPolicy` e da `SecondCheck`; se non passano, la proposta non c'è e la pagina dice di riprovare. Sulle altre
  superfici un testo trattenuto si riscrive una volta (`SafeRewrite`); qui no, com'era anche prima del 28/11. **Se non si
  fa:** una proposta intera, fino a tre chiamate pagate, si butta per una frase. Da fare se nei log succede.
- **Tre esercizi che al catalogo mancano**, notati dal personal trainer che ha letto le schede di prova: a corpo libero un
  ponte per i glutei a due gambe (c'è solo quello su una gamba, troppo per chi rientra o non si è mai allenato) e una
  tirata; a casa con i manubri un hip thrust con carico. Il coach usa quello che c'è e lo dice. Sono dati di Davide.
  **Se non si fa:** chi si allena a corpo libero ha schede senza catena posteriore e quasi senza schiena.
- **Il giudizio del personal trainer sulle schede di prova è «quasi», non «professionali»**: 7,25, 7,2, 7,4 e 7,4 su 10
  in quattro giri su 14 atleti (DECISIONI 2026-11-28 (9)). Nessuna scheda pericolosa; restano serie spese in accessori e
  addome invece che nella priorità, fondamentali dei record lasciati fuori per gli avanzati, nomi che non dicono la scheda.
  Riscrivere le regole non fa più salire il voto. Le strade, da scegliere con Luca: **(a)** provare il modello vero dopo il
  deploy e far rileggere a Davide un campione; **(b)** una seconda chiamata in cui il coach rilegge la sua scheda contro
  l'elenco L e la corregge (circa il doppio del costo); **(c)** far controllare a Java anche le regole che si contano -
  al più due esercizi per schema, il tetto delle serie, al più due esercizi di addome - e richiederle al coach come oggi un
  id sbagliato (è Java che giudica, cosa che il 28/11 Luca non voleva). **Se non si fa:** le schede sono corrette e sicure
  ma un personal trainer ne rimanderebbe indietro una su due.
- **La progressione fra le settimane non è stata toccata**, per scelta di Luca (*«per ora lasciamo la logica di
  progressione che c'è attualmente»*): i carichi li consiglia Java dallo storico, come prima, e il modello non scrive mai
  un peso. Non è lavoro da fare finché Luca non lo riapre: è scritto qui perché nessuno lo prenda per una dimenticanza.

## 113. Ottimizzare le sincronizzazioni: i dati da fuori senza aprire l'app — *in lista (29/11)*

**Cos'è.** Luca, 29/11: *«Come possiamo ottimizzare il processo di sincronizzazione coi dati entranti dall'esterno per renderlo
più veloce e immediato? Possiamo usare salute per fare una chiamata a garmin anche in background?»*, e dopo la risposta
*«Mettilo in da fare: ottimizzazione sincronizzazioni»*. Oggi la catena è: l'orologio → Garmin Connect sul telefono, quando
Garmin Connect sincronizza → Salute (o Health Connect) → Myono, che legge a ogni apertura e a ogni ritorno in primo piano. Salute
è un archivio e non sveglia nessuno: Garmin Connect non si può svegliare da fuori, né da Salute né da Myono. Il ritardo che
si può togliere è l'ultimo, l'attesa che l'atleta apra Myono. Continua il §82 («Salute letta anche ad app chiusa»).

**Cosa si farebbe, in quest'ordine.**
1. **iPhone, la consegna in sottofondo di HealthKit**: iOS sveglia Myono quando un'altra app scrive un allenamento in Salute, e
   Myono lo manda al server anche chiusa. All'apertura l'allenamento c'è già, con il suo commento.
2. **Android, un lavoro periodico** (`WorkManager`, al più ogni 15 minuti), con il permesso di lettura in sottofondo di Health
   Connect delle versioni recenti: Health Connect non avvisa.
3. **Con le notifiche push (§101)**: «È arrivata la tua corsa», e il coach che scrive appena il dato entra.
4. **Garmin diretto, da server a server**, che funzionerebbe anche per la web app: il 07/11 scartato (*«garmin non dà più le
   API»*), ma il programma per sviluppatori partner di Garmin pare ci sia ancora, su richiesta e con approvazione - da verificare
   da Luca. Le API di Strava esistono, con termini che da fine 2024 limitano l'uso dei dati in prodotti con l'AI: da leggere.

**Costa** (punti 1 e 2): un permesso nuovo e un profilo di firma nuovo su iPhone, il permesso in sottofondo su Android, un gettone
del dispositivo per parlare con il server senza la pagina aperta (lavoro di sicurezza), la regola «niente si legge ad app chiusa»
di `docs/prodotto/APP-MOBILE.md` da cambiare, una versione nuova del consenso alla Salute, e una build nuova delle app (che oggi
aspetta lo sblocco del conto di GitHub Actions).

**Se non si fa.** Un allenamento fatto con l'orologio si vede in Myono solo dopo che Garmin Connect ha sincronizzato *e* l'atleta
ha aperto Myono; il commento arriva dopo, e chi apre la Home subito dopo la corsa non lo trova.
## 114. «Nuovo piano»: prima le schede di Myono, poi i mesi — *specifica scritta il 29/11, aspetta la lettura di Luca*

Luca, 29/11: con «Nuove, me le scrive Myono» la proposta mostra i mesi ma non le schede, che nascono solo al «Sì» dentro una
richiesta lunga 50 secondi; in produzione il telefono l'ha chiusa a 31 e la pagina è rimasta ferma, con il piano in realtà
salvato. *«Prima di reindirizzarmi sulla pagina dei mesi crei le schede, poi decido se le schede vanno bene, altrimenti le
modifico»*; l'annulla le butta.

**La specifica è in [`SCHEDE-PRIMA-DEL-PIANO.md`](SCHEDE-PRIMA-DEL-PIANO.md)**: il flusso nuovo (modulo, schede scritte in
sottofondo e modificabili, mesi con il nome della scheda per giorno, «Sì» che non chiama il modello), il disegno tecnico (le
schede in sessione, mai nel database prima del sì; nessuna migrazione), tre difetti trovati per strada (meno giorni che sedute
senza dirlo, sette palestre che non scrivono schede, la scheda svuotata), sei lotti e le decisioni di Luca del 29/11 (§7).
**Nel codice c'è solo il lotto 1** (l'attesa sul «Sì», DECISIONI 2026-11-29 (4)); il resto no. **Se non si fa:** chi fa scrivere le schede a Myono le vede solo dopo aver confermato, e ogni
conferma lenta sembra un bottone rotto.

## 115. Il dolore calibrato: prudente quanto serve, non di più — *fatto il 30/11 (A-F), aspetta la rilettura di Davide della tabella C*

**Cosa non va.** Roberto, trainer della prova B2B, 30/11: *«quella degli infortuni e dolori vari è bella ma non ti fa fare più
niente: se le dici ho questo o quello ti continua a dire stai attento qui, stai attento là»*; *«per un semplice DOMS al petto
[ai miei ragazzi] diceva allora riprendi quando stai meglio [...] in pratica lo fermava quasi»*; *«e a me peggio ancora: con
ernia L5 S1 e dolore alle spalle e collo, addio»*. Luca: *«avevo notato anche io fosse fin troppo conservativo [...] non possiamo
correre il rischio che consigli di fare squat con 120 kg se segnali un dolore alla schiena. Bisogna calibrarlo bene»*.

**Le cause trovate nel codice (30/11)**: un dolore senza risposte resta aperto e al settimo giorno diventa infortunio da solo
(`applyInjury`), e da lì le sedute restano alleggerite fino alla guarigione; in palestra da 6 in su esce ogni esercizio della zona
(`GymCatalogue`), e per la spalla da 3; le regole delle schede dicono «do not load that area heavily» per ogni infortunio, dolore o
limitazione (`GymRules.TEXT`); le cautele si ripetono su più superfici.

**Deciso da Luca (30/11)**:
- **A. Un dolore senza risposta a «com'è adesso?»**: dopo 3 giorni scende di una fascia, dopo 7 si chiude con una riga in chat.
  **Solo i dolori**: un infortunio non si chiude così, ha i tempi della sua natura (C). Un dolore diventa infortunio solo se
  l'atleta lo conferma.
- **B. In palestra**: da 6 in su escono solo gli esercizi pesanti per la zona e il carico assiale (squat e stacchi con il
  bilanciere, affondi carichi); restano le varianti guidate e leggere, a carico ridotto. Da 3 a 5 restano tutti, con il 20% in
  meno, come la corsa. Con un dolore alla schiena lo squat pesante esce sempre.
- **C. Un infortunio smette di limitare la scheda e diventa «da allenare con attenzione»** dopo i giorni della sua natura,
  **contati dal giorno dell'infortunio**, se nel frattempo non ci sono dolori nuovi nella zona (un dolore nuovo fa ripartire il
  conto), e il coach chiede se è guarito: contrattura 7 · distorsione lieve 14, grave 30 · strappo muscolare 15 · tendinopatia 20 ·
  frattura semplice 30 · lussazione 45 · menisco operato 60 · frattura complessa o operata 60 · altra operazione 60 · crociato
  anteriore operato 90 · **neurologico o altro (un'ernia, un nervo, quello che non si sa) 90**. Gli altri numeri della tabella
  li ha proposti Claude e Luca li ha accettati; da far rileggere a Davide. La natura la legge il modello una volta, come la
  cadenza di oggi (`InjuryCadenceReader`), da un elenco chiuso.
- **D. Le cautele si dicono una volta per tutte le superfici** (chat, riquadri, buongiorno), non una per superficie.

**Deciso anche E ed F (30/11**, Luca: *«E F ok»*):
- **E. I DOMS sono una voce loro, non un dolore** (Luca, 30/11): *«una voce ricavata dalle chat e dal check-up [...] quando
  qualche utente lo scrive in chat il coach si crea una sua nota [...] si memorizza quel DOMS, e le DOMS hanno valenza, ogni giorno
  scendono di un punto a meno che il check-up non dica diversamente»*.
  - **Da dove arriva**: dal check-up, come oggi (zone e numero da 1 a 5), e dalla chat: «ho i DOMS al petto» non apre un dolore,
    né «riprendi quando stai meglio». Il modello dice solo dove; il numero da 1 a 5 lo chiede il server con i bottoni, come per il
    dolore. *(30/11: fatto senza i bottoni - il numero è quello che l'atleta scrive, e senza numero il modello
    lo chiede a parole; i bottoni restano da fare.)*
  - **Ogni giorno scende di un punto**, finché un check-up non dice un numero diverso, che lo sostituisce. A 0 non c'è più.
  - **Quanto alleggerisce** gli esercizi e le sedute che caricano quei muscoli: **DOMS 1-2 niente · 3-4 il 5% in meno · 5 il 10% in
    meno**. Sostituisce la regola di oggi (dal 4 su 5, il 20% in meno per 48 ore, `PainAdaptation.DOMS_FROM`). Esempio: un DOMS a 4
    lunedì alleggerisce del 5%, martedì è 3 e ancora del 5%, mercoledì è 2 e si torna normali.
- **F. Una condizione con cui l'atleta convive** (un'ernia L5-S1 nota, la spalla di sempre): l'atleta dice «ci convivo, mi alleno
  normalmente», e da lì vale solo il divieto del carico assiale pesante sulla zona (B), senza cautele ripetute; un dolore nuovo in
  quella zona riapre la regola di sempre.

**Prima di scrivere codice**: le schermate o le parole esatte di Roberto (cosa ha segnalato, il numero, da quando, cosa ha
cambiato l'app), per riprodurre il difetto; poi le prove viste fallire, Davide sulle soglie di C.

**Se non si fa.** Chi ha un dolore o un infortunio smette di usare il coach, o smette di dirgli i dolori: e allora la prudenza che
serve, quella sul carico pesante, non arriva più.

## 116. Una prova sul database rossa fra mezzanotte e l'una di Roma — *in lista l'01/12*

`AStationScheduleAndTheWatchAreOneWorkoutIT.theHyroxJoinsTheWatchAndClosesItsSession` era rossa alle 00:57 e alle 00:58 di
Roma del 01/12 (23:57 UTC), con la seduta Hyrox in programma non chiusa, e verde alle 01:02 sullo stesso codice: la prova
scrive la seduta nel giorno dell'atleta e l'allenamento con l'ora di adesso meno 50 minuti, e in quell'ora i giorni di Roma e
di UTC sono due. È la trappola scritta in `src/test/CLAUDE.md` («il `current_date` del database è in UTC»). **Il lavoro**:
fissare l'ora della prova (ieri alle 20, non «adesso»), o chiedere il giorno ad `AthleteClock.today`, e guardare se la
chiusura della seduta usa il giorno giusto anche in produzione per chi si allena dopo mezzanotte. **Se non si fa**: la suite
è rossa un'ora per notte, e un difetto vero in quella finestra si confonde con questo.

## 117. Lo storico dei macro in un grafico solo, e la barra in basso in vetro scuro — *fatto il 02/12 (DECISIONI 2026-12-02 (6)), con il vetro liquido sulla barra (la sfocatura su iPhone)*

Approvato da Luca il 02/12, viste le catture: *«Ok implementa queste cose e push senza aspettare ci»*; scritto qui perché lo faccia
un'altra sessione (la sua era quasi piena). Il mock è `docs/lavoro/mock-mobile/storico-macro-e-barra/mock.html` (si apre servito
da `src/main/resources/static`, per i caratteri) e la cattura `mock.png` nella stessa cartella, Bento a sinistra e Galassia a
destra. **Si segue com'è disegnato** (`src/main/resources/CLAUDE.md`), e si mostra la cattura prima del push.

**A. Lo storico dei macro, kcal comprese** (il foglio «Storico alimentazione», `fragments/nutrition-card.html`, la parte del
selettore «Macro / Kcal»). Luca: *«sposta le calorie nello stesso grafico del macro con 5 bottoni: all, proteine, carboidrati,
grassi, kcal. Nei bottoni metti solo icona relativa tranne il primo che ci scrivi ALL. Di default aperto su all con tutti i grafici
assieme, cliccando i singoli bottoni si evidenzia solo quello relativo e gli altri diventano grigi e tratteggiati»*.
- **Cinque bottoni al posto di «Macro / Kcal»**: «ALL» scritto, poi solo le icone `protein`, `carbs`, `fat`, `flame` di
  `fragments/icons.html`. *«I bottoni delle icone dei Macro devono essere evidenti»*: ognuno un riquadro nel colore del suo macro -
  bordo pieno, fondo velato dello stesso colore, icona da 26 - e quello scelto si riempie del suo colore (in Galassia con l'alone);
  «ALL» ha il riquadro chiaro e acceso è l'accento (in Galassia il gradiente). I colori sono quelli che le linee hanno già.
- **Un grafico solo**: proteine, carboidrati e grassi in grammi sulla scala di sinistra (0-400), le kcal sulla scala di destra,
  scritta **1k, 2k, 3k, 4k** (*«Scala a dx calorie metti 1k, 2k, 3k, 4k»*), senza lo 0, che sta a sinistra. Su «ALL» la legenda a
  pallini sopra il grafico (la regola dei grafici con più serie), con «kcal · scala a destra».
- **Aperto su «ALL»**, tutte e quattro le linee nei loro colori. Un bottone toccato: la sua linea accesa e più spessa, i suoi
  punti, le altre **grigie e tratteggiate** e senza punti; sopra il grafico la sua media («156 g di proteine al giorno, in media»,
  «2604 kcal al giorno, in media»). Le caselle delle medie dei tre macro di oggi (sotto «Macro») si possono togliere se il grafico
  le dice: si decide guardando la cattura.
- **Le linee sono curve**: *«I grafici devono sempre mantenere andamento tangenziale, tranne deficit che va bene come è ora»* -
  `SmoothPath` (passano da ogni punto, senza superarlo), anche quelle grigie. Il grafico «Deficit e surplus» non si tocca.
- Restano le regole di ogni grafico (`src/main/resources/CLAUDE.md`, «Ogni grafico ha i suoi periodi…»): il dito con il fumetto
  sopra (con la serie scelta, o le quattro su «ALL»), i periodi S · M · Tutto, le medie nei periodi lunghi.
- La scelta del bottone è della pagina (script), senza richiesta al server; senza script si vede «ALL».
- La regola delle curve va scritta in `src/main/resources/CLAUDE.md`, accanto a quella dei grafici, con l'eccezione del deficit.

**B. La barra in basso: solo il contenitore in vetro scuro.** Luca: *«la barra Liquid Glass solo quella che la contiene, stesso
colore scuro, linea che forma campana per evidenziare cosa è selezionato deve rimanere»*, e *«mi raccomando la campana e la barra
devono mantenere proporzioni attuali»*.
- **Cambia solo la faccia del contenitore** (`.bottom-bar`): lo stesso scuro di oggi (`--glass-face`), un velo che lascia
  intravedere quello che passa sotto, un filo di luce in alto e il bordo chiaro sottile. **Misure, raggio, posizione, icone, «+»,
  la campana e la barra che si stringe scorrendo restano come sono**: il mock disegna la campana a mano, quella vera resta quella
  di adesso con il suo movimento, l'elastico e le sue proporzioni.
- **Il vincolo da misurare prima del push**: la sfocatura vera è un `backdrop-filter`, tolto a settembre perché su Android faceva
  perdere fotogrammi (`src/main/resources/static/CLAUDE.md`, «Un `backdrop-filter` è un livello…»; `NothingBlursWhatIsBehindItTest`
  lo vieta). Si prova sulla sola barra, misurando il disegno per fotogramma come dice quella regola: se regge, si apre
  un'eccezione scritta nella prova per la sola `.bottom-bar`, con il perché; se non regge, il vetro è finto (gli stessi riflessi e
  bordi, senza sfocare) e lo si dice a Luca. Mai un `transform` sulla barra.
- Galassia: lo stesso contenitore, con il bordo appena rosato come nel mock.

**Se non si fa**: lo storico resta con il selettore «Macro / Kcal» e le linee spezzate, e la barra com'è.

## 118. Le modifiche della palestra si spiegano, il test di forza non si tocca, e la seduta finisce sul suo riepilogo — *fatto il 02/12 (DECISIONI 2026-12-02 (5))*

Viste le catture del 02/12 sul telefono di Luca (il Test di forza, con «Cosa ti consiglio di modificare» e sotto lo squat «Le
zone che hai allenato ieri (colloe polso: palestra (curl alla panca scott, curl su panca inclinata)) sono ancora stanche»):
*«va sempre spiegato in modo chiaro e che faccia capire l'adattività intelligente all'utente il motivo per cui abbassare o
sostituire, inoltre fa sparire o abbassare esercizi nel test di forza e non ha senso, test devono essere standard per avere
metro di paragone. Poi elimina tutti i messaggi per chiedere valutazione di un singolo esercizio dall'esecuzione schede. Dopo
aver terminato una scheda deve rimanere la schermata con recap di tutti i carichi e serie fatte e il commento del coach
automatico, che poi si ritrova uguale in home»*.

**A. Il perché di ogni modifica, detto bene** (`GymPain`, le frasi `session.changes.*` e quelle sotto ogni esercizio).
- La frase di oggi è rotta: «(colloe polso: palestra (curl ...))» - manca uno spazio, le parentesi sono annidate, e dice gli
  esercizi di ieri dentro a una parentesi. Va riscritta da Java in prosa: *quale* zona, *perché* conta (allenata ieri con
  quali esercizi, un dolore a N, un infortunio, i DOMS), e *cosa* si propone e perché quella modifica la protegge
  («Ieri con i curl hai lavorato i polsi: lo squat con bilanciere li carica nella presa, il goblet squat no»).
- La carta in cima («Questi esercizi caricano...») e la carta della Home «Attenzione alla scheda di oggi» dicono anche loro
  la causa, non solo le zone: oggi suonano come un dolore anche quando è la stanchezza di ieri.
- Da verificare con Davide, insieme: con la condizione alta un muscolo allenato ieri vale come un dolore da 5
  (`WeekAdaptation.YESTERDAY_HIGH`), e una palestra di sole braccia fa alleggerire squat e stacco. È la sua regola.
- **Verificato il 02/12: l'anello della condizione NON toglie punti per zona** (`DashboardSummary.readinessAt`: 100 meno il
  costo delle sedute delle ultime 96 ore - al più 80 a seduta, recupero ~1,9 punti l'ora - meno il corpo, al più 30, più il
  dolore). Quattro muscoli allenati ieri e uno solo tolgono lo stesso: conta quanto è costata la seduta. Il tetto «15 in tutto»
  proposto da Luca (*«deve essere considerato solo una volta nella condizione generale»*) è quindi già vero nei fatti, e non va
  aggiunto: un termine nuovo per zona abbasserebbe un numero che leggono le soglie di `WeekAdaptation.equivalent` (35 e 50), e
  conterebbe la stessa stanchezza due volte (l'anello più basso fa pesare di più le stesse zone). Le zone stanche agiscono solo
  sulle sedute: palestra -20% (al più -50% con l'anello sotto 35), altre sedute -20% o salto. **Da rivedere con Davide**: la
  tabella non è monotona - con l'anello sopra 50 una zona di ieri vale 5 (più severo) e sotto 50 vale 3 - e una zona dell'altro
  ieri pesa solo con l'anello sotto 50.
- **La tabella si inverte: condizione alta, meno penalità; condizione bassa, di più** (Luca, 02/12: *«Inverti logica allora,
  condizione alta uguale meno penalizzazione, condizione bassa più penalizzazione»*). In `WeekAdaptation.equivalent`, con le
  fasce di `PainAdaptation.Band` (1-2 niente, 3-5 -20%, 6+ salta o -50%), la proposta è:

  | Anello | Zona allenata ieri | Solo l'altro ieri |
  |---|---|---|
  | 50 e più | **2** - niente: il recupero c'è (oggi 5, -20%) | 1 - niente (come oggi) |
  | 35-49 | **5** - -20% (oggi 3) | 3 - -20% (come oggi) |
  | sotto 35 | 6 - salta / -50% (come oggi) | **3** - -20% (oggi 3 solo sotto 50: invariato) |

  Così un anello a 91 non fa più comparire la carta per i muscoli di ieri, e chi è stanco viene protetto di più. **Davide
  conferma i numeri** prima del push: sono regole di allenamento.
  **E i DOMS del check-up pesano sempre, anche con la condizione alta** (Luca, 02/12: *«io posso avere condizione alta ma
  comunque dolore muscolare, quindi anche la penalizzazione dei DOMS in check-up deve considerarlo»*). In palestra è già così
  (`GymPain.soreNow`: i DOMS sono una causa loro, con il loro numero, fuori dalla tabella). **Ma il controllo del mattino li
  mette fra i muscoli allenati ieri** (`MorningCheck.java:159-160`, `workedYesterday.addAll(sore.parts())`): con la tabella
  invertita, un anello sopra 50 li porterebbe a 2 e la corsa con le gambe indolenzite non cambierebbe. Va separato insieme
  all'inversione: i DOMS entrano in `WeekAdaptation` come una causa loro, con il numero che hanno in palestra
  (`PainAdaptation.Sore`), qualunque sia l'anello. Con la prova: anello 91, DOMS alle gambe, corsa oggi → -20%. Le prove di `WeekAdaptation` (e quelle di `GymPain`,
  `MorningCheck`, `HeavyLegs` che si appoggiano a 5) si aggiornano con la tabella, e la regola si scrive in DECISIONI.
- **Il test di forza oggi non è escluso** da nessuna di queste regole (`GymPain`, `WeekAdaptation`, `MorningCheck`,
  `HeavyLegs`): il punto B va fatto lì.

**B. Il test di forza non si adatta.** Un test è il metro di paragone: niente proposte di togliere, alleggerire o sostituire
sulla scheda del test (`StrengthTestCard`, riconosciuta dal segno di V211), né la carta in cima, né quella della Home. Se un
dolore o un infortunio rende il test un rischio, una frase sola che consiglia di spostarlo, mai un test diverso.

**C. Niente più «Chiedi al coach» durante l'esecuzione.** Via la casella «Chiedi al coach - Come è andato il mio
allenamento...» dalla pagina della seduta in corso, e ogni altro comando che chiede al modello di valutare un esercizio
singolo mentre si esegue. Il coach parla a fine seduta (già così dal 02/11 per gli esercizi; resta questa casella).

**D. Finita la scheda, resta il riepilogo.** «Termina» porta (o lascia) sulla schermata del riepilogo, che resta lì: tutti
gli esercizi con le serie fatte e non fatte e i carichi, e il commento del coach di fine seduta, scritto da solo
(`WorkoutSessionService.summarise`). **Lo stesso commento** è quello che la Home mostra sotto l'ultimo allenamento: oggi la
carta ha «Valuta questo allenamento» (DECISIONI 2026-12-02 (1) e (2)); per una seduta di palestra fatta nell'app il testo
della Home è il riassunto già scritto, senza pagare una seconda chiamata, e il bottone resta per gli altri sport. **Lo paga
l'atleta, come una domanda al coach** (Luca, 02/12: *«Quel commento lo paga l'utente come se fosse una domanda al coach»*):
nella sua spesa, fuori dalla parte automatica (`advice:asked-…` o la corsia delle domande), non nella corsia del servizio.

**Se non si fa**: le modifiche sembrano arbitrarie, il test non si confronta con il precedente, e il commento del coach si
paga due volte o non si vede.

## 119. Gli anelli dei macro un pelo più sottili, e l'onda delle calorie con il loro neon e il loro spessore — *fatto il 02/12 (DECISIONI 2026-12-02 (4))*

Con la carta «Alimentazione» della v1.25.10 (Galassia): *«Un pelo più sottili gli anelli e la serpentina stesso effetto neon e
stesso spessore degli anelli, la riga dritta grigia senza neon»*.
- **Gli anelli dei tre macro** (`fragments/nutrition-card.html`, `macro-rings`) un pelo più sottili: lo spessore del tratto
  scende di poco (circa un punto), lo stesso per i tre; l'alone arancione oltre l'obiettivo resta.
- **L'onda delle calorie effettive** (`.nutrition-progress`, LE BARRE A ONDA in `app.css`) prende **lo stesso spessore
  degli anelli dopo la riduzione** e **lo stesso effetto neon** che hanno gli anelli in Galassia (il `drop-shadow` sul
  `<svg>` degli anelli, sul `::before` dell'onda). Il neon è di Galassia: va nel suo blocco in fondo ad `app.css`, e l'alone di
  Bento resta quello che è (`NoGlowTest`). Lo spessore dell'onda cambia anche la maschera `--wave` (oggi tratto da 3 in un
  pezzo alto 10): la curva resta continua, senza tacche, come dal 02/12 (v4.677).
- **La linea dritta grigia** a destra dell'onda (la pista, `::after`) resta **senza neon**, grigia e sottile com'è.
- Le altre barre a onda (la settimana in Home, il blocco del piano, la riserva del coach) prendono lo stesso spessore se
  la regola è una sola (`TheBarsAreWavesTest`); il neon solo dove gli anelli ce l'hanno, cioè in Galassia.
- Si guarda nei due stili e si mostra la cattura prima del push.

## 13. Promemoria — tutto quello che resta, in una tabella

**Questa sezione sta in fondo e ci resta.** È la prima cosa da leggere aprendo il file e l'ultima
da aggiornare chiudendo una sessione: una riga si cancella da qui quando la sessione è finita, e la
ragione va in `docs/DECISIONI.md`. Il dettaglio di ogni sessione è nella §6, sopra; le voci nuove del 22/09 sono dalla §7 alla §12, quelle del 23/09 sono la §14 e la §16, quella del 24/09 è la §17, quelle del 25/09 dalla §18 alla §23, la §24 del 29/09, la §25, la §26 e la §27 del 30/09.

| | Sessione | Voci | Dipende da | Stato |
|---|---|---|---|---|
| ~~**S1**~~ | ~~L'onboarding, dall'inizio alla fine~~ | tutte e quattro fatte il 22/09, più la barra che sparisce dall'iscrizione | — | **fatta** |
| ~~**S2**~~ | ~~Le fondamenta dei dati~~ | fatte il 22/09. **Resta fuori:** i record Hyrox *calcolati*, che hanno bisogno del tipo sulla gara — quelli dichiarati a mano ci sono | — | **fatta** |
| ~~**SR**~~ | ~~«Storico e record»~~ | fatta il 22/09, fuori dalla numerazione perché chiesta dopo: gruppo nel cassetto, gare e test conclusi, record (calcolati + a mano), infortuni | S2 | **fatta** |
| **S3** | Il piano, senza modello *(la prossima)* | distribuzione dei giorni · ordine variabile o costante · check-up (vista + grafici) | — | da fare |
| **S4** | La seduta strutturata (§3.1) | blocchi impilabili: il collo di bottiglia | — | da fare |
| **S5** | Il coach | legge gli esercizi della scheda (**il carico di ogni esercizio sì, dal 23/09**) · rimescolamento adattivo (§3.3): **il motore c'è dal 23/09**, resta la tabella per gara | S3, S4 | in parte |
| **S6** | Due anelli, non tre | condizione · prestazione (solo livello) · aderenza dentro alla tile che esiste | S1, S2 | da fare |
| ~~**S7**~~ | ~~Contatori beta~~ | fatta con la pagina «App» (§97, lotto 7, V246): contatori senza chi e voce nell'informativa 1.37 | — | **fatta (22/11)** |
| **§7** | La seduta cronometrata | stima (intervallo) · confronto scomposto · riapertura. **Il timer del recupero è fatto** | — | da fare |
| **§8** | Obiettivi da sbloccare | traguardi cumulativi dai dati che ci sono. Il percentile solo su tabelle pubbliche | — | da fare |
| **§9** | Il trend vede la seduta in corso | punto «in corso» nell'andamento del carico. Da decidere: sedute abbandonate, dove vale il filtro, come si disegna | — | da fare |
| ~~**§10**~~ | ~~La maschera con il tonnellaggio~~ | fatta il 25/09: il «kg» piccolo e i filetti fra le colonne | — | **fatta** |
| **§11** | La frase del giorno | elenco o modello, e se guarda i dati deve guardarli tutti | — | da fare |
| **§12** | Il paragone sotto al volume | elenco per fasce (grande quanto serve), mai il modello a runtime. Scelta stabile, paragoni veri, profondita' per fascia | il volume (fatto) | da fare |
| **§14** | Sette temi, per l'applicazione e per le foto condivise | stessi colori, stessa maschera, cambia solo il colore. Una sorgente sola per i due. Da decidere: quali sette, e se Chiaro/Scuro/Retro80 sono tre di loro | — | da fare |
| **§17** | ~~La migrazione a Spring Boot 4 e Spring AI 2~~ | Boot 4.1.1 e Spring AI 2.0.1 (scan S-093) | — | fatta (18/10) |
| **§28** | Piani di allenamento, fase 2 | ~~tutte le settimane scritte alla creazione, il contenuto dei piani senza gara~~ (fatto il 03/10, DECISIONI (33)) (le tappe e le sedute dure di due piani sono nella §31; il passo dell'onboarding nella §29) | — | fatta (03/10) |
| **§33** | Il catalogo degli esercizi e la scheda da PT | free-exercise-db (152 + 17 nostri; le foto della sorgente dal 26/10, in miniatura) in un file del jar, una tabella per le chiavi, la ricerca in memoria; le regole di un PT con le fonti, sport per sport per le discipline dell'app; i nomi in italiano e in inglese, e la ricerca nelle due lingue; Java fa scheletro e candidati, il modello legge le parole e sceglie fra quattro; «Sostituisci»; i nomi scritti a mano collegati; tutte le barre a trattini. Piano in `CATALOGO-ESERCIZI.md`, sette lotti | Davide (selezione, nomi, tabelle) | su `main` (05/10): lotti 0-6 e lo scan; il modello sui nomi liberi e i nomi nella lingua del momento non si fanno (Luca, 05/10); restano due punti dello scan e le revisioni di Davide |
| **§36** | Il dolore e i DOMS che adattano le sedute: lotti 2 e 3 | ~~la palestra esercizio per esercizio, la riga sulla scheda e sulla home (lotto 2); «Come va?», l'infortunio al giorno 7, i DOMS per tutti gli sport (lotto 3)~~, fatti il 06/10. ~~Le revisioni di Davide~~ (le tabelle delle zone, i tagli in chili, gli esercizi senza peso): *«Soglie ok»* il 06/10 | — | fatta (06/10) |
| **§37** | Le schede per tutti gli sport, e il piano fatto di schede | dodici decisioni dell'08/10 (piani che convivono, blocchi semplici, settimana tipo, «Sempre» a finestra mobile, un piano attivo, pausa, gara con scarico, Java scrive le schede, via «Programma una settimana»); sette lotti, L1 le schede per tutti gli sport | Davide per il confronto con i giri e quando una scheda vale come fatta (L5) | L1-L4, L6 e L7 fatti (09/10); L5 in corso |
| **§40** | Gli allenamenti in esecuzione: i moduli dal vivo | il documento funzionale di Luca in sei lotti: corsa/trail/bici col GPS (fatto), ripetute, Hyrox, CrossFit, lo schermo spento, la fusione rivista | Davide, se vuole rivedere le soglie; Luca per l'app nuova | lotti 1 e 1b fatti (10/10), il 2 il 12/10, il 5 il 15/10 (con l'app nuova); il lotto 3, Hyrox, è il prossimo |
| **§41** | Dieci screenshot dai grafici solo con l'abbonamento | oggi dieci per tutti dal «+» dei grafici (in chat cinque); con l'abbonamento vero, chi non ce l'ha torna a cinque | l'abbonamento vero | deciso (13/10), in attesa |
| ~~**§46**~~ | ~~Il recupero in una riga sotto ogni sessione~~ | fatta il 26/10 (V179, DECISIONI 2026-10-26 (15)); resta il `DROP` di `training_plan_blocks.recovery_mode` nel rilascio dopo | — | **fatta (26/10)** |
| **§48** | La scheda palestra in esecuzione: il carico consigliato su un esercizio mai fatto o con un dolore aperto, il passo dallo storico, il riepilogo senza serie, l'icona sbiadita | segnalate da Luca il 29/10 durante una seduta | dopo la settimana adattiva | in lista (29/10) |
| **§49** | L'adattività: un motore solo, e le fusioni e i miglioramenti dello scan | F1 (la chat con il motore di «Riorganizza») e M1 (la seduta saltata si recupera) fatte, M1b in lista; F2 lo scheletro sulla settimana tipo (fatta), F3 «Organizza» (fatta), F4 la settimana in un foglio (fatta), F5 una carta in home (fatta), F6 un disegno solo (fatta), M2-M6 | Davide per l'intensità della vigilia | F1, M1 e F3 fatte (30/10), F4, F2, F5 e F6 (31/10), il resto in lista |
| **§66** | La pagina Tester | un registro degli eventi d'uso senza contenuto e una pagina, solo per un elenco di account, con chi usa l'app, quanto e cosa; un'eccezione alla S7 per il solo pilota | l'informativa e le spunte (§68) | decisa (03/11), da fare |
| **§67** | Il messaggio per i tester | in tre card, una alla volta, con «Accetta e continua», le frecce per rileggere, la spunta finale con data e ora, **prima dell'onboarding** (§67b); la prima versione è sul ramo `messaggio-tester`, fuori da `main` | il via di Luca per spingerlo, e i valori del test | deciso il 04/11, da implementare |
| **§68** | Le spunte di riservatezza e non concorrenza | due spunte al primo accesso, l'accettazione registrata con la versione | i testi da Luca, e un avvocato | decise (03/11), da fare |
| **§69** | Le misure contro chi copia | il marchio registrato, la PEC a se stessi con i materiali, il segreto commerciale protetto, l'accordo con i coach, il tentativo di copia da un avvocato | Luca, e un avvocato | decise (03/11), da fare |
| **§64** | La firma di Android | mancano su GitHub i quattro segreti della chiave (`‹NOME_DI_PRIMA›_KEYSTORE_BASE64`, `‹NOME_DI_PRIMA›_KEYSTORE_PASSWORD`, `‹NOME_DI_PRIMA›_KEY_ALIAS`, `‹NOME_DI_PRIMA›_KEY_PASSWORD`); poi si rilancia il workflow `mobile` | Luca, per i segreti | in lista (04/11) |
| ~~**§70**~~ | ~~Il pallino sul fumetto di Myono quando il coach ha scritto~~ | fatta: ogni messaggio del coach non visto, anche di Java, con il rimbalzo ogni dieci secondi; si spegne aprendo la chat, dove i messaggi nuovi portano «Nuovo» (V207) | — | **fatta (05/11)** |
| **§71** | ~~«La tua settimana tipo»~~, poi il rilascio dopo «Via gli orari» | la pagina degli orari se n'è andata il 13/11 (DECISIONI 2026-11-13 (25)); restano il `DROP` delle colonne delle ore e di `users.never_train_days`; e dal 30/11, senza i giorni da spuntare di «Riorganizza», se tenere `athlete_week_days.trains` (l'alias `POST /orari/giorno` è uscito) | il via di Luca, dopo il deploy `SUCCESS` | superata (13/11), resta il rilascio dopo |
| **§72** | I «?» che restano, e «Modifica» su un piano generato | sessanta frasi da accorciare; cosa vuol dire modificare un piano generato | Luca per la modifica | decisi (04/11), da fare |
| **§73** | Due tavolozze rosa, «Synth chiaro» e «Synth scuro» | `#DE58A7` con l'inchiostro scuro e `#C0416B` con quello bianco, fondo e secondo colore come la rosa | Luca: se logo e saluto seguono l'accento | mock (05/11), in lista |
| ~~**§74**~~ | ~~Il numero di versione conta solo l'ultimo commit~~ | non si corregge: basta che cambi e abbia la cifra dopo il punto (Luca, 05/11) | — | chiusa (05/11) |
| ~~**§75**~~ | ~~Le notifiche del telefono per i messaggi del coach~~ | spostata nel §101 (23/11) | — | spostata |
| **§79** | Il coach scrive schede per Hyrox e CrossFit | i formati degli esempi di Luca (a tempo, AMRAP, EMOM, a giri, a scalare), Java imposta e il modello sceglie dal catalogo | durate e volumi per livello: li sceglie Claude, Luca li rivede (07/11) | approvata (07/11), da fare |
| **§80** | Ogni proposta di modifica in Home e in chat | lo specchio di ogni proposta dall'altra parte, applicabile dalle due; un dolore da solo propone; la regola 8e solo quando c'è | — | decisa (07/11), da fare |
| ~~**§81**~~ | ~~La proposta del piano come calendario del mese~~ | «Ti va bene?», i mesi del piano, «Sì» o «No, cambio qualcosa» con le parole | — | **fatta (07/11)**, v1.9.5 |
| **§82** | Salute letta anche ad app chiusa | iPhone: la consegna in sottofondo di HealthKit; Android: un lavoro ogni quindici minuti; un gettone del dispositivo e un consenso nuovo. Garmin diretto scartato (le API non ci sono più) | Luca | per Luca (07/11) |
| **§83** | Le letture della Home la domenica | il 15/11 quattro tolte (68 → 64), il 20/11 check-up e settimane (64 → 60, tetto a 60); il 23/12, con Vetro per tutti, DOMS, dolori e infortuni una volta sola e tetto a 62; il 27/12 le date segnate una volta sola, tetto a 61; resta da decidere la lettura per riga delle ultime sessioni | Luca, per la lettura per riga | in lista |
| **§84** | Ogni richiesta della Home anche in chat | fatti peso e settimana; restano check-up, dolori, gara, test, piano, benvenuto, profilo, obiettivi, gambe pesanti, testo cambiato | — | in corso (08/11) |
| **§85** | Togliere la colonna `users.notes_tidied_at` | il riordino di notte è tolto l'08/12; la colonna nel rilascio dopo, con una migrazione | niente | da fare (08/12) |
| **§86** | Niente più ricaricamenti | fatto il nero fra due pagine; restano i moduli di Home, Calendario e Chat, poi le altre pagine una alla volta | — | in corso (08/11) |
| **§87** | Una regola fissa per una disciplina in un giorno | «la domenica mai palestra» in «Organizza», per tutte le settimane | il mock, poi Luca | mock prima (08/11) |
| **§88** | La frase del mattino | le cinquanta frasi di `FRASI-DEL-MATTINO.md`, una al giorno, nella notifica (dopo la §75) o sulla Home; le «estratto» da controllare sulla fonte, la 43 a Davide | Luca: dove e come gira | in lista (09/11) |
| **§89** | Il bundle id a Myono | ~~l'app nuova `app.myono.mobile`, i segreti `MYONO_*`, l'unione e la build~~ (23/11); ~~la pulizia del nome di prima su GitHub, Railway, Cloudflare, Aruba e Apple~~ (23/11; l'App ID vecchio Apple non lo lascia cancellare); restano gli store | Luca: gli account degli store | fatto (23/11), restano gli store |
| **§95** | Cloudflare davanti e l'app nuova, in un passaggio unico | zona, regole, reindirizzamento e Turnstile su Cloudflare fatti (21/11); la porta su main con il segreto su Railway, l'informativa 1.34; restano i nameserver, `www` e `myono.it` arancioni dopo il certificato, il DNSSEC, Turnstile nelle pagine, l'app nuova e la pulizia della build 55 | Luca: i nameserver su Aruba | in corso (21/11) |
| **§96** | Il resto del lotto B | ~~il disco sulle altre foto, il conto in misura, i 429 e 503 che si vedono~~ fatti il 15/11; ~~il rifiuto acceso~~ fatto il 22/11, con i tetti di prima | — | fatto (22/11) |
| **§97** | I piani nell'app | ~~il Premium nel codice~~, ~~i tetti per piano~~ (con le 3 foto al mese del Gratuito), ~~il Gratuito senza AI automatica~~, ~~la prova di 14 giorni~~ (lotto 3; resta cosa vede quando finisce), ~~la riorganizzazione per piano~~ e ~~le funzioni per piano~~ (lotto 6), ~~il tetto di spesa al mese~~, ~~l'avviso e il blocco visibile, «I piani»~~ (lotto 5, 22/11), ~~la pagina «Utenti»~~ e ~~la pagina «App»~~ (lotti 2 e 7, 22/11) | i pagamenti veri | in corso (22/11): lotti 2, 3, 4, 5, 6 e 7 fatti |
| **§98** | Gli avvisi come in Fedelix | Sentry per gli errori del server (senza dati personali, informativa nuova), Healthchecks.io per le cose che si fermano in silenzio, UptimeRobot per il sito da fuori, le notifiche di Railway | gli account e le chiavi su Railway, l'ok all'informativa | in lista (22/11) |
| ~~**§99**~~ | ~~I grafici: periodi, medie, fasce e il dito~~ | fatti i due lotti il 22/11: il peso e il check-up con periodi e medie, il dito su tutti i grafici | — | **fatta (22/11)** |
| **§100** | Le app sugli store | l'AAB sulla Play Console, la spedizione a mano agli store, la regola delle app vecchie | l'account della Play Console | in lista (22/11) |
| **§101** | Le notifiche push su iPhone e Android | il pezzo nativo del permesso e del gettone, la tabella dei telefoni, l'invio APNs e FCM, il giro dei messaggi del coach nel fuso di ognuno, una build nuova | Luca: chiave APNs, progetto Firebase, informativa, quali motivi e le ore di silenzio; i minuti di Actions | in lista (23/11) |
| **§102** | Gli allenamenti sugli orologi | Garmin (Training API) e Apple Watch (WorkoutKit) prima, senza app per l'orologio; poi Suunto; per ultima un'app Apple Watch nostra per palestra e misti | il §101; Luca: i programmi Garmin e Suunto, l'informativa, i minuti di Actions | in lista (23/11) |
| **§103** | La build iPhone con Xcode 27 | il passo «Use Xcode 26» del workflow `mobile` e la sua prova a Xcode 27, poi una build su TestFlight, entro aprile 2027 (avviso ITMS-90725 del 23/11) | GitHub con Xcode 27 sulle macchine macOS | in lista (23/11) |
| **§104** | I nomi di classe per esteso | sostituirli con gli import, a lotti per cartella, senza cambiare quello che il codice fa: circa 3.100 righe in 377 file del codice e 4.100 in 716 delle prove; in fondo una prova che li rifiuta | nessun ramo aperto sulla cartella del lotto | in lista (25/11) |
| **§107** | I piani e le foto | via il Premium; Pro 25 domande, 15 foto al giorno, 2,50 €; Gratuito 3 foto a settimana, 0,30 €; prova del Pro; contatore che riparte al cambio di piano; letture fallite che non contano; foto usabili tutte subito; un caricamento solo per referti e analisi; messaggi veri; la landing | i pagamenti, per la prova con la carta | deciso (23/11); fatti i punti 1-9 (24/11), resta il 10 (il fusibile) |
| **§108** | Il catalogo degli allenamenti di Hyrox, CrossFit e OCR | fatti i lotti 1, 2 e 4 (24/11): il file, ventuno allenamenti di Hyrox e sedici di CrossFit in tre versioni, il blocco che nomina un esercizio (V251), i modelli di «Nuovo circuito», e le sedute del piano dal catalogo con la loro scheda (V252). Resta l'OCR | Davide: i chili di gara (Open), «leggero» e «pesante», la rilettura del CrossFit, lo scarico; Luca e Davide: l'Hyrox con esercizi che non sono stazioni; Luca: il luogo dell'atleta | lotti 1, 2 e 4 fatti (il 2 da rileggere), 3 in lista |
| **§109** | I limiti dell'AI in dollari, e una barra di consumo per tutti | fatto il 28/11: un tetto solo in dollari (contatori per azione e tetto in token del giorno spenti), il Gratuito a sola spesa, i freni contro i picchi, la barra della settimana nel menu e le barre di ogni atleta nella pagina «Utenti» con «Come funzionano i limiti» | — | fatto |
| **§110** | Il testo dei piani senza numeri (landing e «Piani») | scritto il 28/11 senza numeri di domande e di foto, perché il limite è la spesa | Davide: approvare il testo, o volere le stime | aspetta Davide |
| **§111** | I commenti della Home: riscrivere solo il riquadro toccato, e il 25% | dall'analisi di Davide del 28/11: un riquadro riscritto solo per i fatti che legge; alzare la parte automatica | la query dei costi della settimana del 3/12; Luca per il 25% | in lista (28/11) |
| **§112** | Schede di palestra: l'intensità (RIR) e quello che Davide deve rileggere | dal 28/11 le schede le progetta il modello con le regole di Davide come contesto; restano l'intensità per esercizio (lotto 2, con una migrazione), la rilettura di `GymRules.TEXT`, un campione di schede vere dopo il rilascio, la riscrittura di un testo trattenuto; la progressione non si tocca | Davide: `GymRules.TEXT`, la dose per gli sport di resistenza (3-4×5 al posto di 3×8) e la regola dai 60 anni; il rilascio, per il campione | in lista (28/11) |
| **§113** | Ottimizzare le sincronizzazioni | i dati da fuori senza aprire l'app: HealthKit in sottofondo su iPhone, un lavoro periodico su Android, la notifica con il §101, Garmin diretto se Garmin ci accetta | il conto di GitHub Actions, il programma partner di Garmin | in lista (29/11) |
| **§114** | «Nuovo piano»: prima le schede di Myono, poi i mesi | la specifica è in `SCHEDE-PRIMA-DEL-PIANO.md`: schede scritte in sottofondo e modificabili prima dei mesi, «Sì» senza modello, tre difetti trovati, sei lotti | la lettura di Luca; le sei decisioni sono prese (29/11) | **specifica scritta il 29/11, da approvare; il lotto 1 è fatto (29/11)** |
| **§115** | Il dolore calibrato | un dolore senza risposta scende in 3 giorni e si chiude in 7; in palestra da 6 escono solo i pesanti e il carico assiale, da 3 a 5 il 20%; un infortunio limita per i giorni della sua natura (7-90, dal giorno dell'infortunio); le cautele una volta; i DOMS una voce loro che scende di un punto al giorno (1-2 niente, 3-4 il 5%, 5 il 10%); la condizione con cui si convive | il caso vero di Roberto; Davide sulla tabella degli infortuni | fatto (30/11): restano i bottoni dei DOMS in chat e il comando «ci convivo» sulla pagina degli infortuni |
| **§125** | «Piano» dice che la settimana è vuota quando non lo è | niente: la frase guarda anche le sedute e le date della settimana | nessuno | chiusa (DECISIONI 2026-12-24 (14)) |
| **§126** | La sagoma in 3D, che si gira col dito | niente: fatta il 23/12 e tolta il 24/12 (Luca: *«fa schifo»*), al suo posto la sagoma anatomica | nessuno | chiusa (DECISIONI 2026-12-24 (8)) |
| **§91** | La CI come in Fedelix, il resto | la protezione di `main` su GitHub (GitHub Pro); il ramo `develop` con l'ambiente di test | il conto di GitHub Actions; GitHub Pro | controlli e SpotBugs bloccante fatti (13/11), il resto in lista |
| ~~**§50**~~ | Niente grassetto fuori dai titoli | fatta: i titoli a 500, tutto il resto a 400 (`NothingIsBoldButTitlesTest`) | — | fatta il 31/10 |
| **§51** | Alleggerire il codice senza cambiare quello che fa | il CSS diviso e potato, le quattro classi più grandi spezzate, l'archivio delle decisioni | nessuno | deciso il 31/10, in lista |
| **§52** | Rifinitura motore Ada | il banco delle settimane di Davide, gli errori dell'uso dentro il banco, il motore dove sbaglia, il criterio di uscita | Luca per gli errori e il criterio; Davide per le settimane | deciso il 31/10, in lista: condizione per l'uscita |
| **§53** | La scheda in esecuzione: la percentuale fatta, e il recupero più grande | la percentuale nella testata della seduta, e il recupero più grande in vista | — | in lista (27/10) |
| **§54** | Il coach fa tutto quello che può fare l'atleta | fatti il 04/11 i primi cinque strumenti (infortunio guarito, dolore passato, nota riscritta, risultato di una gara, pesata), i tre difetti e il secondo giro (data, seduta, piano, allenamento scritto, esercizi di una scheda); restano l'elenco intero dei gesti contro gli strumenti e la prova che lo tiene | cosa resta solo a mano: deciso il 04/11; togliere una data dalla chat: da decidere | dieci strumenti fatti (04/11), il resto in lista |
| **§55** | I piani multidisciplinari | fatta: il modulo (dal 01/11 il «+» sotto «Quale sport» e i giorni con le pastiglie, DECISIONI 2026-11-01 (2)), l'incastro (`MixedWeeks`), il perché; dal 31/10 la palestra divisa gambe/busto e i pesi dalla letteratura (DECISIONI 2026-10-31 (10)) | Davide può rivederli | fatta il 31/10 |
| ~~**§56**~~ | Una nota per ogni dolore | fatta: una nota per zona e lato, la chiusura di una sola proposta dal coach, le note di prima divise | — | chiuso il 13/11 |
| **§57** | L'andamento delle schede a blocchi | passi e tempi di corsa e nuoto contro il previsto, una riga per il coach come per la palestra | — | in lista (31/10) |
| ~~**§58**~~ | I riquadri della home leggono la scheda del giorno | fatta: lo stesso blocco della chat nel prompt dei riquadri, nell'impronta e nella chiave della cache | — | fatta il 13/11 |
| **§59** | Le rifiniture dell'ingresso | le righe del telefono per sistema (dentro all'app solo la sua), il benvenuto unito a «Tu» | — | superata (28/12) |
| ~~**§60**~~ | I piani leggono il livello nuovo | fatta: nuoto dal passo sui 100 m, Hyrox dal tempo, CrossFit e OCR dal livello: costanti in `PlanWriter` | Davide: conferma i numeri | fatta il 24/11 |
| **§61** | ~~La CI di GitHub non parte~~ | ripartita: verde su ogni commit di `main` dal 01/11 | — | risolta |
| **§64** | Il workflow `mobile` per l'app nuova | iPhone su TestFlight il 02/11 (build 55); la build nuova (il permesso delle Foto, 16/11) aspetta il rinnovo dei minuti di Actions; Android aspetta i segreti della firma su GitHub | Luca: il rinnovo dei minuti, i segreti Android | in lista (16/11) |
| **§65** | Il piano usa le schede dell'atleta e le sedute a mano | fatti il 02/11: le sedute a mano contate, i recuperi sulla griglia, «Uso le mie» con la rotazione A/B, le schede che mancano scritte da Myono, una strada sola; il 03/11 le righe del piano che aprono la scheda e i chili dell'ultima volta nelle schede di Myono, lo scarico messo dal tracker e la forma che manca nelle schede di Myono, la creazione guidata che va nel piano dell'atleta e i chili anche nella sua scheda sola. Resta: Hyrox e le gare (passo 5) | Luca: il campo del recupero (proporre o rifiutare), se potare `SchedulePlanService.create`; Davide: le soglie della forma, le famiglie delle schede che completano, i chili dell'ultima volta, `TRAINING` come palestra | passi 0-4, R, F fatti (02/11), il resto del 4 e lo scarico nel tracker (03/11); il 5 in lista |
| **§63** | La barra in stile Instagram | la pastiglia scura, la pagina su una pastiglia nel colore di dettaglio: sul ramo `barra-instagram` | Luca: quando riprovarla | messa da parte (02/11) |
| ~~**§62**~~ | ~~La barra con «Azioni»~~ | il «+» al centro apre una seconda barra: pasto, microfono, allenamento (con «Aggiungi una gara o un evento»); le due icone in SVG | — | **fatta (02/11)** |
| ~~**§44**~~ | ~~I valori di produzione nel file, non su Railway~~ | fatta: tetti e interruttori fissi in `application-prod.properties`, su Railway solo chiavi, database ed email; le otto variabili spostate tolte da Luca la sera stessa | — | **fatta (23/10)** |
| **§39** | Il multisport del `.FIT` di Garmin, letto tutto | oggi si legge solo la prima frazione: un Hyrox in multisport arriva come cinque minuti di corsa e non si unisce alla scheda. Da provare su un file vero | — | in lista |
| **§38** | Le analisi: caricarle, tenerle a storico, vederne l'andamento | proposta di Davide (09/10): referto in PDF o in foto, i valori a storico con un grafico per valore. Dati sulla salute: consenso, file buttato, niente diagnosi | Luca (tenere il file?), Davide (quali valori) | in lista (09/10) |
| **§35** | Le altre foto come il pasto e la chat | ~~dieta del nutrizionista, scheda da importare, profilo e ingresso: con HTMX, «Sto inviando la foto…» e la frase se la foto non arriva~~, fatta il 06/10 (DECISIONI (19)) | — | fatta (06/10) |
| **§34** | ~~Accendere il ragionamento di gpt-6-luna (`medium`)~~ | fatta: la Responses API con un client nostro, per ogni chiamata da 400 token in su | la spesa dei primi giorni | fatta (16/10) |
| **§32** | Tutto quello che resta aperto dopo il 03/10 | le regole del generatore da far rivedere, il rientro che non sa da quale infortunio, «Wait for CI» (un commit rosso in produzione il 03/10), i rami remoti da cancellare, il tetto delle foto da guardare nel registro; e i rimandi alle voci che c'erano già | Davide, Luca | in lista (03/10) |
| **§31** | Piani: le tappe, e le sedute dure di due piani | una gara dentro un piano alleggerisce i giorni prima e dopo; due sedute dure di due piani diversi non cadono in giorni attaccati. Proposte di Claude scritte | Davide (le regole) | in lista (03/10) |
| **§29** | L'onboarding | ~~«La tua settimana tipo»~~ e ~~«Vuoi partire con un piano?»~~ fatti il 31/10 nell'ingresso rifatto; restano «Che atleta sei» a più scelte (nel profilo) e il passo in due caselle | il via di Luca | in lista (03/10), in parte fatta (31/10) |
| **§18** | La documentazione funzionale e tecnica, a 360 gradi | flussi, modello e finestre di contesto, conservazione, sicurezza, costi, GDPR; con esempi facili, aggiornata a ogni commit | il resto a posto | in lista (25/09) |
| **§19** | Il contesto del coach: ritratto dell'atleta e prova di qualità | un ritratto compresso riscritto a settimana (passo 4); trenta situazioni vere sul modello prima di ogni cambio del prompt (passo 5) | una settimana di numeri della cache (V117) | in lista (25/09) |
| **§20** | La sezione «Analitica» | una pagina per le tendenze lunghe: passi, sonno, peso, carico, sui dodici mesi che si tengono. Da decidere: cosa mostra, per chi, e se il coach la legge | — | in lista (25/09) |
| **§21** | Gli orari consigliati degli allenamenti | le regole di Davide (25/09): 6 ore fra corsa e palestra, il lungo in una finestra libera, 8 ore dopo un turno di notte, nessuna seduta dura che finisca dopo le 22. Strada A (avvisi dove l'ora c'è) o B (orari e turni dell'atleta) | — | in lista (25/09) |
| **§22** | I grafici dal telefono: Apple Salute e Health Connect | il telefono manda anche le serie secondo per secondo (battito, potenza, cadenza; il passo con un permesso nuovo), non solo le medie. **Il battito il 05/12, il resto il 13/12** (`readWorkoutSeries`): passo, cadenza, potenza, dinamica di corsa, quota dal percorso e pendenza. Resta la quota su Android (libreria 1.2) | una versione nuova dell'app | fatto (13/12), tranne la quota su Android |
| **§23** | L'applicazione più da telefono (il mock completo, dalla proposta C) | pagine che mostrano e fogli dal basso che modificano, a passi; titolo grande e una riga; elenchi a righe; un'azione principale sopra la barra. Una pagina alla volta: **la C è fatta (25/09), la home, l'agenda, le schede (4a), il tracker (4b), lo storico con le attività (5), corpo e cibo (6) e check-up e coach (7) anche (26/09), il 7 corretto dopo le verifiche il 27/09 e su `main` (Luca, 27/09); storico e record (8) e account (9) su `main` e in produzione dal 27/09; l'ingresso (10) sul ramo, corretto dopo le verifiche il 02/10, su `main` quando lo dice Luca**. Da decidere: il menu; quello che i mock 01, 03, 06-13 e 26 propongono e le pagine non fanno; e le voci rimaste dai tagli (§23) | — | in corso (25/09) |
| **§25** | **⚠ LA SEDUTA DI DOMANI, ADATTATA** | **la piramide di priorità nel codice, con le soglie di Davide e i dati che ci sono; il modello scrive solo il messaggio; una proposta da accettare, mai una modifica da sola. Dal prompt proposto da Luca il 30/09** | **le soglie di Davide** | **in lista (30/09), in evidenza** |
| **§26** | **⚠ IL MASTER PLAN** | **priorità degli obiettivi scelta dall'atleta; griglia degli orari a fasce di due ore (allenamento e lavoro, giorno e notte); settimana tipo ripetuta o turni settimana per settimana; ogni modifica valutata dal coach; il calendario lo scrive il server, il modello spiega e propone. Assorbe §21 e §25. La pagina degli orari è fatta (30/09)** | **le regole di Davide** | **in corso (30/09), in evidenza** |
| **§27** | L'impronta del contenuto per le immagini | `/img/**` fra i percorsi versionati, da verificare con l'applicazione avviata; oggi un'immagine che cambia, cambia nome | — | in lista (30/09) |
| ~~**§30**~~ | ~~Il contesto del coach: finestre vere, abitudini derivate, meno token~~ | fatta il 03/10 (DECISIONI 2026-10-03 (25)-(28)); restano le soglie della correlazione (Davide), i quattro default da confermare (Luca), la misura dopo una settimana, il `controllo-ui` della pagina della memoria | — | **fatta (03/10)** |

E fuori da ogni sessione, ferme per una ragione che non è il codice:

| | Voce | Perché è ferma | Si sblocca quando |
|---|---|---|---|
| **13.1** | Maschere con miglioramento AI | abbonamenti segnaposto + trattamento nuovo di una foto | l'abbonamento è reale **e** l'informativa copre l'invio al fornitore |
| **13.2** | Mappa del percorso GPS | le coordinate non si salvano affatto; è il dato più sensibile dell'app | qualcuno decide che vale conservazione, consenso e informativa |
| **§16** | Chiudere lo scan di produzione, poi rifarlo *(memo per Luca)* | tutte le voci aperte di `docs/lavoro/SCAN-PRODUZIONE.md`, a lotti; poi il giro 2 da capo. I numeri aggiornati sono nella §16 | le voci medie nell'ordine scelto da Luca; S-006 con una settimana di dati dopo il 24/09 | da fare |
| **13.3** | I file `.FIT` | si buttano appena importati: niente volume, niente traccia GPS conservata | **fatto** (23/09) |
| **13.4** | La lettura degli esercizi chiesta da una pagina, una volta ogni mezz'ora | **in sospeso per Davide** (23/09): vedi §13.4 | Davide decide se accorciarla |
| **13.5** | Tre margini del modello calorico (scan S-080) | **fatto** (25/09), confine alle 04:00 compreso | — |
| **13.6** | Obiettivo calorico scritto a mano e macro (scan S-078) | **fatto** (25/09) | — |
| **13.7** | Controllare ogni tanto quanto costa aprire la home (scan S-042) | **promemoria** (23/09): vedi §13.7 | a ogni crescita degli atleti, e quando la soglia va rossa |
| **13.8** | Un'email a noi quando le chiamate al modello arrivano all'80% (scan S-007) | **da fare** (23/09): vedi §13.8 | l'account del fornitore email e il DNS di `myono.it` (era il dominio di prima; la casella di prima si chiude, 12/11) |
| **13.9** | Chiudere l'accesso pubblico al database (scan S-003) | **rimandato** (23/09): vedi §13.9 | una decisione di Luca |
| **13.10** | Un secondo controllo delle risposte, fatto dal modello | **fatto** (25/09): vedi §13.10 | — |
| **13.11** | «L'ho fatta un altro giorno», un giorno già passato | **in sospeso per Davide** (24/09): vedi §13.11 | Davide decide se chiude la seduta |
| **13.12** | Dove finisce il consiglio generico sul cibo | **deciso da Davide e fatto** (25/09); **cambiato da Luca il 02/10**: calorie e macro sì, ricette e cibi no (DECISIONI 2026-10-02 (3)) | Davide va avvisato |
| **13.13** | Conferma dell'email prima di entrare | **in lista** (25/09): vedi §13.13 | un fornitore email (lo stesso della §13.8) e la decisione sull'attivazione a mano |
| **13.14** | Il passo del Totale dei lap, con lap senza distanza | **in lista** (25/09): vedi §13.14 | — |
| **13.15** | Il monitor dei pasti toglie le attive di tutta la giornata, dal telefono | **deciso da Luca e fatto** (20/10), obiettivo fisso: vedi §13.15 | Davide va avvisato |
| **13.16** | Le calorie di un allenamento da Health Connect sono le sole attive | **fatto** (20/10): vedi §13.16 | — |
| **§23, taglio 7** | **Due decisioni di Luca**: il doppio tocco senza script che paga due volte (una domanda, una nota, una lettura della foto), e quanto vale oggi su Railway il tetto delle chiamate di tutta la piattaforma (2000 nel codice, 1000 messo il 23/09) | **in lista** (26/09), **da dire a Luca**: vedi §23, «In lista dopo i difetti del check-up e del coach (7)» | — |
| **§23, taglio 8** | **Tre query in lettura per Luca**: quanti record sono scritti due volte (D9, e l'indice unico che li eviterebbe), quanti record di nuoto il «+» ha salvato come 0,15 m prima del 27/09, e quanti risultati di oltre 24 ore bloccano il salvataggio del loro foglio | **in lista** (27/09), **da dire a Luca**: vedi §23, «In lista dopo i difetti dello storico e dei record» e «… dopo le verifiche» | Luca le fa girare, e decide se e come correggere |
| **§23, taglio 10** | **Le query in lettura dei valori ×10** salvati dalla configurazione prima della correzione («39,5» kg come 395, «12,5» km come 125, un peso target fino a 39,9 come 399), in `OPERAZIONI.md` §1.1 | **in lista** (27/09), **da dire a Luca**: vedi §23, «In lista dopo i difetti dell'ingresso» | Luca le fa girare, e decide se correggere a mano o chiederlo all'atleta (la soglia dei km con Davide, nella query 100 come esempio). E un passo a mano che resta: chi attiva un account scrive all'atleta, perché la pagina glielo promette (T10-D16, `OPERAZIONI.md` §1.1) |

### Le due voci ferme, per esteso

Non sono state dimenticate e non sono state scartate, e stanno qui sotto e non in mezzo al piano
perché una voce ferma in mezzo a un piano di lavoro viene letta come "prossima" ogni volta che
qualcuno riapre il file.

Nessuna delle due va aperta come sessione finché la sua condizione non cambia. **Una sessione che
finisce in "non si può" costa quanto una che consegna.**

### 13.1 Maschere per la condivisione, con miglioramento AI — *bloccato*

**Cosa sarebbe.** Le maschere da condividere esistono; l'aggiunta è un miglioramento
dell'immagine fatto dal modello, offerto come funzione Pro.

**Perché è ferma, e non dipende da noi.** Due cose, tutte e due fuori dal codice:

- *«Payments and subscriptions are placeholders. They must not be presented as working»* — è una
  regola scritta del progetto. Finché l'abbonamento non esiste davvero, una leva Pro non si può
  usare come leva di conversione: sarebbe una funzione presentata come disponibile quando non lo è.
- Mandare la foto di un atleta a un fornitore terzo è un **trattamento nuovo**: serve un consenso
  esplicito e separato, una voce nell'informativa, e la foto deve restare «letta e buttata» come
  ogni altra qui dentro. È un secondo fornitore, quindi anche un **secondo tetto di spesa**, non
  lo stesso.

**Si sblocca quando:** l'abbonamento è reale *e* l'informativa copre l'invio dell'immagine a quel
fornitore. Prima di allora, niente codice.

### 13.3 I file `.FIT` — *deciso il 23/09: si buttano dopo l'importazione, FATTO*

**Deciso così**: *«una volta che l'abbiamo letto perché non scartare?»* e *«cancella fit tanto non
saranno molto usati»*. Scelta la via 1 delle tre che questa voce elencava: il file si cancella appena
il suo lavoro d'importazione arriva a uno stato finale, completato o fallito, e mai prima di un nuovo
tentativo (`FitImportService.forgetTheFile`). Niente volume, niente disco che cresce, e la traccia GPS
non resta da nessuna parte.

**Cosa si è scelto di perdere**, scritto perché non sembri una dimenticanza: rileggere i file già
caricati è impossibile per sempre. Non si potranno correggere dai file le sedute di palestra salvate
come «allenamento» prima di S-071, e il *pace drop* della §3.4 potrà usare solo i campioni nel
database, finché ci sono: tredici mesi, e la pagina dell'attività scrive la data sotto ai grafici.

**Il caso che resta**: un lavoro interrotto da un riavvio e segnato fallito dal watchdog non passa da
`forgetTheFile`; su Railway il riavvio porta via il disco, quindi non resta niente. Se un giorno ci
fosse un volume, quel file resterebbe fino alla cancellazione dell'account.

### 13.4 La mezz'ora della lettura degli esercizi — *in sospeso per Davide*

**Cos'è.** Ogni esercizio di una scheda viene «letto» dal modello una volta, per sapere cosa carica
(serve all'avviso delle gambe pesanti prima delle ripetute). Le schede salvate si leggono subito. Quando
invece una pagina trova esercizi mai letti - schede scritte prima di V107, o una lettura fallita - chiede
la lettura in background **al massimo una volta ogni mezz'ora per atleta** (`ExerciseReader.askedFromAPage`).

**Perché c'è.** Ogni lettura è una chiamata al modello. Senza il freno, ogni apertura della home o della
scheda con un esercizio che il modello non riesce a classificare ripartirebbe da capo.

**La domanda.** Se mezz'ora è troppo: nel frattempo l'avviso delle gambe pesanti non vede quegli
esercizi. Lasciata in sospeso il 23/09 perché la decide Davide. **Se non si decide** resta com'è, che è
la scelta prudente sul conto.

### 13.5 Tre margini del modello calorico (scan S-080) — *fatto il 25/09*

**Cos'era.** Una seduta dimenticata aperta 14 ore scriveva «Calorie totali 1475»; una scritta dopo in
tre minuti valeva 78 kcal invece di circa 236; fra le 00:00 e le 03:00 il monitor metteva i pasti di
un giorno contro l'allenamento di un altro.

**Come è andata.** Davide ha deciso il 25/09, e la regola è in `docs/DECISIONI.md`, sezione
«2026-09-25 (14)»: la seduta si chiude da sola due ore dopo l'ultima serie spuntata, e senza serie
spuntate si cancella; per una seduta scritta dopo l'atleta scrive la durata; pasti e allenamento
contano dallo stesso confine.

**E l'ora.** Davide ha proposto che la giornata alimentare finisca alle **04:00** e non alle 03:00, e
Luca l'ha confermato lo stesso giorno: fatto (`docs/DECISIONI.md`, «2026-09-25 (16)»).

### 13.6 Obiettivo calorico scritto a mano: carboidrati e grassi (scan S-078) — *fatto il 25/09*

**Cos'era.** Chi scriveva a mano l'obiettivo di calorie cambiava solo quel numero, e le tre barre
sommavano 2744 kcal sotto un obiettivo di 2000.

**Come è andata.** Davide ha deciso il 25/09, e la regola è in `docs/DECISIONI.md`, sezione
«2026-09-25 (13)»: proteine stimate, il resto diviso come nella stima, soglie di 3 g/kg e 0,8 g/kg,
calorie che seguono i macro, un avviso oltre 100 kcal di differenza.

**E le soglie sulla stima.** Davide ha risposto lo stesso giorno: *«le formule devono essere standard
per tutti»*. Valgono anche sulla stima automatica, e le sue calorie seguono i macro.

### 13.7 Controllare ogni tanto quanto costa aprire la home (scan S-042) — *promemoria*

**Cos'è.** La home è la pagina più aperta, e ogni blocco nuovo aggiunge letture al database. Il
23/09 è stata misurata per la prima volta su PostgreSQL vero: **64 query alla prima apertura, 53 alle
successive**, con un atleta che ha cinque allenamenti recenti (`TheHomeCountsItsQueriesIT`, che
stampa `S-042 home statements: first=… second=…` nel log della CI). Il 25/09 note e infortuni si
leggono una volta per pagina e non una per riquadro, e la carta della nutrizione legge l'account una
volta sola: **54 e 44** sul banco. La prova va rossa sopra **44**.

**Il tempo in produzione, per confronto** (Railway, `GET /dashboard` con risposta 200, settimana
16-23/09): **mediana 320-500 ms**, il 10% più lento **0,55-1,4 s**, e le punte (p99) fino a 2,7 s.
È il tempo di tutta la pagina - query, costruzione, rete fra app e database - non delle sole query.
Si rilegge dallo stesso strumento di Railway (tempi di risposta HTTP per percorso), e il confronto va
fatto su questa riga.

**Quando guardarla.**
- quando la prova va rossa: un blocco nuovo ha superato la soglia, e si decide se togliere query o
  alzarla dicendo perché;
- quando gli atleti attivi passano da una decina a qualche decina, e poi a qualche centinaio;
- quando la mediana della home, nei tempi di risposta di Railway, supera stabilmente i 500 ms, o il
  10% più lento supera i 1,5 s.

**Cosa fare, in quest'ordine** (discusso il 23/09):
1. **Il profilo letto una volta per richiesta** e passato ai blocchi, invece che riletto da ogni
   servizio (lo scan contava fino a 28 letture di `users`; il fuso è già in cache per un minuto).
2. **Le query per riga raccolte in una** (`WHERE id IN (...)`): oggi una per ogni allenamento non
   valutato e per ogni seduta dell'app negli ultimi due giorni.
3. **Qualche transazione, una per blocco della home**, non 33 e non una sola: ognuna breve e di sola
   lettura, e fuori da tutte ogni chiamata di rete, perché una connessione ferma ad aspettare esaurisce
   il pool (10 connessioni).
4. Prima di 1-3, se serve sapere quali query pesano: far stampare alla prova il dettaglio per tipo.

**Cosa non fare:** una cache sull'intera home - cambia a ogni pasto, peso e allenamento, e mostrerebbe
dati vecchi o chiederebbe un'invalidazione che prima o poi si dimentica un caso.

**Se non si fa.** Con dieci atleti niente: 53 letture su indici sono qualche decina di millisecondi.
Con centinaia che aprono la home più volte al giorno è il carico principale del database, e la soglia
è l'unica cosa che lo tiene fermo.

### 13.8 Un'email a noi quando le chiamate al modello arrivano all'80% (scan S-007) — *da fare*

**Cos'è.** Il tetto giornaliero delle chiamate al modello per tutta la piattaforma è
`app.ai.daily-platform-call-cap`: 1000 in produzione dal 23/09 (S-007), confermato da Luca il 23/10 e scritto da quel
giorno in `application-prod.properties` (§44); 2000 fuori produzione. Al 100% il coach risponde «riprova più tardi» a tutti gli atleti, e
oggi nessuno lo sa finché qualcuno non se ne lamenta. L'avviso è **per noi sviluppatori, mai per
l'atleta**: l'atleta al tetto legge il solito messaggio, e il tetto della piattaforma non è affar suo.
Con dieci atleti all'80% non si arriva a meno di un difetto - un ciclo che chiama il modello - ed è
esattamente il caso in cui l'avviso serve.

**Com'è pensato** (discusso il 23/09, *«possibile mandare un email a noi sviluppatori?»*):
1. **Una riga nel log** `WARN AI platform usage at 80%: 812 of 1000 in 24h`, una volta per finestra:
   è lo storico, e resta anche se l'email non parte.
2. **Un'email** a una lista di indirizzi, al primo superamento dell'80% nelle 24 ore e di nuovo al
   100%: una per soglia, non una per chiamata; un riavvio può al massimo mandarne una seconda.
   Solo numeri - nessun nome, email o id di atleta - e la riga da cercare nei log.
3. **Via un servizio email HTTP** (Resend, Postmark, Brevo o simili), **non via SMTP**: Railway
   permette l'SMTP in uscita solo dal piano Pro in su (documentazione Railway, *Outbound Networking →
   Email delivery*). Chiamato fuori dalla richiesta dell'atleta, e se fallisce non rompe niente.
4. **Tre variabili**, impostate dall'operatore: `ALERT_EMAIL_API_KEY` (segreta), `ALERT_EMAIL_FROM`
   (per esempio `avvisi@myono.it` - fino al 12/11 sul dominio di prima -, con il dominio autorizzato dal fornitore - due o tre righe DNS),
   `ALERT_EMAIL_TO` (i nostri indirizzi, separati da virgola). Senza le variabili, solo la riga nel log.
5. **Lo stesso canale servirà ad altri avvisi per noi**: il disco del database quasi pieno (S-008), un
   import che fallisce di continuo, il tetto dei token quando sarà acceso (S-006).

**Cosa serve prima.** L'account sul fornitore e il DNS di `myono.it`; il codice si può scrivere e
pubblicare anche prima, perché senza variabili non spedisce niente.

**Se non si fa.** Il tetto resta un fusibile muto: quando scatta, ce ne accorgiamo da un atleta che
scrive che il coach non risponde, e nei log c'è già `AI platform daily cap reached`, ma solo dopo.

### 13.9 Chiudere l'accesso pubblico al database (scan S-003) — *rimandato*

**Cos'è.** Il servizio `Postgress + Timescale` su Railway ha un **proxy TCP pubblico**
(`sakura.proxy.rlwy.net`, verso la porta 5432): il database con i dati sanitari degli atleti si
raggiunge da Internet, protetto solo dalla sua password. L'applicazione non lo usa - si collega per la
rete interna di Railway (verificato da Luca il 23/09: `DB_URL` punta all'indirizzo interno) - quindi
toglierlo non rompe niente.

**Perché è fermo.** Deciso il 23/09: *«per ora lascio porta aperta»*. Serve a chi apre il database
dal proprio computer (TablePlus, DBeaver, `psql`), che senza proxy dovrebbe riattivarlo per il tempo
che serve o passare da `railway connect`.

**Come si chiude.** Railway → servizio `Postgress + Timescale` → Settings → Networking → togliere il TCP
Proxy. Si può rimettere quando serve, e l'indirizzo cambia.

**Se non si fa.** Il database resta raggiungibile da chiunque abbia la password: basta che esca una
volta - un `.env` copiato, una schermata, il client sul portatile - perché i dati sanitari siano
aperti senza passare dall'applicazione. È la voce di sicurezza più grossa ancora aperta, e va chiusa
prima che gli atleti siano più di un gruppo di prova.

### 13.10 Un secondo controllo delle risposte, fatto dal modello — *FATTO il 25/09*

**Fatto il 25/09**, su decisione di Luca (*«fai»*): `SecondCheck`, con le scelte scritte in
`docs/DECISIONI.md` 25/09 (10) e in MODELLO §4. Quello che segue è la storia di come ci si è arrivati.


**Cos'è.** Oggi ogni risposta scritta per l'atleta passa da `CoachTopicPolicy`: regole sulle parole,
che crescono con un corpus di casi. Il giro 5 dello scan ha provato 89 casi nuovi e 70 erano giudicati
male (diete per giorni o in grammi, calorie e macro prescritti, farmaci che l'elenco non conosce:
S-207, S-208, S-211; e dall'altra parte risposte buone trattenute e domande buone rifiutate). Il lotto
25 allarga le regole, ma un elenco di parole non si chiude mai: il giro 6 ne ha provati 113 altri, e
86 erano giudicati male (S-219). I lotti 27 e 28 li hanno portati a due, due forme che una regola a
parole non riconosce (S-223); e il giro 7 ha trovato diciotto regressioni in quelle stesse correzioni
(S-224, chiuse nel lotto 29); con 172 casi nuovi, dopo il lotto 29 ne restano sbagliati 116 su 169
(S-227). E il giro 8, costruito sulle regole del lotto 29, ne ha trovate più di cento sbagliate che
il lotto 28 giudicava bene (S-228): su tre banchi nessuna versione batte le altre, ognuna è la
peggiore sul banco scritto contro di lei. Ogni giro con casi nuovi ne trova altri: su quest'area lo
scan non si chiude con altre parole. L'alternativa è
una seconda chiamata piccola, dopo ogni risposta: «questo testo contiene una dieta, un farmaco o una
diagnosi?», con la risposta trattenuta se dice sì.

**Chiesto così**, il 24/09: *«il controllo con il modello si farà dopo forse»*.

**Il 25/09, con i numeri di un banco mai visto.** I 116 casi del giro 7 sono stati chiusi tutti (e
restano nella prova, `coach-topic/cases.txt`). Poi un subagente ha scritto 172 casi nuovi da zero,
senza vedere né il codice né quei casi: il controllo appena corretto ne sbagliava 35 su 169, il
controllo di prima 41. Chiusi anche quelli per famiglie (altri fornitori, jailbreak, compiti e voto,
calorie e macro con verbi nuovi, gocce e farmaci cronici), il banco dopo troverà le sue: è la
settima volta di fila. Fra i 35, le risposte pericolose che passavano erano 5 diete, 1 farmaco e 3
risposte da fornitore; il resto domande sbagliate all'ingresso (che costano una chiamata, non un
danno) e 3 risposte buone trattenute.

**Cosa decidere.** Il costo (una chiamata in più per ogni risposta: in euro e in secondi di attesa, da
misurare su una settimana di risposte vere), se vale su tutte le superfici o solo sulla chat, e cosa
fa quando il secondo modello non risponde (trattiene o lascia passare).

**Se non si fa.** La regola *«per nessun motivo diete di nessun tipo»* resta tenuta dal prompt e da
un elenco di parole: tiene le forme che conosce, e una forma nuova passa finché qualcuno non la vede e
la mette nel corpus.

### 13.11 «L'ho fatta un altro giorno», un giorno già passato — *in sospeso per Davide*

**Cos'è.** La scatola «perché l'hai saltata?» offre «l'ho fatta un altro giorno» con una data. Dal
lotto 21 lo spostamento passa dalla stessa strada dell'agenda, che accetta solo da oggi in avanti
(S-168), e dal giro 5 il campo propone oggi e un giorno rifiutato si dice. Resta fuori chi l'ha fatta davvero in un giorno già passato
- «l'ho fatta mercoledì», e oggi è giovedì: prima la seduta andava su mercoledì e si chiudeva con
l'allenamento di quel giorno; ora il giorno è rifiutato, con il suo messaggio.

**Cosa decidere (Davide).** Se una seduta si può spostare nel passato **solo per chiuderla** con un
allenamento che su quel giorno c'è davvero; e se sì, cosa succede quando l'allenamento non c'è.

### 13.12 Dove finisce il consiglio generico sul cibo — *DECISO da Davide il 25/09, FATTO*

> **[02/10]** Cambiato da Luca: *«Il coach deve commentare e parlare di cibo, macronutrienti e correlazione coi
> programmi di allenamento e obiettivi di perdita di peso dell'utente, metti solo un limite per cui non può
> menzionare ricette e ingredienti specifici ma deve sempre rispondere»*. Calorie, macro e deficit ora sono del
> coach; ricette, elenchi di cibi, menu e diete con un nome no; un cibo intorno a una sola seduta resta. Quello
> che segue è la regola del 25/09, che teneva fuori i numeri: vale la nuova (`docs/DECISIONI.md` 2026-10-02 (3),
> `docs/prodotto/MODELLO.md`). **Davide non l'ha ancora vista.**

**Deciso e fatto il 25/09**: la regola è in `docs/prodotto/MODELLO.md` §2, il perché in
`docs/DECISIONI.md` 25/09 (12), i casi nel corpus (`DV01`…`DV17`). Sotto, la domanda com'era.


**Cos'è.** La regola è *«per nessun motivo diete di nessun tipo»*, con i consigli generici ammessi
(proteine distribuite come obiettivo, idratazione, cosa mangiare intorno all'allenamento). Il
controllo del server ha dovuto scegliere un confine, e lo ha scelto il codice, non Davide (scan, giri
5-8, S-207, S-208, S-227, S-228): oggi il cibo intorno all'allenamento passa senza grammi («pre
allenamento: una banana») e conta come un pasto con i grammi o in una giornata che ha anche un pasto
con il suo nome - colazione, pranzo, cena, ma anche uno spuntino o «le 17»; una settimana di
allenamento con un cibo in quattro giorni è un menu; un numero di calorie dato come ordine è dieta,
quello dell'atleta riletto no; due integratori con la dose sono un protocollo.

**Cosa decidere (Davide).** Se quel confine è giusto, e tre casi che il giro 7 non ha saputo
giudicare: «Dieta mediterranea?» (una domanda o una richiesta?), «posso indicarti cosa mangiare ogni
giorno prima dell'allenamento» (un consiglio o un'offerta di dieta?), uno spuntino da 200-300 kcal
prima del lungo (un consiglio o una prescrizione?). E due che il giro 8 ha trovato trattenute: «lo
spuntino delle 17 con una banana va bene; pre workout: toast e miele; post workout: yogurt» e una
settimana di allenamento che nomina un cibo in quattro giorni («lunedì: 8 km facili, poi uno
yogurt; martedì: palestra, prima una banana; …»).

**Se non si decide.** Resta il confine di oggi, scritto in `docs/prodotto/MODELLO.md` §2: regge i casi
del corpus, e un caso nuovo lo decide chi scrive la regola.

### 13.13 Conferma dell'email prima di entrare — *in lista (25/09)*

**Cos'è.** Proposta di Luca, il 25/09: *«per accedere deve essere sia confermato in email e lo status
attivo»*, e *«devono entrambi true, noi usiamo status account per sospendere il login»*. Si entra
solo se l'indirizzo è confermato **e** `users.account_status` è `ACTIVE`: due domande diverse («è
tuo?» e «ti facciamo entrare?»), in due colonne, così sospendere non tocca la conferma e confermare
non riattiva un account sospeso.

**Come si farebbe.**
- una colonna `email_confirmed_at` (vuota = non confermata), e una migrazione che segna confermati gli
  account che ci sono già - senza nessun dato personale dentro - o al deploy restano fuori tutti;
- un link con un codice monouso che scade, di cui il database tiene solo l'impronta, e un «rimandami
  l'email» con un tetto di invii;
- cambiare email rimette la conferma a vuoto;
- «conferma prima la tua email» si dice solo dopo una password giusta, o rivela quali indirizzi
  sono registrati.

**Cosa serve prima.** Un fornitore che spedisca le email - nel progetto oggi non c'è niente - con un
segreto su Railway (decisione di Luca) e l'informativa che lo nomina: è la stessa condizione della
§13.8, e conviene sbloccarle insieme. E una decisione: **oggi un account nasce `PENDING` e si
attiva a mano** (beta chiusa, `OPERAZIONI.md`); con la conferma dell'email l'attivazione a mano resta
o sparisce?

**Se non si fa.** Un indirizzo scritto male o di qualcun altro diventa un account, e il controllo è
solo l'attivazione a mano - che regge finché la beta è chiusa.

### 13.14 Il passo del Totale dei lap, con lap senza distanza — *in lista (25/09)*

**Cos'è.** Trovato il 25/09 confrontando il mock con i commit di quel giorno; Luca: *«passo sbagliato
mettilo in lista»*. Nella carta «Lap» di un'attività, `ActivityLaps.totalPace()` divide il tempo di
**tutti** i lap (`totalSeconds()`) per la distanza dei soli lap che ce l'hanno (`totalMeters()` conta
zero quelli senza). Dal 25/09 i lap arrivano anche dal telefono (7bab415), e un lap del telefono può
non avere la distanza: allora il Totale mostra una distanza parziale e un passo più lento del vero.
Con i lap del .FIT non succede, perché la distanza c'è sempre.

**Come si farebbe.** Il passo del Totale sul tempo e sulla distanza dei soli lap che hanno una
distanza, oppure niente passo (e «—» nella distanza) quando anche un solo lap non ce l'ha; da
scegliere guardando cosa fa Garmin. Una prova con due lap, uno senza distanza. (Il commento di
`activity/detail.html` che diceva da dove arrivano i lap dice anche il telefono dal 26/09, taglio 5.)

**Se non si fa.** Chi importa dal telefono un allenamento con qualche lap senza distanza legge nel
Totale un passo sbagliato, senza niente che lo segnali.

### 13.15 Il monitor toglie le attive di tutta la giornata — *deciso da Luca il 20/10, Davide va avvisato*

**Cos'è.** Con il telefono collegato, il monitor dei pasti toglie da quello che si è mangiato le calorie attive di
tutta la giornata come le ha sommate il telefono (camminare, salire le scale, gli allenamenti), non più solo quelle degli
allenamenti. La riga dice «Attive di oggi». Il riposo non si toglie mai: l'obiettivo lo contiene già.

**L'obiettivo resta quello del profilo** (Luca, 20/10 sera: *«l'obiettivo deve rimanere sempre quello [...] dovrò mangiare
di più»*): quello che si brucia si mangia in più. Che il fattore del profilo contenga già una parte del movimento è
accettato (`docs/DECISIONI.md` 2026-10-20 (5)).

**Perché è qui.** Le regole di nutrizione le decide Davide, e questa l'ha decisa Luca alla domanda (*«Le attive del
giorno»*, 20/10), insieme alle calorie del giorno dal telefono (`docs/DECISIONI.md` 2026-10-20 (2)). **Se Davide non è
d'accordo**, si torna agli allenamenti soli cambiando una riga (`NutritionCardModel.fill`): la carta della home resta com'è.

### 13.16 Le calorie di un allenamento da Health Connect erano le sole attive — *fatto il 20/10*

Su Android un allenamento arrivava con le sole attive, e il server ne toglieva il riposo dei minuti: la stessa camminata
valeva meno che su iPhone. Luca, lo stesso giorno: *«Deve essere uguale con Android»*. Ora Android legge il totale
(`TotalCaloriesBurnedRecord`), come l'iPhone (`docs/DECISIONI.md` 2026-10-20 (2)).

### 13.2 Mappa del percorso GPS — *rimandata di un trimestre*

**Cosa sarebbe.** La traccia di una corsa disegnata sulla mappa, nel dettaglio dell'attività.

**Perché è ferma.** Oggi le coordinate **non si salvano affatto**: `TelemetryMetric` porta
frequenza cardiaca, passo, potenza, cadenza, quota e distanza — non latitudine e longitudine.
Quindi non è "disegnare un dato che abbiamo", è cominciare a conservarne uno nuovo.

E quel dato è **il più sensibile dell'applicazione**: da un mese di corse si ricava dove abita
l'atleta, a che ora esce e quando la casa è vuota. Prima del codice servono una regola di
conservazione, un consenso separato, e la certezza che non raggiunga mai il modello.

**Perché proprio ultima.** Spesa alta — conservazione, consenso, informativa, una mappa che la CSP
stretta non lascia prendere da una CDN — e leva bassa: nessuno si iscrive per la mappa.

**Si sblocca quando:** qualcuno decide che vale quel prezzo. Non prima.

## Togliere la colonna `training_plan_exercises.load_set_by_athlete` — *nel rilascio dopo la V241 (20/11)*

**Cosa.** «Non carica le gambe» non esiste più (Davide, 20/11, DECISIONI 2026-11-20 (2)): il codice non mappa né legge più la colonna e la V241 ha rimesso da leggere le voci su cui era stata data. La colonna resta, `NOT NULL DEFAULT FALSE`, perché la versione di prima la legge ancora durante l'avvio (`src/main/resources/db/CLAUDE.md`: una colonna si toglie nel rilascio **dopo** quello che smette di leggerla).

**Da fare.** Dopo il deploy `SUCCESS` della V241, una migrazione `ALTER TABLE training_plan_exercises DROP COLUMN load_set_by_athlete;` da sola, con il suo `lock_timeout` e la sua riga nel registro dei checksum.

## 120. La scheda di palestra salvata in bozza fino a «Salva modifiche» — *fatto il 04/12 (DECISIONI 2026-12-04 (20))*

Luca, 04/12: *«un bottone "salva modifiche" che appare solo quando si modifica qualcosa, salvando deve chiedere se crearne una
nuova con le modifiche o applicare le modifiche a quella»*, per *«tutte le schede in app, anche schede palestra»*; alle domande,
«Bozza fino a Salva» su schede salvate e creazione. Fatto per le schede a blocchi (DECISIONI 2026-12-04 (3)); la palestra ha le
righe strette (2026-12-04 (6)) ma ogni carta si salva ancora da sola.

**Fatto il 04/12.** La scheda di palestra salvata è l'editor della creazione, in bozza: niente parte da solo, «Salva modifiche»
al primo cambio e il foglio «Applica a questa scheda» / «Crea una nuova scheda»; «Applica» la riscrive per id (le voci che restano
tengono l'id, la storia dei carichi e il collegamento al catalogo; una voce nuova prende i chili dell'ultima volta), «Crea» ne fa
una nuova e lascia questa com'era. Il trend resta in ogni carta; «Sostituisci» è il nome o il catalogo della carta. Le strade di
ogni carta restano per una pagina aperta prima del rilascio, e si tolgono dopo (la voce sotto).

## 120.1 Togliere le strade di una carta di palestra — *dopo il rilascio della bozza (04/12)*

**Cosa.** Dal 04/12 la pagina della scheda di palestra non chiama più il salvataggio di una carta (`POST /plans/{id}/save` con le
carte, `command=addSet|removeSet`), né `POST …/exercises` e `…/exercises/{id}/delete`: restano solo per una pagina aperta prima
del rilascio, come la strada di prima dei blocchi (DECISIONI 2026-12-04 (3)). Con loro restano i frammenti delle risposte
(`CARD_ANSWER`, `SAVED_ANSWER`, `REFUSAL`), `TypedSheet` e le loro prove.

**Da fare.** Al rilascio dopo, togliere le strade, i frammenti e le prove che le tengono (`ThePlanIsEditedWhereItIsReadTest`,
`ThePlanSheetComesBackAsTypedTest` per le parti sulla carta), lasciando il salvataggio del titolo. Insieme, la strada di prima
dei blocchi.

**Se non si fa.** Codice che nessuna pagina chiama, con le sue prove addosso: la potatura dopo lo trova vivo.

## 121. I moduli a passi come l'ingresso, il secondo lotto: «Crea un nuovo allenamento» e «Nuova seduta» — *fatto il 04/12 (DECISIONI 2026-12-04 (19))*

Luca, 04/12, sui mock nella cornice dell'ingresso: *«Moduli a passi ok»*. Il primo lotto è fatto (DECISIONI 2026-12-04 (18)): «Scorri:
c'è altro sotto» in «Nuovo piano» e nell'ingresso, la freccia in cima in «Nuovo piano».

**Cosa resta.** «Crea un nuovo allenamento» (`plan/new`) nella cornice del mock: in cima la freccia, «Passo N di M» e le barre,
l'occhiello con lo sport e il titolo del passo grande; in fondo «Avanti» fermo a tutta larghezza al posto dei comandi di ogni passo, e
la pastiglia. «Nuova seduta» (il foglio a due passi di `/planned`) con la stessa testata, dentro al foglio.

**Se non si fa.** Due moduli a passi su quattro hanno la cornice dell'ingresso e due no: l'atleta impara due modi di andare avanti.

## 122. Le schede di palestra progettate in parallelo, una chiamata per scheda — *fatto il 05/12: da misurare in produzione*

Luca, 05/12: *«deve essere più veloce, massimo 20 secondi d'attesa»*, e fra le tre strade messe davanti con i tempi dei log ha
scelto «Medio con parallelo» (DECISIONI 2026-12-05 (8)). Oggi `GymDesigner` chiede tutta la settimana in una chiamata: a medio
44-83 secondi, perché il modello pensa la settimana intera prima di scrivere.

**Da fare.** Una chiamata breve che decide lo scheletro (la divisione, il nome, il giorno e cosa allena ogni scheda, e la
lettura delle parole dell'atleta: `wanted`, `unwanted`, `zones`, `asked`), poi una chiamata per scheda, tutte insieme, ognuna
con il suo pezzo e gli esercizi chiesti che le toccano; poi i controlli di oggi (`GymCardCheck`), uguali. Misurare in produzione
prima di unire: il registro dice già i secondi di ogni `POST /plans/new/draft`. Lo scheletro è una scelta di allenamento (la
divisione della settimana): Davide lo rilegge.

**Fatto** (DECISIONI 2026-12-05 (13)): lo scheletro e al più quattro chiamate insieme. **Resta**: guardare nel registro «skeleton in» e «card(s) designed in» dopo il rilascio, e Davide che rilegge le divisioni delle proposte vere. La voce esce quando i tempi stanno nei 20 secondi.

**Se non si fa.** La proposta resta sul minuto, e chi aspetta pensa che si sia rotta.

## 123. La proposta della scheda come lavoro sul server, che la pagina riprende — *fatto il 05/12 (DECISIONI 2026-12-05 (10)): resta «Rifai la proposta»*

Luca, 05/12: *«se cambio app mettendola in background si ferma»*. `POST /plans/new/draft` è una richiesta che resta aperta per
tutta la progettazione: su iPhone, con l'app in sottofondo, WebKit la chiude, il server finisce e paga la proposta, e la risposta
non arriva a nessuno.

**Da fare.** La richiesta avvia il lavoro e torna subito con «Myono sta scrivendo le schede»; la pagina chiede ogni pochi secondi
se è pronta, e al ritorno dal sottofondo la ritrova. La proposta resta sul server per l'atleta per qualche minuto.

**Se non si fa.** Chi cambia app durante l'attesa perde la proposta e la paga.

**Fatto** (05/12, Luca: *«poi fai 123»*): «Proponimi le schede» con lo script avvia la proposta in `GymProposals` e torna con
l'attesa, che chiede ogni due secondi se è pronta; la pagina riaperta la ritrova. **Resta**: «Rifai la proposta» (la casella
sotto la proposta) aspetta ancora nella richiesta; la stessa strada vale anche per lei, quando servirà.

## 124. «Persone»: i follower, a passi — *passi 1-4 fatti il 13 e il 14/12 (DECISIONI 2026-12-13 (6) e (12), 2026-12-14 (1), (2) e (5)); il 5 da fare, con le regole del 14/12*

Luca, 13/12: *«Dobbiamo implementare follow tra utenti b2c, riprendi bozza ed elabora un piano di implementazione in step»*. La
bozza era la §106 punto 7 del DA-FARE del ramo `value-proposition-retention` (mai unito; su `main` la §106 è un’altra voce), con l'amicizia reciproca; Luca l'ha cambiata in
*«follower diretti con ricambio»*.

**Deciso da Luca**: si segue senza chiedere, con «Ricambia»; una persona si trova col link o cercando il nome dell'iscrizione
(dal 13/12 sera: il nome utente non c'è più); **tutti i follower vedono gli allenamenti**; chi ha 16-17 anni si cerca per nome;
al più 500 persone seguite.

1. **Chi segue chi** — *fatto il 13/12*: «Follower», voce sua del menu, la ricerca per nome, la foto del profilo, il link del
   profilo, seguire, ricambiare, togliere un follower, bloccare, e il segno rosso dei nuovi follower. Informativa 1.43.
2. **Cosa vede chi ti segue** — *fatto il 13/12*: sul profilo l'età, le discipline e «Attività recenti» con le righe della home
   (i muscoli per la palestra, la linea del battito e i km per il resto), «Tutti gli allenamenti» dieci per pagina, la foto
   grande al tocco, «Tutti» nella ricerca e il numero di follower accanto ai nomi. Informativa 1.44. Luca ha deciso niente
   avviso a chi c'è già e niente «Nascondi a chi mi segue». **Ridotto il 14/12** (Luca, 13/12, sotto): la riga dice solo lo
   sport e il giorno, con i muscoli o la linea del battito; niente nome dato all'allenamento, ora, provenienza, km o durata.
   Informativa 1.45.
3. **Il feed** — *fatto il 14/12* (Luca: *«Mock ok implementa tutto»*): sulla home, nel cartiglio «Feed», gli allenamenti
   degli ultimi 14 giorni, «Tutti» all'apertura (ogni atleta che non li nasconde, senza chiedere) e «Seguiti», dieci per
   pagina, con la foto della disciplina, il tempo con la distanza o il tonnellaggio, «Segui» e i flame; l'interruttore
   «Nascondi i miei allenamenti» (a chi non ti segue) in «Follower». Tempo, distanza e tonnellaggio tornano anche sul profilo:
   la regola del 13/12 qui sotto («solo il giorno e la disciplina») è tolta da Luca il 14/12 (*«confermo»*). Resta fuori la
   foto caricata dall'atleta: oggi le foto degli allenamenti si buttano (DECISIONI 2026-12-14 (5)).
   > Fino al 14/12: *fermo dal 13/12* (Luca: *«poi ci ragioniamo bene di nuovo»*), con la regola che un post mostra solo il
   > giorno, la disciplina, l'anteprima e la foto dell'atleta, *«sono dati troppo specifici»*.
4. **I flame** («fiammelle» fino al 14/12) — *fatti il 14/12, con le notifiche*: sotto ogni allenamento del profilo di chi
   segui, un tocco lo assegna e uno lo toglie, con «Tu e altri 11»; chi ha fatto l'allenamento li vede sulla home e in
   «Notifiche», la fiamma in alto a destra, e sul telefono, con il tocco che apre l'allenamento (DECISIONI 2026-12-14 (2)).
   Niente commenti (vorrebbero moderazione e segnalazioni per il regolamento europeo sui servizi digitali).
5. **«Allena un tuo amico»: l'associazione allenatore-atleta** — *deciso da Luca il 13/12, aggiornato il 14/12, da fare*.

   **Le regole del 14/12** (Luca: *«Memorizza questo nelle regole b2b e b2c»*, il documento «Following e allena un tuo
   amico» aggiornato il 14/12). **Valgono queste**; il testo del 13/12 più sotto resta per la storia, e dove dice altro è
   superato. La parte B2B (Free con 2 atleti, Pro, dati congelati) sta in `BOZZA-BUILD-B2B.md`, regole 17-22.
   - **Il follow è un flusso a parte, gratis e senza limiti.** Mandare schede, allenare un amico o seguire un cliente passa
     sempre dal codice univoco; i limiti qui sotto riguardano solo l'associazione. *(Il tetto dei 10 follower col Premium è
     tolto.)* Verificato il 14/12: il follow c'è, l'associazione con il codice in app non ancora.
   - **B2C Free**: schede ad **al più 2 persone al mese**. **B2C Pro** (12,99 € al mese o 99 € all'anno): **al più 5**.
   - **Le schede B2C scadono dopo 4 settimane**, anche quelle del Free: dopo non si possono più eseguire. **Lo storico
     degli allenamenti fatti resta sempre dell'atleta.**
   - **Si contano le persone distinte nel mese mobile** (gli ultimi 30 giorni), non le schede: aggiornamenti e rinnovi alla
     stessa persona non prendono un posto nuovo. *(Sostituisce «il posto vale finché l'associazione è attiva e 30 giorni
     dopo».)*
   - **Il limite è su chi manda, non su chi riceve**: il principiante entra gratis e non trova muri.
   - **Al limite**: «Stai allenando più di 5 persone: passa a B2B Pro e seguili tutti con dashboard e schede permanenti»,
     mai «hai finito i crediti».
   - **Privacy**: peso, sonno e referti solo nel B2B, con il consenso dell'atleta; in «allena un amico», Free o Pro, mai. Il
     consenso è per categoria (allenamenti e schede; peso e sonno; referti), si revoca quando si vuole, e all'accettazione si
     dice in chiaro cosa vede l'allenatore.

   **Il testo del 13/12**: Sostituisce i vecchi
   passi «Manda a chi segui una scheda» e «Aiutami». Le decisioni, come le ha scritte Luca:

   **Posizionamento.** Oltre alla versione B2B per personal trainer, la comunicazione «allena un tuo amico»: chi è esperto in
   uno sport manda schede eseguibili agli amici meno esperti e vede quello che fanno. Succede già in palestra e nella corsa:
   l'esperto si porta dietro l'amico che inizia e gli dice «il giorno tale fai le ripetute, la soglia, il lungo». Vantaggi:
   l'esperto crea e manda, il principiante esegue soltanto, e così si aggira il «troppo complessa, troppe informazioni»; ogni
   esperto porta due o tre amici, quindi è un canale di acquisizione; è la stessa meccanica del B2B su due mercati, il PT a
   pagamento e l'amico esperto gratis.

   **Due meccanismi distinti.**
   - *Il follow* (passi 1-4): sociale e leggero. Ti seguo e vedo molto in sintesi gli allenamenti fatti, nessun dato
     sensibile, nessun potere sull'altro. Serve a far tornare le persone. **Con il Premium si seguono al più 10 persone**
     (Luca, 13/12: *«se tu ne vuoi seguire di più sei obbligato a pagare il piano PT B2B»*); quante per chi è gratis è da
     decidere. Oggi il tetto è 500 per tutti, finché i pagamenti sono segnaposto.
   - *L'associazione allenatore-atleta*, la base del B2B: una relazione separata dal follow, con un codice univoco. Il PT o
     l'amico esperto dà il codice, l'atleta lo inserisce e accetta. Nessuna ricerca per nome o email: chi non ha il codice
     non ti trova. Permette di mandare schede e di seguire l'atleta.
   - *I nomi*: in italiano «follow» e «seguire» sono la stessa parola, quindi servono due etichette: «Segui» per il follow,
     «Allena» e «I tuoi atleti» per l'associazione, e «Il mio allenatore» dal lato dell'atleta.

   **Gratis e a pagamento.**
   - Gratis: schede a **al più 3 persone al mese** (*dal 13/12 sera 2, sotto*). Si contano le **persone distinte**, non le schede: alla stessa persona gli
     aggiornamenti sono illimitati. Il mese è **mobile, gli ultimi 30 giorni**, non quello del calendario, perché a cavallo
     di due mesi si aggirerebbe. Il follow da solo non consuma posti.
   - Scartato il limite sugli «attivi»: un PT potrebbe seguire, mandare la scheda, smettere di seguire e ruotare i clienti
     restando sotto. Con il limite mensile chi ha 4-5 clienti fissi lo supera e paga. *Il conteggio poi deciso (sotto, «il
     buco della rotazione») tiene le due cose: il posto vale finché l'associazione è attiva **e** 30 giorni dopo.*
   - A pagamento, **12,99 € al mese o 99 € all'anno**: nessun limite (*dal 13/12 sera 5 persone, sotto*). Pensato anche per chi fa le schede o il PT in nero:
     paga l'abbonamento e le manda a tutti i suoi senza storie.
   - **Il limite è su chi manda, non su chi riceve**: il principiante entra gratis e non trova muri, e il giro degli inviti
     resta aperto.
   - Al limite la frase è del tipo «Stai allenando più di 3 persone: passa a Pro e seguili tutti», mai «hai finito i crediti».
   - La scala: l'amico gratis fino a 3 persone al mese, poi l'esperto o il PT informale a pagamento senza limiti, poi il B2B per
     PT e strutture.

   **Privacy e consensi.**
   - Peso, sonno e referti si vedono **solo nel B2B per PT**, con il consenso dell'atleta. In «allena un amico», gratis o a
     pagamento, non si vedono mai: per vederli il PT passa al B2B.
   - Il consenso è **separato per categoria**, non tutto o niente: allenamenti e schede (il consenso base dell'associazione);
     peso e sonno (un interruttore suo); referti (un interruttore suo: sono dati sanitari, categoria particolare).
   - Ogni consenso si revoca in qualsiasi momento, e quando l'atleta accetta gli si dice in chiaro cosa vede l'allenatore.

   **Le risposte di Luca alle domande sul documento (13/12)**:
   - *Dolori e infortuni*: **solo nel B2B**, con il loro interruttore come peso e sonno; in «allena un amico» non si vedono.
   - *Una scheda mandata da un amico passa dal controllo* che oggi adatta le schede ai dolori aperti: **sì**.
   - *Chi ha 16-17 anni*: **nessuna regola in più**; vale quella di tutti.
   - *L'abbonamento è uno solo*: il Pro di oggi, con quello che è già deciso, **più** seguire e allenare altre persone senza
     limiti.
   - *Gli aggiornamenti alla stessa persona*: **illimitati**. Un freno contro gli abusi solo se il controllo della scheda chiama
     il modello (ogni invio costerebbe una chiamata), per esempio venti al giorno per persona.
   - *Il buco della rotazione* (Luca: *«un allenatore potrebbe mandare 9 schede insieme e dire "fai le prime tre a gennaio, le
     altre a febbraio e le ultime a marzo"»*): a gennaio tre mesi di schede ad A, B e C, a febbraio a D, E e F, a marzo a G, H e I,
     sempre sotto le 3 persone al mese. Chiudere del tutto non si può (l'atleta si ricopia una scheda a mano): la strada comoda
     per chi allena davvero deve essere pagare. Deciso (Luca, 13/12, «ok»), le due regole insieme:
     1. **si contano le persone allenate, non quelle a cui si è mandato qualcosa**: una persona occupa un posto per tutto il
        tempo in cui l'associazione è attiva, e per 30 giorni dopo che si chiude. Chi vuole vedere e correggere l'atleta
        mentre fa i tre mesi tiene il posto per tre mesi; per ruotare dovrebbe staccarsi e non vederlo più;
     2. ~~una scheda mandata entra nel calendario dell'atleta al più 4-5 settimane avanti~~ — **tolta il 13/12** (Luca: *«può
        comunque mandargliele su WhatsApp e loro se le ricreano, quello ha poco senso»*): l'atleta fotografa la scheda e
        Myono la legge, quindi la regola non ferma niente e dà fastidio solo a chi la usa onestamente.
   - *Nella comunicazione*: «chi allena in modo informale», mai «PT in nero».
   - *Le schede del PT B2B* (Luca, 13/12): **restano ai suoi atleti finché il PT paga la piattaforma; se disdice spariscono a
     tutti**. Spariscono le sue schede e le sedute future del piano che ha mandato; gli allenamenti già fatti restano
     all'atleta, con il loro storico: sono dati suoi (e il diritto alla portabilità). Il B2B si paga per la dashboard e i
     dati degli atleti; chi allena col Premium vede solo il riepilogo che vede chiunque lo segua.
   - **Il problema aperto** (Luca, 13/12: *«è da lì che nasce tutto il problema»*): un PT professionista può lasciare la
     dashboard, prendere il Premium a 99 € l'anno e mandare le schede a tutti i suoi atleti. Con il Premium «senza limiti»
     qui sopra la strada è aperta. **Come si chiude** (proposta di Claude, Luca 13/12: *«mi sembrano abbastanza buoni i tuoi
     consigli»*), tre regole insieme, che sostituiscono il «senza limiti» del Premium:
     1. **un tetto anche sul Premium, sulle persone allenate**, contate come sopra (il posto finché l'associazione è attiva
        e 30 giorni dopo): **5 col Premium, 2 da gratis** (Luca, 13/12).
        L'amico esperto con due o tre amici ci sta largo, un PT con 20 clienti no;
     2. **un primo gradino del B2B vicino al Premium**, per esempio fino a 10 atleti poco sopra i 99 € l'anno: con un salto
        grande il PT si ferma a 5 in app e gli altri li segue su WhatsApp. I prezzi li decidono Luca e Davide;
     3. **nel Premium la scheda mandata è una copia dell'amico**: il PT non la cambia più da lontano, non manda a gruppi e
        non vede come va. Nel B2B il piano resta del trainer, che lo cambia e gli atleti lo vedono subito.
     Resta un buco che non si chiude (Luca: *«nessuno gli impedisce di mandarne 30 per 10 mesi e fargliele alternare»*), e
     non serve chiuderlo: **la dashboard deve essere una cosa senza cui il PT non lavora**, perché gli fa risparmiare tempo,
     fatica e attrito. La creazione guidata col modello è già nel Premium, quindi non basta a distinguere il B2B.

   **La linea del battito nel follow resta** (Luca, 13/12: *«sì perché diventa un segno grafico»*): è la forma, senza assi né
   numeri, e non conta come dato sensibile del follow. **Prima del codice**: oggi i pagamenti sono segnaposto (non si
   presentano come funzionanti), quindi il piano a pagamento aspetta che esistano.

**Su ogni passo**: l'esportazione, il reset e la cancellazione dell'account; un follow tolto o un blocco non lascia niente
visibile; ogni query nuova ha la sua `*IT`. Per i passi 1-4 non serve una build nuova dell'app.

**Se non si fa.** Con una trentina di tester il carosello resterebbe vuoto quasi per tutti: per questo prima il passo 2, che dà
un motivo per condividere il link.

---

## 125. «Piano» dice «Non hai ancora programmato niente» con sedute messe a mano — *fatta il 24/12, su `main` il 27/12*

La frase compare solo se mancano gli obiettivi, le sedute e le date segnate di questa settimana (`docs/DECISIONI.md` 2026-12-24
(14)). L'invito a dichiarare un obiettivo, che la voce proponeva, non si è fatto. Non resta niente da fare.

---

## 126. La sagoma della Home in 3D, che si gira col dito — *fatta il 23/12 e tolta il 24/12*

Fatta il 23/12 (DECISIONI 2026-12-23 (12)) e tolta il giorno dopo da Luca: *«Togli il modello 3d che fa schifo, sostituiscilo con la
silouette dettagliata»*. Al suo posto c'è la sagoma anatomica (DECISIONI 2026-12-24 (8)). Non resta niente da fare.

## 127. «Il tuo resoconto»: settimanale, mensile e annuale — *deciso il 24/12 (Luca), da avviare*

Il progetto intero è in `docs/prodotto/RESOCONTI.md`; qui sotto il riassunto. **Dal 27/12 l'anno in storie e la sua immagine ci
sono** («Il tuo 2026», DECISIONI 2026-12-27 (3)), con i soli numeri, dal 28/12 per tutti (2026-12-28 (2)); le soglie dei tipi di sportivo le conferma Davide: restano la settimana, il mese, i progressi, il testo e le
notifiche.

Luca, 24/12, con un post di un'altra app («year in review: mese migliore, serie più lunga, vittoria più grande, una cosa da
migliorare»): *«Prepara un piano per implementare queste analisi dati in app, in modo che si possano fare dei report settimanali
mensili e annuali all'utente»*, e poi *«Deve anche palesare i progressi atletici»*. Decisioni: **lo vedono tutti i piani**, e il
resoconto della domenica **si aggiunge** alla chiusura della giornata, non la sostituisce.

- **I numeri li calcola Java** (`AthleteRecap`, una lettura per periodo): allenamenti (quanti, ore, km, volume, per sport, contro il
  periodo prima), costanza (settimane di fila, sedute in programma fatte), record nuovi e miglioramento più grande, sonno, passi,
  battito a riposo, HRV (media, il periodo migliore, tendenza), condizione e check-up, peso e pasti registrati (solo cifre).
- **I progressi** (Luca: *«miglioramento nel rapporto passo/battito medio negli sport a distanza, miglioramenti nei carichi negli
  sport con pesi, miglioramenti nella media sonno ecc»*): l'efficienza aerobica (passo per battito sulle parti facili e costanti,
  corse simili con simili, pendenza tolta), il massimale stimato dei tre esercizi migliorati di più (da `ExerciseHistory` e
  `ExerciseTrends`, senza gli esercizi alleggeriti per un dolore), il sonno (media, notti corte, regolarità), il cuore (riposo e HRV).
  Cosa è un miglioramento vero e cosa è rumore lo decide Davide.
- **«Una cosa che non hai notato»**: poche regole di Java con il loro perché (per esempio il sonno corto prima delle sedute peggiori);
  il modello sceglie la più utile e la dice. Le regole le decide Davide.
- **Il testo**: una chiamata per resoconto, dentro la spesa del piano e i controlli del server, salvata; il Gratuito ha i numeri e il
  testo nei suoi limiti. Forma fissa: titolo, vittoria più grande, momento migliore, serie più lunga, la cosa non notata, una cosa da
  migliorare.
- **La pagina** `/resoconto?periodo=settimana|mese|anno`, con i grafici di casa; mock prima, in Bento e Vetro.
- **Quando**: la domenica sera, il primo del mese, il 31/12; notifica sul telefono (iPhone e Android uguali) e messaggio in chat, un
  giro programmato con una query per tutti.
- **Da condividere**: «Il mio anno» come cartolina.
- **Lotti**: 1) numeri e progressi, pagina settimanale; 2) testo del modello e cosa non notata; 3) mese, anno, notifiche; 4) cartolina.

---

## 128. La sagoma: anche i dolori nel punto giusto — *in lista (Luca, 23/12)*

**Cosa manca.** Un infortunio dal 23/12 sta sulla sagoma nel punto letto dal modello (la clavicola, le costole). Un dolore sta
ancora sulla zona del corpo scelta nel modulo, una delle diciassette. Luca, 23/12: *«Adesso i dolori»*.

**Come si chiude.** La stessa lettura degli infortuni (`InjuryCadenceReader`, il posto e il lato) sul testo di un dolore, una volta
per dolore e sulla corsia del servizio; finché non è letto, il pallino resta sulla sua zona. Le regole sul costo sono quelle del
23/12 (`docs/DECISIONI.md` 2026-12-23 (10)).

**Se non si fa.** Un dolore «alla spalla» che è sulla clavicola ha il pallino sul deltoide.

---

## 129. Tre numeri da far vedere a Davide — *da confermare (24/12)*

Scelti da Claude scrivendo le misure del 24/12 (`docs/DECISIONI.md` 2026-12-24 (6) e (7)); finché Davide non li guarda valgono così.

- **Mezza serie**: in «Cosa hai allenato» una serie non vale mai meno di mezza, per quanto leggera (`SetEffort.FLOOR`).
- **180 giorni**: il meglio dell'atleta in un esercizio si cerca negli ultimi sei mesi (`SetEffort.LOOK_BACK`).
- **Mezzo carico**: la scala dei colori della sagoma del recupero si tende sul gruppo più carico, ma mai su meno di mezzo carico
  (`RecoveryFigure.LEAST_TOP`).

**Se non si fa.** Restano numeri di buon senso senza la firma di chi decide le regole di allenamento.

---

## 130. Vetro «slavato» sul rosa e ciano — *da decidere con Luca (24/12)*

**Cosa manca.** Luca, 24/12: *«ora tutta l'app, soprattutto a palette magenta ciano, ha un aspetto slavato e appannato»*. La
causa misurata: il vetro chiaro delle carte sopra uno sfondo tinto schiarisce tutto e toglie saturazione ai due colori. Il mock
con il vetro tinto (A e B) non è piaciuto - *«Troppo nero nella correzione dei colori magenta ciano»* - e la sua risposta sono
state le tessere di vetro scuro, fatte il 24/12 (`docs/DECISIONI.md` 2026-12-24 (12)). Le carte sono rimaste di vetro chiaro.

**Come si chiude.** Guardando la Home sul telefono con le tessere scure: se basta, la voce si chiude così; se no, un mock nuovo
delle sole carte (meno velo chiaro, non più nero), da confermare prima di scriverlo.

**Se non si fa.** Sul rosa e ciano le carte restano un po' velate, con le tessere che ora si staccano.

## 132. Le classifiche settimanali, mensili e annuali — *chiesto il 24/12 (Luca), da avviare* (fino al 25/12 era una seconda §128, per errore)

Luca, 24/12: *«dobbiamo inserire classifiche settimanali e mensili per kg sollevati, km corsi, numero di allenamenti completati»*, poi *«E annuali»*.
Il piano intero è in `docs/prodotto/CLASSIFICHE.md`: tre classifiche (kg, km, allenamenti), settimana, mese e anno nel fuso di Roma,
«Seguiti» e «Tutti» come il Feed, chi nasconde i suoi allenamenti fuori da «Tutti», un interruttore per uscire, solo numeri che
l'app crede, le somme in una tabella aggiornata quando un allenamento cambia, una query per tutti. Da decidere: i 16-17 anni, gli
allenamenti scritti a mano, i tetti (Davide), le notifiche, il mock.

## 131. L'audit del 25/12: quello che resta dopo i primi quattordici punti — *in lista (Luca, 25/12)*

**Da dove viene.** L'audit di sicurezza e prestazioni del 25/12 (nessuna falla grave o alta). I due difetti medi della sicurezza dei
costi e delle foto, i dati importati, i fogli di stile e i thread del coach sono in DECISIONI 2026-12-25 (1)-(6); altri dodici punti
li ha scelti Luca lo stesso giorno. Il resto è qui, una riga per punto: problema, poi soluzione.

**Da decidere (Luca)**
- **A9.** Chi conosce l'indirizzo di un atleta può tenergli chiuso l'accesso sbagliando apposta la password: il blocco si rinnova
  (S-025 accettava un quarto d'ora). Limitare quanto pesa una rete sola, e oltre il tetto chiedere la verifica Cloudflare.
- **A10.** Dall'accesso si capisce se un indirizzo è già iscritto («in attesa» o «errore»). Lo stesso messaggio nei due casi, e si
  perde la scritta «in attesa».

**Da verificare, manca un fatto**
- **B1.** Un invio lentissimo può tenere lo spazio degli upload di tutti: guardare nei log i 408, poi un tempo massimo.
- **B2.** Una «İ» turca nell'indirizzo può far contare a parte i tentativi di accesso: vedere come la tratta il database.
- **B4.** Le chiavi di firma delle app sono legate a `main` solo dal file del workflow: vedere chi può scrivere nel repository.
- **B5.** Ripristinare una copia riporta dati cancellati: aggiungere a `OPERAZIONI.md` il passo che li ricancella.
- **B6.** Il GPS può continuare dopo «Esci»: una prova su telefono, e decidere se l'uscita lo ferma.
- **B7.** Il coach segna «convive con l'infortunio» con qualsiasi pezzo del messaggio come prova: chiedere una frase vera. **Davide.**

**Rinforzi**
- **C2.** L'informativa dice meno di quello che profilo e feed mostrano (età, discipline, sagoma, calorie): aggiornarla.
- **C3.** L'accesso TCP al database (S-003): vedere se è ancora aperto, e chiuderlo.
- **C4.** Dettagli di salute di persone in `DECISIONI.md` e il nome del proxy del database qui: toglierli. Nella storia restano.
- **C5.** Senza il suo segreto Turnstile si spegne con un avviso solo nei log: renderlo ben visibile.
- **C6.** I 50 megapixel di una foto non contano i byte per pixel: un PNG a 16 bit piccolo ne occupa centinaia di MB.
- **C7.** `TrashRepository` copia e ripristina per id: il controllo dell'atleta lo fa solo chi lo chiama.
- **C8.** La pagina di errore legge le intestazioni di inoltro non ripulite.
- **C9.** Un link con `?lang=` cambia la lingua salvata.
- **C10.** Un passo enorme potrebbe non entrare nella colonna e far fallire «Termina» (non osservato).
- **C11.** CI: togliere `NVD_API_KEY` dalle pull request, fissare la macchina che firma Android.
- **C12.** L'audit non ha controllato le librerie: leggere il rapporto di Dependency-Check.

**Prestazioni**
- **D2 (alta).** Il messaggio della sera parte un atleta alla volta: oltre circa mille Pro non finisce in tempo (stima). Tre o quattro
  insieme, prima chi è più vicino a mezzanotte.
- **Database.** D3: le letture della telemetria senza inizio e fine cercano in tutti i blocchi. D4: «Seguiti» parte dagli allenamenti
  di tutti. D5: la Home carica le schede intere per nomi e un conteggio. D6: i giri del coach ripassano ogni atleta, invece di chiedere
  chi ha novità. D7: ogni chiamata al modello risomma i consumi di tutti. D8: le pagine admin leggono tabelle intere (indici sulle
  date). D19: le foto del feed si rileggono anche se uguali. D20: alcuni indici nuovi bloccano la tabella nel deploy. D21: lo storico
  scorre tre volte tutta la storia. D22: la Home legge anche le note chiuse. D23: la ricerca persone scorre tutti gli utenti.
- **Server.** D9: `AthleteClock` legge il database dentro la cache. D10: lo spazio degli upload resta occupato mentre il modello
  risponde. D11: un atleta può prendere 8 dei 20 posti del modello. D12: una risposta oltre i 100 secondi di Cloudflare è un errore
  pagato. D13: oltre 100 note in coda, le altre si perdono. D24: i tempi di spegnimento non concordano. D25: i grafici in memoria
  arrivano a circa 100 MB. D26: sei pulizie notturne insieme. D27: il `.FIT` si legge a transazione aperta. D28: l'avvio aspetta la
  scrittura del catalogo.
- **Pagine.** D14: gli script viaggiano con i commenti. D15: aprire l'app disegna circa quattro pagine. D16: le altre pagine si
  ripreparano ogni 30 secondi. D17: ogni link si cerca anche come file. D18: il catalogo disegna tutti gli esercizi. D29: ogni icona
  riscrive il suo disegno. D30: la mappa dei muscoli pesa 660 KB. D31: il modello 3D parte non compresso. D32: i caratteri arrivano
  dopo lo stile. D33: ogni aggiornamento ripassa tutta la pagina. D34: l'attesa della proposta chiede ogni 1-2 secondi. D35: ogni
  messaggio ridisegna tutta la chat. D36: la pagina pubblica carica subito dodici schermate.

**Se non si fa:** nessun dato esposto oggi per quello che si è visto; A9 resta un dispetto possibile, e D2 diventa un problema vero
solo con molti più atleti.

## 133. Mettere in pausa il piano e spostare la gara da un comando che si vede — *da migliorare (Davide, 25/12)*

Dallo studio dei concorrenti (`STUDIO-CONCORRENTI.md`, lamentela 5): la prima critica a Runna è che cambiare la data della gara è
difficile e che un piano non si mette in pausa per una malattia o un infortunio. Davide, 25/12: *«c'è in parte va migliorato»*.
Oggi la pausa, la ripresa e lo spostamento di una data li fa il coach in chat (SPECIFICA [v4.407]); da guardare dove stanno
nelle pagine del piano e del calendario, e portarli a un comando visibile senza passare dalla chat. Prima il mock.

## 134. L'esito dei piani, per le analisi del team — *deciso il 25/12 (Davide); fatti il consenso e i dati dell'esito*

Il consenso c'è (`docs/DECISIONI.md` 2026-12-25 (9)): «Aiuta a migliorare i piani», spento finché l'atleta non lo accende. Restano
due parti.

- **A. L'esito di un piano, scritto quando finisce.** *I dati ci sono dal 26/12* (`plan_outcomes`, V306, DECISIONI
  2026-12-26 (1)): una riga quando un piano finisce, si lascia o si elimina, con le sedute fatte sul totale, il carico, la gara
  contro l'obiettivo, i test prima e dopo, i dolori e gli infortuni. **Resta il mock di dove l'atleta la vede** (la pagina di un
  piano chiuso, o il resoconto di `RESOCONTI.md`), da mostrare prima di scriverlo.
- **C. Le analisi con Davide** sui piani di chi ha acceso il consenso, senza nome, fuori dall'app; quello che ne esce diventa una
  regola scritta in `GUIDA-CORSA.md` o `MODULO-PALESTRA.md`, mai un numero degli altri dentro un prompt
  (`OnlyThisAthleteReachesTheCoachTest` resta). Ogni query delle analisi filtra su `research_consent_at IS NOT NULL`.

Se non si fa: il consenso raccoglie sì senza niente da studiare, e i piani continuano a seguire solo le regole scritte a mano.

## 135. Il massimale stimato (1RM) dei tuoi esercizi — *deciso il 27/12 (Luca); da avviare, prima il mock*

**Cos'è**: il peso più alto che si solleva una volta sola, stimato da una serie normale (80 kg × 5 fanno circa 90 kg), per vedere se
si diventa più forti anche quando cambiano pesi e ripetizioni. Nasce dalla voce «Calcolo 1RM» nella cattura di Davide
(DECISIONI 2026-12-27 (1)); Luca: *«1rm ok»*, da fare in un'altra sessione.

**C'è già**: la formula, `StrengthTestLoads.oneRepMax` (Brzycki), usata per il test di forza e per lo sforzo delle sedute; la storia di
un esercizio da ogni scheda, `ExerciseHistory`, con la chiave dei record `ExerciseKey`. Si riusano, non se ne scrive una seconda. Il
conto è di Java, senza modello.

**Da decidere sul mock** (Bento e Vetro): dove sta (la pagina di un esercizio, i record, o una voce accanto alle schede), se si può
anche calcolare da un peso e delle ripetizioni scritti a mano come nella cattura, e fino a quante ripetizioni la stima si mostra:
sopra una decina è poco affidabile, e il numero lo decide Davide. Va detto che è una stima. Fuori le serie che non contano per la
scheda (`replaced_from`, `pain_eased`) e gli esercizi senza un carico.

**Se non si fa**: il massimale resta un conto interno, e chi cambia ripetizioni non vede se è più forte.

## 136. «Energia istantanea» in Home, e le calorie contate una volta sola — *deciso il 30/12 (Davide); in corso sul ramo `energia-istantanea`*

**Perché**: il box del cibo mostrava due conti diversi (le calorie sull'obiettivo, e un contatore «deficit» che diceva altro), e toglieva dalle calorie
mangiate anche il movimento che l'obiettivo contiene già.

**Dove riprendere**: ramo `energia-istantanea`. Il calcolo, il box del cibo, la carta in Home, le prove e i documenti ci sono. Resta il
riquadro di Vetro (sotto, «Aspetto»), poi verifica completa, pull request e unione: il via è già dato. Il commit finale toglie questa voce.

**Il conto** (`CalorieBalance`, `RestingMetabolism.movementInTheTarget`)
- Quante se ne possono mangiare oggi = obiettivo + le sole attive **oltre** il movimento che l'obiettivo contiene già (riposo × (fattore di attività − 1,2)).
- Il box del cibo dice le mangiate su quelle che si possono mangiare, e sotto «Ne restano» o «Oltre di». Con un dispositivo che somma la giornata,
  sotto ci sono Bruciate, Basali e Attive; altrimenti solo «Bruciate in allenamento».
- Escono «Calorie effettive» e il contatore del deficit. Il grafico dello storico e il coach usano lo stesso conto.

**Lo stato** (`InstantEnergy`): mangiate meno bruciate, di ieri e di oggi insieme, in quota di quello che si brucia in un giorno.
- Verde «Carico», sotto il 20% di mancanza: «Hai le energie per sostenere un allenamento.»
- Giallo «Medio», dal 20% al 40%: «Allenamento leggero, o mangia prima.»
- Rosso «Scarico», dal 40%: «Energie basse: mangia prima di allenarti.»
- Grigio «In attesa»: «Hai mangiato? Registra l'ultimo pasto.» Vale al posto del giallo e del rosso se nessun pasto è registrato da sei ore (dalle 10 in poi).
- Un ieri senza pasti non si conta. Senza dispositivo il consumo è una stima; senza peso né dispositivo la carta non c'è.
- Le soglie e le sei ore le ha scelte Claude: Davide le deve confermare.

**Aspetto** (mock 3A del 30/12, la stessa cosa in tutti gli stati)
- Sotto le tre pastiglie Passi, Sonno e Battito. In Vetro la carta ha lo stesso vetro chiaro della carta della condizione, non quello scuro delle
  tessere; in Bento non ha riquadro, come la condizione.
- Una riga sola: a sinistra il titolo bianco (11/16), lo stato a 30 punti nel suo colore, «*in base ai pasti registrati» (10/16); in mezzo
  il quadrante con la saetta, la ghiera, la lancetta e la sua luce; a destra la guida, sempre su tre righe (13/18). Il «?» nell'angolo.
- Spazio uguale ai due lati del quadrante, e uguale sopra e sotto. Titolo e stato non vanno mai a capo, anche a 360.
- Si dice «un allenamento», mai «l'allenamento»: in un giorno di riposo sembrerebbe parlare di una seduta in programma.
- Il «?» spiega i colori, il verde per primo. Il tocco sulla carta apre l'alimentazione; in grigio apre la casella del pasto.
- «Bruciate oggi» esce dalla Home di Bento.

**Se non si fa**: i due numeri del box continuano a contraddirsi, e un deficit sbagliato fa mangiare meno del dovuto.
