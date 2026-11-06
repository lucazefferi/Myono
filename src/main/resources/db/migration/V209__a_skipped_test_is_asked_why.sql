SET LOCAL lock_timeout = '5s';

-- V209__a_skipped_test_is_asked_why.sql
--
-- Un motivo nuovo per i messaggi che il coach scrive da solo (06/11, Davide: «Il test non l'ho fatto, i test vanno trattati
-- come allenamenti se non entra nessun allenamento di stessa disciplina deve contare come non fatto e chiedere perché e
-- imparare dalle sue risposte»): TEST_MISSED, un test passato senza l'allenamento della sua disciplina. Il coach chiede
-- perché è saltato invece di «Hai fatto ...: scrivi il risultato», che resta per i test con il loro allenamento. Il CHECK
-- della V208 elencava sette motivi: si riscrive con l'ottavo.
--
-- CHI CANCELLA, E QUANDO: come per la V206 - la pulizia notturna dopo 30 giorni, l'account, «ricomincia da capo».
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: un elenco di nomi di motivi.

ALTER TABLE coach_nudges DROP CONSTRAINT coach_nudges_kind_check;

ALTER TABLE coach_nudges
    ADD CONSTRAINT coach_nudges_kind_check CHECK (kind IN ('PAIN_PROPOSAL', 'DOMS_PROPOSAL', 'TEST_RESULT', 'SHORT_NIGHT',
                                                           'FUEL_FOR_TODAY', 'NO_MEAL_YET', 'ANNOUNCEMENT', 'TEST_MISSED'));
