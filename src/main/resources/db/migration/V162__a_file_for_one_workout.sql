SET LOCAL lock_timeout = '5s';

-- V162__a_file_for_one_workout.sql
--
-- Il «+» di un allenamento (Luca, 13/10: «Aggiungi un + per caricare i dati dell'allenamento [...] carica file fit [...]
-- associandoli a quell'allenamento così che il coach possa valutarli»). Un .FIT caricato da li' si unisce a quell'allenamento,
-- non a quello che l'orario sceglierebbe: un trail scritto a mano alle 18:33 e il suo orologio partito alle 17:43 non si
-- sarebbero mai trovati. docs/DECISIONI.md 2026-10-13 (9).
--
-- import_jobs.onto_activity_id: l'allenamento scelto, o nullo per un caricamento da /import come prima. Se l'allenamento se
-- ne va prima dell'import, il lavoro resta e fa come un caricamento qualunque (ON DELETE SET NULL).
--
-- Un indice per la chiave esterna (db/CLAUDE.md: una cancellazione di un allenamento cerca qui), parziale: la colonna e'
-- quasi sempre nulla.
--
-- CHI CANCELLA, E QUANDO: come il lavoro di import, che se ne va con l'account o con il reset; e la colonna si svuota da
-- sola quando l'allenamento si cancella.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna vuota.

ALTER TABLE import_jobs ADD COLUMN onto_activity_id UUID REFERENCES activities (id) ON DELETE SET NULL;

CREATE INDEX idx_import_jobs_onto_activity ON import_jobs (onto_activity_id) WHERE onto_activity_id IS NOT NULL;
