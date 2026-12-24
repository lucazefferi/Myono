SET LOCAL lock_timeout = '5s';

-- La variante di un esercizio (Luca, 23/12: «ogni esercizio ha uno storico diverso per le varianti, tipo "push down cavo,
-- variante braccio singolo"»; docs/DECISIONI.md, 24/12/2026, la variante). Un testo libero scritto dall'atleta in seduta:
-- l'esercizio resta quello del catalogo (foto, muscoli, cautele), ma lo storico, i record e il trend sono della variante
-- (ExerciseKey). Sulla riga della seduta dice com'è stato fatto quel giorno; sulla riga della scheda, come parte la
-- prossima seduta.
--
-- Il vincolo tiene il testo come lo scrive ExerciseVariant.clean: mai vuoto, senza spazi ai bordi e senza «|», che nella
-- chiave dello storico separa la variante dall'esercizio. QUANTO PESA: due colonne senza valore, niente da riscrivere;
-- il controllo del vincolo legge le righe una volta. L'indice è solo sulle righe con una variante, cioè quasi nessuna.

ALTER TABLE workout_exercise_notes
    ADD COLUMN variant VARCHAR(40)
        CONSTRAINT workout_exercise_notes_variant_clean
        CHECK (variant <> '' AND variant = btrim(variant) AND position('|' IN variant) = 0);

ALTER TABLE training_plan_exercises
    ADD COLUMN variant VARCHAR(40)
        CONSTRAINT training_plan_exercises_variant_clean
        CHECK (variant <> '' AND variant = btrim(variant) AND position('|' IN variant) = 0);

CREATE INDEX workout_exercise_notes_with_variant ON workout_exercise_notes (session_id) WHERE variant IS NOT NULL;
