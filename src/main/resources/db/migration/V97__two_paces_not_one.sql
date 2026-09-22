-- V97__two_paces_not_one.sql
--
-- Il passo sono due numeri, non uno.
--
-- RIFERITO COSI': "non vedo dove chiedere passo su km secco, passo di 5km (facoltativo)". La V96
-- aveva una colonna sola, chiamata "il passo che tieni di solito", e quella domanda non ha una
-- risposta: il passo che tieni dipende da quanto corri. Un 3:40 sul chilometro secco e un 3:40 sui
-- cinque chilometri sono due atleti diversi, e la distanza fra i due numeri e' esattamente cio' che
-- dice se uno e' veloce o se e' resistente.
--
-- E' anche la ragione per cui servono tutti e due per stimare un livello: con un numero solo si
-- puo' collocare l'atleta su una tabella, con due si puo' capire su quale tabella collocarlo.
--
-- IL KM SECCO E' QUELLO CHE SI SA. Chiunque corra sa piu' o meno a che passo fa un chilometro
-- tirato; il tempo sui cinque e' una cosa che si sa se la si e' misurata, quindi e' facoltativo
-- dichiarato (lo dice la schermata) e non solo nullable.
--
-- LA RINOMINA. typical_pace_s_km diventa pace_1k_s_km: la colonna della V96 conteneva gia' quel
-- numero, cambia solo il nome che ne dice la verita'. La V96 e' applicata in produzione e non si
-- tocca - le migrazioni applicate sono immutabili - quindi il nome giusto arriva da qui.
--
-- ADDITIVA NEI FATTI: nessuna riga cambia valore, una colonna cambia nome e una nasce nulla.
--
-- NIENTE DATI PERSONALI QUI DENTRO.

ALTER TABLE user_disciplines
    RENAME COLUMN typical_pace_s_km TO pace_1k_s_km;

-- Il vincolo segue il nome, o resta a parlare di una colonna che non esiste piu'.
ALTER TABLE user_disciplines
    RENAME CONSTRAINT chk_user_disciplines_pace TO chk_user_disciplines_pace_1k;

ALTER TABLE user_disciplines
    ADD COLUMN pace_5k_s_km SMALLINT;

ALTER TABLE user_disciplines
    ADD CONSTRAINT chk_user_disciplines_pace_5k
        CHECK (pace_5k_s_km IS NULL OR pace_5k_s_km BETWEEN 120 AND 900);

COMMENT ON COLUMN user_disciplines.pace_1k_s_km IS
    'Il passo sul chilometro secco, in secondi. Quello che chiunque corra sa piu'' o meno dire.';
COMMENT ON COLUMN user_disciplines.pace_5k_s_km IS
    'Il passo sui cinque chilometri, in secondi. Facoltativo dichiarato: lo sa chi l''ha misurato, '
    'e la distanza fra questo e il km secco dice se l''atleta e'' veloce o resistente.';
