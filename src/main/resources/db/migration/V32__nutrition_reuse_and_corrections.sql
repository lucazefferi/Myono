-- Two changes to the meal log, both of them about not paying twice for the same sentence.
--
-- Logging a meal spends one AI interaction, because the calories and macros are estimated by a
-- model. That made two ordinary things expensive:
--
--   * eating the same thing again ("100 g di pasta al ragù", three times a week) paid for the same
--     estimate every time;
--   * correcting a wrong estimate cost a second interaction, because entries were immutable and the
--     only way to fix one was to delete it and log it again — and a wrong estimate off a photograph
--     is the normal case, not the rare one.
--
-- description_key is the normalised form of what the athlete typed, and it is what makes a repeat
-- free: before calling the model, we look for the same key belonging to the same athlete and reuse
-- the figures. Deliberately NOT backfilled. The rule for turning typed text into a key lives in one
-- place in Java, and an SQL expression here would be a second implementation of it that had to agree
-- with the first forever, including about accents. Old rows keep a null key, are never matched, and
-- the cache simply warms up as people eat.

ALTER TABLE nutrition_entries ADD COLUMN description_key varchar(300);

-- Scoped to the athlete, because the lookup is: partial index, since rows with no key are never
-- searched and rows with no calories cannot serve as a source.
CREATE INDEX idx_nutrition_entries_reuse
    ON nutrition_entries (user_id, description_key)
    WHERE description_key IS NOT NULL AND kcal IS NOT NULL;

-- Whether this row's figures were copied from an earlier entry instead of estimated again.
--
-- A separate flag rather than a fourth value of source, because the two say different things and the
-- athlete needs both: source is where the numbers came from originally (a model, or the athlete's own
-- correction), and this is whether answering cost an interaction. Folding them together would mean a
-- reused correction had to stop calling itself the athlete's own figures.
--
-- It exists to be shown. The athlete is being asked to economise on interactions, and "reused" on a
-- row is the only place the application can demonstrate what economising looks like.
ALTER TABLE nutrition_entries ADD COLUMN reused boolean NOT NULL DEFAULT false;

-- The corrections themselves need no schema change - the columns were already there and only the
-- application treated them as write-once - but the source constraint does. An entry the athlete has
-- corrected by hand is MANUAL: figures that are theirs rather than a model's guess. The value was
-- already in the enum and already allowed by the constraint; this comment is here so that the next
-- person to read the constraint knows MANUAL is now reachable, which it never was before.
COMMENT ON COLUMN nutrition_entries.source IS
    'TEXT and PHOTO are model estimates. MANUAL is an entry the athlete corrected by hand.';
