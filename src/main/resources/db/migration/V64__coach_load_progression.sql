-- Il coach consiglia un aumento di carico basato sulla progressione delle esecuzioni passate.
--
-- Chiesto cosi': "quando faccio esegui scheda il coach deve consigliare delle modifiche sui carichi
-- basandosi sulla progressione delle esecuzioni passate della stessa scheda", e poi, importante:
-- "analizza sempre la scheda completata alla fine e non quando la rieseguo, in modo che abbia gia'
-- le modifiche da consigliare pronte e l'utente non debba aspettare".
--
-- Quindi il calcolo avviene alla FINE di una sessione (dove la scheda gia' impara i carichi svolti)
-- e il suo esito - "sei in ritardo di un aumento, di tanto" - resta appeso all'esercizio della
-- scheda, pronto. Alla prossima esecuzione non si calcola niente: si legge il consiglio, si applica
-- e si chiede conferma.
--
-- NOTA SUL NOME DELLA TABELLA. L'esercizio di una sessione e' l'entita' WorkoutExerciseLog, ma la
-- sua tabella si chiama workout_exercise_notes (storica, creata dalla V12) - non
-- workout_exercise_logs. La prima stesura di questa migrazione ha sbagliato nome e non essendo la
-- tabella esistente ha fatto fallire l'avvio; su Postgres il DDL e' transazionale, quindi era stata
-- annullata per intero senza lasciare traccia.

-- Sull'esercizio della SCHEDA: l'incremento suggerito per la prossima esecuzione. NULL = nessun
-- consiglio. E' un passo (es. +2,5), non un valore assoluto, cosi' resta valido anche se l'atleta
-- modifica il carico a mano fra una volta e l'altra.
ALTER TABLE training_plan_exercises
    ADD COLUMN IF NOT EXISTS coach_raise_step_kg NUMERIC(4,1);

-- Sull'esercizio dentro una SESSIONE in corso: quanto il coach ha alzato il carico all'avvio (il
-- badge del bicipite con un piu'), e se l'atleta l'ha confermato. NULL su confirmed = ancora da
-- confermare in esecuzione; TRUE = confermato, il badge resta a dire "qui il coach ha alzato". Un
-- rifiuto riabbassa i carichi e riporta lo step a NULL, cosi' nessun badge resta per un aumento che
-- non e' avvenuto.
ALTER TABLE workout_exercise_notes
    ADD COLUMN IF NOT EXISTS coach_raise_step_kg NUMERIC(4,1);
ALTER TABLE workout_exercise_notes
    ADD COLUMN IF NOT EXISTS coach_raise_confirmed BOOLEAN;
