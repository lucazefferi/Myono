SET LOCAL lock_timeout = '5s';

-- V161__a_trail_closes_the_run_already_done.sql
--
-- Dal 13/10 corsa e trail si chiudono a vicenda nel programma, e camminata e trekking anche (SportType.closes,
-- docs/DECISIONI.md 2026-10-13 (3) e (8)). Una seduta si chiude quando arriva l'allenamento, o quando la seduta si scrive o
-- si sposta: un trail salvato prima della regola ha lasciato aperta la corsa dello stesso giorno, e niente la ricontrolla.
-- Luca, 13/10, con «0 / 3 Corsa» e «1 Trail running in più»: «Non considera il trail running come corsa».
--
-- Qui, una volta, la stessa regola di PlannedSessionService.closeIfAlreadyDone sulle ultime due settimane fino a oggi:
-- - una seduta di corsa, trail, camminata o trekking ancora da fare (PLANNED), e un allenamento dello sport gemello nello
--   stesso giorno dell'atleta (il suo fuso, o Europe/Rome come AthleteClock quando manca o non e' un fuso valido);
-- - un allenamento che non ha gia' chiuso una seduta, e senza una seduta aperta del suo sport esatto quel giorno (lo sport
--   esatto per primo: quella la chiude lui, alla prossima scrittura);
-- - un allenamento per seduta e una seduta per allenamento: la prima per ora e id, come la home.
-- Una seduta saltata resta saltata. Prima delle due settimane non si tocca niente: erano settimane chiuse con la regola di
-- allora.
--
-- CHI CANCELLA, E QUANDO: niente di nuovo da cancellare; cambia lo stato di righe che ci sono (planned_sessions), che se ne
-- vanno con l'account come sempre.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: nessun valore scritto qui, solo una regola applicata alle righe che ci sono.

WITH zoned AS (
    SELECT u.id AS user_id,
           CASE WHEN u.time_zone IN (SELECT name FROM pg_timezone_names) THEN u.time_zone ELSE 'Europe/Rome' END AS zone
    FROM users u
),
pairs AS (
    SELECT p.id AS session_id,
           a.id AS activity_id,
           row_number() OVER (PARTITION BY a.id ORDER BY p.planned_at NULLS FIRST, p.id) AS for_activity,
           row_number() OVER (PARTITION BY p.id ORDER BY a.start_time, a.id) AS for_session
    FROM planned_sessions p
    JOIN zoned z ON z.user_id = p.user_id
    JOIN activities a ON a.user_id = p.user_id
        AND CAST(a.start_time AT TIME ZONE z.zone AS date) = p.planned_on
        AND ((p.sport_type = 'RUNNING' AND a.sport_type = 'TRAIL')
          OR (p.sport_type = 'TRAIL' AND a.sport_type = 'RUNNING')
          OR (p.sport_type = 'WALKING' AND a.sport_type = 'HIKING')
          OR (p.sport_type = 'HIKING' AND a.sport_type = 'WALKING'))
    WHERE p.status = 'PLANNED'
      AND p.planned_on >= CURRENT_DATE - 14
      AND p.planned_on <= CURRENT_DATE + 1
      AND NOT EXISTS (SELECT 1 FROM planned_sessions c
                      WHERE c.user_id = a.user_id AND c.done_activity_id = a.id)
      AND NOT EXISTS (SELECT 1 FROM planned_sessions e
                      WHERE e.user_id = p.user_id AND e.planned_on = p.planned_on
                        AND e.sport_type = a.sport_type AND e.status = 'PLANNED')
)
UPDATE planned_sessions s
SET status = 'DONE', done_activity_id = pairs.activity_id, updated_at = now()
FROM pairs
WHERE s.id = pairs.session_id AND pairs.for_activity = 1 AND pairs.for_session = 1;
