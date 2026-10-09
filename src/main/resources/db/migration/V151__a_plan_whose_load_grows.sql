SET LOCAL lock_timeout = '5s';

-- V151__a_plan_whose_load_grows.sql
--
-- «Carico che cresce», per un piano fatto di schede (DA-FARE §37 L3, decisione 12 dell'08/10): le sedute delle settimane
-- dopo la prima sono quelle della scheda con la distanza o la durata aumentata, tre settimane di carico e una di
-- scarico. I numeri stanno in Java (LoadGrowth, che legge quelli di PlanWriter approvati il 03/10); qui solo la scelta
-- dell'atleta.
--
-- Falso per tutti i piani che ci sono: un default costante, la tabella non si riscrive.
--
-- CHI CANCELLA, E QUANDO: e' una colonna del piano, se ne va con lui.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna.

ALTER TABLE macro_cycles ADD COLUMN grows BOOLEAN NOT NULL DEFAULT false;
