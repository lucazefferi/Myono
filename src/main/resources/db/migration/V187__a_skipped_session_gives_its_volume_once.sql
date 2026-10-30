SET LOCAL lock_timeout = '5s';

-- V187__a_skipped_session_gives_its_volume_once.sql
--
-- La seduta saltata si recupera (30/10, M1 dello scan dell'adattività, docs/lavoro/DA-FARE.md §49; Luca: «Fai F1+M1»): i km
-- di una seduta di un piano saltata in settimana si riprendono sui lenti dove le regole lo permettono. Si riprendono UNA volta:
-- senza un segno, ogni anteprima dopo avrebbe ricontato la stessa seduta e allungato di nuovo gli stessi lenti.
--
-- volume_recovered: vero quando i km di questa seduta saltata sono stati ripresi su un'altra, con «Applica», «Va bene così» o il
-- «sì» in chat. Lo accende il passo RECOVERED, lo spegne il suo inverso.
--
-- LE SEDUTE DI PRIMA: le saltate di questa settimana e della scorsa partono vere. Una seduta tolta dalla riorganizzazione è
-- saltata anche lei, e i suoi km la riconciliazione li aveva già ripresi quando l'ha tolta: ricontarle allungherebbe due volte.
--
-- CHI CANCELLA, E QUANDO: va con la riga della seduta (con l'account, con il piano, con «ricomincia da capo»).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna nuova e un segno dallo stato della stessa riga.

ALTER TABLE planned_sessions ADD COLUMN volume_recovered boolean NOT NULL DEFAULT false;

UPDATE planned_sessions
   SET volume_recovered = true
 WHERE status = 'SKIPPED'
   AND planned_on >= date_trunc('week', now() AT TIME ZONE 'Europe/Rome')::date - 7;
