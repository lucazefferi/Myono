SET LOCAL lock_timeout = '5s';

-- «Referti al coach» in «I tuoi consensi», come «Analisi al coach» (V174): il 29/11 Luca, guardando la pagina, «analisi è
-- con lo switch, referto a un'altra impostazione, allinea il referto allo switch». Fino a qui il coach conosceva sempre i
-- referti salvati (decisione del 20/11), e per non farglieli vedere bisognava cancellarli.
-- coach_off_at: l'atleta ha spento l'interruttore; nullo, i referti arrivano al coach. Le righe che ci sono restano accese,
-- com'erano. Nessun dato personale.
--
-- Chi cancella: è una colonna di report_consents, e va via con il consenso ritirato o con l'account.
ALTER TABLE report_consents ADD COLUMN coach_off_at TIMESTAMPTZ;
