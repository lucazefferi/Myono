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

