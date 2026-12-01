SET LOCAL lock_timeout = '5s';

-- Il bilancio di ogni giorno: l'obiettivo di calorie e le attive di quel giorno (01/12, Luca: «Fai il grafico storico,
-- deficit e surplus e tieni i dati che servono di conseguenza a partire da oggi»; docs/DECISIONI.md 2026-12-01 (17)).
--
-- Perché una tabella: il grafico «Deficit e surplus» dello storico mette le calorie effettive di un giorno (le assunte meno
-- le attive) contro l'obiettivo di quel giorno, e nessuna tabella teneva gli altri due numeri. L'obiettivo si calcola dal
-- profilo di adesso (o è quello scelto adesso dall'atleta), le attive si contano solo per oggi: ricostruiti dopo, i giorni
-- prima di un cambio direbbero il falso. Le assunte no: si sommano dai pasti (nutrition_entries), come sempre.
--
-- Una riga per atleta e giorno alimentare (dalle 04:00, AthleteClock.dayOfEatingAt), scritta da NutritionDayBalances.record
-- ogni volta che la carta del cibo si disegna - la home, «Alimentazione», e la carta che torna dopo un pasto - e solo se un
-- numero è cambiato. Un giorno con dei pasti ha quindi la sua riga: un pasto si registra dalla carta, che si ridisegna.
--
-- Chi cancella da qui: nessun lavoro notturno, di proposito. È la storia dell'atleta, come i pasti da cui viene: resta finché
-- resta l'account (ON DELETE CASCADE), se ne va con «Ricomincia da zero» insieme ai pasti, ed esce nell'export.
CREATE TABLE nutrition_day_balances (
    user_id      uuid NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    day          date NOT NULL,
    target_kcal  integer CHECK (target_kcal IS NULL OR target_kcal BETWEEN 0 AND 20000),
    active_kcal  integer NOT NULL DEFAULT 0 CHECK (active_kcal BETWEEN 0 AND 30000),
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, day)
);

CREATE TRIGGER trg_nutrition_day_balances_updated_at BEFORE UPDATE ON nutrition_day_balances
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
