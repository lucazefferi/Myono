SET LOCAL lock_timeout = '5s';

-- V215__three_numbers_in_the_version.sql
--
-- Il numero della versione ha tre cifre (Luca, 07/11: «ora la versione è v18.9 portiamolo formato a es: v1.8.9»). Le righe che
-- ci sono si leggono come prima con i punti in mezzo: il numero prima del punto si divide in due (18 -> 1.8) e la cifra dopo il
-- punto diventa l'ultima (v18.9 -> v1.8.9). Da qui (ReleaseNumber): una versione piccola sale l'ultima cifra (v1.8.9 ->
-- v1.8.10), una grande quella in mezzo e azzera l'ultima (-> v1.9.0), una maggiore la prima e azzera le altre (-> v2.0.0).
--
-- Chi cancella da qui, e quando: nessuno, come per V202. Nessun atleta: niente user_id.
-- Una tabella di qualche decina di righe: l'aggiornamento e' immediato, e il lucchetto breve.
ALTER TABLE app_releases ADD COLUMN patch INTEGER;
UPDATE app_releases SET patch = minor, minor = major % 10, major = major / 10 WHERE major IS NOT NULL;
