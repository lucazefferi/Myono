package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Il server legge di un record solo quello che la pagina gli manda.
 *
 * <p>La nota di un record ha lasciato la pagina il 22/09 (la riga che si apre in un foglio), e il
 * server ha continuato a leggerla: nessun modulo la mandava più, quindi ogni correzione con la penna
 * arrivava senza e la riscriveva vuota, cancellando quella scritta quando la casella c'era. Non se
 * ne accorgeva nessuno perché nessuna pagina la mostrava più (scan S-143). Un parametro che la pagina
 * non manda è un parametro che usa solo una richiesta scritta a mano: o la pagina lo rimette, o il
 * server smette di leggerlo.
 */
class TheRecordFormSendsWhatTheServerReadsTest {

    /** Un attributo {@code name}, non la coda di {@code data-name} o di {@code th:name}. */
    private static final Pattern FIELD = Pattern.compile("(?<![\\w:-])name=\"([^\"]+)\"");

    @Test
    @DisplayName("scrivere e correggere un record leggono solo campi che la pagina dei record manda")
    void everyParameterIsAFieldOnThePage() throws IOException {
        String page = Files.readString(
                Path.of("src/main/resources/templates/history/records.html"), StandardCharsets.UTF_8);
        Set<String> sent = FIELD.matcher(page).results()
                .map(found -> found.group(1))
                .collect(Collectors.toSet());

        for (String handler : Set.of("declare", "rewrite")) {
            assertThat(readBy(handler))
                    .as("POST di %s: ogni parametro che legge e' un campo della pagina", handler)
                    .isSubsetOf(sent);
        }
    }

    /** I nomi dei {@code @RequestParam}: quelli dati per esteso, o il nome del parametro. */
    private static Set<String> readBy(String handler) {
        Method method = Arrays.stream(HistoryController.class.getDeclaredMethods())
                .filter(one -> one.getName().equals(handler))
                .findFirst()
                .orElseThrow();
        return Arrays.stream(method.getParameters())
                .filter(parameter -> parameter.isAnnotationPresent(RequestParam.class))
                .map(TheRecordFormSendsWhatTheServerReadsTest::nameOf)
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
    }
}
