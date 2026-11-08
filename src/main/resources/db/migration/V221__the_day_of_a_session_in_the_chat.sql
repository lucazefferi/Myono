SET LOCAL lock_timeout = '5s';

-- Il giorno di una seduta, di un test o di una gara, il coach lo dice in chat (Luca, 08/11: «ogni giorno in cui è prevista
-- una seduta di allenamento, di test o di gara, il coach ti manda una notifica in chat, solo in chat»). Un motivo nuovo,
-- TODAY_PLAN, nel CHECK di coach_nudges.kind. docs/DECISIONI.md 2026-11-08 (7). Istantanea; nessun dato personale.

ALTER TABLE coach_nudges DROP CONSTRAINT coach_nudges_kind_check;

ALTER TABLE coach_nudges
    ADD CONSTRAINT coach_nudges_kind_check CHECK (kind IN ('PAIN_PROPOSAL', 'DOMS_PROPOSAL', 'TEST_RESULT', 'SHORT_NIGHT',
                                                           'FUEL_FOR_TODAY', 'NO_MEAL_YET', 'ANNOUNCEMENT', 'TEST_MISSED',
                                                           'EFFORT', 'WEIGH_TODAY', 'WEEK_SETUP', 'TODAY_PLAN'));
