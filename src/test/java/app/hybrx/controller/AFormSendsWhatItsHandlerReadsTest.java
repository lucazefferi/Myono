package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Un handler legge di un modulo solo quello che il modulo gli manda.
 *
 * <p>Un parametro che la pagina non manda arriva nullo, e un handler che lo scrive comunque cancella
 * quello che c'era. Tre volte nello stesso giro, tutte silenziose e tutte viste sull'applicazione
 * vera:
 * <ul>
 *   <li>la nota di un record: la casella ha lasciato la pagina il 22/09, e ogni correzione con la
 *       penna la riscriveva vuota (scan S-143);</li>
 *   <li>la nota della seduta: «Termina» è un modulo accanto a quello della nota, e il server la
 *       leggeva lo stesso - ogni seduta finita la perdeva (S-146);</li>
 *   <li>l'ora e la durata di una gara: il modulo di modifica non le aveva, e correggere il titolo le
 *       azzerava (S-147).</li>
 * </ul>
 *
 * <p>Una prova per tutti i moduli sarebbe rumorosa: molti mandano apposta una parte dei campi a un
 * handler che tratta l'assenza come «lascia stare». Qui ci sono le coppie in cui l'assenza
 * cancellava; una nuova si aggiunge quando se ne trova una.
 *
 * <p><b>E un modulo con due indirizzi.</b> Dal 25/09 il foglio «Fissa una gara o un evento» manda lo
 * stesso modulo a {@code POST /events} («Salva la data», «Fissa la data») e a
 * {@code POST /programma/apri} («Costruisci il programma», per {@code formaction}). Il vecchio modulo
 * del programma aveva nomi suoi - {@code raceOn}, {@code raceName} - e perdeva disciplina, ora,
 * durata e nota: la gara si segnava con il solo nome, sempre di corsa. Qui si guarda anche il verso
 * opposto: ogni campo del passo 1 lo leggono tutti e due gli indirizzi, e ogni campo dei passi 2 e 3
 * lo legge il programma - un campo che nessuno legge e' una domanda la cui risposta si butta.
 */
class AFormSendsWhatItsHandlerReadsTest {

    /** Un attributo {@code name}, non la coda di {@code data-name} o di {@code th:name}. */
    private static final Pattern FIELD = Pattern.compile("(?<![\\w:-])name=\"([^\"]+)\"");

    /**
     * Una casella di durata, che il frammento {@code fragments/time-box} scrive con il nome dato come
     * primo argomento: nel sorgente della pagina il suo {@code name=} non c'e'.
     */
    private static final Pattern DURATION_BOX = Pattern.compile("time-box :: (?:box|textBox|formBox)\\('([^']+)'");

    /**
     * Un modulo e il metodo a cui manda.
     *
     * @param formTag un pezzo del tag {@code <form>} che lo distingue nel file, o null per tutti i
     *     moduli del file (la pagina dei record ne ha due per gli stessi due handler)
     */
    record Pair(String template, String formTag, Class<?> controller, String handler) {
        @Override
        public String toString() {
            return controller.getSimpleName() + "." + handler + " <- " + template;
        }
    }

    static List<Pair> pairs() {
        return List.of(
                new Pair("history/records.html", null, HistoryController.class, "declare"),
                new Pair("history/records.html", null, HistoryController.class, "rewrite"),
                new Pair("fragments/workout-tracker.html", "class=\"session-actions-finish\"",
                        WorkoutSessionController.class, "finish"),
                new Pair("fragments/athlete-events.html", "th:action=\"@{'/events/' + ${event.id()}}\"",
                        AthleteEventController.class, "edit"),
                new Pair("fragments/athlete-events.html", "id=\"event-sheet-form\"",
                        AthleteEventController.class, "add"),
                new Pair("fragments/athlete-events.html", "id=\"event-sheet-form\"",
                        ProgrammeController.class, "open"),
                // Taglio 3, dopo le verifiche del 26/09: «Modifica» di una seduta rimanda la seduta
                // intera, e un campo che mancasse la cancellerebbe; il foglio «Nuova seduta».
                new Pair("fragments/planned-actions.html", "th:action=\"@{'/planned/' + ${entry.id()}}\"",
                        PlannedSessionController.class, "edit"),
                new Pair("training/weekly.html", "id=\"new-session-form\"",
                        PlannedSessionController.class, "add"),
                // Taglio 4a (26/09): il modulo della foto ha cambiato pagina - dalla piega della
                // libreria al pannello #foto di /plans/new - e deve mandare ancora «photo».
                new Pair("plan/new.html", "th:action=\"@{/plans/import}\"",
                        TrainingPlanController.class, "importPlan"),
                // Taglio 5 (26/09): il foglio manuale manda da dove parte (back), e il tempo
                // effettivo le tre caselle di testo del frammento (formBox).
                new Pair("fragments/manual-activity.html", "class=\"manual-entry-form",
                        ManualActivityController.class, "record"),
                new Pair("activity/detail.html", "+ '/time'}\"",
                        ActivityController.class, "setEffectiveTime"),
                // Taglio 7 (26/09): i due toni in un modulo solo - con due moduli un invio con un tono
                // solo rimetteva l'altro a «Bilanciato» -, e i fogli delle note (la foto e' un bottone
                // dello stesso modulo della nota, con formaction: manda anche lui la casella).
                new Pair("ai/coach.html", "id=\"coach-tone-form\"", CoachToneController.class, "save"),
                new Pair("ai/memory.html", "th:action=\"@{/memory}\"", MemoryController.class, "add"),
                new Pair("ai/memory.html", "th:action=\"@{/memory}\"", MemoryController.class, "readPhoto"),
                new Pair("ai/memory.html", "th:action=\"@{'/memory/' + ${editing.id()}}\"",
                        MemoryController.class, "edit"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("pairs")
    @DisplayName("ogni parametro che l'handler legge è un campo del suo modulo")
    void everyParameterIsAField(Pair pair) throws IOException {
        String template = Files.readString(Path.of("src/main/resources/templates", pair.template()),
                StandardCharsets.UTF_8);
        String form = pair.formTag() == null ? template : formAround(template, pair.formTag());
        Set<String> sent = Stream.concat(FIELD.matcher(form).results(),
                        DURATION_BOX.matcher(form).results())
                .map(found -> found.group(1))
                .collect(Collectors.toSet());

        assertThat(readBy(pair.controller(), pair.handler()))
                .as("%s: ogni parametro che legge è un campo del modulo", pair)
                .isSubsetOf(sent);
    }

    /**
     * Il verso opposto, sul foglio con due indirizzi: ogni campo che il foglio manda lo legge chi
     * deve leggerlo. Il passo 1 va a tutti e due, i passi 2 e 3 al solo programma.
     */
    @Test
    @DisplayName("ogni campo del foglio delle date lo legge l'indirizzo a cui va")
    void everyFieldOfTheEventSheetIsRead() throws IOException {
        String template = Files.readString(
                Path.of("src/main/resources/templates/fragments/athlete-events.html"),
                StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
        String form = formAround(template, "id=\"event-sheet-form\"");
        int one = form.indexOf("data-event-step=\"1\"");
        int two = form.indexOf("data-event-step=\"2\"");
        assertThat(one).as("il passo 1").isPositive();
        assertThat(two).as("il passo 2").isGreaterThan(one);

        Set<String> add = readBy(AthleteEventController.class, "add");
        Set<String> open = readBy(ProgrammeController.class, "open");
        assertThat(sentIn(form.substring(one, two)))
                .as("il passo 1 lo leggono «Salva la data» e «Costruisci il programma»")
                .isNotEmpty()
                .isSubsetOf(add)
                .isSubsetOf(open);
        assertThat(sentIn(form.substring(two)))
                .as("i passi 2 e 3 li legge il programma")
                .contains("goal", "daysPerWeek", "off", "paceMin", "paceSec", "baselineKm")
                .isSubsetOf(open);
    }

    /**
     * Il foglio «Nuova seduta» ha dentro al modulo le pastiglie dei giorni, che NON partono con lui
     * ({@code form=} verso un modulo che non c'è): il giorno è uno solo, il campo data. Una pastiglia
     * rimessa nel modulo per sbaglio, o chiamata {@code day}, manderebbe due giorni che Spring unisce
     * con una virgola, e la seduta verrebbe rifiutata con «giorno non valido» (verifica del server,
     * 26/09). Il verso opposto: ogni campo che parte lo legge {@code add}, e {@code day} parte una
     * volta sola.
     */
    @Test
    @DisplayName("il foglio «Nuova seduta» manda un giorno solo, e solo campi che add legge")
    void theNewSessionSheetSendsOneDay() throws IOException {
        String template = Files.readString(Path.of("src/main/resources/templates/training/weekly.html"),
                StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
        String form = formAround(template, "id=\"new-session-form\"");
        List<String> leaving = Pattern.compile("<(?:input|select|textarea)\\b[^>]*>").matcher(form).results()
                .map(java.util.regex.MatchResult::group)
                .filter(tag -> !Pattern.compile("(?<![\\w:-])form=\"").matcher(tag).find())
                .flatMap(tag -> FIELD.matcher(tag).results().map(found -> found.group(1)))
                .toList();
        Set<String> added = DURATION_BOX.matcher(form).results().map(found -> found.group(1))
                .collect(Collectors.toSet());

        assertThat(Stream.concat(leaving.stream(), added.stream()).collect(Collectors.toSet()))
                .isSubsetOf(readBy(PlannedSessionController.class, "add"));
        assertThat(leaving.stream().filter("day"::equals).count()).as("un giorno solo").isEqualTo(1);
        assertThat(form).as("le pastiglie ci sono, fuori dall'invio")
                .containsPattern("name=\"dayPick\" form=\"new-session-picks\"");
    }

    private static Set<String> sentIn(String markup) {
        return Stream.concat(FIELD.matcher(markup).results(), DURATION_BOX.matcher(markup).results())
                .map(found -> found.group(1))
                .collect(Collectors.toSet());
    }

    /** Dal {@code <form} che contiene il pezzo al primo {@code </form>}: i moduli non si annidano. */
    private static String formAround(String template, String formTag) {
        int at = template.indexOf(formTag);
        assertThat(at).as("il modulo con %s", formTag).isNotNegative();
        int start = template.lastIndexOf("<form", at);
        int end = template.indexOf("</form>", at);
        return template.substring(start, end);
    }

    /** I nomi dei {@code @RequestParam}: quelli dati per esteso, o il nome del parametro. */
    private static Set<String> readBy(Class<?> controller, String handler) {
        Method method = Arrays.stream(controller.getDeclaredMethods())
                .filter(one -> one.getName().equals(handler))
                .findFirst()
                .orElseThrow();
        return Arrays.stream(method.getParameters())
                .filter(parameter -> parameter.isAnnotationPresent(RequestParam.class))
                .map(AFormSendsWhatItsHandlerReadsTest::nameOf)
                .collect(Collectors.toSet());
    }

    private static String nameOf(Parameter parameter) {
        RequestParam declared = parameter.getAnnotation(RequestParam.class);
        return !declared.value().isEmpty() ? declared.value()
                : !declared.name().isEmpty() ? declared.name()
                : parameter.getName();
    }

    /**
     * Nessun nome parte due volte da un modulo delle tre pagine dello storico, resi davvero e letti come li
     * manda il browser (le scelte solo spuntate). Il «+» dei record aveva due campi {@code value}, il carico e
     * la distanza: lo script svuotava quello nascosto ma il browser lo mandava lo stesso, e Spring univa i due
     * valori con la virgola - un nuoto da 1500 m si salvava 0,15 m, una panca da 62,5 si perdeva (taglio 8,
     * critica al piano E1).
     */
    @Test
    @DisplayName("nessun nome parte due volte da un modulo dello storico")
    void noNameIsSentTwiceOnTheHistoryPages() {
        app.hybrx.view.HistoryPages.Storico storico = new app.hybrx.view.HistoryPages.Storico();
        storico.race("Mezza di Verona", 35);
        storico.injury("Ginocchio", 13, null);
        storico.lifted("Panca piana", "62.5", 10);
        storico.written(app.hybrx.model.RecordArea.SWIM, "1500 in vasca", "1500");
        storico.written(app.hybrx.model.RecordArea.HYROX, "Hyrox Milano", "4360");
        int forms = 0;
        for (String page : List.of("/storico/gare", "/storico/infortuni", "/storico/record")) {
            for (app.hybrx.view.HistoryPages.Form form : app.hybrx.view.HistoryPages.Form.all(
                    storico.render(storico.get(page)))) {
                java.util.Map<String, Long> times = form.names().stream()
                        .collect(Collectors.groupingBy(name -> name, Collectors.counting()));
                assertThat(times.values()).as("%s, %s: ogni nome una volta, %s", page, form.action(), times)
                        .allMatch(n -> n == 1);
                forms++;
            }
        }
        assertThat(forms).as("i moduli delle tre pagine").isGreaterThanOrEqualTo(10);
    }

    @Test
    @DisplayName("la guardia conta i campi, non gli attributi che finiscono in name")
    void theGuardCountsFieldsOnly() {
        Matcher found = FIELD.matcher(
                "<input type=\"hidden\" name=\"area\"><div data-name=\"note\"><input name=\"value\">");
        assertThat(found.results().map(one -> one.group(1)).toList())
                .containsExactly("area", "value");
        assertThat(DURATION_BOX.matcher(
                "<span th:replace=\"~{fragments/time-box :: box('hours', null, #{unit.hours}, null, #{x}, 24)}\">")
                .results().map(one -> one.group(1)).toList())
                .containsExactly("hours");
    }
}
