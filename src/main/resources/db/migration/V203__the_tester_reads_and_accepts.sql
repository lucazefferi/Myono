SET LOCAL lock_timeout = '5s';

-- Il messaggio ai tester, letto e accettato una volta (04/11). Nessun dato personale.
--
-- Luca: «finito l'onboarding, appare quel messaggio, si legge tutto, metti una spunta alla fine con scritto ho letto e
-- accetto le condizioni. A quel punto poi si apre l'app». Il momento dell'accettazione: null vuol dire che non l'ha ancora
-- data, e il cancello dell'ingresso (OnboardingGate) porta al messaggio prima di ogni altra pagina.
--
-- Chi cancella: è una riga di users, e va via con l'account.
ALTER TABLE users ADD COLUMN tester_terms_accepted_at TIMESTAMPTZ;
