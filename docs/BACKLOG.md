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

## 4. Preparare qualcosa che non è una gara

### 4.1 Rientro, intervento, altro: il modulo li promette e non li sa fare

**Chiesto così.** *«L'utente deve anche potersi preparare per un rientro nella corsa, un intervento o
qualsiasi altra cosa, quindi aggiungi queste opzioni anche lì»* — con allegata la tendina *«Che
cos'è»* del riquadro delle date segnate: **Gara, Test, Rientro, Intervento, Altro**, cioè i cinque
valori di `EventKind`.

**Dove sta la frattura.** Il titolo del modulo adesso dice *«Fissa una gara o un evento particolare»*,
ma il modulo sotto chiede ancora soltanto **per quale gara** (`RaceGoal`: maratona, mezza, Hyrox) e
apre dodici settimane di periodizzazione costruite su quelle. Titolo e sostanza non coincidono, ed è
lo stato che questo repository chiama documentazione peggiore di nessuna: è in `DECISIONS.md` (63)
perché non resti invisibile.

**E c'è una decisione contraria da sciogliere, non da ignorare.** `EventKind.deservesAPlan()` dice
oggi che solo gara e test meritano una preparazione, e la ragione scritta accanto è forte:
*«offrire dodici settimane di preparazione a chi ha appena segnato un'operazione è il tipo di domanda
che fa chiudere l'applicazione»*. Le due letture della richiesta portano a lavori di taglia molto
diversa:

- **(a) il modulo fissa qualsiasi data, il programma resta per gara e test.** Si aggiunge la tendina
  «che cos'è»; scelto rientro, intervento o altro, la data si segna e i campi del programma (giorni,
  chilometraggio, passo) non si chiedono nemmeno. Rispetta `deservesAPlan()` e mantiene la promessa
  del titolo nuovo. Una giornata.
- **(b) il motore periodizza davvero verso un rientro o dopo un intervento.** Sono due matematiche
  nuove in `RaceGoal.Family` — una che riparte dal basso e una che si allontana da una data invece di
  puntarci — più cosa fa il coach nei giorni intorno. Settimane, e `deservesAPlan()` va riscritta con
  la sua ragione.

**Se non si fa.** Il titolo promette una cosa che il modulo non fa, che è il peggiore dei due stati:
chi arriva per segnare un rientro compila un modulo che gli chiede il passo sul chilometro.
