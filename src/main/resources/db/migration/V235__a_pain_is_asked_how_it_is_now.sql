SET LOCAL lock_timeout = '5s';

-- «Com'è adesso?» su un dolore o un infortunio aperto, in chat, con tre bottoni (Luca, 16/11: «Infortuni deve chiedere con
-- colori di aggiornare se è migliorato peggiorato o passato»; la strada (c): un messaggio di Java quando un dolore non ha un
-- numero nuovo da due giorni o un infortunio è aperto da una finestra del suo tipo, sette finché non è letta, V236).
-- docs/DECISIONI.md 2026-11-16 (4).
-- Istantanea; nessun dato personale.

-- Il motivo nuovo nel CHECK di coach_nudges.kind: una riga per atleta, per dolore o infortunio e per finestra, e una per
-- giorno, che tiene la carta una volta sola.
ALTER TABLE coach_nudges DROP CONSTRAINT coach_nudges_kind_check;

ALTER TABLE coach_nudges
    ADD CONSTRAINT coach_nudges_kind_check CHECK (kind IN ('PAIN_PROPOSAL', 'DOMS_PROPOSAL', 'TEST_RESULT', 'SHORT_NIGHT',
                                                           'FUEL_FOR_TODAY', 'NO_MEAL_YET', 'ANNOUNCEMENT', 'TEST_MISSED',
                                                           'EFFORT', 'WEIGH_TODAY', 'WEEK_SETUP', 'TODAY_PLAN',
                                                           'DAY_OPEN', 'DAY_CLOSE', 'CHECKUP_REPLY', 'OPEN_WORKOUT',
                                                           'PAIN_CHECK'));
