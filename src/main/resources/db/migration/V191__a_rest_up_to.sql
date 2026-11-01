SET LOCAL lock_timeout = '5s';

-- Un recupero scritto come intervallo, «90/120» (01/11, un tester: «sui recuperi [...] sembra non ci stia il recupero
-- segnato tipo così "90/120"»). Nessun dato personale.
--
-- rest_seconds resta il recupero da cui parte il timer, il più corto; rest_up_to_seconds è il più lungo, o null per un
-- recupero solo, cioè ogni serie di prima. La serie della seduta copia l'uno e l'altro dalla scheda all'inizio, come il
-- recupero e il carico del piano, per dire «90-120» sopra la scatola.
--
-- Chi cancella: sono colonne di una serie, e vanno via con la serie, la scheda, la seduta o l'account.
ALTER TABLE training_plan_sets
    ADD COLUMN rest_up_to_seconds SMALLINT,
    ADD CONSTRAINT chk_plan_set_rest_up_to CHECK (rest_up_to_seconds IS NULL
        OR (rest_up_to_seconds BETWEEN 0 AND 3600 AND rest_seconds IS NOT NULL AND rest_up_to_seconds > rest_seconds));

ALTER TABLE workout_set_logs
    ADD COLUMN planned_rest_up_to_seconds SMALLINT,
    ADD CONSTRAINT chk_workout_set_log_rest_up_to CHECK (planned_rest_up_to_seconds IS NULL
        OR planned_rest_up_to_seconds BETWEEN 0 AND 3600);
