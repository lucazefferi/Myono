-- Il sonno non era fra i consensi che il vincolo accettava, e il consenso e' la prima cosa che
-- l'applicazione scrive.
--
-- V91 ha scritto `CHECK (scope IN ('steps', 'workouts'))` quando le sorgenti erano due. Aggiunto il
-- sonno, `grantAll()` scrive tre righe nella stessa transazione e la terza viola il vincolo: il
-- POST /api/health/consent risponde 500, nessuna delle tre righe resta, e da li' in poi non c'e'
-- niente da fare. La carta dice "MAI LETTO" per sempre e ogni Sync finisce nel messaggio generico
-- "Impossibile completare la sincronizzazione", che parla di connessione e non c'entra nulla.
--
-- V91 e' gia' applicata in produzione e quindi immutabile: il vincolo si allarga di qui.
ALTER TABLE health_consents DROP CONSTRAINT chk_health_consent_scope;

ALTER TABLE health_consents
    ADD CONSTRAINT chk_health_consent_scope CHECK (scope IN ('steps', 'workouts', 'sleep'));
