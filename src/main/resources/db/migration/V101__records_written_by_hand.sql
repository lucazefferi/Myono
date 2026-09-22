-- V101__records_written_by_hand.sql
--
-- I record che l'applicazione non puo' calcolare, perche' non ha visto la prestazione.
--
-- CHIESTO COSI': "Record personali: mostra i record di corsa (1k, 5k, 10k, mezza e maratona) e
-- aggiunta a mano; record palestra deve inserire il peso massimo usato in ogni esercizio presente
-- nelle schede, e anche aggiunta a mano di singoli record con nome esercizio e carico; Hyrox va
-- solo in base al tempo perche' le stazioni sono statiche; nuoto distanza a tempo".
--
-- ============================================================================
-- COSA STA QUI DENTRO E COSA NO
-- ============================================================================
--
-- NON i record che si calcolano. Il miglior tempo sui 10 km si legge dalle attivita', e il massimo
-- carico su una panca si legge dalle serie registrate: quelli restano calcolati, perche' una
-- seconda copia diverge e il giorno che diverge nessuno sa quale ha ragione. E' la stessa regola
-- scritta per athlete_results.
--
-- Qui ci sta solo cio' che l'applicazione NON HA VISTO: il 10 km corso prima di installarla, il
-- massimale fatto in una palestra dove non si e' aperto il telefono, il tempo di un Hyrox. Sono
-- dichiarazioni, e la schermata le mostra come tali accanto a quelle misurate.
--
-- ============================================================================
-- UN VALORE E UNA MISURA, NON UNA COLONNA PER TIPO
-- ============================================================================
--
-- Un record e' sempre "questa cosa, questo numero": il tempo sui 10 km, il carico sulla panca, la
-- distanza a nuoto in un'ora. Tre colonne (tempo, carico, distanza) tutte nulle tranne una
-- sarebbero tre volte la stessa idea, e ogni lettura dovrebbe chiedersi quale guardare.
--
-- Una colonna sola, e una parola che dice cosa contiene. La conversione in "1:42:07" o "110 kg"
-- la fa Java, dove sta ogni altra conversione di questo progetto.
--
-- RETENTION: storia dell'atleta, cascata da users, nessun lavoro notturno. Poche righe a testa.
--
-- NIENTE DATI PERSONALI QUI DENTRO.

CREATE TABLE athlete_records (
    id          UUID PRIMARY KEY,
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,

    -- Dove va mostrato: corsa, palestra, hyrox, nuoto, altro.
    area        VARCHAR(16) NOT NULL,

    -- Che cosa e': "10 km", "Panca piana", "Hyrox Milano", "Stile libero 1h".
    label       VARCHAR(120) NOT NULL,

    -- Che genere di numero e' quello sotto, che e' anche come si scrive.
    measure     VARCHAR(10) NOT NULL,

    -- Il numero. Secondi per un tempo, chilogrammi per un carico, metri per una distanza.
    value       NUMERIC(10, 2) NOT NULL,

    achieved_on DATE,

    note        VARCHAR(500),

    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT chk_athlete_records_area
        CHECK (area IN ('RUN', 'GYM', 'HYROX', 'SWIM', 'OTHER')),
    CONSTRAINT chk_athlete_records_measure
        CHECK (measure IN ('TIME', 'LOAD', 'DISTANCE')),
    CONSTRAINT chk_athlete_records_value
        CHECK (value > 0 AND value <= 1000000)
);

-- Letta in un modo solo: "i record scritti a mano da questo atleta", raggruppati per area.
CREATE INDEX idx_athlete_records_user ON athlete_records (user_id, area, label);

COMMENT ON TABLE athlete_records IS
    'I record che l''applicazione non ha visto: dichiarati dall''atleta. Quelli che puo'' '
    'calcolare restano calcolati, o una seconda copia diverge.';
