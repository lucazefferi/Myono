SET LOCAL lock_timeout = '5s';

-- Da quanto si pratica ogni disciplina, chiesto in «Obiettivi» con una tendina (16/12, Luca: «appena iniziato, meno di un
-- anno, 1-2 anni, 2-4 anni, più di 5 anni», «cinque fasce, cinque livelli»): esordiente, principiante, amatore, avanzato,
-- esperto (Experience). Facoltativo: null vuol dire «non l'ha detto», e chi aveva scritto gli anni li tiene in
-- years_training, da cui la pagina ricava la fascia. Nessun dato personale.
--
-- Chi cancella: è una colonna di user_disciplines, e va via con la disciplina o con l'account.
ALTER TABLE user_disciplines
    ADD COLUMN experience VARCHAR(16),
    ADD CONSTRAINT chk_user_disciplines_experience CHECK (experience IS NULL
        OR experience IN ('JUST_STARTED', 'UNDER_A_YEAR', 'ONE_TO_TWO', 'TWO_TO_FOUR', 'OVER_FIVE'));
