-- V7__normalise_sport_types.sql
-- Bring already-imported activities into the single sport vocabulary.
--
-- WHY THIS IS NEEDED AT ALL. Both importers used to write the provider's own name into
-- activities.sport_type: the Garmin SDK's enum (RUNNING, E_BIKING, FITNESS_EQUIPMENT, and about
-- ninety more) and Strava's sport_type (Run, TrailRun, WeightTraining, VirtualRide). The templates
-- build a message key from whatever is stored, so anything outside the translated handful rendered
-- on screen as the raw key: "??sport.weighttraining_it??". Normalising the importers fixes new
-- rows; this fixes the ones already in the table, which no amount of application code would.
--
-- It also matters beyond labels. The activity filter is built from the distinct values actually
-- present, so leaving both spellings would offer "Run" and "Running" as two separate choices for
-- the same thing.
--
-- The rules mirror SportType.normalize exactly, including the order: WeightTraining contains
-- "TRAINING", so strength has to be tested first or every gym session becomes "Training".
--
-- IDEMPOTENT BY CONSTRUCTION. Every target value matches its own rule — 'RUNNING' LIKE '%RUN%',
-- 'CYCLING' matches the cycling branch, 'OTHER' falls to the ELSE and stays 'OTHER'. Running this
-- twice changes nothing, which is what makes it safe to re-run against a database whose state
-- nobody is quite sure of.

UPDATE activities
SET sport_type = CASE
    WHEN upper(sport_type) LIKE '%WEIGHT%'
      OR upper(sport_type) LIKE '%STRENGTH%'
      OR upper(sport_type) LIKE '%CROSSFIT%'                THEN 'STRENGTH'
    WHEN upper(sport_type) LIKE '%RUN%'                     THEN 'RUNNING'
    WHEN upper(sport_type) LIKE '%RIDE%'
      OR upper(sport_type) LIKE '%BIK%'
      OR upper(sport_type) LIKE '%CYCL%'                    THEN 'CYCLING'
    WHEN upper(sport_type) LIKE '%SWIM%'                    THEN 'SWIMMING'
    WHEN upper(sport_type) LIKE '%WALK%'                    THEN 'WALKING'
    WHEN upper(sport_type) LIKE '%HIK%'                     THEN 'HIKING'
    WHEN upper(sport_type) LIKE '%TRAINING%'
      OR upper(sport_type) LIKE '%WORKOUT%'
      OR upper(sport_type) LIKE '%FITNESS%'                 THEN 'TRAINING'
    ELSE 'OTHER'
END
WHERE sport_type IS NOT NULL
  AND sport_type NOT IN ('RUNNING', 'CYCLING', 'SWIMMING', 'WALKING',
                         'HIKING', 'STRENGTH', 'TRAINING', 'OTHER');
