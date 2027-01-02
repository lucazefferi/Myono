SET LOCAL lock_timeout = '5s';

-- Una notte scritta a mano (02/01, docs/DECISIONI.md, «Il sonno si scrive a mano»): Garmin aveva letto 9 minuti di una notte di
-- quattro ore. È una riga come le altre, con la fonte MANUAL: vince su quelle del telefono dello stesso giorno, e una lettura
-- dopo non la tocca, perché la chiave comprende la fonte.
--
-- Resta dodici mesi come le altre notti (purgeOld), e va via con «Elimina i dati importati» e con l'account.
-- Il vincolo nuovo accetta tutto quello che accettava il vecchio: le righe che ci sono passano per forza.

ALTER TABLE health_sleep_nights DROP CONSTRAINT IF EXISTS health_sleep_nights_provider_check;
ALTER TABLE health_sleep_nights ADD CONSTRAINT health_sleep_nights_provider_check
    CHECK (provider IN ('HEALTHKIT', 'HEALTH_CONNECT', 'MANUAL'));
