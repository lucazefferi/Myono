SET LOCAL lock_timeout = '5s';

-- V164__a_deleted_workout_leaves_the_other_one.sql
--
-- Luca, 16/10, con la home che diceva «Non hai fatto questo allenamento - Corsa 15/10 4 km» il giorno di un trail di 4 km:
-- «trail running deve valere come una corsa [...] allinea tutto». La corsa dell'app da 0,24 km (il GPS fermo a schermo
-- bloccato) aveva chiuso la seduta; il trail letto dagli screen e' arrivato con la seduta gia' chiusa e non ne ha chiusa
-- un'altra; cancellata la corsa sbagliata, la seduta e' tornata da fare e niente ha guardato il trail accanto. Dal 16/10
-- PlannedSessionService.onWorkoutRemoved riguarda il giorno (docs/DECISIONI.md 2026-10-16 (1)); qui, una volta, le sedute
-- rimaste aperte cosi'.
--
-- La regola di PlannedSessionService.closeIfAlreadyDone e di V161, sulle ultime due settimane fino a domani:
-- - una seduta ancora da fare (PLANNED) e un allenamento dello stesso giorno dell'atleta (il suo fuso, o Europe/Rome come
--   AthleteClock) dello stesso sport, o del gemello (corsa e trail, camminata e trekking);
-- - un allenamento che non ha gia' chiuso una seduta; per il gemello, solo se quel giorno non c'e' una seduta aperta del
--   suo sport esatto (quella la chiude lui);
-- - un allenamento per seduta e una seduta per allenamento: lo sport esatto prima, poi la prima per ora e id.
-- Una seduta saltata resta saltata.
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
           row_number() OVER (PARTITION BY a.id
                              ORDER BY (p.sport_type = a.sport_type) DESC, p.planned_at NULLS FIRST, p.id) AS for_activity,
           row_number() OVER (PARTITION BY p.id
                              ORDER BY (p.sport_type = a.sport_type) DESC, a.start_time, a.id) AS for_session
    FROM planned_sessions p
    JOIN zoned z ON z.user_id = p.user_id
    JOIN activities a ON a.user_id = p.user_id
        AND CAST(a.start_time AT TIME ZONE z.zone AS date) = p.planned_on
        AND (a.sport_type = p.sport_type
          OR (p.sport_type = 'RUNNING' AND a.sport_type = 'TRAIL')
          OR (p.sport_type = 'TRAIL' AND a.sport_type = 'RUNNING')
          OR (p.sport_type = 'WALKING' AND a.sport_type = 'HIKING')
          OR (p.sport_type = 'HIKING' AND a.sport_type = 'WALKING'))
    WHERE p.status = 'PLANNED'
      AND p.planned_on >= CURRENT_DATE - 14
      AND p.planned_on <= CURRENT_DATE + 1
      AND NOT EXISTS (SELECT 1 FROM planned_sessions c
                      WHERE c.user_id = a.user_id AND c.done_activity_id = a.id)
      AND (a.sport_type = p.sport_type
           OR NOT EXISTS (SELECT 1 FROM planned_sessions e
                          WHERE e.user_id = p.user_id AND e.planned_on = p.planned_on
                            AND e.sport_type = a.sport_type AND e.status = 'PLANNED'))
)
UPDATE planned_sessions s
SET status = 'DONE', done_activity_id = pairs.activity_id, updated_at = now()
FROM pairs
WHERE s.id = pairs.session_id AND pairs.for_activity = 1 AND pairs.for_session = 1;
