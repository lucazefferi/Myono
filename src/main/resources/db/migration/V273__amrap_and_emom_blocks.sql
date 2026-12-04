SET LOCAL lock_timeout = '5s';

-- AMRAP ed EMOM dal vivo (04/12, Luca: «Fai 40 lotto 4»; docs/DECISIONI.md 2026-12-04 (5)).
--
-- training_plan_blocks.timing: come si usa il tempo di un blocco a tempo. «AMRAP» è la finestra di un «più giri possibile»:
-- un blocco senza stazione né esercizio, e i blocchi che lo seguono sono il giro, che si ripete fino allo scadere. «EMOM» è
-- un minuto (o la finestra scritta) con dentro un esercizio: il tocco dice fatto, e il resto del minuto è riposo. Null per
-- ogni altro blocco. Un segno scritto e non una regola sulla forma, perché la forma inganna: nell'Hyrox un blocco a tempo
-- senza stazione è una corsa a tempo, e il vogatore di cinque minuti del riscaldamento sembra un minuto di EMOM.
--
-- workout_block_reps.rounds: i giri fatti in un AMRAP, contati dal vivo con «Giro completato»; null per ogni altra serie.
--
-- Le schede già scritte dal catalogo (from_workout, V252) prendono il segno dall'allenamento da cui vengono: le finestre
-- degli AMRAP (lavoro a tempo senza nome) e i minuti degli EMOM (lavoro a tempo con un esercizio o una stazione). Sono gli id
-- del catalogo (src/main/resources/catalogo/allenamenti.json), niente di personale.
--
-- Chi cancella da qui: nessuno a parte. Sono colonne di righe che sono già la storia dell'atleta (la scheda e le sue
-- sedute): se ne vanno con la riga, con la scheda, con l'account (ON DELETE CASCADE già sulle tabelle).
ALTER TABLE training_plan_blocks
    ADD COLUMN timing VARCHAR(5),
    ADD CONSTRAINT chk_training_plan_blocks_timing CHECK (timing IS NULL OR timing IN ('AMRAP', 'EMOM'));

ALTER TABLE workout_block_reps
    ADD COLUMN rounds SMALLINT,
    ADD CONSTRAINT chk_workout_block_reps_rounds CHECK (rounds IS NULL OR rounds BETWEEN 0 AND 999);

UPDATE training_plan_blocks b SET timing = 'AMRAP'
FROM training_plans p
WHERE b.plan_id = p.id
  AND split_part(p.from_workout, ':', 1) IN ('cf_amrap_pull_push_squat', 'cf_amrap_row_wall_ball_burpee',
      'cf_amrap_gymnastics', 'hyrox_amrap_run_ski_row', 'hyrox_amrap_carry_lunges_wall_balls',
      'hyrox_home_amrap_squats_rows_burpees')
  AND b.kind = 'WORK' AND b.measure = 'TIME' AND b.station IS NULL AND b.catalog_id IS NULL;

UPDATE training_plan_blocks b SET timing = 'EMOM'
FROM training_plans p
WHERE b.plan_id = p.id
  AND split_part(p.from_workout, ':', 1) IN ('cf_emom_swing_burpee', 'cf_emom_power_clean', 'cf_emom_wall_ball_bar_row',
      'hyrox_emom_wall_balls_burpees')
  AND b.kind = 'WORK' AND b.measure = 'TIME' AND (b.station IS NOT NULL OR b.catalog_id IS NOT NULL);
