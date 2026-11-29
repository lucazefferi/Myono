SET LOCAL lock_timeout = '5s';

-- L'interruttore dei referti in «I tuoi consensi», come quello delle analisi (V174, lab_consents.coach_off_at): il 29/11
-- Luca, guardando la pagina, «analisi è con lo switch, referto a un'altra impostazione, allinea il referto allo switch», e
-- poi «Se tolgo il consenso non devo più poter importare quei dati, ma non li sto cancellando». Fino a qui il coach
-- conosceva sempre i referti salvati (decisione del 20/11), e il consenso si ritirava solo cancellandoli tutti.
-- coach_off_at: l'atleta ha spento il consenso - non se ne leggono né salvano di nuovi e il coach non li vede, quelli
-- salvati restano; nullo, acceso. Il nome è quello della colonna delle analisi, che ha lo stesso significato dal 29/11.
-- Le righe che ci sono restano accese, com'erano. Nessun dato personale.
--
-- Chi cancella: è una colonna di report_consents, e va via con il reset o con l'account.
ALTER TABLE report_consents ADD COLUMN coach_off_at TIMESTAMPTZ;
