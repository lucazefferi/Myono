-- A workout performed in the application belongs in the same history as one that arrived from a
-- watch. Until now the two lived in different tables and only one of them reached the dashboard, so
-- an athlete who pressed "Termina Allenamento" saw the workout vanish from every figure on the home
-- screen: the recent list, the weekly volume, the calories. It was stored, just not where anybody
-- looked.
--
-- Finishing a session now writes a companion row in activities, with source = 'IN_APP' and the
-- session's id as the external id. That is deliberate rather than incidental: the existing unique
-- index (user_id, source, external_id) then makes the write idempotent, so a double submit, a
-- retry, or a later backfill can never produce the same workout twice.
--
-- One new column. Imported activities are identified by their sport - "Running, Tuesday" is enough
-- for a run - but a gym session is identified by the schedule it followed, and a history that says
-- "Strength training" four times in a week has lost the only thing that distinguishes them.
ALTER TABLE activities ADD COLUMN title VARCHAR(120);

COMMENT ON COLUMN activities.title IS
    'What the athlete called this workout; for in-app sessions, the name of the schedule followed.';
