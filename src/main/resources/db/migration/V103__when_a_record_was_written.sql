-- Quando un record scritto a mano e' stato corretto l'ultima volta.
--
-- Chiesto cosi': "metti una piccola data sotto il nome... la data di inserimento o modifica nel
-- caso sia stata modificata". La data di inserimento c'era gia' - created_at - e questa e' l'altra
-- meta': senza, un record riscritto continuerebbe a dire il giorno in cui era stato scritto la
-- prima volta, cioe' la data sbagliata proprio nel caso in cui la data serve.
--
-- NULL vuol dire "mai corretto", e non si riempie: le righe che esistono non sono state corrette
-- da nessuno, e metterci created_at direbbe che lo sono state.
--
-- Non e' achieved_on e non la sostituisce: quella e' il giorno in cui la prestazione e' SUCCESSA,
-- la scrive l'atleta e puo' essere di dieci anni fa. Questa e' il giorno in cui la riga e' entrata
-- in elenco.
--
-- RETENTION: storia dell'atleta, cascata da users con la riga a cui appartiene.
--
-- NIENTE DATI PERSONALI QUI DENTRO.

ALTER TABLE athlete_records ADD COLUMN updated_at TIMESTAMPTZ;

COMMENT ON COLUMN athlete_records.updated_at IS
    'Quando la riga e'' stata corretta l''ultima volta. NULL: mai corretta dopo created_at.';
