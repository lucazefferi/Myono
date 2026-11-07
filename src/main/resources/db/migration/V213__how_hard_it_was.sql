SET LOCAL lock_timeout = '5s';

-- V213__how_hard_it_was.sql
--
-- «Quanto hai spinto?» (07/11, Luca: «Aggiungi il tocco alla fine degli allenamenti e gare, tutti, con 10 livelli come
-- dolori»): lo sforzo detto dall'atleta, da 1 a 10, su ogni allenamento (activities: anche quelli fatti nell'app, che sono
-- un'attività come gli altri; e una gara, che arriva come l'allenamento del suo giorno), con il momento in cui l'ha detto.
-- La condizione fisica lo legge per sapere quanto è costato l'allenamento, anche senza orologio né cardiofrequenzimetro.
-- E il motivo nuovo dei messaggi del coach, EFFORT: la domanda arriva anche in chat. Il CHECK della V209 elencava otto
-- motivi: si riscrive con il nono.
--
-- CHI CANCELLA, E QUANDO: due colonne di un allenamento, che restano con la riga e se ne vanno con lei (l'account,
-- «ricomincia da capo», l'allenamento eliminato). I messaggi come per la V206: la pulizia notturna dopo 30 giorni.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: colonne vuote e un elenco di nomi di motivi.

ALTER TABLE activities
    ADD COLUMN effort SMALLINT CHECK (effort BETWEEN 1 AND 10),
    ADD COLUMN effort_at TIMESTAMPTZ;

ALTER TABLE coach_nudges DROP CONSTRAINT coach_nudges_kind_check;

ALTER TABLE coach_nudges
    ADD CONSTRAINT coach_nudges_kind_check CHECK (kind IN ('PAIN_PROPOSAL', 'DOMS_PROPOSAL', 'TEST_RESULT', 'SHORT_NIGHT',
                                                           'FUEL_FOR_TODAY', 'NO_MEAL_YET', 'ANNOUNCEMENT', 'TEST_MISSED',
                                                           'EFFORT'));
