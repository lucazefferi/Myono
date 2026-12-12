SET LOCAL lock_timeout = '5s';

-- V285__a_card_of_another_sport.sql
--
-- A card for a sport the app does not have (12/12, Luca: «deve esserci anche tessera "altro" per permettere a utente di
-- inserire la disciplina a mano, e modello deve capire che disciplina e creare delle schede opportune»). docs/DECISIONI.md
-- 2026-12-12 (7).
--
-- training_plans.sport takes OTHER, and sport_name is the sport's name as the athlete wrote it («MMA», «Calcio»): at most
-- 40 characters (TextLimits.OTHER_SPORT_NAME, like planned_sessions.sport_name, V222), only on an OTHER card.
-- training_plan_blocks and workout_blocks get the block's own words: title («Shadow boxing», at most 60) and how («Combinazioni
-- jab-diretto-gancio...», at most 400). A block of another sport has no kind of its own beyond warm-up, work, cool-down: what
-- it is lives in those words. workout_blocks copies them when the card is run, like everything else of the card.
--
-- Chi cancella da qui: niente cresce - colonne di righe che ci sono già, e vanno via con la scheda, la seduta o l'account.
--
-- Niente dati personali in questa migrazione: un vincolo rifatto e cinque colonne vuote.

ALTER TABLE training_plans DROP CONSTRAINT chk_training_plans_sport;
ALTER TABLE training_plans ADD CONSTRAINT chk_training_plans_sport
    CHECK (sport IN ('RUNNING', 'TRAIL', 'STRENGTH', 'WALKING', 'HIKING', 'SWIMMING', 'HYROX', 'OCR', 'CROSSFIT', 'OTHER'));

ALTER TABLE training_plans
    ADD COLUMN sport_name VARCHAR(40),
    ADD CONSTRAINT chk_training_plans_sport_name CHECK (sport_name IS NULL
        OR (sport = 'OTHER' AND char_length(btrim(sport_name)) BETWEEN 1 AND 40));

ALTER TABLE training_plan_blocks
    ADD COLUMN title VARCHAR(60),
    ADD COLUMN how VARCHAR(400);

ALTER TABLE workout_blocks
    ADD COLUMN title VARCHAR(60),
    ADD COLUMN how VARCHAR(400);

COMMENT ON COLUMN training_plans.sport_name IS
    'Il nome dello sport che l''app non ha, scritto dall''atleta; solo su una scheda OTHER.';
COMMENT ON COLUMN training_plan_blocks.title IS 'Il nome del blocco di una scheda OTHER («Shadow boxing»).';
COMMENT ON COLUMN training_plan_blocks.how IS 'Come si fa il blocco di una scheda OTHER, in parole.';
