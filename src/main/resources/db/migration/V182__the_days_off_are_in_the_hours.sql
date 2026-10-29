SET LOCAL lock_timeout = '5s';

-- V182__the_days_off_are_in_the_hours.sql
--
-- I giorni in cui l'atleta non si allena sono una cosa sola (Luca, 29/10: «unifica i giorni in cui non mi alleno»): «Non mi
-- alleno questo giorno» nei sette giorni di «Stile di vita e orari» (V180), settimana per settimana. Fino a oggi c'era anche
-- una scelta fissa in «Come organizzi la settimana» su /planned (users.never_train_days, V106, un bit per giorno, lunedì = 1),
-- e il riorganizzatore le rispettava tutte e due. Il codice di questo rilascio non la legge più: qui ognuno la ritrova nei
-- suoi orari. docs/DECISIONI.md 2026-10-29 (7), OPERAZIONI.md.
--
-- PER CHI HA SCELTO DEI GIORNI (never_train_days non nullo):
--   1. la settimana in vigore questa settimana diventa sua dal lunedì di questa settimana, se era copiata da una settimana
--      prima: le settimane passate restano com'erano, sono la storia;
--   2. chi non ha mai impostato gli orari riceve la sua prima settimana da questo lunedì, da confermare: i giorni scelti di
--      riposo, gli altri con il tetto della pagina (600 minuti, tutti i momenti), cioè «nessun limite» - una settimana mai
--      impostata non limitava niente, e con i giorni di riposo non deve cominciare a limitare il resto;
--   3. in ogni settimana da questa in avanti, quei giorni diventano «Non mi alleno», senza disciplina né momenti.
-- Lo stato delle settimane non cambia: confermata resta confermata, perché l'atleta quei giorni li aveva già scelti.
--
-- LA COLONNA RESTA, E NON SI LEGGE PIU': il codice di prima la legge per il minuto del rilascio, e si toglie con una
-- migrazione dopo (src/main/resources/db/CLAUDE.md). Una scelta salvata nel minuto del rilascio dal codice di prima non passa.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: i giorni di ognuno tradotti da SQL.

CREATE TEMP TABLE days_off ON COMMIT DROP AS
SELECT u.id AS user_id, u.never_train_days AS mask, date_trunc('week', now() AT TIME ZONE 'Europe/Rome')::date AS monday
  FROM users u
 WHERE u.never_train_days IS NOT NULL AND u.never_train_days BETWEEN 1 AND 126;

-- 1. La settimana copiata diventa sua da questo lunedì: la riga di questo lunedì, con i giorni dell'ultima scritta prima.
INSERT INTO athlete_weeks (user_id, week_start)
SELECT o.user_id, o.monday
  FROM days_off o
 WHERE NOT EXISTS (SELECT 1 FROM athlete_weeks w WHERE w.user_id = o.user_id AND w.week_start = o.monday)
   AND EXISTS (SELECT 1 FROM athlete_weeks w WHERE w.user_id = o.user_id AND w.week_start < o.monday);

INSERT INTO athlete_week_days (user_id, week_start, weekday, minutes, moments, sport)
SELECT o.user_id, o.monday, d.weekday, d.minutes, d.moments, d.sport
  FROM days_off o
  JOIN LATERAL (SELECT max(w.week_start) AS week_start FROM athlete_weeks w
                 WHERE w.user_id = o.user_id AND w.week_start < o.monday) last ON last.week_start IS NOT NULL
  JOIN athlete_week_days d ON d.user_id = o.user_id AND d.week_start = last.week_start
 WHERE NOT EXISTS (SELECT 1 FROM athlete_week_days t WHERE t.user_id = o.user_id AND t.week_start = o.monday);

-- 2. Chi non ha mai impostato gli orari: la prima settimana, da confermare.
INSERT INTO athlete_weeks (user_id, week_start)
SELECT o.user_id, o.monday
  FROM days_off o
 WHERE NOT EXISTS (SELECT 1 FROM athlete_weeks w WHERE w.user_id = o.user_id);

INSERT INTO athlete_week_days (user_id, week_start, weekday, minutes, moments)
SELECT o.user_id, o.monday, d, 600, 31
  FROM days_off o
 CROSS JOIN generate_series(1, 7) AS d
 WHERE NOT EXISTS (SELECT 1 FROM athlete_week_days t WHERE t.user_id = o.user_id AND t.week_start = o.monday);

-- 3. Da questa settimana in avanti, i giorni scelti sono di riposo.
UPDATE athlete_week_days d
   SET minutes = NULL, moments = 0, sport = NULL
  FROM days_off o
 WHERE d.user_id = o.user_id
   AND d.week_start >= o.monday
   AND (o.mask & (1 << (d.weekday - 1))) <> 0
   AND d.minutes IS NOT NULL;
