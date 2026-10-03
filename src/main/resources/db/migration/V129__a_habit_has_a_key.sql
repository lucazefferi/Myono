SET LOCAL lock_timeout = '5s';

-- Le note diventano abitudini derivate dai dati (Luca, 03/10; docs/lavoro/CONTESTO-E-ABITUDINI.md, lotto B1).
--
-- Un'abitudine è un fatto che Java conta dalle tabelle ogni notte - «tende a fare tutte le corse che mette in
-- agenda» - e ha una CHIAVE: una per atleta, la notte sostituisce la riga con la stessa chiave se la frase è
-- cambiata e toglie quelle che i dati non reggono più. Prima il lavoro notturno scriveva una frase per notte,
-- scelta dal modello, e la frase restava a invecchiare quando non era più vera. Le note dell'atleta - quello che
-- ha chiesto di ricordare, quello che ha scritto nel check-up - non hanno chiave, e sono le sole che si cercano
-- ancora per somiglianza: un'abitudine a chiave non ha bisogno di un vettore, il doppione lo ferma la chiave.
--
-- hidden_at: l'atleta può dire «non è così» su un'abitudine; la riga resta, la notte la aggiorna, ma non entra nel
-- prompt finché non la rimostra. Meglio di cancellarla, che la farebbe tornare la notte dopo.
--
-- Chi cancella e quando: le abitudini vivono finché i dati le reggono (la notte le toglie), le note finché l'atleta
-- non le chiude o le dimentica; tutto se ne va con l'account (ON DELETE CASCADE, già su user_id).
ALTER TABLE ai_memory ADD COLUMN habit_key varchar(60);
ALTER TABLE ai_memory ADD COLUMN hidden_at timestamptz;
COMMENT ON COLUMN ai_memory.habit_key IS
    'Per le abitudini derivate dai dati (source = INSIGHT): la chiave del fatto, es. after.run.consecutive.sore.knee. Una per atleta: la notte sostituisce la riga con la stessa chiave e toglie quelle che i dati non reggono piu''. NULL per le note dell''atleta.';
COMMENT ON COLUMN ai_memory.hidden_at IS
    'Quando l''atleta ha detto «non e'' cosi''» su un''abitudine: la riga resta e si aggiorna, ma non entra nel prompt. NULL per le note.';
CREATE UNIQUE INDEX uq_ai_memory_habit ON ai_memory (user_id, habit_key) WHERE habit_key IS NOT NULL;

ALTER TABLE ai_memory ALTER COLUMN embedding DROP NOT NULL;
COMMENT ON COLUMN ai_memory.embedding IS
    'Solo per le note che si cercano per somiglianza (le parole dell''atleta). Un''abitudine a chiave non ne ha: il doppione lo ferma la chiave, non la distanza.';

-- Le parole dell'atleta quando salta una seduta. Prima finivano in ai_memory come nota, che copiava skip_reason e la
-- data della seduta (lotto B3); qui stanno sulla seduta, e il coach le legge nella riga della settimana.
ALTER TABLE planned_sessions ADD COLUMN skip_note varchar(500);
COMMENT ON COLUMN planned_sessions.skip_note IS
    'Quello che l''atleta ha scritto quando ha saltato la seduta, se l''ha scritto. Se ne va con reopen, come skip_reason.';
