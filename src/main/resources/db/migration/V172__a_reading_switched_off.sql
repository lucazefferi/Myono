SET LOCAL lock_timeout = '5s';

-- Le letture che l'atleta ha spento dalla pagina «I tuoi consensi» (23/10).
--
-- Una riga per lettura spenta, nessuna per quella accesa: spegnere scrive, riaccendere cancella. Non è il consenso,
-- che resta in health_consents con la sua data: chi spegne ferma la lettura, e quello che è già arrivato resta
-- (Luca: «Ferma solo la lettura»). Per cancellare c'è «Elimina i dati importati», che ritira anche i consensi.
--
-- what:
--   steps     i passi del giorno
--   energy    le calorie attive e a riposo, che viaggiano con i passi
--   sleep     le notti
--   workouts  gli allenamenti
--   location  il GPS durante la corsa e le ripetute: la posizione resta sul telefono, e spento si corre a tempo
--
-- Chi cancella: l'account, per cascata. «Ricomincia da zero» la tiene: è una preferenza, non un dato registrato,
-- come le discipline (AccountResetTest.DELIBERATELY_KEPT). Al più cinque righe per atleta.
CREATE TABLE phone_reads_off (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    what    VARCHAR(16) NOT NULL,
    off_at  TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, what),
    CONSTRAINT chk_phone_reads_off_what CHECK (what IN ('steps', 'energy', 'sleep', 'workouts', 'location'))
);

CREATE TRIGGER trg_phone_reads_off_updated_at BEFORE UPDATE ON phone_reads_off
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
