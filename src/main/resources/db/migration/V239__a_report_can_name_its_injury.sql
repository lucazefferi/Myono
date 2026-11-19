SET LOCAL lock_timeout = '5s';

-- Un referto può dire a quale infortunio appartiene (20/11, Luca: «Collega referto a infortunio»): la risonanza del ginocchio
-- dell'infortunio «Menisco destro». Un collegamento facoltativo, scelto dall'atleta nel foglio del referto, che il coach legge
-- insieme al referto. Se l'infortunio si elimina il referto resta, senza collegamento (ON DELETE SET NULL): il referto è la
-- storia clinica, l'infortunio è un'etichetta. L'infortunio deve essere dell'atleta: lo controlla la query che scrive.
ALTER TABLE medical_reports ADD COLUMN injury_id UUID REFERENCES athlete_injuries(id) ON DELETE SET NULL;

CREATE INDEX idx_medical_reports_injury ON medical_reports (injury_id) WHERE injury_id IS NOT NULL;
