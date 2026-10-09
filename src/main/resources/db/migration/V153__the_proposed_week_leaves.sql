SET LOCAL lock_timeout = '5s';

-- V153__the_proposed_week_leaves.sql
--
-- Via quello che restava di «Programma una settimana» (DA-FARE §37 L7, decisa da Luca il 09/10: «Sì, con una
-- migrazione»). Il codice che scriveva e leggeva queste righe e' andato con L7, in produzione dal 09/10: da allora
-- nessuno le scrive e nessuno le legge, e il reset le svuotava ancora solo perche' erano dati dell'atleta.
--
-- 1. Le conferme rimaste in sospeso in chat. Una proposta «aggiungi la settimana» fatta prima di L7 vive 24 ore, e un
--    «sì» la chiudeva senza applicarla (il server non sa piu' cosa voleva dire). Qui si chiudono tutte, cosi' nessuna
--    conversazione porta un tipo che il codice non conosce. Le quattro colonne insieme, per il CHECK di V60.
--
-- 2. Le due tabelle della settimana proposta (V38). Prima la figlia, poi la madre: due istruzioni, una tabella per
--    istruzione, come le leggono le prove sullo schema.
--
-- 3. user_disciplines.same_day_as (V54), l'abbinamento «faccio palestra e camminata nello stesso giorno». Lo chiedeva
--    solo il modulo della settimana e lo leggeva solo la settimana proposta: tenuto, era un valore che nessuno vedeva,
--    cambiava o usava. Il suo CHECK (chk_user_disciplines_same_day) se ne va con la colonna.
--
-- CHI CANCELLA, E QUANDO: questa migrazione, una volta. Niente di nuovo da tenere.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: un aggiornamento per tipo, due tabelle e una colonna tolte.

UPDATE chat_conversations
   SET pending_action_type = NULL,
       pending_action_payload = NULL,
       pending_action_summary = NULL,
       pending_action_created_at = NULL
 WHERE pending_action_type = 'TRAINING_WEEK_CREATE';

DROP TABLE IF EXISTS plan_proposal_sessions;
DROP TABLE IF EXISTS plan_proposals;

ALTER TABLE user_disciplines DROP COLUMN IF EXISTS same_day_as;
