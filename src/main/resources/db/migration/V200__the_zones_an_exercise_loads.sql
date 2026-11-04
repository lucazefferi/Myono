SET LOCAL lock_timeout = '5s';

-- V200__the_zones_an_exercise_loads.sql
--
-- Le zone del corpo che carica un esercizio scritto con un nome libero (04/11).
--
-- CHIESTO COSI' (Luca, 03/11): con un dolore il coach rispondeva «Forza, giovedi' 05/11: non so cosa carica» su una sua
-- scheda di dieci esercizi, e «Dovrebbe leggere la scheda e capire cosa tocca, analizza». La lettura del nome (V107,
-- muscle_load) dice solo «gambe pesanti», «gambe leggere», «busto», «core», «condizionamento», «altro», e con un dolore al
-- gomito o alla spalla «busto» non distingue una panca da un curl: un esercizio solo letto cosi' faceva la scheda «non so».
--
-- COSA: training_plan_exercises.loaded_zones, i nomi di BodyArea (l'elenco chiuso di V143) separati da virgole, letti per
-- read_name insieme a muscle_load (ExerciseReader). NULL vuol dire «non ancora lette», e il lettore le chiede una volta
-- per esercizio: per gli esercizi gia' letti prima di questa migrazione e' il segno che manca la rilettura (la query
-- toRead). Vuoto vuol dire «lette, e il modello non le ha sapute dire»: non si richiedono a ogni pagina. Un esercizio
-- collegato al catalogo non ne ha bisogno, le zone le dice il catalogo.
--
-- Il CHECK e' la copia dal lato del database dell'elenco chiuso, come per muscle_load: una voce che non e' una zona non si
-- scrive.
--
-- RETENTION: sta sull'esercizio della scheda, e se ne va con lui. Nessun lavoro nuovo.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna vuota.

ALTER TABLE training_plan_exercises ADD COLUMN loaded_zones VARCHAR(200);

ALTER TABLE training_plan_exercises ADD CONSTRAINT chk_training_plan_exercises_loaded_zones
    CHECK (loaded_zones IS NULL OR loaded_zones ~ '^((NECK|SHOULDER|CHEST|UPPER_BACK|LOWER_BACK|BICEPS|TRICEPS|ELBOW|WRIST|CORE|HIP|GLUTES|QUADS|HAMSTRINGS|KNEE|CALF|ANKLE_FOOT)(,(NECK|SHOULDER|CHEST|UPPER_BACK|LOWER_BACK|BICEPS|TRICEPS|ELBOW|WRIST|CORE|HIP|GLUTES|QUADS|HAMSTRINGS|KNEE|CALF|ANKLE_FOOT))*)?$');

COMMENT ON COLUMN training_plan_exercises.loaded_zones IS
    'Le zone (BodyArea) che carica, lette per read_name. NULL: non ancora lette; vuoto: lette, non si sa.';
