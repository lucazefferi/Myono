SET LOCAL lock_timeout = '5s';

-- V147__a_pain_remembers_what_the_home_proposed.sql
--
-- Un dolore ricorda quando ha avuto l'ultimo numero, e quando la home ne ha proposto le sedute aggiunte (06/10).
--
-- IL DIFETTO: la riga della home «da quando l'hai segnato hai aggiunto una seduta…» restava dopo un No, fino al giorno
-- di «Come va?». Luca, 06/10: «risolvi». La home deve sapere che quelle sedute le ha gia' proposte: added_proposed_at,
-- e contano come aggiunte solo le sedute nate dopo il piu' recente fra l'ultimo numero e la proposta.
--
-- RATED_AT: «l'ultimo numero» era updated_at, e il trigger di tutte le tabelle (V104) lo sposta a ogni UPDATE: segnare
-- la proposta avrebbe spostato anche «Come va?» (due giorni dall'ultimo numero) e i tre giorni di un dolore forte.
-- Ora e' una colonna sua, scritta solo da un numero. Le righe che ci sono la prendono da updated_at: in un UPDATE il
-- SET legge la riga di prima, quindi il trigger che sposta updated_at non la tocca.
--
-- RETENTION: invariata, quella dei dolori («passato», la X, il reset, l'account).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: due colonne, e una copia di una data che c'e' gia'.

ALTER TABLE pain_reports
    ADD COLUMN rated_at TIMESTAMPTZ,
    ADD COLUMN added_proposed_at TIMESTAMPTZ;

UPDATE pain_reports SET rated_at = updated_at;

ALTER TABLE pain_reports
    ALTER COLUMN rated_at SET DEFAULT now(),
    ALTER COLUMN rated_at SET NOT NULL;

COMMENT ON COLUMN pain_reports.rated_at IS
    'L''ultimo numero da 1 a 10: «Come va?» due giorni dopo, e i tre giorni di un dolore forte. Lo scrive solo un numero.';
COMMENT ON COLUMN pain_reports.added_proposed_at IS
    'Quando la home ha proposto in chat le sedute aggiunte dopo il numero, o null: quelle non si ripropongono.';
