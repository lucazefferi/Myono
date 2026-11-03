SET LOCAL lock_timeout = '5s';
-- I due UPDATE leggono planned_sessions per intero (la nota non ha un indice): possono passare i 30 secondi.
SET LOCAL statement_timeout = '10min';

-- V194__a_lighter_week.sql
--
-- La settimana di scarico con le schede dell'atleta: la seduta in esecuzione mette da sola i carichi piu' leggeri.
--
-- CHIESTO COSI' (Luca, 03/11): «Nella settimana di scarico con le tue schede: la scheda in esecuzione deve mettere da sola
-- i carichi al 70%». docs/lavoro/DA-FARE.md §65; DECISIONI 2026-11-03 (2). Fino a qui lo diceva solo la nota della seduta
-- («Settimana di scarico: i carichi della scheda al 70%.», V193 e PlanCalendar.cardRow), e il tracker proponeva i carichi
-- di sempre.
--
-- planned_sessions.lighter: vero per la seduta di una scheda dell'atleta in una settimana di scarico di un piano scritto
-- da Hybrx (anche quella del test finale e quelle verso la gara). Lo scrive PlanCalendar.cardRow, che lo sa dalla
-- settimana del generatore (MixedWeeks.Week.deload); lo legge «Esegui» della scheda nel giorno della seduta. Un fatto
-- strutturato, non la nota: la nota si puo' riscrivere, e dice «carichi piu' leggeri» senza il numero (HOW_HYBRX_DECIDES).
--
-- workout_sessions.lighter: la seduta e' partita cosi'. Il tracker lo dice in cima, la scheda non si riscrive con quei
-- carichi e la progressione non impara da lei (WorkoutSessionService).
--
-- LE RIGHE DI PRIMA: le sedute scritte dal 02/11 con la nota dello scarico prendono il fatto, e la nota la frase nuova.
-- E' l'unica volta che la nota si legge, qui e una volta: il codice legge la colonna.
--
-- CHI CANCELLA, E QUANDO: nessuno, sono due colonne di righe che hanno gia' la loro vita (la seduta in programma va via
-- con il piano o con l'account, l'allenamento con l'account).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: due colonne e due frasi fisse.

ALTER TABLE planned_sessions ADD COLUMN lighter BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE workout_sessions ADD COLUMN lighter BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE planned_sessions
   SET lighter = TRUE,
       note = replace(note, 'Settimana di scarico: i carichi della scheda al 70%.', 'Settimana di scarico: carichi più leggeri.')
 WHERE macro_cycle_id IS NOT NULL AND plan_id IS NOT NULL
   AND note LIKE '%Settimana di scarico: i carichi della scheda al 70\%.%';

UPDATE planned_sessions
   SET lighter = TRUE,
       note = replace(note, 'Deload week: the schedule''s loads at 70%.', 'Deload week: lighter loads.')
 WHERE macro_cycle_id IS NOT NULL AND plan_id IS NOT NULL
   AND note LIKE '%Deload week: the schedule''s loads at 70\%.%';
