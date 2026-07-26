-- The column was declared CHAR(64) because a SHA-256 hex digest is always exactly
-- 64 characters. JPA maps a String field to VARCHAR, so Hibernate's schema
-- validation refused to start against it - caught the first time the application
-- was booted against a real database.
--
-- VARCHAR(64) rather than teaching the entity about bpchar: it is what JPA maps to
-- naturally, and it avoids CHAR's trailing-space padding semantics, which have no
-- benefit for a fixed-length hash. Roll-forward, per the migration strategy in
-- spec §14.6 - V1 is never edited.
ALTER TABLE import_jobs ALTER COLUMN file_sha256 TYPE VARCHAR(64);
