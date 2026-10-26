SET LOCAL lock_timeout = '5s';

-- V178__the_recovery_goes_back_into_the_set.sql
--
-- Il blocco Recupero non si sceglie piu' (Luca, 26/10: «Forse è meglio eliminare totalmente il blocco recupero e lasciare
-- l'importazione del recupero nel blocco dei lavori. Però durante l'esecuzione deve suddividere correttamente esecuzione
-- del lavoro, blocco recupero e via così»): il recupero e' la colonna «Rec» delle serie, e le ripetute dal vivo lo fanno
-- dopo ogni serie, come gia' facevano. docs/DECISIONI.md 2026-10-26 (9).
--
-- I blocchi Recupero che una scheda ha gia' tornano nel blocco prima di loro, quando si puo' senza inventare niente: un
-- Recupero di UNA serie A TEMPO, entro l'ora (il CHECK di recovery_s), subito dopo un blocco che non e' un recupero e la
-- cui ultima serie non ha gia' un recupero. Allora i suoi secondi diventano il recupero di quell'ultima serie, il suo modo
-- (camminata, corsa lenta, da fermo) quello del blocco se non ne aveva uno, e il blocco Recupero se ne va con le sue serie.
--
-- GLI ALTRI RESTANO COME SONO: un recupero a distanza («200 m di corsa lenta») non e' un numero di secondi, uno di piu'
-- serie non dice a quale serie del blocco prima va, e il primo blocco della scheda non ha un blocco prima. La pagina li
-- mostra ancora come Recupero (TrainingPlanBlock.Kind), e l'atleta li cambia lui.
--
-- Poi le posizioni dei blocchi si rinumerano da 1, senza buchi, su ogni scheda.
--
-- workout_blocks.recovery_mode: come si recupera, copiato dalla scheda a «Esegui» come il resto del piano del blocco, cosi'
-- il tracker lo dice accanto al recupero («recupero 1:30 · camminata»): Hyrox e CrossFit si eseguono con il tracker, e
-- il modo che la scheda dice dal 26/10 («Il recupero si deve sempre poter selezionare se camminata jogging o fermo per le
-- attività di corsa/hyrox/crossfit») non arrivava. Nullo per i blocchi di prima: non lo dicevano. Una colonna senza
-- default, solo catalogo; il CHECK rilegge righe tutte nulle.
--
-- CHI CANCELLA, E QUANDO: niente di nuovo. Le righe tolte sono blocchi riportati nella serie prima; la colonna nuova va
-- con il blocco della seduta, e la seduta con l'account e il reset (ON DELETE CASCADE).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: righe che ci sono, spostate fra blocchi della stessa scheda, e una colonna
-- vuota.

ALTER TABLE workout_blocks ADD COLUMN recovery_mode VARCHAR(8);
ALTER TABLE workout_blocks ADD CONSTRAINT chk_workout_blocks_recovery_mode
    CHECK (recovery_mode IS NULL OR recovery_mode IN ('STANDING', 'WALKING', 'JOGGING'));

DO $$
DECLARE
    rest       RECORD;
    seconds    INTEGER;
    previous   RECORD;
    last_set   RECORD;
BEGIN
    FOR rest IN SELECT * FROM training_plan_blocks WHERE kind = 'RECOVERY' ORDER BY plan_id, position LOOP
        IF (SELECT count(*) FROM training_plan_block_sets WHERE block_id = rest.id) <> 1 THEN
            CONTINUE;
        END IF;
        SELECT duration_s INTO seconds FROM training_plan_block_sets WHERE block_id = rest.id;
        IF seconds IS NULL OR seconds > 3600 THEN
            CONTINUE;
        END IF;
        SELECT * INTO previous FROM training_plan_blocks
         WHERE plan_id = rest.plan_id AND position < rest.position ORDER BY position DESC LIMIT 1;
        IF NOT FOUND OR previous.kind = 'RECOVERY' THEN
            CONTINUE;
        END IF;
        SELECT * INTO last_set FROM training_plan_block_sets WHERE block_id = previous.id ORDER BY position DESC LIMIT 1;
        IF NOT FOUND OR last_set.recovery_s IS NOT NULL THEN
            CONTINUE;
        END IF;
        UPDATE training_plan_block_sets SET recovery_s = seconds WHERE id = last_set.id;
        UPDATE training_plan_blocks SET recovery_mode = COALESCE(recovery_mode, rest.recovery_mode) WHERE id = previous.id;
        DELETE FROM training_plan_blocks WHERE id = rest.id;
    END LOOP;
END $$;

UPDATE training_plan_blocks b SET position = numbered.n
  FROM (SELECT id, row_number() OVER (PARTITION BY plan_id ORDER BY position, id) AS n FROM training_plan_blocks) numbered
 WHERE b.id = numbered.id AND b.position <> numbered.n;
