SET LOCAL lock_timeout = '5s';

-- V170__the_notes_said_twice.sql
--
-- Le note dette due volte, riunite una volta sola (Luca, 22/10: tre riassunti sullo stesso ginocchio, «note doppie
-- riunite una volta sola»). docs/DECISIONI.md 2026-10-22 (2).
--
-- notes_tidied: gli atleti le cui note di prima del 22/10 sono gia' state riunite (NotesSaidTwice, di notte). Da quel
-- giorno una nota nuova sostituisce da se' quelle sullo stesso argomento, quindi il passo serve una volta per atleta e
-- questa tabella e' come lo sa. Una riga per atleta, senza niente dentro oltre al quando.
--
-- CHI CANCELLA, E QUANDO: con l'atleta (ON DELETE CASCADE), e con il reset dell'account insieme alle note
-- (AccountResetRepository). Il momento in cui l'atleta e' stato riunito e' created_at.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una tabella vuota.

CREATE TABLE notes_tidied (
    user_id    UUID PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TRIGGER trg_notes_tidied_updated_at BEFORE UPDATE ON notes_tidied
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
