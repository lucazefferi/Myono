-- V10__chat_summary_memory_source.sql
-- A fourth kind of memory: the compaction of an old stretch of conversation.
--
-- WHY ITS OWN SOURCE AND NOT CHAT_NOTE. CHAT_NOTE is something the athlete asked the coach to
-- remember; a summary is something the machine wrote to replace messages it then deleted. They
-- deserve different lifetimes, and that is not a detail: the pruning that keeps ai_memory bounded
-- must be free to drop old summaries, and must never drop a note a person deliberately created.
-- One source covering both would have forced a choice between an unbounded table and deleting
-- somebody's own words.
--
-- The athlete also sees the source on the memory page, so "you told me this" and "I compressed
-- this from an old conversation" should not read as the same claim.

ALTER TABLE ai_memory DROP CONSTRAINT chk_ai_memory_source;
ALTER TABLE ai_memory ADD CONSTRAINT chk_ai_memory_source
    CHECK (source IN ('INSIGHT', 'CHAT_NOTE', 'CHAT_SUMMARY', 'PROFILE'));
