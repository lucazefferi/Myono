SET LOCAL lock_timeout = '5s';

-- Cosa ha guardato una risposta della chat (04/10, Luca: «quando Hybrx risponde a qualcosa dove lo user
-- non specifica il periodo, ci deve essere scritto sempre in che periodo il bot ha guardato in modo
-- automatico»). La frase la scrive Java (LookedAt), non il modello, e la pagina la mostra sotto la
-- risposta: «Risposta generata guardando il riassunto degli ultimi 6 mesi e, nel dettaglio, le ultime 5
-- sedute (dal 28/09 al 03/10).»
--
-- Una colonna sua e non una riga in fondo a content: content è quello che torna al modello come storia,
-- e una riga del server dentro alle sue risposte la imparerebbe e la ricopierebbe. Nulla sulle righe di
-- prima e su ogni messaggio che il modello non ha scritto.
--
-- Chi cancella da qui: nessuno a parte - una frase sulla riga del messaggio, che se ne va con il
-- messaggio, la conversazione e l'account. Una colonna nulla senza default: niente riscrittura della
-- tabella.
ALTER TABLE chat_messages ADD COLUMN looked_at VARCHAR(400);
