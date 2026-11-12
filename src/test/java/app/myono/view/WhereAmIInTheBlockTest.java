package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.CycleWeek;
import app.myono.dto.WeekAtAGlance;
import app.myono.model.CyclePhase;
import app.myono.model.RaceGoal;
import app.myono.service.Periodisation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import java.util.Set;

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
 * L'etichetta che dice a che punto del viaggio si è.
 *
 * <p><b>Chiesta così:</b> <i>"Il riquadro «Programma settimanale» deve mostrare in che punto del
 * viaggio si trova l'atleta. Aggiungi un'etichetta sopra i giorni della settimana (es. «Settimana 4
 * di 12: Accumulo Volume»)."</i>
 *
 * <p><b>Perché è resa e non cercata con una grep.</b> Dentro ci sono due cose che un diff non fa
 * vedere: un {@code #{...}} con tre argomenti, e una chiave composta a runtime
 * ({@code 'cycle.phase.' + phaseKey()}). Una chiave che manca non è il modo in cui questa riga si
 * rompe; il modo è un'espressione non valida, e quella la trova solo il rendering — Thymeleaf smette
 * di rendere a metà pagina e la risposta arriva troncata con stato 200.
 */
class WhereAmIInTheBlockTest {

    private static final Path STRIP =
            Path.of("src/main/resources/templates/fragments/week-strip.html");

    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 14);

    @Test
    @DisplayName("«Settimana 4 di 12 · Accumulo volume», reso per davvero")
    void theLabelRenders() {
        CycleWeek fourth = Periodisation
                .of(RaceGoal.HYROX, MONDAY, MONDAY.plusWeeks(11).plusDays(6))
                .get(3);

        String html = render(fourth, Locale.ITALIAN);

        assertThat(html).contains("Settimana 4 di 12");
        assertThat(html)
                .as("la parola della fase arriva risolta, non come chiave")
                .contains("Accumulo volume")
                .doesNotContain("cycle.phase");
        assertThat(html).contains("class=\"week-cycle\"");
    }

    @Test
    @DisplayName("e in inglese dice la stessa cosa")
    void theLabelRendersInEnglishToo() {
        CycleWeek fourth = Periodisation
                .of(RaceGoal.HYROX, MONDAY, MONDAY.plusWeeks(11).plusDays(6))
                .get(3);

        assertThat(render(fourth, Locale.ENGLISH))
                .contains("Week 4 of 12")
                .contains("Volume build");
    }

    /**
     * Le cinque parole sono composte a runtime, quindi {@code MessageKeyTest} — che legge i template
     * — non le vede. Se ne manca una il rendering non fallisce: stampa la chiave, che è il difetto
     * più difficile da notare perché sembra una parola.
     */
    @Test
    @DisplayName("tutte le fasi hanno la loro parola, nei due bundle")
    void everyPhaseHasAWord() {
        for (Locale locale : List.of(Locale.ENGLISH, Locale.ITALIAN)) {
            ResourceBundle bundle = ResourceBundle.getBundle("messages", locale);
            for (CyclePhase phase : CyclePhase.values()) {
                assertKey(bundle, "cycle.phase." + phase.messageSuffix(), locale);
            }
            assertKey(bundle, "cycle.phase.deload", locale);
            assertKey(bundle, "cycle.week.of", locale);
        }
    }

    private static void assertKey(ResourceBundle bundle, String key, Locale locale) {
        try {
            assertThat(bundle.getString(key)).as(key + " in " + locale).isNotBlank();
        } catch (MissingResourceException missing) {
            throw new AssertionError("manca " + key + " in " + locale, missing);
        }
    }

    /**
     * La condizione sta su un blocco esterno e non sul tag che include.
     *
     * <p>{@code th:replace} vale 100 e {@code th:if} vale 300: sullo stesso tag l'inclusione parte
     * per prima e la condizione non decide niente — il frammento si disegna sempre, e non fallisce
     * niente. È successo otto volte in questo repository, e la nona sarebbe qui: questa riga è
     * l'unica del foglio che deve comparire solo per chi sta preparando una gara.
     */
    @Test
    @DisplayName("la condizione non sta sullo stesso tag dell'inclusione")
    void theConditionIsNotOnTheIncludingTag() throws IOException {
        String strip = Files.readString(STRIP, StandardCharsets.UTF_8)
                .replaceAll("(?s)<!--.*?-->", "");

        int include = strip.indexOf("cycleLabel(${sette.cycle()})");
        assertThat(include).as("il pannello include l'etichetta").isGreaterThan(0);

        String tag = strip.substring(strip.lastIndexOf('<', include), include);
        assertThat(tag)
                .as("th:if e th:replace sullo stesso tag: l'etichetta comparirebbe sempre")
                .doesNotContain("th:if");
    }

    /** Il pezzo che collega le due: la settimana trova la propria riga del blocco, o nessuna. */
    @Test
    @DisplayName("ogni settimana della striscia trova la sua, e solo la sua")
    void eachWeekFindsItsOwn() {
        List<CycleWeek> block = Periodisation.of(RaceGoal.MARATHON, MONDAY,
                MONDAY.plusWeeks(11).plusDays(6));
        WeekAtAGlance second = week(MONDAY.plusWeeks(1));

        assertThat(second.inCycle(block).cycle()).isNotNull();
        assertThat(second.inCycle(block).cycle().number()).isEqualTo(2);

        assertThat(week(MONDAY.minusWeeks(1)).inCycle(block).cycle())
                .as("una settimana prima dell'inizio non ha un numero nel blocco")
                .isNull();
        assertThat(week(MONDAY.plusWeeks(20)).inCycle(block).cycle())
                .as("ne' una dopo la gara")
                .isNull();
        assertThat(second.inCycle(List.of()).cycle())
                .as("nessun blocco, nessuna etichetta: la striscia di sempre")
                .isNull();
        assertThat(second.inCycle(null).cycle()).isNull();
    }

    /** Le colonne non le tocca: l'etichetta si aggiunge, non riscrive la settimana. */
    @Test
    @DisplayName("aggiungere l'etichetta non tocca i sette giorni")
    void theDaysSurviveTheLabel() {
        List<CycleWeek> block = Periodisation.of(RaceGoal.MARATHON, MONDAY,
                MONDAY.plusWeeks(11).plusDays(6));
        WeekAtAGlance plain = week(MONDAY);

        assertThat(plain.inCycle(block).days()).isEqualTo(plain.days());
        assertThat(plain.inCycle(block).monday()).isEqualTo(plain.monday());
    }

    private static WeekAtAGlance week(LocalDate monday) {
        return new WeekAtAGlance(java.util.stream.IntStream.range(0, 7)
                .mapToObj(i -> new WeekAtAGlance.Day(monday.plusDays(i), List.of(),
                        WeekAtAGlance.State.REST))
                .toList());
    }

    private static String render(CycleWeek cycle, Locale locale) {
        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");
        templates.setOrder(1);

        GenericApplicationContext spring = new GenericApplicationContext();
        spring.refresh();

        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");

        SpringMessageResolver copy = new SpringMessageResolver();
        copy.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(copy);

        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication
                .buildApplication(servletContext)
                .buildExchange(
                        new MockHttpServletRequest(servletContext), new MockHttpServletResponse());

        WebContext context = new WebContext(exchange, locale);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        context.setVariable("cycle", cycle);
        return ((TemplateEngine) engine).process("fragments/week-strip",
                Set.of("cycleLabel"), context);
    }
}
