-- Una gara tolta dal calendario porta via il suo risultato (scan S-176, deciso da Luca il 24/09).
--
-- V99 aveva ON DELETE SET NULL, perche' «cancellare una gara dal calendario non puo' cancellare il
-- tempo». Ma un risultato senza gara non lo mostra nessuna pagina: la frequenza e la nota che
-- l'atleta credeva cancellate restavano, invisibili e impossibili da togliere, e il tempo contava
-- ancora nei record. Ogni risultato nasce da una gara (AthleteResultService), quindi uno senza gara
-- e' sempre il resto di una gara tolta: si cancellano anche quelli, che sono la stessa cosa.
--
-- L'indice sul legame c'e' gia': e' il vincolo UNIQUE di V99 su event_id.
SET LOCAL lock_timeout = '5s';

DELETE FROM athlete_results WHERE event_id IS NULL;

ALTER TABLE athlete_results DROP CONSTRAINT athlete_results_event_id_fkey;
ALTER TABLE athlete_results ADD CONSTRAINT athlete_results_event_id_fkey
    FOREIGN KEY (event_id) REFERENCES athlete_events(id) ON DELETE CASCADE;
