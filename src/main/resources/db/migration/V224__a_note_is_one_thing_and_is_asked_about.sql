SET LOCAL lock_timeout = '5s';

-- Una nota parla di una cosa sola, tiene la data di quando è stata detta, e dopo un mese il coach chiede se vale ancora
-- (Luca, 09/11: «Osservazioni ripetute, vecchie e che io ho già segnalato più volte come risolte [...] Implementa la
-- chiusura di note su dolore e infortuni anche spezzettando l'enorme con più dolori e infortuni assieme. Dopo un mese da
-- un osservazione deve chiedere in chat e nel check-up se è da considerarsi obsoleta o se tenerla aperta»).
-- docs/DECISIONI.md 2026-11-09 (16).
--
-- follow_up_question: la domanda che il coach ha fatto su questa nota, scritta dal modello con le parole della nota ma
-- senza citarla («Come va il gomito, fa ancora male dopo le partite?»); il check-up la mostra con «È passato» e «Fa
-- ancora male» finché non ha risposta, al più per tre giorni. Null quando non c'è una domanda in attesa.
-- follow_up_at: quando la nota è stata controllata l'ultima volta - chiesta, o confermata con «Fa ancora male». Da lì
-- passano trenta giorni prima della domanda dopo.
--
-- E il riordino di notte delle note (NotesSaidTwice, V219) ripassa una volta su tutti, con la regola nuova: una nota per
-- argomento, e una nota che ne mescola più d'uno si divide.
--
-- Istantanea: due colonne nullabili senza default non riscrivono ai_memory, e l'UPDATE tocca una colonna di users, una
-- riga per account. Chi cancella: le colonne vanno via con la nota, la nota con l'account e con il reset dei dati. La
-- domanda parla del corpo dell'atleta come la nota da cui nasce, e si esporta con lei. Nessun dato personale qui.
ALTER TABLE ai_memory ADD COLUMN follow_up_question TEXT;
ALTER TABLE ai_memory ADD COLUMN follow_up_at TIMESTAMPTZ;

UPDATE users SET notes_tidied_at = NULL;
