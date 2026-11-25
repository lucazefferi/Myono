SET LOCAL lock_timeout = '5s';

-- Dove si allena l'atleta, nel profilo (25/11, Luca: «Aggiungi le domande dove si allena l'atleta al profilo adesso»;
-- DECISIONI 2026-11-25 (7)). Da qui il piano sceglie gli allenamenti di Hyrox e di CrossFit che vi si fanno, e a chi
-- non ha la palestra completa dà quelli di Hyrox al posto delle stazioni che mancano (CatalogSessions.Where). Prima il
-- luogo lo chiedeva solo la creazione delle schede di palestra, per quella scheda, e non restava da nessuna parte.
--
-- I quattro valori sono quelli di GymPlace, scritti come il nome: la palestra completa, quella piccola, casa con i
-- manubri, il corpo libero. Null: non l'ha detto, e il piano sceglie come per la palestra completa, come prima.
--
-- Chi cancella da qui: niente cresce - una colonna sulla riga dell'atleta, che se ne va con l'account. Nullabile,
-- nessun riempimento; l'applicazione di prima non la conosce e non la scrive.
ALTER TABLE users ADD COLUMN training_place VARCHAR(16);
ALTER TABLE users ADD CONSTRAINT chk_users_training_place
    CHECK (training_place IS NULL OR training_place IN ('FULL_GYM', 'BASIC_GYM', 'HOME_DUMBBELLS', 'BODYWEIGHT'));
