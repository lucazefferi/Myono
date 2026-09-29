SET LOCAL lock_timeout = '5s';

-- The light palettes are gone and two dark ones are new (Luca, 29/09: «elimina le palette a sfondo chiaro, d'ora in poi solo sfondo
-- scuro»; neon green with blue, and Tiffany with coral). Whoever had lime goes to 'neon', the nearest green; whoever had blueberry goes
-- to the default 'pink'. The stored theme becomes 'dark' for everybody: no palette is light any more. Nothing personal is written here.

ALTER TABLE users
    DROP CONSTRAINT users_preferred_accent_known;

UPDATE users
SET preferred_accent = CASE preferred_accent WHEN 'lime' THEN 'neon' ELSE 'pink' END
WHERE preferred_accent IN ('lime', 'blueberry');

UPDATE users
SET preferred_theme = 'dark'
WHERE preferred_theme <> 'dark';

ALTER TABLE users
    ADD CONSTRAINT users_preferred_accent_known
        CHECK (preferred_accent IN ('pink', 'atomic', 'chrome', 'neon', 'tiffany'));
