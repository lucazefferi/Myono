package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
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

import app.hybrx.dto.AthleteEventView;
import app.hybrx.model.AthleteEvent;
import app.hybrx.model.EventKind;

/**
 * Il riquadro che segna una data: una gara, un test, un rientro, un intervento.
 *
 * <p><b>Chiesto così:</b> <i>"la gara era ieri! Aggiungi un box sotto a 'aggiungi allenamento
 * manualmente' chiamato 'aggiungi una gara o un evento' che apre calendario e permette di
 * memorizzare la data precisa per un evento importante (gara, test, rientro in attività, un
 * intervento chirurgico ecc)"</i>.
 *
 * <p><b>E il difetto che chiude.</b> Il giorno <em>dopo</em> una gara di 5 km il coach aveva scritto
 * <i>"con la gara di 5 km in arrivo, è fondamentale accumulare più chilometri"</i>. Non aveva
 * sbagliato a leggere: leggeva una nota che diceva <i>"oggi ho una gara da 5 km"</i>, scritta due
 * giorni prima. Una frase con dentro "oggi" è vera un giorno solo, e le note non scadono.
 *
 * <p>Quindi la cosa che questo test sorveglia non è il riquadro, è <b>il verso del tempo</b>: che
 * una data passata si legga come passata, su ogni schermo dove compare.
 */
class TheDatesTheyMarkedTest {

    private static final Path FRAGMENT =
            Path.of("src/main/resources/templates/fragments/athlete-events.html");
    private static final Path DASHBOARD =
            Path.of("src/main/resources/templates/dashboard/index.html");

    private static final LocalDate TODAY = LocalDate.of(2026, 9, 13);

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static AthleteEventView event(LocalDate day, EventKind kind, String title) {
        return AthleteEventView.of(
                new AthleteEvent(UUID.randomUUID(), day, kind, title, null), TODAY);
    }

    /**
     * Il conto dei giorni si fa in Java, e porta il segno con sé.
     *
     * <p>«Fra 23 giorni» e «23 giorni fa» sono la stessa sottrazione col segno opposto, ed è il
     * segno la cosa che era andata persa. Un test che chiedesse solo il numero passerebbe anche
     * scambiando i due versi — che è esattamente il difetto.
     */
    @Test
    @DisplayName("ieri è ieri, domani è domani, e i giorni sono contati qui")
    void theDirectionOfTimeIsCarried() {
        AthleteEventView yesterday = event(TODAY.minusDays(1), EventKind.RACE, "Gara 5 km");
        assertThat(yesterday.isPast()).isTrue();
        assertThat(yesterday.isToday()).isFalse();
        assertThat(yesterday.days()).isEqualTo(1);

        AthleteEventView soon = event(TODAY.plusDays(23), EventKind.RACE, "Mezza di Verona");
        assertThat(soon.isPast()).isFalse();
        assertThat(soon.days()).isEqualTo(23);

        AthleteEventView now = event(TODAY, EventKind.TEST, "Test 5000");
        assertThat(now.isToday()).isTrue();
        assertThat(now.isPast()).as("oggi non è passato").isFalse();
    }

    /**
     * Il riquadro si rende intero, con i testi veri.
     *
     * <p>Renderlo e non leggerlo: la trappola di questo progetto è che un frammento col sorgente
     * perfettamente giusto smetta di rendere a metà — un {@code #{...}} annidato dentro un altro è
     * bastato, una volta, a far arrivare la pagina troncata con stato 200 e a spegnere HTMX per
     * otto ore.
     */
    @Test
    @DisplayName("il riquadro si rende intero, con le voci e i testi al loro posto")
    void theBoxRendersWhole() {
        String html = render(List.of(
                event(TODAY.minusDays(1), EventKind.RACE, "Gara 5 km"),
                event(TODAY.plusDays(23), EventKind.RACE, "Mezza di Verona")));

        assertThat(html)
                .as("il comando, con le parole con cui è stato chiesto")
                .contains("Aggiungi una gara o un evento");
        assertThat(html)
                .as("il calendario, che è il modo in cui si sceglie la data")
                .contains("type=\"date\"");
        assertThat(html)
                .as("e i cinque tipi, presi dall'enum e non scritti nel template")
                .contains("Gara").contains("Test").contains("Rientro").contains("Intervento");
        assertThat(html)
                .as("la gara di ieri si legge come di ieri")
                .contains("1 giorni fa")
                .contains("Gara 5 km");
        assertThat(html)
                .as("e quella fra tre settimane come in arrivo")
                .contains("fra 23 giorni");
        assertThat(html)
                .as("nessuna chiave rimasta senza testo: Thymeleaf stampa ??chiave_it?? e l'atleta"
                        + " lo legge")
                .doesNotContain("??");
    }

    /** Quello che è passato resta in elenco ma spento: si ricorda, non ci si punta. */
    @Test
    @DisplayName("il passato resta in elenco, marcato come passato")
    void whatIsPastIsMarkedPast() {
        String html = render(List.of(event(TODAY.minusDays(2), EventKind.RACE, "Gara 5 km")));

        assertThat(html)
                .as("una gara di domenica spiega le gambe di lunedì: toglierla dall'elenco la"
                        + " toglierebbe proprio il giorno in cui serve")
                .contains("Gara 5 km")
                .contains("is-past");
    }

    /** Senza niente di segnato l'elenco non c'è, e il modulo sì: è il primo uso del riquadro. */
    @Test
    @DisplayName("senza date segnate resta il solo modulo")
    void withNothingMarkedOnlyTheFormIsThere() {
        String html = render(List.of());

        assertThat(html).doesNotContain("event-list");
        assertThat(html).contains("Aggiungi una gara o un evento");
    }

    /** Sta dove è stato chiesto: sotto l'inserimento manuale. */
    @Test
    @DisplayName("il riquadro sta sotto \"inserisci attività manualmente\"")
    void itSitsUnderTheManualEntry() throws IOException {
        String page = read(DASHBOARD);

        int manual = page.indexOf("~{fragments/manual-activity :: manualActivity}");
        int events = page.indexOf("~{fragments/athlete-events :: athleteEvents}");

        assertThat(manual).as("l'inserimento manuale c'è").isGreaterThan(-1);
        assertThat(events).as("e il riquadro delle date anche").isGreaterThan(-1);
        assertThat(events).as("sotto, non sopra").isGreaterThan(manual);
    }

    /**
     * Il coach riceve il verso del tempo scritto in lettere, non solo la data.
     *
     * <p>Dare "12/09" e lasciare che sia il modello a stabilire se è passato è esattamente il
     * passaggio in cui la gara di ieri è diventata quella in arrivo.
     */
    @Test
    @DisplayName("al coach il passato arriva dichiarato passato, a parole")
    void theCoachIsToldWhichWayTimeRuns() throws IOException {
        String service = read(Path.of(
                "src/main/java/app/hybrx/service/AthleteEventService.java"));

        assertThat(service)
                .as("le tre frasi, e il conto già fatto")
                .contains("ALREADY HAPPENED")
                .contains("UPCOMING")
                .contains("ChronoUnit.DAYS.between(today, event.getEventOn())");

        assertThat(read(Path.of(
                "src/main/java/app/hybrx/service/DashboardCommentService.java")))
                .as("e il blocco che le mette nel prompt lo dice di nuovo, perché la riga da sola"
                        + " si può ancora leggere di sfuggita")
                .contains("appendTheDatesTheyMarked")
                .contains("NEVER call something in the past");
    }

    /** Il frammento reso, con addosso solo quello che gli serve per stare in piedi. */
    private static String render(List<AthleteEventView> events) {
        ClassLoaderTemplateResolver templates = new ClassLoaderTemplateResolver();
        templates.setPrefix("templates/");
        templates.setSuffix(".html");
        templates.setTemplateMode(TemplateMode.HTML);
        templates.setCharacterEncoding("UTF-8");
        templates.setOrder(1);

        GenericApplicationContext spring = new GenericApplicationContext();
        spring.refresh();

        // I testi veri, perche' meta' di cio' che si verifica qui e' che ci siano.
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
        context.setVariable("athleteEvents", events);
        return ((TemplateEngine) engine).process("fragments/athlete-events",
                java.util.Set.of("athleteEvents"), context);
    }
}
