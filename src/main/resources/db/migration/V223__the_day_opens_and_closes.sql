SET LOCAL lock_timeout = '5s';

-- L'apertura (alle 8) e la chiusura (alle 20) della giornata in chat, e la risposta al check-up fatto dopo l'apertura (Luca,
-- 09/11: «il mood e il tono e il contenuto dei messaggi deve sempre adattarsi agli allenamenti precedenti e alla condizione
-- attuale e note e dolori e impegni futuri»). Tre motivi nuovi nel CHECK di coach_nudges.kind: una riga per atleta e giorno,
-- che tiene il messaggio scritto una volta sola. docs/DECISIONI.md 2026-11-09 (15). Istantanea; nessun dato personale.

ALTER TABLE coach_nudges DROP CONSTRAINT coach_nudges_kind_check;

ALTER TABLE coach_nudges
    ADD CONSTRAINT coach_nudges_kind_check CHECK (kind IN ('PAIN_PROPOSAL', 'DOMS_PROPOSAL', 'TEST_RESULT', 'SHORT_NIGHT',
                                                           'FUEL_FOR_TODAY', 'NO_MEAL_YET', 'ANNOUNCEMENT', 'TEST_MISSED',
                                                           'EFFORT', 'WEIGH_TODAY', 'WEEK_SETUP', 'TODAY_PLAN',
                                                           'DAY_OPEN', 'DAY_CLOSE', 'CHECKUP_REPLY'));
