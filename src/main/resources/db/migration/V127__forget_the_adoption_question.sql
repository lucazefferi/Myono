SET LOCAL lock_timeout = '5s';

-- La domanda di fine seduta «Li tieni nella scheda?» non c'è più dal 29/09 (V125, «Memorizza per prossime sedute»), e con lei ogni
-- lettura di adoption_answered (V45): l'entità non la mappa da allora, nessuna query, indice o vincolo la nomina. È rimasta un rilascio
-- perché il container vecchio, durante il deploy di V125, la mappava ancora; adesso se ne va (giro 10 dello scan, S-267).
--
-- Un DROP COLUMN su PostgreSQL toglie la colonna dal catalogo e non riscrive la tabella: un attimo, con il lucchetto della tabella preso
-- per quell'attimo (per questo il lock_timeout qui sopra). L'esportazione dell'atleta (scripts/export-athlete.sql) prende la riga intera
-- e si adegua da sola.

ALTER TABLE workout_sessions DROP COLUMN adoption_answered;
