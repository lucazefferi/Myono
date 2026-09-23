-- Le note simili si cercano fra quelle dell'atleta, esattamente, e non in un indice di tutti.
--
-- Scan S-040. idx_ai_memory_embedding era un HNSW su tutta la tabella: se il pianificatore lo
-- sceglie, prende una quarantina di vicini (ef_search) fra le note di TUTTI gli atleti e poi scarta
-- quelle degli altri. Il coach riceve meno note del dovuto, o nessuna, e il controllo dei doppioni
-- lascia passare la stessa frase due volte - e piu' atleti ci sono, piu' e' probabile.
--
-- Senza, la ricerca parte da idx_ai_memory_user (user_id): al massimo 500 note per atleta
-- (MemoryService.MAX_MEMORIES_PER_USER), una distanza esatta su ognuna, circa un millisecondo. Ed
-- ogni nota scritta non paga piu' l'aggiornamento del grafo HNSW.
--
-- Un DROP INDEX prende la tabella in esclusiva: se una richiesta la tiene, meglio che la migrazione
-- fallisca in cinque secondi e il deploy si fermi, che restare in coda bloccando tutti (S-041).
SET LOCAL lock_timeout = '5s';

DROP INDEX IF EXISTS idx_ai_memory_embedding;
