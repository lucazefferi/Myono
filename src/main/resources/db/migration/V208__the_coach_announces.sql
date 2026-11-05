SET LOCAL lock_timeout = '5s';

-- V208__the_coach_announces.sql
--
-- Un motivo nuovo per i messaggi che il coach scrive da solo (05/11, Luca: «Manda un messaggio in chat a tutti gli utenti,
-- così triggeriamo e testiamo pallino»): ANNOUNCEMENT, l'annuncio che da oggi il coach scrive in chat. Una volta per
-- atleta (CoachNudges.ANNOUNCEMENT_SUBJECT), agli account nati prima del rilascio e fino al 30/11, alla prima apertura
-- della Home o della chat. Il CHECK della V206 elencava i sei motivi di allora: si riscrive con il settimo.
--
-- CHI CANCELLA, E QUANDO: come per la V206 - la pulizia notturna dopo 30 giorni, l'account, «ricomincia da capo».
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: un elenco di nomi di motivi. Il nome dell'atleta lo mette Java nel messaggio.

ALTER TABLE coach_nudges DROP CONSTRAINT coach_nudges_kind_check;

ALTER TABLE coach_nudges
    ADD CONSTRAINT coach_nudges_kind_check CHECK (kind IN ('PAIN_PROPOSAL', 'DOMS_PROPOSAL', 'TEST_RESULT', 'SHORT_NIGHT',
                                                           'FUEL_FOR_TODAY', 'NO_MEAL_YET', 'ANNOUNCEMENT'));
