-- Quando l'atleta ha letto per l'ultima volta, accanto a quando ha acconsentito.

-- Sulla riga del consenso e non in una tabella sua: e' gia' una riga per atleta e ambito, nata
-- esattamente quando quella lettura e' cominciata. "Ha acconsentito il giorno X, ha letto l'ultima
-- volta il giorno Y" e' una frase sola sullo stesso rapporto, e una tabella il cui unico lavoro e'
-- due timestamp e' una tabella che qualcuno dovra' ricordarsi di cancellare con l'account.
--
-- Serve a due cose che sono la stessa: la carta dice da quanto non si aggiorna, e la
-- sincronizzazione all'apertura decide se rileggere o lasciar stare. Senza, l'app rileggerebbe a
-- ogni apertura - che e' gratis per noi e non per la batteria di chi ci sta davanti.
ALTER TABLE health_consents ADD COLUMN last_read_at TIMESTAMPTZ;
