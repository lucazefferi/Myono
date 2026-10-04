SET LOCAL lock_timeout = '5s';

-- Il contesto che il modello ha usato per una risposta della chat (04/10, Luca: «sarebbe bello che sopra ogni
-- messaggio della chat ci sia il contesto che il modello ha usato per rispondere»). La pagina lo mostra in una
-- piega sopra la risposta, e SOLO agli account elencati in AI_CONTEXT_ACCOUNTS («crea una nuova var, solo le
-- email li vedranno il contesto»): per tutti gli altri non si scrive nemmeno una riga. Vuota, il default,
-- non si scrive niente.
--
-- Cosa c'è: i dati dell'atleta come li ha letti il modello (con i farmaci senza nome), le cifre del server,
-- quanti messaggi della conversazione sono andati con la domanda, gli strumenti chiamati con i parametri e il
-- risultato (tagliato), e le regole, cioè il messaggio di sistema intero: il perimetro di sicurezza del
-- modello, per questo solo a chi è nell'elenco. La conversazione non si copia: è già nella chat.
--
-- Chi cancella da qui: ChatTurnContexts.purgeOld, ogni notte, dopo quattordici giorni, a fette (deciso da Luca: serve
-- per il debug). Prima ancora se ne va con la risposta - la compattazione notturna della chat la cancella - e
-- con l'account (CASCADE sui due lati). Fra 45 e 60 KB per risposta con le regole, e solo per gli account
-- dell'elenco.
CREATE TABLE chat_turn_contexts (
    message_id        UUID PRIMARY KEY REFERENCES chat_messages(id) ON DELETE CASCADE,
    user_id           UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    athlete_data      TEXT NOT NULL,
    server_facts      TEXT,
    rules             TEXT,
    history_messages  INTEGER NOT NULL,
    tools             TEXT,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Ogni riga dice quando è cambiata, con il trigger di tutte (V104, EveryTableSaysWhenTest): una riga non si
-- modifica, ma la regola è una per tutte le tabelle.
CREATE TRIGGER trg_chat_turn_contexts_updated_at BEFORE UPDATE ON chat_turn_contexts
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- user_id vuole il suo indice (EveryForeignKeyIsIndexedTest), ed è anche la lettura della pagina: i contesti
-- delle risposte di questo atleta. created_at è la pulizia della notte.
CREATE INDEX idx_chat_turn_contexts_user ON chat_turn_contexts (user_id, message_id);
CREATE INDEX idx_chat_turn_contexts_created ON chat_turn_contexts (created_at);

COMMENT ON TABLE chat_turn_contexts IS
    'Il contesto che il modello ha usato per una risposta della chat, mostrato sopra di lei. Quattordici giorni.';
