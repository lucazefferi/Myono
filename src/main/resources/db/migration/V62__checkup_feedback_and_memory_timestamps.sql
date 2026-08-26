-- Check-up free feedback and explicit modification timestamp for AI memory.
ALTER TABLE daily_check_ins
    ADD COLUMN feedback VARCHAR(500);

ALTER TABLE ai_memory
    ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT now();

CREATE OR REPLACE FUNCTION touch_ai_memory_updated_at()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = now();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_ai_memory_updated_at ON ai_memory;
CREATE TRIGGER trg_ai_memory_updated_at
    BEFORE UPDATE ON ai_memory
    FOR EACH ROW EXECUTE FUNCTION touch_ai_memory_updated_at();

CREATE INDEX IF NOT EXISTS idx_ai_memory_updated
    ON ai_memory (user_id, updated_at DESC);
