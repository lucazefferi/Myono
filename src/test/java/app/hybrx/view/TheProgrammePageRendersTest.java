package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.dto.CycleView;
import app.hybrx.dto.ProgrammeSetup;
import app.hybrx.dto.WeekProgramme;
import app.hybrx.model.ProgrammeAdjustment;
import app.hybrx.model.RaceGoal;
import app.hybrx.service.Periodisation;
import app.hybrx.service.ProgrammeWriter;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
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

/**
 * La pagina del programma si disegna per intero, e si guarda che ci sia tutto.
 *
 * <p><b>Perché resa e non letta.</b> Questa pagina è la più piena di espressioni condizionate
 * dell'applicazione — un {@code th:href} che vale {@code null} ai capi del carosello, chiavi di
 * messaggio composte a runtime, {@code #messages.msg} dentro a {@code th:with}, un {@code th:each}
 * con un {@code th:if} sopra i bottoni del feedback. Un'espressione non valida fra queste **non
 * fallisce**: Thymeleaf smette di rendere a metà pagina, la risposta arriva troncata con <b>stato
 * 200</b>, e lo script in fondo al layout non arriva mai. Sembrano quattro difetti scollegati.
 *
 * <p>Nessuna grep sul sorgente vede questa classe di difetto, e un test che la cercasse passerebbe
 * su una pagina rotta. Solo il rendering la trova — la stessa lezione di {@code WhyDidYouSkipItTest}.
 */
class TheProgrammePageRendersTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 9, 14);
    private static final LocalDate RACE = MONDAY.plusWeeks(11).plusDays(6);

    private static List<WeekProgramme> programme() {
        return ProgrammeWriter.write(RaceGoal.HYROX,
                Periodisation.of(RaceGoal.HYROX, MONDAY, RACE), RACE,
                new ProgrammeSetup((short) 5, new BigDecimal("30"), 270, BigDecimal.ONE, Set.of()));
    }

    private static CycleView cycle() {
        return new CycleView(RaceGoal.HYROX, "6 dicembre 2026");
    }

    @Test
    @DisplayName("una settimana in mezzo: tutto reso, e i due passi sono tutti e due attivi")
    void aWeekInTheMiddleRenders() {
        String html = render(6);

        assertThat(html)
                .as("arriva fino in fondo: se si fermasse a metà non ci sarebbe né il feedback"
                        + " né il comando che chiude il blocco, che è l'ultima cosa della pagina")
                .contains("programme-feedback")
                .contains("programme-close");
        assertThat(html)
                .as("i giorni occupati si chiedono nel modulo, non qui: chiederli dopo vuol dire"
                        + " mostrare dodici settimane costruite su un'ipotesi")
                .doesNotContain("programme-days-off");
        assertThat(html).contains("Settimana 6 di 12");
        assertThat(html)
                .as("le parole arrivano risolte, non come chiavi")
                .doesNotContain("programme.kind.")
                .doesNotContain("cycle.phase.");
        assertThat(html.split("programme-step").length - 1)
                .as("due passi, sempre")
                .isGreaterThanOrEqualTo(2);
        assertThat(html)
                .as("e in mezzo al blocco portano tutti e due da qualche parte")
                .doesNotContain("is-off");
    }

    @Test
    @DisplayName("alla prima settimana «precedente» resta al suo posto, spento e senza href")
    void theFirstWeekKeepsItsDeadStep() {
        String html = render(1);

        assertThat(html).contains("is-off");
        int off = html.indexOf("is-off");
        String tag = html.substring(html.lastIndexOf('<', off), html.indexOf('>', off));
        assertThat(tag)
                .as("href=\"\" e' un link vivo alla pagina corrente: al capo della corsa il passo"
                        + " non deve essere un link affatto")
                .doesNotContain("href")
                .startsWith("<span");
    }

    @Test
    @DisplayName("all'ultima è «successiva» a spegnersi, e la pagina è ancora intera")
    void theLastWeekKeepsItsOwn() {
        String html = render(12);

        assertThat(html).contains("is-off").contains("Settimana 12 di 12");
        assertThat(html).contains("programme-feedback");
    }

    /**
     * <i>"Metti un bel disclaimer in colore accento con scritto: non preoccuparti, potrai spostare
     * tutte le sedute nella programmazione settimanale."</i>
     *
     * <p>Sotto le sette righe e non in fondo alla pagina: la domanda — <i>e se il martedì non
     * posso?</i> — nasce leggendole, e una risposta in fondo arriva solo a chi è già andato a
     * cercarla altrove. E {@code alert-notice}, non {@code alert-success}: il secondo in questo
     * foglio è un toast che sfuma dopo quattro secondi, e questa riga deve esserci ogni volta che si
     * apre una settimana.
     */
    @Test
    @DisplayName("il promemoria sullo spostare le sedute sta sotto i giorni, e resta")
    void theReminderAboutMovingSessionsIsThere() {
        String html = render(6);

        int days = html.indexOf("programme-days");
        int notice = html.indexOf("programme-movable");
        int nav = html.indexOf("programme-nav");

        assertThat(notice).as("il promemoria c'è").isGreaterThan(0);
        assertThat(notice).as("dopo le sette righe").isGreaterThan(days);
        assertThat(notice).as("e prima dei comandi per sfogliare").isLessThan(nav);

        String tag = html.substring(html.lastIndexOf('<', notice), html.indexOf('>', notice));
        assertThat(tag)
                .as("un toast se ne andrebbe dopo quattro secondi")
                .contains("alert-notice")
                .doesNotContain("alert-success");
        assertThat(html)
                .as("e nomina il posto dove si spostano, invece di dire «altrove»")
                .contains("potrai spostare")
                .contains("Attivit\u00e0 programmate");
    }

    /** Le stazioni di Hyrox stanno dentro la giornata, e arrivano col loro nome. */
    @Test
    @DisplayName("le stazioni compaiono nella corsa compromessa")
    void theStationsAreOnThePage() {
        String html = render(8);

        assertThat(html).contains("programme-stations").contains("Sled push");
    }

    /**
     * L'elenco dei piani, reso per davvero.
     *
     * <p>È il pezzo nuovo con più espressioni composte a runtime della pagina — una chiave di
     * messaggio costruita col nome della gara, due chiavi con {@code choice} e un argomento, tre
     * attributi scritti dentro un {@code th:attr} — e sono tutte cose che una grep sul sorgente vede
     * uguali sia scritte bene sia scritte male. Un {@code choice} malformato <b>esplode al
     * rendering</b>; un'espressione non valida ferma Thymeleaf a metà pagina con stato 200.
     */
    @Test
    @DisplayName("l'elenco dei piani si rende, con i suoi numeri e la sua domanda")
    void thePlansRenderWithTheirNumbers() {
        String html = render(6);

        String plans = html.substring(html.indexOf("id=\"piani\""));
        assertThat(plans)
                .as("dal 25/09 i piani sono righe come quelle dello storico")
                .contains("record-list")
                .contains("record-tile")
                .doesNotContain("programme-plan-list");
        assertThat(plans)
                .as("il conto che fa riconoscere il piano di troppo, accordato col numero")
                .contains("42 allenamenti")
                .contains("1 allenamento<");
        assertThat(html)
                .as("e le parole arrivano risolte, non come chiavi")
                .doesNotContain("programme.plans.")
                .doesNotContain("programme.goal.");
        assertThat(html)
                .as("la domanda e le due risposte viaggiano sul bottone premuto")
                .contains("Sei sicuro?")
                .contains("Sì, eliminalo")
                .contains("No, tienilo");
        assertThat(plans)
                .as("uno solo dei due e' quello in corso")
                .containsOnlyOnce("programme-plan-now");
        // Luca, 25/09, sulla riga che a 360 punti tagliava nome e data: «ok come nel mock». Il
        // numero va nella riga piccola, accanto alla data, e a destra c'e' lo stato: una parola
        // corta, che non si mangia il nome. E il piano che non si segue piu' dice che e' chiuso -
        // una colonna vuota accanto a un'altra con la parola si legge come un difetto.
        assertThat(plans)
                .as("il conto nella riga piccola, dopo la data")
                .containsPattern("record-sub\"><span>[^<]+</span> · <span>42 allenamenti</span>");
        assertThat(plans)
                .as("a destra lo stato: in corso, o chiuso")
                .contains("record-state programme-plan-now\">in corso<")
                .contains("record-state\">chiuso<");
    }

    /**
     * Il recap delle gare, reso con il frammento della home.
     *
     * <p>Un {@code th:replace} verso un altro file è una delle espressioni che, se sbagliata, ferma
     * Thymeleaf a metà pagina con stato 200 — e il frammento prende un parametro, quindi «sbagliata»
     * comprende anche «chiamata con un nome che qui non esiste». Solo il rendering lo trova.
     */
    @Test
    @DisplayName("le gare segnate si rendono con la stessa riga della home")
    void theRacesRenderWithTheHomeRow() {
        String html = render(6);

        assertThat(html)
                .as("la riga e' quella della home, non una seconda scrittura: dal 26/09 una riga"
                        + " di elenco, con la casella del giorno a sinistra")
                .containsPattern("class=\"record-tile event-row[^\"]*\"")
                .contains("record-ico-day")
                .contains("10k Milano");
        assertThat(html)
                .as("con la data intera per chi legge con lo screen reader, e il conto dei giorni")
                .contains("22 SET 2026")
                .contains("fra 8 giorni");
        assertThat(html)
                .as("e si tocca per correggerla: e' anche il modo di togliere una gara doppia")
                .contains("/events?edit=");
    }

    @Test
    @DisplayName("i quattro bottoni del feedback ci sono, e il quinto no")
    void theFourButtonsAreThere() {
        String html = render(4);

        int from = html.indexOf("programme-buttons");
        String row = html.substring(from, html.indexOf("</div>", from));

        assertThat(row.split("<button").length - 1)
                .as("quattro correzioni, non cinque")
                .isEqualTo(4);
        assertThat(row).contains("Troppo").contains("Un giorno in più");
        assertThat(row)
                .as("NOTE_ONLY non è una correzione: è il modulo spedito con la sola nota")
                .doesNotContain("NOTE_ONLY");
    }

    private static String render(int shown) {
        return render(shown, java.util.Map.of());
    }

    /**
     * La pagina con qualcosa in più nel modello, come lo mette un flash: la frase di una gara tolta
     * (taglio 8, critica al piano E4), un risultato respinto.
     */
    static String renderWith(java.util.Map<String, Object> extra) {
        return render(4, extra);
    }

    private static String render(int shown, java.util.Map<String, Object> extra) {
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

        List<WeekProgramme> weeks = programme();
        WebContext context = new WebContext(exchange, Locale.ITALIAN);
        context.setVariable(
                ThymeleafEvaluationContext.THYMELEAF_EVALUATION_CONTEXT_CONTEXT_VARIABLE_NAME,
                new ThymeleafEvaluationContext(spring, null));
        context.setVariable("generatorOn", true);
        context.setVariable("cycle", cycle());
        context.setVariable("weeks", weeks);
        context.setVariable("week", weeks.get(shown - 1));
        context.setVariable("shown", shown);
        context.setVariable("todayWeek", 1);
        context.setVariable("adjustments", ProgrammeAdjustment.values());
        /*
          Due piani, ed e' la situazione da cui e' nata questa parte della pagina: "piu' piani di
          allenamento generano piu' allenamenti che si sovrappongono agli altri". Uno in corso e uno
          abbandonato che si porta ancora dietro mezzo programma.
        */
        /*
          "Se aperto deve mostrare un recap delle gare fissate": la riga e' quella della home,
          frammento compreso, e il frammento e' il punto - una seconda scrittura della stessa riga
          diverge al primo ritocco.
        */
        context.setVariable("races", List.of(
                new app.hybrx.dto.AthleteEventView(UUID.randomUUID(), MONDAY.plusDays(8),
                        app.hybrx.model.EventKind.RACE, "10k Milano", null,
                        app.hybrx.model.SportType.RUNNING, 8, null, null)));
        context.setVariable("plans", List.of(
                new app.hybrx.dto.PlanInTheAgenda(UUID.randomUUID(), RaceGoal.HYROX,
                        "6 dicembre 2026", true, 42, 0),
                new app.hybrx.dto.PlanInTheAgenda(UUID.randomUUID(), RaceGoal.MARATHON,
                        "31 agosto 2026", false, 1, 3)));
        context.setVariable("unavailable", Set.of(DayOfWeek.SATURDAY));
        context.setVariable("weekdays", DayOfWeek.values());
        extra.forEach(context::setVariable);
        /*
          Solo <main>, non la pagina dentro al layout. Il layout chiede #authorization, che vuole un
          contesto di sicurezza vero: montarlo qui vorrebbe dire che questo test fallisce per una
          ragione che non ha niente a che fare con la pagina che verifica. Il selettore "main" e' lo
          stesso che il template passa al layout - ~{::main} - quindi si rende esattamente cio' che
          la pagina mette dentro, che e' tutto quello che questa classe deve guardare.
        */
        return ((TemplateEngine) engine).process("training/programme",
                java.util.Set.of("main"), context);
    }
}
