SET LOCAL lock_timeout = '5s';

-- Un allenamento ancora aperto dopo la mezzanotte si dice in chat (Luca, 15/11: «si deve mandare un messaggio anche in chat
-- dicendo: hai ancora questo allenamento aperto, se passata la mezzanotte. E col comando che rimanda a quell'allenamento
-- aperto, così l'utente può chiuderlo e modificarlo e inserire i dati giusti»). docs/DECISIONI.md 2026-11-15 (6).
-- Istantanea; nessun dato personale.

-- 1. Il motivo nuovo nel CHECK di coach_nudges.kind: una riga per atleta e per allenamento, che tiene il messaggio scritto una
--    volta sola.
ALTER TABLE coach_nudges DROP CONSTRAINT coach_nudges_kind_check;

ALTER TABLE coach_nudges
    ADD CONSTRAINT coach_nudges_kind_check CHECK (kind IN ('PAIN_PROPOSAL', 'DOMS_PROPOSAL', 'TEST_RESULT', 'SHORT_NIGHT',
                                                           'FUEL_FOR_TODAY', 'NO_MEAL_YET', 'ANNOUNCEMENT', 'TEST_MISSED',
                                                           'EFFORT', 'WEIGH_TODAY', 'WEEK_SETUP', 'TODAY_PLAN',
                                                           'DAY_OPEN', 'DAY_CLOSE', 'CHECKUP_REPLY', 'OPEN_WORKOUT'));

-- 2. La registrazione dal vivo che un atleta ha aperta sul telefono. Fino a qui il server non ne sapeva niente finché non
--    arrivava «Salva allenamento»: la copia sta nella memoria del browser. Per poterlo dire in chat la pagina lo dice al
--    server a START, con il minimo: la chiave della registrazione, lo sport, quando è iniziata e la seduta in programma da
--    cui è partita. MAI la posizione, i metri o il tempo: quelli restano sul telefono fino al salvataggio.
--
--    Chi cancella da qui, e quando: «Salva allenamento» e «Elimina» tolgono la riga; chi la legge e la trova più vecchia di
--    48 ore la toglie (oltre, la copia sul telefono è scaduta e il server non accetterebbe quell'inizio); e se ne va con
--    l'account. Una riga al più per atleta - il telefono tiene una registrazione sola - quindi la tabella non cresce col
--    tempo, e non ha un lavoro notturno suo.
--
--    planned_session_id non è una chiave esterna: è l'id che la pagina aveva nell'indirizzo, e chi lo usa lo cerca per
--    atleta (findByIdAndUserId); una seduta cancellata nel frattempo vuol dire solo «senza nome».
CREATE TABLE open_live_recordings (
    user_id            uuid PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    client_key         uuid NOT NULL,
    sport              varchar(10) NOT NULL CHECK (sport IN ('RUNNING', 'TRAIL', 'CYCLING', 'WALKING', 'HIKING', 'OTHER')),
    planned_session_id uuid,
    started_at         timestamptz NOT NULL,
    created_at         timestamptz NOT NULL DEFAULT now(),
    updated_at         timestamptz NOT NULL DEFAULT now()
);

CREATE TRIGGER trg_open_live_recordings_updated_at BEFORE UPDATE ON open_live_recordings
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
