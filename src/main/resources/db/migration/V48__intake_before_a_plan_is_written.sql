-- The three questions that must be answered before anything is written for an athlete.
--
-- Asked for in these words: "quando chiedo di crearmi una scheda, un piano alimentare o un piano di
-- allenamento deve SEMPRE esserci tre fasi: 1 campo reale per descrivere che obiettivi hai (domanda
-- del coach 'cosa vorresti ottenere?'), 2 'hai infortuni pregressi o in atto o limitazioni di
-- qualche tipo?' per definire che esercizi dare, 3 'soffro di patologie alimentari, metaboliche,
-- insuliniche o allergie' (importantissimo campo allergie, non vogliamo conseguenze legali per una
-- dieta fatta male)".
--
-- Until now all three generators worked from the profile, the goals and the training history alone.
-- An injury or an allergy reached them only if the athlete had happened to write it into a note at
-- some point in the past - so a plan could be produced for somebody who had never once been asked
-- whether there was anything in their body or their diet that should change it. For a training
-- schedule that is a bad plan. For food it is worse than that.
--
-- Three columns rather than a table: there is exactly one answer to each question per athlete, they
-- are read together every time and never listed, and a row per answer would be a join for a value
-- that is one text field. Nullable, because an existing account has answered nothing yet and the
-- questions are asked at the moment a plan is requested, not retroactively.
--
-- Health data, held under the consent the account already gives, and included in the GDPR export and
-- erasure with everything else on this row.

ALTER TABLE users
    ADD COLUMN intake_intent TEXT,
    ADD COLUMN intake_limitations TEXT,
    ADD COLUMN intake_diet_conditions TEXT,
    -- Set when the athlete states plainly that there is nothing to declare on question 3. It is not
    -- the same as an empty box and the difference is the whole point of the column: a blank field is
    -- a question nobody answered, and a food plan must never be written on the assumption that
    -- silence means "no allergies". Ticking this is an answer; leaving the box empty is not.
    ADD COLUMN intake_no_diet_conditions BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN intake_updated_at TIMESTAMPTZ;
