package app.hybrx.view;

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

import app.hybrx.dto.PlannedSessionView;
import app.hybrx.model.PlannedStatus;
import app.hybrx.model.SportType;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.PlannedSessionRepository;
import app.hybrx.service.AthleteClock;
import app.hybrx.service.DashboardService;
import app.hybrx.service.MemoryService;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.PlannedSessionService.AgendaDay;
import app.hybrx.service.TrainingPlanService;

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
            context.setVariable("planned", List.of(seduta(LUNEDI.plusDays(20))));
            context.setVariable("plansInAgenda", 0L);
            context.setVariable("chosenDay", null);
            context.setVariable("proposal", null);
            context.setVariable("canPropose", false);
            context.setVariable("intake", null);
            context.setVariable("load", null);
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
        assertThat(main.indexOf("agenda-week-card")).isGreaterThanOrEqualTo(0);
        assertThat(main.indexOf("agenda-month-grid"))
                .isGreaterThan(main.indexOf("agenda-week-card"));
        assertThat(main.indexOf("agenda-outside"))
                .as("la carta che sta dopo il punto di rottura: le sedute fuori da questa settimana")
                .isGreaterThan(main.indexOf("agenda-month-grid"));
    }

    /**
     * Come l'atleta organizza la settimana: la riga dice da dove viene la regola, e il foglio nasce
     * con le scelte già fatte. Dal 26/09 la riga è corta («dal tuo storico», fuori dal foglio) e le
     * tre frasi intere stanno in cima al foglio: la prova le chiede tutte e due, ognuna al suo posto.
     *
     * <p>Chiesto così: <i>«dovrebbe sapere che io corro e faccio palestra in giorni diversi»</i>. Reso
     * davvero, perché è un foglio che si apre sulla pagina più fragile dell'applicazione (vedi sopra)
     * e perché una scelta che il foglio non mostra spuntata è una scelta che il prossimo salvataggio
     * cancella.
     */
    @Test
    @DisplayName("le regole della settimana si leggono sulla pagina, e il foglio nasce con le scelte fatte")
    void theWeekRulesAreOnThePage() {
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
            context.setVariable("planned", List.of());
            context.setVariable("plansInAgenda", 0L);
            context.setVariable("habitsApart", "learnedApart");
            context.setVariable("habitsStated", "");
            context.setVariable("habitsNever", List.of("MONDAY"));
            context.setVariable("habitsNeverLabel", "lunedì");
            context.setVariable("habitsOftenLabel", "mercoledì");
            context.setVariable("habitDays", app.hybrx.dto.WeekdayChoice.week(Locale.ITALIAN));
        });

        assertThat(main.trim()).endsWith("</main>");
        int sheet = main.indexOf("id=\"week-habits\"");
        String foglio = main.substring(sheet, main.indexOf("</dialog>", sheet));
        assertThat(foglio).contains("Corsa e palestra in giorni diversi: è quello che fai da otto settimane")
                .contains("Mai di lunedì.")
                .contains("Salti spesso di mercoledì");
        String fuori = main.substring(0, sheet) + main.substring(main.indexOf("</dialog>", sheet));
        assertThat(fuori)
                .as("e fuori dal foglio la riga dice in corto da dove viene")
                .contains("Diversi · dal tuo storico");
        assertThat(main).as("lunedì nasce spuntato")
                .containsPattern("value=\"MONDAY\"\\s+checked");
        assertThat(main).as("martedì no")
                .doesNotContainPattern("value=\"TUESDAY\"\\s+checked");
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
            context.setVariable("planned", List.of());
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
            context.setVariable("activity", new app.hybrx.dto.ActivityDetail(UUID.randomUUID(),
                    java.time.Instant.parse("2026-09-22T17:00:00Z"), "RUNNING", null, 3000, 10000.0,
                            300.0, 150, null, null, null, List.of(),
                    "FIT_UPLOAD", null, 3000, false, null));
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
            context.setVariable("activity", new app.hybrx.dto.ActivityDetail(UUID.randomUUID(),
                    java.time.Instant.parse("2026-09-25T06:00:00Z"), "RUNNING", null, 1500, 6000.0,
                            250.0, 160, null, null, null, List.of(),
                    "STRAVA", "123", 1739, true, null));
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
     * non sono più conservati» anche a una corsa arrivata da Strava la mattina stessa, che il
     * dettaglio non l'aveva mai avuto. La frase nuova è di Luca, per tutte: <i>«sostituisci tutti con
     * la frase che ho scritto»</i>.
     */
    @Test
    @DisplayName("senza grafici la pagina dice che per ora arrivano solo dai file .FIT")
    void theMissingChartsSayWhy() {
        String main = render("activity/detail", context -> {
            context.setVariable("activity", new app.hybrx.dto.ActivityDetail(UUID.randomUUID(),
                    java.time.Instant.parse("2026-09-25T09:35:00Z"), "RUNNING", null, 1739, 6010.0,
                            289.3, 158, null, null, null, List.of(),
                    "STRAVA", "123", 1739, false, null));
            context.setVariable("hasDetailedData", false);
            context.setVariable("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        });

        assertThat(main)
                .contains("Per ora non importiamo i grafici tramite sincronizzazione, ma solo tramite"
                        + " file .FIT: a breve implementeremo l&#39;importazione automatica dei grafici!")
                .doesNotContain("non sono più conservati");
    }

    /**
     * I lap, come nella tabella di Garmin: <i>«Hybrx non mostra i lap nei dettagli attività,
     * aggiungere»</i> (Luca, 25/09). Resa, con le intestazioni, una riga per lap e il totale; e senza
     * lap la carta non c'è.
     */
    @Test
    @DisplayName("i lap: Lap, Tempo, Distanza, Passo medio, e il totale; senza lap nessuna carta")
    void theLapsAreATable() {
        java.util.function.Function<app.hybrx.dto.ActivityLaps, String> page = laps -> render("activity/detail", context -> {
            context.setVariable("activity", new app.hybrx.dto.ActivityDetail(UUID.randomUUID(),
                    java.time.Instant.parse("2026-09-25T09:35:00Z"), "RUNNING", null, 628, 2007.5,
                            313.0, 158, null, null, null, List.of(),
                    "FIT_UPLOAD", null, 628, false, null));
            context.setVariable("hasDetailedData", false);
            context.setVariable("laps", laps);
            context.setVariable("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        });

        String main = page.apply(new app.hybrx.dto.ActivityLaps(List.of(
                new app.hybrx.dto.ActivityLap(1, 317.7, 1000.0),
                new app.hybrx.dto.ActivityLap(2, 309.8, 1000.0),
                new app.hybrx.dto.ActivityLap(3, 1.5, 7.5))));

        int card = main.indexOf("lap-card");
        assertThat(card).as("la carta dei lap c'è").isPositive();
        String table = main.substring(card, main.indexOf("</table>", card));
        assertThat(table).contains("Passo medio").contains("min/km")
                .contains("<td>5:17.7</td>").contains("<td>1,00</td>").contains("<td>5:18</td>")
                .contains("Totale").contains("<td>10:29.0</td>").contains("<td>2,01</td>");
        assertThat(page.apply(new app.hybrx.dto.ActivityLaps(List.of()))).doesNotContain("lap-card");
    }

    /**
     * Un allenamento di Strava senza grafici li ha chiesti a Strava: la carta dice che stanno
     * arrivando, o che Strava non li ha - non la frase «per ora non importiamo tramite
     * sincronizzazione», che per Strava non è più vera.
     */
    @Test
    @DisplayName("un allenamento di Strava senza grafici dice che arrivano, o che Strava non li ha")
    void aStravaWorkoutSaysWhereItsChartsAre() {
        assertThat(renderAsked(app.hybrx.service.strava.StravaCharts.Asked.COMING))
                .contains("I grafici stanno arrivando da Strava")
                .doesNotContain("tramite sincronizzazione");
        assertThat(renderAsked(app.hybrx.service.strava.StravaCharts.Asked.NONE))
                .contains("Strava non ha i valori secondo per secondo di questa attività.")
                .doesNotContain("tramite sincronizzazione");
    }

    private static String renderAsked(app.hybrx.service.strava.StravaCharts.Asked asked) {
        return render("activity/detail", context -> {
            context.setVariable("activity", new app.hybrx.dto.ActivityDetail(UUID.randomUUID(),
                    java.time.Instant.parse("2026-09-25T09:35:00Z"), "RUNNING", null, 1739, 6010.0,
                            289.3, 158, null, null, null, List.of(),
                    "STRAVA", "123", 1739, false, null));
            context.setVariable("hasDetailedData", false);
            context.setVariable("chartsFromStrava", asked);
            context.setVariable("when", new AvailableInTheAppTest.Clock(java.time.ZoneId.of("Europe/Rome")));
        });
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
            context.setVariable("activity", new app.hybrx.dto.ActivityDetail(UUID.randomUUID(),
                    java.time.Instant.parse("2026-09-22T17:00:00Z"), "RUNNING", null, 3000, 10000.0,
                            300.0, 150, null, null, null, List.of(),
                    "FIT_UPLOAD", null, 3000, false, null));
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
            context.setVariable("activity", new app.hybrx.dto.ActivityDetail(UUID.randomUUID(),
                    java.time.Instant.parse("2026-09-22T17:00:00Z"), "RUNNING", null, 3000, 10000.0,
                            300.0, 150, 250, 410, 88, List.of(),
                    "FIT_UPLOAD", null, 3000, false, null));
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
