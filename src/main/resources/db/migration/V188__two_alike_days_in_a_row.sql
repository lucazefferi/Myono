SET LOCAL lock_timeout = '5s';

-- Due attività uguali in giorni di fila, una scelta dell'atleta in «Organizza» (30/10). Nessun dato personale.
--
-- Luca: «Mai mettere due attività consecutive se non lo specifico io». Davide, che decide le regole di allenamento: «se
-- utente non ha selezionato di non mettere due attività consecutive una settimana può reggerne 7». Quindi una preferenza,
-- e il default è «si può»: null vuol dire che non l'ha detto, e vale come falso. Vero: il riorganizzatore non mette due
-- corse, o due palestre, in due giorni di fila (WeekRearranger.Habits.alikeApart).
--
-- Chi cancella: è una riga di users, e va via con l'account.
ALTER TABLE users ADD COLUMN alike_days_apart BOOLEAN;
