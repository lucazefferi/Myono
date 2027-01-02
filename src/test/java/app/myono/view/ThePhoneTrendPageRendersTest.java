package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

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

import app.myono.dto.DailyEnergy;
import app.myono.dto.HealthSleepView;
import app.myono.dto.HealthStepsView;
import app.myono.dto.PhoneHistoryView;
import app.myono.dto.PhoneHistoryView.Averages;
import app.myono.dto.PhoneHistoryView.Point;
import app.myono.dto.PhoneHistoryView.Range;
import app.myono.dto.PhoneHistoryView.Unit;
import app.myono.model.PhoneFigure;

/**
 * La pagina dell'andamento di calorie, passi e sonno si rende intera, e le caselle della home ci portano (23/10).
 *
 * <p>Resa e non letta: un'espressione sbagliata ferma Thymeleaf a metà pagina con uno stato 200, e solo rendendo lo si
 * vede (src/main/resources/templates/CLAUDE.md).
 */
class ThePhoneTrendPageRendersTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-10-23");

    private static PhoneHistoryView history(PhoneFigure figure, int a, int b) {
        Averages averages = new Averages(LocalDate.parse("2026-09-12"), 41, BigDecimal.valueOf(a), 7,
                BigDecimal.valueOf(b), 30, BigDecimal.valueOf(a));
        return new PhoneHistoryView(figure, averages, List.of(
                new Point(LocalDate.parse("2026-10-12"), 7, BigDecimal.valueOf(a), BigDecimal.valueOf(500)),
                new Point(LocalDate.parse("2026-10-19"), 4, BigDecimal.valueOf(b), BigDecimal.valueOf(700))), Range.ALL,
                Unit.WEEK, LocalDate.parse("2026-10-12"), LocalDate.parse("2026-10-19"));
    }

    private static String page(PhoneFigure figure, PhoneHistoryView history, Consumer<WebContext> today) {
        return render("health/history", Set.of("main"), model -> {
            model.setVariable("figure", figure);
            model.setVariable("figures", PhoneFigure.values());
            model.setVariable("history", history);
            model.setVariable("range", history.range());
            model.setVariable("ranges", Range.values());
            model.setVariable("today", TODAY);
            today.accept(model);
        });
    }

    @Test
    @DisplayName("i passi: oggi, le tre medie, la curva e le settimane, fino in fondo")
    void stepsRender() {
        String html = page(PhoneFigure.STEPS, history(PhoneFigure.STEPS, 7132, 8607),
                model -> model.setVariable("todaySteps",
                        new HealthStepsView("HEALTHKIT", TODAY, "Europe/Rome", 2134)));

        assertThat(html)
                .contains("2.134")
                .contains("data-chart-touch").contains("class=\"chart-bubble\"").contains("tabindex=\"0\"")
                .contains("<ol class=\"chart-points\" hidden>").contains("passi</span>")
                .as("la pagina dice il suo numero, e la linea ne prende il colore")
                .contains("class=\"app-shell phone-history is-passi\"")
                .contains("Settimana").contains("Mese").contains("Storica")
                .contains("class=\"trend-line\"")
                .contains("+1.475")
                .contains("19\u201325 ott")
                .contains("· 4 giorni")
                .as("le pastiglie: la pagina dei passi è quella accesa, e portano il periodo scelto")
                .containsPattern("href=\"/salute/passi\\?vista=all\"\\s+aria-current=\"page\"")
                .as("il selettore del periodo, con quello scelto acceso")
                .contains("href=\"/salute/passi?vista=s#andamento\"")
                .containsPattern("href=\"/salute/passi\\?vista=all#andamento\"\\s+aria-current=\"page\"")
                .contains("sulla settimana prima")
                .as("le medie portano al loro grafico, e quella del grafico che si vede è accesa")
                .contains("href=\"/salute/passi?vista=m#andamento\"")
                .containsPattern("class=\"metric is-current\"[\\s\\S]*?Storica")
                .as("i numeri contano, con la forma che il server dichiara")
                .contains("data-countup=\"thousands\"")
                .as("la curva si disegna quando si vede, ogni volta")
                .contains("data-when-seen").doesNotContain("data-seen-once")
                .contains("pathLength=\"100\"")
                .contains("Le settimane")
                .contains("href=\"/salute/sonno?vista=all\"")
                .as("nessuna linea delle sette ore fuori dal sonno")
                .doesNotContain("phone-guide");
        assertThat(html.strip()).as("la pagina arriva fino in fondo").endsWith("</main>");
        assertThat(html.indexOf("phone-trend")).as("l'andamento prima delle medie, le medie prima dell'elenco")
                .isLessThan(html.indexOf("phone-averages"));
        assertThat(html.indexOf("phone-averages")).isLessThan(html.indexOf("phone-rows"));
    }

    @Test
    @DisplayName("il sonno ha la linea delle sette ore, le calorie le attive di ogni settimana")
    void sleepAndCaloriesRender() {
        String sleep = page(PhoneFigure.SLEEP, history(PhoneFigure.SLEEP, 398, 393),
                model -> model.setVariable("lastNight", new HealthSleepView("HEALTHKIT", TODAY, "Europe/Rome", 324)));
        assertThat(sleep).contains("data-countup=\"hm\"").contains("5h 24m").contains("class=\"phone-guide\"").contains("7 ORE").contains("6h 33m");

        String calories = page(PhoneFigure.CALORIES, history(PhoneFigure.CALORIES, 2454, 2503),
                model -> model.setVariable("energy", new DailyEnergy(71, true, 873, DailyEnergy.Scope.DAY, false)));
        assertThat(calories).contains("873").contains("71 attive · 802 a riposo, fino a ora.").contains("700 attive");
    }

    @Test
    @DisplayName("battito a riposo e HRV: l'ultimo giorno in cima, con la sua unità e la sua pastiglia accesa")
    void heartRenders() {
        String resting = page(PhoneFigure.RESTING, history(PhoneFigure.RESTING, 54, 51),
                model -> model.setVariable("lastHeart", new Point(TODAY, 1, BigDecimal.valueOf(52), null)));
        assertThat(resting).contains("class=\"app-shell phone-history is-battito\"").contains("Ultimo giorno")
                .contains(">52<").contains(">bpm<").contains("Il 23/10.")
                .containsPattern("href=\"/salute/battito\\?vista=all\"\\s+aria-current=\"page\"")
                .contains("href=\"/salute/hrv?vista=all\"")
                .as("sul cuore la differenza non ha colore").contains("class=\"trend-delta is-plain\"")
                .doesNotContain("is-down");
        assertThat(resting.strip()).endsWith("</main>");

        String hrv = page(PhoneFigure.HRV, history(PhoneFigure.HRV, 44, 48), model -> model.setVariable("lastHeart", null));
        assertThat(hrv).contains("is-hrv").contains(">ms</span>")
                .contains("Il telefono non ha ancora mandato la HRV.")
                .contains("dal telefono che ha mandato l&#39;ultima").doesNotContain("Il 23/10.");
        assertThat(hrv.strip()).endsWith("</main>");
    }

    @Test
    @DisplayName("senza letture la pagina dice come si riempie, e porta dove si collega il telefono")
    void emptyRenders() {
        String html = page(PhoneFigure.SLEEP, PhoneHistoryView.empty(PhoneFigure.SLEEP, Range.WEEK),
                model -> model.setVariable("lastNight", null));
        assertThat(html).contains("Collega il telefono").contains("href=\"/connections#salute\"")
                .doesNotContain("trend-chart");
        // 02/01: inside the app the sentence names its own store only.
        assertThat(html).contains("Salute (iPhone) o Health Connect (Android)");
        String onIphone = page(PhoneFigure.SLEEP, PhoneHistoryView.empty(PhoneFigure.SLEEP, Range.WEEK),
                model -> model.setVariable("phoneStore", "ios"));
        assertThat(onIphone).contains("Collega Salute,").doesNotContain("Android").doesNotContain("Health Connect");
    }

    @Test
    @DisplayName("le caselle dei passi e del sonno della home portano alla loro pagina")
    void theHomeTilesLeadThere() {
        String steps = render("fragments/readiness-hero", Set.of("stepsTile"), model -> model.setVariable("todaySteps",
                new HealthStepsView("HEALTHKIT", TODAY, "Europe/Rome", 2134)));
        assertThat(steps).contains("class=\"tile-open\" href=\"/salute/passi\"")
                .contains("aria-label=\"Passi: andamento nel tempo\"");
        String sleep = render("fragments/readiness-hero", Set.of("sleepTile"), model -> model.setVariable("lastNight",
                new HealthSleepView("HEALTHKIT", TODAY, "Europe/Rome", 324)));
        assertThat(sleep).contains("class=\"tile-open\" href=\"/salute/sonno\"");
    }

    private static String render(String template, Set<String> selectors, Consumer<WebContext> model) {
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
        IWebExchange exchange = JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext), new MockHttpServletResponse());

        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        model.accept(context);
        return ((TemplateEngine) engine).process(template, selectors, context).strip();
    }

    /** 02/01, Davide: «toccando sonno voglio che si possa inserire a mano perché Garmin sul sonno è una merda». */
    @Test
    @DisplayName("la notte si scrive a mano: aperto con 9 minuti o senza la notte, chiuso con una notte vera, e si torna al telefono")
    void theNightIsWrittenByHand() {
        String wrong = nightPage(new HealthSleepView("HEALTH_CONNECT", TODAY, "Europe/Rome", 9));
        assertThat(wrong).containsPattern("<details class=\"sleep-hand\"[^>]*open").contains("name=\"addormentato\" type=\"time\"").contains("name=\"sveglio\" type=\"time\"")
                .contains("action=\"/salute/sonno/a-mano\"").contains("Troppo poco").doesNotContain("dal-telefono");
        assertThat(nightPage(new HealthSleepView("HEALTH_CONNECT", TODAY.minusDays(1), "Europe/Rome", 420)))
                .containsPattern("<details class=\"sleep-hand\"[^>]*open").contains("href=\"/connections#salute\"");
        assertThat(nightPage(new HealthSleepView("HEALTH_CONNECT", TODAY, "Europe/Rome", 420)))
                .doesNotContainPattern("<details class=\"sleep-hand\"[^>]*open").contains("Inserisci a mano").doesNotContain("Troppo poco");
        assertThat(nightPage(new HealthSleepView("MANUAL", TODAY, "Europe/Rome", 255)))
                .contains("Correggi gli orari").contains("action=\"/salute/sonno/dal-telefono\"");
    }

    private static String nightPage(HealthSleepView night) {
        return page(PhoneFigure.SLEEP, history(PhoneFigure.SLEEP, 420, 400), model -> {
            model.setVariable("lastNight", night);
            model.setVariable("tonight", TODAY);
            model.setVariable("canWriteSleep", true);
        });
    }
}
