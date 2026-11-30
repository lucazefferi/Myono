SET LOCAL lock_timeout = '5s';

-- Un piano può mettere le sue sedute anche nei giorni che hanno già altri allenamenti (30/11, Luca, sulla proposta che diceva
-- «Non posso mettere nessuna delle 24 sedute: in quei giorni hai già altri allenamenti»: «più che un vietare metterei un
-- alert [...] magari l'utente voleva creare due piani»). Lo sceglie l'atleta con «Mettile lo stesso» sotto la proposta.
-- beside_others: vero, le sedute degli altri non chiudono il giorno e pesano sulle regole di carico (PlanCalendar, MixedWeeks);
-- falso, come fino a qui, il giorno con una seduta d'altro resta fuori. Falso per ogni piano che c'è: nessuno cambia.
-- hard_beside_ok: accanto, due sedute dure nello stesso giorno - una del piano e una d'altri - si mettono dove il piano non
-- trova un'altra disposizione, e la proposta le elenca perché l'atleta le approvi col sì (Luca, 30/11: «le chiede
-- all'atleta»); falso dopo «Non metterle», e quelle sedute del piano saltano.
-- Nessun dato personale.
--
-- Chi cancella: è una colonna di macro_cycles, e va via con il piano o con l'account.
ALTER TABLE macro_cycles
    ADD COLUMN beside_others BOOLEAN NOT NULL DEFAULT false,
    ADD COLUMN hard_beside_ok BOOLEAN NOT NULL DEFAULT false;
