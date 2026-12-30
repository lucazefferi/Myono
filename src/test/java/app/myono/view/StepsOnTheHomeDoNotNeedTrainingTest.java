package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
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

import app.myono.dto.DailyEnergy;
import app.myono.dto.DashboardSummary;
import app.myono.dto.HealthStepsView;

/**
 * I passi sulla home non dipendono dall'avere allenamenti.
 *
 * <p>La casella era stata messa dentro alla griglia del blocco carico, e quel blocco compare solo
 * se {@code summary.hasData()} — cioè solo per chi ha già attività registrate. Quindi chi importava
 * i passi dal telefono senza avere ancora niente di allenamento non vedeva nessuna casella:
 * riferito come <i>"in home non vedo i passi"</i>, con i passi regolarmente importati e visibili in
 * Connessioni. I passi vengono dal telefono, non dagli allenamenti.
 *
 * <p>Tre prove, tutte rese. Le prime due dicono che la casella sa disegnarsi da sola, che e' la
 * ragione per cui e' un frammento. La terza rende «I tuoi numeri», la sezione che dal 26/09 (mock 01)
 * porta tutte le caselle in una griglia sola: i passi ci sono senza allenamenti, e con gli
 * allenamenti ci sono una volta. Era un fatto sulla sorgente — due punti d'inclusione, uno con la
 * condizione negata — e adesso che il punto e' uno si guarda cosa stampa.
 */
class StepsOnTheHomeDoNotNeedTrainingTest {

    @Test
    @DisplayName("la casella si disegna da sola, con il numero e la sua sorgente")
    void theTileStandsOnItsOwn() {
        String tile = render(new HealthStepsView("HEALTH_CONNECT", LocalDate.of(2026, 9, 20),
                "Europe/Rome", 8432),
                LocalDate.of(2026, 9, 21));

        assertThat(tile).contains("8432");
        assertThat(tile)
                .as("non è oggi, quindi la casella lo dice con la data invece di spacciarlo per oggi")
                .contains("20/09");
    }

    @Test
    @DisplayName("senza passi importati e con il pilota salute spento non c'è nessuna casella")
    void noStepsNoTile() {
        assertThat(render(null, LocalDate.of(2026, 9, 21))).doesNotContain("tile-value");
    }

    /**
     * <b>Una griglia sola, e la casella dei passi ci sta anche senza allenamenti.</b>
     *
     * <p>Fino al 26/09 la casella era inclusa due volte: dentro alla griglia del carico, e di nuovo
     * fuori quando quella griglia non c'era, con la condizione negata. Dal mock 01 i numeri sono una
     * sezione loro («I tuoi numeri», {@code readiness-hero :: numbers}), la griglia c'e' quando c'e'
     * almeno un numero, e ogni casella porta la sua condizione: il difetto (<i>«in home non vedo i
     * passi»</i>) resta chiuso per un'altra strada. Resa, nei due casi: senza allenamenti la
     * casella c'e', con gli allenamenti c'e' una volta sola.
     */
    @Test
    @DisplayName("i passi si vedono senza allenamenti, e una volta sola con gli allenamenti")
    void oneGridShowsTheStepsWithOrWithoutTraining() {
        HealthStepsView steps = new HealthStepsView("HEALTH_CONNECT", LocalDate.of(2026, 9, 21),
                "Europe/Rome", 8432);

        String nothingTrained = renderNumbers(steps, false);
        assertThat(nothingTrained)
                .as("chi importa i passi e non ha ancora allenamenti li vede")
                .contains("id=\"numeri\"")
                .contains("8432");
        assertThat(count(nothingTrained, "8432")).isEqualTo(1);

        String trained = renderNumbers(steps, true);
        assertThat(count(trained, "8432"))
                .as("e chi si allena li vede una volta, in fila con le altre caselle")
                .isEqualTo(1);
        assertThat(trained).doesNotContain("??");
        assertThat(renderNumbers(null, false))
                .as("dal 25/10 la sezione c'e' sempre, con le sue carte")
                .contains("id=\"numeri\"");
    }

    /**
     * <b>Sotto i passi e sotto il sonno la sola data</b> (Luca, 09/12: <i>«togliamo "del giorno" [...] "notte del" da tutte le
     * pastiglie»</i>; dal 30/09 al 09/12 la parola stava sopra la data). La data c'è ogni giorno, anche oggi: un numero di ieri non
     * passa per oggi.
     */
    @Test
    @DisplayName("passi e sonno: la sola data, anche oggi, senza «del giorno» né «notte del»")
    void anOlderDayReadsAsItsDate() {
        LocalDate today = LocalDate.of(2026, 9, 28);
        String steps = render(new HealthStepsView("HEALTH_CONNECT", LocalDate.of(2026, 9, 27), "Europe/Rome", 1858), today);
        assertThat(steps).contains(">27/09<").doesNotContain("del giorno");
        assertThat(render(new HealthStepsView("HEALTH_CONNECT", today, "Europe/Rome", 1858), today))
                .contains(">28/09<").doesNotContain("del giorno");
        assertThat(steps.replaceAll("(?s)<p class=\"explain-body\".*?</p>", "")).as("la riga sotto non dice «dal telefono»: lo dice il «?»")
                .doesNotContain("telefono");
        String sleep = render("sleepTile", context -> {
            context.setVariable("lastNight", new app.myono.dto.HealthSleepView("HEALTH_CONNECT",
                    LocalDate.of(2026, 9, 25), "Europe/Rome", 196));
            context.setVariable("today", today);
        });
        assertThat(sleep).contains(">25/09<").doesNotContain("notte del");
    }

    /**
     * <b>Passi e sonno vuoti solo a chi ha già sincronizzato con Salute</b> (06/11, Luca, sulla home di un beta tester: <i>«quei box
     * non dovrebbero esserci se non sincronizzato con salute»</i>): a chi non ha mai letto niente dal telefono due caselle «—» non dicono
     * niente. Una casella vuota dice «—» e cosa la riempie, e il tocco porta dove si risolve.
     */
    @Test
    @DisplayName("passi e sonno vuoti solo dopo una sincronizzazione")
    void theEmptyTilesNeedASync() {
        var noConsent = app.myono.repository.HealthConsentRepository.State.NONE;
        String empty = render("numbers", context -> {
            context.setVariable("today", LocalDate.of(2026, 10, 25));
            context.setVariable("summary", new DashboardSummary(0, null, List.of(), List.of(), List.of(),
                    DashboardSummary.PlannedWeek.none(), app.myono.dto.ConditionToday.none()));
            context.setVariable("energy", new DailyEnergy(0, false));
            context.setVariable("healthEnabled", true);
            context.setVariable("healthConsent", noConsent);
            context.setVariable("phoneReadsOff", "");
        });
        assertThat(empty).as("mai sincronizzato con Salute: niente passi e sonno vuoti").doesNotContain("tile-small");

        var givenNeverRead = new app.myono.repository.HealthConsentRepository.State(
                java.util.Set.of("steps", "sleep"), java.util.Map.of());
        String neverRead = render("numbers", context -> {
            context.setVariable("today", LocalDate.of(2026, 10, 25));
            context.setVariable("summary", new DashboardSummary(0, null, List.of(), List.of(), List.of(),
                    DashboardSummary.PlannedWeek.none(), app.myono.dto.ConditionToday.none()));
            context.setVariable("energy", new DailyEnergy(0, false));
            context.setVariable("healthEnabled", true);
            context.setVariable("healthConsent", givenNeverRead);
            context.setVariable("phoneReadsOff", "");
        });
        assertThat(neverRead).as("concessi ma mai letti: ancora nessuna casella").doesNotContain("tile-small");

        var given = new app.myono.repository.HealthConsentRepository.State(
                java.util.Set.of("steps", "sleep"), java.util.Map.of("steps", java.time.Instant.parse("2026-10-24T08:00:00Z")));
        String waiting = render("numbers", context -> {
            context.setVariable("today", LocalDate.of(2026, 10, 25));
            context.setVariable("summary", new DashboardSummary(0, null, List.of(), List.of(), List.of(),
                    DashboardSummary.PlannedWeek.none(), app.myono.dto.ConditionToday.none()));
            context.setVariable("energy", new DailyEnergy(0, false));
            context.setVariable("healthEnabled", true);
            context.setVariable("healthConsent", given);
            context.setVariable("phoneReadsOff", "sleep");
        });
        assertThat(waiting.split("tile tile-small is-empty", -1)).as("passi e sonno, vuoti").hasSize(3);
        assertThat(waiting).as("già sincronizzato, e oggi niente passi: si sincronizza dalla carta Salute")
                .contains(">sincronizza dal telefono<").contains("href=\"/connections#salute\"")
                .as("il sonno spento: si riaccende da «I tuoi consensi»").contains(">spento<");

        assertThat(renderNumbers(null, false)).as("con il pilota spento passi e sonno non ci sono")
                .doesNotContain("tile-small");
    }

    /**
     * <b>I passi crescono, il sonno no</b> (Luca, 28/09: <i>«solo le cifre che variano durante la giornata»</i>): il sonno è una lettura
     * per notte.
     */
    @Test
    @DisplayName("i passi contano, il sonno no")
    void theStepsGrowAndTheSleepDoesNot() {
        String all = render("numbers", context -> {
            context.setVariable("today", LocalDate.of(2026, 9, 28));
            var lead = new DashboardSummary.DisciplineProgress(app.myono.model.SportType.STRENGTH,
                    DashboardSummary.DisciplineProgress.Unit.SESSIONS, 1, 3);
            var km = new DashboardSummary.DisciplineProgress(app.myono.model.SportType.RUNNING,
                    DashboardSummary.DisciplineProgress.Unit.KILOMETRES, 7.5, 12);
            context.setVariable("summary", new DashboardSummary(0, 1.0, List.of(),
                    List.of(org.mockito.Mockito.mock(app.myono.dto.ActivitySummary.class)), List.of(),
                    new DashboardSummary.PlannedWeek(List.of(lead, km)), app.myono.dto.ConditionToday.none()));
            context.setVariable("energy", new DailyEnergy(232, false, 353));
            context.setVariable("todaySteps", new HealthStepsView("HEALTH_CONNECT", LocalDate.of(2026, 9, 28), "Europe/Rome", 8432));
            context.setVariable("lastNight", new app.myono.dto.HealthSleepView("HEALTH_CONNECT", LocalDate.of(2026, 9, 28), "Europe/Rome", 425));
        });
        assertThat(all).containsPattern("\\bdata-countup\\b[^>]*>8432<");
        assertThat(all).as("il sonno e' la lettura di una notte: non cambia durante la giornata, e non conta")
                .containsPattern("<b>7h 05m</b>").doesNotContainPattern("data-countup[^>]*>7</span>h");
    }

    private static int count(String text, String needle) {
        return text.split(Pattern.quote(needle), -1).length - 1;
    }

    /** «I tuoi numeri», con o senza un allenamento registrato. */
    private static String renderNumbers(HealthStepsView steps, boolean trained) {
        List<app.myono.dto.ActivitySummary> recent = trained
                ? List.of(org.mockito.Mockito.mock(app.myono.dto.ActivitySummary.class))
                : List.of();
        return render("numbers", context -> {
            context.setVariable("todaySteps", steps);
            context.setVariable("today", LocalDate.of(2026, 9, 21));
            context.setVariable("summary", new DashboardSummary(0, null, List.of(), recent,
                    List.of(), DashboardSummary.PlannedWeek.none(), app.myono.dto.ConditionToday.none()));
            context.setVariable("energy", new DailyEnergy(0, false));
        });
    }

    private static String render(HealthStepsView steps, LocalDate today) {
        return render("stepsTile", context -> {
            context.setVariable("todaySteps", steps);
            context.setVariable("today", today);
        });
    }

    private static String render(String fragment, java.util.function.Consumer<WebContext> model) {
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
        SpringMessageResolver resolver = new SpringMessageResolver();
        resolver.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(resolver);

        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication
                .buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext),
                        new MockHttpServletResponse());

        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        model.accept(context);
        return ((TemplateEngine) engine)
                .process("fragments/readiness-hero", java.util.Set.of(fragment), context);
    }
}
