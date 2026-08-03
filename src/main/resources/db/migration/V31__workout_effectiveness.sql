-- How effective one workout was, on a five-step ladder, written once per workout.
--
-- The athlete's request, and the reasoning is theirs: their 5 km best is under 6:00/km, this run
-- averaged 6:32/km, and it was 6 km - one more than they usually cover. Absolutely slower, actually
-- a good session. No general standard can say that. It needs their own recent sessions and the
-- direction those are heading, which is a judgement rather than a formula, so it is the coach's.
--
-- Stored on the activity rather than recomputed, for two reasons. It costs a model call, and a
-- dashboard opened ten times a day must not cost ten of them. And a grade that changed every time
-- the page was refreshed would be worth nothing to read: this is the coach's reading of that
-- session, written when the session arrived, and it stays as written.
--
-- Nullable, and null is the normal state: a workout with fewer than two comparable sessions behind
-- it has nothing to be judged against, and the card leaves the tile out rather than inventing one.
-- One of POOR, FAIR, AVERAGE, GOOD, EXCELLENT - the ladder in WorkoutEffectiveness, whose order is
-- the athlete's own (scarsa, discreta, media, buona, ottima).
ALTER TABLE activities
    ADD COLUMN effectiveness varchar(12);

COMMENT ON COLUMN activities.effectiveness IS
    'The coach''s grade for this session against the athlete''s own recent sessions in the same '
    'sport: POOR, FAIR, AVERAGE, GOOD or EXCELLENT. Null until it has been written, and null '
    'forever for a session with too little history behind it to judge.';
