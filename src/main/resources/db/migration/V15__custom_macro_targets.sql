-- V15__custom_macro_targets.sql
-- The athlete's own ceilings for the nutrition monitor, overriding the estimate.
--
-- NULL MEANS "WORK IT OUT FOR ME", and that is the whole design. NutritionTargets derives the four
-- numbers from weight, height and age, which is right for someone who has not thought about it and
-- wrong for someone who has: an athlete on 2 g/kg of protein wants 180 g on the bar, not the 1.8 g/kg
-- estimate of 150. So each column is nullable and each is consulted individually - overriding protein
-- alone leaves the other three derived, and clearing the field goes back to the estimate. A row of
-- zeroes or a "customised" boolean would both have made "unset" indistinguishable from "set to
-- nothing", which is the state an athlete lands in the first time they clear a field.
--
-- ON users, NOT IN A TABLE OF THEIR OWN. It is one set of numbers per athlete, exactly like the
-- target weight added in V14, and a table would buy history nobody asked to keep.
--
-- THE RANGES ARE SANITY, NOT ADVICE. This application gives no dietary guidance and says so on the
-- page; these bounds exist to catch a typed extra zero, which is why they are absurdly wide rather
-- than "healthy". 8000 kcal is a Tour de France stage, 500 g of protein is not a diet anybody
-- follows, and both are still cheaper to allow than to argue with.

ALTER TABLE users
    ADD COLUMN target_kcal      INTEGER,
    ADD COLUMN target_protein_g SMALLINT,
    ADD COLUMN target_carbs_g   SMALLINT,
    ADD COLUMN target_fat_g     SMALLINT,
    ADD COLUMN target_water_ml  INTEGER;

ALTER TABLE users
    ADD CONSTRAINT users_target_kcal_range
        CHECK (target_kcal IS NULL OR target_kcal BETWEEN 800 AND 8000),
    ADD CONSTRAINT users_target_protein_range
        CHECK (target_protein_g IS NULL OR target_protein_g BETWEEN 0 AND 500),
    ADD CONSTRAINT users_target_carbs_range
        CHECK (target_carbs_g IS NULL OR target_carbs_g BETWEEN 0 AND 1500),
    ADD CONSTRAINT users_target_fat_range
        CHECK (target_fat_g IS NULL OR target_fat_g BETWEEN 0 AND 400),
    ADD CONSTRAINT users_target_water_range
        CHECK (target_water_ml IS NULL OR target_water_ml BETWEEN 0 AND 10000);

COMMENT ON COLUMN users.target_kcal IS
    'Athlete-set daily energy ceiling; NULL means use the estimate from NutritionTargets.';
COMMENT ON COLUMN users.target_protein_g IS
    'Athlete-set daily protein target in grams; NULL means use the estimate.';
COMMENT ON COLUMN users.target_carbs_g IS
    'Athlete-set daily carbohydrate target in grams; NULL means use the estimate.';
COMMENT ON COLUMN users.target_fat_g IS
    'Athlete-set daily fat target in grams; NULL means use the estimate.';
COMMENT ON COLUMN users.target_water_ml IS
    'Athlete-set daily water target in millilitres; NULL means use the estimate.';
