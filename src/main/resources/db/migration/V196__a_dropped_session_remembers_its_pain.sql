SET LOCAL lock_timeout = '5s';

-- V196__a_dropped_session_remembers_its_pain.sql
--
-- Una seduta tolta per un dolore ricorda per quale (03/11): la zona e il lato.
--
-- CHIESTO COSI' (Luca, 03/11): «Seduta tolta riappare se dolore passa». «Toglile», la strada di un dolore forte nei primi
-- giorni, salta la seduta (status SKIPPED, skip_reason CHOSE_NOT_TO, la riga resta): niente diceva che era stata tolta
-- per un dolore, e quando il dolore passava - «e' passato», 1 o 2, la X - restava tolta. V194 lo ricorda per le sedute
-- alleggerite (planned_session_eases); una seduta tolta non ha km da ricordare, e una palestra non ne ha nemmeno i minuti,
-- quindi non entra nel vincolo di quella tabella: ha la sua, una riga per seduta.
--
-- COME SI LEGGE: pain_area e pain_side sono il dolore che ha tolto la seduta (la chiave di pain_reports, come in V194).
-- Quando il dolore passa, o scende a 1 o 2, le sedute ancora saltate con CHOSE_NOT_TO, da oggi in avanti e con il suo
-- nome tornano PLANNED sul loro giorno, e la riga se ne va (WeekRearrangementService.restoreAfterPain). Un altro dolore
-- aperto da 3 in su che la carica la tiene tolta e la prende al suo nome. La riaperta con «annulla», o tolta di nuovo per
-- una ragione che non e' un dolore, cancella la riga.
--
-- SENZA user_id: come V146, la riga e' della seduta e la proprieta' si controlla nella query unendo planned_sessions. Al
-- piu' una riga per seduta tolta; la lettura parte dalle sedute dell'atleta e unisce sulla chiave primaria.
--
-- RETENTION: quella della seduta (ON DELETE CASCADE): il reset e l'account la portano via con lei. Nell'export
-- (scripts/export-athlete.sql) con le altre figlie di planned_sessions.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una tabella vuota.

CREATE TABLE planned_session_drops (
    session_id  UUID PRIMARY KEY REFERENCES planned_sessions(id) ON DELETE CASCADE,
    pain_area   VARCHAR(16) NOT NULL,
    pain_side   VARCHAR(5) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_planned_session_drops_pain_area CHECK (pain_area IN ('NECK', 'SHOULDER', 'CHEST', 'UPPER_BACK',
        'LOWER_BACK', 'BICEPS', 'TRICEPS', 'ELBOW', 'WRIST', 'CORE', 'HIP', 'GLUTES', 'QUADS', 'HAMSTRINGS', 'KNEE',
        'CALF', 'ANKLE_FOOT')),
    CONSTRAINT chk_planned_session_drops_pain_side CHECK (pain_side IN ('LEFT', 'RIGHT', 'BOTH', 'NONE'))
);

-- Ogni riga dice quando e' cambiata, con il trigger di tutte (V104, EveryTableSaysWhenTest): un'altra «Toglile» per un
-- altro dolore riscrive la riga con ON CONFLICT DO UPDATE.
CREATE TRIGGER trg_planned_session_drops_updated_at BEFORE UPDATE ON planned_session_drops
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

COMMENT ON TABLE planned_session_drops IS
    'Una seduta tolta per un dolore («Toglile»): passato o sceso a 1-2, torna in programma sul suo giorno.';
COMMENT ON COLUMN planned_session_drops.pain_area IS 'La zona del dolore che ha tolto la seduta.';
COMMENT ON COLUMN planned_session_drops.pain_side IS 'Il lato di quel dolore.';
