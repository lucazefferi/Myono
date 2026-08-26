-- One keyboard-free subjective check-in for each athlete-local waking day.
--
-- These are health-adjacent self-reports, not objective sensor readings. They deliberately do not
-- enter the existing readiness calculation: the coach may use them as context, while the load ring
-- keeps its documented meaning.
CREATE TABLE daily_check_ins (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    check_in_date DATE NOT NULL,
    sleep_quality SMALLINT NOT NULL,
    fatigue_level SMALLINT NOT NULL,
    soreness_level SMALLINT NOT NULL,
    stress_level SMALLINT NOT NULL,
    motivation_level SMALLINT NOT NULL,
    soreness_areas_mask INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT pk_daily_check_ins PRIMARY KEY (user_id, check_in_date),
    CONSTRAINT ck_daily_check_ins_sleep CHECK (sleep_quality BETWEEN 1 AND 5),
    CONSTRAINT ck_daily_check_ins_fatigue CHECK (fatigue_level BETWEEN 1 AND 5),
    CONSTRAINT ck_daily_check_ins_soreness CHECK (soreness_level BETWEEN 1 AND 5),
    CONSTRAINT ck_daily_check_ins_stress CHECK (stress_level BETWEEN 1 AND 5),
    CONSTRAINT ck_daily_check_ins_motivation CHECK (motivation_level BETWEEN 1 AND 5),
    -- Nine server-controlled body areas, represented by bits 0..8. No arbitrary text is stored.
    CONSTRAINT ck_daily_check_ins_areas CHECK (soreness_areas_mask BETWEEN 0 AND 511),
    -- No DOMS means there can be no stale body-area selection.
    CONSTRAINT ck_daily_check_ins_areas_need_doms
        CHECK (soreness_level > 1 OR soreness_areas_mask = 0)
);

COMMENT ON TABLE daily_check_ins IS
    'Five subjective athlete signals, one mutable row per athlete-local waking day';
COMMENT ON COLUMN daily_check_ins.soreness_areas_mask IS
    'Bit mask over the fixed SorenessArea enum; never athlete-authored text';
