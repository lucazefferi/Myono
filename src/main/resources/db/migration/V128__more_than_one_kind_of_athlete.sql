SET LOCAL lock_timeout = '5s';

-- Che atleta e', con piu' di una risposta.
--
-- Luca, 03/10: "nella sezione parlami di te durante l'onboarding sotto la domanda che atleta sei che e'
-- facoltativa deve esserci la possibilita' di spuntare piu' discipline contemporaneamente". Rovescia la
-- regola di V105 ("uno solo, ed e' voluto"): chi si dice ibrido e corridore lo dice, e il coach legge tutte e
-- due le parole.
--
-- UN ARRAY SU users E NON UNA TABELLA FIGLIA, per le stesse ragioni per cui V105 non ne aveva fatta una: e'
-- un elenco chiuso di nove parole per atleta, letto con il resto del profilo in una lettura sola della riga
-- (AthleteProfile, e TheHomeCountsItsQueriesIT conta le query della home). Una tabella sarebbe una join o una
-- query in piu' a ogni pagina, piu' una riga in account-deletion e nell'export; l'array se ne va con l'utente
-- e l'export lo prende con la riga intera.
--
-- '{}' VUOL DIRE "NON L'HA DETTO", come il NULL di V105: nessuna casella spuntata. NOT NULL con il vuoto
-- per default, cosi' "non detto" ha una grafia sola; il vuoto non e' un tipo scelto dal server.
--
-- IL CHECK E' L'ELENCO DI AthleteType dal lato del database: ogni parola dell'array deve stare fra queste
-- (<@, "contenuto in"). I doppioni li toglie il server prima di scrivere (AthleteType.fromIds), e
-- EveryStoredEnumFitsItsCheckIT confronta l'enum con questo vincolo sul catalogo vero.
--
-- LA COPIA E LA COLONNA VECCHIA: chi aveva detto un tipo lo ritrova, come unica spunta, e athlete_type se ne va
-- nella stessa migrazione, con il suo CHECK. Di regola una colonna si toglie in due rilasci (V125/V127), perche' il
-- container vecchio, che serve durante il deploy, la scrive ancora; qui no, deciso da Luca il 03/10: "la
-- migrazione non ci interessa, siamo in test". Un tipo salvato proprio durante il deploy da' un errore a
-- quell'atleta, che lo rispunta (OPERAZIONI.md).
--
-- users e' una riga per atleta: l'UPDATE tocca solo chi l'aveva detto, in un attimo.
--
-- RETENTION: e' il profilo, se ne va con la riga di users. Nessun lavoro nuovo.
--
-- NIENTE DATI PERSONALI QUI DENTRO.

ALTER TABLE users ADD COLUMN athlete_types TEXT[] NOT NULL DEFAULT '{}';

UPDATE users SET athlete_types = ARRAY[athlete_type] WHERE athlete_type IS NOT NULL;

ALTER TABLE users ADD CONSTRAINT chk_users_athlete_types
    CHECK (athlete_types <@ ARRAY[
        'hybrid', 'runner', 'hyrox', 'crossfit', 'powerlifter',
        'bodybuilder', 'triathlete', 'fitness', 'other']::text[]);

COMMENT ON COLUMN users.athlete_types IS
    'Come l''atleta si definisce, anche piu'' di una voce. Vuoto: non l''ha detto, e nessuno lo indovina per lui.';

ALTER TABLE users DROP COLUMN athlete_type;
