-- Which midnight is the athlete's midnight.
--
-- Every "today" in this application was computed in UTC. In Rome that means the day rolls over at
-- 01:00 or 02:00 local, so between midnight and then the nutrition monitor still shows yesterday's
-- meals and yesterday's expenditure: the athlete goes to bed, wakes up, and the counters have not
-- reset. That is the "il dispendio non si azzera" report, and it is not a stuck calculation - it is
-- the wrong day boundary.
--
-- The zone is stored per athlete rather than configured once for the deployment, because a
-- deployment-wide zone is only correct for the athletes who live in it, and this one already has a
-- Strava connector pulling in workouts recorded wherever they were.
--
-- Nullable on purpose. Null means "not known yet", and the application falls back to the configured
-- default rather than guessing - a wrong zone is worse than a known-approximate one. The browser
-- reports its own zone on the first page load after signing in and it is stored then, so the column
-- fills itself in without asking anybody a question they should not have to answer.
--
-- Validated against ZoneId.getAvailableZoneIds() before it is written, so this column can only ever
-- hold a zone the JVM knows. There is no CHECK constraint for the same reason there is no list of
-- countries in the schema: the tz database is updated several times a year, and a constraint frozen
-- at today's list would start rejecting valid zones.
ALTER TABLE users ADD COLUMN time_zone VARCHAR(64);

COMMENT ON COLUMN users.time_zone IS
    'IANA zone id reported by the browser, e.g. Europe/Rome. Null falls back to app.time-zone.';
