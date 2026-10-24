SET LOCAL lock_timeout = '5s';

-- V173__notes_tidied_leaves.sql
--
-- Il segno della riunione delle note di prima del 22/10 se ne va (Luca, 24/10: «Toglila adesso»). docs/DECISIONI.md
-- 2026-10-23 (13), DA-FARE §42.
--
-- notes_tidied (V170) diceva quali atleti avevano gia' avuto le note di prima riunite, una volta sola, dal lavoro delle
-- 03:40 (NotesSaidTwice). Il lavoro ha finito la notte del 23/10 (tutti e quattro gli atleti con note, 5 note riunite) ed
-- e' stato tolto lo stesso giorno con il suo codice; il 24/10 il reset dell'account ha smesso di svuotarla. Non la legge e
-- non la scrive piu' nessuno. Il trigger di updated_at e la chiave esterna se ne vanno con la tabella; nessuna tabella ha
-- una chiave esterna verso di lei.
--
-- IN UN RILASCIO SUO, dopo quello in cui il reset ha smesso di toccarla (a94aa374, deploy SUCCESS il 24/10): la
-- migrazione gira all'avvio della versione nuova mentre la vecchia serve ancora le pagine (src/main/resources/db/CLAUDE.md).
-- Nessuna entita' Hibernate la mappava, quindi un'immagine di prima parte anche dopo: non la cercava.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: solo DROP. Le righe erano un id di atleta e due date.

DROP TABLE notes_tidied;
