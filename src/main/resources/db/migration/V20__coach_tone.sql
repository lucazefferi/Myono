-- How direct the coach is, and how direct the nutrition side is.
--
-- Two columns rather than one, because they are genuinely different questions. Somebody who wants
-- to be pushed hard in the gym does not necessarily want to be pushed about what they ate, and that
-- is precisely the pair where conflating the two does harm.
--
-- The setting changes the wording and nothing else. The numbers, the refusals and the safety rules
-- are identical on all three levels - see CoachTone, where the instructions live. A tone that
-- changed what the coach was willing to recommend would be a way of talking the application out of
-- its own limits.
--
-- Everyone starts balanced, including existing accounts, because that is the behaviour they already
-- have: the prompt they were getting is the middle setting written down.
ALTER TABLE users
    ADD COLUMN coach_tone     VARCHAR(10) NOT NULL DEFAULT 'balanced',
    ADD COLUMN nutrition_tone VARCHAR(10) NOT NULL DEFAULT 'balanced';

ALTER TABLE users
    ADD CONSTRAINT users_coach_tone_known
        CHECK (coach_tone IN ('easy', 'balanced', 'strict')),
    ADD CONSTRAINT users_nutrition_tone_known
        CHECK (nutrition_tone IN ('easy', 'balanced', 'strict'));

COMMENT ON COLUMN users.coach_tone IS
    'How direct the training coach is. Wording only - never what it is willing to recommend.';
COMMENT ON COLUMN users.nutrition_tone IS
    'The same, for anything about eating. Separate on purpose.';
