SET LOCAL lock_timeout = '5s';

-- «Non carica le gambe» non esiste più (Davide, 20/11: «non serve correggere la lettura, deve proporla sempre e nel tempo le
-- condizioni cambiano, non si può a priori impostarla sempre senza riduzioni, elimina dal codice quella logica»). Le voci di
-- scheda su cui l'atleta l'aveva detto hanno il carico forzato a OTHER e il segno load_set_by_athlete: tornano da leggere, come
-- un esercizio appena scritto, e la lettura di prima di una corsa dura le riguarda di nuovo.
--
-- Solo i dati: la colonna load_set_by_athlete non si toglie qui. Il codice di prima la legge ancora e serve le pagine durante
-- l'avvio (src/main/resources/db/CLAUDE.md): il DROP COLUMN è nel rilascio dopo questo.
-- Istantanea; nessun dato personale.
UPDATE training_plan_exercises
   SET muscle_load = NULL, read_name = NULL, lighter_alternative = NULL, loaded_zones = NULL, load_set_by_athlete = FALSE
 WHERE load_set_by_athlete;
