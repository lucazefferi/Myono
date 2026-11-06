SET LOCAL lock_timeout = '5s';

-- V210__what_the_athlete_did_not_see.sql
--
-- I messaggi del coach segnati visti senza che l'atleta avesse aperto la chat (06/11, Davide: «No dovrebbero essere segnati
-- come letti visto che non ho aperto le chat apposta»). Dal rilascio della V207 (05/11, verso le 22 UTC) fino alla v17.10
-- (06/11, verso le 6:40 UTC) la chat che lo script prepara in sottofondo a telefono fermo segnava la conversazione vista
-- (DECISIONI 2026-11-06 (4)): ogni apertura della Home spegneva il pallino e i «Nuovo». Da qui non si distingue chi l'ha
-- aperta davvero, e un pallino in più su un messaggio letto costa meno di un messaggio mai visto: chi è stato segnato visto in
-- quella finestra torna a «visto fino al rilascio della V207», e i messaggi del coach arrivati dopo tornano nuovi. Chi ha
-- aperto la chat dopo la v17.10 non si tocca; una conversazione mai vista (null) nemmeno.
--
-- CHI CANCELLA, E QUANDO: niente di nuovo da tenere; la colonna è della V207 e se ne va con la conversazione.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: due istanti, gli stessi per tutte le righe.

UPDATE chat_conversations
SET coach_seen_at = TIMESTAMPTZ '2026-11-05 22:00:00+00'
WHERE coach_seen_at > TIMESTAMPTZ '2026-11-05 22:00:00+00'
  AND coach_seen_at < TIMESTAMPTZ '2026-11-06 06:50:00+00';
