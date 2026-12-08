SET LOCAL lock_timeout = '5s';

-- V277__a_change_asked_for_is_done_and_undone.sql
--
-- Una modifica chiesta dall'atleta in chat si fa subito, con «Annulla» sotto; una proposta dall'app chiede ancora
-- «Confermo» (08/12, Luca: «le azioni richieste dall'utente vengono immediatamente eseguite con un bottone per annullarle
-- se non vanno bene, mentre le azioni [...] proposte dall'app invece chiedono conferma»; e «dev essere tutto reversibile e
-- annullabile sempre»).
--
-- chat_conversations.pending_action_asked: la proposta in attesa e' nata da una richiesta dell'atleta, con le sue parole
-- trovate nel messaggio del turno (CoachOperations.theirWords). Alla fine del turno il server la applica da se'
-- (CoachActionTurns.doWhatWasAsked); falso per tutto quello che propone l'app, e per un pacchetto di piu' passi.
--
-- chat_messages.done_card: la carta di quello che il messaggio «Fatto» ha cambiato, scritta al momento di applicarlo, prima
-- che le sedute cambino (dopo, la carta direbbe «giovedi' -> giovedi'»). JSON scritto dal server, mai dal modello.
-- chat_messages.undo: come rimettere tutto com'era (CoachUndo), con quello che ogni passo si aspetta di trovare: il bottone
-- «Annulla» c'e' finche' c'e' questa colonna. chat_messages.undone_at: quando e' stato annullato.
--
-- Colonne nuove e vuote, senza riscrivere righe: la versione di prima non le legge.

ALTER TABLE chat_conversations ADD COLUMN pending_action_asked BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE chat_messages ADD COLUMN done_card TEXT;
ALTER TABLE chat_messages ADD COLUMN undo TEXT;
ALTER TABLE chat_messages ADD COLUMN undone_at TIMESTAMPTZ;
