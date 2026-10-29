SET LOCAL lock_timeout = '5s';

-- V181__the_old_hours_go.sql
--
-- La griglia degli orari a fasce di due ore (V126) se ne va: dalla V180 (29/10) «Stile di vita e orari» è una settimana di
-- sette giorni (athlete_weeks, athlete_week_days), e la V180 vi ha portato la griglia di ognuno. Le due tabelle di prima sono
-- rimaste per il minuto del rilascio, mentre il codice di prima le leggeva ancora; il codice della V180 non le legge più, e
-- quel rilascio è in produzione (src/main/resources/db/CLAUDE.md: si toglie nel rilascio dopo quello che smette di leggere).
-- Luca, 29/10: «rimuovi vecchie tabelle degli orari». docs/DECISIONI.md 2026-10-29 (6), OPERAZIONI.md.
--
-- Toglie dati, e non si torna indietro: le righe della griglia di prima si perdono. Quello che contavano (i giorni, le ore
-- «allenamento», i momenti) è già nei sette giorni. Le fasce «lavoro» non passavano: la pagina nuova non le chiede.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE.

DROP TABLE athlete_lifestyle_weeks;
DROP TABLE athlete_lifestyle;
