-- V50__two_more_palettes.sql
-- Two more accent colours: "volt" and "ice".
--
-- The CHECK in V16 is a backstop, not the validation: the value is matched against the Accent enum
-- before it is stored and again when it is read, so an unexpected string can only fall back to pink
-- and can never reach the page. This exists for anything that writes into the column without going
-- through the application, and it has to be widened whenever the enum grows - otherwise the athlete
-- picks a colour, the application accepts it, and the database refuses the save.
--
-- Dropped and recreated rather than altered: Postgres has no "add a value to a CHECK", and a
-- constraint written out in full is one a reader can check against the enum without going and
-- finding V16.

ALTER TABLE users
    DROP CONSTRAINT users_preferred_accent_known;

ALTER TABLE users
    ADD CONSTRAINT users_preferred_accent_known
        CHECK (preferred_accent IN ('pink', 'green', 'orange', 'tiffany', 'volt', 'ice'));
