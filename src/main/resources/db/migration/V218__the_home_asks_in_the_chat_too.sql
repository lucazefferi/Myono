SET LOCAL lock_timeout = '5s';

-- V218__the_home_asks_in_the_chat_too.sql
--
-- Le richieste della Home anche in chat (08/11, Luca: «tutti i messaggi che appaiono in home devono allo stesso tempo inviare
-- un messaggio e una notifica in chat»): «Pesati oggi» (WEIGH_TODAY) e «Sistema la settimana» (WEEK_SETUP), due motivi nuovi
-- dei messaggi del coach. Il CHECK della V213 elencava nove motivi: si riscrive con l'undicesimo.
--
-- CHI CANCELLA, E QUANDO: come per la V206, la pulizia notturna dopo 30 giorni. NIENTE DATI PERSONALI: un elenco di nomi.

ALTER TABLE coach_nudges DROP CONSTRAINT coach_nudges_kind_check;

ALTER TABLE coach_nudges
    ADD CONSTRAINT coach_nudges_kind_check CHECK (kind IN ('PAIN_PROPOSAL', 'DOMS_PROPOSAL', 'TEST_RESULT', 'SHORT_NIGHT',
                                                           'FUEL_FOR_TODAY', 'NO_MEAL_YET', 'ANNOUNCEMENT', 'TEST_MISSED',
                                                           'EFFORT', 'WEIGH_TODAY', 'WEEK_SETUP'));
