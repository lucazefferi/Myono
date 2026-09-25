-- Il consenso dice a quale testo e' stato dato, non solo quando (scan S-034).
--
-- users.health_consent_at registra il momento; l'informativa promette di chiedere di nuovo il
-- consenso quando il testo cambia, e senza la versione non si sa chi ha accettato cosa. La scrive la
-- registrazione (UserAccount.POLICY_VERSION). Vuota per gli account nati prima: la versione non si
-- salvava, e inventarla da una data sarebbe dire una cosa che non sappiamo.
--
-- Una colonna nullable senza default: su PostgreSQL e' un cambio del solo catalogo, niente riscrittura
-- della tabella.
SET LOCAL lock_timeout = '5s';

ALTER TABLE users ADD COLUMN consented_policy_version VARCHAR(8);
