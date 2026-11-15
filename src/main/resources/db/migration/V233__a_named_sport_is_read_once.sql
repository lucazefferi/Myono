SET LOCAL lock_timeout = '5s';

-- V233__a_named_sport_is_read_once.sql
--
-- Cosa carica uno sport che l'app non ha, scritto dall'atleta in una seduta «Altro» («Motocross»): letto una volta dal
-- nome, in un vocabolario chiuso, e tenuto qui per tutti i conti di Java (14/11, Luca: «In motocross ti assicuro che è
-- tutto tranne un carico leggero per le gambe, è devastante»). Fino ad allora ogni «Altro» caricava come la corsa, e una
-- seduta non dura di motocross arrivava al coach come «legs light» (DECISIONI 2026-11-15 (5)).
--
-- name_key: il nome come lo confronta l'app, minuscolo e con gli spazi compattati (NamedSports.keyOf). Una riga per
--           atleta e per nome: la lettura è dell'atleta che ha scritto il nome, e la proprietà sta nella query.
-- recognised: false quando il nome non dice uno sport che si riconosce: la riga resta, così il nome non si richiede
--           a ogni salvataggio, e i conti restano sulla regola di prima (come la corsa).
-- lower_load, upper_load, core_load: quanto carica gambe, busto e core (SessionLoads.Intensity), o vuoto per niente.
-- hard: se una seduta di questo sport va considerata dura per il giorno dopo.
-- effort: l'intensità generale (SportLoad.Effort), da cui Java prende il MET e il peso sulla condizione.
--
-- CHI CANCELLA, E QUANDO: è dell'atleta e resta finché resta l'account (ON DELETE CASCADE); «ricomincia da capo» la
-- toglie con le sedute. Una riga per nome diverso scritto, e i nomi nuovi li frena il tetto delle letture di servizio.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: una tabella nuova, vuota.

CREATE TABLE named_sport_loads (
    user_id    uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    name_key   varchar(40) NOT NULL,
    recognised boolean NOT NULL,
    lower_load varchar(10) CHECK (lower_load IN ('LIGHT', 'MODERATE', 'HEAVY')),
    upper_load varchar(10) CHECK (upper_load IN ('LIGHT', 'MODERATE', 'HEAVY')),
    core_load  varchar(10) CHECK (core_load IN ('LIGHT', 'MODERATE', 'HEAVY')),
    hard       boolean NOT NULL DEFAULT false,
    effort     varchar(15) CHECK (effort IN ('LIGHT', 'MODERATE', 'VIGOROUS', 'VERY_VIGOROUS')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, name_key),
    -- Uno sport riconosciuto ha sempre la sua intensità generale: senza, Java non avrebbe un MET da dargli.
    CHECK (NOT recognised OR effort IS NOT NULL)
);

CREATE TRIGGER trg_named_sport_loads_updated_at BEFORE UPDATE ON named_sport_loads
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
