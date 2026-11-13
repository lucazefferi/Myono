SET LOCAL lock_timeout = '5s';

-- Lo stile dell'interfaccia, scelto dall'atleta accanto alla tavolozza (Luca, 12/11: «imposta un selettore affianco a quello
-- delle palette che permette di passare dallo stile attuale (bento [...]) e uno per passare a questo (stile galassia [...])»).
-- 'bento' e' l'aspetto di tutti fino a oggi, 'galassia' lo stesso con le luci e gli aloni nei due colori della tavolozza.
--
-- UNA COLONNA ACCANTO A preferred_accent, NON PIU' VALORI DENTRO: sono due assi, e ogni tavolozza esiste nei due stili.
-- NOT NULL CON IL DEFAULT, come l'accento: ogni pagina scrive qualcosa in data-style, e «non scelto» vorrebbe dire 'bento'
-- comunque. Nessuno cambia aspetto senza chiederlo: le righe di oggi prendono 'bento'.
--
-- QUANTO PESA: su PostgreSQL 11+ una colonna con un default costante non riscrive la tabella; il CHECK la legge una volta.
-- Il valore e' validato dall'enum LookStyle prima di essere scritto e di nuovo quando si legge; il CHECK e' la rete per chi
-- scrive qui senza passare dall'applicazione. Niente di personale.
--
-- CHI CANCELLA: e' una preferenza dell'account, e se ne va con la riga.

ALTER TABLE users
    ADD COLUMN preferred_style VARCHAR(16) NOT NULL DEFAULT 'bento';

ALTER TABLE users
    ADD CONSTRAINT users_preferred_style_known
        CHECK (preferred_style IN ('bento', 'galassia'));

COMMENT ON COLUMN users.preferred_style IS
    'Interface style id, matching the LookStyle enum and the data-style CSS selector.';
