-- V52__memory_can_be_closed.sql
--
-- Una nota puo' finire, e finora non poteva.
--
-- "Nel mio caso ha in nota che soffro i polpacci, dovrebbe chiedermi come va il dolore e in base
-- alla risposta eliminare la nota precedente se e' passato o crearne di nuove."
--
-- Aveva ragione e il difetto era strutturale: la memoria del coach sapeva solo crescere. Un fastidio
-- ai polpacci di marzo restava vero per sempre, entrava in ogni prompt come vincolo, e il coach
-- continuava a scansare i polpacci a maggio - quando erano passati da un pezzo. Una memoria che non
-- dimentica non e' una memoria migliore: e' una memoria che invecchia male.
--
-- CHIUSA, NON CANCELLATA, e la differenza e' voluta in due sensi.
--
-- Verso l'atleta: quello che ha scritto resta suo e resta visibile. Nella pagina delle note una nota
-- chiusa si vede, con la data in cui e' finita, e si puo' riaprire raccontando che il fastidio e'
-- tornato. Cancellarla sarebbe stato buttare la sua storia per fare pulizia nel nostro prompt.
--
-- Verso il modello: CoachTools ha una regola vecchia e giusta - "nessuno strumento che cancella o
-- modifica dati: un modello guidato da testo piantato non deve avere niente di distruttivo a
-- portata". Chiudere non e' distruggere. La riga resta, la si vede, la si riapre; il peggio che puo'
-- fare un modello ingannato e' silenziare una nota che l'atleta ritrova in pagina.
ALTER TABLE ai_memory
    ADD COLUMN resolved_at timestamptz,
    ADD COLUMN resolved_because text;

-- Le note aperte sono cio' che il coach legge a ogni risposta, quindi e' quella la lettura da
-- rendere veloce, non l'archivio.
CREATE INDEX IF NOT EXISTS idx_ai_memory_open
    ON ai_memory (user_id, created_at DESC)
    WHERE resolved_at IS NULL;
