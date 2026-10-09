SET LOCAL lock_timeout = '5s';

-- V150__a_plan_made_of_schedules.sql
--
-- Il piano fatto di schede: un piano che e' la settimana tipo dell'atleta - ogni giorno zero, una o due schede - ripetuta
-- per quattro, otto o dodici settimane, o fino a una gara.
--
-- CHIESTO COSI' (Luca, 08/10): «vorrei fare si' che un piano di allenamento non sia altro che una o piu' schede protratte
-- nel tempo per x settimane o per un tempo indefinito e che volendo possano portare ad un obiettivo». DA-FARE §37, lotto
-- L2, decisioni 1, 5, 7 e 9. I piani che scrive Hybrx (il generatore) restano come sono: stessa tabella, un tipo in piu'.
--
-- macro_cycles.kind: GENERATED per tutti i piani che ci sono, ed e' quello che sono. Un piano di schede non e' mai un
-- blocco del generatore (goal IS NULL): cosi' uq_macro_cycles_one_active_race, MacroCycleService.current e il programma
-- non lo vedono. Uno solo aperto per atleta (decisione 7): lo tiene un indice parziale, che rifiuta il secondo anche con
-- due richieste nello stesso istante.
--
-- UNIQUE (user_id, id) su macro_cycles e' cio' a cui punta la chiave composta dei giorni, come i blocchi con le schede
-- (V149): una riga porta l'atleta del suo piano e della sua scheda, e il database rifiuta la scheda di un altro.
--
-- planned_sessions.plan_day: il giorno per cui il piano ha scritto la seduta. La seduta si sposta, il giorno resta: e'
-- cosi' che la pagina del piano sa che il giovedi' e' stato occupato da altro, e che riscrivendo non si rimette una
-- seduta che l'atleta ha gia' spostato.
--
-- CHI CANCELLA, E QUANDO: nessuna pulizia. I giorni sono il piano, e vanno via con lui (ON DELETE CASCADE), con la
-- scheda (CASCADE: una scheda si elimina solo quando nessun piano aperto la usa, lo controlla il servizio; un RESTRICT
-- bloccherebbe per sempre le schede dei piani chiusi), con il reset e con l'account. Al piu' quattordici per piano
-- (sette giorni, due posti).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: due colonne, quattro vincoli, una tabella vuota.

ALTER TABLE macro_cycles ADD COLUMN kind VARCHAR(10) NOT NULL DEFAULT 'GENERATED';
ALTER TABLE macro_cycles ADD CONSTRAINT chk_macro_cycles_kind CHECK (kind IN ('GENERATED', 'SCHEDULES'));
ALTER TABLE macro_cycles ADD CONSTRAINT chk_macro_cycles_schedules_no_goal CHECK (kind = 'GENERATED' OR goal IS NULL);
ALTER TABLE macro_cycles ADD CONSTRAINT uq_macro_cycles_user_cycle UNIQUE (user_id, id);
CREATE UNIQUE INDEX uq_macro_cycles_one_schedule_plan
    ON macro_cycles (user_id) WHERE kind = 'SCHEDULES' AND status = 'ACTIVE';

CREATE TABLE macro_cycle_days (
    id          UUID PRIMARY KEY,
    user_id     UUID NOT NULL,
    cycle_id    UUID NOT NULL,
    weekday     SMALLINT NOT NULL,
    slot        SMALLINT NOT NULL,
    plan_id     UUID NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_macro_cycle_days_cycle
        FOREIGN KEY (user_id, cycle_id) REFERENCES macro_cycles(user_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_macro_cycle_days_plan
        FOREIGN KEY (user_id, plan_id) REFERENCES training_plans(user_id, id) ON DELETE CASCADE,
    CONSTRAINT chk_macro_cycle_days_weekday CHECK (weekday BETWEEN 1 AND 7),
    CONSTRAINT chk_macro_cycle_days_slot CHECK (slot BETWEEN 1 AND 2),
    CONSTRAINT uq_macro_cycle_days_slot UNIQUE (cycle_id, weekday, slot),
    -- La stessa scheda due volte nello stesso giorno non e' una settimana: e' un errore di battitura.
    CONSTRAINT uq_macro_cycle_days_plan_once UNIQUE (cycle_id, weekday, plan_id)
);

-- Le chiavi esterne hanno il loro indice, e partono da user_id: il piano legge i suoi giorni, la scheda chi la usa.
CREATE INDEX idx_macro_cycle_days_owner ON macro_cycle_days (user_id, cycle_id, weekday, slot);
CREATE INDEX idx_macro_cycle_days_plan ON macro_cycle_days (user_id, plan_id);

CREATE TRIGGER trg_macro_cycle_days_updated_at BEFORE UPDATE ON macro_cycle_days
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE planned_sessions ADD COLUMN plan_day DATE;
