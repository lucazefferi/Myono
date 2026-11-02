SET LOCAL lock_timeout = '5s';

-- V193__the_cards_of_a_plan.sql
--
-- Le schede di palestra dell'atleta dentro un piano scritto da Hybrx: quali, e in che ordine.
--
-- CHIESTO COSI' (Luca, 02/11): «se l'utente crea un piano di allenamento per la palestra e ha già le sue schede di
-- palestra, deve chiedergli se vuole creare delle nuove schede o se vuole usare le schede che ha già presenti salvate».
-- docs/lavoro/DA-FARE.md §65, passo 3. Il piano (macro_cycles) resta quello del generatore; queste righe dicono quali
-- schede prendono il posto delle sue sedute di palestra. Le sedute scritte nel calendario portano la scheda in
-- planned_sessions.plan_id, come quelle di un piano di schede (V150).
--
-- position: l'ordine in cui l'atleta le ha spuntate, da 0. Quando sono piu' delle palestre a settimana le schede ruotano
-- (settimana A, settimana B: PlanBookService ne accetta al piu' il doppio), e la settimana A prende le prime.
--
-- hybrx_wrote: vero per una scheda che Hybrx ha scritto per questo piano («Nuove, me le scrive Hybrx», o quelle che
-- mancano: il passo 4). La pagina del piano la dice «Scritta da Hybrx». Falso per quelle dell'atleta.
--
-- Le chiavi esterne composte (user_id, id) di macro_cycles (V150) e di training_plans (V149): una riga porta l'atleta del
-- suo piano e della sua scheda, e il database rifiuta la scheda di un altro.
--
-- CHI CANCELLA, E QUANDO: nessuna pulizia. Le righe sono il piano, e vanno via con lui (ON DELETE CASCADE), con la scheda
-- (CASCADE: una scheda si elimina solo quando nessun piano aperto la usa, lo controlla TrainingPlanService.delete con
-- MacroCycleDayRepository.usedByAnOpenPlan, che da qui guarda anche questa tabella), con il reset e con l'account. Al piu'
-- quattordici per piano (il doppio di sette palestre a settimana).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una tabella vuota e i suoi vincoli.

CREATE TABLE macro_cycle_cards (
    id          UUID PRIMARY KEY,
    user_id     UUID NOT NULL,
    cycle_id    UUID NOT NULL,
    plan_id     UUID NOT NULL,
    position    SMALLINT NOT NULL,
    hybrx_wrote BOOLEAN NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_macro_cycle_cards_cycle
        FOREIGN KEY (user_id, cycle_id) REFERENCES macro_cycles(user_id, id) ON DELETE CASCADE,
    CONSTRAINT fk_macro_cycle_cards_plan
        FOREIGN KEY (user_id, plan_id) REFERENCES training_plans(user_id, id) ON DELETE CASCADE,
    CONSTRAINT chk_macro_cycle_cards_position CHECK (position BETWEEN 0 AND 13),
    -- La stessa scheda due volte nello stesso piano non e' una rotazione: e' un doppio tocco.
    CONSTRAINT uq_macro_cycle_cards_plan_once UNIQUE (cycle_id, plan_id)
);

-- Le chiavi esterne hanno il loro indice, e partono da user_id: il piano legge le sue schede, la scheda chi la usa.
CREATE INDEX idx_macro_cycle_cards_owner ON macro_cycle_cards (user_id, cycle_id, position);
CREATE INDEX idx_macro_cycle_cards_plan ON macro_cycle_cards (user_id, plan_id);

CREATE TRIGGER trg_macro_cycle_cards_updated_at BEFORE UPDATE ON macro_cycle_cards
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
