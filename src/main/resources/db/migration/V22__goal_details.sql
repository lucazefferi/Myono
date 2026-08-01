-- Goals that need more than a tick, and two that were one.
--
-- THE DETAILS. A CrossFit or calisthenics goal is not usefully "yes": what the coach needs is the
-- workout of the day the athlete is training around. An obstacle race needs three things - how many
-- obstacles, over what distance, and what kind. HYROX needs the race format. So a ticked goal can
-- now carry a line of text and, for the obstacle race, two numbers.
--
-- Three nullable columns on the row that already exists, rather than a second table keyed by goal.
-- The relationship is one-to-one with a row that is already one-per-goal-per-athlete, and a table
-- whose only purpose is to hold three optional fields for four of the fifteen goals would be a join
-- on every read of the page. Which goals use which column is declared in AthleteGoal.Detail, in one
-- place, so nothing has to be remembered here.
--
-- THE TWO WEIGHT GOALS. "A target weight" was one goal carrying a number, and the direction had to
-- be inferred by comparing that number with the athlete's current weight - which the coach then had
-- to do too, every time, from data it might not have. Losing weight and gaining weight are different
-- intentions and are now different goals. Both carry the number, so both still meet WeightGuardrail
-- and its refusal of a target below a safe weight for the athlete's height; splitting them does not
-- weaken that floor, it just stops the application guessing what the number was for.
--
-- Existing rows are migrated by comparing the two figures, which is exactly the inference the
-- application was making implicitly anyway - so nobody's goals change meaning, they only stop being
-- ambiguous. A target with no current weight to compare against becomes weight_loss: it is far and
-- away the commoner intention, and the athlete can change it in one click on a page they are looking
-- at because they came to set goals.
ALTER TABLE user_goals
    ADD COLUMN detail_text  VARCHAR(300),
    ADD COLUMN detail_count SMALLINT,
    ADD COLUMN detail_km    SMALLINT,

    ADD CONSTRAINT chk_user_goals_detail_count
        CHECK (detail_count IS NULL OR detail_count BETWEEN 0 AND 200),
    ADD CONSTRAINT chk_user_goals_detail_km
        CHECK (detail_km IS NULL OR detail_km BETWEEN 1 AND 200);

UPDATE user_goals g
   SET goal = CASE
                WHEN u.target_weight_kg IS NOT NULL
                     AND u.weight_kg IS NOT NULL
                     AND u.target_weight_kg > u.weight_kg THEN 'WEIGHT_GAIN'
                ELSE 'WEIGHT_LOSS'
              END
  FROM users u
 WHERE u.id = g.user_id
   AND g.goal = 'WEIGHT_TARGET';

COMMENT ON COLUMN user_goals.detail_text IS
    'One line the goal asked for: a WOD, the kind of obstacles, the race format. Null for most goals.';
