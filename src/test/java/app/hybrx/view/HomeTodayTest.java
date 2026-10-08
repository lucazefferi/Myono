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
 * <p>Dentro ci sono due cose: il check-up finché non è fatto, e «Com'è andata?» per la gara appena
 * corsa. <b>La seduta di oggi no</b>: resta nel riquadro del giorno sotto la settimana, che la dice
 * con la nota, il riscaldamento e il defaticamento (<i>«continua a parlare di 8 km di corsa oggi ma
 * in realtà ho previsto 4 km di ripetute»</i>), e una seconda riga che la ripetesse sarebbe la stessa
 * seduta detta due volte. <b>E nemmeno la prossima data</b>: stava qui nel primo taglio, come nel
 * mock, e dopo le verifiche del 26/09 è tornata sotto la settimana, dove due richieste di Luca la
 * volevano — <i>«elimina il commento sotto al calendario e sostituiscilo col reminder del prossimo
 * evento salvato»</i>, <i>«il reminder dell'evento sotto la settimana»</i>. Le sue prove sono qui
 * sotto lo stesso, rese dal frammento {@code week-strip :: nextDates}.
 *
 * <p><b>Resa e non letta</b>, perché le carte includono frammenti da tre file diversi — la riga del
 * check-up, la riga di una gara, la tendina di «e altre 4» — e un'espressione sbagliata in uno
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
                .contains("<h3>Oggi</h3>");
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

    /**
     * <b>La carta del check-up</b> (Luca, 08/10: «il check-up deve essere indicato che è da fare e crea anche una scheda come quelle
     * delle attività programmate apposta per il check-up»): resa, con il suo titolo, «Da fare» e la riga «5 tocchi · 20 s»; senza
     * script porta a /check-up già aperto. La riga di «Oggi» resta (Luca, 08/10: «Check up rimetti in oggi»).
     */
    @Test
    @DisplayName("il check-up da fare è anche una carta come quelle delle sedute, e a check-up fatto non c'è")
    void thePendingCheckUpIsACard() {
        String html = render("fragments/daily-check-in", "programCard", context -> context.setVariable("dailyCheckIn", null));

        assertThat(html).contains("class=\"card next-planned week-plan checkup-card\"")
                .contains("href=\"/check-up?compila=true\"").contains("data-checkin-open")
                .contains("Check-up giornaliero").contains("Da fare").contains("5 tocchi · 20 s")
                .doesNotContain("??");
        assertThat(html).as("il foglio non sta qui: lo porta la pastiglia sotto l'anello, una volta sola")
                .doesNotContain("data-checkin-dialog");

        String done = render("fragments/daily-check-in", "programCard",
                context -> context.setVariable("dailyCheckIn", org.mockito.Mockito.mock(DailyCheckInView.class)));
        assertThat(done.strip()).as("fatto, la carta sparisce").isEmpty();
    }

    @Test
    @DisplayName("fatto il check-up e senza gare da raccontare, la carta non c'è: una carta vuota ogni giorno si impara a saltarla")
    void nothingToDoNoCard() {
        AthleteEventView hyrox = on(TODAY.plusDays(16), EventKind.RACE, "Hyrox Milano");
        String html = render(context -> {
            context.setVariable("dailyCheckIn", org.mockito.Mockito.mock(DailyCheckInView.class));
            context.setVariable("nextEvent", hyrox);
            context.setVariable("upcomingEvents", List.of(hyrox));
        });

        assertThat(html)
                .as("una data segnata non basta a disegnarla: le date stanno sotto la settimana")
                .doesNotContain("id=\"oggi\"")
                .doesNotContain("data-checkin-open")
                .doesNotContain("Hyrox Milano");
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
                .contains("Com&#39;è andata?");
        int row = html.indexOf("/programma?risultato=");
        assertThat(html.substring(row, html.indexOf("</li>", row)))
                .as("e a destra «Da fare», come la riga del check-up: una colonna vuota si legge come "
                        + "un difetto, e «senza tempo» su una riga sola a 360 punti si prendeva il nome")
                .contains(">Da fare</span>");
        assertThat(html).as("la riga del check-up c'è").contains("data-checkin-open");
        assertThat(html.indexOf("data-checkin-open"))
                .as("prima il check-up, poi la gara: nell'ordine del mock")
                .isLessThan(html.indexOf("Mezza di Verona"));
    }

    /**
     * <b>Il check-up fatto sparisce dalla riga, resa.</b> Con una gara da raccontare la carta c'è, e
     * la riga del check-up no: la condizione sta dentro al frammento della riga, e una prova che la
     * cercava solo nel sorgente non vedeva la riga rimasta a check-up fatto.
     */
    @Test
    @DisplayName("fatto il check-up, con una gara da raccontare: la carta c'è, la riga del check-up no")
    void aDoneCheckUpLeavesTheRow() {
        UUID race = UUID.randomUUID();
        String html = render(context -> {
            context.setVariable("dailyCheckIn", org.mockito.Mockito.mock(DailyCheckInView.class));
            context.setVariable("racesWaiting", List.of(new ResultPrompt(race, "Mezza di Verona")));
        });

        assertThat(html).contains("id=\"oggi\"").contains("Mezza di Verona");
        assertThat(html).doesNotContain("data-checkin-open").doesNotContain("Check-up giornaliero");
    }

    @Test
    @DisplayName("le date segnate non entrano in «Oggi»: stanno sotto la settimana")
    void theDatesAreNotInToday() {
        AthleteEventView hyrox = on(TODAY.plusDays(16), EventKind.RACE, "Hyrox Milano");
        String html = render(context -> {
            context.setVariable("dailyCheckIn", null);
            context.setVariable("nextEvent", hyrox);
            context.setVariable("upcomingEvents", List.of(hyrox));
        });

        assertThat(html).contains("id=\"oggi\"").doesNotContain("event-row").doesNotContain("Hyrox Milano");
    }

    @Test
    @DisplayName("la prossima data è la riga delle gare: il giorno a sinistra, «Modifica» nella riga piccola, e la X")
    void theNextDateIsTheRaceRow() {
        AthleteEventView hyrox = on(TODAY.plusDays(16), EventKind.RACE, "Hyrox Milano");
        String html = renderDates(context -> {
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
                .as("e la X, con la sua domanda")
                .contains("data-confirm=")
                .contains("name=\"from\" value=\"dashboard\"");
        int sub = html.indexOf("class=\"record-sub\"");
        int edit = html.indexOf("event-row-edit");
        assertThat(sub).as("la riga piccola").isGreaterThan(-1);
        assertThat(edit)
                .as("«Modifica» è scritta, e sta in coda alla riga piccola: non si prende la colonna del nome")
                .isGreaterThan(sub)
                .isLessThan(html.indexOf("</a>", sub));
        assertThat(html.substring(edit, html.indexOf("</span>", edit))).contains("Modifica");
        assertThat(html)
                .as("a destra solo la X: nessuna colonna di stato su una data che arriva")
                .doesNotContain("record-state");
        assertThat(html).as("nessuna data dietro, nessuna tendina").doesNotContain("week-more-events");
    }

    @Test
    @DisplayName("tre date segnate: la prima si vede, le altre due dietro a «+ altre 2»")
    void theOthersAreBehindACount() {
        AthleteEventView first = on(TODAY.plusDays(16), EventKind.RACE, "Hyrox Milano");
        AthleteEventView second = on(TODAY.plusDays(38), EventKind.SURGERY, "Controllo al ginocchio");
        AthleteEventView third = on(TODAY.plusDays(85), EventKind.RACE, "Maratona di Verona");
        String html = renderDates(context -> {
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
        assertThat(html)
                .as("il tipo in un pezzo suo, senza il separatore dentro: il punto lo mette il foglio "
                        + "di stile e sparisce con il pezzo, invece di pendere")
                .contains(">Intervento</span>")
                .doesNotContain("· Intervento");
    }

    /**
     * <b>L'ancora delle date c'è sempre.</b> La X di una data sulla home torna qui
     * ({@code /dashboard#date-segnate}): se l'ancora sparisse con l'ultima data tolta, si atterrerebbe
     * in cima alla pagina - <i>«quando elimino qualcosa non deve riportarmi in cima»</i>.
     */
    @Test
    @DisplayName("senza date segnate l'ancora a cui torna la X c'è lo stesso, e nessuna riga")
    void theAnchorIsAlwaysThere() {
        String html = renderDates(context -> context.setVariable("nextEvent", null));

        assertThat(html).contains("id=\"date-segnate\"").doesNotContain("event-row");
    }

    /**
     * <b>L'anno nella casella</b>, quando la data non è di quest'anno: una gara a maggio dell'anno
     * dopo, con «12 MAG» da sola, si leggerebbe fra otto mesi o fra venti. Resa, perché l'anno era
     * provato nel record e non nella riga che lo stampa.
     */
    @Test
    @DisplayName("una data dell'anno dopo porta l'anno nella casella; una di quest'anno no")
    void theYearIsInTheBoxWhenItIsNotThisOne() {
        AthleteEventView may = on(TODAY.plusDays(230), EventKind.RACE, "Maratona di Praga");
        String next = renderDates(context -> {
            context.setVariable("nextEvent", may);
            context.setVariable("upcomingEvents", List.of(may));
        });
        assertThat(boxOf(next)).contains(">2027</span>");

        AthleteEventView soon = on(TODAY.plusDays(16), EventKind.RACE, "Hyrox Milano");
        String thisYear = renderDates(context -> {
            context.setVariable("nextEvent", soon);
            context.setVariable("upcomingEvents", List.of(soon));
        });
        assertThat(boxOf(thisYear)).doesNotContain("2026");
    }

    /** <b>Il giorno della gara la casella si accende</b>, e la riga piccola dice «oggi». */
    @Test
    @DisplayName("la data di oggi accende la sua casella")
    void theDayOfTheRaceLightsItsBox() {
        AthleteEventView today = on(TODAY, EventKind.RACE, "5k del parco");
        String html = renderDates(context -> {
            context.setVariable("nextEvent", today);
            context.setVariable("upcomingEvents", List.of(today));
        });

        assertThat(html)
                .containsPattern("class=\"record-tile event-row[^\"]*(?<![-\\w])event-row-today(?![-\\w])")
                .contains(">oggi</span>");
    }

    /**
     * <b>Una gara fissata, in home, porta il bordo nell'accento e la bandiera a scacchi davanti al
     * nome</b> (Luca, 28/09: <i>«Le gare fissate in home devono avere un bordino accentato e questa
     * icona prima del nome»</i>). Solo le gare: un test sotto la settimana resta una riga di data come
     * le altre.
     */
    @Test
    @DisplayName("una gara in home ha il bordo nell'accento e la bandiera; un test no")
    void aRaceAtHomeWearsTheFlag() {
        AthleteEventView race = on(TODAY.plusDays(6), EventKind.RACE, "10k Sestri Levante");
        AthleteEventView test = on(TODAY.plusDays(20), EventKind.TEST, "Test dei 5k");
        String html = renderDates(context -> {
            context.setVariable("nextEvent", race);
            context.setVariable("upcomingEvents", List.of(race, test));
        });

        String raceRow = html.substring(html.indexOf("<li"), html.indexOf("</li>") + 5);
        assertThat(raceRow)
                .containsPattern("class=\"record-tile event-row[^\"]*(?<![-\\w])event-row-race(?![-\\w])")
                .contains("class=\"event-row-flag\"");
        assertThat(raceRow.indexOf("event-row-flag"))
                .as("la bandiera prima del nome")
                .isLessThan(raceRow.indexOf("10k Sestri Levante"));

        String testRow = html.substring(html.lastIndexOf("<li", html.indexOf("Test dei 5k")),
                html.indexOf("Test dei 5k"));
        assertThat(testRow).doesNotContain("event-row-race").doesNotContain("event-row-flag");
    }

    /**
     * <b>E lo spessore da due, con la luce e l'ombra</b> (Luca, 28/09: <i>«E spessore 2px con ombre e
     * luci»</i>): chiesto alla cascata, per la riga vera della home, perche' una regola scritta dopo
     * con un altro selettore potrebbe rimettere il fianco da un pixel delle altre date.
     */
    @Test
    @DisplayName("la riga di una gara in home ha il fianco da due, la luce e l'ombra")
    void aRaceAtHomeIsTwoPixelsThick() throws java.io.IOException {
        Cascade css = Cascade.app();
        List<Cascade.El> race = Cascade.chain("html", "body", "main.app-shell", "section.week-panel",
                "div#date-segnate.week-dates", "ul.record-list", "li.record-tile.event-row.event-row-race");
        List<Cascade.El> date = Cascade.chain("html", "body", "main.app-shell", "section.week-panel",
                "div#date-segnate.week-dates", "ul.record-list", "li.record-tile.event-row");

        String shadow = css.winner(race, "box-shadow", Cascade.Context.PHONE).value();
        assertThat(shadow).contains("var(--lift-edge)").contains("var(--edge-lit)")
                .contains("var(--shadow-tile)").doesNotContain("--lift-edge-1");
        assertThat(css.winner(race, "border-color", Cascade.Context.PHONE).value())
                .isEqualTo("var(--accent-line)");
        assertThat(css.winner(date, "box-shadow", Cascade.Context.PHONE).value())
                .as("le altre date restano da un pixel")
                .contains("var(--lift-edge-1)");
    }

    /** La casella del giorno, dove stanno giorno, mese e anno. */
    private static String boxOf(String html) {
        int box = html.indexOf("record-ico-day");
        assertThat(box).as("la casella c'è").isGreaterThan(-1);
        return html.substring(box, html.indexOf("record-head", box));
    }

    private static AthleteEventView on(LocalDate day, EventKind kind, String title) {
        return AthleteEventView.of(
                new AthleteEvent(UUID.randomUUID(), day, kind, title, null,
                        kind == EventKind.RACE ? SportType.RUNNING : null),
                TODAY);
    }

    /** «Oggi», resa con addosso solo quello che le serve: il resto a null, come per chi non ha niente. */
    private static String render(Consumer<WebContext> model) {
        return render("fragments/home-today", "today", model);
    }

    /** Le date segnate sotto la settimana, con la X che torna sulla home. */
    private static String renderDates(Consumer<WebContext> model) {
        return render("fragments/week-strip", "nextDates", model);
    }

    private static String render(String template, String fragment, Consumer<WebContext> model) {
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
        return ((TemplateEngine) engine).process(template, java.util.Set.of(fragment), context);
    }
}
