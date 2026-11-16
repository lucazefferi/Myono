SET LOCAL lock_timeout = '5s';

-- Ogni quanti giorni ha senso chiedere com'è adesso un infortunio (Luca, 16/11: «infortunio deve andare in base al tipo di
-- infortunio. Il coach deve leggere (inutile chiedere dopo 7 giorni per una frattura ad esempio)»). docs/DECISIONI.md
-- 2026-11-16 (4). Istantanea; nessun dato personale.
--
-- check_every_days: il numero di giorni letto dal coach dal nome e dalla nota (InjuryCadenceReader), da 2 a 30; null finché
--   non è letto, o quando la risposta non stava nell'intervallo (allora si chiede ogni 7 giorni).
-- check_read_of: l'impronta (SHA-256, esadecimale) del nome e della nota su cui è stata fatta la lettura: quando l'atleta li
--   cambia la lettura si rifà. Un'impronta e non il testo, che la riga ha già.
-- Chi cancella da qui: niente di nuovo. Le due colonne stanno sulla riga dell'infortunio e se ne vanno con lei e con
-- l'account; sono nell'esportazione dei dati dell'atleta (to_jsonb della riga).
ALTER TABLE athlete_injuries
    ADD COLUMN check_every_days smallint CHECK (check_every_days BETWEEN 2 AND 30),
    ADD COLUMN check_read_of    varchar(64);
