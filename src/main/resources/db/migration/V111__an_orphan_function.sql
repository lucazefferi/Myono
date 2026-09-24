-- Una funzione che nessuna trigger chiama piu' (scan, giro 3, C-19).
--
-- La V62 l'ha creata per trg_ai_memory_updated_at; la V104 ha ricreato quella trigger, come tutte le
-- altre, con set_updated_at(), e la funzione e' rimasta. Non porta dati: e' solo un oggetto che chi
-- legge lo schema prende per vivo.
SET LOCAL lock_timeout = '5s';

DROP FUNCTION IF EXISTS touch_ai_memory_updated_at();
