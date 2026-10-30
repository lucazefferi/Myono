SET LOCAL lock_timeout = '5s';

-- V185__moved_by_hand.sql
--
-- «Applica» di «Ripianifica la settimana» deve avvisare (Luca, 30/10: «hai spostato manualmente delle sedute, vuoi spostarle o
-- preferisci lasciarle così?»). Per sapere quali sedute l'atleta ha spostato con le sue mani non basta moved (V171): lo accende
-- anche il coach, e lo accende «Applica» stesso, e dopo un'applicazione ogni seduta toccata sembrerebbe spostata a mano.
--
-- moved_by_hand: vero quando l'ultimo giorno di una seduta l'ha scelto l'atleta nell'agenda (trascinata, «Sposta», «l'ho
-- spostata»); il coach e la settimana riorganizzata lo spengono, perché il giorno nuovo è il loro.
--
-- LE SEDUTE DI PRIMA: chi le abbia spostate non si sa. Quelle ancora da fare, da questa settimana, che sono state spostate
-- partono vere: chiedere una volta in più costa meno che spostare in silenzio una seduta messa lì con le mani. Le altre no.
--
-- CHI CANCELLA, E QUANDO: va con la riga della seduta (con l'account, con il piano, con «ricomincia da capo»).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna nuova e un segno copiato da un'altra colonna della stessa riga.

ALTER TABLE planned_sessions ADD COLUMN moved_by_hand boolean NOT NULL DEFAULT false;

UPDATE planned_sessions
   SET moved_by_hand = true
 WHERE moved
   AND status = 'PLANNED'
   AND planned_on >= date_trunc('week', now() AT TIME ZONE 'Europe/Rome')::date;
