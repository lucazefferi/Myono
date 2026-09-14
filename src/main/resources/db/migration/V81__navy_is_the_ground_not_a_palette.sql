-- V81__navy_is_the_ground_not_a_palette.sql
--
-- La tavolozza 'navy' esce, un'ora dopo essere entrata con V80.
--
-- COSA E' SUCCESSO IN MEZZO: 'navy' era l'arancione su un fondo blu, l'unica tavolozza che si
-- portava dietro anche il fondo. Poi e' stato chiesto "tutti gli sfondi scuri rendili blu navy
-- scuro" - e a quel punto quella tavolozza era l'arancione con scritto sopra un fondo che ormai
-- avevano tutte. Un doppione, e i doppioni qui dentro non si tengono.
--
-- LE RIGHE CHE LA PORTAVANO DIVENTANO 'orange', che e' esattamente lo stesso accento: chi l'aveva
-- scelta vede la stessa identica pagina il giorno dopo. Senza questo aggiornamento resterebbe in
-- archivio un valore che l'applicazione non conosce piu', e l'atleta si ritroverebbe sul rosa
-- predefinito senza aver toccato niente.
--
-- IL VINCOLO TORNA STRETTO. Lasciarlo largo non farebbe danni oggi, e domani e' un valore ammesso
-- dal database che nessuna schermata puo' produrre: chi lo trova lo legge come una funzione da
-- ricollegare.
--
-- NIENTE DATI PERSONALI QUI DENTRO: si tocca una preferenza estetica, per id e senza leggere nulla.

UPDATE users
SET preferred_accent = 'orange'
WHERE preferred_accent = 'navy';

ALTER TABLE users
    DROP CONSTRAINT users_preferred_accent_known;

ALTER TABLE users
    ADD CONSTRAINT users_preferred_accent_known
        CHECK (preferred_accent IN ('pink', 'green', 'orange', 'tiffany', 'volt', 'ice', 'mono'));
