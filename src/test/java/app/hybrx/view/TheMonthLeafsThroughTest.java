package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.PlannedSessionRepository;
import app.hybrx.service.AthleteClock;
import app.hybrx.service.DashboardService;
import app.hybrx.service.MemoryService;
import app.hybrx.service.PlannedSessionService;
import app.hybrx.service.PlannedSessionService.MonthGrid;
import app.hybrx.service.TrainingPlanService;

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
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il calendario del mese si sfoglia, con le frecce e col dito.
 *
 * <p><b>Chiesto così:</b> <i>"Aggiungi &lt;&gt; per scorrere i mesi con tocco e anche trascinamento,
 * come la settimana in homepage."</i>
 *
 * <p>Mostrava un mese solo, quello di oggi: una gara a dicembre e un blocco che finisce a novembre
 * non erano raggiungibili da qui, e l'unico modo di guardarli era sapere già la data.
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

    @Test
    @DisplayName("la finestra è tre mesi, e ognuno sa a che distanza sta da oggi")
    void theWindowIsThreeMonthsThatKnowTheirDistance() {
        List<MonthGrid> window = service.monthsAround(ATHLETE, -1, 1);

        assertThat(window).hasSize(3);
        assertThat(window).extracting(MonthGrid::offset).containsExactly(-1, 0, 1);
        assertThat(window).extracting(MonthGrid::month)
                .containsExactly(YearMonth.of(2026, 8), YearMonth.of(2026, 9), YearMonth.of(2026, 10));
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
        for (MonthGrid grid : service.monthsAround(ATHLETE, -1, 1)) {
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

    /** «Oggi» resta oggi in tutti e tre, non il primo giorno del mese che si sta guardando. */
    @Test
    @DisplayName("oggi è oggi anche sfogliando")
    void todayStaysTodayWhileLeafing() {
        List<MonthGrid> window = service.monthsAround(ATHLETE, -1, 1);

        assertThat(window.get(1).cells())
                .filteredOn(cell -> cell.isToday())
                .as("una casella sola, e nel mese di oggi")
                .hasSize(1);
        assertThat(window.get(0).cells()).noneMatch(cell -> cell.isToday());
        assertThat(window.get(2).cells()).noneMatch(cell -> cell.isToday());
        assertThat(window.get(0).cells())
                .as("il mese scorso è tutto passato")
                .allMatch(cell -> cell.isPast() || !cell.inMonth());
    }

    /**
     * È lo <b>stesso</b> carosello della home, classi comprese, e non una seconda copia: quelle
     * classi dicono «pista che scorre, pannelli che si agganciano, frecce che la muovono» — parlano
     * del meccanismo, non delle settimane. Il modulo in {@code app.js} le cerca per nome, quindi
     * riusarle vuol dire che il gesto è identico senza una riga in più.
     */
    @Test
    @DisplayName("il calendario usa il carosello della home, non una copia")
    void itReusesTheCarouselFromTheHome() throws IOException {
        String page = withoutMarkupComments(read(PAGE));

        assertThat(page).contains("class=\"week-carousel agenda-month\"");
        // La classe non e' piu' sola sul suo tag: la pista del mese ne porta una seconda, che e'
        // quella con cui il foglio le toglie lo scorrimento col dito - "settimana e mese nella
        // sezione attivita' programmate devono scorrere SOLO tramite frecce". Il nome dentro
        // all'attributo e non l'attributo per intero, che e' l'inciampo di casa: un confronto
        // sull'attributo completo si rompe il giorno che l'elemento prende una classe in piu'.
        assertThat(page).containsPattern("class=\"[^\"]*\\bweek-track\\b[^\"]*\" data-week-track>");
        assertThat(page)
                .contains("<section class=\"week-panel\" th:each=\"mese : ${monthWindow}\"")
                .contains("th:attr=\"data-week-offset=${mese.offset()}\"");

        String js = read(Path.of("src/main/resources/static/js/app.js"));
        assertThat(js)
                .as("un modulo solo: cerca le piste per attributo, non per pagina")
                .contains("document.querySelectorAll('[data-week-track]')");
    }

    /**
     * Le frecce sono collegamenti veri: senza JavaScript sfogliano ricaricando, e al bordo della
     * finestra ricaricano comunque — oltre i tre pannelli in pagina non c'è niente da far scorrere.
     */
    @Test
    @DisplayName("le frecce restano collegamenti, così sfogliano anche senza script")
    void theArrowsAreRealLinks() throws IOException {
        String page = withoutMarkupComments(read(PAGE));

        assertThat(page)
                .contains("th:href=\"@{/planned(mese=${monthOffset - 1})} + '#mese'\"")
                .contains("th:href=\"@{/planned(mese=${monthOffset + 1})} + '#mese'\"");
        assertThat(page)
                .as("e portano il passo che lo script usa per far scorrere invece di ricaricare")
                .contains("data-week-step=\"-1\"")
                .contains("data-week-step=\"1\"");

        assertThat(read(Path.of(
                        "src/main/java/app/hybrx/controller/PlannedSessionController.java")))
                .as("il parametro è limitato: un calendario infinito è un calendario in cui ci si perde")
                .contains("Math.max(-FURTHEST_MONTH, Math.min(FURTHEST_MONTH, mese == null ? 0 : mese))");
    }
}
