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
    @DisplayName("in cima alla seduta, con un comando per esercizio, e la pagina arriva in fondo")
    void theCardSitsOnTopAndThePageFinishes() {
        String html = tracker(Locale.ITALIAN);

        int card = html.indexOf("id=\"heavy-legs\"");
        assertThat(card).as("il riquadro c'è").isPositive();
        assertThat(card).as("prima del primo esercizio")
                .isLessThan(html.indexOf("class=\"card session-exercise"));
        assertThat(html).as("la pagina non si è fermata a metà").contains("data-add-exercise-cards");

        String brief = html.substring(card, html.indexOf("</section>", card));
        assertThat(brief).contains("Domani hai le ripetute")
                .contains("Fai Goblet squat").contains("Togli per oggi")
                .contains("Non carica le gambe")
                .contains("Rimetti")
                .contains("Al posto di Leg press").contains("Torna a Leg press")
                .contains("value=\"LIGHTEN\"").contains("/exercises/" + SQUAT + "/legs");
        assertThat(brief.split("<form", -1).length).as("moduli fratelli, chiusi uno per uno")
                .isEqualTo(brief.split("</form>", -1).length);
    }

    /**
     * Un esercizio cambiato dall'atleta con «Sostituisci per oggi» non sta sotto «Gambe pesanti» (Luca, 12/10, con la carta
     * «Pec fly al posto di Chest» sotto «Tolti o alleggeriti per oggi» e «Questi esercizi caricano le gambe»: <i>«questo
     * l'ho cambiato io ma messo così sembra combaciato da Myono per alleggerire le gambe e non c'era nulla con le gambe,
     * metti sezione sotto "cambiati o tolti da te"»</i>). Le gambe pesanti hanno solo gli esercizi che le caricano oggi;
     * il resto sta sotto, nella sua sezione, con i suoi comandi.
     */
    @Test
    @DisplayName("un cambio dell'atleta sta sotto «Cambiati o tolti da te», non fra le gambe pesanti")
    void anOwnChangeIsNotAHeavyLeg() {
        UUID chest = UUID.randomUUID();
        String both = card(Locale.ITALIAN, new HeavyLegsBrief("tomorrow.quality",
                List.of(new HeavyLegsBrief.Row(SQUAT, "Squat", "Goblet squat", false, null)),
                List.of(new HeavyLegsBrief.Row(chest, "Pec fly", null, false, "Chest"))));
        int own = both.indexOf("Cambiati o tolti da te");
        assertThat(own).as("la sezione dell'atleta c'è").isPositive();
        assertThat(both.substring(0, own)).contains("Domani hai le ripetute").contains("Squat")
                .doesNotContain("Pec fly");
        assertThat(both.substring(own)).contains("Pec fly").contains("Al posto di Chest").contains("Torna a Chest")
                .contains("/exercises/" + chest + "/legs").doesNotContain("Squat");

        String alone = card(Locale.ITALIAN, new HeavyLegsBrief(null, List.of(),
                List.of(new HeavyLegsBrief.Row(chest, "Pec fly", null, false, "Chest"))));
        assertThat(alone).as("niente gambe senza gambe").doesNotContain("Gambe pesanti")
                .doesNotContain("caricano le gambe").contains("Cambiati o tolti da te").contains("Pec fly");
        assertThat(card(Locale.ENGLISH, new HeavyLegsBrief(null, List.of(),
                List.of(new HeavyLegsBrief.Row(chest, "Pec fly", null, false, "Chest")))))
                .contains("Changed or left out by you");
    }

    @Test
    @DisplayName("l'esercizio tolto resta nella seduta, con il segno e senza serie da spuntare")
    void theLeftOutCardHasNoSets() {
        String html = tracker(Locale.ITALIAN);
        int start = html.indexOf("id=\"session-exercise-" + STACCO + "\"");
        String card = html.substring(start, html.indexOf("</details>", start));

        assertThat(card).contains("Tolto per oggi").doesNotContain("session-exercise-form")
                .as("un segno solo: due escono dalla carta a 390").doesNotContain("badge-deviated");
        int replaced = html.indexOf("id=\"session-exercise-" + PRESSA + "\"");
        assertThat(html.substring(replaced, html.indexOf("</summary>", replaced)))
                .contains("Al posto di Leg press").doesNotContain("badge-deviated");
        assertThat(html.substring(html.lastIndexOf("<details", start), start))
                .contains("is-left-out");
    }

    @Test
    @DisplayName("l'avviso della home si rende con la scheda e i nomi, in tutte e due le lingue")
    void theBannerCarriesItsArguments() {
        SetupBanner banner = new SetupBanner("dashboard.heavyLegs.title", "dashboard.heavyLegs.tomorrow.quality",
                "dashboard.heavyLegs.action", "/plans/x", List.of("Gambe A", "Squat, Stacco"));

        assertThat(banners(Locale.ITALIAN, banner))
                .contains("Domani hai le ripetute e la scheda di oggi, «Gambe A», carica le gambe (Squat, Stacco).")
                .contains("Apri la scheda");
        // Con più di tre nomi la lista finisce con «…» (HeavyLegs.firstNames), e il punto subito dopo faceva
        // «Leg press….» (06/10): i nomi stanno fra parentesi, come nella riga del dolore della home.
        SetupBanner many = new SetupBanner("dashboard.heavyLegs.title", "dashboard.heavyLegs.today.long_run",
                "dashboard.heavyLegs.action", "/plans/x", List.of("Gambe A", "Squat, Stacco, Leg press…"));
        assertThat(banners(Locale.ITALIAN, many)).contains("carica le gambe (Squat, Stacco, Leg press…).")
                .doesNotContain("….");
        assertThat(banners(Locale.ENGLISH, many)).contains("(Squat, Stacco, Leg press…).").doesNotContain("….");
        assertThat(banners(Locale.ENGLISH, banner))
                .as("l'apostrofo di today's sopravvive a MessageFormat")
                .contains("today&#39;s plan").contains("Squat, Stacco");
        assertThat(banners(Locale.ITALIAN, new SetupBanner("dashboard.weightReminder.title", "dashboard.weightReminder",
                "dashboard.weightReminder.action", "/weight")))
                .as("e quelli senza argomenti restano come erano")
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
        return ((TemplateEngine) engine()).process("fragments/workout-tracker", Set.of("tracker"),
                context);
    }

    /** Il riquadro solo, con il brief dato. */
    private static String card(Locale locale, HeavyLegsBrief brief) {
        WebContext context = context(locale);
        context.setVariable("workout", new WorkoutSessionView(UUID.randomUUID(), "Spinta", Instant.parse(
                "2026-10-12T14:00:00Z"), null, null, null, List.of(exercise(SQUAT, "Squat", false, null)), null));
        context.setVariable("heavyLegs", brief);
        String html = ((TemplateEngine) engine()).process("fragments/workout-tracker", Set.of("tracker"), context);
        int card = html.indexOf("id=\"heavy-legs\"");
        assertThat(card).as("il riquadro c'è").isPositive();
        return html.substring(card, html.indexOf("</section>", card));
    }

    private static String banners(Locale locale, SetupBanner banner) {
        WebContext context = context(locale);
        context.setVariable("setupBanners", List.of(banner));
        return ((TemplateEngine) engine()).process("layout", Set.of("div.setup-banners"), context);
    }
}
