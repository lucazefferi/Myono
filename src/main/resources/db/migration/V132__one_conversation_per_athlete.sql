SET LOCAL lock_timeout = '5s';

-- Una conversazione sola per atleta (Luca, 04/10: «fallo ora»). Le conversazioni separate costavano una
-- memoria a compartimenti - quello detto nella A il coach non lo vedeva nella B - e un «+» premuto per
-- abitudine a ogni domanda; rendevano solo un elenco che l'atleta usava poco, e la compattazione notturna
-- già lavorava sul filo unico dell'atleta (conta tutti i suoi messaggi, non quelli di una conversazione).
--
-- I messaggi restano tutti: passano alla conversazione più recente di ogni atleta, in ordine di tempo, e le
-- altre conversazioni se ne vanno (con loro una proposta ancora aperta su un filo vecchio, che era scaduta
-- comunque). Da qui in poi l'indice unico tiene una riga per atleta: la prima domanda la crea, le altre la
-- continuano. Non si torna indietro: l'appartenenza di un messaggio al suo filo di origine non si conserva,
-- e non serve a niente di quello che resta.

WITH keep AS (
    SELECT DISTINCT ON (user_id) id, user_id
    FROM chat_conversations
    ORDER BY user_id, created_at DESC, id DESC
)
UPDATE chat_messages m
SET conversation_id = keep.id
FROM keep
WHERE m.user_id = keep.user_id
  AND m.conversation_id <> keep.id;

DELETE FROM chat_conversations c
WHERE c.id NOT IN (
    SELECT id FROM (
        SELECT DISTINCT ON (user_id) id
        FROM chat_conversations
        ORDER BY user_id, created_at DESC, id DESC
    ) keep
);

CREATE UNIQUE INDEX uq_chat_conversation_per_athlete ON chat_conversations (user_id);
