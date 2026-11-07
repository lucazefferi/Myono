SET LOCAL lock_timeout = '5s';

-- La carta di benvenuto della home (Luca, 07/11): «Chi si iscrive d'ora in poi e anche chi è già iscritto deve vedere il
-- messaggio di benvenuto. Crea il primo piano o fa il check-up. E chi è già iscritto [...] deve avere l'opzione di spuntare
-- "l'ho già fatto", ma solo chi è già iscritto». E: «Le carte spariscono quando crei un piano, fai il check-up, oppure con
-- l'ho già fatto, oppure anche solo toccandolo sopra». Nessun dato personale.
--
-- welcome_done_at: quando la carta è sparita per sempre (un tocco su di lei, un piano creato, un check-up fatto); null, la
-- carta si vede. welcome_was_member: l'account c'era già il giorno di questa migrazione, quindi la carta gli offre anche
-- «L'ho già fatto». Gli account nuovi partono da false, il default; quelli di oggi diventano true qui sotto.
--
-- Istantanea: una colonna nullabile e una con un default costante non riscrivono la tabella; l'UPDATE tocca gli account di
-- oggi, poche righe. Chi cancella: due colonne di users, vanno via con l'account; il reset dei dati le lascia, come le altre
-- preferenze della riga.
ALTER TABLE users ADD COLUMN welcome_done_at TIMESTAMPTZ;
ALTER TABLE users ADD COLUMN welcome_was_member BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE users SET welcome_was_member = TRUE;
