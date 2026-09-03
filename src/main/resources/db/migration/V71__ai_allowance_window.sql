-- V71__ai_allowance_window.sql
-- La finestra dell'allowance AI: da quando si conta e fino a quando vale, decise una volta.
--
-- IL DIFETTO. AiBudgetGuard contava le chiamate di oggi da clock.startOfToday(userId), cioe' dalla
-- mezzanotte NEL FUSO DELL'ATLETA - e il fuso lo cambia l'atleta, da solo, con POST /timezone,
-- quante volte vuole. Gli offset coprono da UTC-12 a UTC+14, quindi in ogni istante esiste un fuso
-- la cui mezzanotte locale e' appena passata: passando a quello l'inizio della finestra diventava
-- "adesso", il conteggio tornava a zero e il tetto giornaliero non fermava piu' niente.
--
-- E' lo stesso invariante che questo progetto difende altrove e per iscritto: il reset dei dati
-- registrati tiene apposta la tabella ai_calls, perche' cancellarla "would hand the athlete a fresh
-- twenty-five interactions on demand - a reset button that is also a way around the limit". Stessa
-- porta, era aperta da un'altra parte.
--
-- DUE COLONNE E NON UNA. Servono due fatti diversi: da quale istante contare le chiamate, e fino a
-- quando questa finestra e' quella in corso. Con la sola fine si potrebbe ricavare l'inizio soltanto
-- assumendo che ogni finestra duri esattamente un giorno, e la prima di ogni atleta non dura un
-- giorno. Con il solo inizio la chiusura tornerebbe a dipendere dal fuso di adesso, che e' il difetto
-- da cui siamo partiti.
--
-- NULL vuol dire "nessuna finestra aperta": la apre la prima chiamata. Non si riempiono adesso
-- perche' un istante scritto qui sarebbe una finestra che nessuno ha aperto.

ALTER TABLE users
    ADD COLUMN ai_allowance_from  TIMESTAMPTZ,
    ADD COLUMN ai_allowance_until TIMESTAMPTZ;

COMMENT ON COLUMN users.ai_allowance_from IS
    'Start of the current AI allowance window: the instant calls are counted from.';

COMMENT ON COLUMN users.ai_allowance_until IS
    'End of the current AI allowance window. Computed when the window opens and never recomputed '
    'while it is open: the athlete controls their time zone, so a window recalculated on every read '
    'is a window they can shorten to nothing.';
