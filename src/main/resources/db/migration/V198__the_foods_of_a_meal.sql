SET LOCAL lock_timeout = '5s';

-- V198__the_foods_of_a_meal.sql
--
-- Gli alimenti di un pasto, ognuno con le sue calorie e i suoi macro (03/11).
--
-- CHIESTO COSI' (Luca, 03/11): «nel dettaglio alimentazione deve mostrare un elenco puntato dei singoli alimenti che lui
-- ha stimato con il valore parziale di calorie e macronutrienti che ogni singolo alimento ha portato». La stima del pasto
-- (MealEstimateService) li chiede al modello nella stessa risposta del totale; il server li tiene solo se sommano al pasto
-- (MealEstimate.withItems: le calorie entro il 10%, e il totale del pasto diventa la loro somma). Il foglio «Correggi il
-- pasto» li mostra sopra a «Che cosa era».
--
-- COME SI SCRIVE: una correzione li sostituisce tutti (DELETE e INSERT, NutritionItemRepository.replace); un pasto
-- riusato copia quelli del pasto da cui prende le cifre. I pasti di prima di oggi non ne hanno, e il foglio non mostra
-- niente di nuovo. Cifre intere: l'elenco somma esattamente al totale che il foglio stampa sotto.
--
-- user_id: l'appartenenza sta dentro alla query (la lettura dei pasti di un giorno, user_id = ? AND entry_id IN ...), e
-- l'INSERT prende user_id dal pasto stesso, quindi un alimento non si appende al pasto di un altro atleta.
--
-- RETENTION: quella del pasto. ON DELETE CASCADE dal pasto (cancellato, corretto via DELETE) e dall'atleta; il reset lo
-- nomina prima di nutrition_entries (AccountResetRepository). Nell'export (scripts/export-athlete.sql) con i pasti.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una tabella vuota.

CREATE TABLE nutrition_entry_items (
    id          UUID PRIMARY KEY,
    entry_id    UUID NOT NULL REFERENCES nutrition_entries(id) ON DELETE CASCADE,
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    position    SMALLINT NOT NULL,
    -- TextLimits.DIET_FOOD e DIET_AMOUNT: il server li taglia prima di scriverli.
    name        VARCHAR(120) NOT NULL,
    quantity    VARCHAR(40),
    kcal        INTEGER NOT NULL,
    carbs_g     INTEGER NOT NULL,
    protein_g   INTEGER NOT NULL,
    fat_g       INTEGER NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),

    -- I tetti del pasto (V13, MealEstimate.MAX_KCAL e MAX_MACRO_G), e al piu' quindici alimenti (MealEstimate.MAX_ITEMS).
    CONSTRAINT chk_nutrition_entry_items_position CHECK (position BETWEEN 0 AND 14),
    CONSTRAINT chk_nutrition_entry_items_kcal CHECK (kcal BETWEEN 0 AND 10000),
    CONSTRAINT chk_nutrition_entry_items_carbs CHECK (carbs_g BETWEEN 0 AND 2000),
    CONSTRAINT chk_nutrition_entry_items_protein CHECK (protein_g BETWEEN 0 AND 2000),
    CONSTRAINT chk_nutrition_entry_items_fat CHECK (fat_g BETWEEN 0 AND 2000)
);

-- Un alimento per posto in un pasto; ed e' l'indice della chiave esterna verso il pasto (EveryForeignKeyIsIndexedTest).
CREATE UNIQUE INDEX idx_nutrition_entry_items_entry ON nutrition_entry_items (entry_id, position);
-- La lettura della pagina: gli alimenti dei pasti del giorno di un atleta, in una query.
CREATE INDEX idx_nutrition_entry_items_user ON nutrition_entry_items (user_id, entry_id);

-- Ogni riga dice quando e' cambiata, con il trigger di tutte (V104, EveryTableSaysWhenTest).
CREATE TRIGGER trg_nutrition_entry_items_updated_at BEFORE UPDATE ON nutrition_entry_items
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

COMMENT ON TABLE nutrition_entry_items IS
    'Gli alimenti di un pasto stimato, con le loro cifre: sommano al totale del pasto. Si sostituiscono con la correzione.';
COMMENT ON COLUMN nutrition_entry_items.quantity IS 'Quanto, come lo ha detto la stima («250 g»); null se non lo ha detto.';
