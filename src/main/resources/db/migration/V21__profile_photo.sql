-- The one photograph this application keeps.
--
-- Every other image is scan-and-discard: a plate, a printed schedule, read once and gone with the
-- request. This one has to survive, so it gets decisions the others did not need.
--
-- Its own table, not a column on users. That row is read on every single page render - the theme,
-- the accent, the time zone, the setup banners all come from it - and a bytea column would be
-- dragged along by every one of those reads whether or not anything was going to draw an avatar.
-- A separate table is read only where the photo is actually served.
--
-- In the database rather than on disk. It is small by construction (see ProfilePhotoService: the
-- image is re-encoded to at most 256 pixels, which lands around 15 kB), and it buys two properties
-- worth more than the bytes: deleting the account deletes the photo through the foreign key, with
-- nothing to remember and no orphan file left behind; and there is no path built from user input
-- anywhere, so there is no traversal to get wrong.
--
-- One row per athlete: the primary key is the user id. Uploading again replaces what is there
-- rather than accumulating.
CREATE TABLE user_photos (
    user_id      UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    content_type VARCHAR(30) NOT NULL,
    bytes        BYTEA       NOT NULL,
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_user_photos_type CHECK (content_type IN ('image/jpeg', 'image/png'))
);

COMMENT ON TABLE user_photos IS
    'Profile pictures, re-encoded small on upload. Deleted with the account by the foreign key.';
