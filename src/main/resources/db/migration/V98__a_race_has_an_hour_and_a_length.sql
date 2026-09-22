-- V98__a_race_has_an_hour_and_a_length.sql
--
-- L'ora di partenza e quanto dura, sulle date segnate.
--
-- CHIESTO COSI': "Inserimento gara deve chiedere orario previsto e durata ore aura e coach tenerne
-- conto. Dopo fine durata avviso in homepage che chiede di registrare risultato".
--
-- PERCHE' SERVONO TUTTE E DUE, e non basta la data. L'avviso "registra il risultato" deve comparire
-- quando la gara e' FINITA, non quando e' cominciata: chiederlo alle 9 del mattino a chi ha davanti
-- quattro ore di maratona e' la cosa piu' fuori luogo che l'applicazione possa fare. Fine = ora di
-- partenza piu' durata prevista, e senza uno dei due quel momento non esiste.
--
-- NULLABLE TUTTE E DUE, e la data resta l'unica cosa obbligatoria. "La gara e' il 12 ottobre" e'
-- come la gente scrive una data importante - e' la ragione per cui event_on e' un DATE e basta
-- (vedi V77) - e chi non sa ancora a che ora parte deve poterla segnare lo stesso. Senza l'ora, la
-- fine si calcola dalla mezzanotte: l'avviso arriva il giorno dopo invece che la sera stessa, che
-- e' tardi ma non sbagliato.
--
-- UNA DURATA IN MINUTI E NON UN'ORA DI ARRIVO. Un'ora di arrivo e' un istante, e un istante scritto
-- il giorno dell'iscrizione alla gara e' una previsione travestita da fatto; per di piu' andrebbe
-- corretta se si sposta la partenza. La durata e' quello che l'atleta sa stimare ("tre ore e
-- mezza") e non cambia se la partenza slitta.
--
-- ADDITIVA. Due colonne nullable: ogni riga esistente resta valida e si comporta come prima.
--
-- RETENTION: sono la storia dell'atleta e restano finche' resta l'account. athlete_events cascata
-- da users, quindi non serve nessun lavoro notturno qui.
--
-- NIENTE DATI PERSONALI QUI DENTRO.

ALTER TABLE athlete_events
    ADD COLUMN starts_at TIME,
    ADD COLUMN expected_minutes SMALLINT;

-- Da un minuto a ventiquattro ore: sopra non e' piu' una gara, e' un'ultra a tappe che questa
-- applicazione non sa ancora raccontare. Largo ma finito, come ogni altro intervallo qui.
ALTER TABLE athlete_events
    ADD CONSTRAINT chk_athlete_events_minutes
        CHECK (expected_minutes IS NULL OR expected_minutes BETWEEN 1 AND 1440);

COMMENT ON COLUMN athlete_events.starts_at IS
    'L''ora di partenza dichiarata, nel fuso dell''atleta. Nulla quando non la sa ancora.';
COMMENT ON COLUMN athlete_events.expected_minutes IS
    'Quanto l''atleta prevede che duri, in minuti. Una durata e non un''ora di arrivo: e'' quello '
    'che sa stimare, e non cambia se la partenza slitta.';
