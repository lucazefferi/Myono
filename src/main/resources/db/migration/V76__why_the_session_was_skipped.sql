-- V76__why_the_session_was_skipped.sql
--
-- Perche' una seduta programmata non e' stata fatta.
--
-- CHIESTO COSI': "quando si rileva la non esecuzione di un'attivita' pianificata, il giorno dopo
-- deve apparire un box che chiede perche' hai saltato quell'allenamento".
--
-- E serve a una cosa precisa, detta nello stesso messaggio: "un allenamento saltato va considerato
-- per cio' che e', saltato, ma non necessariamente deve essere recuperato". Senza il motivo l'unica
-- cosa che si puo' fare con un buco e' sottrarlo dal bersaglio e chiederne il recupero - ed e'
-- esattamente il difetto riferito, un coach che di domenica elenca tutto quello che manca come se
-- fosse una lista da fare in serata.
--
-- SOLO LA CATEGORIA, e non il testo. Quello che l'atleta scrive - "mi sono fatto male al ginocchio",
-- "ho preferito riposare le gambe perche' domani ho una gara" - va nelle sue note, dove il coach
-- gia' lo legge e dove invecchia insieme alle altre. Duplicarlo qui vorrebbe dire due posti da
-- tenere in riga e due verita' sullo stesso fatto.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: e' una colonna vuota, e i valori li scrivono gli
-- atleti usando l'applicazione.

ALTER TABLE planned_sessions ADD COLUMN skip_reason VARCHAR(20);

-- Gli stessi nomi dell'enum SkipReason, controllati qui perche' una categoria inventata da una
-- richiesta malformata non deve poter entrare: il coach la leggerebbe e non saprebbe cosa farne.
-- MOVED non c'e' di proposito: spostare una seduta non e' saltarla, la lascia aperta nel giorno
-- nuovo, e una riga con "spostata" come motivo di salto sarebbe una contraddizione in termini.
ALTER TABLE planned_sessions ADD CONSTRAINT chk_planned_skip_reason
    CHECK (skip_reason IS NULL
           OR skip_reason IN ('UNEXPECTED', 'INJURED', 'CHOSE_NOT_TO', 'OTHER'));

COMMENT ON COLUMN planned_sessions.skip_reason IS
    'Perche'' la seduta non e'' stata fatta, scelto dall''atleta il giorno dopo. Il testo libero '
    'sta nelle note (ai_memory), non qui.';
