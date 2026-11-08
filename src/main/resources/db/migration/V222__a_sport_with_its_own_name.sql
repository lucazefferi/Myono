SET LOCAL lock_timeout = '5s';

-- Uno sport che l'app non ha, con il nome scritto dall'atleta (Luca, 08/11: «io domenica farò motocross. Viene messo a
-- calendario [...] con una icona neutra [...] il coach però deve comunque leggere cosa c'è scritto»). docs/DECISIONI.md
-- 2026-11-08 (8).
--
-- sport_name: il nome di una seduta di sport OTHER («Motocross»), al più 40 caratteri; null per ogni altra seduta. Lo scrive
-- solo l'atleta, dal foglio «Nuova seduta» o da «Altro sport» di «Scegli la scheda». Le attività registrate a mano o avviate
-- tengono il nome nel loro titolo, che c'è già.
--
-- Istantanea: una colonna nullabile senza default. Chi cancella: una colonna di planned_sessions, va via con la seduta e con
-- l'account. Nessun dato personale.
ALTER TABLE planned_sessions ADD COLUMN sport_name VARCHAR(40);
