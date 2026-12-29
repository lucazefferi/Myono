package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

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

import app.myono.dto.SetupBanner;
import app.myono.dto.WorkoutExerciseLogView;
import app.myono.dto.WorkoutSessionView;
import app.myono.dto.WorkoutSetLogView;
import app.myono.service.WorkoutSessionService.HeavyLegsBrief;

/**
 * Il riquadro delle gambe pesanti si rende, per intero, in cima alla seduta; e l'avviso della home
 * si rende con i suoi argomenti.
 *
 * <p>Renderizzato e non letto: il riquadro chiama un frammento con parametri, e un frammento con
 * parametri nel posto sbagliato tronca la pagina a metà con uno stato 200 (CLAUDE.md). Quindi la
 * prova guarda anche che quello che viene <b>dopo</b> il riquadro ci sia.
 */
class TheHeavyLegsCardRendersTest {

    private static final UUID SQUAT = UUID.randomUUID();
    private static final UUID STACCO = UUID.randomUUID();
    private static final UUID PRESSA = UUID.randomUUID();

    @Test
    @DisplayName("in cima alla seduta l'elenco «Cosa ti consiglio di cambiare», con «Ho capito»; i comandi stanno in ogni esercizio")
    void theListSitsOnTopAndThePageFinishes() {
        String html = tracker(Locale.ITALIAN);

        int card = html.indexOf("id=\"changes-brief\"");
        assertThat(card).as("l'elenco c'è").isPositive();
        assertThat(card).as("prima del primo esercizio")
                .isLessThan(html.indexOf("class=\"card session-exercise"));
        assertThat(html).as("la pagina non si è fermata a metà").contains("data-add-exercise-cards");
        assertThat(html).as("la carta delle gambe pesanti di prima non c'è più").doesNotContain("id=\"heavy-legs\"");

        String brief = html.substring(card, html.indexOf("</section>", card));
        assertThat(brief).contains("Cosa ti consiglio di modificare").contains("In ogni esercizio trovi la rispettiva modifica.")
                .contains("Questi esercizi caricano le gambe, il ginocchio destro.")
                .contains("proposal-row").contains("Goblet squat").contains("tolto per oggi").contains("alleggerisci")
                .contains("Ho capito").contains("/changes/seen")
                .as("i comandi non sono nell'elenco").doesNotContain("Togli per oggi").doesNotContain("value=\"LIGHTEN\"");
        assertThat(brief.split("<form", -1).length).isEqualTo(brief.split("</form>", -1).length);

        // I comandi di sempre, dentro la carta del loro esercizio.
        String squatCard = cardOf(html, SQUAT);
        assertThat(squatCard).contains("Carica le gambe").contains("Fai Goblet squat").contains("Togli per oggi")
                .contains("Lascialo così").contains("value=\"LIGHTEN\"").contains("/exercises/" + SQUAT + "/legs");
        assertThat(cardOf(html, STACCO)).contains("Rimetti");
        assertThat(cardOf(html, PRESSA)).contains("Al posto di Leg press").contains("Torna a Leg press");
    }

    /** La carta di un esercizio: dal suo id fino all'id del successivo (o alla fine). */
    private static String cardOf(String html, UUID id) {
        int start = html.indexOf("id=\"session-exercise-" + id + "\"");
        assertThat(start).as("la carta c'è").isPositive();
        int next = html.indexOf("id=\"session-exercise-", start + 10);
        return html.substring(start, next < 0 ? html.length() : next);
    }

    @Test
    @DisplayName("senza niente da cambiare, o dopo «Ho capito», l'elenco non c'è")
    void noListWithoutChanges() {
        WebContext context = context(Locale.ITALIAN);
        context.setVariable("workout", new WorkoutSessionView(UUID.randomUUID(), "Spinta", Instant.parse(
                "2026-10-12T14:00:00Z"), null, null, null, List.of(exercise(SQUAT, "Squat", false, null)), null));
        context.setVariable("changes", null);
        assertThat(((TemplateEngine) engine()).process("fragments/workout-tracker", Set.of("tracker"), context))
                .doesNotContain("changes-brief");
    }

    @Test
    @DisplayName("l'esercizio tolto resta nella seduta, con il segno e senza serie da spuntare")
    void theLeftOutCardHasNoSets() {
        String html = tracker(Locale.ITALIAN);
        int start = html.indexOf("id=\"session-exercise-" + STACCO + "\"");
        String card = html.substring(start, html.indexOf("</details>", start));

        assertThat(card).contains("Tolto per oggi").doesNotContain("session-exercise-form")
                .as("un segno solo: due escono dalla carta a 390").doesNotContain("session-changed");
        int replaced = html.indexOf("id=\"session-exercise-" + PRESSA + "\"");
        assertThat(html.substring(replaced, html.indexOf("</form>", replaced)))
                .contains("Al posto di Leg press").doesNotContain("class=\"explain session-changed\"");
        assertThat(html.substring(html.lastIndexOf("<details", start), start))
                .contains("is-left-out");
    }

    @Test
    @DisplayName("gli avvisi con argomenti si rendono; quelli senza restano come erano")
    void theBannerCarriesItsArguments() {
        assertThat(banners(Locale.ITALIAN, new SetupBanner("dashboard.weightReminder.title", "dashboard.weightReminder",
                "dashboard.weightReminder.action", "/weight")))
                .as("quelli senza argomenti restano come erano")
                .contains("Oggi è uno dei giorni scelti per registrare il peso.");
    }

    /**
     * Ogni avviso è una carta come «Imposta il tuo piano» (Luca, 02/11: <i>«Gli avvisi rendili delle carte come quella del
     * piano con link diretto alla sezione appropriata»</i>): erano un collegamento con la frase e «Apri la scheda ›». Ora
     * il titolo, la frase e il bottone pieno che porta all'indirizzo dell'avviso, e la carta intera con lui - un
     * collegamento steso, fuori dal tab e dai lettori di schermo. Le misure le chiede alla cascata
     * {@code TheBannersAreCardsTest}.
     */
    @Test
    @DisplayName("l'avviso è una carta: titolo, frase, e il bottone pieno che porta dove dice")
    void theBannerIsACard() {
        String html = banners(Locale.ITALIAN, new SetupBanner("dashboard.weightReminder.title", "dashboard.weightReminder",
                "dashboard.weightReminder.action", "/weight?pesa=true#pesa"));

        java.util.regex.Matcher card = java.util.regex.Pattern
                .compile("(?s)<div class=\"card nudge-card\">(.*?)</div>").matcher(html);
        assertThat(card.find()).as("la carta").isTrue();
        assertThat(card.group(1).strip()).containsPattern("^<h2 class=\"nudge-card-title\">Pesati oggi</h2>\\s*"
                + "<p class=\"nudge-card-text\">Oggi è uno dei giorni scelti per registrare il peso.</p>\\s*"
                + "<a class=\"nudge-card-hit\" href=\"/weight\\?pesa=true#pesa\" tabindex=\"-1\" aria-hidden=\"true\"></a>\\s*"
                + "<a class=\"btn btn-primary nudge-card-go\" href=\"/weight\\?pesa=true#pesa\">Inserisci peso</a>$");
        assertThat(html).as("la scatoletta di prima").doesNotContainPattern("\\bsetup-banner\\b");
    }

    // ---------- rendering ----------

    private static SpringTemplateEngine engine() {
        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        SpringMessageResolver copy = new SpringMessageResolver();
        copy.setMessageSource(messages);
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(copy);
        return engine;
    }

    private static WebContext context(Locale locale) {
        GenericApplicationContext spring = new GenericApplicationContext();
        spring.refresh();
        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext), new MockHttpServletResponse());
        WebContext context = new WebContext(exchange, locale);
        context.setVariable(ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        context.setVariable("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome")));
        return context;
    }

    private static WorkoutExerciseLogView exercise(UUID id, String name, boolean leftOut,
            String replacedFrom) {
        WorkoutSetLogView set = new WorkoutSetLogView(UUID.randomUUID(),
                "5", new java.math.BigDecimal("100"), (short) 120, "5", null, (short) 120, false);
        return new WorkoutExerciseLogView(id, name, null, false, null, false, List.of(set),
                leftOut, replacedFrom);
    }

    private static String tracker(Locale locale) {
        WebContext context = context(locale);
        context.setVariable("workout", new WorkoutSessionView(UUID.randomUUID(), "Gambe A",
                Instant.parse("2026-09-22T17:00:00Z"), null, null, null, List.of(
                        exercise(SQUAT, "Squat", false, null),
                        exercise(STACCO, "Stacco", true, null),
                        exercise(PRESSA, "Leg extension", false, "Leg press")), null));
        context.setVariable("heavyLegs", new HeavyLegsBrief("tomorrow.quality", List.of(
                new HeavyLegsBrief.Row(SQUAT, "Squat", "Goblet squat", false, null),
                new HeavyLegsBrief.Row(STACCO, "Stacco", "Glute bridge", true, null),
                new HeavyLegsBrief.Row(PRESSA, "Leg extension", "Leg extension", false, "Leg press")), List.of()));
        context.setVariable("changes", new app.myono.service.WorkoutSessionService.ChangesBrief(
                List.of("le gambe", "il ginocchio destro"), List.of(
                new app.myono.service.WorkoutSessionService.ChangesBrief.Row(SQUAT, "Squat", "le gambe", "Squat",
                        "Goblet squat", null),
                new app.myono.service.WorkoutSessionService.ChangesBrief.Row(STACCO, "Stacco", "le gambe", null, null,
                        "session.changes.word.leftOut"),
                new app.myono.service.WorkoutSessionService.ChangesBrief.Row(PRESSA, "Leg extension", "ginocchio destro",
                        null, null, "session.changes.word.lighten"))));
        return ((TemplateEngine) engine()).process("fragments/workout-tracker", Set.of("tracker"),
                context);
    }

    private static String banners(Locale locale, SetupBanner banner) {
        WebContext context = context(locale);
        context.setVariable("setupBanners", List.of(banner));
        return ((TemplateEngine) engine()).process("layout", Set.of("div.setup-banners"), context);
    }
}
