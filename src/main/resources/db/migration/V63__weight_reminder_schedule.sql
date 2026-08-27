-- Weight reminders are derived from a weekly preference and the last update of the daily reading.
-- Historical migrations are immutable; this version extends V42 without editing it.

ALTER TABLE weight_entries
    ADD COLUMN updated_at TIMESTAMPTZ;

UPDATE weight_entries
SET updated_at = created_at;

ALTER TABLE weight_entries
    ALTER COLUMN updated_at SET DEFAULT now(),
    ALTER COLUMN updated_at SET NOT NULL;

ALTER TABLE users
    ADD COLUMN weight_reminder_days_mask SMALLINT NOT NULL DEFAULT 0,
    ADD CONSTRAINT chk_users_weight_reminder_days_mask
        CHECK (weight_reminder_days_mask BETWEEN 0 AND 127);

COMMENT ON COLUMN weight_entries.updated_at IS
    'Last creation or correction of this daily weight; used to dismiss that day''s reminder.';
COMMENT ON COLUMN users.weight_reminder_days_mask IS
    'Monday-to-Sunday reminder preference encoded in bits 0 through 6; zero disables reminders.';
