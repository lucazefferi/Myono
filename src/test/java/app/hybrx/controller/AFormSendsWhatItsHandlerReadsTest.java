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
 */
class AFormSendsWhatItsHandlerReadsTest {

    /** Un attributo {@code name}, non la coda di {@code data-name} o di {@code th:name}. */
    private static final Pattern FIELD = Pattern.compile("(?<![\\w:-])name=\"([^\"]+)\"");

    /**
     * Una casella di durata, che il frammento {@code fragments/time-box} scrive con il nome dato come
     * primo argomento: nel sorgente della pagina il suo {@code name=} non c'e'.
     */
    private static final Pattern DURATION_BOX = Pattern.compile("time-box :: (?:box|textBox)\\('([^']+)'");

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
                        AthleteEventController.class, "edit"));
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
