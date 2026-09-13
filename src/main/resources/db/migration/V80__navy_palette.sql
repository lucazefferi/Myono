-- V80__navy_palette.sql
--
-- Una tavolozza in piu': l'arancione su un fondo blu navy scuro.
--
-- CHIESTA COSI': "voglio testare uno sfondo blu navy scuro con l'arancione".
--
-- E' l'unica che porta anche il fondo, e per questo si chiama con il colore della pagina invece che
-- con quello dell'accento: sceglierla non cambia la tinta dei numeri, cambia la stanza.
--
-- PERCHE' SERVE UNA MIGRAZIONE PER UN COLORE: la colonna ha un CHECK che elenca i valori ammessi, ed
-- e' quello che impedisce a un id scritto male di arrivare fino alla pagina. Un elenco chiuso va
-- riaperto ogni volta che si aggiunge un valore - e' il prezzo, ed e' il motivo per cui il vincolo
-- esiste.
--
-- NIENTE DATI PERSONALI QUI DENTRO: si allarga un elenco di valori ammessi, nessuna riga viene letta.

ALTER TABLE users
    DROP CONSTRAINT users_preferred_accent_known;

ALTER TABLE users
    ADD CONSTRAINT users_preferred_accent_known
        CHECK (preferred_accent IN ('pink', 'green', 'orange', 'tiffany', 'volt', 'ice', 'mono',
                                    'navy'));
