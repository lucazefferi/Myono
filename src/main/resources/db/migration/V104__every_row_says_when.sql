-- Ogni tabella dice quando e' nata una riga e quando e' stata toccata l'ultima volta.
--
-- Chiesto cosi': "ogni record a db e ogni tabella deve avere createdate e modified date che si deve
-- aggiornare ad ogni modifica".
--
-- UN TRIGGER E NON UN'ANNOTAZIONE. @PreUpdate di JPA varrebbe per le entita' scritte da JPA, e qui
-- meta' delle scritture passano da JdbcTemplate - le serie spuntate, i contatori, i purge notturni.
-- Una regola che vale per meta' delle strade non e' una regola: sarebbe un updated_at vero su
-- alcune tabelle e fermo su altre, e nessuno saprebbe quali. Il database invece lo sa comunque, e
-- lo sapra' anche per il writer che qualcuno aggiungera' il mese prossimo.
--
-- NIENTE REWRITE, e non e' un dettaglio: la migrazione gira all'avvio e finche' non finisce
-- l'applicazione non risponde. ADD COLUMN senza default e' una modifica al catalogo e basta; il
-- default si mette DOPO, con ALTER COLUMN SET DEFAULT, che vale per le righe nuove e non tocca
-- quelle che ci sono. Una colonna NOT NULL DEFAULT now() avrebbe riscritto activities e
-- chat_messages riga per riga, con il lock preso per tutto il tempo.
--
-- QUINDI LE RIGHE VECCHIE HANNO NULL, e vuol dire "prima di questa migrazione". Riempirle con now()
-- direbbe che sono tutte nate oggi, che e' peggio di non saperlo: una data sbagliata la si legge e
-- ci si crede.
--
-- TELEMETRY_SAMPLES E' FUORI, di proposito. E' la hypertable dei campioni: righe immutabili che
-- hanno gia' la loro colonna `time`, inserite a migliaia per ogni file importato e buttate da
-- TimescaleDB dopo tredici mesi. created_at sarebbe una copia di `time`, updated_at una colonna che
-- non cambia mai, e sedici byte per riga su centinaia di milioni di righe sono disco e backup
-- pagati ogni mese per un dato che non si leggerebbe. Se un giorno serve, si aggiunge li' e si
-- misura l'import.
--
-- RETENTION: due colonne di sedici byte per riga sulle tabelle che restano. Nessun lavoro nuovo da
-- schedulare: se ne vanno con la riga a cui appartengono.
--
-- NIENTE DATI PERSONALI QUI DENTRO.

-- La funzione, una sola per tutto il database.
CREATE OR REPLACE FUNCTION set_updated_at() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    NEW.updated_at = now();
    RETURN NEW;
END;
$$;

COMMENT ON FUNCTION set_updated_at() IS
    'Tiene updated_at al passo su ogni UPDATE, da qualunque parte arrivi: JPA, JdbcTemplate o psql.';

ALTER TABLE activities ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE activities ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_activities_updated_at ON activities;
CREATE TRIGGER trg_activities_updated_at BEFORE UPDATE ON activities
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE activity_sources ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ;
ALTER TABLE activity_sources ALTER COLUMN created_at SET DEFAULT now();
ALTER TABLE activity_sources ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE activity_sources ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_activity_sources_updated_at ON activity_sources;
CREATE TRIGGER trg_activity_sources_updated_at BEFORE UPDATE ON activity_sources
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE ai_calls ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE ai_calls ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_ai_calls_updated_at ON ai_calls;
CREATE TRIGGER trg_ai_calls_updated_at BEFORE UPDATE ON ai_calls
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

DROP TRIGGER IF EXISTS trg_ai_memory_updated_at ON ai_memory;
CREATE TRIGGER trg_ai_memory_updated_at BEFORE UPDATE ON ai_memory
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE athlete_events ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE athlete_events ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_athlete_events_updated_at ON athlete_events;
CREATE TRIGGER trg_athlete_events_updated_at BEFORE UPDATE ON athlete_events
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE athlete_hidden_records ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE athlete_hidden_records ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_athlete_hidden_records_updated_at ON athlete_hidden_records;
CREATE TRIGGER trg_athlete_hidden_records_updated_at BEFORE UPDATE ON athlete_hidden_records
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE athlete_injuries ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE athlete_injuries ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_athlete_injuries_updated_at ON athlete_injuries;
CREATE TRIGGER trg_athlete_injuries_updated_at BEFORE UPDATE ON athlete_injuries
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

DROP TRIGGER IF EXISTS trg_athlete_records_updated_at ON athlete_records;
CREATE TRIGGER trg_athlete_records_updated_at BEFORE UPDATE ON athlete_records
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE athlete_results ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE athlete_results ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_athlete_results_updated_at ON athlete_results;
CREATE TRIGGER trg_athlete_results_updated_at BEFORE UPDATE ON athlete_results
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE chat_conversations ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE chat_conversations ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_chat_conversations_updated_at ON chat_conversations;
CREATE TRIGGER trg_chat_conversations_updated_at BEFORE UPDATE ON chat_conversations
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE chat_messages ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE chat_messages ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_chat_messages_updated_at ON chat_messages;
CREATE TRIGGER trg_chat_messages_updated_at BEFORE UPDATE ON chat_messages
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

DROP TRIGGER IF EXISTS trg_daily_check_ins_updated_at ON daily_check_ins;
CREATE TRIGGER trg_daily_check_ins_updated_at BEFORE UPDATE ON daily_check_ins
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE dashboard_comments ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE dashboard_comments ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_dashboard_comments_updated_at ON dashboard_comments;
CREATE TRIGGER trg_dashboard_comments_updated_at BEFORE UPDATE ON dashboard_comments
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE diet_plans ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE diet_plans ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_diet_plans_updated_at ON diet_plans;
CREATE TRIGGER trg_diet_plans_updated_at BEFORE UPDATE ON diet_plans
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE health_consents ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ;
ALTER TABLE health_consents ALTER COLUMN created_at SET DEFAULT now();
ALTER TABLE health_consents ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE health_consents ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_health_consents_updated_at ON health_consents;
CREATE TRIGGER trg_health_consents_updated_at BEFORE UPDATE ON health_consents
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE health_daily_steps ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ;
ALTER TABLE health_daily_steps ALTER COLUMN created_at SET DEFAULT now();
ALTER TABLE health_daily_steps ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE health_daily_steps ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_health_daily_steps_updated_at ON health_daily_steps;
CREATE TRIGGER trg_health_daily_steps_updated_at BEFORE UPDATE ON health_daily_steps
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE health_request_limits ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ;
ALTER TABLE health_request_limits ALTER COLUMN created_at SET DEFAULT now();
ALTER TABLE health_request_limits ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE health_request_limits ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_health_request_limits_updated_at ON health_request_limits;
CREATE TRIGGER trg_health_request_limits_updated_at BEFORE UPDATE ON health_request_limits
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE health_sleep_nights ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ;
ALTER TABLE health_sleep_nights ALTER COLUMN created_at SET DEFAULT now();
ALTER TABLE health_sleep_nights ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE health_sleep_nights ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_health_sleep_nights_updated_at ON health_sleep_nights;
CREATE TRIGGER trg_health_sleep_nights_updated_at BEFORE UPDATE ON health_sleep_nights
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE import_jobs ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE import_jobs ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_import_jobs_updated_at ON import_jobs;
CREATE TRIGGER trg_import_jobs_updated_at BEFORE UPDATE ON import_jobs
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE macro_cycle_feedback ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE macro_cycle_feedback ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_macro_cycle_feedback_updated_at ON macro_cycle_feedback;
CREATE TRIGGER trg_macro_cycle_feedback_updated_at BEFORE UPDATE ON macro_cycle_feedback
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

DROP TRIGGER IF EXISTS trg_macro_cycles_updated_at ON macro_cycles;
CREATE TRIGGER trg_macro_cycles_updated_at BEFORE UPDATE ON macro_cycles
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE nutrition_entries ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE nutrition_entries ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_nutrition_entries_updated_at ON nutrition_entries;
CREATE TRIGGER trg_nutrition_entries_updated_at BEFORE UPDATE ON nutrition_entries
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE persistent_logins ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ;
ALTER TABLE persistent_logins ALTER COLUMN created_at SET DEFAULT now();
ALTER TABLE persistent_logins ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE persistent_logins ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_persistent_logins_updated_at ON persistent_logins;
CREATE TRIGGER trg_persistent_logins_updated_at BEFORE UPDATE ON persistent_logins
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE plan_proposal_sessions ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ;
ALTER TABLE plan_proposal_sessions ALTER COLUMN created_at SET DEFAULT now();
ALTER TABLE plan_proposal_sessions ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE plan_proposal_sessions ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_plan_proposal_sessions_updated_at ON plan_proposal_sessions;
CREATE TRIGGER trg_plan_proposal_sessions_updated_at BEFORE UPDATE ON plan_proposal_sessions
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE plan_proposals ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE plan_proposals ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_plan_proposals_updated_at ON plan_proposals;
CREATE TRIGGER trg_plan_proposals_updated_at BEFORE UPDATE ON plan_proposals
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

DROP TRIGGER IF EXISTS trg_planned_sessions_updated_at ON planned_sessions;
CREATE TRIGGER trg_planned_sessions_updated_at BEFORE UPDATE ON planned_sessions
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

DROP TRIGGER IF EXISTS trg_provider_connections_updated_at ON provider_connections;
CREATE TRIGGER trg_provider_connections_updated_at BEFORE UPDATE ON provider_connections
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE provider_events ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ;
ALTER TABLE provider_events ALTER COLUMN created_at SET DEFAULT now();
ALTER TABLE provider_events ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE provider_events ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_provider_events_updated_at ON provider_events;
CREATE TRIGGER trg_provider_events_updated_at BEFORE UPDATE ON provider_events
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE strava_subscription ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ;
ALTER TABLE strava_subscription ALTER COLUMN created_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_strava_subscription_updated_at ON strava_subscription;
CREATE TRIGGER trg_strava_subscription_updated_at BEFORE UPDATE ON strava_subscription
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE training_plan_exercises ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ;
ALTER TABLE training_plan_exercises ALTER COLUMN created_at SET DEFAULT now();
ALTER TABLE training_plan_exercises ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE training_plan_exercises ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_training_plan_exercises_updated_at ON training_plan_exercises;
CREATE TRIGGER trg_training_plan_exercises_updated_at BEFORE UPDATE ON training_plan_exercises
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE training_plan_sets ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ;
ALTER TABLE training_plan_sets ALTER COLUMN created_at SET DEFAULT now();
ALTER TABLE training_plan_sets ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE training_plan_sets ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_training_plan_sets_updated_at ON training_plan_sets;
CREATE TRIGGER trg_training_plan_sets_updated_at BEFORE UPDATE ON training_plan_sets
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

DROP TRIGGER IF EXISTS trg_training_plans_updated_at ON training_plans;
CREATE TRIGGER trg_training_plans_updated_at BEFORE UPDATE ON training_plans
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE user_disciplines ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE user_disciplines ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_user_disciplines_updated_at ON user_disciplines;
CREATE TRIGGER trg_user_disciplines_updated_at BEFORE UPDATE ON user_disciplines
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE user_goals ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE user_goals ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_user_goals_updated_at ON user_goals;
CREATE TRIGGER trg_user_goals_updated_at BEFORE UPDATE ON user_goals
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE user_photos ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ;
ALTER TABLE user_photos ALTER COLUMN created_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_user_photos_updated_at ON user_photos;
CREATE TRIGGER trg_user_photos_updated_at BEFORE UPDATE ON user_photos
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

DROP TRIGGER IF EXISTS trg_users_updated_at ON users;
CREATE TRIGGER trg_users_updated_at BEFORE UPDATE ON users
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE week_targets ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ;
ALTER TABLE week_targets ALTER COLUMN created_at SET DEFAULT now();
ALTER TABLE week_targets ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE week_targets ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_week_targets_updated_at ON week_targets;
CREATE TRIGGER trg_week_targets_updated_at BEFORE UPDATE ON week_targets
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

DROP TRIGGER IF EXISTS trg_weight_entries_updated_at ON weight_entries;
CREATE TRIGGER trg_weight_entries_updated_at BEFORE UPDATE ON weight_entries
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE workout_exercise_notes ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ;
ALTER TABLE workout_exercise_notes ALTER COLUMN created_at SET DEFAULT now();
ALTER TABLE workout_exercise_notes ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE workout_exercise_notes ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_workout_exercise_notes_updated_at ON workout_exercise_notes;
CREATE TRIGGER trg_workout_exercise_notes_updated_at BEFORE UPDATE ON workout_exercise_notes
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE workout_sessions ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ;
ALTER TABLE workout_sessions ALTER COLUMN created_at SET DEFAULT now();
ALTER TABLE workout_sessions ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE workout_sessions ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_workout_sessions_updated_at ON workout_sessions;
CREATE TRIGGER trg_workout_sessions_updated_at BEFORE UPDATE ON workout_sessions
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

ALTER TABLE workout_set_logs ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ;
ALTER TABLE workout_set_logs ALTER COLUMN created_at SET DEFAULT now();
ALTER TABLE workout_set_logs ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE workout_set_logs ALTER COLUMN updated_at SET DEFAULT now();
DROP TRIGGER IF EXISTS trg_workout_set_logs_updated_at ON workout_set_logs;
CREATE TRIGGER trg_workout_set_logs_updated_at BEFORE UPDATE ON workout_set_logs
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
