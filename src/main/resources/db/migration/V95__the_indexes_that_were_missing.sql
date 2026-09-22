-- V95__the_indexes_that_were_missing.sql
--
-- I sette indici che mancavano, trovati leggendo le query una per una e confrontandole con gli
-- indici che esistono gia'. Quelli coprono cio' che devono coprire: quasi ogni lettura di
-- questa applicazione parte da user_id, e quasi ogni tabella ha un indice che parte da li'.
-- Questi sette sono le eccezioni, e sono di due specie sole.
--
-- MISURATI, non dedotti. Su un PostgreSQL 16 vero, con la forma di dati che avranno queste
-- tabelle:
--   * "l'ultima conversazione di questo atleta" su 200.000 conversazioni: 19,8 ms letti
--     200.000 righe per restituirne UNA, contro 0,040 ms con l'indice.
--   * venti cancellazioni di righe referenziate, con la tabella che referenzia a 500.000 righe:
--     566 ms senza indice contro 1,5 ms con - perche' il controllo di integrita' e' una
--     scansione completa PER RIGA CANCELLATA.
--
-- ADDITIVA. Solo indici: nessuna riga cambia, nessuna colonna cambia, ogni query che funzionava
-- prima funziona identica dopo, e IF NOT EXISTS la rende ripetibile. Su una tabella piena un
-- CREATE INDEX blocca le scritture su quella tabella per il tempo della costruzione - qui sono
-- tabelle piccole e sono millisecondi, ed e' scritto in DEPLOYMENT.md perche' smetta di esserlo
-- senza che nessuno se ne accorga.
--
-- NIENTE DATI PERSONALI QUI DENTRO.


-- ============================================================================
-- PRIMA SPECIE: una lettura di pagina senza nessun indice sotto.
-- ============================================================================

-- LE CONVERSAZIONI DELLA CHAT.
--
-- Era l'unica tabella dell'applicazione con una colonna user_id e nessun indice che partisse da
-- quella colonna: la chiave primaria e' l'id della conversazione, e non c'era altro. Quindi le due
-- letture che la chat fa a ogni apertura - "l'ultima conversazione di questo atleta"
-- (findMostRecent) e "le sue ultime N" (findByUserIdOrderByCreatedAtDesc) - leggevano l'intera
-- tabella, cioe' le conversazioni di TUTTI gli atleti, e poi ordinavano per tenerne una.
--
-- E' il costo che fa piu' paura fra quelli trovati, non perche' oggi sia grande ma per COME
-- cresce: non con la storia di chi sta leggendo, ma con il numero di iscritti. Un atleta che apre
-- la chat paga le conversazioni di tutti gli altri, e nessuno se ne accorge finche' gli altri sono
-- pochi.
--
-- created_at DESC perche' e' l'ordine in cui viene chiesta, sempre: cosi' l'ultima conversazione
-- e' la prima riga dell'indice invece che il minimo di un ordinamento su tutto.
CREATE INDEX IF NOT EXISTS idx_chat_conversations_user
    ON chat_conversations (user_id, created_at DESC);


-- ============================================================================
-- SECONDA SPECIE: sei chiavi esterne non indicizzate.
--
-- PostgreSQL indicizza da solo il lato REFERENZIATO, mai quello che REFERENZIA. Quindi a ogni
-- cancellazione della riga puntata deve cercare chi la puntava, e senza indice quella ricerca e'
-- una scansione della tabella intera - di tutti gli atleti - UNA PER RIGA CANCELLATA. Non si vede
-- mai provando, perche' in prova si cancella una riga per volta da tabelle con dentro tre righe.
--
-- Tutte e sei parziali, WHERE ... IS NOT NULL: la colonna e' nullable in tutte e sei e la
-- stragrande maggioranza delle righe ha NULL, che al controllo di integrita' non serve mai.
-- Sull'esperimento sopra l'indice parziale era 240 kB contro 3,5 MB, con lo stesso identico piano -
-- verificato con EXPLAIN, perche' "il planner usera' l'indice parziale" e' una credenza finche'
-- non lo si e' visto scritto: `fk = $1` implica `fk IS NOT NULL` e PostgreSQL lo dimostra, ma
-- questo e' esattamente il genere di cosa che, sbagliata, non rompe niente e non si vede.
-- ============================================================================

-- L'attivita' che chiude una seduta pianificata (ON DELETE SET NULL).
--
-- Il caso vero non e' la cancellazione singola: e' deleteByUserIdAndSource, che cancella in un
-- colpo solo l'intero storico Strava di un atleta quando disconnette l'account. Centinaia di
-- righe, cioe' centinaia di scansioni di planned_sessions.
--
-- Serve anche a findByUserIdAndDoneActivityId, che oggi ci arriva per la via lunga.
CREATE INDEX IF NOT EXISTS idx_planned_sessions_done_activity
    ON planned_sessions (done_activity_id)
    WHERE done_activity_id IS NOT NULL;

-- Le stesse attivita', dal lato del lavoro di importazione (ON DELETE SET NULL). Stessa
-- cancellazione di massa, seconda tabella scandita per ogni riga.
CREATE INDEX IF NOT EXISTS idx_import_jobs_activity
    ON import_jobs (activity_id)
    WHERE activity_id IS NOT NULL;

-- La scheda da cui viene una seduta pianificata (ON DELETE SET NULL).
CREATE INDEX IF NOT EXISTS idx_planned_sessions_plan
    ON planned_sessions (plan_id)
    WHERE plan_id IS NOT NULL;

-- La scheda da cui viene una seduta di palestra gia' fatta (ON DELETE SET NULL).
--
-- Insieme a quello sopra sono le due tabelle che vengono scandite quando si cancella una scheda -
-- e cancellare una scheda e' un gesto normale, non un'amministrazione: e' il bottone che toglie il
-- programma dall'agenda.
CREATE INDEX IF NOT EXISTS idx_workout_sessions_plan
    ON workout_sessions (plan_id)
    WHERE plan_id IS NOT NULL;

-- L'esercizio della scheda da cui viene una nota di allenamento (ON DELETE SET NULL).
--
-- Questo e' il peggiore dei sei, ed e' il motivo per cui valeva la pena cercarli tutti:
-- cancellare UNA scheda cancella in cascata le sue righe di training_plan_exercises - che sono
-- quaranta, cinquanta - e ognuna di quelle fa partire il controllo su workout_exercise_notes, che
-- e' una delle tabelle che crescono senza limite (una riga per esercizio di ogni seduta di
-- palestra di ogni atleta). Cinquanta scansioni complete di una tabella grande, per un bottone.
CREATE INDEX IF NOT EXISTS idx_workout_exercise_notes_plan_exercise
    ON workout_exercise_notes (plan_exercise_id)
    WHERE plan_exercise_id IS NOT NULL;

-- La gara di un blocco di preparazione (ON DELETE SET NULL).
--
-- Stessa forma, su una tabella piu' piccola: cancellare una gara dal calendario scandisce
-- macro_cycles. Oggi sono poche righe per atleta e si sentirebbe tardi; e' qui perche' e' lo stesso
-- difetto, costa una riga, e lasciarlo fuori vuol dire riscoprirlo.
CREATE INDEX IF NOT EXISTS idx_macro_cycles_event
    ON macro_cycles (event_id)
    WHERE event_id IS NOT NULL;
