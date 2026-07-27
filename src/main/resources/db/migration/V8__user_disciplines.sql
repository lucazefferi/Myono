-- V8__user_disciplines.sql
-- What each athlete actually trains, and how much of it they mean to do in a week.
--
-- WHY A TABLE AND NOT COLUMNS. An athlete does several sports and a different amount of each, so
-- the shape is naturally one row per discipline. Columns would have meant swimming_km,
-- running_km, cycling_km... and a migration every time the vocabulary grows.
--
-- WHY TWO TARGET COLUMNS, ONLY ONE OF THEM EVER SET. A swimmer thinks in distance and someone
-- lifting thinks in sessions, and there is no honest single number covering both: "3" means three
-- kilometres or three evenings depending on the row. Two nullable columns say which one this
-- discipline uses instead of hiding it in a unit nobody wrote down. SportType.isDistanceBased
-- decides which one the form offers, and the CHECK below makes the pairing impossible to get wrong
-- from anywhere else.
--
-- The discipline is not a foreign key to anything: it is the name of a SportType enum constant,
-- the same vocabulary V7 normalised the activities onto. Keeping one vocabulary is what lets a
-- selected discipline be matched against the sports actually recorded.

CREATE TABLE user_disciplines (
    user_id          UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    discipline       VARCHAR(20) NOT NULL,
    weekly_km        NUMERIC(6, 2),
    weekly_sessions  SMALLINT,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT pk_user_disciplines PRIMARY KEY (user_id, discipline),
    -- Wide but finite, like every other range in this schema: enough for anyone, tight enough to
    -- catch a typed extra zero.
    CONSTRAINT chk_user_disciplines_km CHECK (weekly_km IS NULL OR weekly_km BETWEEN 0 AND 2000),
    CONSTRAINT chk_user_disciplines_sessions
        CHECK (weekly_sessions IS NULL OR weekly_sessions BETWEEN 0 AND 21)
);

-- Every read is "the disciplines of this athlete", which the primary key already serves.
COMMENT ON TABLE user_disciplines IS
    'One row per sport the athlete says they train, with the weekly target for that sport.';
