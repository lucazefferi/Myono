SET LOCAL lock_timeout = '5s';

-- I lap di un allenamento, come li segna l'orologio: a mano, o da solo ogni chilometro.
--
-- Chiesto il 25/09 con la tabella dei lap di Garmin accanto: «Hybrx non mostra i lap nei dettagli
-- attività, aggiungere». Arrivano dal .FIT (i messaggi lap) e da Strava (i laps del dettaglio
-- dell'attività, che l'import scarica già). Vince la prima fonte: un allenamento ha una serie di lap.
--
-- CHI CANCELLA, E QUANDO: nessuna pulizia. Sono la storia dell'atleta, come l'attività a cui
-- appartengono, e vanno via con lei (ON DELETE CASCADE) e quindi con l'account. Poche righe per
-- attività: un maratoneta in lap automatici ne fa 43, il tetto è 500 (ActivityLap.MOST_LAPS).
--
-- elapsed_s con i decimi, perché il .FIT li ha e Garmin li mostra: «5:17.7».
CREATE TABLE activity_laps (
    user_id     UUID NOT NULL,
    activity_id UUID NOT NULL,
    lap_index   SMALLINT NOT NULL,
    elapsed_s   NUMERIC(7,1) NOT NULL,
    distance_m  NUMERIC(9,1),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (activity_id, lap_index),
    CONSTRAINT fk_activity_laps_owner
        FOREIGN KEY (user_id, activity_id)
        REFERENCES activities(user_id, id) ON DELETE CASCADE,
    CONSTRAINT chk_activity_laps_index CHECK (lap_index BETWEEN 1 AND 500),
    CONSTRAINT chk_activity_laps_elapsed CHECK (elapsed_s > 0 AND elapsed_s <= 86400),
    CONSTRAINT chk_activity_laps_distance CHECK (distance_m IS NULL OR distance_m >= 0)
);

-- La chiave esterna ha il suo indice, e la tabella ne ha uno che parte da user_id: la pagina legge
-- per atleta e attività.
CREATE INDEX idx_activity_laps_owner ON activity_laps (user_id, activity_id);

CREATE TRIGGER trg_activity_laps_updated_at BEFORE UPDATE ON activity_laps
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
