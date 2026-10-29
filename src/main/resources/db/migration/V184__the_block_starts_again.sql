SET LOCAL lock_timeout = '5s';

-- V184__the_block_starts_again.sql
--
-- «Ripianificare il resto del blocco» (fase B2 della settimana adattiva, docs/lavoro/SETTIMANA-ADATTIVA.md §3.8; Luca, 29/10:
-- «Fai B2 seconda parte»). Quando una seduta chiave salta e le settimane perse sono più d'una, l'atleta può chiedere che il
-- piano riscriva le settimane dalla prossima, con la gara ferma al suo posto: la progressione riparte da lì invece che dal
-- giorno in cui il piano era nato.
--
-- replanned_from: il lunedì da cui il generatore conta le fasi del blocco (Periodisation, PlanWriter) dopo una
-- ripianificazione; null finché non succede, e allora conta da started_on come sempre. started_on resta il giorno in cui il
-- piano è nato: la pagina del piano e lo storico lo leggono così.
--
-- CHI CANCELLA, E QUANDO: va con la riga del piano (con l'account, con «ricomincia da capo», con «Elimina» del piano).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna nuova, vuota, su una tabella che c'è.

ALTER TABLE macro_cycles ADD COLUMN replanned_from date;
