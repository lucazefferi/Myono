SET LOCAL lock_timeout = '5s';

-- V141__hyrox_stations.sql
--
-- Quante stazioni ha una seduta di Hyrox in programma.
--
-- CHIESTO COSI' (Luca, 05/10, sul foglio «Nuova seduta»): «Ogni disciplina deve chiedere le informazioni corrette (corsa
-- camminata trail trekking e nuoto distanza, palestra la scheda da fare, Hyrox numero di stazioni ecc)». Il foglio
-- chiedeva a tutte le discipline chilometri, minuti e scheda; una simulazione Hyrox si descrive con le stazioni che fa,
-- e la riga non aveva un posto per dirlo.
--
-- Da 1 a 8: le stazioni di una gara Hyrox sono otto (SkiErg, slitta spinta, slitta tirata, burpee broad jump, remo,
-- farmer carry, affondi con il sacco, wall ball), e una seduta ne fa tutte o una parte. NULL per ogni altra disciplina
-- e per le sedute scritte prima: il server la tiene solo su una seduta di Hyrox (PlannedSessionService.parse).
--
-- RETENTION: agenda dell'atleta, se ne va con la riga (cascade da users). Nessun lavoro nuovo.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna vuota.

ALTER TABLE planned_sessions ADD COLUMN stations SMALLINT;

ALTER TABLE planned_sessions ADD CONSTRAINT chk_planned_stations
    CHECK (stations IS NULL OR stations BETWEEN 1 AND 8);

COMMENT ON COLUMN planned_sessions.stations IS
    'Le stazioni di una seduta di Hyrox, da 1 a 8. NULL per ogni altra disciplina.';
