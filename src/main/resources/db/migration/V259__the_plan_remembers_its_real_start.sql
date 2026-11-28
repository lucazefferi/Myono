SET LOCAL lock_timeout = '5s';

-- Il giorno vero da cui parte il mese del piano (docs/DECISIONI.md 2026-11-28 (5)). Luca, 28/11: riassegnare lo stesso piano
-- da «Utenti» fa ripartire mese e settimana da zero (plan_since adesso), ed è il modo di dare a un atleta un tetto nuovo; ma
-- la spesa di prima non era più in nessuna cifra della pagina - «se supera le 2,81 lo vedi graficamente o non lo puoi
-- sapere?». plan_anchor è il giorno in cui il piano è cambiato davvero (da un piano a un altro): riassegnare lo stesso
-- piano non lo sposta, e la pagina ne conta il «mese vero», che dopo un reset dice la spesa vera di quel mese.
--
-- VUOTO VUOL DIRE plan_since: un account nuovo, o uno il cui piano non è mai stato riassegnato uguale, non ha bisogno di
-- altro (AdminUsersRepository.page lo legge con COALESCE).
--
-- PER CHI È GIÀ STATO RESETTATO (il 28/11, prima di questa colonna): il registro dei cambi lo dice. Se l'ultimo cambio di
-- piano di un account è stato verso lo stesso piano, il giorno vero è quello dell'ultimo cambio verso un piano diverso,
-- quando il registro ce l'ha; senza, resta vuoto.
--
-- CHI CANCELLA, E QUANDO: è una colonna dell'account, e se ne va con lui.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna, e un valore calcolato dalle righe che ci sono.

ALTER TABLE users ADD COLUMN plan_anchor TIMESTAMPTZ;

WITH last_change AS (
    SELECT DISTINCT ON (user_id) user_id, before_value, after_value
      FROM account_changes
     WHERE what = 'PLAN'
     ORDER BY user_id, created_at DESC, id DESC),
real_change AS (
    SELECT user_id, max(created_at) AS at
      FROM account_changes
     WHERE what = 'PLAN' AND before_value IS DISTINCT FROM after_value
     GROUP BY user_id)
UPDATE users u
   SET plan_anchor = r.at
  FROM last_change l JOIN real_change r ON r.user_id = l.user_id
 WHERE u.id = l.user_id
   AND l.before_value = l.after_value
   AND u.plan_since IS NOT NULL
   AND r.at < u.plan_since;
