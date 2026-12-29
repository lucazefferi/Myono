SET LOCAL lock_timeout = '5s';

-- Una gara dice dove si corre e quanto è lunga (29/12, docs/DECISIONI.md, «La gara di un piano si chiede per intero»): «chiedermi
-- espressamente che tipo di gara è, sport, distanza, data, luogo per il piano e per la card in app».
--
-- place: il luogo come l'ha scritto l'atleta. distance_km e climb_m: i chilometri e il dislivello in salita. Tutte facoltative, e
-- vuote per le date segnate prima di oggi.
--
-- Sono dell'atleta, come il nome e la nota della data: restano finché resta la data, e se ne vanno con lei e con l'account
-- (ON DELETE CASCADE). Tre colonne nuove senza un valore: su una tabella piena non riscrivono le righe.

ALTER TABLE athlete_events ADD COLUMN place VARCHAR(120);
ALTER TABLE athlete_events ADD COLUMN distance_km NUMERIC(7, 3);
ALTER TABLE athlete_events ADD COLUMN climb_m INTEGER;
ALTER TABLE athlete_events ADD CONSTRAINT chk_athlete_events_distance_km CHECK (distance_km > 0 AND distance_km <= 1000);
ALTER TABLE athlete_events ADD CONSTRAINT chk_athlete_events_climb_m CHECK (climb_m BETWEEN 0 AND 30000);
