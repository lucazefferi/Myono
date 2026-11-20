package app.myono.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Le righe del Cestino (V242), e la copia e il ripristino delle righe di quello che si elimina.
 *
 * <p><b>Copiate con PostgreSQL, guidate dal catalogo.</b> Una riga si copia con {@code to_jsonb} e si rimette con
 * {@code jsonb_populate_recordset}: tutte le colonne che ha oggi, per nome. Una colonna aggiunta da una migrazione dopo
 * l'eliminazione torna vuota (o al suo default, dove la colonna non accetta il vuoto ne serve uno), una tolta si ignora:
 * la copia di venti giorni fa si rimette anche con lo schema di oggi. Le colonne, la chiave primaria e le chiavi esterne di
 * ogni tabella le dice il catalogo, letto una volta per tabella: lo schema cambia solo con un rilascio.
 *
 * <p><b>Un albero per tipo</b> ({@link Tree}): la radice e le righe figlie che il database cancella con lei
 * ({@code ON DELETE CASCADE}), nell'ordine in cui si rimettono. Una figlia nuova che nessun albero nomina sparirebbe dal
 * ripristino senza una parola: {@code TheBinRestoresWhatItKeptIT} confronta gli alberi con il catalogo.
 *
 * <p><b>Le righe di fuori che puntavano dentro</b> ({@code ON DELETE SET NULL}: la seduta storica che puntava alla scheda,
 * il risultato di una gara che puntava all'allenamento) si ricordano per id e si ricollegano al ripristino, solo dove il
 * collegamento è ancora vuoto. Tranne la seduta in programma chiusa da un allenamento: la riapre e la richiude il suo evento.
 *
 * <p><b>E quello che nel frattempo è sparito</b>: una colonna che punta fuori dall'albero (la scheda di una seduta,
 * eliminata dopo) torna vuota se la riga a cui puntava non c'è più; una riga che non può stare senza la sua (un giorno di un
 * piano chiuso e cancellato) non torna. Il ripristino non fallisce per quello che l'atleta ha tolto dopo.
 */
@Repository
public class TrashRepository {

    /** Una tabella dell'albero, la colonna che la lega al padre ({@code null} per la radice) e le sue figlie. */
    public record Tree(String table, String parentColumn, List<Tree> children) {
        public Tree {
            children = children == null ? List.of() : List.copyOf(children);
        }

        /** Questa tabella e tutte quelle sotto, la radice per prima: l'ordine in cui si rimettono. */
        public List<Tree> inOrder() {
            List<Tree> all = new ArrayList<>();
            all.add(this);
            children.forEach(child -> all.addAll(child.inOrder()));
            return all;
        }
    }

    /**
     * Un allenamento: la riga dello storico con le sue fonti, i suoi giri e il secondo per secondo. Anche il secondo per
     * secondo, dalla revisione del 20/11: il file {@code .FIT} da cui viene si cancella dopo l'import, e lo stesso file
     * ricaricato è un doppio rifiutato - lasciato fuori, i grafici di un allenamento ripristinato erano persi per sempre.
     */
    public static final Tree ACTIVITY = new Tree("activities", null, List.of(
            new Tree("activity_sources", "activity_id", null),
            new Tree("activity_laps", "activity_id", null),
            new Tree("telemetry_samples", "activity_id", null)));

    /** La seduta fatta nell'app: gli esercizi con le serie, i blocchi con le ripetute. */
    public static final Tree SESSION = new Tree("workout_sessions", null, List.of(
            new Tree("workout_exercise_notes", "session_id", List.of(
                    new Tree("workout_set_logs", "exercise_note_id", null))),
            new Tree("workout_blocks", "session_id", List.of(
                    new Tree("workout_block_reps", "block_id", null)))));

    /** Un pasto con i suoi alimenti. */
    public static final Tree MEAL = new Tree("nutrition_entries", null, List.of(
            new Tree("nutrition_entry_items", "entry_id", null)));

    /** Una scheda: esercizi e serie, blocchi e serie dei blocchi, e i posti che aveva nei piani e nei test. */
    public static final Tree CARD = new Tree("training_plans", null, List.of(
            new Tree("training_plan_exercises", "plan_id", List.of(
                    new Tree("training_plan_sets", "exercise_id", null))),
            new Tree("training_plan_blocks", "plan_id", List.of(
                    new Tree("training_plan_block_sets", "block_id", null))),
            new Tree("macro_cycle_days", "plan_id", null),
            new Tree("macro_cycle_cards", "plan_id", null),
            new Tree("test_load_answers", "plan_id", null)));

    /** Il piano alimentare: una riga, il documento intero dentro. */
    public static final Tree DIET_PLAN = new Tree("diet_plans", null, null);

    /**
     * I collegamenti da fuori che il ripristino rimette: la tabella, la colonna, la tabella dell'albero a cui punta, e se la
     * riga ha l'atleta (che allora sta nella condizione). Scritti qui e non letti dal catalogo, perché la tabella e la
     * colonna entrano nel testo SQL: solo questi. {@code TheBinRestoresWhatItKeptIT} li confronta con il catalogo.
     */
    private record Link(String table, String column, String target, boolean byAthlete) {
    }

    private static final List<Link> LINKS = List.of(
            new Link("workout_sessions", "plan_id", "training_plans", true),
            new Link("planned_sessions", "plan_id", "training_plans", true),
            new Link("workout_exercise_notes", "plan_exercise_id", "training_plan_exercises", false),
            new Link("athlete_events", "activity_id", "activities", true));

    /**
     * I collegamenti da fuori che non si rimettono a mano: la seduta in programma chiusa da un allenamento la richiude
     * l'evento del ripristino ({@code ActivityImportedEvent}), e un import di un file è un registro, non un collegamento.
     */
    private static final Set<String> RELINKED_BY_EVENTS = Set.of("planned_sessions.done_activity_id",
            "import_jobs.activity_id", "import_jobs.onto_activity_id");

    /** Ogni chiave da fuori che si svuota all'eliminazione e che il Cestino conosce, come «tabella.colonna», per la prova. */
    public static Set<String> knownPointers() {
        Set<String> all = new java.util.TreeSet<>(RELINKED_BY_EVENTS);
        LINKS.forEach(link -> all.add(link.table() + "." + link.column()));
        return all;
    }

    /** Il riepilogo di una riga del Cestino, senza la copia. */
    public record Item(UUID id, String kind, String title, String summary, Instant happenedAt, Instant deletedAt) {
    }

    /** Quello che il catalogo dice di una tabella. */
    private record TableShape(List<String> columns, String primaryKey, List<String> keyColumns,
            List<OutsideKey> outsideKeys, boolean hasId) {
    }

    /** Una chiave esterna verso un'altra tabella: le colonne di qui, la tabella e le colonne di là, e se può restare vuota. */
    private record OutsideKey(List<String> columns, String target, List<String> targetColumns, boolean nullable) {
    }

    private final JdbcTemplate jdbc;
    private final Map<String, TableShape> shapes = new ConcurrentHashMap<>();

    public TrashRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ---------- la copia ----------

    /**
     * Le righe dell'albero sotto le radici date, e i collegamenti da fuori: il documento da salvare, in JSON. Le radici sono
     * già dell'atleta (le sceglie il chiamante con il suo id); le figlie si trovano dai padri.
     */
    public String capture(Tree tree, List<UUID> rootIds) {
        List<String> tables = new ArrayList<>();
        List<String> links = new ArrayList<>();
        captureInto(tree, rootIds, tables, links);
        return "{\"tables\":[" + String.join(",", tables) + "],\"links\":[" + String.join(",", links) + "]}";
    }

    private void captureInto(Tree node, List<UUID> parentIds, List<String> tables, List<String> links) {
        if (parentIds.isEmpty()) {
            return;
        }
        String column = node.parentColumn() == null ? "id" : node.parentColumn();
        String[] ids = SqlArrays.uuids(parentIds);
        String rows = jdbc.queryForObject("SELECT coalesce(jsonb_agg(to_jsonb(t)), '[]'::jsonb)::text FROM "
                + node.table() + " t WHERE t." + column + " = ANY(CAST(? AS uuid[]))", String.class, (Object) ids);
        tables.add("{\"table\":\"" + node.table() + "\",\"rows\":" + rows + "}");
        TableShape shape = shape(node.table());
        List<UUID> mine = shape.hasId()
                ? jdbc.queryForList("SELECT id FROM " + node.table() + " WHERE " + column + " = ANY(CAST(? AS uuid[]))", UUID.class, (Object) ids)
                : List.of();
        for (Link link : LINKS) {
            if (!link.target().equals(node.table()) || mine.isEmpty()) {
                continue;
            }
            jdbc.query("SELECT " + link.column() + " AS v, jsonb_agg(id)::text AS ids FROM " + link.table()
                    + " WHERE " + link.column() + " = ANY(CAST(? AS uuid[])) GROUP BY " + link.column(), rs -> {
                        links.add("{\"table\":\"" + link.table() + "\",\"column\":\"" + link.column()
                                + "\",\"value\":\"" + rs.getObject("v") + "\",\"ids\":" + rs.getString("ids") + "}");
                    }, (Object) SqlArrays.uuids(mine));
        }
        for (Tree child : node.children()) {
            captureInto(child, mine, tables, links);
        }
    }

    // ---------- il ripristino ----------

    /**
     * Rimette le righe del documento, tabella per tabella nell'ordine in cui sono state copiate, e i collegamenti da fuori.
     * Una riga che c'è ancora (l'allenamento dell'orologio sopravvissuto alla seduta eliminata) torna com'era. Una violazione
     * di un altro vincolo - lo stesso allenamento rimandato dal telefono dopo l'eliminazione - sale al chiamante.
     */
    public void restore(UUID userId, String payload) {
        List<String> tables = jdbc.queryForList(
                "SELECT e->>'table' FROM jsonb_array_elements(?::jsonb->'tables') e", String.class, payload);
        for (int index = 0; index < tables.size(); index++) {
            String table = tables.get(index);
            requireKnown(table);
            Set<String> written = Set.copyOf(jdbc.queryForList(KEYS_IN_THE_COPY, String.class, payload, index));
            if (!written.isEmpty()) {
                jdbc.update(insertOf(table, Set.copyOf(tables), written), payload, index);
            }
        }
        jdbc.query("SELECT e->>'table' AS t, e->>'column' AS c, e->>'value' AS v, e->'ids' AS ids"
                + " FROM jsonb_array_elements(?::jsonb->'links') e",
                (org.springframework.jdbc.core.RowCallbackHandler) rs -> relink(userId, rs.getString("t"), rs.getString("c"),
                        rs.getString("v"), rs.getString("ids")), payload);
    }

    /**
     * Rimette un collegamento da fuori - la colonna di una riga che puntava dentro alla copia - solo dove è ancora vuoto.
     * La tabella e la colonna vengono dalla copia, cioè da noi, e si controllano lo stesso contro il catalogo prima di
     * entrare nel testo; il valore e gli id passano come parametri. Pubblico per la prova delle eccezioni di SpotBugs
     * ({@code TheExceptedQueriesGlueNoTextTest}), che lo chiama con valori riconoscibili.
     */
    public void relink(UUID userId, String table, String column, String value, String ids) {
        Link link = LINKS.stream().filter(known -> known.table().equals(table) && known.column().equals(column))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Not a link of the bin: " + table + "." + column));
        if (link.byAthlete()) {
            jdbc.update("UPDATE " + link.table() + " SET " + link.column() + " = ?::uuid WHERE " + link.column() + " IS NULL"
                    + " AND id IN (SELECT (jsonb_array_elements_text(?::jsonb))::uuid) AND user_id = ?", value, ids, userId);
        } else {
            jdbc.update("UPDATE " + link.table() + " SET " + link.column() + " = ?::uuid WHERE " + link.column() + " IS NULL"
                    + " AND id IN (SELECT (jsonb_array_elements_text(?::jsonb))::uuid)", value, ids);
        }
    }

    /** Le colonne che la copia di una tabella ha scritto: le chiavi delle sue righe. */
    private static final String KEYS_IN_THE_COPY = "SELECT DISTINCT k FROM jsonb_array_elements(?::jsonb->'tables'->(?::int)->'rows') r,"
            + " jsonb_object_keys(r) k";

    /**
     * L'{@code INSERT} di una tabella dalla copia: le colonne di oggi che la copia ha scritto, quelle che puntano fuori
     * dall'albero svuotate se la riga di là non c'è più (o la riga lasciata fuori, se non può stare senza), e sulla chiave
     * primaria la riga che c'è ancora torna com'era.
     *
     * <p><b>Solo le colonne che la copia ha</b> (revisione del 20/11): una colonna aggiunta da una migrazione dopo
     * l'eliminazione, letta da {@code jsonb_populate_recordset}, sarebbe un NULL scritto, e un NULL scritto non prende il
     * default - con un {@code NOT NULL DEFAULT} ogni copia più vecchia della migrazione non si ripristinava più. Lasciata
     * fuori dall'{@code INSERT}, la mette PostgreSQL con il suo default. E una tabella senza chiave primaria (il secondo per
     * secondo) entra solo se il padre non ha già le sue righe.
     */
    private String insertOf(String table, Set<String> inTheCopy, Set<String> written) {
        TableShape shape = shape(table);
        List<String> columns = shape.columns().stream().filter(written::contains).toList();
        List<String> filters = new ArrayList<>();
        Map<String, String> values = new LinkedHashMap<>();
        columns.forEach(column -> values.put(column, "r." + column));
        for (OutsideKey key : shape.outsideKeys()) {
            if (inTheCopy.contains(key.target()) || "users".equals(key.target()) || !columns.containsAll(key.columns())) {
                continue;
            }
            List<String> match = new ArrayList<>();
            for (int i = 0; i < key.columns().size(); i++) {
                match.add("x." + key.targetColumns().get(i) + " = r." + key.columns().get(i));
            }
            String exists = "EXISTS (SELECT 1 FROM " + key.target() + " x WHERE " + String.join(" AND ", match) + ")";
            if (key.nullable()) {
                for (String column : key.columns()) {
                    if (!"user_id".equals(column)) {
                        values.put(column, "CASE WHEN " + exists + " THEN r." + column + " END");
                    }
                }
            } else {
                filters.add(exists);
            }
        }
        String parent = parentColumnOf(table);
        if (shape.primaryKey() == null && parent != null) {
            filters.add("NOT EXISTS (SELECT 1 FROM " + table + " x WHERE x." + parent + " = r." + parent + ")");
        }
        String updates = columns.stream().filter(column -> !shape.keyColumns().contains(column))
                .map(column -> column + " = EXCLUDED." + column).collect(Collectors.joining(", "));
        return "INSERT INTO " + table + " (" + String.join(", ", columns) + ") OVERRIDING SYSTEM VALUE SELECT "
                + String.join(", ", values.values())
                + " FROM jsonb_populate_recordset(NULL::" + table + ", (?::jsonb->'tables'->(?::int)->'rows')) r"
                + (filters.isEmpty() ? "" : " WHERE " + String.join(" AND ", filters))
                + (shape.primaryKey() == null ? ""
                        : " ON CONFLICT ON CONSTRAINT " + shape.primaryKey()
                                + (updates.isEmpty() ? " DO NOTHING" : " DO UPDATE SET " + updates));
    }

    /** La colonna che lega una tabella al suo padre in uno degli alberi, o {@code null} per una radice. */
    private static String parentColumnOf(String table) {
        return java.util.stream.Stream.of(ACTIVITY, SESSION, MEAL, CARD, DIET_PLAN).flatMap(tree -> tree.inOrder().stream())
                .filter(node -> node.table().equals(table)).map(Tree::parentColumn).filter(java.util.Objects::nonNull)
                .findFirst().orElse(null);
    }

    // ---------- le righe del Cestino ----------

    public void save(UUID id, UUID userId, String kind, String title, String summary, Instant happenedAt, String payload) {
        jdbc.update("""
                INSERT INTO trash_items (id, user_id, kind, title, summary, happened_at, payload)
                VALUES (?, ?, ?, ?, ?, ?, ?::jsonb)
                """, id, userId, kind, title, summary, happenedAt == null ? null : Timestamp.from(happenedAt), payload);
    }

    /** Quello che l'atleta ha eliminato da {@code since} in poi, il più recente per primo; al più {@code most}. */
    public List<Item> list(UUID userId, Instant since, int most) {
        return jdbc.query("""
                SELECT id, kind, title, summary, happened_at, deleted_at FROM trash_items
                WHERE user_id = ? AND deleted_at >= ? ORDER BY deleted_at DESC, id LIMIT ?
                """, (rs, n) -> new Item(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("title"),
                rs.getString("summary"),
                rs.getTimestamp("happened_at") == null ? null : rs.getTimestamp("happened_at").toInstant(),
                rs.getTimestamp("deleted_at").toInstant()), userId, Timestamp.from(since), most);
    }


    /** Il tipo e la copia di una riga dell'atleta, presa sotto lucchetto: due «Ripristina» non la rimettono due volte. */
    public Optional<Map.Entry<String, String>> takeForRestore(UUID userId, UUID id, Instant since) {
        return jdbc.query("""
                SELECT kind, payload::text AS payload FROM trash_items
                WHERE id = ? AND user_id = ? AND deleted_at >= ? FOR UPDATE
                """, rs -> rs.next() ? Optional.of(Map.entry(rs.getString("kind"), rs.getString("payload")))
                        : Optional.<Map.Entry<String, String>>empty(), id, userId, Timestamp.from(since));
    }

    public boolean delete(UUID userId, UUID id) {
        return jdbc.update("DELETE FROM trash_items WHERE id = ? AND user_id = ?", id, userId) > 0;
    }

    /**
     * Le copie che hanno righe del telefono - un allenamento di Salute o di Health Connect, o una sua osservazione -
     * se ne vanno con il consenso ritirato (revisione del 20/11): ripristinate dopo il ritiro, rimettevano nel database dati
     * del telefono senza un consenso a tenerli. La copia intera, anche dove c'è un orologio accanto: il Cestino è una
     * comodità, il ritiro un diritto.
     */
    private static final String FORGET_THE_PHONE = """
            DELETE FROM trash_items t WHERE t.user_id = ? AND EXISTS (
                SELECT 1 FROM jsonb_array_elements(t.payload->'tables') tab, jsonb_array_elements(tab->'rows') r
                WHERE (tab->>'table' = 'activities' AND r->>'source' IN ('HEALTHKIT', 'HEALTH_CONNECT'))
                   OR (tab->>'table' = 'activity_sources' AND r->>'provider' IN ('HEALTHKIT', 'HEALTH_CONNECT')))
            """;

    /** Gli allenamenti a meno della finestra da quelli dati, che non sono loro: la disciplina di ognuno e di chi gli sta accanto. */
    private static final String NEIGHBOURS = """
            SELECT r.sport_type AS mine, a.sport_type AS theirs
            FROM activities r JOIN activities a ON a.user_id = r.user_id AND NOT (a.id = ANY(CAST(? AS uuid[])))
                 AND a.start_time > r.start_time - make_interval(secs => ?) AND a.start_time < r.start_time + make_interval(secs => ?)
            WHERE r.user_id = ? AND r.id = ANY(CAST(? AS uuid[]))
            """;

    /**
     * Se uno degli allenamenti dati ha accanto, a meno della finestra, un altro allenamento della stessa disciplina: il
     * ripristino che li rimette tutti e due farebbe due righe che la regola dell'ora vuole una (revisione del 20/11).
     */
    public boolean sameDisciplineWithinTheHour(UUID userId, List<UUID> restored, java.time.Duration window) {
        if (restored.isEmpty()) {
            return false;
        }
        String[] ids = SqlArrays.uuids(restored);
        long seconds = window.toSeconds();
        return jdbc.query(NEIGHBOURS, (rs, n) -> app.myono.model.SportType.normalize(rs.getString("mine"))
                == app.myono.model.SportType.normalize(rs.getString("theirs")), (Object) ids, seconds, seconds, userId,
                (Object) ids).contains(true);
    }

    public int forgetThePhone(UUID userId) {
        return jdbc.update(FORGET_THE_PHONE, userId);
    }

    public int deleteAll(UUID userId) {
        return jdbc.update("DELETE FROM trash_items WHERE user_id = ?", userId);
    }

    /** La pulizia della notte, una fetta: le righe eliminate prima di {@code before}. */
    public int purgeSlice(Instant before, int slice) {
        return jdbc.update("""
                DELETE FROM trash_items WHERE id IN (
                    SELECT id FROM trash_items WHERE deleted_at < ? ORDER BY deleted_at LIMIT ?)
                """, Timestamp.from(before), slice);
    }

    private static final String DIET_PLANS_OF = "SELECT count(*) FROM diet_plans WHERE user_id = ?";

    /** Quanti piani alimentari ha l'atleta: il piano si rimette solo dove non ce n'è un altro. */
    public int dietPlansOf(UUID userId) {
        Integer count = jdbc.queryForObject(DIET_PLANS_OF, Integer.class, userId);
        return count == null ? 0 : count;
    }

    // ---------- quello che la riga del Cestino dice ----------

    /** Un allenamento come la riga del Cestino lo dice: dalla riga dello storico e, se c'è, dalla seduta dell'app. */
    public record WorkoutFacts(String title, String sport, Instant startedAt, Integer durationSeconds,
            java.math.BigDecimal distanceMeters, int sets, java.math.BigDecimal tonnageKg) {
    }

    private static final String ACTIVITY_FACTS = """
            SELECT title, sport_type, start_time, duration_s, distance_m FROM activities WHERE id = ? AND user_id = ?
            """;

    private static final String SESSION_FACTS = """
            SELECT s.plan_name, s.sport, s.started_at,
                   CAST(EXTRACT(EPOCH FROM (s.finished_at - s.started_at)) AS integer) AS duration_s,
                   s.distance_m,
                   (SELECT count(*) FROM workout_exercise_notes n JOIN workout_set_logs l ON l.exercise_note_id = n.id
                    WHERE n.session_id = s.id AND l.completed) AS sets,
                   (SELECT coalesce(sum(l.weight_kg * CAST(l.reps AS integer)), 0)
                    FROM workout_exercise_notes n JOIN workout_set_logs l ON l.exercise_note_id = n.id
                    WHERE n.session_id = s.id AND l.completed AND l.reps ~ '^[0-9]{1,4}$' AND l.weight_kg IS NOT NULL)
                       AS tonnage
            FROM workout_sessions s WHERE s.id = ? AND s.user_id = ?
            """;

    /**
     * Quello che la riga del Cestino dice di un allenamento: il nome, lo sport, quando, quanto, e le serie e il tonnellaggio
     * della seduta dell'app (le serie spuntate, il carico per le ripetute scritte come numero).
     */
    public WorkoutFacts workoutFacts(UUID userId, UUID activityId, UUID sessionId) {
        WorkoutFacts fromActivity = activityId == null ? null : jdbc.query(ACTIVITY_FACTS, rs -> rs.next()
                ? new WorkoutFacts(rs.getString("title"), rs.getString("sport_type"),
                        rs.getTimestamp("start_time").toInstant(), (Integer) rs.getObject("duration_s"),
                        rs.getBigDecimal("distance_m"), 0, java.math.BigDecimal.ZERO)
                : null, activityId, userId);
        WorkoutFacts fromSession = sessionId == null ? null : jdbc.query(SESSION_FACTS, rs -> rs.next()
                ? new WorkoutFacts(rs.getString("plan_name"), rs.getString("sport"),
                        rs.getTimestamp("started_at").toInstant(), (Integer) rs.getObject("duration_s"),
                        rs.getBigDecimal("distance_m"), rs.getInt("sets"), rs.getBigDecimal("tonnage"))
                : null, sessionId, userId);
        if (fromActivity == null) {
            return fromSession;
        }
        if (fromSession == null) {
            return fromActivity;
        }
        // La riga dello storico ha i numeri dell'orologio, quando c'è; la seduta il nome, le serie e il carico.
        return new WorkoutFacts(fromActivity.title() != null ? fromActivity.title() : fromSession.title(),
                fromActivity.sport(), fromActivity.startedAt(), fromActivity.durationSeconds(),
                fromActivity.distanceMeters(), fromSession.sets(), fromSession.tonnageKg());
    }

    /** Un pasto: le parole, le calorie, quando è stato scritto. */
    public record MealFacts(String description, Integer kcal, Instant writtenAt) {
    }

    private static final String MEAL_FACTS = """
            SELECT description, kcal, created_at FROM nutrition_entries WHERE id = ? AND user_id = ?
            """;

    public Optional<MealFacts> mealFacts(UUID userId, UUID entryId) {
        return jdbc.query(MEAL_FACTS, rs -> rs.next()
                ? Optional.of(new MealFacts(rs.getString("description"), (Integer) rs.getObject("kcal"),
                        rs.getTimestamp("created_at").toInstant()))
                : Optional.<MealFacts>empty(), entryId, userId);
    }

    /** Una scheda: il nome, lo sport, quanti esercizi e quante serie. */
    public record CardFacts(String name, String sport, int exercises, int sets) {
    }

    private static final String CARD_FACTS = """
            SELECT p.name, p.sport,
                   (SELECT count(*) FROM training_plan_exercises e WHERE e.plan_id = p.id) AS exercises,
                   (SELECT count(*) FROM training_plan_exercises e JOIN training_plan_sets s ON s.exercise_id = e.id
                    WHERE e.plan_id = p.id) AS sets
            FROM training_plans p WHERE p.id = ? AND p.user_id = ?
            """;

    public Optional<CardFacts> cardFacts(UUID userId, UUID planId) {
        return jdbc.query(CARD_FACTS, rs -> rs.next()
                ? Optional.of(new CardFacts(rs.getString("name"), rs.getString("sport"), rs.getInt("exercises"),
                        rs.getInt("sets")))
                : Optional.<CardFacts>empty(), planId, userId);
    }

    /** Il piano alimentare: le sue righe (di solito una) e le calorie della più recente. */
    public record DietFacts(List<UUID> ids, Integer kcal, Instant writtenAt) {
        public DietFacts {
            ids = ids == null ? null : java.util.Collections.unmodifiableList(new ArrayList<>(ids));
        }
    }

    private static final String DIET_IDS = "SELECT id FROM diet_plans WHERE user_id = ? ORDER BY created_at DESC, id";
    private static final String DIET_LATEST = """
            SELECT kcal, created_at FROM diet_plans WHERE user_id = ? ORDER BY created_at DESC, id LIMIT 1
            """;

    public DietFacts dietFacts(UUID userId) {
        List<UUID> ids = jdbc.queryForList(DIET_IDS, UUID.class, userId);
        return jdbc.query(DIET_LATEST, rs -> rs.next()
                ? new DietFacts(ids, (Integer) rs.getObject("kcal"), rs.getTimestamp("created_at").toInstant())
                : new DietFacts(ids, null, null), userId);
    }

    private static final String ROOT_IDS = """
            SELECT CAST(r->>'id' AS uuid) FROM jsonb_array_elements(CAST(? AS jsonb)->'tables') t,
                 jsonb_array_elements(t->'rows') r
            WHERE t->>'table' = ?
            """;

    /** Gli id delle righe di una tabella dentro una copia: gli allenamenti da annunciare dopo il ripristino. */
    public List<UUID> idsIn(String payload, String table) {
        return jdbc.queryForList(ROOT_IDS, UUID.class, payload, table);
    }

    // ---------- il catalogo ----------

    /** Le tabelle che un albero può nominare: il nome entra nel SQL, quindi solo questi. */
    private static final Set<String> KNOWN = java.util.stream.Stream.of(ACTIVITY, SESSION, MEAL, CARD, DIET_PLAN)
            .flatMap(tree -> tree.inOrder().stream()).map(Tree::table).collect(Collectors.toUnmodifiableSet());

    private static void requireKnown(String table) {
        if (!KNOWN.contains(table)) {
            throw new IllegalArgumentException("Not a table of the bin: " + table);
        }
    }

    private TableShape shape(String table) {
        return shapes.computeIfAbsent(table, this::readShape);
    }

    private TableShape readShape(String table) {
        List<String> columns = jdbc.queryForList("""
                SELECT attname FROM pg_attribute
                WHERE attrelid = ?::regclass AND attnum > 0 AND NOT attisdropped AND attgenerated = ''
                ORDER BY attnum
                """, String.class, table);
        List<Map<String, Object>> pk = jdbc.queryForList("""
                SELECT c.conname AS name, array_to_string(ARRAY(
                    SELECT a.attname FROM unnest(c.conkey) k JOIN pg_attribute a
                      ON a.attrelid = c.conrelid AND a.attnum = k), ',') AS cols
                FROM pg_constraint c WHERE c.conrelid = ?::regclass AND c.contype = 'p'
                """, table);
        List<OutsideKey> outside = jdbc.query("""
                SELECT c.confrelid::regclass::text AS target,
                       array_to_string(ARRAY(SELECT a.attname FROM unnest(c.conkey) WITH ORDINALITY k(n, o)
                           JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = k.n ORDER BY k.o), ',') AS cols,
                       array_to_string(ARRAY(SELECT a.attname FROM unnest(c.confkey) WITH ORDINALITY k(n, o)
                           JOIN pg_attribute a ON a.attrelid = c.confrelid AND a.attnum = k.n ORDER BY k.o), ',') AS tcols,
                       bool_and(NOT a2.attnotnull OR a2.attname = 'user_id') AS nullable
                FROM pg_constraint c
                JOIN pg_attribute a2 ON a2.attrelid = c.conrelid AND a2.attnum = ANY(c.conkey)
                WHERE c.conrelid = ?::regclass AND c.contype = 'f'
                GROUP BY c.oid, c.confrelid, c.conkey, c.confkey, c.conrelid
                """, (rs, n) -> new OutsideKey(List.of(rs.getString("cols").split(",")), rs.getString("target"),
                List.of(rs.getString("tcols").split(",")), rs.getBoolean("nullable")), table);
        // Una tabella senza chiave primaria (il secondo per secondo, un'ipertabella) non ha un vincolo su cui ritrovare la riga.
        return pk.isEmpty()
                ? new TableShape(columns, null, List.of(), outside, columns.contains("id"))
                : new TableShape(columns, (String) pk.get(0).get("name"),
                        List.of(((String) pk.get(0).get("cols")).split(",")), outside, columns.contains("id"));
    }

}
