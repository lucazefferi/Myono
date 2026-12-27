package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The question asked before anything is deleted, in the application's own voice.
 *
 * <p>Reported from the phone, and the report was one word: "sembra un bug". The browser's confirm()
 * opens with "<the Railway address> dice" above the question and offers the browser's own
 * two words underneath — in the browser's language, not the page's. An athlete reading an Italian
 * interface was asked in Italian and then given "OK" and "Cancel" to answer with. That reads as
 * something going wrong, which is the worst possible reading for the one dialogue whose whole job is
 * to be understood before something is destroyed.
 *
 * <p>So there are three things to hold together, and each has already been got wrong once somewhere
 * in this codebase: the dialogue has to exist and be ours, the answer has to actually reach the form
 * (showModal does not block, so the submit is stopped and replayed rather than resumed), and every
 * destructive form has to be wired to it — a confirmation that silently never appears is worse than
 * no confirmation at all, because the button still deletes.
 */
class ConfirmDialogTest {

    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");
    private static final Path SCRIPT = Path.of("src/main/resources/static/js/app.js");
    private static final Path STYLESHEET = Path.of("src/main/resources/static/css/app.css");
    private static final Path TEMPLATES = Path.of("src/main/resources/templates");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static Properties bundle(String name) throws IOException {
        Properties properties = new Properties();
        try (var in = Files.newInputStream(Path.of("src/main/resources", name))) {
            properties.load(new java.io.InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return properties;
    }

    /** Ours, not the browser's: our markup, our two buttons, both from the bundle. */
    @Test
    @DisplayName("the application carries its own confirmation dialogue")
    void theDialogueIsTheApplicationsOwn() throws IOException {
        String layout = read(LAYOUT);

        assertThat(layout).contains("<dialog id=\"confirm-dialog\"");
        assertThat(layout)
                .as("the question is an element app.js fills in, not a fixed sentence")
                .contains("id=\"confirm-question\"");
        assertThat(layout)
                .as("method=\"dialog\" is what carries the pressed button's value out to the close "
                        + "event; a plain form would submit the page instead")
                .contains("<form method=\"dialog\" class=\"confirm-form\">");
        assertThat(layout)
                .contains("value=\"cancel\"").contains("th:text=\"#{confirm.cancel}\"")
                .contains("value=\"confirm\"").contains("th:text=\"#{confirm.ok}\"");
    }

    /**
     * The answer has to get back to the form.
     *
     * <p>confirm() blocked and returned a boolean, so the old handler could simply not call
     * preventDefault. showModal() returns immediately, so the submit is always stopped and then
     * replayed on "Conferma" — and replayed with requestSubmit(button), because submit() drops the
     * button's name, value and formaction, and the Tracker's "Termina Allenamento" is exactly a
     * button that lives on its formaction.
     */
    @Test
    @DisplayName("confirming replays the same submit, with the same button")
    void confirmingReplaysTheSubmit() throws IOException {
        String script = read(SCRIPT);

        assertThat(script).contains("dialog.showModal()");
        assertThat(script)
                .as("stopPropagation, or HTMX's own listener on the form has already posted")
                .contains("event.stopPropagation();");
        assertThat(script).contains("form.requestSubmit(button || undefined);");
        assertThat(script)
                .as("the flag that lets the replay through, cleared so the next press asks again")
                .contains("form.dataset.confirmed === 'yes'")
                .contains("delete form.dataset.confirmed;");
        assertThat(script)
                .as("Escape closes without touching returnValue, so a stale 'confirm' would delete")
                .contains("dialog.returnValue = '';");
    }

    /**
     * A browser with no &lt;dialog&gt; still asks.
     *
     * <p>The fallback is the thing this change was made to get rid of, which is exactly why it stays:
     * an unasked confirmation is a deletion nobody agreed to, and that is a worse outcome than an
     * ugly one.
     */
    @Test
    @DisplayName("where showModal is missing, the old prompt is still asked")
    void thereIsAFallback() throws IOException {
        String script = read(SCRIPT);

        assertThat(script).contains("typeof dialog.showModal === 'function'");
        assertThat(script)
                .as("and it is only reachable when the dialogue is not usable")
                .contains("if (!usable) {");
    }

    /** Cancel first and cancel plain: the button a thumb finds by accident must be the safe one. */
    @Test
    @DisplayName("cancel is the quiet button and confirm is the loud one")
    void theSafeWayOutComesFirst() throws IOException {
        String layout = read(LAYOUT);
        int cancel = layout.indexOf("value=\"cancel\"");
        int confirm = layout.indexOf("value=\"confirm\"");

        assertThat(cancel).isLessThan(confirm);
        assertThat(layout.substring(cancel - 120, cancel)).contains("btn-secondary");
        assertThat(layout.substring(confirm - 120, confirm)).contains("btn-danger");
        assertThat(read(STYLESHEET))
                .as("the platform's own backdrop, rather than a div pretending to be one")
                .contains(".confirm-dialog::backdrop");
    }

    /**
     * Every question is a whole question.
     *
     * <p>Davide asked for "sei sicuro di voler eliminare questa scheda / questo allenamento / questo
     * piano nutrizionale" — the point being that the dialogue names the thing. "Are you sure?" over
     * an unnamed object is what makes somebody press Confirm to find out what it was.
     */
    @Test
    @DisplayName("each confirmation names what is about to go")
    void everyQuestionNamesItsObject() throws IOException {
        Properties italian = bundle("messages_it.properties");

        for (String key : List.of("plan.deleteConfirm", "lastSession.deleteConfirm",
                "history.deleteConfirm", "activity.delete.confirm", "session.exercise.deleteConfirm",
                "nutrition.entry.deleteConfirm", "memory.deleteConfirm", "planned.deleteConfirm",
                "privacy.delete.confirm", "reset.confirm",
                "event.removeConfirm")) {
            assertThat(italian.getProperty(key))
                    .as("%s asks a whole question", key)
                    .isNotNull()
                    .startsWith("Sei sicuro di voler ")
                    .contains("?")
                    // Long enough to have said what it is: "Sei sicuro di voler eliminare?" is 30
                    // characters and names nothing.
                    .hasSizeGreaterThan(45);
        }
    }

    /**
     * What goes to the bin says so, with the days it stays there, and never that it cannot be undone: the sentence was
     * older than the bin (20/11) and false since. What is really lost keeps the old one.
     */
    @Test
    @DisplayName("«non si può annullare» only for what does not come back")
    void whatGoesToTheBinSaysSo() throws IOException {
        List<String> kept = List.of("plan.deleteConfirm", "plan.noun.deleteConfirm.scheda", "plan.noun.deleteConfirm.wod",
                "plan.noun.deleteConfirm.circuito", "plan.noun.deleteConfirm.attivita", "activity.delete.confirm",
                "history.deleteConfirm", "lastSession.deleteConfirm", "diet.plan.deleteConfirm");
        for (String key : kept) {
            assertThat(bundle("messages_it.properties").getProperty(key)).as(key)
                    .contains("Cestino", "{0} giorni").doesNotContain("annullare", "definitivamente");
            assertThat(bundle("messages.properties").getProperty(key)).as(key)
                    .contains("the Bin", "{0} days").doesNotContain("undone", "for good");
        }
        for (String key : List.of("memory.deleteConfirm", "planned.deleteConfirm", "labs.report.delete.confirm",
                "privacy.delete.confirm")) {
            assertThat(bundle("messages_it.properties").getProperty(key)).as(key).contains("Non si può annullare");
        }
        // And every page that asks one of them hands over the days: without, the athlete reads «{0} giorni».
        java.util.regex.Pattern asked = java.util.regex.Pattern.compile(
                "data-confirm=#\\{(?:plan\\.deleteConfirm|activity\\.delete\\.confirm|history\\.deleteConfirm"
                        + "|lastSession\\.deleteConfirm|diet\\.plan\\.deleteConfirm|\\$\\{'plan\\.noun\\.deleteConfirm\\.' \\+ noun\\})"
                        + "(\\(\\$\\{keptDays\\}\\))?\\}");
        int found = 0;
        try (var paths = Files.walk(TEMPLATES)) {
            for (Path page : paths.filter(path -> path.toString().endsWith(".html")).toList()) {
                var match = asked.matcher(readQuietly(page));
                while (match.find()) {
                    found++;
                    assertThat(match.group(1)).as("%s: %s", page, match.group()).isNotNull();
                }
            }
        }
        assertThat(found).as("the pages that ask").isGreaterThanOrEqualTo(10);
    }

    /**
     * Nothing destructive is left unwired.
     *
     * <p>The forms carried onsubmit="return confirm(…)" once, and script-src 'self' blocked it: the
     * confirmation vanished and the buttons kept deleting. Nothing in a template says whether its
     * handler runs, so the wiring is checked here — a delete form with no data-confirm deletes on the
     * first tap.
     */
    @Test
    @DisplayName("every delete form is wired to the dialogue")
    void nothingDeletesWithoutAsking() throws IOException {
        try (var paths = Files.walk(TEMPLATES)) {
            List<Path> unwired = paths
                    .filter(path -> path.toString().endsWith(".html"))
                    .filter(path -> {
                        String html = readQuietly(path);
                        // A form posting to a /delete endpoint, in a file that never mentions the
                        // attribute that would make it ask first.
                        return html.contains("/delete'}\" method=\"post\"")
                                && !html.contains("data-confirm");
                    })
                    .toList();

            assertThat(unwired).isEmpty();
        }
    }

    /**
     * Un modulo che la validazione ferma non chiede la conferma (verifiche del taglio 9, 27/09).
     *
     * <p><b>Prima</b>, con la password vuota, «Elimina il mio account» e «Azzera i miei dati» aprivano insieme la
     * conferma «Sei sicuro…? Non si può annullare» e, sotto, «Compila questo campo.»: i due ascolti stanno sullo
     * stesso documento in cattura, e lo {@code stopPropagation} della conferma non ferma quello della validazione.
     * Chi confermava vedeva la pagina non rispondere - un «sì» a un'azione irreversibile che non partiva. Ora la
     * conferma chiede la domanda di casa ({@code window.myonoRefuses}) prima di fermare l'invio, e con un campo
     * rifiutato lascia la parola alla validazione, che dice la frase sotto al campo.
     */
    @Test
    @DisplayName("con un campo rifiutato la conferma non si apre: si vede la frase del campo")
    void aRefusedFormIsNotConfirmed() throws IOException {
        String handler = ScriptSource.handler(ScriptSource.code(SCRIPT), "submit", "dialog.showModal()");

        int asks = ScriptSource.at(handler,
                "if \\(window\\.myonoRefuses && window\\.myonoRefuses\\(form, button\\)\\)\\s*\\{\\s*return;");
        assertThat(asks).as("la conferma chiede alla validazione, e se il modulo è rifiutato si fa da parte")
                .isPositive();
        assertThat(asks).as("prima di fermare l'invio e di aprire il dialogo")
                .isLessThan(handler.indexOf("event.preventDefault()"));
    }

    private static String readQuietly(Path path) {
        try {
            return read(path);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }
}
