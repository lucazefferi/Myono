package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Ogni punto in cui una pagina scrive HTML senza escaparlo, e chi risponde di quell'HTML.
 *
 * <p>Le pagine usano {@code th:text} dappertutto tranne che in quattro posti, dove serve
 * {@code th:utext} perché il contenuto è HTML vero: le risposte del coach, che portano paragrafi e
 * grassetti. In tutti e quattro il valore è generato da un modello e passa dal sanitizzatore ad
 * allow-list di {@link app.hybrx.service.CoachReplyRenderer}.
 *
 * <p><b>Nessuno dei quattro è un difetto oggi. Il difetto sarebbe il quinto.</b> Tre di loro
 * sanificano in scrittura, cioè la sicurezza sta nel fatto che l'unico chiamante si ricordi di
 * chiamare {@code safeHtml()}; niente, meccanicamente, impedisce che domani ne nasca un secondo che
 * se ne dimentica, e il risultato non fallirebbe da nessuna parte — si limiterebbe a scrivere nel
 * DOM quello che un modello ha prodotto. Trovato durante uno scan a fette sull'intero branch: non un
 * buco, un guardiano mancante.
 *
 * <p>La chat mostra la forma più sicura: sanifica <em>in lettura</em>, in
 * {@code ChatHistoryService}, quindi copre anche le righe scritte da un percorso che non esiste
 * ancora. Le altre tre non possono farlo senza cambiare struttura, e questo test è il prezzo
 * dell'alternativa: l'elenco è chiuso e aggiungerne uno costa una decisione consapevole.
 */
class UnescapedHtmlTest {

    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    /** {@code th:utext="${...}"} e il valore che scrive. */
    /**
     * Tutte le grafie che Thymeleaf accetta, non solo quella in uso: doppio apice, apice singolo,
     * {@code data-th-utext} e l'inline {@code [(${…})]}. Il pattern vecchio pretendeva il doppio
     * apice, quindi le altre tre passavano inosservate - un controllo su un'assenza che fallisce in
     * apertura. Audit di sicurezza di settembre 2026, B-6.
     */
    private static final Pattern UNESCAPED = Pattern.compile(
            "(?:data-)?th:utext=[\"']\\$\\{([^}]+)\\}[\"']|\\[\\(\\$\\{([^}]+)\\}\\)\\]");

    /**
     * I quattro punti ammessi, con chi li sanifica.
     *
     * <p>Un elenco chiuso e non un conteggio: sapere che sono quattro non dice quali, e il valore di
     * questo test è che il quinto abbia un nome e una riga di motivo prima di esistere.
     */
    private static final List<String> ALLOWED = List.of(
            // Sanificata in lettura, in ChatHistoryService: copre anche le righe già sul disco.
            "message.content()",
            // Scritte con reply.safeHtml() dall'unico chiamante di ciascuna.
            "boxAdvice.html()",
            "workout.aiSummary()",
            "exercise.aiFeedback()");

    @Test
    @DisplayName("nessuna pagina scrive HTML non escapato fuori dai quattro punti noti")
    void theListIsClosed() throws IOException {
        List<String> found = unescapedExpressions();

        assertThat(found)
                .as("un th:utext nuovo scrive nel DOM quello che gli si dà: se il valore è del"
                        + " modello va sanificato, se è dell'atleta va reso con th:text. Aggiungilo"
                        + " a ALLOWED solo dopo aver deciso quale dei due è.")
                .containsExactlyInAnyOrderElementsOf(ALLOWED);
    }

    @Test
    @DisplayName("i tre sanificati in scrittura lo sono ancora")
    void theWritersStillSanitise() throws IOException {
        assertThat(read(Path.of("src/main/java/app/hybrx/service/DashboardCommentService.java")))
                .as("il consiglio di una scheda della home")
                .contains("comments.write(userId, box, day, reply.safeHtml(), facts)");

        String workouts = read(Path.of("src/main/java/app/hybrx/service/WorkoutSessionService.java"));
        assertThat(workouts)
                .as("il commento del coach su un esercizio")
                .contains("exercise.recordFeedback(reply.safeHtml())")
                .as("e il riassunto della seduta")
                .contains("session.recordSummary(reply.safeHtml())");
    }

    @Test
    @DisplayName("la chat sanifica in lettura, che è la rete sotto le altre tre")
    void theChatSanitisesOnRead() throws IOException {
        assertThat(read(Path.of("src/main/java/app/hybrx/service/ChatHistoryService.java")))
                .as("sanificare in lettura copre ogni riga già scritta, comprese quelle di un"
                        + " percorso che al momento della scrittura non sanificava")
                .contains("fromCoach ? renderer.toSafeHtml(message.getContent()) : message.getContent()");
    }

    /** Le espressioni scritte senza escape, commenti esclusi. */
    private static List<String> unescapedExpressions() throws IOException {
        try (Stream<Path> pages = Files.walk(TEMPLATES)) {
            return pages.filter(page -> page.toString().endsWith(".html"))
                    .flatMap(page -> {
                        // Senza i commenti: metà di questi file spiega perché th:utext è usato o
                        // evitato, e una ricerca testuale ingenua conta le spiegazioni.
                        String markup = read(page).replaceAll("(?s)<!--.*?-->", "");
                        Matcher found = UNESCAPED.matcher(markup);
                        return found.results().map(result ->
                                (result.group(1) != null ? result.group(1) : result.group(2)).trim());
                    })
                    .distinct()
                    .toList();
        }
    }

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("File illeggibile: " + path, e);
        }
    }
}
