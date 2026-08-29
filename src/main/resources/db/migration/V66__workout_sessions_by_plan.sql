-- L'indice per la lettura che avviene a ogni fine scheda.
--
-- Quando una sessione viene terminata, WorkoutSessionService.refreshProgression legge tutte le
-- esecuzioni concluse di quella scheda per capire se i carichi sono in ritardo di un aumento:
--
--     WHERE user_id = ? AND plan_id = ? AND finished_at IS NOT NULL ORDER BY started_at
--
-- L'unico indice era idx_workout_sessions_user (user_id, started_at DESC): copre user_id, ma
-- plan_id resta un filtro applicato dopo, su tutte le sessioni dell'atleta - e quel numero cresce
-- per sempre, mentre la lettura sta su un percorso sincrono (l'atleta aspetta il riepilogo di fine
-- allenamento).
--
-- (user_id, plan_id, started_at) mette in ordine esattamente le tre colonne che la query usa, per
-- filtrare e per ordinare: Postgres legge solo le righe di quella scheda e le legge gia' ordinate.
-- L'indice esistente resta, perche' serve alla cronologia, che filtra sul solo user_id.
CREATE INDEX IF NOT EXISTS idx_workout_sessions_user_plan
    ON workout_sessions (user_id, plan_id, started_at);
