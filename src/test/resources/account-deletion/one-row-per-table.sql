-- Una riga in ogni tabella che riguarda l'atleta A, e qualcuna dello spettatore B, per
-- ThePasswordDeletesEverythingIT (scan, giro 3, S-177) e AnAthletesDataLeavesWholeIT (S-034),
-- attraverso AccountFixture, che sostituisce i segnaposti tra graffe: {A} e {B} gli atleti, {EMAIL}
-- l'indirizzo di A, {MARK} un marcatore cercato dopo in ogni colonna di testo, {IDn} id fissati per le righe che altre righe nominano.
-- Una tabella nuova che porta dati di un atleta aggiunge qui la sua riga: la prova lo chiede.
INSERT INTO activities (id, user_id, start_time, sport_type, title, source, external_id) VALUES
 ('{ID4}', '{A}', now(), 'RUN', '{MARK} corsa', 'FIT_UPLOAD', '{MARK}-sha'),
 ('{ID5}', '{A}', now()-interval '1 day', 'RUN', '{MARK} orologio', 'WATCH', '999'),
 ('{ID6}', '{B}', now(), 'RUN', 'B corsa', 'FIT_UPLOAD', 'spettatore-{B}');
INSERT INTO activity_sources (id, user_id, activity_id, provider, start_time, sport_type, data_quality, title) VALUES
 (gen_random_uuid(), '{A}', '{ID4}', 'FIT_UPLOAD', now(), 'RUN', 50, '{MARK} sorgente');
INSERT INTO telemetry_samples (time, activity_id, user_id, hr) VALUES (now(), '{ID4}', '{A}', 150);
INSERT INTO activity_laps (user_id, activity_id, lap_index, elapsed_s, distance_m, source) VALUES
 ('{A}', '{ID4}', 1, 317.7, 1000, 'FIT_UPLOAD'),
 ('{B}', '{ID6}', 1, 300.0, 1000, 'FIT_UPLOAD');
INSERT INTO import_jobs (id, user_id, original_filename, stored_path, file_sha256, activity_id) VALUES
 (gen_random_uuid(), '{A}', '{MARK}_mario_rossi.fit', 'aaaaaaaa/x.fit', '{MARK}-sha', '{ID4}');
INSERT INTO ai_calls (id, user_id, feature) VALUES (gen_random_uuid(), '{A}', 'chat');
INSERT INTO ai_memory (id, user_id, content, embedding, source) VALUES
 (gen_random_uuid(), '{A}', '{MARK} prende Oki per il ginocchio', array_fill(0.1::real, ARRAY[1536])::vector, 'CHAT_NOTE');
INSERT INTO athlete_events (id, user_id, event_on, kind, title, note) VALUES
 ('{ID9}', '{A}', current_date+30, 'RACE', '{MARK} Hyrox Milano', '{MARK} nota'),
 ('{ID10}', '{A}', current_date+60, 'SURGERY', '{MARK} menisco', null);
INSERT INTO athlete_results (id, user_id, event_id, happened_on, note) VALUES
 ('{ID26}', '{A}', '{ID9}', current_date, '{MARK} tempo');
INSERT INTO athlete_hidden_records (id, user_id, area, label) VALUES (gen_random_uuid(), '{A}', 'RUN', '{MARK} 5k');
INSERT INTO athlete_injuries (id, user_id, name, started_on, note) VALUES (gen_random_uuid(), '{A}', '{MARK} spalla', current_date-10, '{MARK}');
INSERT INTO athlete_records (id, user_id, area, label, measure, value, note) VALUES (gen_random_uuid(), '{A}', 'GYM', '{MARK} squat', 'LOAD', 100, '{MARK}');
INSERT INTO pain_reports (id, user_id, area, side, intensity, started_on) VALUES (gen_random_uuid(), '{A}', 'CALF', 'RIGHT', 4, current_date-1);
INSERT INTO pain_reports (id, user_id, area, side, intensity, started_on) VALUES (gen_random_uuid(), '{B}', 'KNEE', 'LEFT', 6, current_date-2);
INSERT INTO pains_passed (user_id, area, side, passed_at) VALUES ('{A}', 'HAMSTRINGS', 'LEFT', now() - interval '1 day');
INSERT INTO pains_passed (user_id, area, side, passed_at) VALUES ('{B}', 'KNEE', 'RIGHT', now() - interval '2 days');
INSERT INTO doms_reports (user_id, area, level, rated_on) VALUES ('{A}', 'CHEST', 4, current_date);
INSERT INTO doms_reports (user_id, area, level, rated_on) VALUES ('{B}', 'LEGS', 3, current_date);
INSERT INTO chat_conversations (id, user_id, title) VALUES ('{ID7}', '{A}', '{MARK} conversazione');
INSERT INTO chat_messages (id, conversation_id, user_id, role, content) VALUES (gen_random_uuid(), '{ID7}', '{A}', 'USER', '{MARK} ho mal di schiena');
INSERT INTO chat_messages (id, conversation_id, user_id, role, content) VALUES ('{ID18}', '{ID7}', '{A}', 'ASSISTANT', '{MARK} risposta');
INSERT INTO chat_turn_contexts (message_id, user_id, athlete_data, history_messages) VALUES ('{ID18}', '{A}', '{MARK} dati', 1);
INSERT INTO daily_check_ins (user_id, check_in_date, sleep_quality, fatigue_level, soreness_level, stress_level, motivation_level, feedback) VALUES ('{A}', current_date, 3,3,3,3,3,'{MARK} stanco');
INSERT INTO dashboard_comments (user_id, box, comment, day) VALUES ('{A}', 'load', '{MARK} consiglio', current_date);
INSERT INTO week_adaptations (user_id, day, fingerprint, why, state) VALUES ('{A}', current_date, 'abc', '{MARK} perché', 'PROPOSED');
INSERT INTO coach_nudges (user_id, kind, subject) VALUES ('{A}', 'FUEL_FOR_TODAY', '{MARK}');
INSERT INTO app_opens (user_id, day, opens) VALUES ('{A}', current_date, 3);
INSERT INTO account_changes (id, user_id, actor_id, what, before_value, after_value) VALUES (gen_random_uuid(), '{A}', '{B}', 'PLAN', 'FREE', 'PREMIUM');
INSERT INTO agreements (user_id, email, first_name, last_name, birth_date, kind, version) VALUES ('{A}', '{MARK}@example.test', '{MARK}', 'Rossi', '1991-02-03', 'NDA', 1);
INSERT INTO diet_plans (id, user_id, plan_json, source) VALUES (gen_random_uuid(), '{A}', '{"notes":"{MARK}"}', 'SCANNED');
INSERT INTO health_consents (user_id, scope, granted_at) VALUES ('{A}', 'sleep', now());
INSERT INTO health_daily_steps (user_id, provider, day, time_zone, steps, observed_at) VALUES ('{A}', 'HEALTHKIT', current_date, 'Europe/Rome', 9000, now());
INSERT INTO health_sleep_nights (user_id, provider, day, time_zone, minutes_asleep, observed_at) VALUES ('{A}', 'HEALTHKIT', current_date, 'Europe/Rome', 420, now());
INSERT INTO health_heart_days (user_id, provider, day, time_zone, resting_bpm, hrv_ms, observed_at) VALUES ('{A}', 'HEALTHKIT', current_date, 'Europe/Rome', 52, 61, now());
INSERT INTO health_request_limits (user_id, scope, window_start, request_count) VALUES ('{A}', 'sync', now(), 1);
INSERT INTO macro_cycles (id, user_id, goal, race_on, started_on) VALUES ('{ID8}', '{A}', 'HYROX', current_date+30, current_date);
INSERT INTO plan_events (cycle_id, event_id, user_id) VALUES ('{ID8}', '{ID9}', '{A}');
INSERT INTO macro_cycle_feedback (id, cycle_id, week_number, adjustment, note) VALUES (gen_random_uuid(), '{ID8}', 1, 'LESS_VOLUME', '{MARK} troppo');
INSERT INTO nutrition_entries (id, user_id, description, source) VALUES ('{ID25}', '{A}', '{MARK} pasta al pomodoro', 'TEXT');
INSERT INTO nutrition_day_balances (user_id, day, target_kcal, active_kcal) VALUES ('{A}', current_date, 2600, 429);
INSERT INTO nutrition_entry_items (id, entry_id, user_id, position, name, quantity, kcal, carbs_g, protein_g, fat_g) VALUES
 (gen_random_uuid(), '{ID25}', '{A}', 0, '{MARK} pasta', '{MARK} 200 g', 310, 64, 11, 2);
INSERT INTO training_plans (id, user_id, name, summary) VALUES ('{ID0}', '{A}', '{MARK} scheda', '{MARK}');
INSERT INTO training_plan_exercises (id, position, name, notes, plan_id) VALUES ('{ID1}', 1, '{MARK} squat', '{MARK}', '{ID0}');
INSERT INTO training_plan_sets (id, exercise_id, position, reps) VALUES (gen_random_uuid(), '{ID1}', 1, '8');
INSERT INTO test_load_answers (result_id, plan_id, user_id, applied) VALUES ('{ID26}', '{ID0}', '{A}', true);
INSERT INTO training_plan_blocks (id, user_id, plan_id, position, kind, distance_m, target) VALUES ('{ID23}', '{A}', '{ID0}', 1, 'WORK', 1000, '{MARK}');
INSERT INTO training_plan_block_sets (id, user_id, block_id, position, distance_m, target) VALUES (gen_random_uuid(), '{A}', '{ID23}', 1, 1000, '{MARK}');
INSERT INTO macro_cycle_days (id, user_id, cycle_id, weekday, slot, plan_id) VALUES (gen_random_uuid(), '{A}', '{ID8}', 1, 1, '{ID0}');
INSERT INTO macro_cycle_cards (id, user_id, cycle_id, plan_id, position) VALUES (gen_random_uuid(), '{A}', '{ID8}', '{ID0}', 0);
INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, plan_id, note, done_activity_id, macro_cycle_id) VALUES
 ('{ID19}', '{A}', 'RUN', current_date, '{ID0}', '{MARK}', '{ID4}', '{ID8}');
INSERT INTO planned_session_eases (session_id, km_before, km_after) VALUES ('{ID19}', 10, 8);
INSERT INTO planned_session_drops (session_id, pain_area, pain_side) VALUES ('{ID19}', 'KNEE', 'RIGHT');
INSERT INTO persistent_logins (username, series, token, last_used) VALUES ('{EMAIL}', '{MARK}-serie', 'tok', now());
INSERT INTO user_disciplines (user_id, discipline) VALUES ('{A}', 'RUN');
INSERT INTO user_goals (user_id, goal, detail_text) VALUES ('{A}', 'LOSE_WEIGHT', '{MARK} dimagrire');
INSERT INTO user_photos (user_id, content_type, bytes) VALUES ('{A}', 'image/jpeg', '\xffd8ff'::bytea);
INSERT INTO week_targets (user_id, week_monday, discipline) VALUES ('{A}', date_trunc('week', current_date)::date, 'RUN');
INSERT INTO weight_entries (user_id, weighed_on, weight_kg) VALUES ('{A}', current_date, 80.5);
INSERT INTO workout_sessions (id, user_id, plan_id, plan_name, notes, ai_summary) VALUES ('{ID2}', '{A}', '{ID0}', '{MARK} scheda', '{MARK}', '{MARK}');
INSERT INTO workout_exercise_notes (id, session_id, plan_exercise_id, position, exercise_name, note) VALUES ('{ID3}', '{ID2}', '{ID1}', 1, '{MARK} squat', '{MARK}');
INSERT INTO workout_set_logs (id, exercise_note_id, position, reps) VALUES (gen_random_uuid(), '{ID3}', 1, '8');
INSERT INTO workout_blocks (id, session_id, position, kind, distance_m, target, note, ai_feedback) VALUES ('{ID21}', '{ID2}', 1, 'WORK', 1000, '{MARK}', '{MARK}', '{MARK}');
INSERT INTO workout_block_reps (id, block_id, position, time_s, plan_target) VALUES (gen_random_uuid(), '{ID21}', 1, 270, '{MARK}');

-- Le tabelle figlie di B: l'export si arrampica sulle madri, e una madre sbagliata porterebbe queste
-- righe nell'export di A (AnAthletesDataLeavesWholeIT).
INSERT INTO training_plans (id, user_id, name, summary) VALUES ('{ID12}', '{B}', 'spettatore scheda', 'spettatore');
INSERT INTO training_plan_exercises (id, position, name, notes, plan_id) VALUES ('{ID13}', 1, 'spettatore squat', 'spettatore', '{ID12}');
INSERT INTO training_plan_sets (id, exercise_id, position, reps) VALUES (gen_random_uuid(), '{ID13}', 1, '5');
INSERT INTO training_plan_blocks (id, user_id, plan_id, position, kind, distance_m, target) VALUES ('{ID24}', '{B}', '{ID12}', 1, 'WORK', 1000, 'spettatore');
INSERT INTO training_plan_block_sets (id, user_id, block_id, position, distance_m, target) VALUES (gen_random_uuid(), '{B}', '{ID24}', 1, 1000, 'spettatore');
INSERT INTO workout_sessions (id, user_id, plan_id, plan_name, notes, ai_summary) VALUES ('{ID14}', '{B}', '{ID12}', 'spettatore scheda', 'spettatore', 'spettatore');
INSERT INTO workout_exercise_notes (id, session_id, plan_exercise_id, position, exercise_name, note) VALUES ('{ID15}', '{ID14}', '{ID13}', 1, 'spettatore squat', 'spettatore');
INSERT INTO workout_set_logs (id, exercise_note_id, position, reps) VALUES (gen_random_uuid(), '{ID15}', 1, '5');
INSERT INTO workout_blocks (id, session_id, position, kind, distance_m, target, note, ai_feedback) VALUES ('{ID22}', '{ID14}', 1, 'WORK', 1000, 'spettatore', 'spettatore', 'spettatore');
INSERT INTO workout_block_reps (id, block_id, position, time_s) VALUES (gen_random_uuid(), '{ID22}', 1, 300);
INSERT INTO macro_cycles (id, user_id, goal, race_on, started_on) VALUES ('{ID16}', '{B}', 'HYROX', current_date+30, current_date);
INSERT INTO macro_cycle_feedback (id, cycle_id, week_number, adjustment, note) VALUES (gen_random_uuid(), '{ID16}', 1, 'LESS_VOLUME', 'spettatore');
INSERT INTO macro_cycle_days (id, user_id, cycle_id, weekday, slot, plan_id) VALUES (gen_random_uuid(), '{B}', '{ID16}', 1, 1, '{ID12}');
INSERT INTO macro_cycle_cards (id, user_id, cycle_id, plan_id, position) VALUES (gen_random_uuid(), '{B}', '{ID16}', '{ID12}', 0);
INSERT INTO planned_sessions (id, user_id, sport_type, planned_on) VALUES ('{ID20}', '{B}', 'RUN', current_date);
INSERT INTO planned_session_eases (session_id, min_before, min_after) VALUES ('{ID20}', 60, 45);
INSERT INTO planned_session_drops (session_id, pain_area, pain_side) VALUES ('{ID20}', 'CALF', 'LEFT');
INSERT INTO phone_reads_off (user_id, what, off_at) VALUES ('{A}', 'location', now());
INSERT INTO athlete_weeks (user_id, week_start) VALUES ('{A}', date_trunc('week', now())::date);
INSERT INTO athlete_week_days (user_id, week_start, weekday, trains) VALUES ('{A}', date_trunc('week', now())::date, 1, false);
INSERT INTO lab_consents (user_id, granted_at, text_version) VALUES ('{A}', now(), 1);
INSERT INTO lab_reports (id, user_id, name, taken_on, lab) VALUES ('{ID20}', '{A}', '{MARK} check-up', current_date, '{MARK} laboratorio');
INSERT INTO lab_values (id, report_id, user_id, analyte, name, value, unit, ref_low, ref_high) VALUES
 (gen_random_uuid(), '{ID20}', '{A}', 'ferritin', '{MARK} ferritina', 28, 'ng/mL', 30, 400);
INSERT INTO named_sport_loads (user_id, name_key, recognised, lower_load, upper_load, core_load, hard, effort) VALUES ('{A}', '{MARK} motocross', true, 'HEAVY', 'MODERATE', 'MODERATE', true, 'VIGOROUS');
INSERT INTO named_sport_loads (user_id, name_key, recognised) VALUES ('{B}', 'vela', false);
INSERT INTO open_live_recordings (user_id, client_key, sport, planned_session_id, started_at) VALUES ('{A}', gen_random_uuid(), 'OTHER', NULL, now() - interval '2 hours');
INSERT INTO open_live_recordings (user_id, client_key, sport, planned_session_id, started_at) VALUES ('{B}', gen_random_uuid(), 'RUNNING', NULL, now() - interval '1 hour');
INSERT INTO report_consents (user_id, granted_at, text_version) VALUES ('{A}', now(), 1);
INSERT INTO medical_reports (id, user_id, name, kind, area, side, taken_on, body) VALUES ('{ID40}', '{A}', '{MARK} referto', 'MRI', 'KNEE', 'RIGHT', current_date, '{MARK} testo');
INSERT INTO trash_items (id, user_id, kind, title, payload) VALUES (gen_random_uuid(), '{A}', 'MEAL', '{MARK} pasto eliminato', '{"tables":[],"links":[]}'::jsonb);
INSERT INTO trash_items (id, user_id, kind, title, payload) VALUES (gen_random_uuid(), '{B}', 'MEAL', 'pasto di B', '{"tables":[],"links":[]}'::jsonb);
INSERT INTO push_devices (id, user_id, platform, token) VALUES (gen_random_uuid(), '{A}', 'APNS', md5('{A}' || 'a') || md5('{A}' || 'b'));
INSERT INTO push_devices (id, user_id, platform, token) VALUES (gen_random_uuid(), '{B}', 'APNS', md5('{B}' || 'a') || md5('{B}' || 'b'));
INSERT INTO follows (user_id, followed_id) VALUES ('{A}', '{B}'), ('{B}', '{A}');
INSERT INTO follow_blocks (user_id, blocked_id) VALUES ('{A}', '{B}');
INSERT INTO workout_fires (activity_id, owner_id, user_id) VALUES ('{ID6}', '{B}', '{A}');
INSERT INTO plan_outcomes (id, user_id, plan_id, ending, ended_on, kind, purposes, started_on, planned_end_on, weeks, sessions_due, sessions_done, sessions_skipped, done_minutes, done_km, done_load, pains_open, pains_passed, injuries_started) VALUES (gen_random_uuid(), '{A}', '{ID8}', 'DELETED', current_date, 'GENERATED', 'RACE', current_date - 28, current_date + 30, 4, 10, 7, 1, 420, 60.5, 300, 1, 0, 0);
INSERT INTO plan_outcomes (id, user_id, plan_id, ending, ended_on, kind, purposes, started_on, planned_end_on, weeks, sessions_due, sessions_done, sessions_skipped, done_minutes, done_km, done_load, pains_open, pains_passed, injuries_started) VALUES (gen_random_uuid(), '{B}', '{ID16}', 'FINISHED', current_date, 'GENERATED', 'RACE', current_date - 28, current_date, 4, 8, 8, 0, 400, 50, 280, 0, 0, 0);
