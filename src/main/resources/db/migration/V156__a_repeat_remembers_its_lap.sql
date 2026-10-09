SET LOCAL lock_timeout = '5s';

-- V156__a_repeat_remembers_its_lap.sql
--
-- I giri dell'orologio riempiono le ripetute di una seduta a blocchi (09/10, DA-FARE §37 L5; Luca: «Giri dell'orologio»):
-- a fine seduta l'attivita' del .FIT, di Strava o del telefono si abbina alla seduta, e i giri scrivono i tempi che
-- l'atleta non aveva scritto. La ripetuta si ricorda da quale giro viene il suo tempo, per il «G4» accanto al numero e per
-- distinguere un tempo dell'orologio da uno scritto. Null quando l'ha scritto l'atleta, come ogni riga di prima.
--
-- CHI CANCELLA, E QUANDO: nessuna pulizia. E' della ripetuta, e va via con lei (ON DELETE CASCADE, V154).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna vuota.

ALTER TABLE workout_block_reps ADD COLUMN from_lap SMALLINT;
ALTER TABLE workout_block_reps ADD CONSTRAINT chk_workout_block_reps_from_lap
    CHECK (from_lap IS NULL OR from_lap BETWEEN 1 AND 500);
