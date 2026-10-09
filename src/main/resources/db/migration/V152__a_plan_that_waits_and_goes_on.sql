SET LOCAL lock_timeout = '5s';

-- V152__a_plan_that_waits_and_goes_on.sql
--
-- «Sempre», la pausa e «Modifica il piano», per i piani fatti di schede (DA-FARE §37 L4, decisioni 6 e 8 dell'08/10).
--
-- LA FINESTRA MOBILE. Un piano di schede ha in calendario al piu' quattro settimane davanti; le successive le aggiunge
-- l'apertura della home e la notte (SchedulePlanWindow), a fette, senza modello. written_through e' l'ultimo giorno
-- scritto. Un piano «Sempre» (open_ended) non ha una fine: il suo race_on segue written_through, cosi' race_on resta
-- NOT NULL e ogni lettura che conta le settimane fino alla fine continua a funzionare. Vale anche per i piani a durata
-- fissa: una gara a quaranta settimane scritta tutta in una volta sfonderebbe il tetto delle 200 sedute aperte.
--
-- LA PAUSA. PAUSED nel CHECK dello stato, e nell'indice «un piano di schede aperto»: un piano in pausa e' ancora il
-- piano dell'atleta. paused_on e' il giorno in cui si e' fermato, paused_weeks le settimane ferme finora: alla ripresa
-- la settimana di carico resta quella di prima, e la fine si sposta (una gara no).
--
-- planned_sessions.touched: la seduta che l'atleta ha spostato, cambiato o riaperto. «Modifica il piano» e una scheda
-- cambiata riscrivono solo le sedute da fare e non toccate: quelle spostate, saltate o fatte restano dove sono.
--
-- CHI CANCELLA, E QUANDO: niente di nuovo da cancellare. La finestra non accumula - scrive davanti quello che il tempo
-- consuma - e un piano «Sempre» fermo da tre settimane si chiude da solo (SchedulePlanService.STOP_AFTER_WEEKS) e porta
-- via le sue sedute ancora da fare.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: un vincolo, un indice rifatto, cinque colonne, un indice nuovo.

ALTER TABLE macro_cycles DROP CONSTRAINT chk_macro_cycles_status;
ALTER TABLE macro_cycles ADD CONSTRAINT chk_macro_cycles_status
    CHECK (status IN ('ACTIVE', 'FINISHED', 'ABANDONED', 'MERGED', 'PAUSED'));

DROP INDEX uq_macro_cycles_one_schedule_plan;
CREATE UNIQUE INDEX uq_macro_cycles_one_schedule_plan
    ON macro_cycles (user_id) WHERE kind = 'SCHEDULES' AND status IN ('ACTIVE', 'PAUSED');

ALTER TABLE macro_cycles ADD COLUMN open_ended BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE macro_cycles ADD COLUMN written_through DATE;
ALTER TABLE macro_cycles ADD COLUMN paused_on DATE;
ALTER TABLE macro_cycles ADD COLUMN paused_weeks SMALLINT NOT NULL DEFAULT 0;
ALTER TABLE macro_cycles ADD CONSTRAINT chk_macro_cycles_paused_weeks CHECK (paused_weeks BETWEEN 0 AND 520);

-- La notte cerca i piani da allungare per data: solo quelli di schede aperti, nell'ordine in cui li legge a fette.
CREATE INDEX idx_macro_cycles_schedule_window ON macro_cycles (written_through, id)
    WHERE kind = 'SCHEDULES' AND status = 'ACTIVE';

ALTER TABLE planned_sessions ADD COLUMN touched BOOLEAN NOT NULL DEFAULT false;
