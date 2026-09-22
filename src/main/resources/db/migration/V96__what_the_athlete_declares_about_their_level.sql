-- V96__what_the_athlete_declares_about_their_level.sql
--
-- Quattro colonne su user_disciplines: da quanto ti alleni, a che passo vai, e i due massimali.
--
-- CHIESTO COSI': "Chiedere livello atleta (passo km, km tot in media, numero di sedute a
-- settimana, da quanto ti alleni)(da quanto ti alleni, numero di giorni in palestra, massimale
-- squat e panca piana facoltativo)".
--
-- PERCHE' QUI E NON SUL PROFILO. Il livello non e' dell'atleta, e' dell'atleta IN UNA DISCIPLINA:
-- si puo' correre da dieci anni e aver messo mano a un bilanciere sei mesi fa, e un numero solo
-- per tutte e due direbbe una cosa falsa di entrambe. Stessa riga dei bersagli settimanali, che
-- sono l'altra meta' della stessa domanda.
--
-- E PERCHE' SERVIRANNO. I km a settimana dicono quanto ti alleni, non quanto vai forte:
-- cinquanta chilometri non dicono se li corri a 4:30 o a 6:30. Senza almeno una prestazione
-- dichiarata, un livello non si puo' stimare affatto - e' la ragione per cui questa migrazione
-- viene prima dei due anelli in cima alla home.
--
-- TUTTE E QUATTRO FACOLTATIVE, e non per prudenza: i massimali in particolare nessuno li sa a
-- memoria il giorno dell'iscrizione, e un campo obbligatorio che non si sa compilare e' una
-- procedura che si chiude. Un livello stimato su quello che c'e' e' meglio di nessun iscritto.
--
-- ADDITIVA. Quattro colonne nullable: ogni riga esistente resta valida e si comporta come prima.
--
-- NIENTE DATI PERSONALI QUI DENTRO.

ALTER TABLE user_disciplines
    ADD COLUMN years_training SMALLINT,
    ADD COLUMN typical_pace_s_km SMALLINT,
    ADD COLUMN best_squat_kg NUMERIC(5, 1),
    ADD COLUMN best_bench_kg NUMERIC(5, 1);

-- Larghi ma finiti, come ogni altro intervallo di questo schema: abbastanza per chiunque, stretti
-- abbastanza da prendere uno zero battuto di troppo.
ALTER TABLE user_disciplines
    ADD CONSTRAINT chk_user_disciplines_years
        CHECK (years_training IS NULL OR years_training BETWEEN 0 AND 80),
    -- Da 2:00 a 15:00 al chilometro: sotto c'e' il record del mondo, sopra si cammina.
    ADD CONSTRAINT chk_user_disciplines_pace
        CHECK (typical_pace_s_km IS NULL OR typical_pace_s_km BETWEEN 120 AND 900),
    ADD CONSTRAINT chk_user_disciplines_squat
        CHECK (best_squat_kg IS NULL OR best_squat_kg BETWEEN 0 AND 500),
    ADD CONSTRAINT chk_user_disciplines_bench
        CHECK (best_bench_kg IS NULL OR best_bench_kg BETWEEN 0 AND 400);

COMMENT ON COLUMN user_disciplines.typical_pace_s_km IS
    'Il passo che l''atleta dichiara di tenere, in secondi al chilometro. Secondi e non "5:30": un '
    'passo e'' un numero su cui si fanno confronti, e la forma con i due punti e'' soltanto come lo '
    'si scrive.';
