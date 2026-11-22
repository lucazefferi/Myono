SET LOCAL lock_timeout = '5s';
-- Il riempimento legge ai_calls per ogni account: poche migliaia di righe oggi, ma è una lettura di tutta la tabella del
-- registro, e una migrazione che passa i trenta secondi di ogni connessione è un'applicazione che non parte.
SET LOCAL statement_timeout = '10min';

-- L'ora dell'ultimo accesso, per la pagina «Utenti» degli admin (docs/DECISIONI.md 2026-11-22 (10), la nota «[22/11,
-- sera]»). Luca, con una cattura di produzione: «il tracking degli accessi non torna, dice quasi tutti mai negli ultimi 90
-- giorni [...] Non dice ora degli ultimi accessi». app_opens tiene un numero per giorno e nessuna ora, e c'è solo da V246:
-- chi non era entrato da allora leggeva «Mai».
--
-- users.last_seen_at: l'ultima apertura contata (AppOpens) o l'ultimo accesso con la password, una per atleta, riscritta
-- ogni volta. Nient'altro: nessun indirizzo, nessun dispositivo, nessuna storia.
-- CHI CANCELLA, E QUANDO: è una colonna della riga dell'account, e se ne va con lui. «Ricomincia da capo» non la tocca:
-- non è un dato che l'atleta ha scritto. L'export dell'atleta la porta con la riga (scripts/export-athlete.sql, users.*).
--
-- Il riempimento, per chi c'è già, dall'ultimo segno con un'ora che il database ha: l'ultima apertura di V246
-- (app_opens.updated_at, che il trigger scrive a ogni apertura in più del giorno), l'ultimo uso di «Mantieni l'accesso»
-- (persistent_logins.last_used, per email e senza fuso: lo scrive la JVM, in UTC su Railway) e l'ultima chiamata al
-- modello (ai_calls). Chi non ha nessuno dei tre resta vuoto, e la pagina dice «Nessun accesso registrato», non «mai».
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna e un UPDATE che copia istanti fra tabelle che ci sono già.

ALTER TABLE users ADD COLUMN last_seen_at TIMESTAMPTZ;

UPDATE users u
   SET last_seen_at = seen.at
  FROM (SELECT x.id,
               GREATEST(
                   (SELECT max(GREATEST(o.created_at, o.updated_at)) FROM app_opens o WHERE o.user_id = x.id),
                   (SELECT max(p.last_used) AT TIME ZONE 'UTC' FROM persistent_logins p
                     WHERE lower(p.username) = lower(x.email)),
                   (SELECT max(c.created_at) FROM ai_calls c WHERE c.user_id = x.id)) AS at
          FROM users x) seen
 WHERE seen.id = u.id AND seen.at IS NOT NULL;
