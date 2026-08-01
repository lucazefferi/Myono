-- Throw away every piece of advice written before the coach could see the athlete's notes.
--
-- Until this week the advice under the dashboard boxes was generated from the profile, the goals
-- and that box's figures. Not the notes. An athlete with "clavicola lussata" on file was told to do
-- four sets of weights - and that sentence is still sitting on their dashboard, because advice is
-- rewritten when something changes and nothing about their training changed. The rules changed.
--
-- Two different treatments, because the boxes work differently.
--
-- Everything the page fetches for itself is marked stale: the next visit rewrites it, and until
-- that request returns the athlete still sees something rather than an empty card. writes_today
-- goes back to zero with it, or an athlete who has already used both of today's rewrites would
-- keep the old advice until tomorrow - which is the one outcome this migration exists to prevent.
--
-- The nutrition verdict is deleted instead. Nothing fetches it: it is written when the athlete
-- presses "close the day" and marking it stale would change nothing at all. Removing the row puts
-- the button back to its unpressed state, which is the honest one - the day has not been assessed
-- under rules that know what the athlete can and cannot do.
--
-- Cost: at most four completions per active athlete, once, from the advice budget rather than
-- theirs. Accounts nobody opens again cost nothing, because nothing here generates anything - it
-- only says what is out of date.

DELETE FROM dashboard_comments WHERE box = 'nutrition';

UPDATE dashboard_comments SET stale = true, writes_today = 0;
