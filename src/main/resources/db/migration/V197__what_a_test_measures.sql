-- Il risultato di un test (03/11, docs/lavoro/SCHEDE-A-BLOCCHI.md §3.4): oltre a tempo, distanza, frequenza e dislivello
-- delle gare, il secondo tempo del test del nuoto (i 200 m, dopo i 400) e le tre alzate del test di forza (la serie
-- migliore: chili e ripetizioni). Colonne nuove e vuote: le righe che ci sono restano come sono.
SET LOCAL lock_timeout = '5s';

ALTER TABLE athlete_results
    ADD COLUMN split_s INTEGER,
    ADD COLUMN squat_kg NUMERIC(5,1),
    ADD COLUMN squat_reps SMALLINT,
    ADD COLUMN bench_kg NUMERIC(5,1),
    ADD COLUMN bench_reps SMALLINT,
    ADD COLUMN deadlift_kg NUMERIC(5,1),
    ADD COLUMN deadlift_reps SMALLINT,
    -- Che cosa l'atleta ha risposto alla proposta del passo nuovo dal test: applicata o lasciata (null: non ancora).
    ADD COLUMN pace_decision VARCHAR(8),
    ADD CONSTRAINT chk_athlete_results_pace_decision CHECK (pace_decision IS NULL OR pace_decision IN ('APPLIED', 'KEPT')),
    ADD CONSTRAINT chk_athlete_results_split CHECK (split_s IS NULL OR split_s BETWEEN 1 AND 36000),
    ADD CONSTRAINT chk_athlete_results_lifts CHECK (
        (squat_kg IS NULL OR (squat_kg > 0 AND squat_kg <= 500))
        AND (bench_kg IS NULL OR (bench_kg > 0 AND bench_kg <= 500))
        AND (deadlift_kg IS NULL OR (deadlift_kg > 0 AND deadlift_kg <= 500))
        AND (squat_reps IS NULL OR squat_reps BETWEEN 1 AND 30)
        AND (bench_reps IS NULL OR bench_reps BETWEEN 1 AND 30)
        AND (deadlift_reps IS NULL OR deadlift_reps BETWEEN 1 AND 30));
