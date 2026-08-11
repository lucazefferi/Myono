-- V40__onboarding.sql
-- When the athlete finished, or dismissed, the guided setup.
--
-- ONE TIMESTAMP, NOT A STEP COUNTER. The obvious design is a column holding "which step are they on",
-- and it is the wrong one: the athlete can fill their profile from /profile, declare disciplines from
-- /goals, or connect Strava from the dashboard, all without the wizard knowing. A stored cursor drifts
-- from reality and the wizard ends up asking for a weight it already has.
--
-- So the step is DERIVED on each visit from what the account actually contains, and the only thing
-- stored is whether the guided setup is still open at all. Null means open; a timestamp means the
-- athlete either finished it or said "later", and neither answer should be asked again on every login.
--
-- Nullable with no default, unlike the appearance columns: "not yet" is a real state here and the
-- absence of a date says it exactly.
--
-- Existing accounts are backfilled to now(). They have been using the application for weeks; sending
-- them through a first-run wizard would be a regression, not a welcome.

ALTER TABLE users
    ADD COLUMN onboarding_done_at TIMESTAMPTZ;

UPDATE users SET onboarding_done_at = now() WHERE onboarding_done_at IS NULL;

COMMENT ON COLUMN users.onboarding_done_at IS
    'When the guided setup was finished or dismissed. Null means it is still open for this athlete.';
