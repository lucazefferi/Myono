SET LOCAL lock_timeout = '5s';

-- Il numero dei token accanto all'ora del commento di una carta se ne va (04/10, Luca: «togli l'avviso e
-- togli token sotto la card, l'unico punto dove poter vedere i token utilizzati e il costo deve essere il
-- menù laterale»). Il menù li conta dal registro ai_calls, che ha ogni chiamata con il suo modello; questa
-- colonna (V135, lo stesso giorno) non la legge più nessuno, e scritta senza lettore sarebbe codice morto
-- con un disco sotto.
--
-- DROP COLUMN in PostgreSQL non riscrive la tabella: segna la colonna come caduta, ed è un attimo anche
-- con le righe dentro.
ALTER TABLE dashboard_comments DROP COLUMN tokens_used;
