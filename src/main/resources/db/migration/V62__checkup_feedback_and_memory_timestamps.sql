-- Check-up free feedback and reliable creation/update timestamps for permanent memory.
ALTER TABLE daily_check_ins
    ADD COLUMN feedback VARCHAR(500);

-- Preserve the truthful timestamp for existing notes. Adding this as NOT NULL DEFAULT now()
-- directly would make every historical row appear to have been edited at deployment time.
ALTER TABLE ai_memory
    ADD COLUMN updated_at TIMESTAMPTZ;

UPDATE ai_memory
SET updated_at = created_at
WHERE updated_at IS NULL;

ALTER TABLE ai_memory
    ALTER COLUMN updated_at SET DEFAULT now(),
    ALTER COLUMN updated_at SET NOT NULL;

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

CREATE INDEX IF NOT EXISTS idx_daily_check_ins_latest
    ON daily_check_ins (user_id, updated_at DESC);
