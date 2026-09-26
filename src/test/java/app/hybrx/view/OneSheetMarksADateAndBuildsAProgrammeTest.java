package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.dto.AthleteEventView;
import app.hybrx.dto.CycleView;
import app.hybrx.dto.PlanInTheAgenda;
import app.hybrx.dto.ProgrammeSetup;
import app.hybrx.dto.WeekProgramme;
import app.hybrx.dto.WeekdayChoice;
import app.hybrx.model.EventKind;
import app.hybrx.model.ProgrammeAdjustment;
import app.hybrx.model.RaceGoal;
import app.hybrx.model.SportType;
import app.hybrx.service.Periodisation;
import app.hybrx.service.ProgrammeWriter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.expression.ThymeleafEvaluationContext;
import org.thymeleaf.spring6.messageresolver.SpringMessageResolver;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.web.IWebExchange;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

/**
 * «Gare, eventi e obiettivi» e' una pagina che mostra, e un foglio solo che modifica.
 *
 * <p><b>Prima</b> c'erano una carta di istruzioni in testa, due porte per la stessa cosa - il «+»
 * che mandava a {@code /events} e un modulo lungo in fondo alla pagina che mandava a
 * {@code /programma/apri} - con nomi dei campi diversi, e il secondo perdeva disciplina, ora, durata
 * e nota. <b>Ora</b> c'e' un comando sotto il titolo e un foglio a tre passi con due indirizzi: il
 * passo 1 e' il foglio di {@code /events}, i passi 2 e 3 le domande del programma, e ci sono solo
 * dove un programma si puo' aprire. E' la proposta C del mock, scelta da Luca il 25/09.
 *
 * <p><b>Resa, non letta</b>, fino a {@code </main>}: il foglio ha testi con argomenti composti a
 * runtime, un {@code th:with} sul dialogo e tre condizioni che si incrociano, e un'espressione non
 * valida qui ferma Thymeleaf a meta' pagina con stato 200.
 */
class OneSheetMarksADateAndBuildsAProgrammeTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 9, 25);
    private static final UUID RACE_ID = UUID.randomUUID();

    @Test
    @DisplayName("senza blocco: il titolo, un comando, il foglio a tre passi, le gare e i piani")
    void withoutABlockThePageShowsAndTheSheetEdits() {
        String html = render(model -> { });

        assertThat(html).as("nessuna chiave senza testo").doesNotContain("??");
        assertThat(html.split("<h1", -1).length - 1).as("un titolo solo").isEqualTo(1);
        assertThat(html)
                .as("la testata e' della pagina, non una carta: .page-head e' gia' del check-up")
                .contains("class=\"page-top\"")
                .doesNotContain("page-head");

        assertThat(html.split("data-sheet-open=\"event-sheet\"", -1).length - 1)
                .as("un comando solo per il foglio: il «+» nella carta delle gare non c'e' piu'")
                .isEqualTo(1);
        assertThat(html).doesNotContain("manual-entry-plus");

        int command = html.indexOf("data-sheet-open=\"event-sheet\"");
        int closed = html.indexOf("</a>", command);
        int sheet = html.indexOf("<dialog class=\"checkin-dialog\" id=\"event-sheet\"");
        assertThat(sheet).as("il foglio c'e'").isGreaterThan(command);
        assertThat(html.substring(closed + "</a>".length(), sheet).strip())
                .as("subito sotto il comando: senza script il pannello aperto sta li'")
                .isEmpty();
        assertThat(html.substring(0, sheet))
                .as("e fuori da ogni carta")
                .doesNotContain("class=\"card");

        String dialog = tagAt(html, sheet);
        assertThat(dialog)
                .as("nessuno l'ha chiesto: il foglio non si apre da se'")
                .doesNotContain("data-sheet-autoopen")
                .doesNotContain(" open=");

        String form = html.substring(sheet, html.indexOf("</dialog>", sheet));
        assertThat(form)
                .contains("data-event-step=\"1\"")
                .contains("data-event-step=\"2\"")
                .contains("data-event-step=\"3\"")
                .contains("formaction=\"/programma/apri\"")
                .contains("action=\"/events\"")
                .contains("data-event-mark-only")
                .contains("data-event-mark ")
                .contains("data-plan-kinds=\"RACE,TEST\"")
                .contains("data-event-step-first=\"1\"")
                .contains("data-programme-recap")
                .as("i segnaposto che app.js sostituisce arrivano interi: scritti con due trattini"
                        + " bassi, Thymeleaf li prendeva per una sua espressione e l'occhiello diceva"
                        + " «Passo N di OF»")
                .contains("data-step-label=\"Passo %N% di %OF%\"")
                .contains("data-recap=\"%DAY% · %DAYS% allenamenti a settimana\"")
                .contains("data-recap-off=\"mai %OFF%\"");
        assertThat(count(form, "name=\"kind\"")).as("cinque pastiglie del tipo").isEqualTo(5);
        assertThat(tagAt(form, form.indexOf("data-event-more")))
                .as("la piega nasce aperta: senza script la durata dentro una piega chiusa"
                        + " bloccava l'invio senza dire niente")
                .startsWith("<details")
                .contains(" open");
        assertThat(tagAt(form, form.indexOf("«Salva la data» la segna senza programma")))
                .as("la frase sui due comandi del passo 1 parla di «Salva la data», che senza script"
                        + " non si vede: nasce nascosta, e la scopre app.js")
                .contains("hidden");
        assertThat(form)
                .as("il nome intero di ogni giorno no viaggia sulla sua casella: il riepilogo lo"
                        + " legge da li', senza un elenco dei giorni nello script")
                .contains("value=\"WEDNESDAY\" data-day-name=\"mercoledì\"");
        assertThat(form).as("le parole vecchie del foglio se ne sono andate")
                .doesNotContain("manual-entry-hint")
                .doesNotContain("id=\"event-kind\"")
                .doesNotContain("id=\"setup-kind\"");

        // L'elenco dei piani lo tiene TheProgrammePageRendersTest.thePlansRenderWithTheirNumbers:
        // due prove con le stesse asserzioni sono due liste che si allontanano.
        assertThat(html).as("e sotto, i piani").contains("id=\"piani\"");
    }

    @Test
    @DisplayName("con un blocco aperto: il foglio e' il solo passo 1, e la settimana si vede")
    void withABlockTheSheetOnlyMarksADate() {
        String html = render(model -> {
            List<WeekProgramme> weeks = programme();
            model.setVariable("cycle", new CycleView(RaceGoal.HYROX, "6 dicembre 2026"));
            model.setVariable("weeks", weeks);
            model.setVariable("week", weeks.get(0));
            model.setVariable("shown", 1);
            model.setVariable("todayWeek", 1);
            model.setVariable("adjustments", ProgrammeAdjustment.values());
            model.setVariable("planSteps", null);
            model.setVariable("planKinds", null);
            model.setVariable("goals", null);
        });

        assertThat(html).doesNotContain("??");
        String form = sheetOf(html);
        assertThat(form)
                .contains("data-event-step=\"1\"")
                .doesNotContain("data-event-step=\"2\"")
                .doesNotContain("/programma/apri")
                .doesNotContain("data-plan-kinds")
                .doesNotContain("data-event-mark-only")
                .contains("data-event-mark");
        assertThat(html).as("e il blocco e' ancora tutto li'").contains("id=\"programme-week\"")
                .contains("programme-close");
    }

    @Test
    @DisplayName("arrivando da una gara: il foglio aperto al passo 2, per quella gara")
    void comingFromARaceOpensAtStepTwo() {
        String html = render(model -> model.setVariable("fromEvent", new AthleteEventView(RACE_ID,
                TODAY.plusDays(86), EventKind.RACE, "Maratona di Verona", null, SportType.RUNNING,
                86, null, null)));

        String dialog = tagAt(html, html.indexOf("<dialog class=\"checkin-dialog\" id=\"event-sheet\""));
        assertThat(dialog)
                .contains("data-sheet-autoopen")
                .contains(" open=");
        String form = sheetOf(html);
        assertThat(form)
                .contains("data-event-step-first=\"2\"")
                .contains("name=\"eventId\" value=\"" + RACE_ID + "\"")
                .contains("Programma per Maratona di Verona")
                .contains("data-event-name=\"Maratona di Verona\"")
                .as("niente «Salva la data» ne' «Fissa la data»: la data e' gia' segnata")
                .doesNotContain("data-event-mark")
                .as("e niente nome: c'e' gia'")
                .doesNotContain("name=\"title\"");
        assertThat(count(form, "name=\"kind\"")).as("solo gara e test").isEqualTo(2);
        assertThat(form.indexOf("Programma per Maratona di Verona"))
                .as("l'avviso sta fuori dai passi: lo script parte dal passo 2, e un avviso dentro al"
                        + " passo 1 non si vedeva mai")
                .isLessThan(form.indexOf("data-event-step=\"1\""));
        assertThat(tagAt(form, form.indexOf("id=\"event-day\"")))
                .as("la data in sola lettura: cambiarla non spostava la gara segnata")
                .contains("readonly");
    }

    @Test
    @DisplayName("un invio rifiutato: il foglio si riapre con l'errore dentro, al passo 1")
    void aRefusalReopensTheSheet() {
        String html = render(model -> model.setVariable("eventError", "event.error.incomplete"));

        int sheet = html.indexOf("<dialog class=\"checkin-dialog\" id=\"event-sheet\"");
        assertThat(tagAt(html, sheet)).contains("data-sheet-autoopen").contains(" open=");
        String inside = html.substring(sheet, html.indexOf("</dialog>", sheet));
        assertThat(inside)
                .contains("role=\"alert\"")
                .contains("Servono il giorno e il nome")
                .contains("data-event-step-first=\"1\"");
        assertThat(html.substring(0, sheet)).doesNotContain("Servono il giorno e il nome");
    }

    @Test
    @DisplayName("un errore della pagina resta nella pagina, e il foglio non si apre")
    void aPageErrorStaysOnThePage() {
        String html = render(model -> model.setVariable("programmeError", "programme.plans.gone"));

        int sheet = html.indexOf("<dialog class=\"checkin-dialog\" id=\"event-sheet\"");
        assertThat(html.substring(0, sheet)).contains("Quel piano non c");
        assertThat(tagAt(html, sheet)).doesNotContain("data-sheet-autoopen");
    }

    @Test
    @DisplayName("arrivando dalla home con ?aggiungi il foglio e' gia' aperto")
    void fromTheHomeTheSheetIsOpen() {
        String html = render(model -> model.setVariable("eventAdding", Boolean.TRUE));

        assertThat(tagAt(html, html.indexOf("<dialog class=\"checkin-dialog\" id=\"event-sheet\"")))
                .contains("data-sheet-autoopen")
                .contains(" open=");
    }

    @Test
    @DisplayName("a generatore spento il foglio ha un passo solo")
    void withTheGeneratorOffTheSheetHasOneStep() {
        String html = render(model -> {
            model.setVariable("generatorOn", false);
            model.setVariable("planSteps", false);
        });

        assertThat(html).doesNotContain("??").contains("Il generatore di programmi è spento.");
        String form = sheetOf(html);
        assertThat(form)
                .doesNotContain("data-event-step=\"2\"")
                .doesNotContain("/programma/apri")
                .contains("data-event-mark");
    }

    /**
     * <b>Le due meta' dei segnaposto restano legate.</b> Il template li scrive ({@code %N%},
     * {@code %OF%}, {@code %DAY%}, {@code %DAYS%}, {@code %OFF%}) e app.js li sostituisce: se una sola
     * delle due cambia grafia - app.js che torna a {@code '__N__'} - la suite resta verde e
     * l'occhiello dice «Passo %N% di %OF%», che e' il difetto chiuso qui sopra dall'altro lato. E lo
     * script compone i giorni no dal nome che il server mette sulla casella, senza un elenco suo.
     */
    @Test
    @DisplayName("app.js sostituisce gli stessi segnaposto che il template scrive")
    void theScriptReplacesThePlaceholdersTheTemplateWrites() throws java.io.IOException {
        String script = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/resources/static/js/app.js"),
                java.nio.charset.StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)^\\s*//[^\n]*", "");
        assertThat(script)
                .contains(".replace('%N%'")
                .contains(".replace('%OF%'")
                .contains(".replace('%DAY%'")
                .contains(".replace('%DAYS%'")
                .contains(".replace('%OFF%'");

        int recap = script.indexOf("function riassunto(form)");
        assertThat(recap).as("la funzione che compone il riepilogo").isGreaterThan(0);
        String body = script.substring(recap, script.indexOf("\n  }", recap));
        assertThat(body)
                .as("i nomi dei giorni li da' il server, non un elenco scritto qui")
                .contains("data-day-name")
                .doesNotContain("'MONDAY'")
                .doesNotContain("weekday:");
    }

    private static String sheetOf(String html) {
        int sheet = html.indexOf("<dialog class=\"checkin-dialog\" id=\"event-sheet\"");
        assertThat(sheet).as("il foglio c'e'").isGreaterThan(0);
        return html.substring(sheet, html.indexOf("</dialog>", sheet));
    }

    /** Il tag che si apre in {@code at}, fino al suo {@code >}. */
    private static String tagAt(String html, int at) {
        int start = html.lastIndexOf('<', at);
        return html.substring(start, html.indexOf('>', at) + 1);
    }

    private static int count(String text, String what) {
        Matcher found = Pattern.compile(Pattern.quote(what)).matcher(text);
        int n = 0;
        while (found.find()) {
            n++;
        }
        return n;
    }

    private static List<WeekProgramme> programme() {
        LocalDate monday = LocalDate.of(2026, 9, 14);
        LocalDate race = monday.plusWeeks(11).plusDays(6);
        return ProgrammeWriter.write(RaceGoal.HYROX,
                Periodisation.of(RaceGoal.HYROX, monday, race), race,
                new ProgrammeSetup((short) 5, new BigDecimal("30"), 270, BigDecimal.ONE, Set.of()));
    }

    /** La pagina senza blocco e con il generatore acceso; ogni prova cambia quello di cui parla. */
    private static String render(Consumer<WebContext> change) {
        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");

        GenericApplicationContext spring = new GenericApplicationContext();
        spring.refresh();

        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        SpringMessageResolver resolver = new SpringMessageResolver();
        resolver.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(resolver);

        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication
                .buildApplication(servletContext)
                .buildExchange(
                        new MockHttpServletRequest(servletContext), new MockHttpServletResponse());

        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        context.setVariable("generatorOn", true);
        context.setVariable("planSteps", true);
        context.setVariable("goals", RaceGoal.values());
        context.setVariable("planKinds", "RACE,TEST");
        context.setVariable("weekAlreadyPlanned", true);
        context.setVariable("weekdays", WeekdayChoice.week(Locale.ITALIAN));
        context.setVariable("suggestedRace", TODAY.plusWeeks(12));
        context.setVariable("races", List.of(new AthleteEventView(UUID.randomUUID(),
                TODAY.plusDays(17), EventKind.RACE, "Hyrox Milano", null, SportType.RUNNING, 17,
                null, null)));
        context.setVariable("plans", List.of(
                new PlanInTheAgenda(UUID.randomUUID(), RaceGoal.MARATHON, "20 dicembre 2026", true,
                        42, 0),
                new PlanInTheAgenda(UUID.randomUUID(), RaceGoal.HALF_MARATHON, "22 agosto 2026",
                        false, 1, 36)));
        change.accept(context);

        return ((TemplateEngine) engine).process("training/programme", Set.of("main"), context);
    }
}
