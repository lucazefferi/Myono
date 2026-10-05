SET LOCAL lock_timeout = '5s';

-- V142__a_record_for_every_discipline.sql
--
-- I record scritti a mano, per ogni disciplina.
--
-- CHIESTO COSI' (Luca, 05/10, con la tendina «Dove va» del foglio dei record ferma a corsa, palestra, Hyrox, nuoto e
-- altro): «In tutti i campi di selezione di discipline deve apparire questa lista, anche nei record e nell'inserimento
-- manuale dei record», e «Devo poter inserire anche record di distanza massima per corsa camminata trekking trail
-- running e nuoto». Le aree diventano una per disciplina (RecordArea): si aggiungono trail, camminata, trekking, OCR e
-- CrossFit. La distanza piu' lunga non ha bisogno di una colonna: e' un record dell'area con la misura DISTANCE e il
-- nome 'longest' (RecordChoice), e la misura il vincolo la permette gia'.
--
-- Il vincolo si allarga e basta: nessuna riga cambia. Su athlete_records e su athlete_hidden_records, il nascondiglio dei record calcolati,
-- che tiene la stessa colonna.
--
-- RETENTION: invariata, storia dell'atleta (cascade da users). Nessun lavoro nuovo.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: due vincoli.

ALTER TABLE athlete_records DROP CONSTRAINT chk_athlete_records_area;
ALTER TABLE athlete_records ADD CONSTRAINT chk_athlete_records_area
    CHECK (area IN ('RUN', 'TRAIL', 'GYM', 'WALK', 'HIKE', 'SWIM', 'HYROX', 'OCR', 'CROSSFIT', 'OTHER'));

ALTER TABLE athlete_hidden_records DROP CONSTRAINT athlete_hidden_records_area_known;
ALTER TABLE athlete_hidden_records ADD CONSTRAINT athlete_hidden_records_area_known
    CHECK (area IN ('RUN', 'TRAIL', 'GYM', 'WALK', 'HIKE', 'SWIM', 'HYROX', 'OCR', 'CROSSFIT', 'OTHER'));
