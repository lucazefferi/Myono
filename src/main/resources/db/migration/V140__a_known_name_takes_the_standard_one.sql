SET LOCAL lock_timeout = '5s';
-- Una scrittura su tutti gli esercizi delle schede collegati per sinonimo: piu' dei 30 secondi di ogni connessione
-- quando la tabella e' grande, e una migrazione fallita e' un'applicazione che non parte.
SET LOCAL statement_timeout = '10min';

-- Un nome che il catalogo riconosce prende il nome standard (05/10). Luca: «se metto panca piana ma abbiamo Panca
-- Piana deve diventare nome standard», e «i nomi devono essere case insensitive». Da qui in poi lo fa CatalogLink a
-- ogni nome scritto; questa migrazione lo fa una volta per quelli gia' salvati, come ha deciso Luca lo stesso giorno
-- («si', una volta sola»). V139 diceva che il collegamento non riscrive mai il nome: era la regola di prima.
--
-- Solo gli esercizi delle schede collegati per sinonimo (ALIAS): «panca piana» diventa «Panca piana con
-- bilanciere». Non quelli scelti dalla lista (CHOICE), che hanno gia' un nome del catalogo; non quelli che l'atleta ha
-- collegato o scollegato da se' (ATHLETE), che tengono il nome suo; non i nomi liberi, che restano esercizi a se'.
-- Non le sedute gia' fatte: dicono cosa si e' allenato quel giorno, con il nome di quel giorno.
--
-- Il nome nella lingua salvata dell'atleta, la stessa che usano i lavori senza una pagina davanti (AthleteLanguage).
-- La lettura dei muscoli fatta per il nome di prima resta: e' lo stesso esercizio (TrainingPlanExercise.standardize),
-- e rileggerlo poteva costare una chiamata al modello. Nel SET le colonne a destra sono quelle di prima.
--
-- Chi cancella da qui: nessuno, niente cresce - un nome riscritto su righe che c'erano gia'. Il catalogo ha i nomi
-- dell'avvio di prima (lo riempie ExerciseCatalogLoader dopo Flyway): su un database nuovo e' vuoto, e qui non
-- succede niente.
UPDATE training_plan_exercises e
   SET name = CASE WHEN u.preferred_language = 'en' THEN c.name_en ELSE c.name_it END,
       read_name = CASE WHEN lower(e.read_name) = lower(e.name)
                        THEN CASE WHEN u.preferred_language = 'en' THEN c.name_en ELSE c.name_it END
                        ELSE e.read_name END
  FROM training_plans p, users u, exercise_catalog c
 WHERE p.id = e.plan_id
   AND u.id = p.user_id
   AND c.id = e.catalog_id
   AND c.retired = FALSE
   AND e.catalog_linked_by = 'ALIAS'
   AND e.name <> CASE WHEN u.preferred_language = 'en' THEN c.name_en ELSE c.name_it END;
