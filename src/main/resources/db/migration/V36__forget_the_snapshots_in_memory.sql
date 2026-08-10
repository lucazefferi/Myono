-- The coach's memory forgets the figures it should never have been told to remember.
--
-- Reported twice in two days, and it is the same note both times. The nightly job was handed the
-- current week's completion percentage and asked to observe what the figures showed, so it wrote
-- things like "la percentuale delle sessioni completate questa settimana è del 34%" - and that
-- went into long-term memory, which is where the coach keeps "has tibial fasciitis" and "dislocated
-- a collarbone". Those are still true next month. A percentage is true for a few hours.
--
-- Nothing ever took them down, so the coach quoted 34% on the 9th under a tile reading 0%, and
-- again on the 10th under a tile reading 17%. Two of them even contradicted each other: 23% on the
-- 5th and 34% on the 6th, one saying "last week" and one saying "this week".
--
-- The job now asks for a habit instead, and refuses to store anything containing a digit. This
-- clears what the old prompt already wrote, because a fix that only changes what happens next
-- would leave the coach quoting these for as long as the accounts exist.
--
-- Deliberately narrow, in three ways:
--
--   * Only source = 'INSIGHT'. These are the machine's own nightly observations. CHAT_NOTE is what
--     the athlete typed themselves and is never touched by us - "peso 78 kg" is theirs to keep or
--     delete, and deleting somebody's own words to fix our bug would be the worse error.
--   * Only rows that are snapshots: one containing a digit, or one tied to the day it was written.
--     Both halves are needed, and the second was found by reading the real rows rather than
--     reasoning about them - "Ha corso tre volte questa settimana" has no digit in it and is every
--     bit as stale as "34%". The phrases match the guard in NightlyJobs so the two cannot drift.
--     An insight that was already a habit - "preferisce le sessioni al mattino" - is exactly what
--     we want to keep, and there is no reason to lose it.
--   * Nothing is anonymised or archived first: these are generated sentences, not the athlete's
--     data, and the GDPR export never contained anything here that the athlete authored.

DELETE FROM ai_memory
WHERE source = 'INSIGHT'
  AND (content ~ '[0-9]'
       OR content ILIKE '%questa settimana%'
       OR content ILIKE '%this week%'
       OR content ILIKE '%settimana scorsa%'
       OR content ILIKE '%last week%'
       OR content ILIKE '%oggi%'
       OR content ILIKE '%today%'
       OR content ILIKE '%ieri%'
       OR content ILIKE '%yesterday%');
