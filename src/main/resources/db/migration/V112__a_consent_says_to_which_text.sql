-- Il consenso alla lettura dal telefono dice a quale testo e' stato dato (scan S-130).
--
-- Il testo di prima diceva che passi e sonno «non entrano nel coach AI», e dal 21/09 ci entravano:
-- arrivavano al fornitore del modello contro la frase su cui l'atleta aveva detto si'. L'informativa
-- promette (§12) che un consenso dato a un testo che cambia si chiede di nuovo invece di darlo per
-- rinnovato, e per farlo la riga deve sapere a quale testo e' stata data.
--
-- Le righe di prima restano, con la versione 1: la loro data e' la prova del consenso con cui sono
-- state fatte le letture di allora, e non si riscrive. renewed_at e' quando l'atleta ha detto si' al
-- testo nuovo; chi acconsente da oggi ha la versione del testo e nessun rinnovo.
--
-- Una colonna con un default costante non riscrive la tabella (PostgreSQL 11 e dopo): e' un cambio
-- del catalogo, e il codice di prima, che non la nomina, continua a scrivere righe valide.
SET LOCAL lock_timeout = '5s';

ALTER TABLE health_consents ADD COLUMN text_version SMALLINT NOT NULL DEFAULT 1;
ALTER TABLE health_consents ADD COLUMN renewed_at TIMESTAMPTZ;
