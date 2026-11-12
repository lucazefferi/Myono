SET LOCAL lock_timeout = '5s';

-- Gli esercizi che il catalogo aggiunge di suo (35: nordic curl, thruster, wall ball...) avevano un id che cominciava
-- con il nome che l'app portava fino al 09/11, «hybrx_». Luca, 12/11, dopo il cambio dei nomi interni: «Rinomina con un
-- nome che non contiene myono», «ovviamente mantieni il nome esercizio». Il prefisso nuovo e' «own_» (scelto da Luca: «i nostri», in inglese come gli altri id), che non dipende
-- da come si chiama l'app; il resto dell'id e i nomi non cambiano. docs/DECISIONI.md 2026-11-12 (2).
--
-- UN ID PUBBLICATO NON SPARISCE (V138): i 35 di prima restano nella tabella e nel file, segnati retired, e accanto
-- nascono i 35 nuovi. Qui si spostano le righe degli atleti che li citano, cosi' lo storico di un esercizio resta uno.
--
-- PERCHE' LE RIGHE NUOVE NASCONO QUI E NON DAL FILE: il caricamento del catalogo (ExerciseCatalogLoader) gira dopo
-- Flyway, e le due UPDATE qui sotto hanno una chiave esterna verso exercise_catalog. I nomi si copiano dalla riga di
-- prima; il caricamento poi li riallinea al file, e ritira le righe di prima anche lui.
--
-- DURANTE IL RILASCIO l'istanza di prima serve ancora le pagine per circa un minuto, e conosce solo gli id di prima:
-- puo' scriverne ancora (le righe di prima restano, quindi la chiave esterna regge), e una riga gia' spostata la
-- legge senza zone e senza foto fino a che non si spegne. Le righe scritte in quel minuto con l'id di prima le
-- sposta la migrazione dopo questa (docs/lavoro/DA-FARE.md §90); fino ad allora il codice le legge lo stesso,
-- perche' un esercizio ritirato si trova ancora per id.
--
-- QUANTO PESA: le due UPDATE toccano solo le righe con uno di 35 id, trovate dai due indici parziali su catalog_id
-- (V139). L'ordine non conta per i vincoli: catalog_linked_by non cambia, e nessuna riga puo' avere gia' un id nuovo.
INSERT INTO exercise_catalog (id, name_it, name_en, retired)
SELECT 'own_' || substr(id, 7), name_it, name_en, FALSE
  FROM exercise_catalog
 WHERE id LIKE 'hybrx\_%'
ON CONFLICT (id) DO NOTHING;

UPDATE training_plan_exercises
   SET catalog_id = 'own_' || substr(catalog_id, 7)
 WHERE catalog_id LIKE 'hybrx\_%';

UPDATE workout_exercise_notes
   SET catalog_id = 'own_' || substr(catalog_id, 7)
 WHERE catalog_id LIKE 'hybrx\_%';

UPDATE exercise_catalog
   SET retired = TRUE
 WHERE id LIKE 'hybrx\_%'
   AND NOT retired;
