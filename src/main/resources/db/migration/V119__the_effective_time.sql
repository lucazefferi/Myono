SET LOCAL lock_timeout = '5s';

-- Il tempo effettivo: quello che l'atleta scrive quando anche il tempo in movimento è sbagliato -
-- il timer non fermato nei riposi, la pausa automatica spenta. Davide, 25/09: «Ho stoppato il timer
-- nei riposi tra ripetute. Garmin legge effettivi 28 min ma app prende il tempo totale».
--
-- Una colonna sua, e non una riscrittura di moving_time_s: l'import aggiorna i due tempi del
-- fornitore a ogni nuovo invio, e Strava rimanda le attività - la correzione sparirebbe al primo
-- rinvio. Vuota vuol dire il tempo del fornitore; svuotarla è tornare a quello.
--
-- Chi cancella da qui: nessuno a parte. È la storia dell'atleta, e se ne va con l'attività e con
-- l'account (ON DELETE CASCADE). Nullable e senza default: un cambio del solo catalogo.
ALTER TABLE activities ADD COLUMN effective_time_s INTEGER
    CONSTRAINT activities_effective_time_positive CHECK (effective_time_s > 0);
