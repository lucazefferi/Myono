SET LOCAL lock_timeout = '5s';

-- «Braccio singolo» / «Gamba singola» chosen on the schedule while creating or editing it (11/12, Davide: «In modifica
-- scheda [...] non c'è possibilità di selezionare se unilaterale o no»): every workout of the schedule starts with the box
-- ticked. A constant default: instant on a populated table.
ALTER TABLE training_plan_exercises ADD COLUMN single_limb BOOLEAN NOT NULL DEFAULT FALSE;
