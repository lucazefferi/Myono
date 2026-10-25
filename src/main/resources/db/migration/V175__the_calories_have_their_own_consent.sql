SET LOCAL lock_timeout = '5s';

-- Un consenso per lettura, e le calorie hanno il loro (25/10, Luca: «Ogni interruttore deve chiedere permesso solo di
-- quello che riguarda se stesso»).
--
-- Fino a qui le calorie viaggiavano sotto il consenso dei passi: il testo 3 le nominava nello stesso sì, che era uno per
-- tutte le letture. Ora ogni interruttore di «I tuoi consensi» chiede la sua, e le calorie sono un interruttore.
--
-- I consensi già dati restano validi (Luca: «Com'è»): chi ha detto sì ai passi ha detto sì anche alle calorie, nello
-- stesso testo, e la riga delle calorie nasce con la stessa data e lo stesso testo di quella dei passi. Nessun dato
-- scritto qui: è una copia di righe che ci sono già.
--
-- Chi cancella: come le altre righe di health_consents, «Elimina i dati importati», il reset e l'account.
ALTER TABLE health_consents DROP CONSTRAINT chk_health_consent_scope;

ALTER TABLE health_consents
    ADD CONSTRAINT chk_health_consent_scope CHECK (scope IN ('steps', 'energy', 'workouts', 'sleep'));

INSERT INTO health_consents (user_id, scope, granted_at, text_version, renewed_at, last_read_at)
SELECT user_id, 'energy', granted_at, text_version, renewed_at, last_read_at
  FROM health_consents
 WHERE scope = 'steps'
ON CONFLICT (user_id, scope) DO NOTHING;
