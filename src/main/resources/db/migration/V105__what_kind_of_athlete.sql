-- Che atleta e', detto da lui.
--
-- Chiesto cosi': "l'utente nel profilo deve poter selezionare anche il tipo di atleta che e': se si
-- definisce un atleta ibrido, se si definisce un powerlifter, se si definisce un bodybuilder, se si
-- definisce un corridore, eccetera".
--
-- UNA COLONNA SU users E NON UNA TABELLA: e' un valore solo per atleta, sceglibile da un elenco
-- chiuso. Una tabella sarebbe una riga per atleta con dentro una parola, piu' una join a ogni
-- lettura del profilo.
--
-- NON SOSTITUISCE LE DISCIPLINE. Quelle dicono cosa fa - corsa il martedi', palestra il giovedi' -
-- e si leggono dal calendario; questa dice come si considera, ed e' cio' che decide il tono di chi
-- gli parla. Due atleti con lo stesso calendario vogliono sentirsi dire cose diverse se uno e' un
-- powerlifter che corre per il fiato e l'altro un maratoneta che fa pesi per non rompersi.
--
-- NULL VUOL DIRE "non l'ha detto", ed e' un valore legittimo: chi non si riconosce in nessuna voce
-- non deve inventarsi un'etichetta per andare avanti, e il coach in quel caso non dice niente
-- invece di indovinare. Niente DEFAULT per la stessa ragione: un tipo scelto dal server sarebbe
-- indistinguibile da uno scelto dall'atleta.
--
-- L'elenco chiuso e' in AthleteType, e il CHECK qui sotto e' la sua copia dal lato del database:
-- EveryEnumIsTheSameOnBothSidesTest le tiene in riga.
--
-- RETENTION: e' il profilo, cascata da users. Nessun lavoro nuovo.
--
-- NIENTE DATI PERSONALI QUI DENTRO.

ALTER TABLE users ADD COLUMN athlete_type VARCHAR(16);

ALTER TABLE users ADD CONSTRAINT chk_users_athlete_type
    CHECK (athlete_type IS NULL OR athlete_type IN (
        'hybrid', 'runner', 'hyrox', 'crossfit', 'powerlifter',
        'bodybuilder', 'triathlete', 'fitness', 'other'));

COMMENT ON COLUMN users.athlete_type IS
    'Come l''atleta si definisce. NULL: non l''ha detto, e nessuno lo indovina per lui.';
