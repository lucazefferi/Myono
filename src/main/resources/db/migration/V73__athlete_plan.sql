-- Chi paga e chi no.
--
-- I piani veri - quante domande, quante foto, quanto costa - non sono ancora decisi, e metterli qui
-- adesso vorrebbe dire una colonna per ogni ipotesi di prezzo. Quello che serve prima e' la
-- distinzione: "per ora separa solo utente con abbonamento / utente senza abbonamento, poi
-- decidiamo i piani".
--
-- Il default e' FREE e il vincolo tiene fuori tutto il resto. Nessuno scrive questa colonna in
-- automatico: i pagamenti in questa applicazione sono un segnaposto, quindi PAID si scrive a mano,
-- come si scrive a mano ACTIVE finche' la beta e' chiusa. Il giorno in cui c'e' un incasso vero
-- cambia chi scrive la colonna, non chi la legge.
--
-- Nessun dato personale qui dentro, come in ogni migrazione di questo progetto.
ALTER TABLE users
    ADD COLUMN plan VARCHAR(10) NOT NULL DEFAULT 'FREE';

ALTER TABLE users
    ADD CONSTRAINT chk_users_plan CHECK (plan IN ('FREE', 'PAID'));
