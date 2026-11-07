SET LOCAL lock_timeout = '5s';

-- V214__what_the_tester_accepts.sql
--
-- Il percorso del test, a card (07/11, DA-FARE §67b; Luca: «L'NDA va per prima ancora di spuntare le richieste che abbiamo
-- per il beta test», «aggiungi la versione accanto alla data, tanto il testo dell'NDA menzionerà anche sviluppi futuri. e
-- crea anche la tabella agreements»). Prende il posto della V203 del ramo messaggio-tester, che non è mai partita.
--
-- agreements: una riga per card accettata, con la versione del suo testo e il momento. kind è una voce di
-- TesterAgreements.Card: NDA (l'accordo di riservatezza), DAILY, REPORT, SHARE (le tre card del messaggio del test). Una
-- versione nuova di un testo è una riga nuova: quella di prima resta, e dice a quale testo era stato detto sì. Con la riga,
-- chi ha accettato: l'email dell'account, e sulla riga dell'NDA nome, cognome e data di nascita scritti da lui (Luca, 07/11:
-- «Non può aver senso fargli inserire anche nome, cognome e data di nascita nell'NDA, se no noi abbiamo solo una mail
-- che può essere di chiunque»).
--
-- users.tester_terms_accepted_at e tester_terms_version: il momento in cui l'ultima card è stata accettata, e la versione
-- del percorso di allora. Il cancello dell'ingresso (OnboardingGate) guarda le righe; queste due colonne dicono «tutto
-- accettato» in una riga che ogni pagina legge già.
--
-- CHI CANCELLA, E QUANDO: le righe NON se ne vanno con l'account (Luca, 07/11: «i dati di chi ha accettato e quando devono
-- rimanere anche a noi disponibili per tutelarci»): ON DELETE SET NULL, e restano con l'email, il nome, la data di nascita, la
-- versione e il momento, come prova dell'accordo (art. 17.3.e GDPR: la difesa di un diritto in giudizio). Le cancella la
-- pulizia notturna dieci anni dopo l'accettazione, solo quelle di un account che non c'è più (TesterAgreements.purgeOld, a
-- fette). «Ricomincia da capo» non le tocca. L'informativa privacy lo dice (versione 1.26).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una tabella nuova, vuota, e due colonne vuote.

ALTER TABLE users
    ADD COLUMN tester_terms_accepted_at TIMESTAMPTZ,
    ADD COLUMN tester_terms_version VARCHAR(16);

CREATE TABLE agreements (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     uuid REFERENCES users(id) ON DELETE SET NULL,
    email       varchar(320) NOT NULL,
    first_name  varchar(60),
    last_name   varchar(60),
    birth_date  date,
    kind        varchar(16) NOT NULL CHECK (kind IN ('NDA', 'DAILY', 'REPORT', 'SHARE')),
    version     smallint NOT NULL CHECK (version >= 1),
    accepted_at timestamptz NOT NULL DEFAULT now(),
    created_at  timestamptz NOT NULL DEFAULT now(),
    updated_at  timestamptz NOT NULL DEFAULT now(),
    -- L'NDA dice sempre chi l'ha accettato.
    CHECK (kind <> 'NDA' OR (first_name IS NOT NULL AND last_name IS NOT NULL AND birth_date IS NOT NULL))
);

-- Una riga per atleta, card e versione: il doppio tocco ne scrive una (ON CONFLICT). Solo finché l'account c'è.
CREATE UNIQUE INDEX uq_agreements_user_kind_version ON agreements (user_id, kind, version) WHERE user_id IS NOT NULL;

-- La pulizia notturna cerca le righe di un account che non c'è più, per data.
CREATE INDEX idx_agreements_orphans ON agreements (accepted_at) WHERE user_id IS NULL;

CREATE TRIGGER trg_agreements_updated_at BEFORE UPDATE ON agreements
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
