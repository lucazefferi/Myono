SET LOCAL lock_timeout = '5s';

-- Il livello di ogni disciplina, chiesto in «Cosa alleni» (31/10, Luca: «le informazioni più appropriate anche per gli
-- altri sport ... il tempo per Hyrox ... livello principiante intermedio e avanzato per CrossFit»). Nessun dato personale.
--
-- Il passo sui 100 m del nuoto, in secondi (da 0:40 a 10:00); il miglior tempo su Hyrox intero e su mezzo Hyrox, in
-- secondi (l'intero da 45 minuti a 4 ore, il mezzo da 20 minuti a 2 ore e mezza); il livello dichiarato di CrossFit e
-- OCR, uno di tre (SkillLevel). Tutti facoltativi: null vuol dire «non l'ha detto», come le altre colonne del livello.
--
-- Chi cancella: sono colonne di user_disciplines, e vanno via con la disciplina o con l'account.
ALTER TABLE user_disciplines
    ADD COLUMN pace_100m_s SMALLINT,
    ADD COLUMN hyrox_full_s INTEGER,
    ADD COLUMN hyrox_half_s INTEGER,
    ADD COLUMN skill_level VARCHAR(12),
    ADD CONSTRAINT chk_user_disciplines_pace_100m CHECK (pace_100m_s IS NULL OR pace_100m_s BETWEEN 40 AND 600),
    ADD CONSTRAINT chk_user_disciplines_hyrox_full CHECK (hyrox_full_s IS NULL OR hyrox_full_s BETWEEN 2700 AND 14400),
    ADD CONSTRAINT chk_user_disciplines_hyrox_half CHECK (hyrox_half_s IS NULL OR hyrox_half_s BETWEEN 1200 AND 9000),
    ADD CONSTRAINT chk_user_disciplines_skill CHECK (skill_level IS NULL
        OR skill_level IN ('BEGINNER', 'INTERMEDIATE', 'ADVANCED'));
