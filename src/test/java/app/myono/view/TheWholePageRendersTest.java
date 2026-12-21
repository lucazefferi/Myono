package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Matcher;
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

import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.service.AthleteClock;
import app.myono.service.DashboardService;
import app.myono.service.MemoryService;
import app.myono.service.PlannedSessionService;
import app.myono.service.PlannedSessionService.AgendaDay;
import app.myono.service.TrainingPlanService;

/**
 * <b>La pagina si rende TUTTA, non un pezzo per volta.</b>
 *
 * <p>Questo test è nato da sei cicli buttati. Il sintomo riportato era <i>«lo spostamento delle
 * icone non funziona»</i>, e insieme <i>«se seleziono un allenamento e clicco sposta, ricarica la
 * pagina»</i>. Ho cercato per sei volte nel trascinamento, e il trascinamento non c'entrava niente:
 * <b>{@code app.js} non arrivava proprio.</b>
 *
 * <p>La causa era un {@code th:fragment} dichiarato <b>dentro</b> a {@code <main>}. La pagina si
 * consegna al layout come {@code ~{::main}} — cioè selezionando {@code <main>} e rendendolo — e un
 * frammento dentro a quella selezione non viene saltato: viene processato lì dov'è, con i parametri
 * non legati. {@code ${cell.sessions()}} su un {@code cell} nullo è {@code EL1011E}, e da lì in giù
 * <b>Thymeleaf si ferma</b>: risposta troncata <b>con stato 200</b>, e il {@code <script>} in fondo
 * al layout non arriva mai. Sullo schermo sembrano tre difetti scollegati, e sopra al punto di
 * rottura la pagina sembra a posto — la settimana e il mese stanno prima.
 *
 * <p><b>Perché nessun test lo vedeva:</b> ogni prova di resa su questa pagina usava un selettore —
 * {@code #settimana}, {@code #mese} — e il pezzo rotto stava fuori da tutti e due. Rendere un
 * frammento non dimostra che la pagina si renda: è la stessa lezione di
 * {@code TheProposalReachesThePageTest}, un giro più in là.
 */
class TheWholePageRendersTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate LUNEDI = LocalDate.of(2026, 10, 5);
    private static final LocalDate OGGI = LUNEDI.plusDays(2);

    /**
     * <b>Il cuore del file.</b> Rende {@code <main>} per intero, che è esattamente ciò che il layout
     * riceve, e pretende che arrivi fino in fondo.
     */
    @Test
    @DisplayName("l'agenda si rende tutta: nessun frammento a parametri nudi dentro a <main>")
    void theAgendaRendersToTheEnd() {
        String main = render(context -> {
            context.setVariable("agendaWeek", settimana());
            context.setVariable("agendaWeekOffset", 0);
            context.setVariable("agendaWeekFirst", -1);
            context.setVariable("agendaWeekLast", 12);
            context.setVariable("agendaWeekRange", "5 - 11 ottobre");
            context.setVariable("agendaHasRecorded", false);
            context.setVariable("today", OGGI);
            context.setVariable("openSession", null);
            context.setVariable("monthOffset", 0);
            context.setVariable("month", mese());
            context.setVariable("sports", SportType.plannable());
            context.setVariable("plans", List.of());
            context.setVariable("plannedWeeks", app.myono.dto.OutsideWeek.group(List.of(seduta(LUNEDI.plusDays(20))),
                    LUNEDI, LUNEDI.plusDays(31), List.of(), null));
            context.setVariable("plansInAgenda", 0L);
            context.setVariable("chosenDay", null);
        });

        // Il taglio non è un errore: è una risposta che finisce prima. Quindi si guarda la FINE.
        assertThat(main.trim())
                .as("la pagina arriva in fondo: una resa troncata non chiude <main>, e nessuno"
                        + " se ne accorge perché lo stato resta 200")
                .endsWith("</main>");
        // E le tre carte nell'ordine in cui stanno nel file. La terza conta piu' delle altre: e'
        // quella che sta DOPO il punto in cui la pagina si spezzava, quindi e' la sola che una resa
        // troncata perderebbe mentre le prime due arrivano intatte - che e' il motivo per cui a
        // schermo il difetto non si vedeva.
        // Il mese sta sopra alla settimana dal 06/11 (Luca: «Voglio che sopra ci sia il calendario mensile e sotto quello
        // settimanale»).
        assertThat(main.indexOf("agenda-month-grid")).isGreaterThanOrEqualTo(0);
        // Since 19/12 the month is inside the week's card, under the week («unire le due sezioni in una sola»).
        assertThat(main.indexOf("agenda-month-grid"))
                .isGreaterThan(main.indexOf("agenda-week-card"));
        assertThat(main.indexOf("agenda-outside"))
                .as("la carta che sta dopo il punto di rottura: le sedute fuori da questa settimana")
                .isGreaterThan(main.indexOf("agenda-month-grid"));
    }

    /**
     * 19/12, Luca: «unire le due sezioni in una sola leggibile», «ricorda la scelta». The month is inside the week's card and
     * the card arrives open on it when the athlete left it there (monthOpen); under it «Prossime», a row per session in its
     * colour, and «Piano in corso» with a column per week. Rendered whole, because a page that stops halfway looks fine above
     * the break.
     */
    @Test
    @DisplayName("il calendario è una carta sola, aperta sul mese se l'atleta l'ha lasciata così, con «Prossime» e «Piano in corso»")
    void theCalendarIsOneCard() {
        app.myono.dto.PlanGlance glance = new app.myono.dto.PlanGlance(UUID.randomUUID(), "Corsa e palestra", null,
                LocalDate.of(2027, 2, 28), 71, 2, 12,
                java.util.stream.IntStream.range(0, 12)
                        .mapToObj(i -> new app.myono.dto.PlanGlance.Bar(i == 11 ? 58 : 100, i < 1, i == 1)).toList(),
                3, 2, 22);
        String main = render(context -> {
            context.setVariable("agendaWeek", settimana());
            context.setVariable("agendaWeekOffset", 0);
            context.setVariable("agendaWeekFirst", -1);
            context.setVariable("agendaWeekLast", 12);
            context.setVariable("agendaWeekRange", "5 - 11 ottobre");
            context.setVariable("agendaHasRecorded", false);
            context.setVariable("today", OGGI);
            context.setVariable("monthOffset", 0);
            context.setVariable("month", mese());
            context.setVariable("sports", SportType.plannable());
            context.setVariable("plans", List.of());
            context.setVariable("plannedWeeks", List.of());
            context.setVariable("plansInAgenda", 0L);
            context.setVariable("monthOpen", true);
            context.setVariable("nextSessions", List.of(seduta(LUNEDI.plusDays(3))));
            context.setVariable("planGlance", glance);
        });

        assertThat(main.trim()).endsWith("</main>");
        String card = main.substring(main.indexOf("agenda-week-card"), main.indexOf("agenda-next"));
        assertThat(card).as("aperta sul mese, e il mese sta nella carta della settimana").contains("is-month")
                .contains("agenda-month-grid").contains("data-month-toggle").contains("aria-expanded=\"true\"");
        assertThat(main).doesNotContain("class=\"card agenda-month-card\"");
        assertThat(main).contains("agenda-next-row").contains("tint-easy").contains("8 km");
        assertThat(main).contains("Corsa e palestra").contains("71 giorni").contains("Settimana 2 di 12")
                .contains("h-100 is-now").contains("h-60").contains("Questa settimana")
                .contains("<span class=\"agenda-glance-stat-n\">3</span><span class=\"agenda-glance-stat-w\">palestre</span>");
    }

    /**
     * Come l'atleta organizza la settimana, dal 30/10 nella pagina «Organizza» (era un foglio del calendario): la riga dice da
     * dove viene la regola, e le caselle nascono con le scelte già fatte - una scelta che la pagina non mostra spuntata è una
     * scelta che il prossimo tocco cancella, perché il modulo le manda tutte e due.
     *
     * <p>Chiesto così: <i>«dovrebbe sapere che io corro e faccio palestra in giorni diversi»</i>, e poi <i>«Nel menu laterale
     * non è ancora presente la voce "organizza"»</i>.
     */
    @Test
    @DisplayName("le regole della settimana si leggono in «Organizza», e le caselle nascono con le scelte fatte")
    void theWeekRulesAreOnThePage() {
        String main = render("user/organize", context -> {
            context.setVariable("habitsApart", "learnedApart");
            context.setVariable("habitsStated", "");
            context.setVariable("alikeChoice", "mai");
            context.setVariable("habitsOftenLabel", "mercoledì");
        });

        assertThat(main.trim()).endsWith("</main>");
        assertThat(main).contains("Corsa e palestra in giorni diversi: è quello che fai da otto settimane")
                .contains("Salti spesso di mercoledì").contains("href=\"/planned?ripianifica=#settimana\"")
                .doesNotContain("/orari").contains("href=\"/memory\"")
                .contains("data-avail-autosave").contains("La vigilia di una gara");
        assertThat(main).containsPattern("<input[^>]*id=\"apart-unset\"[^>]*checked")
                .containsPattern("<input[^>]*id=\"alike-mai\"[^>]*checked")
                .doesNotContainPattern("<input[^>]*id=\"alike-si\"[^>]*checked")
                .as("«Quando approvo io» c'è, e non è scelta (Luca, 05/11)").contains("id=\"alike-chiedi\"")
                .doesNotContainPattern("<input[^>]*id=\"alike-chiedi\"[^>]*checked")
                .doesNotContainPattern("<input[^>]*id=\"apart-apart\"[^>]*checked");
    }

    /**
     * E la regola in forma di fatto sul sorgente, che è l'unica cosa per cui una lettura del testo
     * è lo strumento giusto: <b>nessuna pagina dichiara un {@code th:fragment} dentro al
     * {@code <main>} che poi consegna al layout.</b>
     *
     * <p>Renderlo una volta prova che oggi sta bene; questa riga lo tiene per tutte le pagine e per
     * tutte le volte, e costa una lettura di cartella.
     *
     * <p><b>Solo quelli con i parametri</b>, ed è la prima cosa che questo test mi ha insegnato:
     * {@code training/programme.html} dichiara {@code th:fragment="week"} dentro al suo
     * {@code <main>} e sta benissimo, perché un frammento senza parametri reso lì dov'è trova il
     * modello vero della pagina e non ha niente di nudo da valutare. È la parentesi che fa la
     * differenza, non il frammento.
     */
    @Test
    @DisplayName("nessun th:fragment vive dentro al <main> che la pagina consegna al layout")
    void noFragmentIsDeclaredInsideTheMainThatIsHandedOver() throws IOException {
        Path templates = Path.of("src/main/resources/templates");
        try (var files = Files.walk(templates)) {
            for (Path file : files.filter(f -> f.toString().endsWith(".html")).toList()) {
                String source = Files.readString(file, StandardCharsets.UTF_8)
                        .replaceAll("(?s)<!--.*?-->", "");
                if (!source.contains("~{::main}")) {
                    continue;
                }
                Matcher apre = Pattern.compile("<main[\\s>]").matcher(source);
                if (!apre.find()) {
                    continue;
                }
                int chiude = source.indexOf("</main>", apre.end());
                assertThat(source.substring(apre.start(), chiude < 0 ? source.length() : chiude))
                        .as(file + ": un th:fragment qui dentro viene reso con i parametri nudi,"
                                + " e la pagina si tronca con stato 200")
                        .doesNotContainPattern("th:fragment=\"[^\"]*\\(");
            }
        }
    }

    /**
     * S-086: una seduta saltata di proposito, in una settimana ancora da vivere, porta il segno della
     * saltata. Senza, la palestra tolta dalla chat aveva la stessa icona piena della corsa accanto.
     */
    @Test
    @DisplayName("sull'agenda una seduta saltata ha il segno della saltata, una da fare no")
    void aSkippedSessionLooksSkippedOnTheAgenda() {
        PlannedSessionView tolta = new PlannedSessionView(UUID.randomUUID(), SportType.STRENGTH,
                LUNEDI.plusDays(3), null, null, (short) 60, null, null, null,
                PlannedStatus.SKIPPED, null, null);
        String main = render(context -> {
            context.setVariable("agendaWeek", java.util.stream.IntStream.range(0, 7)
                    .mapToObj(LUNEDI::plusDays)
                    .map(day -> new AgendaDay(day, day.equals(LUNEDI.plusDays(3))
                            ? List.of(seduta(day), tolta) : List.of()))
                    .toList());
            context.setVariable("agendaWeekOffset", 0);
            context.setVariable("agendaWeekFirst", -1);
            context.setVariable("agendaWeekLast", 12);
            context.setVariable("agendaWeekRange", "5 - 11 ottobre");
            context.setVariable("agendaHasRecorded", false);
            context.setVariable("today", OGGI);
            context.setVariable("openSession", null);
            context.setVariable("monthOffset", 0);
            context.setVariable("month", mese());
            context.setVariable("sports", SportType.plannable());
            context.setVariable("plans", List.of());
            context.setVariable("plannedWeeks", List.of());
        });

        java.util.regex.Matcher discs = java.util.regex.Pattern
                .compile("<label class=\"agenda-disc([^\"]*)\" for=\"manage-([0-9a-f-]+)\"")
                .matcher(main);
        java.util.Map<String, String> classes = new java.util.HashMap<>();
        while (discs.find()) {
            classes.put(discs.group(2), discs.group(1));
        }
        assertThat(classes.get(tolta.id().toString())).contains("agenda-disc-missed");
        assertThat(classes).hasSize(2);
        assertThat(classes.values()).filteredOn(c -> c.contains("agenda-disc-missed")).hasSize(1);
    }

    private static PlannedSessionView seduta(LocalDate day) {
        return new PlannedSessionView(UUID.randomUUID(), SportType.RUNNING, day, null,
                new BigDecimal("8.0"), (short) 45, null, null, null,
                PlannedStatus.PLANNED, null, null);
    }

    private static List<AgendaDay> settimana() {
        return java.util.stream.IntStream.range(0, 7)
                .mapToObj(LUNEDI::plusDays)
                .map(day -> new AgendaDay(day, day.equals(LUNEDI.plusDays(3))
                        ? List.of(seduta(day)) : List.of()))
                .toList();
    }

    private static PlannedSessionService.MonthGrid mese() {
        PlannedSessionRepository sessions = mock(PlannedSessionRepository.class);
        ActivityRepository activities = mock(ActivityRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(OGGI);
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        when(sessions.between(eq(ATHLETE), any(), any())).thenReturn(List.of());
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(
                eq(ATHLETE), any(Instant.class), any(Instant.class))).thenReturn(List.of());
        return new PlannedSessionService(sessions, activities, mock(TrainingPlanService.class),
                clock, mock(DashboardService.class), mock(MemoryService.class))
                .month(ATHLETE, 0);
    }

    /**
     * <b>S-056.</b> Il dettaglio di una corsa si fermava alla riga del passo, con stato 200: un
     * apostrofo scritto {@code '''} dentro un'espressione, che Thymeleaf non sa leggere. Ogni corsa e
     * ogni camminata, cioè ogni attività con un passo, e sotto quella riga niente - né le zone, né il
     * comando per cancellarla, né lo script in fondo al layout. Visto nei log di produzione del 22/09.
     */
    @Test
    @DisplayName("il dettaglio di una corsa si rende fino al comando per cancellarla")
    void aRunDetailRendersToTheEnd() {
        String main = render("activity/detail", context -> {
            context.setVariable("activity", new app.myono.dto.ActivityDetail(UUID.randomUUID(),
                    java.time.Instant.parse("2026-09-22T17:00:00Z"), "RUNNING", null, 3000, 10000.0,
                            300.0, 150, null, null, null, List.of(),
                    3000, false, null, null, null, false, null));
            context.setVariable("hasDetailedData", false);
            // Il costruttore vero è package-private di proposito: basta il pezzo che il template usa.
            context.setVariable("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        });

        assertThat(main).as("il passo, scritto come nel resto dell'applicazione").contains("5:00 /km");
        assertThat(main).as("e la pagina arriva in fondo").contains("/delete");
    }

    /**
     * Il tempo effettivo, sulla pagina dell'attività (Davide, 25/09): il tempo si scrive come
     * orologio, 28:59 e non «28 min», e il modulo per correggerlo sta in vista, in una carta sua,
     * con il tempo del dispositivo detto sopra alle tre caselle.
     */
    @Test
    @DisplayName("la pagina dell'attività scrive il tempo come orologio e offre il tempo effettivo")
    void theEffectiveTimeIsOffered() throws Exception {
        String main = render("activity/detail", context -> {
            context.setVariable("activity", new app.myono.dto.ActivityDetail(UUID.randomUUID(),
                    java.time.Instant.parse("2026-09-25T06:00:00Z"), "RUNNING", null, 1500, 6000.0,
                            250.0, 160, null, null, null, List.of(),
                    1739, true, null, null, null, false, null));
            context.setVariable("hasDetailedData", false);
            context.setVariable("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        });
        java.nio.file.Files.createDirectories(java.nio.file.Path.of("target/attivita"));
        java.nio.file.Files.writeString(java.nio.file.Path.of("target/attivita/tempo.html"), main);

        assertThat(main).contains("Tempo effettivo").contains("25:00")
                .contains("/time\"")
                .containsPattern("name=\"minutes\"[^>]*value=\"25\"")
                .containsPattern("name=\"seconds\"[^>]*placeholder=\"sec\"")
                .contains("Il dispositivo dice 28:59.");

        // In vista, non dietro a una piega: «il form per inserire il tempo effettivo deve essere
        // più evidente» (25/09), con la piega di prima cerchiata sul telefono. Una carta sua, con
        // il titolo, e il salva che e' il comando della carta.
        int modulo = main.indexOf("/time\"");
        assertThat(main.lastIndexOf("<details", modulo))
                .as("il modulo del tempo effettivo non sta dentro a una piega")
                .isLessThanOrEqualTo(main.lastIndexOf("</details>", modulo));
        int carta = main.lastIndexOf("<section class=\"card", modulo);
        assertThat(carta).as("una carta sua").isPositive();
        assertThat(main.substring(carta, modulo)).contains("<h3>Tempo effettivo</h3>");
        assertThat(main.substring(modulo, main.indexOf("</form>", modulo)))
                .contains("btn btn-primary");
    }

    /**
     * Un'attività senza grafici dice perché non ci sono. <i>«L'attività è di oggi perché dice che i
     * grafici non sono disponibili?»</i> (25/09): diceva «i valori secondo per secondo di questa seduta
     * non sono più conservati» anche a una corsa arrivata da un orologio la mattina stessa, che il
     * dettaglio non l'aveva mai avuto. La frase nuova è di Luca, per tutte: <i>«sostituisci tutti con
     * la frase che ho scritto»</i>.
     */
    @Test
    @DisplayName("senza grafici la pagina dice che per ora arrivano solo dai file .FIT")
    void theMissingChartsSayWhy() {
        String main = render("activity/detail", context -> {
            context.setVariable("activity", new app.myono.dto.ActivityDetail(UUID.randomUUID(),
                    java.time.Instant.parse("2026-09-25T09:35:00Z"), "RUNNING", null, 1739, 6010.0,
                            289.3, 158, null, null, null, List.of(),
                    1739, false, null, null, null, false, null));
            context.setVariable("hasDetailedData", false);
            context.setVariable("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        });

        assertThat(main)
                // Dal 21/12 l'avviso grande, con il bottone che apre il caricamento di questa attività.
                .contains("Non vedi i grafici della tua sessione?")
                .contains("data-sheet-open=\"carica-")
                .doesNotContain("non sono più conservati");
    }

    /**
     * Luca, 21/12: «Togli cadenza e passo e metti un avviso bello grosso "non vedi i grafici della tua sessione?"». With the
     * phone's heart rate alone the charts card opens with the notice, and its button opens this workout's upload sheet.
     */
    @Test
    @DisplayName("grafici del solo telefono: l'avviso grande in cima alla carta, con il caricamento di questa attività")
    void thePhonesChartsAskForTheScreenshots() {
        UUID id = UUID.randomUUID();
        java.util.function.Function<Boolean, String> page = phoneOnly -> render("activity/detail", context -> {
            context.setVariable("activity", new app.myono.dto.ActivityDetail(id,
                    java.time.Instant.parse("2026-12-20T15:36:00Z"), "RUNNING", null, 2168, 5820.0,
                            511.0, 153, null, null, null, List.of(),
                    2168, false, null, null, null, false, null));
            context.setVariable("hasDetailedData", true);
            context.setVariable("chartsFromPhoto", false);
            context.setVariable("chartsPhoneOnly", phoneOnly);
            context.setVariable("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        });

        String charts = page.apply(true);
        charts = charts.substring(charts.indexOf("id=\"charts\""));
        assertThat(charts.indexOf("Non vedi i grafici della tua sessione?")).as("in cima alla carta")
                .isPositive().isLessThan(charts.indexOf("id=\"chart-hr\""));
        assertThat(charts).contains("data-sheet-open=\"carica-" + id + "\"")
                .contains("href=\"/activities/" + id + "?dati=" + id + "#carica-" + id + "\"");
        assertThat(page.apply(false)).doesNotContain("Non vedi i grafici della tua sessione?");
    }

    /**
     * I lap, come nella tabella di Garmin: <i>«Myono non mostra i lap nei dettagli attività,
     * aggiungere»</i> (Luca, 25/09). Resa, con le intestazioni, una riga per lap e il totale; e senza
     * lap la carta non c'è.
     */
    @Test
    @DisplayName("i lap: Lap, Tempo, Distanza, Passo medio, e il totale; senza lap nessuna carta")
    void theLapsAreATable() {
        java.util.function.Function<app.myono.dto.ActivityLaps, String> page = laps -> render("activity/detail", context -> {
            context.setVariable("activity", new app.myono.dto.ActivityDetail(UUID.randomUUID(),
                    java.time.Instant.parse("2026-09-25T09:35:00Z"), "RUNNING", null, 628, 2007.5,
                            313.0, 158, null, null, null, List.of(),
                    628, false, null, null, null, false, null));
            context.setVariable("hasDetailedData", false);
            context.setVariable("laps", laps);
            context.setVariable("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        });

        String main = page.apply(new app.myono.dto.ActivityLaps(List.of(
                new app.myono.dto.ActivityLap(1, 317.7, 1000.0),
                new app.myono.dto.ActivityLap(2, 309.8, 1000.0),
                new app.myono.dto.ActivityLap(3, 1.5, 7.5))));

        int card = main.indexOf("lap-card");
        assertThat(card).as("la carta dei lap c'è").isPositive();
        String table = main.substring(card, main.indexOf("</table>", card));
        assertThat(table).contains("Passo medio").contains("min/km")
                .contains("<td>5:17.7</td>").contains("<td>1,00</td>").contains("<td>5:18</td>")
                .contains("Totale").contains("<td>10:29.0</td>").contains("<td>2,01</td>");
        assertThat(page.apply(new app.myono.dto.ActivityLaps(List.of()))).doesNotContain("lap-card");
    }

    /**
     * Sotto ai grafici, fino a quando restano: il file caricato si butta dopo l'import, quindi i
     * campioni nel database sono l'unica copia del dettaglio, e spariscono dopo 13 mesi. Chiesto il
     * 23/09: <i>«specifica che i valori telemetrici sono disponibili per 13 mesi»</i>.
     */
    @Test
    @DisplayName("una corsa con i grafici dice fino a quando restano")
    void aRunWithChartsSaysUntilWhen() {
        String main = render("activity/detail", context -> {
            context.setVariable("activity", new app.myono.dto.ActivityDetail(UUID.randomUUID(),
                    java.time.Instant.parse("2026-09-22T17:00:00Z"), "RUNNING", null, 3000, 10000.0,
                            300.0, 150, null, null, null, List.of(),
                    3000, false, null, null, null, false, null));
            context.setVariable("hasDetailedData", true);
            context.setVariable("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        });

        assertThat(main).contains("22/10/2027").contains("13");
    }

    /**
     * Potenza e cadenza, chieste il 24/09: <i>«potenza e cadenza implementa»</i>. La potenza media e
     * la massima, la cadenza come la legge chi corre - 88 per gamba sono 176 passi al minuto - e un
     * grafico per ciascuna, con il suo nome nella lingua della pagina e non il nome della colonna.
     */
    @Test
    @DisplayName("una corsa con potenza e cadenza le mostra, e ogni grafico ha il suo nome")
    void aRunShowsPowerAndCadence() {
        String main = render("activity/detail", context -> {
            context.setVariable("activity", new app.myono.dto.ActivityDetail(UUID.randomUUID(),
                    java.time.Instant.parse("2026-09-22T17:00:00Z"), "RUNNING", null, 3000, 10000.0,
                            300.0, 150, 250, 410, 88, List.of(),
                    3000, false, null, null, null, false, null));
            context.setVariable("hasDetailedData", true);
            context.setVariable("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        });

        assertThat(main).contains("250 W").contains("410 W").contains("176 passi/min");
        assertThat(main).contains("id=\"chart-power\"").contains("id=\"chart-cadence\"");
        assertThat(main).contains("data-label=\"Potenza (W)\"")
                .contains("data-label=\"Cadenza (passi/min)\"")
                .contains("data-label=\"Frequenza cardiaca (bpm)\"");
    }

    private static String render(Consumer<WebContext> model) {
        return render("training/planned", model);
    }

    private static String render(String template, Consumer<WebContext> model) {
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
                .process(template, java.util.Set.of("main"), context);
    }
}
