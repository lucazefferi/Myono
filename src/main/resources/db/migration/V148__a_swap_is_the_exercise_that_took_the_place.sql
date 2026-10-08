SET LOCAL lock_timeout = '5s';

-- V148__a_swap_is_the_exercise_that_took_the_place.sql
--
-- Un esercizio messo al posto di un altro per oggi e' l'esercizio che ha preso il posto (08/10).
--
-- IL DIFETTO: una riga di seduta sostituita (replaced_from) teneva l'id del catalogo dell'esercizio di PRIMA e contava per il
-- proprio nome. Un sostituto scelto dal catalogo, e poi rifatto con il suo id, non ritrovava niente: i chili del goblet squat
-- fatti al posto dello squat non comparivano fra quelli del goblet squat. Luca, 08/10: «deve metterlo a storico e tenerlo a
-- memoria se in futuro l'utente lo rifacesse, ma non deve considerarlo nello storico e nel trend dell'esercizio sostituito».
--
-- COSA CAMBIA: da oggi il codice scrive sulla riga il catalog_id del sostituto (o NULL se e' scritto a mano), e lo storico non
-- guarda piu' replaced_from. Le righe gia' scritte con il vecchio criterio - solo gli alleggerimenti delle gambe pesanti
-- (06/10) - portano ancora l'id dell'esercizio di prima: si azzera, e contano per il loro nome come prima, senza finire
-- nello storico di quello che hanno sostituito.
--
-- SENZA DATI PERSONALI: una colonna, nessun valore scritto. Gira una volta sola, prima di ogni sostituzione nuova.
-- RETENTION: invariata (la seduta, ON DELETE CASCADE).
UPDATE workout_exercise_notes
   SET catalog_id = NULL
 WHERE replaced_from IS NOT NULL
   AND catalog_id IS NOT NULL;
