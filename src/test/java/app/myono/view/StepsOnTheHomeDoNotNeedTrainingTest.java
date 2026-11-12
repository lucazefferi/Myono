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
                .as("dal 25/10 la sezione c'e' sempre, con tutte le sue carte: senza numeri dicono cosa le riempie")
                .contains("id=\"numeri\"").contains("si riempie con la prima seduta");
    }

    /**
     * <b>Sotto i passi e sotto il sonno due righe, la parola e la data</b> (Luca, 30/09: <i>«card passi deve dire "oggi / data",
     * card sonno deve dire "notte del / data"»</i>, e poi <i>«card passi metti "del giorno / data"»</i>; dal 28/09 i passi dicevano la
     * sola data, e niente quando erano di oggi). La stessa parola ogni giorno: un numero di ieri non passa per oggi.
     */
    @Test
    @DisplayName("passi: «del giorno» e la data, anche oggi; sonno: «notte del» e la data")
    void anOlderDayReadsAsItsDate() {
        LocalDate today = LocalDate.of(2026, 9, 28);
        String steps = render(new HealthStepsView("HEALTH_CONNECT", LocalDate.of(2026, 9, 27), "Europe/Rome", 1858), today);
        assertThat(steps).contains(">del giorno<").contains(">27/09<");
        assertThat(render(new HealthStepsView("HEALTH_CONNECT", today, "Europe/Rome", 1858), today))
                .contains(">del giorno<").contains(">28/09<");
        assertThat(steps.replaceAll("(?s)<p class=\"explain-body\".*?</p>", "")).as("la riga sotto non dice «dal telefono»: lo dice il «?»")
                .doesNotContain("telefono");
        String sleep = render("sleepTile", context -> {
            context.setVariable("lastNight", new app.myono.dto.HealthSleepView("HEALTH_CONNECT",
                    LocalDate.of(2026, 9, 25), "Europe/Rome", 196));
            context.setVariable("today", today);
        });
        assertThat(sleep).contains(">notte del<").contains(">25/09<");
    }

    /**
     * <b>L'anello piccolo delle calorie</b> (Luca, 28/09): al centro il totale, accanto le attive e le
     * basali; senza allenamenti niente anello, ma lo zero e la frase di sempre.
     */
    @Test
    @DisplayName("bruciate in allenamento: il totale nell'anello, attive e basali accanto")
    void theBurnedTileSplitsTheTotal() {
        String trained = render("numbers", context -> {
            context.setVariable("today", LocalDate.of(2026, 9, 28));
            context.setVariable("summary", new DashboardSummary(0, null, List.of(),
                    List.of(org.mockito.Mockito.mock(app.myono.dto.ActivitySummary.class)),
                    List.of(), DashboardSummary.PlannedWeek.none(), app.myono.dto.ConditionToday.none()));
            context.setVariable("energy", new DailyEnergy(232, false, 353));
        });
        assertThat(trained).contains("class=\"kcal-ring\"").contains(">353<").contains(">232<")
                .contains(">121<").contains("attive").contains("basali");
        // Niente stacco netto fra i colori (28/09): le due sfumature, ognuna col suo gradiente.
        assertThat(trained).contains("stroke=\"url(#kcalBlendStart)\"").contains("stroke=\"url(#kcalBlendEnd)\"")
                .contains("id=\"kcalBlendStart\"").contains("id=\"kcalBlendEnd\"");

        String empty = renderNumbers(null, true);
        assertThat(empty).doesNotContain("kcal-ring").contains("non hai ancora registrato nulla");
    }

    /**
     * <b>Le due schede con la foto alte uguali</b> (Luca, 28/09: «card deve mantenere stesse misure
     * dell'altra»): la griglia le pareggia solo quando ci sono tutte e due, altrimenti la frazione
     * eguaglierebbe le calorie ai passi.
     */
    @Test
    @DisplayName("la settimana e le calorie hanno la stessa altezza, e solo quando ci sono tutte e due")
    void theTwoPhotoTilesAreAsTallAsEachOther() {
        String both = render("numbers", context -> {
            context.setVariable("today", LocalDate.of(2026, 9, 28));
            context.setVariable("summary", new DashboardSummary(0, 1.0, List.of(),
                    List.of(org.mockito.Mockito.mock(app.myono.dto.ActivitySummary.class)),
                    List.of(), DashboardSummary.PlannedWeek.none(), app.myono.dto.ConditionToday.none()));
            context.setVariable("energy", new DailyEnergy(232, false, 353));
        });
        assertThat(both).contains("tile-week").containsPattern("class=\"tiles[^\"]*\\btiles-twin\\b");

        String noWeekYet = renderNumbers(null, true);
        assertThat(noWeekYet).as("senza una settimana da misurare la carta c'e' lo stesso, vuota, e le gemelle restano due")
                .contains("tile-week is-empty").containsPattern("class=\"tiles[^\"]*\\btiles-twin\\b");
    }

    /**
     * <b>Sempre tutte e quattro le carte</b> (25/10, Luca, sulla home di un account senza allenamenti, con passi e sonno
     * allungati fino in fondo all'anello: <i>«Perché si vede male a destra?»</i>, e poi <i>«Che ne dici di mostrare sempre
     * tutte le card?»</i>). La combinazione «solo passi e sonno» nessuno l'aveva disegnata: ora la griglia ha una forma sola.
     * Una carta vuota dice «—» e cosa la riempie, e il tocco porta dove si risolve; passi e sonno solo con il pilota acceso.
     *
     * <p><b>E passi e sonno vuoti solo a chi ha già sincronizzato con Salute</b> (06/11, Luca, sulla home di un beta tester:
     * <i>«quei box non dovrebbero esserci se non sincronizzato con salute»</i>): a chi non ha mai letto niente dal telefono -
     * dal browser, o con l'app senza aver mai dato Salute - due caselle «—» non dicono niente, e abbassavano le due grandi.
     */
    @Test
    @DisplayName("senza allenamenti le due carte grandi ci sono e dicono cosa le riempie; passi e sonno vuoti solo dopo una sincronizzazione")
    void everyCardIsAlwaysThere() {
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
        assertThat(empty).contains("tile-week is-empty").contains("tile-burn")
                .contains(">si riempie con la prima seduta<").contains("href=\"/allenamento\"");
        assertThat(empty).as("mai sincronizzato con Salute: niente passi e sonno vuoti, e le due grandi restano alte")
                .doesNotContain("tile-small").doesNotContain("tiles-with-pair");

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
        assertThat(waiting).containsPattern("class=\"tiles tiles-twin tiles-with-pair\"");
        assertThat(waiting.split("tile tile-small is-empty", -1)).as("passi e sonno, vuoti").hasSize(3);
        assertThat(waiting).as("già sincronizzato, e oggi niente passi: si sincronizza dalla carta Salute")
                .contains(">sincronizza dal telefono<").contains("href=\"/connections#salute\"")
                .as("il sonno spento: si riaccende da «I tuoi consensi»").contains(">spento<");

        assertThat(renderNumbers(null, false)).as("con il pilota spento passi e sonno non ci sono, e la fila nemmeno")
                .doesNotContain("tile-small").doesNotContain("tiles-with-pair");
    }

    /**
     * <b>Tutte le cifre crescono, e le figure si disegnano</b> (Luca, 28/09: <i>«l'animazione del cerchio che
     * si carica ci sia anche nel cerchio piu' piccolo, senza scintille ne' battito; la barra della settimana
     * deve caricarsi come quelle del monitor nutrizionale; i numeri devono crescere tutti, ora solo alcuni»</i>).
     * Il contatore legge un numero per elemento: il totale nell'anello, le basali, il fatto di ogni riga della
     * settimana. <b>Il sonno no</b> (Luca, dopo: <i>«solo le cifre che variano durante la giornata»</i>): e' una
     * lettura per notte, e i passi si'.
     */
    @Test
    @DisplayName("ogni numero che cambia nella giornata conta, il sonno no, e l'anello e la barra partono quando la scheda e' inquadrata")
    void everyFigureGrowsAndTheDrawingsStartWhenSeen() {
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
        assertThat(all).containsPattern("<text[^>]*\\bdata-countup\\b[^>]*>353<")
                .containsPattern("<b[^>]*\\bdata-countup\\b[^>]*>232<").containsPattern("<b[^>]*\\bdata-countup\\b[^>]*>121<")
                .containsPattern("\\bdata-countup\\b[^>]*>8432<")
                .containsPattern("week-counter\"[^>]*><span data-countup>1</span><span> / 3 ")
                .containsPattern("week-counter\"[^>]*><span data-countup>7,5</span><span> / 12,0 km ");
        assertThat(all).as("il sonno e' la lettura di una notte: non cambia durante la giornata, e non conta")
                .containsPattern("<b>7h 05m</b>").doesNotContainPattern("data-countup[^>]*>7</span>h");
        assertThat(all).as("le due schede con la foto partono quando sono inquadrate")
                .containsPattern("tile-week\"\\s+data-when-seen").containsPattern("tile-burn\"\\s+data-when-seen");
        assertThat(all).as("l'anello piccolo si disegna con la sua maschera").contains("id=\"kcalReveal\"")
                .contains("mask=\"url(#kcalReveal)\"");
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
