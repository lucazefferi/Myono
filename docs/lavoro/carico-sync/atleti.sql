-- Fake athletes for the load bench (docs/lavoro/carico-sync/README.md): local database only, never production.
INSERT INTO users (id, email, password_hash, display_name, health_consent_at, account_status, created_at, height_cm,
                   weight_kg, birth_date, sex, onboarding_done_at)
SELECT gen_random_uuid(), 'carico-' || lpad(n::text, 3, '0') || '@example.com', 'HASH_DELLA_PASSWORD', 'Carico', now(),
       'ACTIVE', now(), 178, 74, '1990-01-01', 'male', now()
FROM generate_series(1, 999) n ON CONFLICT DO NOTHING;
INSERT INTO agreements (user_id, email, first_name, last_name, birth_date, kind, version)
SELECT id, email, 'Carico', 'Banco', '1990-01-01', k, v
FROM users, (VALUES ('NDA', 3), ('DAILY', 1), ('REPORT', 1), ('SHARE', 1)) AS t(k, v)
WHERE email LIKE 'carico-%@example.com' ON CONFLICT DO NOTHING;
INSERT INTO health_consents (user_id, scope, granted_at, text_version)
SELECT id, s, now(), 3 FROM users, unnest(ARRAY['steps', 'energy', 'sleep', 'heart', 'workouts']) s
WHERE email LIKE 'carico-%@example.com' ON CONFLICT DO NOTHING;
