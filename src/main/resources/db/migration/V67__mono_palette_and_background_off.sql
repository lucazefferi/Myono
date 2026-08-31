-- V67__mono_palette_and_background_off.sql
-- Two changes to how the application looks, asked for together.
--
-- 1. A SEVENTH ACCENT: "mono", bianco e nero.
--
-- The CHECK is a backstop, not the validation: the value is matched against the Accent enum before it
-- is stored and again when it is read, so an unexpected string can only fall back to pink and can
-- never reach the page. This exists for anything that writes into the column without going through
-- the application, and it has to be widened whenever the enum grows - otherwise the athlete picks a
-- colour, the application accepts it, and the database refuses the save.
--
-- Dropped and recreated rather than altered: Postgres has no "add a value to a CHECK", and a
-- constraint written out in full is one a reader can check against the enum without going and
-- finding V16 and V50.
--
-- 2. THE BACKGROUND ARTWORK, OFF FOR EVERYBODY.
--
-- Asked for in these words: "togli selettore sfondi impostandolo in automatico su spento per ora,
-- poi generero' un'immagine da mettere in sfondo successivamente". So the three buttons leave the
-- colour selector and the preference is turned off, for the accounts that have one and for the ones
-- that do not exist yet.
--
-- The column, the CHECK and the enum all stay: this is a setting that is about to be needed again,
-- with a different picture behind it. What goes is the control, which is markup, and the default,
-- which is this.

ALTER TABLE users
    DROP CONSTRAINT users_preferred_accent_known;

ALTER TABLE users
    ADD CONSTRAINT users_preferred_accent_known
        CHECK (preferred_accent IN ('pink', 'green', 'orange', 'tiffany', 'volt', 'ice', 'mono'));

ALTER TABLE users
    ALTER COLUMN preferred_background SET DEFAULT 'off';

UPDATE users
SET preferred_background = 'off'
WHERE preferred_background <> 'off';
