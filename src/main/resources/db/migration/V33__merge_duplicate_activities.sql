-- One workout, one row, however many places recorded it.
--
-- A gym session finished in the application writes an activity; Strava syncs the same session an
-- hour later and writes a second one. The athlete sees it twice, which is how it was reported - but
-- the damage is underneath. WeekProgressRepository counts count(*) and sums distance_m over these
-- rows, so a duplicated session is two sessions and twice the distance in the week's totals. Those
-- totals feed the acute:chronic ratio, the readiness ring, the gaps on the "what now" card, and the
-- LAST 7 DAYS block that goes into every single coach prompt. The coach believed the athlete had
-- trained twice as much as they had, and advised accordingly.
--
-- The fix merges on the way in: an incoming import that overlaps an activity already on file enriches
-- that row instead of inserting beside it. Nothing is deleted, no downstream query changes - and not
-- changing fourteen read sites is the point, because a rule applied to thirteen of them is the one an
-- athlete finds.
--
-- merged_external_id remembers the id of the provider record that was folded in. Without it the next
-- sync would not recognise the activity as already imported (its own external_id belongs to the row
-- that arrived first) and would insert the duplicate this migration exists to prevent.

ALTER TABLE activities ADD COLUMN merged_external_id varchar(64);

CREATE INDEX idx_activities_merged_external
    ON activities (user_id, merged_external_id)
    WHERE merged_external_id IS NOT NULL;

COMMENT ON COLUMN activities.merged_external_id IS
    'External id of a provider record merged into this activity, so a re-sync does not duplicate it.';
