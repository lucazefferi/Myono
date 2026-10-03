SET LOCAL lock_timeout = '5s';

-- UN PIANO STA IN PIEDI DA SOLO, E UN EVENTO ANCHE (Luca, 03/10).
--
-- «L'utente deve poter creare un evento senza per forza di conseguenza creare un piano di allenamento
-- o collegarlo a un piano esistente. Allo stesso modo deve poter creare un piano di allenamento
-- generico senza per forza collegarlo a un evento o a un altro piano. Ogni volta che crea un nuovo
-- evento o un nuovo piano, gli deve venire chiesto se vuole collegarli tra di loro o no.»
--
-- Fino a qui un piano era un blocco verso una gara: una delle tre gare che il generatore sa contare
-- (goal NOT NULL), uno solo aperto per atleta, e nato dal foglio della gara. Adesso:
--
--   * goal diventa facoltativo. Un piano con goal e' ancora il blocco che Periodisation conta in Java;
--     uno senza e' un piano per un altro scopo (rientro, migliorare, allenamento generico), le cui
--     settimane si chiedono una alla volta con «Proponi la settimana», che legge il piano.
--   * purposes: per cosa e' il piano, a scelta multipla, come elenco separato da virgole - la stessa
--     forma di unavailable_days. Un elenco chiuso di sei, controllato qui sotto.
--   * title, discipline, sport_name: il nome del piano, la disciplina da migliorare (una di SportType)
--     e lo sport, scritto dall'atleta, per «migliorare in uno sport».
--   * race_on resta il nome della colonna e diventa il giorno in cui il piano finisce: la gara per un
--     blocco, la fine delle settimane scelte per gli altri. Rinominarla vorrebbe dire una migrazione
--     che rompe il container vecchio durante il deploy, per un nome.
--   * MERGED: un piano fuso in un altro («collegali» fra due piani). Non e' abbandonato e non e'
--     finito, e leggerlo come uno dei due direbbe al coach una cosa falsa.
--
-- PIU' PIANI APERTI INSIEME, MA UN SOLO BLOCCO VERSO UNA GARA. L'indice di V82 voleva un piano
-- aperto alla volta; adesso vuole un solo piano aperto CON goal: e' quello che scrive sedute in
-- Java, e due blocchi che le scrivono tutti e due sarebbero due risposte a «cosa faccio martedi'».
-- Come smistarle e' una regola di Davide, e finche' non c'e' il secondo blocco si collega al primo
-- (diventano uno) o lo sostituisce: lo chiede la pagina, non lo decide il database.

ALTER TABLE macro_cycles ALTER COLUMN goal DROP NOT NULL;

ALTER TABLE macro_cycles ADD COLUMN title VARCHAR(120);
ALTER TABLE macro_cycles ADD COLUMN purposes VARCHAR(160) NOT NULL DEFAULT 'RACE';
ALTER TABLE macro_cycles ADD COLUMN discipline VARCHAR(20);
ALTER TABLE macro_cycles ADD COLUMN sport_name VARCHAR(60);

-- Sei scopi, almeno uno, senza ripetizioni che il codice non scrive comunque. Un'espressione e non
-- un elenco IN: la colonna tiene piu' valori.
ALTER TABLE macro_cycles ADD CONSTRAINT chk_macro_cycles_purposes CHECK (purposes ~
    '^(RACE|INJURY_RETURN|ACTIVITY_RETURN|GENERAL|IMPROVE_DISCIPLINE|IMPROVE_SPORT)(,(RACE|INJURY_RETURN|ACTIVITY_RETURN|GENERAL|IMPROVE_DISCIPLINE|IMPROVE_SPORT))*$');

ALTER TABLE macro_cycles DROP CONSTRAINT chk_macro_cycles_status;
ALTER TABLE macro_cycles ADD CONSTRAINT chk_macro_cycles_status
    CHECK (status IN ('ACTIVE', 'FINISHED', 'ABANDONED', 'MERGED'));

DROP INDEX uq_macro_cycles_one_active;
CREATE UNIQUE INDEX uq_macro_cycles_one_active_race
    ON macro_cycles (user_id) WHERE status = 'ACTIVE' AND goal IS NOT NULL;

-- I LEGAMI FRA UN PIANO E LE SUE DATE. Una tabella e non una colonna sul piano: un piano puo'
-- preparare piu' date (una mezza come tappa verso la maratona), e una data puo' stare in piu' piani.
--
-- Chi cancella da qui: nessun lavoro notturno. Una riga vive quanto le due cose che lega - cancellare
-- il piano, la data o l'account la porta via (ON DELETE CASCADE sui tre lati) - ed e' la storia
-- dell'atleta come il piano e la data. Una riga per legame, e i legami per piano li limita il codice
-- (PlanLinks.MOST_EVENTS_PER_PLAN).
CREATE TABLE plan_events (
    cycle_id   UUID NOT NULL REFERENCES macro_cycles(id) ON DELETE CASCADE,
    event_id   UUID NOT NULL REFERENCES athlete_events(id) ON DELETE CASCADE,
    user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (cycle_id, event_id)
);

-- Ogni riga dice quando e' cambiata, con il trigger di tutte (V104): un legame non si modifica, si toglie
-- e si rimette, ma la regola e' una per tutte le tabelle (EveryTableSaysWhenTest).
CREATE TRIGGER trg_plan_events_updated_at BEFORE UPDATE ON plan_events
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- La chiave primaria comincia da cycle_id; event_id e user_id vogliono il loro indice, o cancellare
-- una data o un account legge tutta la tabella (EveryForeignKeyIsIndexedTest).
CREATE INDEX idx_plan_events_event ON plan_events (event_id);
CREATE INDEX idx_plan_events_user ON plan_events (user_id, cycle_id);

-- I blocchi che ci sono gia' tornano legati alla loro gara, dove la gara e' ancora sul calendario:
-- lo stesso giorno e una gara o un test, che e' come il foglio di prima la segnava. Fino a V114 il
-- legame era la colonna event_id, tolta perche' nessuno la leggeva (S-164); adesso c'e' chi la legge.
INSERT INTO plan_events (cycle_id, event_id, user_id)
SELECT c.id, e.id, c.user_id
  FROM macro_cycles c
  JOIN athlete_events e ON e.user_id = c.user_id AND e.event_on = c.race_on
                       AND e.kind IN ('RACE', 'TEST')
ON CONFLICT DO NOTHING;

COMMENT ON TABLE plan_events IS
    'Quali date prepara un piano di allenamento. Si scrive quando l''atleta risponde «collegali».';
