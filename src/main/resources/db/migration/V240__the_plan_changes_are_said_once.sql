SET LOCAL lock_timeout = '5s';

-- «Attenzione alle gambe» sulla Home e l'elenco «Cosa ti consiglio di cambiare» in scheda (Davide, 20/11): due carte che
-- l'atleta chiude con «Va bene» e «Ho capito», e che non tornano. La risposta si tiene come ogni motivo del coach: una riga
-- per atleta e soggetto (il giorno e la scheda per la Home, la seduta per l'elenco). Istantanea; nessun dato personale.
ALTER TABLE coach_nudges DROP CONSTRAINT coach_nudges_kind_check;

ALTER TABLE coach_nudges
    ADD CONSTRAINT coach_nudges_kind_check CHECK (kind IN ('PAIN_PROPOSAL', 'DOMS_PROPOSAL', 'TEST_RESULT', 'SHORT_NIGHT',
                                                           'FUEL_FOR_TODAY', 'NO_MEAL_YET', 'ANNOUNCEMENT', 'TEST_MISSED',
                                                           'EFFORT', 'WEIGH_TODAY', 'WEEK_SETUP', 'TODAY_PLAN',
                                                           'DAY_OPEN', 'DAY_CLOSE', 'CHECKUP_REPLY', 'OPEN_WORKOUT',
                                                           'PAIN_CHECK', 'CHANGES_SEEN'));
