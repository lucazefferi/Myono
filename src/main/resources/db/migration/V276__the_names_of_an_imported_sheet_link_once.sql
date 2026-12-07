SET LOCAL lock_timeout = '5s';
-- Una scrittura su tutti gli esercizi delle schede e delle sedute: piu' dei 30 secondi di ogni connessione quando le tabelle
-- sono grandi, e una migrazione fallita e' un'applicazione che non parte.
SET LOCAL statement_timeout = '10min';

-- V276__the_names_of_an_imported_sheet_link_once.sql
--
-- I nomi della scheda «Ipertrofia» si collegano al catalogo, una volta, anche dove sono gia' salvati (07/12).
--
-- IL DIFETTO: Luca, con tre catture della seduta in corso: «Perché così tanti esercizi non hanno immagine?». Otto esercizi su
-- dieci erano nomi che il catalogo non riconosceva - «Flessioni del busto» per il crunch, «Flessioni delle braccia - presa a
-- martello» per il curl a martello - e un nome che il catalogo non riconosce e' un esercizio a se' (05/10), con il manubrio
-- al posto dell'immagine e il suo storico a parte.
--
-- COSA CAMBIA: sette di quei nomi sono sinonimi nel catalogo (esercizi.json), anche i due ambigui con la scelta di Luca: «Pec
-- fly» la pectoral machine, «Flessioni delle gambe» il leg curl sdraiato. Da qui in poi li collega CatalogLink quando si
-- scrivono; questa migrazione collega una volta quelli gia' salvati, come ha scelto Luca («Ricollega una volta»), contro la
-- regola del 05/10 per cui un nome libero gia' salvato non si ricollega da solo: solo questi sette, e solo stavolta.
--
-- Solo un nome libero: nessun id e nessun «da chi», cioe' mai scelto dalla lista ne' collegato per sinonimo. Il confronto e'
-- quello del catalogo (ExerciseCatalog.normalize: minuscole, tutto quello che non e' una lettera o una cifra diventa uno
-- spazio), quindi «Distensioni - panca inclinata» e «DISTENSIONI panca inclinata» sono la stessa chiave; i sette nomi non
-- hanno accenti, che normalize toglie e qui diventerebbero uno spazio. TheNamesOfAnImportedSheetLinkTest tiene la lista in
-- passo con i sinonimi del file.
--
-- Il nome resta com'e' scritto: e' la parola dell'atleta, e l'immagine e lo storico vengono dall'id. Le sedute gia' fatte si
-- collegano anche loro, sostituzioni comprese (la riga e' l'esercizio che ha preso il posto, V148): senza, i chili di prima e
-- quelli di adesso sarebbero due righe nei record.
--
-- Il catalogo ha i nomi dell'avvio di prima (lo riempie ExerciseCatalogLoader dopo Flyway): su un database nuovo e' vuoto, e
-- il collegamento a un esercizio che non c'e' non si fa (la chiave esterna lo rifiuterebbe).
--
-- SENZA DATI PERSONALI: nomi di esercizi del catalogo e i loro id. RETENTION: invariata, nessuna riga nuova.
WITH sheet (name_key, catalog_id) AS (VALUES
        ('flessioni del busto', 'Crunches'),
        ('distensioni panca inclinata', 'Barbell_Incline_Bench_Press_-_Medium_Grip'),
        ('pec fly', 'Butterfly'),
        ('split squat bulgaro', 'own_bulgarian_split_squat'),
        ('rematore a braccio singolo', 'One-Arm_Dumbbell_Row'),
        ('flessioni delle gambe', 'Lying_Leg_Curls'),
        ('flessioni delle braccia presa a martello', 'Hammer_Curls'))
UPDATE training_plan_exercises e
   SET catalog_id = s.catalog_id, catalog_linked_by = 'ALIAS'
  FROM sheet s, exercise_catalog c
 WHERE c.id = s.catalog_id
   AND c.retired = FALSE
   AND e.catalog_id IS NULL
   AND e.catalog_linked_by IS NULL
   AND btrim(regexp_replace(lower(e.name), '[^a-z0-9]+', ' ', 'g')) = s.name_key;

WITH sheet (name_key, catalog_id) AS (VALUES
        ('flessioni del busto', 'Crunches'),
        ('distensioni panca inclinata', 'Barbell_Incline_Bench_Press_-_Medium_Grip'),
        ('pec fly', 'Butterfly'),
        ('split squat bulgaro', 'own_bulgarian_split_squat'),
        ('rematore a braccio singolo', 'One-Arm_Dumbbell_Row'),
        ('flessioni delle gambe', 'Lying_Leg_Curls'),
        ('flessioni delle braccia presa a martello', 'Hammer_Curls'))
UPDATE workout_exercise_notes n
   SET catalog_id = s.catalog_id
  FROM sheet s, exercise_catalog c
 WHERE c.id = s.catalog_id
   AND c.retired = FALSE
   AND n.catalog_id IS NULL
   AND btrim(regexp_replace(lower(n.exercise_name), '[^a-z0-9]+', ' ', 'g')) = s.name_key;
