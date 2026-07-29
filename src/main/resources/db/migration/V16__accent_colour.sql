-- V16__accent_colour.sql
-- The accent colour the athlete picked, independent of light or dark.
--
-- A SECOND COLUMN RATHER THAN MORE VALUES IN preferred_theme. The theme decides the surfaces - black
-- or white, a decision about the light you are standing in - and this decides the one colour that
-- marks everything that matters, which is taste. Collapsing them into eight theme values would mean
-- an athlete stepping outdoors and switching to light had also agreed to change their colour, and
-- would make the stylesheet eight blocks of surfaces instead of two.
--
-- NOT NULL WITH A DEFAULT, unlike most of the optional profile fields: every page has to write
-- something into data-accent on the <html> element, so "unset" would just mean the default anyway.
-- Storing it saves every read from having to remember that.
--
-- The value is validated against the Accent enum before it is stored, and again when it is read, so
-- an unexpected string can only fall back to pink - it can never reach the page. The CHECK is the
-- backstop for anything that writes here without going through the application.

ALTER TABLE users
    ADD COLUMN preferred_accent VARCHAR(16) NOT NULL DEFAULT 'pink';

ALTER TABLE users
    ADD CONSTRAINT users_preferred_accent_known
        CHECK (preferred_accent IN ('pink', 'green', 'orange', 'tiffany'));

COMMENT ON COLUMN users.preferred_accent IS
    'Accent colour id, matching the Accent enum and the data-accent CSS selector.';
