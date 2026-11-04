SET LOCAL lock_timeout = '5s';

-- V202__every_release_has_a_number.sql
--
-- Il numero della versione accanto al logo (Luca, 04/11: «affianco a logo [...] numero della versione attualmente installata
-- senza grassetto in grigio. Ogni push che aggiorna una versione deve aggiornare anche quel numero»; alla domanda, la versione
-- del sito). Una riga per ogni versione che parte: la chiave e' il commit da cui e' costruita (RAILWAY_GIT_COMMIT_SHA, o
-- l'ora della build fuori da Railway), il numero lo da' la sequenza. Lo stesso commit ridistribuito ritrova la sua riga e il
-- suo numero; un commit nuovo prende il successivo. Il numero lo scrive il database e non un file nel repository: un file
-- riscritto a ogni commit sarebbe un conflitto a ogni rebase, e la build su Railway non vede la storia di git.
--
-- Chi cancella da qui, e quando: nessuno, di proposito. Una riga per rilascio, qualche centinaio l'anno, nessun dato di un
-- atleta; togliere una riga farebbe tornare indietro il numero di una versione rimessa in produzione.
-- Nessun atleta: niente user_id, e cancellare un account non tocca questa tabella (EveryTableGoesWithTheAccountTest).
CREATE TABLE app_releases (
    number     INTEGER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    build_key  VARCHAR(64) NOT NULL,
    -- Quando la versione e' partita la prima volta.
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_app_releases_build_key UNIQUE (build_key)
);

CREATE TRIGGER trg_app_releases_updated_at BEFORE UPDATE ON app_releases
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
