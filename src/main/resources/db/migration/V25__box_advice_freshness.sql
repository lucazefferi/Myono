-- The coach's advice under a box stops being a daily thing and becomes an answer to what changed.
--
-- Until now a comment was written once per athlete per box per day, the first time the dashboard
-- was opened. That is an arbitrary moment: the advice about a run you have just finished is worth
-- reading when you finish it, and the advice about a week is worth rewriting when the week turns.
--
-- Two columns carry the new rule.
--
-- stale         something happened that this box is about - a workout landed, a schedule changed -
--               so the advice on file is answering a question that has moved on. It is marked here
--               and rewritten the next time the athlete actually opens the page. Marking rather
--               than regenerating on the spot is deliberate: an event nobody looks at costs
--               nothing, and the athlete's experience is identical because the page is where they
--               would have seen it anyway.
--
-- writes_today  how many times this box has been written today, against a ceiling of two. It
--               resets by being ignored: a row whose `day` is not today has spent nothing today.
--               A count rather than a timestamp because the limit is "twice", not "not too often".
--
-- Existing rows start stale, which costs one regeneration each and means nobody reads advice
-- written under the old rule as though it were an answer to something recent.

ALTER TABLE dashboard_comments ADD COLUMN stale        BOOLEAN  NOT NULL DEFAULT TRUE;
ALTER TABLE dashboard_comments ADD COLUMN writes_today SMALLINT NOT NULL DEFAULT 0;

ALTER TABLE dashboard_comments ADD CONSTRAINT chk_dashboard_comments_writes
    CHECK (writes_today >= 0 AND writes_today <= 100);

COMMENT ON COLUMN dashboard_comments.stale IS
    'Something this box is about has changed; rewrite on the next visit.';
COMMENT ON COLUMN dashboard_comments.writes_today IS
    'Completions spent on this box on `day`, capped by DashboardCommentService.';
