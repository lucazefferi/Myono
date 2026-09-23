-- Tre indici che ripetono un vincolo gia' presente sulle stesse colonne (scan S-047).
--
-- Un vincolo UNIQUE e una chiave primaria sono gia' un indice btree, e un btree si legge nei due
-- versi: un secondo indice sulle stesse colonne non rende piu' veloce nessuna lettura, e costa una
-- scrittura in piu' a ogni INSERT e UPDATE, e spazio su disco.
--
--   idx_provider_connections_owner (provider, provider_user_id) = uq_provider_connection_owner (V6)
--   idx_athlete_results_event (event_id), parziale             <= uq_athlete_results_event (V99)
--   idx_weight_entries_user_day (user_id, weighed_on DESC)     = PRIMARY KEY (user_id, weighed_on) (V42)
--
-- Le chiavi esterne restano coperte: event_id dal vincolo UNIQUE, user_id delle pesate dalla chiave
-- primaria che parte da user_id.
--
-- Un DROP INDEX prende la tabella in esclusiva: meglio fallire in cinque secondi che restare in coda
-- bloccando tutti (S-041).
SET LOCAL lock_timeout = '5s';

DROP INDEX IF EXISTS idx_provider_connections_owner;
DROP INDEX IF EXISTS idx_athlete_results_event;
DROP INDEX IF EXISTS idx_weight_entries_user_day;
