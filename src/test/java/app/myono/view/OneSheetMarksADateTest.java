package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.AthleteEventView;
import app.myono.dto.CycleView;
import app.myono.dto.PlanCard;
import app.myono.dto.ProgrammeSetup;
import app.myono.dto.WeekProgramme;
import app.myono.model.EventKind;
import app.myono.model.ProgrammeAdjustment;
import app.myono.model.RaceGoal;
import app.myono.model.SportType;
import app.myono.service.Periodisation;
import app.myono.service.ProgrammeWriter;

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
 * «Gare, eventi e obiettivi» e' una pagina che mostra, e un foglio solo che segna una data.
 *
 * <p><b>Prima</b> c'erano una carta di istruzioni in testa, due porte per la stessa cosa - il «+»
 * che mandava a {@code /events} e un modulo lungo in fondo alla pagina che mandava a
 * {@code /programma/apri} - con nomi dei campi diversi, e il secondo perdeva disciplina, ora, durata
 * e nota. Dal 25/09 c'era un comando sotto il titolo e un foglio a tre passi con due indirizzi (la proposta C
 * del mock). <b>Dal 03/10</b> il foglio e' un passo solo verso {@code /events} - un evento si salva da solo,
 * e le domande del programma stanno in «Nuovo piano» - e dopo una data salvata si apre il foglio «Vuoi
 * collegarla a un piano?».
 *
 * <p><b>Resa, non letta</b>, fino a {@code </main>}: il foglio ha testi con argomenti composti a
 * runtime, un {@code th:with} sul dialogo e tre condizioni che si incrociano, e un'espressione non
 * valida qui ferma Thymeleaf a meta' pagina con stato 200.
 */
class OneSheetMarksADateTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 9, 25);
    private static final UUID RACE_ID = UUID.randomUUID();

    @Test
    @DisplayName("senza blocco: il titolo, un comando, il foglio di un passo, le gare e la strada ai piani")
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
                .doesNotContain("data-event-step=\"2\"")
                .contains("action=\"/events\"")
                .doesNotContain("formaction")
                .contains("data-event-mark")
                .as("le domande del programma stanno in «Nuovo piano»")
                .doesNotContain("name=\"goal\"")
                .doesNotContain("data-plan-kinds")
                .doesNotContain("data-programme-recap")
                .as("i segnaposto che app.js sostituisce arrivano interi: scritti con due trattini"
                        + " bassi, Thymeleaf li prendeva per una sua espressione e l'occhiello diceva"
                        + " «Passo N di OF»")
                .contains("data-step-label=\"Passo %N% di %OF%\"");
        assertThat(count(form, "name=\"kind\"")).as("cinque pastiglie del tipo").isEqualTo(5);
        assertThat(tagAt(form, form.indexOf("data-event-more")))
                .as("la piega nasce aperta: senza script la durata dentro una piega chiusa"
                        + " bloccava l'invio senza dire niente")
                .startsWith("<details")
                .contains(" open");
        assertThat(form).as("le parole vecchie del foglio se ne sono andate")
                .doesNotContain("manual-entry-hint")
                .doesNotContain("id=\"event-kind\"")
                .doesNotContain("id=\"setup-kind\"");

        assertThat(html).as("e sotto, la strada ai piani di allenamento").contains("href=\"/piani\"")
                .as("e nessun foglio «collegalo» senza una data appena salvata")
                .doesNotContain("id=\"collega-evento\"");
    }

    /**
     * <b>Dopo una data salvata, la domanda</b> (Luca, 03/10): un piano aperto, un piano nuovo, o no. La
     * domanda dice il tipo della data e mai il suo nome, e il foglio arriva aperto dal server.
     */
    @Test
    @DisplayName("dopo una data salvata: «Vuoi collegare questa gara a un piano?», con i piani aperti")
    void afterADateTheQuestionComes() {
        UUID plan = UUID.randomUUID();
        String html = render(model -> {
            model.setVariable("linkEvent", RACE_ID);
            model.setVariable("linkEventKind", "race");
            model.setVariable("linkEventTitle", "Mezza di Firenze");
            model.setVariable("linkPlans", List.of(new PlanCard(plan, "Maratona di Roma", List.of("race"),
                    null, null, "6 ott 2026", "22 mar 2027", true, true, false, false, 1, 25, List.of())));
        });

        assertThat(html).doesNotContain("??");
        int sheet = html.indexOf("<dialog class=\"checkin-dialog\" id=\"collega-evento\"");
        assertThat(sheet).as("il foglio c'e'").isPositive();
        assertThat(tagAt(html, sheet)).contains("data-sheet-autoopen").contains(" open=");
        String inside = html.substring(sheet, html.indexOf("</dialog>", sheet));
        assertThat(inside)
                .contains("Vuoi collegare questa gara a un piano di allenamento?")
                .contains("Salvato · Mezza di Firenze")
                .contains("action=\"/piani/collega-evento\"")
                .contains("name=\"evento\" value=\"" + RACE_ID + "\"")
                .contains("name=\"scelta\" value=\"" + plan + "\" checked")
                .contains("value=\"nuovo\"").contains("value=\"no\"")
                .contains("Maratona di Roma");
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
        });

        assertThat(html).doesNotContain("??");
        String form = sheetOf(html);
        assertThat(form)
                .contains("data-event-step=\"1\"")
                .doesNotContain("data-event-step=\"2\"")
                .doesNotContain("/programma/apri")
                .contains("data-event-mark");
        assertThat(html).as("e il blocco e' ancora tutto li'").contains("id=\"programme-week\"")
                .contains("programme-close");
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
                .contains("Servono il giorno e il nome");
        assertThat(html.substring(0, sheet)).doesNotContain("Servono il giorno e il nome");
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
    @DisplayName("a generatore spento il foglio e' lo stesso, e la pagina lo dice")
    void withTheGeneratorOffTheSheetHasOneStep() {
        String html = render(model -> model.setVariable("generatorOn", false));

        assertThat(html).doesNotContain("??").contains("Il generatore di programmi è spento.");
        String form = sheetOf(html);
        assertThat(form)
                .doesNotContain("data-event-step=\"2\"")
                .doesNotContain("/programma/apri")
                .contains("data-event-mark");
    }

    /**
     * <b>Le due meta' dei segnaposto restano legate.</b> Il template li scrive ({@code %N%}, {@code %OF%})
     * e app.js li sostituisce: se una sola delle due cambia grafia - app.js che torna a {@code '__N__'} -
     * la suite resta verde e l'occhiello dice «Passo %N% di %OF%». Il riepilogo del passo 3 e i suoi
     * segnaposto se ne sono andati con il passo, il 03/10.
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
                .doesNotContain("%DAYS%")
                .doesNotContain("function riassunto(form)");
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
        context.setVariable("races", List.of(new AthleteEventView(UUID.randomUUID(),
                TODAY.plusDays(17), EventKind.RACE, "Hyrox Milano", null, SportType.RUNNING, 17,
                null, null, null, false)));
        change.accept(context);

        return ((TemplateEngine) engine).process("training/programme", Set.of("main"), context);
    }
}
