SET LOCAL lock_timeout = '5s';

-- V168__the_day_burned_from_the_phone.sql
--
-- Le calorie del giorno dal telefono (Luca, 20/10, con «Bruciate in allenamento» a 0 e Apple Salute collegato: «non importa
-- le calorie attive e basali consumate»). docs/DECISIONI.md 2026-10-20 (2).
--
-- health_daily_steps.active_kcal e basal_kcal: le calorie attive e quelle a riposo di un giorno solare, come le somma il
-- telefono (Apple Salute, Health Connect), fino al momento della lettura. Sulla riga dei passi e non in una tabella nuova:
-- sono letti insieme, per lo stesso giorno, dallo stesso telefono, sotto lo stesso consenso (il testo 3 le nomina), e
-- cosi' la cancellazione dei dati del telefono, il reset, l'account e la pulizia dopo dodici mesi le portano via con i
-- passi senza un passo in piu'. Null: il telefono non le ha mandate (un'app di prima, o un permesso negato), che non e'
-- zero.
--
-- Due colonne nullable senza default: su PostgreSQL l'aggiunta tocca solo il catalogo. I CHECK rileggono le righe una
-- volta, poche (sette giorni per atleta, al piu' dodici mesi).
--
-- CHI CANCELLA, E QUANDO: come i passi - «Elimina i dati importati», il reset, l'account (ON DELETE CASCADE), e la notte
-- quello che ha piu' di dodici mesi (HealthStepsService.purgeOld).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: due colonne vuote e due vincoli.

ALTER TABLE health_daily_steps ADD COLUMN active_kcal INTEGER;
ALTER TABLE health_daily_steps ADD COLUMN basal_kcal INTEGER;
ALTER TABLE health_daily_steps ADD CONSTRAINT chk_health_daily_steps_active_kcal
    CHECK (active_kcal IS NULL OR active_kcal BETWEEN 0 AND 20000);
ALTER TABLE health_daily_steps ADD CONSTRAINT chk_health_daily_steps_basal_kcal
    CHECK (basal_kcal IS NULL OR basal_kcal BETWEEN 0 AND 10000);
