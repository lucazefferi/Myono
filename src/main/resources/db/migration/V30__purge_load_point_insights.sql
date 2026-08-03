-- The nightly observations that still speak in load points.
--
-- Load points were removed from every screen and every prompt: they are an internal quantity in an
-- arbitrary unit, and an athlete who reads "your training load over the last 7 days was 70, below
-- your usual weekly 79" has been handed two numbers they cannot interpret and a comparison they
-- cannot check. What was fixed was the code that writes them. What was not fixed is the text
-- already written, and that text is what the athlete is still looking at: the observation is
-- generated once, stored, and shown until something replaces it.
--
-- So the machine-written ones go. Only INSIGHT rows, which the nightly job produces by itself and
-- regenerates on its own schedule - the athlete loses nothing they wrote. CHAT_NOTE is untouched
-- on purpose: deleting something a person told the coach to remember is losing their data, whatever
-- unit it happens to mention.
--
-- Matched on the wording rather than dropped wholesale, so an observation that never mentioned load
-- survives. Both languages, because the observation is written in the athlete's own.
DELETE FROM ai_memory
 WHERE source = 'INSIGHT'
   AND (content ILIKE '%carico di allenamento%'
     OR content ILIKE '%carico settimanale%'
     OR content ILIKE '%media settimanale abituale%'
     OR content ILIKE '%training load%'
     OR content ILIKE '%usual weekly load%'
     OR content ILIKE '%acute:chronic%'
     OR content ILIKE '%punti carico%');
