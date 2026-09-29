SET LOCAL lock_timeout = '5s';

-- Pink and cyan is a palette again, and the default (Luca, 29/09: «mantieni anche la palette rosa ciano, la default e' quella»).
-- V122 had replaced the original seven with four and sent everyone to 'atomic'; the original pink is put back, and the accounts V122
-- moved go back to it. The only rows this misplaces are those that chose atomic between the two migrations - a matter of minutes.
-- Nothing personal is written here.

ALTER TABLE users
    DROP CONSTRAINT users_preferred_accent_known;

UPDATE users
SET preferred_accent = 'pink'
WHERE preferred_accent = 'atomic';

ALTER TABLE users
    ADD CONSTRAINT users_preferred_accent_known
        CHECK (preferred_accent IN ('pink', 'atomic', 'lime', 'blueberry', 'chrome'));

ALTER TABLE users
    ALTER COLUMN preferred_accent SET DEFAULT 'pink';

-- Pink is dark, like atomic, so the stored theme already agrees.
