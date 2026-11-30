SET LOCAL lock_timeout = '5s';

-- Un infortunio con cui l'atleta convive (30/11, DA-FARE §115 F; docs/DECISIONI.md 2026-11-30 (3)). Roberto, trainer della
-- prova: «con ernia L5 S1 e dolore alle spalle e collo, addio» - si allena così da anni, e il coach gli girava intorno. Detto
-- in chat («ci convivo, mi alleno normalmente», lo strumento markLivesWithInjury), da lì l'infortunio non alleggerisce più
-- niente e non porta cautele: resta solo il divieto del carico pesante sulla sua zona. Un dolore nuovo lì riapre la regola.
--
-- lives_with: NOT NULL DEFAULT false - istantanea su PostgreSQL 11 e oltre (il default non riscrive la tabella).
-- Chi cancella da qui: niente di nuovo. Sta sulla riga dell'infortunio e se ne va con lei e con l'account; è nell'esportazione
-- dei dati dell'atleta (to_jsonb della riga). Nessun dato personale.
ALTER TABLE athlete_injuries ADD COLUMN lives_with boolean NOT NULL DEFAULT false;
