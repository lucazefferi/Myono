SET LOCAL lock_timeout = '5s';

-- Il sonno di stanotte arrivato dopo il buongiorno (23/11, Luca): il coach riprende i consigli del mattino, confermandoli o
-- cambiandoli, una volta al giorno. Il motivo si tiene come ogni messaggio del coach: una riga per atleta e giorno.
-- Istantanea; nessun dato personale.
ALTER TABLE coach_nudges DROP CONSTRAINT coach_nudges_kind_check;

ALTER TABLE coach_nudges
    ADD CONSTRAINT coach_nudges_kind_check CHECK (kind IN ('PAIN_PROPOSAL', 'DOMS_PROPOSAL', 'TEST_RESULT', 'SHORT_NIGHT',
                                                           'FUEL_FOR_TODAY', 'NO_MEAL_YET', 'ANNOUNCEMENT', 'TEST_MISSED',
                                                           'EFFORT', 'WEIGH_TODAY', 'WEEK_SETUP', 'TODAY_PLAN',
                                                           'DAY_OPEN', 'DAY_CLOSE', 'CHECKUP_REPLY', 'OPEN_WORKOUT',
                                                           'PAIN_CHECK', 'CHANGES_SEEN', 'SLEEP_REPLY'));
