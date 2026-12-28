SET LOCAL lock_timeout = '5s';

-- Quello che il coach ha cambiato in un piano nuovo dopo averlo riletto intero (28/12, docs/DECISIONI.md, «Un piano nuovo lo rilegge il coach»): il
-- tipo di seduta di ogni giorno della settimana e il turno delle corse dure, in un elenco chiuso
-- («MONDAY=strength-legs;SUNDAY=running-long;RUNS=HILLS,THRESHOLD», app.myono.dto.PlanReview).
--
-- Sta sul piano perché le settimane si riscrivono più volte (una seduta spostata, un test, i giorni in cui non può): senza la
-- colonna la prima riscrittura tornerebbe all'ordine di prima. Vuota per i piani che ci sono già e per quelli che erano a
-- posto. Se ne va con il piano. Niente di personale: solo giorni e tipi di seduta.
--
-- Una colonna nuova, senza un valore: su una tabella piena non riscrive le righe.

ALTER TABLE macro_cycles ADD COLUMN coach_review VARCHAR(300);
