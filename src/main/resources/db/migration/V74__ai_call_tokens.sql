-- Quanto e' costata davvero una chiamata, e a quale modello.
--
-- Il registro sapeva dire "questo atleta ha fatto quaranta chiamate oggi" e non "quanto e' costato
-- questo atleta". Sono due domande diverse e finora era rispondibile solo la prima: i tetti contano
-- righe, e una riga poteva essere una domanda da poche centinaia di token o una foto da
-- venticinquemila. Chiesto per poter fare l'analisi leggendo il database, e per poter poi scegliere
-- un tetto sui token invece che sulle chiamate.
--
-- Tutte e tre annullabili, e il nullo vuol dire qualcosa. La riga nasce PRIMA che la chiamata parta -
-- di proposito: un provider che fallisce sta comunque consumando i tentativi dell'atleta, ed e' il
-- caso che il tetto deve prendere - quindi nel momento in cui si scrive i token non esistono ancora.
-- Restano nulli se la chiamata fallisce, e "non lo sappiamo" e' diverso da "zero".
--
-- Il modello sulla riga e non solo in configurazione: il giorno che si cambia modello, lo storico
-- resta calcolabile invece di diventare un miscuglio di righe di due listini diversi.
--
-- Nessun prezzo e nessun costo in euro qui dentro. I listini cambiano e le colonne no: si salvano
-- gli ingressi del conto, il conto si fa quando serve.
ALTER TABLE ai_calls
    ADD COLUMN input_tokens  INTEGER,
    ADD COLUMN output_tokens INTEGER,
    ADD COLUMN model         VARCHAR(60);
