-- V69__beta_access.sql
-- Chi puo' aprirsi un account, mentre l'applicazione e' una beta chiusa.
--
-- "Non voglio permettere a tutti di registrarsi, o meglio voglio che quando ti registri e fai submit
-- la registrazione vada a buon fine solo se sei uno degli utenti censiti a poterla usare, altrimenti
-- ti esce un form per chiedere l'accesso."
--
-- UNA TABELLA SOLA E NON DUE. Una lista bianca separata dalle richieste sarebbero due verita' sullo
-- stesso indirizzo, libere di dire cose diverse: approvare una richiesta significherebbe scrivere in
-- due posti e ricordarsene per sempre. Qui approvare e' cambiare uno stato.
--
-- NESSUN INDIRIZZO SCRITTO QUI DENTRO. La tabella nasce vuota: chi puo' entrare arriva da
-- app.beta.allowed, una variabile d'ambiente, e viene riversato qui all'avvio. Un indirizzo email e'
-- un dato personale, e un dato personale scritto in una migrazione resta nella cronologia del
-- repository per sempre - anche dopo averlo tolto, anche se il repository e' privato.
--
-- NESSUNA CHIAVE ESTERNA VERSO users, e non e' una dimenticanza: una richiesta di accesso esiste
-- prima che esista un account, ed e' proprio il caso che conta. Il legame e' l'indirizzo, che qui e'
-- normalizzato in minuscolo esattamente come nella tabella degli account. Il prezzo e' che la
-- cancellazione dell'account deve togliere anche questa riga a mano invece di ereditarlo da un
-- ON DELETE CASCADE: e' scritto in UserService.deleteAccount e c'e' un test che lo tiene.
--
-- BASE GIURIDICA: art. 6(1)(b) GDPR, misure precontrattuali prese su richiesta dell'interessato - e'
-- lui che chiede di poter usare il servizio. Non serve un consenso, e chiederlo qui sarebbe un
-- consenso finto. Conservazione: le richieste rifiutate o senza risposta si cancellano dopo dodici
-- mesi, le righe approvate vivono quanto l'account. Dichiarato nell'informativa.

CREATE TABLE beta_access (
    id            UUID PRIMARY KEY,
    -- Minuscolo e senza spazi, come users.email: due grafie dello stesso indirizzo sarebbero due
    -- decisioni diverse sulla stessa persona.
    email         VARCHAR(255) NOT NULL,
    status        VARCHAR(16)  NOT NULL,
    -- Facoltativi tutti e tre: al modulo servono per rispondere a una persona invece che a un
    -- indirizzo, e non c'e' niente che si possa fare in meno di cosi'.
    name          VARCHAR(120),
    -- "Come ci hai conosciuto", e un insieme chiuso invece di testo libero. Non e' pigrizia: un
    -- valore scelto fra sei si convalida contro un enum come il tema e l'accento, quindi non c'e'
    -- niente da ripulire, niente che possa finire in una pagina e niente che possa diventare una
    -- formula quando la tabella viene esportata in un foglio di calcolo. Chi vuole raccontare
    -- qualcosa lo scrive nella riga libera qui sotto.
    heard_about   VARCHAR(24)  NOT NULL DEFAULT 'UNSPECIFIED',
    note          VARCHAR(500),
    requested_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    decided_at    TIMESTAMPTZ,

    CONSTRAINT uq_beta_access_email UNIQUE (email),
    CONSTRAINT beta_access_status_known
        CHECK (status IN ('REQUESTED', 'ALLOWED', 'REFUSED')),
    -- Come per l'accento e il tema: il valore e' convalidato contro l'enum prima di arrivare qui, e
    -- questo e' il paracadute per chi scrivesse nella tabella senza passare dall'applicazione.
    CONSTRAINT beta_access_heard_about_known
        CHECK (heard_about IN ('UNSPECIFIED', 'WORD_OF_MOUTH', 'INSTAGRAM', 'STRAVA',
                               'SEARCH', 'EVENT', 'OTHER'))
);

COMMENT ON TABLE beta_access IS
    'Closed-beta gate: who may open an account, and who has asked to. One row per email address.';
COMMENT ON COLUMN beta_access.status IS
    'REQUESTED asked and waiting, ALLOWED may register, REFUSED asked and was turned down.';
