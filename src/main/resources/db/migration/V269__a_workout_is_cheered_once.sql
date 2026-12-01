SET LOCAL lock_timeout = '5s';
SET LOCAL statement_timeout = '10min';

-- Il messaggio di Java cinque minuti dopo un allenamento (01/12, Davide: «complimenti per il tuo allenamento [...] il terzo
-- allenamento della settimana»; docs/DECISIONI.md 2026-12-01 (14)): il motivo WORKOUT_DONE, una riga per allenamento, con
-- l'id della riga di activities come soggetto (WorkoutCheers). E il 01/12 se ne vanno dal codice CHECKUP_REPLY e SLEEP_REPLY,
-- la risposta del modello al check-up e il messaggio sul sonno: restano ammessi qui finché le loro righe ci sono, cioè per i
-- trenta giorni della pulizia (CoachNudges.purgeOld), e si tolgono da questo CHECK in una migrazione dopo.
-- Istantanea; nessun dato personale. Chi cancella: la pulizia dei trenta giorni, come ogni riga di coach_nudges.
ALTER TABLE coach_nudges DROP CONSTRAINT coach_nudges_kind_check;

ALTER TABLE coach_nudges
    ADD CONSTRAINT coach_nudges_kind_check CHECK (kind IN ('PAIN_PROPOSAL', 'DOMS_PROPOSAL', 'TEST_RESULT', 'SHORT_NIGHT',
                                                           'FUEL_FOR_TODAY', 'NO_MEAL_YET', 'ANNOUNCEMENT', 'TEST_MISSED',
                                                           'EFFORT', 'WEIGH_TODAY', 'WEEK_SETUP', 'TODAY_PLAN',
                                                           'DAY_OPEN', 'DAY_CLOSE', 'CHECKUP_REPLY', 'OPEN_WORKOUT',
                                                           'PAIN_CHECK', 'CHANGES_SEEN', 'SLEEP_REPLY', 'WORKOUT_DONE'));

-- Il giro di ogni minuto cerca gli allenamenti entrati fra sei ore e cinque minuti fa, per tutti gli atleti in una query:
-- senza un indice sull'ora di entrata sarebbe una lettura di tutta la tabella ogni minuto, su ogni istanza. Un indice su
-- una colonna sola, scritta una volta (created_at non si aggiorna). Il tempo di statement più largo è per la costruzione
-- dell'indice su una tabella già piena.
CREATE INDEX IF NOT EXISTS idx_activities_created_at ON activities (created_at);
