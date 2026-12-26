SET LOCAL lock_timeout = '5s';

-- L'esito di un piano (26/12, docs/lavoro/DA-FARE.md §134 A; docs/DECISIONI.md 2026-12-26 (1)): una riga quando un piano
-- finisce, si lascia o si elimina, con com'è andato. Fino a oggi un piano chiuso teneva solo le sedute, e un piano eliminato
-- nemmeno quelle: le fatte perdevano il legame, e la gara e i test non dicevano più di quale preparazione erano il risultato.
--
-- Chi la scrive: PlanOutcomes, ogni notte per i piani finiti o lasciati che non l'hanno ancora, e prima di eliminare un
-- piano (anche aperto, come DELETED). Un piano fuso in un altro (MERGED) non ne ha: continua nell'altro.
--
-- Chi la legge: per ora nessuna pagina. È la storia dell'atleta, e con il suo consenso alle analisi
-- (users.research_consent_at, V305) i numeri entrano negli studi del team, senza il nome; mai nel coach.
--
-- CHI CANCELLA, E QUANDO: è la storia dell'atleta e resta finché resta l'account (ON DELETE CASCADE da users); «Ricomincia
-- da zero» la toglie con i piani. plan_id non ha una chiave esterna apposta: il piano si può eliminare e l'esito resta.
--
-- QUANTO PESA: una riga per piano chiuso. La prima notte scrive i piani già chiusi, poi qualcuno al mese per atleta.
-- Niente di personale nella migrazione.

CREATE TABLE plan_outcomes (
    id               UUID PRIMARY KEY,
    user_id          UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    plan_id          UUID NOT NULL,
    -- Come è finito: la gara passata o la fine raggiunta, lasciato a metà, eliminato.
    ending           VARCHAR(10) NOT NULL,
    ended_on         DATE NOT NULL,
    kind             VARCHAR(10) NOT NULL,
    purposes         VARCHAR(160) NOT NULL,
    discipline       VARCHAR(20),
    goal             VARCHAR(20),
    started_on       DATE NOT NULL,
    planned_end_on   DATE NOT NULL,
    weeks            SMALLINT NOT NULL,
    days_per_week    SMALLINT,
    -- Le sedute del piano fino al giorno in cui è finito: quelle da fare dopo escono dal calendario alla chiusura.
    sessions_due     INTEGER NOT NULL,
    sessions_done    INTEGER NOT NULL,
    sessions_skipped INTEGER NOT NULL,
    -- Gli allenamenti che hanno fatto quelle sedute: il carico del piano.
    done_minutes     INTEGER NOT NULL,
    done_km          NUMERIC(8, 1) NOT NULL,
    done_load        NUMERIC(9, 1) NOT NULL,
    target_time_s    INTEGER,
    -- Il tempo della gara collegata al piano, se ha un risultato.
    race_time_s      INTEGER,
    -- I risultati dei test dai 60 giorni prima dell'inizio alla fine (PlanTests.STILL_FRESH_DAYS): il primo è il
    -- «prima», l'ultimo il «dopo». [{on, sport, duration_s, distance_m, squat_kg, bench_kg, deadlift_kg}]
    tests            JSONB NOT NULL DEFAULT '[]',
    -- I dolori detti durante il piano e ancora aperti alla fine, quelli passati nel frattempo, gli infortuni cominciati.
    pains_open       INTEGER NOT NULL,
    pains_passed     INTEGER NOT NULL,
    injuries_started INTEGER NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uq_plan_outcomes_plan UNIQUE (plan_id),
    CONSTRAINT chk_plan_outcomes_ending CHECK (ending IN ('FINISHED', 'ABANDONED', 'DELETED')),
    CONSTRAINT chk_plan_outcomes_kind CHECK (kind IN ('GENERATED', 'SCHEDULES'))
);

CREATE INDEX idx_plan_outcomes_user ON plan_outcomes (user_id, ended_on);

CREATE TRIGGER trg_plan_outcomes_updated_at BEFORE UPDATE ON plan_outcomes
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
