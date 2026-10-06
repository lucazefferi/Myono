SET LOCAL lock_timeout = '5s';

-- V145__an_injury_has_its_area.sql
--
-- Un infortunio nato da un dolore porta la sua zona e il suo lato (lotto 3 del dolore, 06/10).
--
-- CHIESTO COSI' (Luca, 06/10, L1): al settimo giorno un dolore che fa ancora male si segna fra gli infortuni, e «zona e
-- lato passano all'infortunio, e il consiglio in palestra continua» finche' non e' guarito. Senza queste due colonne
-- segnarlo spegnerebbe l'aiuto: Java non sa leggere una zona in un nome scritto a parole.
--
-- NULLE per gli infortuni scritti a mano o proposti dal coach per nome: per quelli una zona non c'e', e inventarla
-- sarebbe peggio. Insieme o nessuna delle due (chk_athlete_injuries_located).
--
-- Senza default e annullabili: sulla tabella e' solo metadato; i controlli guardano righe che sono tutte nulle.
--
-- RETENTION: invariata, quella degli infortuni (la pagina, il reset, l'account in cascata).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: due colonne vuote.

ALTER TABLE athlete_injuries
    ADD COLUMN body_area VARCHAR(16),
    ADD COLUMN body_side VARCHAR(5),
    ADD CONSTRAINT chk_athlete_injuries_body_area CHECK (body_area IN ('NECK', 'SHOULDER', 'CHEST', 'UPPER_BACK',
        'LOWER_BACK', 'BICEPS', 'TRICEPS', 'ELBOW', 'WRIST', 'CORE', 'HIP', 'GLUTES', 'QUADS', 'HAMSTRINGS', 'KNEE',
        'CALF', 'ANKLE_FOOT')),
    ADD CONSTRAINT chk_athlete_injuries_body_side CHECK (body_side IN ('LEFT', 'RIGHT', 'BOTH', 'NONE')),
    ADD CONSTRAINT chk_athlete_injuries_located CHECK ((body_area IS NULL) = (body_side IS NULL));

COMMENT ON COLUMN athlete_injuries.body_area IS
    'La zona di un infortunio nato da un dolore (V143), o null: il consiglio in palestra continua finche'' non guarisce.';
COMMENT ON COLUMN athlete_injuries.body_side IS 'Il lato della stessa zona, o null con lei.';
