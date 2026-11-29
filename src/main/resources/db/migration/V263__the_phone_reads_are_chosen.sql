SET LOCAL lock_timeout = '5s';

-- Quando l'atleta ha scelto i consensi delle letture del telefono, nell'ingresso (29/11, Luca: «deve esserci una schermata
-- obbligatoria che dice all'utente seleziona i tuoi consensi, poi lui non è obbligato ad accettarli, può anche non
-- accettarli nessuno, però dobbiamo farglieli inserire»; DECISIONI 2026-11-29). Un consenso mai dato e uno rifiutato si
-- leggono allo stesso modo nelle tabelle dei consensi: questa colonna dice che la scelta c'è stata, anche tutta «no».
-- Nulla per chi non è ancora passato dal passo; chi ha chiuso l'ingresso prima di oggi non ci torna (OnboardingService).
--
-- Chi cancella: una colonna della riga dell'atleta, che se ne va con l'account. Nessun riempimento, nessun dato personale.
ALTER TABLE users ADD COLUMN phone_reads_chosen_at TIMESTAMPTZ;
