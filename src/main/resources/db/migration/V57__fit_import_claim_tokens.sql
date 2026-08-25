-- Every RUNNING FIT import belongs to one concrete worker attempt.
-- The token is nullable because queued/terminal jobs have no owner.
ALTER TABLE import_jobs
    ADD COLUMN claim_token UUID;

CREATE INDEX idx_jobs_running_started
    ON import_jobs (started_at)
    WHERE status = 'RUNNING';
