package app.myono.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;

import java.io.IOException;
import java.lang.reflect.Array;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.Invocation;
import org.springframework.jdbc.core.JdbcTemplate;

import app.myono.dto.PhoneHistoryView.Unit;
import app.myono.model.PhoneFigure;
import app.myono.model.TelemetryMetric;
import app.myono.repository.AccountResetRepository;
import app.myono.repository.NutritionHistoryRepository;
import app.myono.repository.PhoneHistoryRepository;
import app.myono.repository.TelemetryQueryRepository;
import app.myono.repository.TrainingHistoryRepository;
import app.myono.repository.TrashRepository;

/**
 * Un'eccezione di SpotBugs per una query costruita vale solo se i dati passano come segnaposto (13/11). Luca, alla
 * domanda sulle nove query rimaste dopo il lotto della sicurezza: <i>«Approva le solo se usiamo dei segnaposto non
 * dobbiamo mai scatenare direttamente i dati dell'utente o input»</i>.
 *
 * <p>Si prova sul comportamento, non sul sorgente: ogni metodo con l'eccezione si chiama con un {@code JdbcTemplate}
 * finto e valori riconoscibili (un id, una disciplina scritta come una sentinella, date e numeri che nessuna query
 * contiene), per ogni valore degli enum che sceglie i pezzi del testo; e nessuno di quei valori compare nel testo SQL,
 * mentre ognuno arriva fra i parametri. La prima versione cercava nel sorgente un parametro accanto a un «+»: la
 * revisione l'ha lasciata verde con quattro iniezioni vere (un {@code .formatted}, un {@code append}, un metodo di aiuto,
 * un array). Gli overload nuovi li vede SpotBugs, perché ogni eccezione porta la firma intera.
 *
 * <p>E l'elenco è scritto due volte, qui e in {@code spotbugs-exclude.xml}, apposta: ogni eccezione sulle iniezioni,
 * in qualunque forma, deve essere una di queste, così una nuova passa da qui prima di valere. Tranne le tre dei log
 * (13/11), una classe e un metodo con la firma ciascuna, che hanno la loro prova.
 */
class TheExceptedQueriesGlueNoTextTest {

    private static final Path EXCLUDE = Path.of("spotbugs-exclude.xml");

    /** La sola forma di un'eccezione sui log che questa prova lascia passare. */
    private static final Pattern LOG_EXCLUSION = Pattern.compile("(?s)\\s*<Bug pattern=\"CRLF_INJECTION_LOGS\"/>"
            + "\\s*<Class name=\"app\\.myono\\.[\\w.$]+\"/>"
            + "\\s*<Method name=\"\\w+\" params=\"[^\"]+\" returns=\"[^\"]+\"/>\\s*");

    private static final UUID ATHLETE = UUID.fromString("5e471e11-a000-4000-8000-00000000a7e1");
    private static final UUID ACTIVITY = UUID.fromString("5e471e11-b000-4000-8000-0000000000b2");
    private static final String SPORT = "SENTINELLA_SPORT";
    private static final LocalDate SINCE = LocalDate.of(2031, 3, 17);
    private static final LocalDate UNTIL = LocalDate.of(2031, 4, 19);
    private static final LocalDate WEEK = LocalDate.of(2031, 4, 12);
    private static final LocalDate MONTH = LocalDate.of(2031, 3, 22);
    private static final Instant FROM = Instant.parse("2031-03-17T05:43:21Z");
    private static final int LIMIT = 987_651;
    private static final int OFFSET = 123_457;
    private static final String PAYLOAD = "{\"tables\":[],\"links\":[],\"sentinella\":\"COPIA_SENTINELLA\"}";
    private static final String LINKED = "5e471e11-c000-4000-8000-0000000000c3";
    private static final String LINKED_IDS = "[\"5e471e11-d000-4000-8000-0000000000d4\"]";

    /** Una chiamata: il metodo, come il filtro lo nomina, e i valori che gli si danno. */
    private record Call(String method, Function<JdbcTemplate, Object> run, List<Object> values) {
    }

    /** Ogni metodo con l'eccezione, con ogni valore degli enum che scelgono il testo. */
    private static List<Call> calls() {
        List<Call> calls = new ArrayList<>();
        calls.add(new Call("AccountResetRepository.takeTheGates(java.util.UUID)",
                jdbc -> new AccountResetRepository(jdbc).takeTheGates(ATHLETE), List.of(ATHLETE)));
        calls.add(new Call("AccountResetRepository.deleteRecordedDataOf(java.util.UUID)",
                jdbc -> new AccountResetRepository(jdbc).deleteRecordedDataOf(ATHLETE), List.of(ATHLETE)));
        calls.add(new Call("TrainingHistoryRepository.findPage(java.util.UUID,int,int)",
                jdbc -> new TrainingHistoryRepository(jdbc).findPage(ATHLETE, LIMIT, OFFSET),
                List.of(ATHLETE, LIMIT, OFFSET)));
        calls.add(new Call("TrainingHistoryRepository.findPage(java.util.UUID,java.lang.String,int,int)",
                jdbc -> new TrainingHistoryRepository(jdbc).findPage(ATHLETE, SPORT, LIMIT, OFFSET),
                List.of(ATHLETE, SPORT, LIMIT, OFFSET)));
        calls.add(new Call("TrainingHistoryRepository.findSince(java.util.UUID,java.time.Instant,int)",
                jdbc -> new TrainingHistoryRepository(jdbc).findSince(ATHLETE, FROM, LIMIT),
                List.of(ATHLETE, FROM, LIMIT)));
        for (PhoneFigure figure : PhoneFigure.values()) {
            calls.add(new Call("PhoneHistoryRepository.averages(java.util.UUID,app.myono.model.PhoneFigure,"
                    + "java.time.LocalDate,java.time.LocalDate,java.time.LocalDate,java.time.LocalDate)",
                    jdbc -> new PhoneHistoryRepository(jdbc).averages(ATHLETE, figure, SINCE, UNTIL, WEEK, MONTH),
                    List.of(ATHLETE, SINCE, UNTIL, WEEK, MONTH)));
            calls.add(new Call("PhoneHistoryRepository.lastDay(java.util.UUID,app.myono.model.PhoneFigure,"
                    + "java.time.LocalDate,java.time.LocalDate)",
                    jdbc -> new PhoneHistoryRepository(jdbc).lastDay(ATHLETE, figure, SINCE, UNTIL),
                    List.of(ATHLETE, SINCE, UNTIL)));
            for (Unit unit : Unit.values()) {
                calls.add(new Call("PhoneHistoryRepository.points(java.util.UUID,app.myono.model.PhoneFigure,"
                        + "java.time.LocalDate,java.time.LocalDate,app.myono.dto.PhoneHistoryView$Unit)",
                        jdbc -> new PhoneHistoryRepository(jdbc).points(ATHLETE, figure, SINCE, UNTIL, unit),
                        List.of(ATHLETE, SINCE, UNTIL)));
            }
        }
        for (Unit unit : Unit.values()) {
            calls.add(new Call("NutritionHistoryRepository.points(java.util.UUID,java.time.LocalDate,"
                    + "java.time.LocalDate,app.myono.dto.PhoneHistoryView$Unit)",
                    jdbc -> new NutritionHistoryRepository(jdbc).points(ATHLETE, SINCE, UNTIL, unit),
                    List.of(ATHLETE, SINCE, UNTIL)));
        }
        for (TelemetryMetric metric : TelemetryMetric.values()) {
            // The slope is computed from the others and never queried (13/12, Grade).
            if (metric.derived()) {
                continue;
            }
            calls.add(new Call("TelemetryQueryRepository.readSeries(java.util.UUID,java.util.UUID,"
                    + "app.myono.model.TelemetryMetric)",
                    jdbc -> new TelemetryQueryRepository(jdbc).readSeries(ACTIVITY, ATHLETE, metric),
                    List.of(ACTIVITY, ATHLETE)));
        }
        // Il Cestino (20/11): la copia di un albero, il ripristino di una copia, un collegamento rimesso.
        calls.add(new Call("TrashRepository.captureInto(app.myono.repository.TrashRepository$Tree,java.util.List,"
                + "java.util.List,java.util.List)",
                jdbc -> new TrashRepository(jdbc).capture(TrashRepository.ACTIVITY, List.of(ACTIVITY)),
                List.of(ACTIVITY.toString())));
        calls.add(new Call("TrashRepository.restore(java.util.UUID,java.lang.String)",
                jdbc -> { new TrashRepository(jdbc).restore(ATHLETE, PAYLOAD); return null; }, List.of(PAYLOAD)));
        calls.add(new Call("TrashRepository.relink(java.util.UUID,java.lang.String,java.lang.String,java.lang.String,"
                + "java.lang.String)",
                jdbc -> { new TrashRepository(jdbc).relink(ATHLETE, "workout_sessions", "plan_id", LINKED, LINKED_IDS);
                    return null; }, List.of(ATHLETE, LINKED, LINKED_IDS)));
        return calls;
    }

    @Test
    @DisplayName("ogni valore dato ai metodi con l'eccezione arriva come parametro, e nessuno è scritto nel testo SQL")
    void everyValueIsAPlaceholder() {
        List<String> problems = new ArrayList<>();
        for (Call call : calls()) {
            JdbcTemplate jdbc = mock(JdbcTemplate.class);
            try {
                call.run().apply(jdbc);
            } catch (RuntimeException ignored) {
                // il finto risponde null: conta quello che il metodo gli ha chiesto, non cosa ne fa dopo
            }
            List<String> texts = new ArrayList<>();
            List<Object> parameters = new ArrayList<>();
            for (Invocation invocation : mockingDetails(jdbc).getInvocations()) {
                boolean first = true;
                for (Object argument : invocation.getRawArguments()) {
                    if (first && argument instanceof String sql) {
                        texts.add(sql);
                    } else {
                        flatten(argument, parameters);
                    }
                    first = false;
                }
            }
            if (texts.isEmpty()) {
                problems.add(call.method() + ": nessuna query arrivata al JdbcTemplate");
            }
            for (Object value : call.values()) {
                for (String text : texts) {
                    if (text.contains(String.valueOf(value))) {
                        problems.add(call.method() + ": " + value + " è scritto nel testo");
                    }
                }
                if (parameters.stream().noneMatch(parameter -> same(parameter, value))) {
                    problems.add(call.method() + ": " + value + " non è fra i parametri");
                }
            }
        }
        assertThat(problems).as("un valore arrivato va nella query come «?», non nel testo").isEmpty();
    }

    @Test
    @DisplayName("le eccezioni sulle iniezioni SQL in spotbugs-exclude.xml sono queste, con la firma, e nessun'altra iniezione passa")
    void theListIsTheSameInBothPlaces() throws IOException {
        String filter = Files.readString(EXCLUDE, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
        Matcher match = Pattern.compile("(?s)<Match>(.*?)</Match>").matcher(filter);
        Pattern recognised = Pattern.compile("(?s)\\s*<Bug pattern=\"SQL_INJECTION_SPRING_JDBC\"/>"
                + "\\s*<Class name=\"app\\.myono\\.repository\\.(\\w+)\"/>"
                + "\\s*<Method name=\"(\\w+)\" params=\"([^\"]+)\" returns=\"[^\"]+\"/>\\s*");
        List<String> written = new ArrayList<>();
        List<String> unrecognised = new ArrayList<>();
        while (match.find()) {
            String body = match.group(1);
            // Le eccezioni dei log (CRLF_INJECTION_LOGS, 13/11) sono un'altra famiglia, con la loro prova
            // (TheLogsCannotBeSplitTest): passa solo la loro forma esatta, una classe e un metodo con la firma intera.
            // Tutto il resto che nomina un'iniezione - anche un CRLF senza classe, o dentro un <Or> - resta qui.
            if (LOG_EXCLUSION.matcher(body).matches()) {
                continue;
            }
            boolean aboutInjection = body.toUpperCase(java.util.Locale.ROOT).contains("SQL")
                    || body.contains("SECURITY") || body.contains("INJECTION");
            if (!aboutInjection) {
                continue;
            }
            Matcher form = recognised.matcher(body);
            if (form.matches()) {
                written.add(form.group(1) + "." + form.group(2) + "(" + form.group(3) + ")");
            } else {
                unrecognised.add(body.strip());
            }
        }
        assertThat(unrecognised).as("un'eccezione sulle iniezioni ha una classe, un metodo e la sua firma intera")
                .isEmpty();
        Set<String> called = new java.util.TreeSet<>();
        calls().forEach(call -> called.add(call.method()));
        assertThat(written).as("un'eccezione nuova si chiama anche qui, con i suoi valori").doesNotHaveDuplicates()
                .containsExactlyInAnyOrderElementsOf(called);
    }

    @Test
    @DisplayName("la prova vede un valore scritto nel testo, e lascia passare un segnaposto")
    void theCheckSeesTheGlue() {
        JdbcTemplate glued = mock(JdbcTemplate.class);
        glued.queryForList("SELECT * FROM x WHERE sport = '" + SPORT + "'");
        JdbcTemplate placeholder = mock(JdbcTemplate.class);
        placeholder.queryForList("SELECT * FROM x WHERE sport = ?", SPORT);

        Map<String, JdbcTemplate> both = new LinkedHashMap<>();
        both.put("incollato", glued);
        both.put("segnaposto", placeholder);
        Map<String, Boolean> inText = new LinkedHashMap<>();
        both.forEach((name, jdbc) -> inText.put(name, mockingDetails(jdbc).getInvocations().stream()
                .anyMatch(invocation -> String.valueOf(invocation.getRawArguments()[0]).contains(SPORT))));
        assertThat(inText).containsEntry("incollato", true).containsEntry("segnaposto", false);
    }

    /** Un parametro, o gli elementi di un array di parametri (i varargs di JdbcTemplate). */
    private static void flatten(Object argument, List<Object> into) {
        if (argument != null && argument.getClass().isArray()) {
            for (int i = 0; i < Array.getLength(argument); i++) {
                flatten(Array.get(argument, i), into);
            }
        } else {
            into.add(argument);
        }
    }

    /** Lo stesso valore, anche quando il metodo l'ha convertito per il driver (un Instant diventa un Timestamp). */
    private static boolean same(Object parameter, Object value) {
        if (value instanceof Instant instant && parameter instanceof Timestamp timestamp) {
            return timestamp.toInstant().equals(instant);
        }
        return value.equals(parameter);
    }
}
