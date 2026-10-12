SET LOCAL lock_timeout = '5s';

-- V160__a_repeat_measured_by_the_phone.sql
--
-- Le ripetute dal vivo (lotto 2 dei moduli in esecuzione, 12/10): un'attivita' di corsa o di trail a blocchi si esegue con il
-- GPS del telefono, e «Salva allenamento» scrive la seduta con i blocchi della scheda e, per ogni serie, il tempo, i metri e
-- il recupero misurati sul telefono. docs/prodotto/ALLENAMENTI-IN-ESECUZIONE.md, docs/DECISIONI.md 2026-10-12 (3).
--
-- workout_block_reps.from_phone: vero quando i numeri della ripetuta li ha misurati il telefono. I giri dell'orologio
-- riempiono solo quello che e' vuoto (WorkoutBlockRep.fillFromLap: «i tempi scritti restano»), e una ripetuta misurata dal
-- telefono non e' vuota: senza questo segno un orologio che si unisce dopo non avrebbe mai dato i suoi tempi, che sono
-- misurati meglio. Con il segno l'orologio vince sul telefono, come vince su ogni numero di una seduta dell'app
-- (DuplicateWorkoutMerge), e il segno si toglie quando l'orologio ha dato il suo tempo. Quello scritto a mano resta.
--
-- Un booleano con il suo default: su PostgreSQL l'aggiunta tocca solo il catalogo, la tabella non si riscrive. Le righe
-- di prima sono tutte false, ed e' vero: prima il telefono non misurava le ripetute.
--
-- CHI CANCELLA, E QUANDO: come la ripetuta, con la seduta (ON DELETE CASCADE, V154), quindi con l'account, il reset o la sua X.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una colonna vuota.

ALTER TABLE workout_block_reps ADD COLUMN from_phone BOOLEAN NOT NULL DEFAULT false;
