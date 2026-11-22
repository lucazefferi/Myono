SET LOCAL lock_timeout = '5s';

-- Le pagine «Utenti» e «App», solo per gli admin (docs/DECISIONI.md 2026-11-21 (8), regole 9 e 10; 2026-11-22 (6), punti 7
-- e 8; lotti 2 e 7 di docs/lavoro/DA-FARE.md §97). Tre tabelle nuove, vuote.
--
-- 1. account_changes: ogni cambio che un admin fa a un account dalla pagina «Utenti» (il piano, l'attivazione). Chi
--    (actor_id), a chi (user_id), cosa (what), prima e dopo (before_value, after_value), quando (created_at). Per id e mai
--    con l'email (regola 9: «per id e mai con l'email nel registro»).
--    CHI CANCELLA, E QUANDO: è la storia dell'account e resta finché resta l'account: se ne va con lui (user_id ON DELETE
--    CASCADE). Chi l'ha fatto è un'altra persona: quando l'admin cancella il suo account la riga resta all'atleta, senza chi
--    (actor_id ON DELETE SET NULL), e l'export dell'atleta non la nomina (scripts/export-athlete.sql). «Ricomincia da capo»
--    non la tocca: non è un dato che l'atleta ha scritto (AccountResetTest.DELIBERATELY_KEPT).
--
-- 2. app_opens: quante volte un atleta ha aperto l'app in un giorno. Una riga per atleta e per giorno con il numero, e
--    nient'altro: nessuna ora, nessun indirizzo, nessun dispositivo. Il giorno è quello di Roma (AppOpens.ZONE). Un'apertura
--    è la prima pagina intera dopo almeno mezz'ora di silenzio (AppOpens), quindi al più qualche riga scritta al giorno per
--    atleta, mai una per richiesta.
--    CHI CANCELLA, E QUANDO: la pulizia della notte, novanta giorni dopo (AppOpens.purgeAtNight, a fette con SlicedPurge),
--    come il registro delle chiamate al modello; e l'account, con il CASCADE. «Ricomincia da capo» no, come ai_calls.
--
-- 3. feature_uses: quante volte una funzione è stata usata in un giorno, SENZA CHI: nessun id, nessuna email (regola 10).
--    Le chiavi sono quelle di UsedFeature, mai un valore che arriva da una richiesta, e il CHECK le tiene: le funzioni che non
--    lasciano una riga loro (aprire «Riorganizza la settimana», aprire «Nuovo piano», una scheda letta da una foto), il
--    dispositivo di un'apertura, e i limiti toccati per piano.
--    CHI CANCELLA, E QUANDO: la pulizia della notte, novanta giorni dopo (FeatureUses.purgeAtNight, a fette). Non è di
--    nessun atleta, quindi l'account non la tocca (EveryTableGoesWithTheAccountTest, CLEARED_BY_HAND).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: tre tabelle nuove, vuote.

CREATE TABLE account_changes (
    id           UUID PRIMARY KEY,
    user_id      UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    actor_id     UUID REFERENCES users(id) ON DELETE SET NULL,
    what         VARCHAR(16) NOT NULL,
    before_value VARCHAR(16),
    after_value  VARCHAR(16) NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_account_changes_what CHECK (what IN ('PLAN', 'STATUS'))
);

CREATE INDEX idx_account_changes_user ON account_changes (user_id, created_at DESC);
-- La chiave esterna di chi l'ha fatto ha il suo indice: cancellare un admin la cerca qui (EveryForeignKeyIsIndexedTest).
CREATE INDEX idx_account_changes_actor ON account_changes (actor_id);

CREATE TRIGGER trg_account_changes_updated_at BEFORE UPDATE ON account_changes
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

CREATE TABLE app_opens (
    user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    day        DATE NOT NULL,
    opens      INTEGER NOT NULL DEFAULT 1 CHECK (opens > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, day)
);

-- La pulizia della notte e la pagina «App» cercano per giorno, di tutti gli atleti.
CREATE INDEX idx_app_opens_day ON app_opens (day);

CREATE TRIGGER trg_app_opens_updated_at BEFORE UPDATE ON app_opens
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

CREATE TABLE feature_uses (
    day        DATE NOT NULL,
    feature    VARCHAR(32) NOT NULL,
    uses       INTEGER NOT NULL CHECK (uses > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (day, feature),
    CONSTRAINT chk_feature_uses_feature CHECK (feature IN (
        'REPLAN_OPENED', 'PLAN_FORM_OPENED', 'CARD_PHOTO_READ',
        'OPEN_IPHONE', 'OPEN_ANDROID', 'OPEN_WEB',
        'LIMIT_FREE_QUESTIONS', 'LIMIT_FREE_PHOTOS', 'LIMIT_FREE_SPEND',
        'LIMIT_TRIAL_QUESTIONS', 'LIMIT_TRIAL_PHOTOS', 'LIMIT_TRIAL_SPEND',
        'LIMIT_PRO_QUESTIONS', 'LIMIT_PRO_PHOTOS', 'LIMIT_PRO_SPEND',
        'LIMIT_PREMIUM_QUESTIONS', 'LIMIT_PREMIUM_PHOTOS', 'LIMIT_PREMIUM_SPEND'))
);

CREATE TRIGGER trg_feature_uses_updated_at BEFORE UPDATE ON feature_uses
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
