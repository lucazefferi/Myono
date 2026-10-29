SET LOCAL lock_timeout = '5s';

-- V180__the_week_is_seven_days.sql
--
-- «Stile di vita e orari» non è più una griglia a fasce di due ore: è una settimana di sette giorni (Luca, 29/10: «Elimina la
-- griglia degli orari e metti una griglia con i giorni settimanali in alto (L M M G V S D)»; il mock approvato lo stesso giorno).
-- Per ogni giorno quanto tempo c'è per allenarsi (da 60 a 600 minuti, a passi di 30) o niente («Non mi alleno questo giorno»),
-- in quali momenti (da uno a tutti: Mattino, Tarda mattinata, Primo pomeriggio, Pomeriggio, Sera) e la disciplina che
-- preferirebbe, facoltativa. docs/lavoro/SETTIMANA-ADATTIVA.md §4, docs/DECISIONI.md 2026-10-29 (4).
--
-- athlete_weeks: una riga per ogni settimana che l'atleta ha scritto o confermato, il suo lunedì. confirmed_at: quando ha
-- premuto «Conferma e riformula la settimana»; null, scritta e non ancora confermata.
--
-- athlete_week_days: i sette giorni di quella settimana, sempre sette. weekday 1 = lunedì (ISO). minutes null = non si allena;
-- moments è una maschera (1 Mattino, 2 Tarda mattinata, 4 Primo pomeriggio, 8 Pomeriggio, 16 Sera), almeno uno quando ci
-- sono i minuti e nessuno quando non ci sono; sport è un SportType scelto, o null.
--
-- LA SETTIMANA IN VIGORE è l'ultima scritta fino a quel lunedì: una settimana nuova «parte copiata dalla settimana prima», e
-- «una settimana non confermata vale come quella copiata» (Luca, 29/10), senza copiare righe ogni lunedì. Si scrive una riga
-- solo quando l'atleta cambia o conferma una settimana.
--
-- DALLA GRIGLIA DI PRIMA (V126): per chi l'aveva compilata con almeno una fascia «allenamento», la settimana in vigore questa
-- settimana diventa la prima riga, e ogni settimana futura salvata che cambia rispetto a quella prima un'altra. Un giorno:
-- le fasce «A» per 120 minuti, al più 600; i momenti dove cadono le fasce (6-10 Mattino, 10-12 Tarda mattinata, 12-14 Tarda
-- mattinata e Primo pomeriggio, 14-16 Primo pomeriggio, 16-18 Pomeriggio, 18-20 Pomeriggio e Sera, 20-22 Sera; la notte va
-- al momento più vicino); un giorno senza fasce «A» non si allena. Le fasce «lavoro» non passano: la pagina nuova non le chiede.
-- Le settimane migrate non sono confermate. LE TABELLE DI PRIMA RESTANO, E NON SI LEGGONO PIU': il codice di prima le legge
-- ancora per il minuto del rilascio, e si tolgono con una migrazione dopo (src/main/resources/db/CLAUDE.md).
--
-- CHI CANCELLA, E QUANDO: è chi è l'atleta, come la griglia di prima. Resta finché resta l'account, se ne va con lui (ON DELETE
-- CASCADE), e il «ricomincia da capo» la tiene (AccountResetTest.DELIBERATELY_KEPT). Una riga a settimana scritta, e otto righe
-- al più: le settimane passate restano, il coach che valuta le modifiche le legge.
--
-- NIENTE DATI PERSONALI IN QUESTA MIGRAZIONE: tabelle nuove, e le griglie di ogni atleta tradotte da SQL.

CREATE TABLE athlete_weeks (
    user_id      uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    week_start   date NOT NULL CHECK (extract(isodow FROM week_start) = 1),
    confirmed_at timestamptz,
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, week_start)
);

CREATE TABLE athlete_week_days (
    user_id    uuid NOT NULL,
    week_start date NOT NULL,
    weekday    smallint NOT NULL CHECK (weekday BETWEEN 1 AND 7),
    minutes    smallint CHECK (minutes BETWEEN 60 AND 600 AND minutes % 30 = 0),
    moments    smallint NOT NULL DEFAULT 0 CHECK (moments BETWEEN 0 AND 31),
    sport      varchar(16) CHECK (sport IN ('RUNNING', 'CYCLING', 'SWIMMING', 'WALKING', 'HIKING', 'TRAIL', 'STRENGTH',
                                            'HYROX', 'OCR', 'CROSSFIT', 'TRAINING')),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, week_start, weekday),
    FOREIGN KEY (user_id, week_start) REFERENCES athlete_weeks(user_id, week_start) ON DELETE CASCADE,
    CONSTRAINT ck_athlete_week_days_rest CHECK ((minutes IS NULL AND moments = 0 AND sport IS NULL)
                                                OR (minutes IS NOT NULL AND moments > 0))
);

CREATE TRIGGER trg_athlete_weeks_updated_at BEFORE UPDATE ON athlete_weeks
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();
CREATE TRIGGER trg_athlete_week_days_updated_at BEFORE UPDATE ON athlete_week_days
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- La griglia in vigore per ogni settimana da questa in avanti, con la regola di LifestyleHours.gridOf: la riga della settimana
-- (la sua griglia, o la settimana tipo quando la riga non ne ha), altrimenti la settimana tipo se «Sempre uguali».
CREATE TEMP TABLE migrated_grids ON COMMIT DROP AS
WITH this_monday AS (
    SELECT date_trunc('week', now() AT TIME ZONE 'Europe/Rome')::date AS monday
),
weeks AS (
    SELECT l.user_id, m.monday AS week_start,
           CASE WHEN w.user_id IS NOT NULL THEN COALESCE(w.grid, l.typical_grid)
                WHEN l.mode = 'TIPO' THEN l.typical_grid END AS grid
      FROM athlete_lifestyle l
     CROSS JOIN this_monday m
      LEFT JOIN athlete_lifestyle_weeks w ON w.user_id = l.user_id AND w.week_start = m.monday
    UNION ALL
    SELECT w.user_id, w.week_start, COALESCE(w.grid, l.typical_grid)
      FROM athlete_lifestyle_weeks w
      JOIN athlete_lifestyle l ON l.user_id = w.user_id
     CROSS JOIN this_monday m
     WHERE w.week_start > m.monday
),
useful AS (
    SELECT user_id, week_start, grid FROM weeks WHERE grid IS NOT NULL AND position('A' IN grid) > 0
)
SELECT user_id, week_start, grid
  FROM (SELECT user_id, week_start, grid,
               lag(grid) OVER (PARTITION BY user_id ORDER BY week_start) AS before
          FROM useful) ordered
 WHERE before IS NULL OR before <> grid;

INSERT INTO athlete_weeks (user_id, week_start)
SELECT user_id, week_start FROM migrated_grids;

-- Una fascia s (0-11) copre le ore 2s-2s+2: il suo momento, o i due che tocca.
INSERT INTO athlete_week_days (user_id, week_start, weekday, minutes, moments)
SELECT g.user_id, g.week_start, d + 1,
       CASE WHEN count(*) FILTER (WHERE substr(g.grid, d * 12 + s + 1, 1) = 'A') = 0 THEN NULL
            ELSE least(600, 120 * count(*) FILTER (WHERE substr(g.grid, d * 12 + s + 1, 1) = 'A')) END,
       COALESCE(bit_or(CASE WHEN substr(g.grid, d * 12 + s + 1, 1) = 'A' THEN
                    CASE WHEN s <= 4 THEN 1 WHEN s = 5 THEN 2 WHEN s = 6 THEN 6 WHEN s = 7 THEN 4
                         WHEN s = 8 THEN 8 WHEN s = 9 THEN 24 ELSE 16 END END), 0)
  FROM migrated_grids g
 CROSS JOIN generate_series(0, 6) AS d
 CROSS JOIN generate_series(0, 11) AS s
 GROUP BY g.user_id, g.week_start, d;
