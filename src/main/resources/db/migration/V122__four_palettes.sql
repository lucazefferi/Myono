SET LOCAL lock_timeout = '5s';

-- The four palettes that replace the seven accents (Luca, 29/09): each is a ground, a main colour and a
-- detail, and the ground - dark or light - belongs to the palette (the light/dark switch is off).
--
-- Every stored value from the old seven maps to the default, atomic: there is no honest one-to-one
-- (pink and orange are both "warm", but neither is one of these). Nothing personal is written here.

ALTER TABLE users
    DROP CONSTRAINT users_preferred_accent_known;

UPDATE users
SET preferred_accent = 'atomic'
WHERE preferred_accent NOT IN ('atomic', 'lime', 'blueberry', 'chrome');

ALTER TABLE users
    ADD CONSTRAINT users_preferred_accent_known
        CHECK (preferred_accent IN ('atomic', 'lime', 'blueberry', 'chrome'));

ALTER TABLE users
    ALTER COLUMN preferred_accent SET DEFAULT 'atomic';

-- The stored theme follows the palette from now on; bring the rows into step so the column does not say
-- "light" next to a dark palette.
UPDATE users SET preferred_theme = 'dark' WHERE preferred_accent IN ('atomic', 'chrome');
UPDATE users SET preferred_theme = 'light' WHERE preferred_accent IN ('lime', 'blueberry');

COMMENT ON COLUMN users.preferred_accent IS
    'Palette id, matching the Accent enum and the data-accent CSS selector. Carries its own ground: see preferred_theme.';
