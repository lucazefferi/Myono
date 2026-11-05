SET LOCAL lock_timeout = '5s';

-- V203__a_small_change_moves_the_point.sql
--
-- Il numero della versione ha la cifra dopo il punto (Luca, 05/11: «Versione deve sempre finire con un .cifra», poi «Si
-- implementa i numeri dopo il . Per piccole modifiche»). Una versione piccola sale dopo il punto (v18.0 -> v18.1), una grande
-- sale prima e torna a .0 (v18.1 -> v19.0). Quale delle due lo dice il commit da cui la versione e' costruita: la riga
-- «Versione: grande» nel messaggio (RAILWAY_GIT_COMMIT_MESSAGE); senza, e' piccola (ReleaseNumber.isBig).
--
-- Le righe che ci sono tengono il numero che avevano, con .0: quello che l'atleta ha gia' letto accanto al logo non cambia.
-- La colonna number resta, come ordine di arrivo e chiave; major e minor sono quello che si legge.
--
-- Chi cancella da qui, e quando: nessuno, come per V202. Nessun atleta: niente user_id.
-- Una tabella di qualche decina di righe: l'aggiornamento e' immediato, e il lucchetto breve.
ALTER TABLE app_releases ADD COLUMN major INTEGER, ADD COLUMN minor INTEGER;
UPDATE app_releases SET major = number, minor = 0;
