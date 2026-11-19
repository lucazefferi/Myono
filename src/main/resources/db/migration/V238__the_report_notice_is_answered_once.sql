SET LOCAL lock_timeout = '5s';

-- La carta «Novità» sulla Home che dice agli atleti già iscritti che ora possono caricare i referti medici (20/11, Luca:
-- «Manda nuovo consenso spiegando che ora utente può caricare e memorizzare referti»). Una risposta, una volta: la carta
-- sparisce per sempre sia che l'atleta accetti sia che dica «Non ora», e non torna nemmeno se poi ritira il consenso o
-- ricomincia da zero (una risposta data resta data, come l'accordo del test).
--
-- Una colonna di users e non una tabella: è una data sola per atleta, se ne va con l'account, e «Ricomincia da zero» non
-- tocca la riga dell'atleta. Nessun dato personale: solo il momento della risposta. Le righe esistenti restano NULL, cioè
-- «non ancora risposto»: vedranno la carta, ed è voluto.
ALTER TABLE users ADD COLUMN report_notice_at TIMESTAMPTZ;
