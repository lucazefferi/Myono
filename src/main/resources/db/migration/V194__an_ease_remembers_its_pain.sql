SET LOCAL lock_timeout = '5s';

-- V194__an_ease_remembers_its_pain.sql
--
-- Una seduta alleggerita per un dolore ricorda per quale (03/11): la zona e il lato.
--
-- CHIESTO COSI' (Luca, 03/11): «nel momento in cui nel check dei dolori io metto è passato o metto un dolore 1 o 2, lui
-- deve riportare quelle sedute al valore originale, cioè togliere l'abbassamento dei chilometri». V146 ricordava com'era
-- una seduta prima del primo alleggerimento, ma non perche' era stata alleggerita: un dolore, i DOMS del check-up o una
-- riorganizzazione chiesta al coach scrivevano la stessa riga. Senza la causa, «e' passato» non sapeva quali sedute
-- rimettere.
--
-- COME SI LEGGE: pain_area e pain_side sono il dolore che ha alleggerito la seduta (pain_reports.area e .side, che non
-- hanno un id stabile: «passato» cancella la riga, e un dolore che torna ne scrive una nuova). Nulli quando
-- l'alleggerimento non viene da un dolore: quelle sedute non tornano da sole. Quando il dolore scende a 1 o 2, o passa,
-- le sedute ancora da fare con il suo nome e ancora com'erano dopo (km_after, min_after) tornano a km_before e
-- min_before, e la riga se ne va (WeekRearrangementService.restoreAfterPain).
--
-- SENZA INDICE: la lettura parte dalle sedute dell'atleta (planned_sessions, per user_id) e unisce questa tabella sulla
-- chiave primaria; al piu' una riga per seduta alleggerita.
--
-- RETENTION: invariata, quella della seduta (ON DELETE CASCADE, V146): il reset e l'account la portano via con lei.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: due colonne vuote e i loro vincoli. Solo metadato: nessuna riga si
-- riscrive.

ALTER TABLE planned_session_eases
    ADD COLUMN pain_area VARCHAR(16),
    ADD COLUMN pain_side VARCHAR(5),
    ADD CONSTRAINT chk_planned_session_eases_pain_area CHECK (pain_area IN ('NECK', 'SHOULDER', 'CHEST', 'UPPER_BACK',
        'LOWER_BACK', 'BICEPS', 'TRICEPS', 'ELBOW', 'WRIST', 'CORE', 'HIP', 'GLUTES', 'QUADS', 'HAMSTRINGS', 'KNEE',
        'CALF', 'ANKLE_FOOT')),
    ADD CONSTRAINT chk_planned_session_eases_pain_side CHECK (pain_side IN ('LEFT', 'RIGHT', 'BOTH', 'NONE')),
    -- La zona e il lato vanno insieme: un dolore e' tutti e due.
    ADD CONSTRAINT chk_planned_session_eases_pain_whole CHECK ((pain_area IS NULL) = (pain_side IS NULL));

COMMENT ON COLUMN planned_session_eases.pain_area IS
    'La zona del dolore che ha alleggerito la seduta, o null (DOMS, riorganizzazione): passato o sceso a 1-2, la seduta torna com''era.';
COMMENT ON COLUMN planned_session_eases.pain_side IS 'Il lato di quel dolore; null insieme a pain_area.';
