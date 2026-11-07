SET LOCAL lock_timeout = '5s';

-- V214__what_the_tester_accepts.sql
--
-- Il percorso del test, a card (07/11, DA-FARE §67b; Luca: «L'NDA va per prima ancora di spuntare le richieste che abbiamo
-- per il beta test», «aggiungi la versione accanto alla data, tanto il testo dell'NDA menzionerà anche sviluppi futuri. e
-- crea anche la tabella agreements»). Prende il posto della V203 del ramo messaggio-tester, che non è mai partita.
--
-- agreements: una riga per card accettata, con la versione del suo testo e il momento. kind è una voce di
-- TesterAgreements.Card: NDA (l'accordo di riservatezza), DAILY, REPORT, SHARE (le tre card del messaggio del test). Una
-- versione nuova di un testo è una riga nuova: quella di prima resta, e dice a quale testo era stato detto sì.
--
-- users.tester_terms_accepted_at e tester_terms_version: il momento in cui l'ultima card è stata accettata, e la versione
-- del percorso di allora. Il cancello dell'ingresso (OnboardingGate) guarda le righe; queste due colonne dicono «tutto
-- accettato» in una riga che ogni pagina legge già.
--
-- CHI CANCELLA, E QUANDO: vanno via con l'account (ON DELETE CASCADE). «Ricomincia da capo» non le tocca: un accordo detto
-- resta detto.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una tabella nuova, vuota, e due colonne vuote.

ALTER TABLE users
    ADD COLUMN tester_terms_accepted_at TIMESTAMPTZ,
    ADD COLUMN tester_terms_version VARCHAR(16);

CREATE TABLE agreements (
    user_id     uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    kind        varchar(16) NOT NULL CHECK (kind IN ('NDA', 'DAILY', 'REPORT', 'SHARE')),
    version     smallint NOT NULL CHECK (version >= 1),
    accepted_at timestamptz NOT NULL DEFAULT now(),
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, kind, version)
);

CREATE TRIGGER trg_agreements_updated_at BEFORE UPDATE ON agreements
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
