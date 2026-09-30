SET LOCAL lock_timeout = '5s';

-- «Stile di vita e orari» (Luca, 30/09; docs/lavoro/DA-FARE.md §26): quando l'atleta può allenarsi e quando lavora, a fasce di due ore.
-- Una griglia è una stringa di 84 caratteri, sette giorni per dodici fasce (giorno * 12 + ora / 2, lunedì alle 0 per primo):
-- '.' non disponibile, 'A' allenamento, 'L' lavoro. Il server la controlla prima di scriverla (LifestyleGrid), il CHECK la ritiene.
--
-- Due modi: «Sempre uguali» (TIPO) ha una settimana tipo e le settimane in cui si ripete, righe senza griglia; «Turni che cambiano»
-- (TURNI) ha una griglia per settimana, righe con la griglia. Una settimana è il suo lunedì.
--
-- Chi cancella e quando: è chi è l'atleta, come le discipline. Resta finché resta l'account, se ne va con lui (ON DELETE CASCADE), e il
-- «ricomincia da capo» la tiene (AccountResetTest.DELIBERATELY_KEPT). Le settimane passate restano: una riga di 84 caratteri alla
-- settimana, e il coach che valuterà le modifiche (§26) le leggerà.

CREATE TABLE athlete_lifestyle (
    user_id      uuid PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    mode         varchar(5) NOT NULL DEFAULT 'TIPO' CHECK (mode IN ('TIPO', 'TURNI')),
    typical_grid char(84) NOT NULL DEFAULT repeat('.', 84) CHECK (typical_grid ~ '^[.AL]{84}$'),
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE athlete_lifestyle_weeks (
    user_id    uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    week_start date NOT NULL CHECK (extract(isodow FROM week_start) = 1),
    grid       char(84) CHECK (grid ~ '^[.AL]{84}$'),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, week_start)
);

-- updated_at dal database, come per ogni tabella (V104): il trigger vale per ogni strada che scrive.
CREATE TRIGGER trg_athlete_lifestyle_updated_at BEFORE UPDATE ON athlete_lifestyle
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_athlete_lifestyle_weeks_updated_at BEFORE UPDATE ON athlete_lifestyle_weeks
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
