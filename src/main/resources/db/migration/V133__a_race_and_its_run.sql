SET LOCAL lock_timeout = '5s';

-- La corsa dell'orologio di una gara (04/10, Luca: «la gara e la corsa dello stesso giorno: bisogna che
-- siano collegate»). Fino a qui erano due righe sulla carta delle attività recenti, la gara con il
-- risultato e la corsa con i grafici, e niente le legava.
--
-- Il collegamento è AUTOMATICO e si calcola in Java (RaceRuns.pick): l'attività dello stesso giorno e
-- dello stesso sport più vicina all'ora della partenza. Qui si scrive solo quello che l'atleta ha
-- scelto nel foglio del risultato, perché un calcolo non si salva e una scelta sì:
--   activity_chosen = false               -> vale la regola automatica;
--   activity_chosen = true, activity_id   -> quella corsa, scelta dall'atleta;
--   activity_chosen = true, NULL          -> nessuna corsa, detto dall'atleta.
-- Le due colonne le scrive solo AthleteEventRepository.chooseRun, mai Hibernate: correggere il titolo
-- della gara nello stesso istante non deve rimettere la corsa di prima (due gesti, una riga).
--
-- Chi cancella da qui: niente cresce - due colonne su una riga che c'era già, e se ne va con la data
-- segnata e con l'account. Cancellare la corsa svuota soltanto la colonna (SET NULL sulla sola
-- activity_id, PostgreSQL 15 e oltre): la gara resta, e resta «scelta, nessuna corsa».
ALTER TABLE athlete_events
    ADD COLUMN activity_id UUID,
    ADD COLUMN activity_chosen BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE athlete_events
    ADD CONSTRAINT fk_athlete_events_run FOREIGN KEY (user_id, activity_id)
        REFERENCES activities (user_id, id) ON DELETE SET NULL (activity_id);

-- Per la cancellazione di un'attività, che cerca le gare che la puntano: solo le righe collegate.
CREATE INDEX ix_athlete_events_run ON athlete_events (user_id, activity_id) WHERE activity_id IS NOT NULL;
