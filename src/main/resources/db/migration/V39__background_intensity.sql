-- V39__background_intensity.sql
-- How strongly the background artwork is painted, or whether it is painted at all.
--
-- The application grew a drawn background - a dark hall with one lamp, a track at the end of the day -
-- kept deliberately faint. Faint is a judgement made on one screen, and screens differ: on a bright
-- phone outdoors it can read as smudges, and somebody who finds any texture behind text tiring should
-- not have to live with it. So it is a setting, next to the colour selector that is already there.
--
-- A THIRD COLUMN RATHER THAN A VALUE IN preferred_theme OR preferred_accent, for the same reason those
-- two are separate from each other: three independent decisions - the light you are in, the colour you
-- like, and how much texture you can read over - and collapsing any two of them means changing one
-- silently changes another.
--
-- NOT NULL WITH A DEFAULT, like the other two: every page writes something into data-background on the
-- <html> element, so "unset" would only ever mean the default.
--
-- Validated against the Background enum before it is stored and again when it is read; the CHECK is
-- the backstop for anything that writes here without going through the application.

ALTER TABLE users
    ADD COLUMN preferred_background VARCHAR(8) NOT NULL DEFAULT 'full';

ALTER TABLE users
    ADD CONSTRAINT users_preferred_background_known
        CHECK (preferred_background IN ('full', 'soft', 'off'));

COMMENT ON COLUMN users.preferred_background IS
    'Background artwork intensity, matching the Background enum and the data-background CSS selector.';
