-- Due indici che nessuna query usa (scan, giro 3, R6): ognuno si paga a ogni scrittura della sua
-- tabella e non restituisce niente.
--
-- idx_ai_memory_updated (user_id, updated_at DESC), dalla V62: le note si leggono per atleta
-- ordinate per created_at o per distanza, mai per updated_at; il prefisso user_id lo copre gia'
-- idx_ai_memory_user (V1), che resta e tiene la chiave esterna indicizzata.
--
-- idx_users_account_status, dalla V70: l'unica query con lo stato filtra prima per id
-- (UserAccountRepository, "u.id IN :ids AND u.accountStatus = :status"), e la tabella degli
-- account e' piccola: un indice su una colonna con tre valori non lo sceglierebbe nessuno.
--
-- Un DROP INDEX prende la tabella in esclusiva: se una richiesta la tiene, meglio che la migrazione
-- fallisca in cinque secondi e il deploy si fermi, che restare in coda bloccando tutti (S-041).
SET LOCAL lock_timeout = '5s';

DROP INDEX IF EXISTS idx_ai_memory_updated;
DROP INDEX IF EXISTS idx_users_account_status;
