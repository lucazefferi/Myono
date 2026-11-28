SET LOCAL lock_timeout = '5s';

-- La disciplina che l'app non ha, scritta nell'ingresso (28/11, Davide: «La tua disciplina non è tra queste? Inseriscila
-- qui ... il coach deve già registrare che fa quella disciplina»). Una riga di user_disciplines con discipline = 'OTHER' e
-- il nome scritto qui, come il sport_name di una seduta «Altro» (V222): al più 40 caratteri (TextLimits.OTHER_SPORT_NAME),
-- solo su quella riga. Nessun dato personale.
--
-- Chi cancella: è una colonna di user_disciplines, e va via con la disciplina o con l'account.
ALTER TABLE user_disciplines
    ADD COLUMN sport_name VARCHAR(40),
    ADD CONSTRAINT chk_user_disciplines_sport_name CHECK (sport_name IS NULL
        OR (discipline = 'OTHER' AND char_length(btrim(sport_name)) BETWEEN 1 AND 40));

COMMENT ON COLUMN user_disciplines.sport_name IS
    'Il nome della disciplina che l''app non ha, scritto dall''atleta; solo sulla riga OTHER.';
