SET LOCAL lock_timeout = '5s';

-- V171__a_session_says_it_was_moved.sql
--
-- Le abitudini sullo stile di vita (Luca, 22/10: «se sposta spesso delle sedute»). docs/DECISIONI.md 2026-10-22 (2).
--
-- planned_sessions.moved: se l'atleta ha spostato la seduta su un altro giorno dopo che e' nata (trascinata, cambiata
-- dal foglio, o spostata dal coach su sua richiesta: PlannedSession.moveTo e describe). Fino a qui una seduta spostata
-- non lo diceva: `touched` dice anche una nota cambiata, e `plan_day` c'e' solo per i piani di schede. La notte conta le
-- spostate per disciplina (PlannedSessionService.adherence) e ne fa un'abitudine (HabitEvidence).
--
-- Un booleano con un default costante: su PostgreSQL l'aggiunta tocca solo il catalogo. Le righe di prima si segnano
-- dove si puo' saperlo, cioe' le sedute di un piano di schede che non stanno piu' sul giorno per cui il piano le ha
-- scritte; le altre restano non spostate, e l'abitudine si costruisce da qui in avanti.
--
-- CHI CANCELLA, E QUANDO: la riga della seduta, con l'atleta o con il piano (ON DELETE CASCADE, come oggi).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna e un aggiornamento senza valori scritti.

ALTER TABLE planned_sessions ADD COLUMN moved BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE planned_sessions SET moved = TRUE WHERE plan_day IS NOT NULL AND plan_day <> planned_on;
