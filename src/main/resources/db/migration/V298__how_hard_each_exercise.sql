-- How hard each exercise of a card is pushed (21/12, Luca: «Non lasciane due ma RIR», «alcuni devono essere a cedimento e
-- deve scrivere "CED"»). The coach chooses it per exercise and the card shows it: null is no target, 0 is to failure (CED),
-- 1 to 5 the repetitions left in reserve (RIR). A column with no default, so the cards written before stay without one.
SET LOCAL lock_timeout = '5s';

ALTER TABLE training_plan_exercises
    ADD COLUMN effort SMALLINT NULL CHECK (effort BETWEEN 0 AND 5);
