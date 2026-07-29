-- V17__biometrics.sql
-- The data every estimate in this application needs, and the two circumferences that add one more.
--
-- WHY SEX IS HERE. It is an input to two formulas, not a demographic field: the male and female
-- Mifflin-St Jeor constants differ by 166 kcal a day - more than the meal somebody would skip to hit
-- a target - and the Navy body-fat estimate is a different equation per sex, not a different constant.
-- Nullable, because it cannot be filled in retroactively for the accounts that already exist and
-- because an athlete for whom neither value is right must be able to leave it alone: the estimates
-- then use the sex-neutral midpoint this application applied to everybody until now.
--
-- WHY LIFESTYLE REPLACES A CONSTANT. The energy target multiplied resting metabolism by a hardcoded
-- 1.55 for every athlete. Sedentary to six sessions a week is 1.2 to 1.725, which on a 1700 kcal
-- resting rate is nearly 900 kcal a day - not a difference any error bar covers.
--
-- WHY NECK AND HIP. The Navy estimate needs waist and neck for men, and waist, hip and neck for
-- women. waist_cm already exists (V14); these complete the set. All three stay optional: without them
-- no body-fat figure is shown, which is the honest outcome - see the comment in V14 about not
-- printing a number two centimetres from a banner saying we give no health advice. What changed is
-- that the athlete can now supply the inputs the method actually requires, and the interface states
-- its error margin (about 3-4 percentage points) beside the result.

ALTER TABLE users
    ADD COLUMN sex       VARCHAR(8),
    ADD COLUMN lifestyle VARCHAR(16),
    ADD COLUMN neck_cm   NUMERIC(4,1),
    ADD COLUMN hip_cm    NUMERIC(5,1);

ALTER TABLE users
    ADD CONSTRAINT users_sex_known
        CHECK (sex IS NULL OR sex IN ('male', 'female')),
    ADD CONSTRAINT users_lifestyle_known
        CHECK (lifestyle IS NULL OR lifestyle IN ('sedentary', 'balanced', 'active', 'athlete')),
    -- Ranges wide enough for anybody and tight enough to catch a typed extra zero, like every other
    -- measurement in this schema.
    ADD CONSTRAINT users_neck_range CHECK (neck_cm IS NULL OR neck_cm BETWEEN 20 AND 80),
    ADD CONSTRAINT users_hip_range CHECK (hip_cm IS NULL OR hip_cm BETWEEN 50 AND 250);

COMMENT ON COLUMN users.sex IS
    'Input to the Mifflin-St Jeor and Navy formulas, matching the Sex enum. NULL means unstated.';
COMMENT ON COLUMN users.lifestyle IS
    'Weekly activity level, matching the Lifestyle enum; drives the activity factor on the energy target.';
COMMENT ON COLUMN users.neck_cm IS 'Neck circumference in cm, for the Navy body-fat estimate.';
COMMENT ON COLUMN users.hip_cm IS 'Hip circumference in cm; the Navy estimate needs it for women.';
