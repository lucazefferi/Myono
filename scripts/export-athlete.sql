-- L'export dei dati di un atleta: diritto di accesso e di portabilita' (GDPR artt. 15 e 20, scan S-034).
--
-- Si lancia a mano, quando un atleta lo chiede al contatto dell'informativa (un mese per rispondere):
--
--   psql "$DATABASE_URL" -X -At -v ON_ERROR_STOP=1 -v FETCH_COUNT=2000 \
--        -v uid=<id dell'atleta> -f scripts/export-athlete.sql > export.jsonl
--
-- Esce una riga JSON per riga di database (JSON Lines): {"table": "...", "row": {...}}. La prima dice
-- chi e quando. Un file vuoto vuol dire un id che non c'e'. Una riga per riga, e non un documento
-- solo, perche' un anno di battito al secondo sono milioni di campioni: un unico valore jsonb si
-- fermerebbe a 256 MB, e FETCH_COUNT fa leggere a psql il risultato a pezzi invece che tutto in
-- memoria. Solo se la query comincia con SELECT, pero': con WITH psql lo ignora, e un milione di
-- righe teneva 248 MB invece di 10 (giro 9). Per questo il WITH sta dentro, e
-- TheExportIsReadInPiecesTest lo tiene li'.
--
-- Cosa non esce, e perche' (AnAthletesDataLeavesWholeIT tiene questo elenco e lo script al passo):
--   - l'hash della password, il gettone di un lavoro di importazione: aprono qualcosa;
--   - il percorso di un .FIT sul disco: e' nostro, e il file e' gia' stato cancellato;
--   - il vettore di una nota: e' la nota ridotta a numeri, e la nota esce per intero;
--   - i dispositivi ricordati: non sono dati che l'atleta ci ha dato;
--   - chi ha cambiato il piano o lo stato dell'account (account_changes.actor_id, V246): e' un admin, un'altra persona;
--   - l'id di chi l'atleta segue o ha bloccato (V286): esce il suo nome utente, e chi segue l'atleta non esce.
--
-- Una tabella nuova con i dati di un atleta va aggiunta qui: la prova e' rossa finche' manca.
SELECT line FROM (
WITH me AS (SELECT id FROM users WHERE id = CAST(:'uid' AS uuid))
SELECT jsonb_build_object('table', 'export', 'row', jsonb_build_object(
           'athlete', me.id, 'exported_at', now(), 'format', 1))::text FROM me
UNION ALL
SELECT jsonb_build_object('table', 'users', 'row', to_jsonb(t) - 'password_hash')::text
  FROM users t JOIN me ON t.id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'user_photos', 'row',
           jsonb_set(to_jsonb(t), '{bytes}', to_jsonb(encode(t.bytes, 'base64'))))::text
  FROM user_photos t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'import_jobs', 'row', to_jsonb(t) - 'claim_token' - 'stored_path')::text
  FROM import_jobs t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'ai_memory', 'row', to_jsonb(t) - 'embedding')::text
  FROM ai_memory t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'activities', 'row', to_jsonb(t))::text FROM activities t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'activity_sources', 'row', to_jsonb(t))::text FROM activity_sources t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'activity_laps', 'row', to_jsonb(t))::text FROM activity_laps t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'ai_calls', 'row', to_jsonb(t))::text FROM ai_calls t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'athlete_events', 'row', to_jsonb(t))::text FROM athlete_events t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'athlete_hidden_records', 'row', to_jsonb(t))::text FROM athlete_hidden_records t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'athlete_weeks', 'row', to_jsonb(t))::text FROM athlete_weeks t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'athlete_week_days', 'row', to_jsonb(t))::text FROM athlete_week_days t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'athlete_injuries', 'row', to_jsonb(t))::text FROM athlete_injuries t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'athlete_records', 'row', to_jsonb(t))::text FROM athlete_records t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'pain_reports', 'row', to_jsonb(t))::text FROM pain_reports t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'pains_passed', 'row', to_jsonb(t))::text FROM pains_passed t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'doms_reports', 'row', to_jsonb(t))::text FROM doms_reports t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'athlete_results', 'row', to_jsonb(t))::text FROM athlete_results t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'chat_conversations', 'row', to_jsonb(t))::text FROM chat_conversations t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'chat_messages', 'row', to_jsonb(t))::text FROM chat_messages t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'chat_turn_contexts', 'row', to_jsonb(t))::text FROM chat_turn_contexts t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'daily_check_ins', 'row', to_jsonb(t))::text FROM daily_check_ins t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'dashboard_comments', 'row', to_jsonb(t))::text FROM dashboard_comments t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'week_adaptations', 'row', to_jsonb(t))::text FROM week_adaptations t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'coach_nudges', 'row', to_jsonb(t))::text FROM coach_nudges t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'app_opens', 'row', to_jsonb(t))::text FROM app_opens t JOIN me ON t.user_id = me.id
UNION ALL
-- I telefoni delle notifiche (V258): il telefono e quando ha aperto l'app, non il suo codice, che è l'indirizzo per mandargli una notifica.
SELECT jsonb_build_object('table', 'push_devices', 'row', to_jsonb(t) - 'token')::text
  FROM push_devices t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'account_changes', 'row', to_jsonb(t) - 'actor_id')::text
  FROM account_changes t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'report_consents', 'row', to_jsonb(t))::text FROM report_consents t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'medical_reports', 'row', to_jsonb(t))::text FROM medical_reports t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'trash_items', 'row', to_jsonb(t))::text FROM trash_items t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'named_sport_loads', 'row', to_jsonb(t))::text FROM named_sport_loads t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'open_live_recordings', 'row', to_jsonb(t))::text FROM open_live_recordings t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'agreements', 'row', to_jsonb(t))::text FROM agreements t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'diet_plans', 'row', to_jsonb(t))::text FROM diet_plans t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'health_consents', 'row', to_jsonb(t))::text FROM health_consents t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'health_daily_steps', 'row', to_jsonb(t))::text FROM health_daily_steps t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'health_request_limits', 'row', to_jsonb(t))::text FROM health_request_limits t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'health_sleep_nights', 'row', to_jsonb(t))::text FROM health_sleep_nights t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'health_heart_days', 'row', to_jsonb(t))::text FROM health_heart_days t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'lab_consents', 'row', to_jsonb(t))::text FROM lab_consents t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'lab_reports', 'row', to_jsonb(t))::text FROM lab_reports t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'lab_values', 'row', to_jsonb(t))::text FROM lab_values t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'macro_cycle_cards', 'row', to_jsonb(t))::text FROM macro_cycle_cards t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'macro_cycle_days', 'row', to_jsonb(t))::text FROM macro_cycle_days t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'macro_cycles', 'row', to_jsonb(t))::text FROM macro_cycles t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'nutrition_entries', 'row', to_jsonb(t))::text FROM nutrition_entries t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'nutrition_entry_items', 'row', to_jsonb(t))::text FROM nutrition_entry_items t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'nutrition_day_balances', 'row', to_jsonb(t))::text FROM nutrition_day_balances t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'test_load_answers', 'row', to_jsonb(t))::text FROM test_load_answers t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'phone_reads_off', 'row', to_jsonb(t))::text FROM phone_reads_off t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'plan_events', 'row', to_jsonb(t))::text FROM plan_events t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'plan_outcomes', 'row', to_jsonb(t))::text FROM plan_outcomes t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'planned_sessions', 'row', to_jsonb(t))::text FROM planned_sessions t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'telemetry_samples', 'row', to_jsonb(t))::text FROM telemetry_samples t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'training_plan_block_sets', 'row', to_jsonb(t))::text FROM training_plan_block_sets t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'training_plan_blocks', 'row', to_jsonb(t))::text FROM training_plan_blocks t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'training_plans', 'row', to_jsonb(t))::text FROM training_plans t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'user_disciplines', 'row', to_jsonb(t))::text FROM user_disciplines t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'user_goals', 'row', to_jsonb(t))::text FROM user_goals t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'week_targets', 'row', to_jsonb(t))::text FROM week_targets t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'weight_entries', 'row', to_jsonb(t))::text FROM weight_entries t JOIN me ON t.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'workout_sessions', 'row', to_jsonb(t))::text FROM workout_sessions t JOIN me ON t.user_id = me.id
-- Chi segue e chi ha bloccato (V286): l'altra persona esce con il nome con cui si e' iscritta, mai con il suo id.
-- Chi segue l'atleta non esce: sono righe dell'altra persona.
UNION ALL
SELECT jsonb_build_object('table', 'follows', 'row',
           to_jsonb(t) || jsonb_build_object('followed_id', o.display_name))::text
  FROM follows t JOIN me ON t.user_id = me.id LEFT JOIN users o ON o.id = t.followed_id
UNION ALL
SELECT jsonb_build_object('table', 'follow_blocks', 'row',
           to_jsonb(t) || jsonb_build_object('blocked_id', o.display_name))::text
  FROM follow_blocks t JOIN me ON t.user_id = me.id LEFT JOIN users o ON o.id = t.blocked_id
-- I flame dati dall'atleta (V289): chi ha fatto l'allenamento esce con il suo nome, mai con il suo id, e l'allenamento
-- dell'altra persona non esce. I flame ricevuti sono righe di chi li ha dati.
UNION ALL
SELECT jsonb_build_object('table', 'workout_fires', 'row',
           (to_jsonb(t) - 'activity_id') || jsonb_build_object('owner_id', o.display_name))::text
  FROM workout_fires t JOIN me ON t.user_id = me.id LEFT JOIN users o ON o.id = t.owner_id
-- Le tabelle figlie non hanno uno user_id: si arriva a loro dalla madre, che e' dell'atleta.
UNION ALL
SELECT jsonb_build_object('table', 'macro_cycle_feedback', 'row', to_jsonb(t))::text
  FROM macro_cycle_feedback t JOIN macro_cycles m ON m.id = t.cycle_id JOIN me ON m.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'planned_session_eases', 'row', to_jsonb(t))::text
  FROM planned_session_eases t JOIN planned_sessions s ON s.id = t.session_id JOIN me ON s.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'planned_session_drops', 'row', to_jsonb(t))::text
  FROM planned_session_drops t JOIN planned_sessions s ON s.id = t.session_id JOIN me ON s.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'training_plan_exercises', 'row', to_jsonb(t))::text
  FROM training_plan_exercises t JOIN training_plans p ON p.id = t.plan_id JOIN me ON p.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'training_plan_sets', 'row', to_jsonb(t))::text
  FROM training_plan_sets t JOIN training_plan_exercises e ON e.id = t.exercise_id
  JOIN training_plans p ON p.id = e.plan_id JOIN me ON p.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'workout_exercise_notes', 'row', to_jsonb(t))::text
  FROM workout_exercise_notes t JOIN workout_sessions w ON w.id = t.session_id JOIN me ON w.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'workout_set_logs', 'row', to_jsonb(t))::text
  FROM workout_set_logs t JOIN workout_exercise_notes n ON n.id = t.exercise_note_id
  JOIN workout_sessions w ON w.id = n.session_id JOIN me ON w.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'workout_blocks', 'row', to_jsonb(t))::text
  FROM workout_blocks t JOIN workout_sessions w ON w.id = t.session_id JOIN me ON w.user_id = me.id
UNION ALL
SELECT jsonb_build_object('table', 'workout_block_reps', 'row', to_jsonb(t))::text
  FROM workout_block_reps t JOIN workout_blocks b ON b.id = t.block_id
  JOIN workout_sessions w ON w.id = b.session_id JOIN me ON w.user_id = me.id
) AS export(line);
