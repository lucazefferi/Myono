SET LOCAL lock_timeout = '5s';

-- Il riordino delle note riparte una volta (docs/DECISIONI.md 2026-11-27). L'atleta, 27/11: due note aperte sugli stessi
-- ischiocrurali sinistri, del 24/11 e del 27/11. La seconda era stata salvata senza unione ne' divisione - la corsia del
-- budget aveva detto no - e il riordino della notte (NotesSaidTwice, V219) gira una volta sola per atleta, quindi non
-- l'avrebbe ripresa mai. Da ora una nota salvata cosi' rimette l'atleta fra quelli da riordinare (MemoryService); per le note
-- che ci sono gia', una volta, si rimettono tutti quelli che hanno almeno due note aperte: le coppie vicine le trova il
-- riordino stesso, con i vettori, e l'atleta che non ne ha nessuna si segna di nuovo senza una chiamata.
--
-- COSA COSTA: una chiamata al modello per ogni nota aperta che ha note piu' vecchie vicine, nella corsia del servizio
-- (al piu' AiBudgetGuard.SERVICE_CALLS_PER_DAY al giorno per atleta; oltre, la notte dopo). La stima e' in OPERAZIONI.md.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: azzera un segno.

UPDATE users u SET notes_tidied_at = NULL
WHERE u.notes_tidied_at IS NOT NULL
  AND (SELECT count(*) FROM ai_memory m
       WHERE m.user_id = u.id AND m.resolved_at IS NULL AND m.hidden_at IS NULL AND m.embedding IS NOT NULL
         AND m.source = ANY (ARRAY['SELF_REPORT', 'CHAT_SUMMARY', 'CHAT_NOTE'])) >= 2;
