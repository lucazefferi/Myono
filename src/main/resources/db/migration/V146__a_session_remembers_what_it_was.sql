SET LOCAL lock_timeout = '5s';

-- V146__a_session_remembers_what_it_was.sql
--
-- Una seduta alleggerita ricorda com'era prima del primo alleggerimento, e com'e' dopo (06/10).
--
-- IL DIFETTO: niente ricordava che una seduta era gia' stata alleggerita. L'unico freno era il numero di prima dello
-- stesso dolore, e non bastava: un dolore che scende a 2 e torna a 5, o che passa e ritorna, riduceva di nuovo le
-- sedute gia' ridotte (10 km, poi 8, poi 6,5); i DOMS proposti due volte toglievano un altro 20%; e una proposta
-- rifiutata bloccava la successiva nella stessa fascia. Luca, 06/10: «Con la tabella».
--
-- COME SI LEGGE: il 20% in meno, o la meta', si conta da km_before o min_before, non da quello che c'e' adesso; se
-- la seduta e' gia' li' o sotto, non si propone niente. La riga vale solo finche' la seduta e' ancora com'era dopo
-- (km_after, min_after): se l'atleta la cambia a mano, quella e' la sua seduta nuova, e la riga non conta piu'.
-- Una modifica che la riporta a com'era prima («annulla») toglie la riga.
--
-- SENZA user_id: la riga e' della seduta, e la proprieta' si controlla nella query unendo planned_sessions. Cosi' se
-- ne va con la seduta, con il reset e con l'account, per cascata.
--
-- RETENTION: quella della seduta (ON DELETE CASCADE). Una riga piccola per seduta alleggerita; nessun lavoro notturno.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una tabella vuota.

CREATE TABLE planned_session_eases (
    session_id  UUID PRIMARY KEY REFERENCES planned_sessions(id) ON DELETE CASCADE,
    km_before   NUMERIC(5, 1),
    min_before  SMALLINT,
    km_after    NUMERIC(5, 1),
    min_after   SMALLINT,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_planned_session_eases_measured CHECK (km_before IS NOT NULL OR min_before IS NOT NULL)
);

-- Ogni riga dice quando e' cambiata, con il trigger di tutte (V104, EveryTableSaysWhenTest): un secondo
-- alleggerimento riscrive la riga con ON CONFLICT DO UPDATE.
CREATE TRIGGER trg_planned_session_eases_updated_at BEFORE UPDATE ON planned_session_eases
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

COMMENT ON TABLE planned_session_eases IS
    'Una seduta alleggerita (dolore, DOMS, una riorganizzazione): com''era prima del primo alleggerimento e com''e'' dopo.';
COMMENT ON COLUMN planned_session_eases.km_before IS 'I km prima del primo alleggerimento: il 20% o la meta'' si contano da qui.';
COMMENT ON COLUMN planned_session_eases.km_after IS
    'I km dopo l''ultimo alleggerimento: se la seduta non e'' piu'' cosi'', l''ha cambiata l''atleta e la riga non conta.';
