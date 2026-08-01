-- The coach's comment under every dashboard box, and the short conversation an athlete can have
-- with it there.
--
-- Two changes, both about the day.
--
-- 1. A comment now belongs to a day. It used to be "the last time you pressed the button", which
--    could be a fortnight ago, sitting under numbers that had moved on without it - the worst kind
--    of stale, because it looks current. A comment is now written at most once per box per day and
--    a comment from yesterday is simply absent, so the page asks for a fresh one.
--
--    The day is the athlete's own local date, computed by AthleteClock and passed in. Not
--    current_date, which is the server's: an athlete in Rome would get a new comment at two in the
--    morning and none at all for the first hours of their actual day.
--
-- 2. Each box carries the day's questions and answers. They are kept for the day and no longer -
--    the athlete asked for a control to fold each exchange away that "stays until the next day",
--    and this is that: the exchange itself is what expires. A question about this morning's load is
--    not worth reading under tomorrow's numbers.
--
-- Both tables cascade with the account. Neither is ever read without a user id.

ALTER TABLE dashboard_comments ADD COLUMN day DATE;

-- Existing rows predate the rule and cannot be dated honestly. Giving them the day they were
-- written is the closest true statement: the page will treat any of them written before today as
-- absent and ask again, which is the correct outcome.
UPDATE dashboard_comments SET day = created_at::date WHERE day IS NULL;

ALTER TABLE dashboard_comments ALTER COLUMN day SET NOT NULL;

-- The last-session card joins the set. It carries the nightly job's observation, which is a reading
-- of one workout; this is advice about it, in the athlete's chosen tone, and the athlete asked for
-- one under every box.
ALTER TABLE dashboard_comments DROP CONSTRAINT IF EXISTS chk_dashboard_comments_box;
ALTER TABLE dashboard_comments ADD CONSTRAINT chk_dashboard_comments_box
    CHECK (box IN ('load', 'volume', 'last_session', 'nutrition', 'plans'));

CREATE TABLE box_questions (
    id         UUID PRIMARY KEY,
    user_id    UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    box        VARCHAR(20) NOT NULL,
    day        DATE        NOT NULL,
    question   TEXT        NOT NULL,
    answer     TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_box_questions_box
        CHECK (box IN ('load', 'volume', 'last_session', 'nutrition', 'plans'))
);

-- Exactly the shape of the only query: this athlete, this day, oldest exchange first.
CREATE INDEX idx_box_questions_day ON box_questions (user_id, day, box, created_at);

COMMENT ON TABLE box_questions IS
    'One day of questions asked under a dashboard box. Older days are pruned by DashboardCommentService.';
