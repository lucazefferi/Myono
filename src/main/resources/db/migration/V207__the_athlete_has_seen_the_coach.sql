SET LOCAL lock_timeout = '5s';

-- V207__the_athlete_has_seen_the_coach.sql
--
-- Fin dove l'atleta ha visto la chat (05/11, Luca: «Quando ci sono nuovi messaggi dal coach deve apparire un pallino color
-- dettaglio sul fumetto [...] qua deve esserci scritto "NUOVO"»): l'ora dell'ultima apertura della conversazione. Un messaggio
-- del coach scritto dopo accende il pallino sul fumetto della barra, e in chat porta «Nuovo» fino all'apertura dopo
-- (ChatSeenRepository). Vale per ogni messaggio del coach, anche quelli che scrive Java (CoachNudges).
--
-- coach_seen_at: l'ora, quella dell'applicazione come i messaggi (chat_messages.created_at la scrive Java). Nullo vuol dire
-- mai aperta: tutti i messaggi del coach sono nuovi. Le conversazioni che ci sono partono da adesso, o ogni atleta troverebbe
-- il pallino su mesi di messaggi già letti.
--
-- CHI CANCELLA, E QUANDO: è una colonna della conversazione, e se ne va con lei (l'account, «ricomincia da capo»).
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: un'ora, la stessa per tutte le righe.

ALTER TABLE chat_conversations ADD COLUMN coach_seen_at timestamptz;
UPDATE chat_conversations SET coach_seen_at = now();
