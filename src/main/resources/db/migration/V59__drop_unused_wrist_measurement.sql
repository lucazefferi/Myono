-- The released goals form collected wrist circumference, but no current feature reads it and it is
-- not an input to the Navy body-fat equation used by BodyComposition. The product owner confirmed
-- that the historical values do not need to be retained. V58 is already applied, so this destructive
-- cleanup is forward-only in a new migration.
ALTER TABLE users DROP COLUMN IF EXISTS wrist_cm;
