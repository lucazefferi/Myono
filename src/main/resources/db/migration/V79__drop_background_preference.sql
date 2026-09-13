-- V79__drop_background_preference.sql
--
-- Via la preferenza sull'intensita' dello sfondo disegnato.
--
-- CHIESTO COSI': "togli la texture di fondo, abbiamo tolto il comando pieno attenuato e spento".
--
-- LA STORIA IN TRE PASSI, perche' spiega perche' si arriva a cancellare una colonna. V39 l'aveva
-- aggiunta con i suoi tre valori e il suo CHECK, per l'illustrazione vettoriale che stava dietro
-- alle pagine. V67 ha messo tutti su 'off' quando il disegno e' uscito in attesa di uno nuovo, e i
-- tre bottoni sono spariti dal selettore dei colori - ma l'impianto e' rimasto in piedi apposta,
-- "che e' esattamente quello che serve quando l'immagine arriva". Adesso e' uscito anche il disegno:
-- la colonna non ha piu' ne' un lettore ne' uno scrittore.
--
-- UNA COLONNA CHE NESSUNO LEGGE NON E' NEUTRA: assomiglia a un dato. Chi arriva dopo la trova, la
-- mappa, la mette in un modulo - e ricostruisce una funzione che non c'e'. Toglierla e' l'unico modo
-- di dire che non c'e'.
--
-- NIENTE DATI PERSONALI QUI DENTRO: si cancella una preferenza estetica, e nessun valore viene
-- letto o copiato altrove.

ALTER TABLE users
    DROP CONSTRAINT IF EXISTS users_preferred_background_known;

ALTER TABLE users
    DROP COLUMN IF EXISTS preferred_background;
