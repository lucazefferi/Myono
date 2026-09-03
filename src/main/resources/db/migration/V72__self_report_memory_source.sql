-- Una quinta sorgente per le note: quello che l'atleta ha scritto di proprio pugno, riconosciuto
-- dall'applicazione invece che chiesto da lui.
--
-- Fino a qui una nota nasceva in quattro modi, e nessuno dei quattro copriva il caso piu' comune:
-- l'atleta scrive "da due settimane il ginocchio destro fa male sotto carico" nel testo libero del
-- check-up, oppure lo dice in chat, e la frase entrava nel prompt del momento e non diventava mai
-- niente. Il giorno dopo il coach non lo sapeva piu'. Riferito cosi': "il check-up deve generare
-- note ma anche qualsiasi cosa scritta ovunque alla chat deve generarle".
--
-- Separata da CHAT_NOTE perche' le due hanno vite diverse, per la stessa ragione per cui V10
-- separo' CHAT_SUMMARY: CHAT_NOTE e' "l'atleta ha chiesto di ricordarlo" e non si tocca mai, questa
-- l'ha scelta la macchina dalle parole dell'atleta e rientra nel tetto che tiene limitata la
-- tabella. E separata da INSIGHT perche' sulla pagina delle note l'atleta deve poter distinguere
-- "l'hai detto tu" da "l'ho osservato io": sono due motivi molto diversi per cui il sistema crede
-- una cosa di lui.
ALTER TABLE ai_memory DROP CONSTRAINT chk_ai_memory_source;
ALTER TABLE ai_memory ADD CONSTRAINT chk_ai_memory_source
    CHECK (source IN ('INSIGHT', 'CHAT_NOTE', 'CHAT_SUMMARY', 'PROFILE', 'SELF_REPORT'));
