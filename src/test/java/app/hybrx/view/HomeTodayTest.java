package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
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

import app.hybrx.dto.AthleteEventView;
import app.hybrx.dto.DailyCheckInView;
import app.hybrx.dto.ResultPrompt;
import app.hybrx.model.AthleteEvent;
import app.hybrx.model.EventKind;
import app.hybrx.model.SportType;

/**
 * «Oggi», la carta nuova della home (mock 01, taglio 2 del 26/09): quello che c'è da fare oggi,
 * come elenco.
 *
 * <p>Dentro ci sono tre cose e non quattro: il check-up finché non è fatto, «Com'è andata?» per la
 * gara appena corsa, la prossima data segnata con le altre dietro a «+ altre N». <b>La seduta di
 * oggi no</b>: resta nel riquadro del giorno sotto la settimana, che la dice con la nota, il
 * riscaldamento e il defaticamento (<i>«continua a parlare di 8 km di corsa oggi ma in realtà ho
 * previsto 4 km di ripetute»</i>), e una seconda riga che la ripetesse sarebbe la stessa seduta
 * detta due volte.
 *
 * <p><b>Resa e non letta</b>, perché la carta include tre frammenti da tre file diversi — la riga
 * del check-up, la riga di una gara, la tendina di «e altre 4» — e un'espressione sbagliata in uno
 * qualunque ferma Thymeleaf a metà pagina con stato 200. Solo il rendering lo trova.
 */
class HomeTodayTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 9, 26);

    @Test
    @DisplayName("il check-up da fare è una riga, e senza script porta alla pagina che lo apre")
    void thePendingCheckUpIsARow() {
        String html = render(context -> context.setVariable("dailyCheckIn", null));

        assertThat(html)
                .as("la carta c'è, con il suo titolo")
                .contains("id=\"oggi\"")
                .contains("Oggi");
        assertThat(html)
                .as("la riga apre il foglio con lo script, e senza porta a /check-up già aperto")
                .contains("data-checkin-open")
                .contains("href=\"/check-up?compila=true\"")
                .contains("Check-up giornaliero")
                .contains("Da fare");
        assertThat(html)
                .as("il foglio non sta qui: lo porta la porta sotto l'anello, una volta sola")
                .doesNotContain("data-checkin-dialog");
        assertThat(html).doesNotContain("??").contains("</section>");
    }

    @Test
    @DisplayName("fatto il check-up e senza date, la carta non c'è: una carta vuota ogni giorno si impara a saltarla")
    void nothingToDoNoCard() {
        String html = render(context -> context.setVariable("dailyCheckIn",
                org.mockito.Mockito.mock(DailyCheckInView.class)));

        assertThat(html).doesNotContain("id=\"oggi\"").doesNotContain("data-checkin-open");
    }

    @Test
    @DisplayName("la gara appena corsa chiede com'è andata, e porta dove il risultato si scrive")
    void theRaceJustRunAsksHowItWent() {
        UUID race = UUID.randomUUID();
        String html = render(context -> {
            context.setVariable("dailyCheckIn", null);
            context.setVariable("racesWaiting", List.of(new ResultPrompt(race, "Mezza di Verona")));
        });

        assertThat(html)
                .contains("href=\"/programma?risultato=" + race + "#gare\"")
                .contains("Mezza di Verona")
                .contains("Com&#39;è andata?")
                .as("e dove non c'è ancora niente lo scrive: una colonna vuota si legge come un difetto")
                .contains("senza tempo");
        assertThat(html.indexOf("data-checkin-open"))
                .as("prima il check-up, poi la gara: nell'ordine del mock")
                .isLessThan(html.indexOf("Mezza di Verona"));
    }

    @Test
    @DisplayName("la prossima data è la riga delle gare: il giorno a sinistra, «Modifica» e la X")
    void theNextDateIsTheRaceRow() {
        AthleteEventView hyrox = on(TODAY.plusDays(16), EventKind.RACE, "Hyrox Milano");
        String html = render(context -> {
            context.setVariable("dailyCheckIn", org.mockito.Mockito.mock(DailyCheckInView.class));
            context.setVariable("nextEvent", hyrox);
            context.setVariable("upcomingEvents", List.of(hyrox));
        });

        assertThat(html)
                .as("la riga delle gare, la stessa di /programma")
                .containsPattern("class=\"record-tile event-row[^\"]*\"")
                .contains("href=\"/events?edit=" + hyrox.id() + "&amp;from=dashboard#evento\"")
                .as("la casella del giorno: il numero e il mese")
                .contains("<b aria-hidden=\"true\">12</b>")
                .contains("OTT")
                .contains("fra 16 giorni")
                .as("la voce che dice che la riga si tocca")
                .contains("Modifica")
                .as("e la X, con la sua domanda")
                .contains("data-confirm=")
                .contains("name=\"from\" value=\"dashboard\"");
        assertThat(html).as("nessuna data dietro, nessuna tendina").doesNotContain("week-more-events");
    }

    @Test
    @DisplayName("tre date segnate: la prima si vede, le altre due dietro a «+ altre 2»")
    void theOthersAreBehindACount() {
        AthleteEventView first = on(TODAY.plusDays(16), EventKind.RACE, "Hyrox Milano");
        AthleteEventView second = on(TODAY.plusDays(38), EventKind.SURGERY, "Controllo al ginocchio");
        AthleteEventView third = on(TODAY.plusDays(85), EventKind.RACE, "Maratona di Verona");
        String html = render(context -> {
            context.setVariable("dailyCheckIn", org.mockito.Mockito.mock(DailyCheckInView.class));
            context.setVariable("nextEvent", first);
            context.setVariable("upcomingEvents", List.of(first, second, third));
        });

        assertThat(html).contains("+ altre 2");
        int more = html.indexOf("week-more-events");
        assertThat(more).isGreaterThan(html.indexOf("Hyrox Milano"));
        assertThat(html.substring(more))
                .contains("Controllo al ginocchio")
                .contains("Maratona di Verona")
                .doesNotContain("Hyrox Milano");
        assertThat(html).doesNotContain("??");
    }

    private static AthleteEventView on(LocalDate day, EventKind kind, String title) {
        return AthleteEventView.of(
                new AthleteEvent(UUID.randomUUID(), day, kind, title, null,
                        kind == EventKind.RACE ? SportType.RUNNING : null),
                TODAY);
    }

    /** «Oggi», resa con addosso solo quello che le serve: il resto a null, come per chi non ha niente. */
    private static String render(Consumer<WebContext> model) {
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
        SpringMessageResolver copy = new SpringMessageResolver();
        copy.setMessageSource(messages);

        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.addTemplateResolver(templates);
        engine.setMessageResolver(copy);

        MockServletContext servletContext = new MockServletContext();
        IWebExchange exchange = JakartaServletWebApplication.buildApplication(servletContext)
                .buildExchange(new MockHttpServletRequest(servletContext), new MockHttpServletResponse());
        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        context.setVariable("today", TODAY);
        model.accept(context);
        return ((TemplateEngine) engine).process("fragments/home-today", java.util.Set.of("today"), context);
    }
}
