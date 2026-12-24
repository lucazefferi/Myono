SET LOCAL lock_timeout = '5s';

-- La scheda ricorda «Braccio singolo» / «Gamba singola» (Luca, 23/12: «Scheda deve memorizzare braccio singolo e metterlo
-- già di default alla prossima esecuzione»; docs/DECISIONI.md, 24/12/2026, la seduta). Da qui la casella spuntata in seduta
-- scrive anche l'esercizio della scheda (WorkoutSessionService.singleLimb). Questa migrazione porta sulla scheda le caselle
-- spuntate PRIMA: per ogni esercizio di una scheda conta l'ultima seduta in cui è stato fatto, e non una in cui era
-- sostituito per oggi.
--
-- SOLO VERSO «SÌ»: una scheda che lo dice già resta com'è. QUANTO PESA: legge una volta le righe degli esercizi fatti e
-- riscrive le poche righe di scheda con la casella spuntata (la casella c'è dal 10/12). Niente di personale: un sì o un no.

UPDATE training_plan_exercises e
   SET single_limb = TRUE
  FROM (SELECT DISTINCT ON (n.plan_exercise_id) n.plan_exercise_id, n.single_limb, s.user_id
          FROM workout_exercise_notes n
          JOIN workout_sessions s ON s.id = n.session_id
         WHERE n.plan_exercise_id IS NOT NULL
           AND n.replaced_from IS NULL
         ORDER BY n.plan_exercise_id, s.started_at DESC) last
 WHERE last.plan_exercise_id = e.id
   AND last.single_limb
   AND NOT e.single_limb
   AND EXISTS (SELECT 1 FROM training_plans p WHERE p.id = e.plan_id AND p.user_id = last.user_id);
