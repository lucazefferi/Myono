SET LOCAL lock_timeout = '5s';

-- V167__strava_leaves.sql
--
-- Strava esce dall'applicazione (Luca, 19/10: «cancella strava una volta per tutte, ripulisci anche eventuale codice o var
-- che servono a lui»). docs/DECISIONI.md 2026-10-19 (9), DA-FARE §15, scan S-021. L'applicazione di Strava era gia'
-- «Inactive» (S-240): ogni chiamata rispondeva 403, e niente arrivava piu' da li'.
--
-- Vanno via le tre tabelle del collegamento, e con loro i token cifrati:
--   provider_connections   il collegamento di ogni atleta: i token (cifrati), l'id dell'atleta su Strava, lo stato della
--                          sincronizzazione (V6, V104). Solo provider = 'STRAVA'.
--   provider_events        le ricevute del webhook e la coda dei lavori di Strava (V6, V55, V104): righe di servizio,
--                          legate all'id dell'atleta su Strava e non all'account.
--   strava_subscription    la sottoscrizione al webhook di questo deploy (V27, V104).
-- Gli indici, i vincoli e i trigger di updated_at se ne vanno con le tabelle. Nessun'altra tabella ha una chiave esterna
-- verso di loro.
--
-- E la colonna activities.merged_external_id (V33), con il suo indice: la leggeva solo la sincronizzazione di Strava, per
-- riconoscere un allenamento gia' fuso prima della V88; da allora una fusione e' una riga di activity_sources, e la colonna
-- si scriveva solo a NULL (S-021, S-164).
--
-- RESTANO, apposta: le attivita' importate da Strava sono la storia dell'atleta. activities.source = 'STRAVA' con il loro
-- external_id, activity_sources.provider = 'STRAVA', activity_laps.source = 'STRAVA' e i campioni in telemetry_samples
-- restano com'erano, e se ne vanno come ogni altra riga: con l'account, il reset o la cancellazione dell'atleta.
--
-- IN UN RILASCIO SUO, dopo quello che ha smesso di leggerle (9dea4284, deploy SUCCESS il 19/10): la migrazione gira
-- all'avvio della versione nuova mentre la vecchia serve ancora le pagine, e una vecchia che le leggeva avrebbe
-- risposto 500 (src/main/resources/db/CLAUDE.md).
--
-- Tornare indietro non e' possibile: i token cancellati non si ricostruiscono. Un ritorno di Strava vorrebbe dire un nuovo
-- collegamento, e una migrazione nuova.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: solo DROP.

DROP TABLE provider_events;
DROP TABLE provider_connections;
DROP TABLE strava_subscription;

ALTER TABLE activities DROP COLUMN merged_external_id;
