package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.myono.repository.ActivityRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.service.AthleteClock;
import app.myono.service.DashboardService;
import app.myono.service.MemoryService;
import app.myono.service.PlannedSessionService;
import app.myono.service.PlannedSessionService.MonthGrid;
import app.myono.service.TrainingPlanService;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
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
 * Il calendario del mese si sfoglia, e <b>solo con le frecce</b>.
 *
 * <p><b>Chiesto così:</b> <i>"Elimina la possibilità di scorrere sia la settimana che il mese in
 * attività programmate col dito. Scorreranno solo con le frecce. La pagina deve SEMPRE mostrare il
 * mese corrente."</i>
 *
 * <p>C'è stato un carosello a tre pannelli, lo stesso della striscia della home. Su questa pagina il
 * dito ha già un significato — trascina una seduta da un giorno all'altro — e due comandi sullo
 * stesso gesto li decide il browser guardando i primi pixel: <i>"le icone proprio non si muovono"</i>.
 * Portava anche un difetto suo, perché un contenitore che scorre nasce sul <b>primo</b> pannello,
 * cioè sul mese scorso, e a rimetterlo al centro era uno script che poteva arrivare tardi o misurare
 * una carta ancora chiusa: <i>"apre la pagina su settimana e mese scorso"</i>.
 */
class TheMonthLeafsThroughTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 15);
    private static final Path PAGE = Path.of("src/main/resources/templates/training/planned.html");

    private PlannedSessionService service;

    @BeforeEach
    void setUp() {
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        ActivityRepository activities = mock(ActivityRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        when(sessions.between(eq(ATHLETE), any(), any())).thenReturn(List.of());
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(
                eq(ATHLETE), any(Instant.class), any(Instant.class))).thenReturn(List.of());
        service = new PlannedSessionService(sessions, activities, mock(TrainingPlanService.class),
                clock, mock(DashboardService.class), mock(MemoryService.class));
    }

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static String withoutMarkupComments(String template) {
        return template.replaceAll("(?s)<!--.*?-->", "");
    }

    /** Un mese per richiesta, e il passo è il mese: -1 è agosto, 0 settembre, +1 ottobre. */
    @Test
    @DisplayName("il passo è un mese, e senza offset è quello di oggi")
    void oneMonthAtATime() {
        assertThat(service.month(ATHLETE, -1).month()).isEqualTo(YearMonth.of(2026, 8));
        assertThat(service.month(ATHLETE, 0).month()).isEqualTo(YearMonth.of(2026, 9));
        assertThat(service.month(ATHLETE, 1).month()).isEqualTo(YearMonth.of(2026, 10));
        // La comodita' senza offset non c'e' piu': la chiamava solo questo test, e un metodo che
        // vive per essere provato e' codice morto con una prova addosso.
        assertThat(service.month(ATHLETE, 0).month())
                .as("zero: il mese che si sta vivendo")
                .isEqualTo(YearMonth.of(2026, 9));
    }

    /**
     * Settimane intere anche per i mesi che non sono quello di oggi: un calendario con la prima riga
     * frastagliata non è un calendario, e il limite che chiudeva la griglia era legato a
     * <em>oggi</em> invece che al mese disegnato — quindi sfogliando in avanti la griglia si sarebbe
     * fermata dove finisce settembre.
     */
    @Test
    @DisplayName("ogni mese è fatto di settimane intere, non solo quello di oggi")
    void everyMonthIsWholeWeeks() {
        for (int offset = -1; offset <= 1; offset++) {
            MonthGrid grid = service.month(ATHLETE, offset);
            assertThat(grid.cells().size() % 7)
                    .as(grid.month() + " ha righe da sette")
                    .isZero();
            assertThat(grid.cells().get(0).day().getDayOfWeek()).isEqualTo(DayOfWeek.MONDAY);
            assertThat(grid.cells().get(grid.cells().size() - 1).day().getDayOfWeek())
                    .isEqualTo(DayOfWeek.SUNDAY);
            assertThat(grid.cells())
                    .as("e contiene il mese per intero")
                    .anyMatch(cell -> cell.day().equals(grid.month().atDay(1)))
                    .anyMatch(cell -> cell.day().equals(grid.month().atEndOfMonth()));
        }
    }

    /** «Oggi» resta oggi sfogliando, non il primo giorno del mese che si sta guardando. */
    @Test
    @DisplayName("oggi è oggi anche sfogliando")
    void todayStaysTodayWhileLeafing() {
        assertThat(service.month(ATHLETE, 0).cells())
                .filteredOn(cell -> cell.isToday())
                .as("una casella sola, e nel mese di oggi")
                .hasSize(1);
        assertThat(service.month(ATHLETE, -1).cells()).noneMatch(cell -> cell.isToday());
        assertThat(service.month(ATHLETE, 1).cells()).noneMatch(cell -> cell.isToday());
        assertThat(service.month(ATHLETE, -1).cells())
                .as("il mese scorso è tutto passato")
                .allMatch(cell -> cell.isPast() || !cell.inMonth());
    }

    /**
     * <b>Il cuore di questo file.</b> Su questa pagina niente scorre col dito: le classi del
     * carosello — la pista, i pannelli — non ci sono, e il modulo in {@code app.js} cerca le piste
     * per attributo, quindi senza {@code data-week-track} qui non si attacca a niente.
     *
     * <p>Sulla striscia della home restano, ed è voluto: lì non c'è niente da trascinare e il dito è
     * il modo più veloce di sfogliare.
     */
    @Test
    @DisplayName("niente pista e niente pannelli: su questa pagina il dito non sfoglia")
    void nothingOnThisPageScrollsUnderAFinger() throws IOException {
        String page = withoutMarkupComments(read(PAGE));

        assertThat(page)
                .doesNotContain("week-track")
                .doesNotContain("week-carousel")
                .doesNotContain("week-panel")
                .doesNotContain("data-week-step");

        assertThat(withoutMarkupComments(read(Path.of(
                        "src/main/resources/templates/fragments/week-strip.html"))))
                .as("la striscia della home il carosello lo tiene: lì non c'è niente da trascinare")
                .contains("data-week-track");
    }

    /**
     * Le frecce sono collegamenti veri: senza JavaScript sfogliano lo stesso, ed è tutto quello che
     * fanno da quando la pista non c'è più.
     *
     * <p>Portano anche {@code settimana}: cambiare mese rimetteva la settimana su oggi, cioè due
     * comandi per il prezzo di uno.
     *
     * <p><b>E non portano un'ancora.</b> Ce l'avevano, ed era l'unica cosa che teneva l'atleta
     * vicino alla carta; da quando la pagina si rimette dov'era (vedi
     * {@code ThePageComesBackWhereItWasTest}) l'ancora è diventata la sua rivale — il browser salta
     * al bordo della carta, poi il ripristino corregge, e il movimento si vede: <i>«si sposta in
     * alto e in basso e poi torna al punto iniziale»</i>. Un'ancora che atterra sulla pagina da cui
     * si è partiti è sempre questo.
     */
    @Test
    @DisplayName("le frecce sono collegamenti, non perdono la settimana e non portano ancore")
    void theArrowsAreRealLinks() throws IOException {
        String page = withoutMarkupComments(read(PAGE));

        // Dal 03/11 la carta la mostra anche la pagina di un piano: l'indirizzo e la settimana vengono dal modello, e senza
        // niente sono quelli dell'agenda (theMonthBlockActuallyRenders li vede resi).
        assertThat(page)
                .contains("monthAt=${monthBase != null ? monthBase : '/planned'}")
                .contains("monthWeekAt=${monthBase != null ? monthWeek : agendaWeekOffset}")
                .contains("@{${monthAt}(mese=${monthOffset - 1},settimana=${monthWeekAt})}")
                .contains("@{${monthAt}(mese=${monthOffset + 1},settimana=${monthWeekAt})}");
        assertThat(page)
                .as("e quelle della settimana non perdono il mese")
                .contains("@{/planned(settimana=${agendaWeekOffset - 1},mese=${monthOffset})}")
                .contains("@{/planned(settimana=${agendaWeekOffset + 1},mese=${monthOffset})}");
        assertThat(page)
                .as("nessuna ancora su un collegamento che ricarica questa stessa pagina")
                .doesNotContain("+ '#mese'")
                .doesNotContain("+ '#settimana'");

        assertThat(read(Path.of(
                        "src/main/java/app/myono/controller/PlannedSessionController.java")))
                .as("il parametro è limitato: un calendario infinito è un calendario in cui ci si perde")
                .contains("Math.max(-FURTHEST_MONTH, Math.min(FURTHEST_MONTH, requested == null ? 0 : requested))")
                .as("e la pagina lo usa per il mese chiesto: le frecce dell'elenco e il calendario leggono lo stesso numero")
                .contains("int centre = centreMonth(mese);");
    }

    /**
     * <b>Il calendario viene RESO, non letto.</b> Un'espressione Thymeleaf non valida non è un
     * errore: la pagina si ferma a metà, la risposta arriva troncata <b>con stato 200</b> e lo
     * script in fondo al layout non arriva mai — quindi HTMX non parte e sembrano quattro difetti
     * scollegati. È la trappola di casa, ed è quella che un test che legge il sorgente non vede.
     *
     * <p>Qui conta perché il blocco è stato riscritto: dove c'era un {@code th:each} su tre mesi
     * adesso c'è un {@code ${month}} solo, e ogni espressione dentro è nuova.
     */
    @Test
    @DisplayName("il blocco del mese si rende davvero, con un mese solo nel modello")
    void theMonthBlockActuallyRenders() {
        MonthGrid grid = service.month(ATHLETE, 0);

        String block = render(context -> {
            context.setVariable("month", grid);
            context.setVariable("monthOffset", 0);
            context.setVariable("agendaWeekOffset", 0);
        });

        assertThat(block)
                .as("il nome del mese, le sette iniziali e le caselle")
                .contains("settembre 2026")
                .contains("agenda-month-grid")
                .contains("agenda-month-num");
        assertThat(block)
                .as("e le due frecce, con la settimana appresso")
                .contains("/planned?mese=-1&amp;settimana=0")
                .contains("/planned?mese=1&amp;settimana=0");
        assertThat(block)
                .as("la casella di oggi e' una sola, e il mese si e' reso per intero")
                .contains("agenda-month-today")
                .endsWith("</div>");
    }

    /** Lo stesso motore del resto delle prove di resa: una pagina, un selettore, niente Spring. */
    private static String render(java.util.function.Consumer<WebContext> model) {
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

        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        model.accept(context);
        return ((TemplateEngine) engine)
                .process("training/planned", java.util.Set.of("#mese"), context);
    }
}
