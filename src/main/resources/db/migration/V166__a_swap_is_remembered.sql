SET LOCAL lock_timeout = '5s';

-- V166__a_swap_is_remembered.sql
--
-- La sostituzione dell'ultima volta si ricorda (Luca, 19/10, con «Alzate laterali ai cavi» al posto di «Alzate laterali -
-- braccio singolo»: «la volta successiva [...] deve ricordarmi che lo avevo sostituito, e con quale esercizio [...] e
-- chiedendo se voglio sostituirlo di nuovo [...] se accetto chiedere anche se voglio sostituirlo definitivamente e per sempre
-- nella scheda»). docs/DECISIONI.md 2026-10-19 (7).
--
-- workout_exercise_notes.past_swap_answer: la risposta dell'atleta alla domanda sopra un esercizio della seduta, perche' la
-- carta non la rifaccia a ogni spunta. NO (lo fa com'e' nella scheda), TAKEN (l'ha sostituito di nuovo, e la seconda domanda
-- aspetta), TODAY (solo per oggi), FOREVER (anche nella scheda). Null: nessuna domanda fatta o nessuna risposta. Quello che
-- l'esercizio e' stato sostituito - con cosa, con quali chili - lo sanno gia' le colonne di ogni seduta (replaced_from,
-- exercise_name, le serie): qui solo la risposta.
--
-- Una colonna nullable senza default: su PostgreSQL l'aggiunta tocca solo il catalogo, la tabella non si riscrive. Il CHECK
-- rilegge le righe una volta, tutte nulle.
--
-- CHI CANCELLA, E QUANDO: come la riga della seduta, con la seduta (ON DELETE CASCADE), quindi con l'account o il reset.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna vuota e un vincolo.

ALTER TABLE workout_exercise_notes ADD COLUMN past_swap_answer VARCHAR(8);
ALTER TABLE workout_exercise_notes ADD CONSTRAINT chk_workout_exercise_notes_past_swap_answer
    CHECK (past_swap_answer IS NULL OR past_swap_answer IN ('NO', 'TAKEN', 'TODAY', 'FOREVER'));
