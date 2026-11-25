SET LOCAL lock_timeout = '5s';

-- Il Premium va via (Luca, 23/11: «Premium va via»; docs/lavoro/DA-FARE.md §107, punto 1; DECISIONI 2026-11-24 (6)).
--
-- Restano il Gratuito e il Pro. Chi oggi ha il Premium - i tester, messi lì a mano da un admin dalla pagina «Utenti»,
-- perché i pagamenti non sono attivi e nessuno l'ha comprato - passa al Pro, che dal 24/11 ha le foto e i piani gara che
-- erano del Premium. Con una migrazione e non a mano, perché il CHECK qui sotto non lascia più scrivere PREMIUM, e una riga
-- rimasta PREMIUM l'applicazione la leggerebbe come Gratuito (AthletePlan.fromIdOrFree, il lato chiuso): un tester che
-- perde il piano il giorno del deploy. plan_since resta com'era: il mese del piano non riparte.
--
-- I contatori anonimi della pagina «App» (feature_uses, V246) dei limiti del Premium si sommano a quelli del Pro dello
-- stesso giorno, e le righe del Premium se ne vanno: la pagina non ha più la colonna del Premium. Sono conti per giorno,
-- senza chi. Il CHECK di feature_uses resta com'è, con i tre valori del Premium: durante il deploy l'applicazione di prima
-- serve ancora le pagine, e un limite toccato da un tester in quel minuto si scrive ancora come Premium. Con il CHECK
-- stretto qui sarebbe un errore su una sua chiamata; così è una riga che nessuno legge, che la pulizia della notte porta via
-- con le altre (AppUsageRepository, i giorni che la pagina tiene). Il CHECK si stringe in una migrazione dopo.
--
-- Nessun dato personale qui dentro, come in ogni migrazione di questo progetto: un valore del piano, uguale per tutte le
-- righe che lo hanno.
ALTER TABLE users DROP CONSTRAINT IF EXISTS chk_users_plan;

UPDATE users SET plan = 'PRO' WHERE plan = 'PREMIUM';

ALTER TABLE users
    ADD CONSTRAINT chk_users_plan CHECK (plan IN ('FREE', 'PRO'));

INSERT INTO feature_uses (day, feature, uses)
SELECT day, 'LIMIT_PRO_' || substring(feature FROM length('LIMIT_PREMIUM_') + 1), uses
FROM feature_uses
WHERE feature IN ('LIMIT_PREMIUM_QUESTIONS', 'LIMIT_PREMIUM_PHOTOS', 'LIMIT_PREMIUM_SPEND')
ON CONFLICT (day, feature) DO UPDATE SET uses = feature_uses.uses + EXCLUDED.uses;

DELETE FROM feature_uses
WHERE feature IN ('LIMIT_PREMIUM_QUESTIONS', 'LIMIT_PREMIUM_PHOTOS', 'LIMIT_PREMIUM_SPEND');
