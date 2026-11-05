SET LOCAL lock_timeout = '5s';

-- V206__the_coach_writes_first.sql
--
-- I messaggi che il coach scrive in chat da solo, con le parole di Java e senza il modello (05/11, Luca: «L'importante è
-- che siano messaggi sempre gestiti da Java, quindi che non costano calcolo. E poi, se l'utente risponde con un testo a
-- quei messaggi, allora lì deve subentrare il modello»): la proposta di alleggerire per un dolore o per i DOMS, il risultato
-- di un test da scrivere, una notte corta, il cibo di un giorno di allenamento, un pasto non registrato entro le 13.
-- Il messaggio sta in chat_messages come ogni altro; qui c'è solo il segno che per quel motivo è già stato scritto, così
-- ogni motivo parla una volta (CoachNudges, CoachNudgeRepository.claim).
--
-- kind: il motivo, un valore di CoachNudges.Kind.
-- subject: di che cosa, per quel motivo: il giorno (2026-11-05) o il giorno con la zona del dolore, o l'id del test.
--
-- CHI CANCELLA, E QUANDO: serve finché il motivo può tornare - il giorno stesso, e un test per i tre giorni in cui si chiede
-- il risultato - e dopo 30 giorni la cancella il lavoro notturno (CoachNudges.purgeOld, a fette). Se ne va con
-- l'account (ON DELETE CASCADE) e con «ricomincia da capo» (AccountResetRepository), insieme alla chat.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una tabella nuova, vuota.

CREATE TABLE coach_nudges (
    user_id  uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    kind     varchar(20) NOT NULL CHECK (kind IN ('PAIN_PROPOSAL', 'DOMS_PROPOSAL', 'TEST_RESULT', 'SHORT_NIGHT',
                                                  'FUEL_FOR_TODAY', 'NO_MEAL_YET')),
    subject  varchar(80) NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, kind, subject)
);

-- La pulizia notturna cerca per data, di tutti gli atleti.
CREATE INDEX idx_coach_nudges_created_at ON coach_nudges (created_at);

CREATE TRIGGER trg_coach_nudges_updated_at BEFORE UPDATE ON coach_nudges
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
