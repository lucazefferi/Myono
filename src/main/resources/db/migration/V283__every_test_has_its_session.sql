SET LOCAL lock_timeout = '5s';

-- V283__every_test_has_its_session.sql
--
-- A test is a session (11/12, Luca: «Il test VALE come una seduta! Devono essere trattati allo stesso modo»). From now on a
-- test with a discipline always gets a session of it on its day (AthleteEventService.giveTheTestItsSession). The tests from
-- today on that were left alone - a test marked by hand, or one whose session «Riorganizza» moved before 11/12 - get theirs
-- here, once: the discipline and the day of the test, its name as the note, and for a strength test the strength test card
-- when the athlete has one (V211). A day that already has a session of that discipline, planned or done, is left as it is.
--
-- CHI CANCELLA, E QUANDO: sono sedute come le altre, e se ne vanno come loro (l'atleta, il piano, l'account).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: le righe nascono da quelle che ci sono, nessun valore scritto qui.

INSERT INTO planned_sessions (id, user_id, sport_type, planned_on, status, note, plan_id)
SELECT gen_random_uuid(), e.user_id, e.sport, e.event_on, 'PLANNED', left(e.title, 300),
       CASE WHEN e.sport = 'STRENGTH'
            THEN (SELECT p.id FROM training_plans p WHERE p.user_id = e.user_id AND p.strength_test) END
FROM (SELECT DISTINCT ON (user_id, event_on, sport) user_id, event_on, sport, title
      FROM athlete_events
      WHERE kind = 'TEST' AND sport IS NOT NULL AND event_on >= current_date
      ORDER BY user_id, event_on, sport, created_at) e
WHERE NOT EXISTS (SELECT 1 FROM planned_sessions s
                  WHERE s.user_id = e.user_id AND s.planned_on = e.event_on AND s.sport_type = e.sport
                    AND s.status IN ('PLANNED', 'DONE'));
