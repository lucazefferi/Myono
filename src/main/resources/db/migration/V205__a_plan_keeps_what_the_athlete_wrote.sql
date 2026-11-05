SET LOCAL lock_timeout = '5s';

-- V205__a_plan_keeps_what_the_athlete_wrote.sql
--
-- Il riquadro di «Nuovo piano» (Luca, 05/11: «deve essere proprio solo un riquadro in cui l'utente può scrivere cose e la
-- creazione del piano le tiene in considerazione»). Le parole le legge il modello una volta, alla creazione, in un elenco
-- chiuso: una disciplina in un giorno («domenica sempre corsa»), i giorni senza sedute dure («mai attività pesanti al
-- giovedì»). Qui si tiene solo quell'elenco, nella forma «SUNDAY=RUNNING;THURSDAY=EASY» (PlanWishes), perché il piano lo
-- rispetti anche quando riscrive le settimane; le parole no. I giorni «no» stanno in unavailable_days, come sempre.
--
-- Una colonna senza valore: PostgreSQL la aggiunge senza riscrivere la tabella. Null per tutti i piani che ci sono.
-- Chi cancella da qui, e quando: va con la riga del piano, e il piano con l'account.
ALTER TABLE macro_cycles ADD COLUMN athlete_wishes VARCHAR(200);
