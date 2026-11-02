SET LOCAL lock_timeout = '5s';

-- Quando l'atleta ha toccato l'avviso «Imposta il tuo piano» della home (Luca, 02/11). Nessun dato personale.
--
-- Luca: «quando l'utente lo tocca sparisce, anche se l'utente non crea un piano di allenamento. Se l'utente continua a non
-- aver creato il piano di allenamento, dopo 7 giorni esatti da quando lui l'ha toccato, glielo fai riapparire». Quindi un
-- istante, non un sì/no: null vuol dire mai toccato, e la carta si vede a chi non ha un piano aperto; con un istante torna
-- quando ne sono passati sette giorni (PlanNudge.COMES_BACK_AFTER). Un tocco nuovo lo riscrive.
--
-- Nullabile e senza default: istantanea anche su una tabella piena, e gli atleti di prima partono da «mai toccato».
--
-- Chi cancella: è una colonna di users, e va via con l'account. Il reset dei dati la lascia, come le altre preferenze della
-- riga: non è un dato registrato, e al più tiene la carta nascosta fino ai sette giorni.
ALTER TABLE users ADD COLUMN plan_nudge_tapped_at TIMESTAMPTZ;
