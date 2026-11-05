SET LOCAL lock_timeout = '5s';

-- V204__the_athlete_approves_alike_days.sql
--
-- «Due attività uguali di fila» ha una terza risposta, «Quando approvo io» (Luca, 05/11, sul modulo «Nuovo piano»: «Aggiungi
-- qua un bottone "quando approvo io"»). Vale «Mai» (alike_days_apart vero) e in più chiede: quando tenerle separate farebbe
-- saltare una seduta, l'anteprima di «Riorganizza» domanda se possono stare di fila, come per due sedute nello stesso giorno.
-- Falso per tutti quelli che ci sono: nessuna risposta di prima cambia significato.
--
-- Una colonna con un valore costante: PostgreSQL la aggiunge senza riscrivere la tabella degli utenti.
-- Chi cancella da qui, e quando: va con la riga dell'account, come le altre scelte della settimana.
ALTER TABLE users ADD COLUMN alike_asks BOOLEAN NOT NULL DEFAULT false;
