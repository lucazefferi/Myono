SET LOCAL lock_timeout = '5s';

-- V284__calisthenics_is_a_place.sql
--
-- Calisthenics (12/12, Luca: «d'ora in poi solo palestra corsa camminata trekking trail running CrossFit Hyrox calisthenics
-- OCR», and «anche calisthenics» among the cards Myono writes) is where an athlete trains: their bodyweight, a bar, parallel
-- bars and rings. Its cards are gym cards, run with the gym tracker; the model writes them from those exercises only.
--
-- Chi cancella da qui: niente cresce - un valore in più per la colonna che c'è.
ALTER TABLE users DROP CONSTRAINT chk_users_training_place;
ALTER TABLE users ADD CONSTRAINT chk_users_training_place
    CHECK (training_place IS NULL OR training_place IN ('FULL_GYM', 'BASIC_GYM', 'HOME_DUMBBELLS', 'BODYWEIGHT',
                                                        'CALISTHENICS'));
