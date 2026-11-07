-- Le copie di una data, scritte fra le note prima del 03/10, si chiudono.
--
-- Luca, 07/11, con la pagina della memoria: «tiene a memoria delle note vecchissime e superate». In cima, con
-- «Hai scritto» accanto, c'erano «Ha in programma un test il 25/12/2026: Test palestra», «Ha in programma il rientro
-- all'attività il 19/11/2026: …» e «Ha scelto di non allenarsi: … (walking previsto il 2026-09-22)». Non le aveva
-- scritte lui: fino al 03/10 segnare una data e saltare una seduta scrivevano anche una nota, la copia di una riga di
-- athlete_events o di planned_sessions (DECISIONI 2026-10-03 (26), lotto B3). Quel giorno le copie hanno smesso di
-- nascere, ma quelle già nate sono rimaste aperte: il coach le leggeva ancora come cose dette dall'atleta, una seduta
-- di settembre compresa, e nessun lavoro le avrebbe mai chiuse, perché la riunione delle note vicine cerca lo stesso
-- argomento e una data passata non ne ha uno.
--
-- Si chiudono, non si cancellano: finiscono in «Non più vere», con la data di oggi, e chi le vuole le riapre. La data
-- resta dov'è sempre stata vera, nella sua tabella. Solo le due forme che scriveva il codice di allora, ancorate:
--   * «Ha in programma … il gg/mm/aaaa: …», la data segnata (gara, test, rientro, evento);
--   * «…: … (<sport> previsto/prevista il aaaa-mm-gg)», la seduta saltata con le parole dell'atleta.
-- Solo SELF_REPORT, la fonte che quelle scritture usavano, e solo le note (habit_key IS NULL) ancora aperte. Le frasi
-- inglesi di allora non si conoscono più (la storia del codice comincia il 20/10): si lasciano, e chi le trova le chiude
-- dalla pagina. Niente di personale qui dentro: due forme, nessun testo.

SET LOCAL lock_timeout = '5s';

UPDATE ai_memory
SET resolved_at = now(), resolved_because = 'copy'
WHERE source = 'SELF_REPORT'
  AND habit_key IS NULL
  AND resolved_at IS NULL
  AND (content ~ '^Ha in programma .* il [0-9]{2}/[0-9]{2}/[0-9]{4}'
       OR content ~ '\([^()]* previst[oa] il [0-9]{4}-[0-9]{2}-[0-9]{2}\)\s*$');
