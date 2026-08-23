-- V54__disciplines_on_the_same_day.sql
-- Due discipline che l'atleta fa lo stesso giorno, e vuole che il coach le programmi insieme.
--
-- CHIESTO COSI': "io faccio palestra e poi sessione di camminata sempre nello stesso giorno, percio'
-- devo poterle unire in modo che la programmazione capisca che deve metterle nello stesso giorno".
-- Non e' una preferenza di questa settimana: e' come quella persona si allena, quindi sta accanto
-- alla disciplina e non nel modulo che chiede la settimana.
--
-- UNA COLONNA E NON UNA TABELLA DI COPPIE. L'abbinamento e' una freccia da una disciplina a un'altra
-- - "la camminata la faccio nel giorno della palestra" - ed e' quello che l'atleta dichiara: una
-- riga per disciplina, al massimo un compagno. Una tabella di coppie permetterebbe di dire la stessa
-- cosa due volte in due direzioni opposte, e sarebbe una contraddizione da riconciliare a ogni
-- lettura.
--
-- Nessuna chiave esterna: come "discipline", e' il nome di una costante di SportType, lo stesso
-- vocabolario che il resto dello schema usa gia'.
ALTER TABLE user_disciplines ADD COLUMN same_day_as VARCHAR(20);

-- Con se stessa non vuol dire niente, ed e' l'unico errore che il database puo' escludere da solo:
-- che punti a una disciplina non dichiarata lo decide l'applicazione, che al salvataggio lascia
-- cadere gli abbinamenti orfani.
ALTER TABLE user_disciplines ADD CONSTRAINT chk_user_disciplines_same_day
    CHECK (same_day_as IS NULL OR same_day_as <> discipline);

COMMENT ON COLUMN user_disciplines.same_day_as IS
    'Discipline the athlete does on the same day as this one, so the coach plans them together.';
