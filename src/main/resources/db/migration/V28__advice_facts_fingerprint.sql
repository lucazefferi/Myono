-- Advice remembers which figures it was written from.
--
-- The staleness rules were all about *events*: a workout landed, the day turned, the week turned.
-- They miss the case that keeps being reported, because it is none of those. On Monday at 00:19 the
-- coach wrote "your week is at 162% of your usual, which is an excessive load". At 02:06 the tile
-- above that sentence read "0% of the 3 sessions you set yourself" — the arithmetic behind the
-- percentage had changed underneath, the sentence had not, and nothing marked it stale because no
-- event had occurred. Same day, same week, no new workout: by every rule we had, that advice was
-- fresh.
--
-- So the advice now stores a fingerprint of the facts it was written from, and is rewritten
-- whenever the current facts hash differently. That covers the event cases the old rules covered,
-- and the ones they could not: a change in how a figure is computed, a deploy, a correction to the
-- athlete's profile or targets. If the numbers moved, the sentence about them is out of date - which
-- is the whole rule, stated once, instead of a list of occasions somebody has to keep extending.
--
-- Nullable, and null means "written before this column existed, treat as out of date". Every row
-- gets rewritten once on the next visit and then carries a fingerprint like the rest.
ALTER TABLE dashboard_comments
    ADD COLUMN facts_fingerprint varchar(64);

COMMENT ON COLUMN dashboard_comments.facts_fingerprint IS
    'Hash of the figures this advice was written from. When it stops matching, the advice is stale '
    'even if no event has happened.';

-- And clear what is on file, because everything written before today was written against the old
-- basis: percentages measured on the athlete''s recent weeks rather than on the sessions they
-- planned. Keeping it would mean a first visit that shows the contradiction one last time.
UPDATE dashboard_comments SET stale = true;
