SET LOCAL lock_timeout = '5s';

-- V287__people_found_by_name.sql
--
-- «Persone» becomes «Follower» (13/12, Luca: «Devo poter trovare le persone col nome con cui si sono iscritte, quello deve
-- essere il nome utente»; «una notifica [...] per ogni nuovo follower»). docs/DECISIONI.md 2026-12-13 (7).
--
-- users.handle goes: people are searched by users.display_name, the name they signed up with, and nobody chooses a second
-- one. Its check and its unique index go with it. users.followers_seen_at is when the athlete last opened «Follower»:
-- whoever followed them after it is new, and counted on the profile icon. Empty means never opened: every follower is new.
--
-- Chi cancella da qui: è una colonna del profilo, va con l'account; il reset la tiene, come il profilo.
--
-- Niente dati personali in questa migrazione: una colonna tolta, una aggiunta vuota.

DROP INDEX IF EXISTS uq_users_handle;

ALTER TABLE users
    DROP CONSTRAINT IF EXISTS chk_users_handle,
    DROP COLUMN IF EXISTS handle,
    ADD COLUMN followers_seen_at TIMESTAMPTZ;
