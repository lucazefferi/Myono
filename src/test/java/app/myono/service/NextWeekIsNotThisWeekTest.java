package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PlannedSessionView;
import app.myono.model.PlannedStatus;
import app.myono.model.SportType;
import app.myono.repository.DashboardCommentRepository;
import app.myono.repository.UserGoalRepository;

/**
 * Le sedute già prenotate per la settimana prossima non sono dovute in questa.
 *
 * <p><b>Il report.</b> <i>"Continua a conteggiare le sedute previste che è settimana prossima come
 * dovute in questa."</i> Il commento sotto l'anello diceva <i>"hai ancora 5.5 km di corsa e 2 sessioni
 * di camminata da coprire <b>entro oggi</b> per completare la settimana"</i>, di domenica, elencando
 * roba che l'atleta aveva messo in calendario per la settimana dopo.
 *
 * <p><b>La causa, e la sua forma.</b> {@code weekAhead()} arriva fino alla domenica della settimana
 * <em>prossima</em> — di proposito, così un piano accettato di sabato si vede il giorno stesso — e il
 * suo javadoc dice a chiare lettere che a decidere di quale settimana sia ogni riga tocca a chi
 * legge. I lettori sono due: {@code appendPlanCoverage} filtra davvero, {@code appendPlannedAhead}
 * non filtrava e metteva tutto sotto un titolo che diceva "i giorni che vengono" senza dire quali.
 *
 * <p>È la stessa forma di difetto del passo e della domanda finale: <b>un dato con due significati e
 * la disambiguazione che vive altrove</b>. Qui la divisione si fa in Java, perché stabilire da che
 * parte della domenica cade una data è un conto, e i conti non si chiedono al modello.
 */
class NextWeekIsNotThisWeekTest {

    private static final ZoneId UTC = ZoneId.from(ZoneOffset.UTC);
    /** Domenica 13 settembre 2026: l'ultimo giorno della settimana, come nel report. */
    private static final LocalDate SUNDAY = LocalDate.of(2026, 9, 13);
    private static final UUID ATHLETE = UUID.randomUUID();

    private DashboardCommentService service;

    private static PlannedSessionView session(SportType sport, LocalDate day) {
        return new PlannedSessionView(UUID.randomUUID(), sport, day, null, null, null, null, null,
                null, PlannedStatus.PLANNED, null, null);
    }

    @BeforeEach
    void setUp() {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(any(UUID.class))).thenReturn(SUNDAY);
        when(clock.zoneOf(any(UUID.class))).thenReturn(UTC);

        PlannedSessionService planned = mock(PlannedSessionService.class, RETURNS_DEEP_STUBS);
        // Quello che weekAhead restituisce: le due settimane, gia' divise dal tipo. Una camminata
        // oggi, che e' di questa settimana, e due sedute di lunedi' e martedi' prossimi, che non lo
        // sono. Prima era una lista sola e chi leggeva doveva ricordarsi di dividerla.
        when(planned.weekAhead(ATHLETE)).thenReturn(new app.myono.dto.OpenSessions(
                List.of(session(SportType.WALKING, SUNDAY)),
                List.of(session(SportType.STRENGTH, SUNDAY.plusDays(1)),
                        session(SportType.WALKING, SUNDAY.plusDays(2)))));
        when(planned.missed(ATHLETE)).thenReturn(List.of());
        when(planned.plannedFor(any(UUID.class), any())).thenReturn(List.of());
        when(planned.thisWeek(ATHLETE)).thenReturn(null);

        service = new DashboardCommentService(
                mock(DashboardCommentRepository.class), mock(OneShotCoach.class),
                mock(DashboardService.class, RETURNS_DEEP_STUBS),
                mock(NutritionService.class, RETURNS_DEEP_STUBS),
                mock(DailyEnergyService.class, RETURNS_DEEP_STUBS),
                mock(TrainingPlanService.class, RETURNS_DEEP_STUBS),
                mock(WorkoutSessionService.class, RETURNS_DEEP_STUBS),
                mock(UserGoalRepository.class), mock(MemoryService.class), clock,
                mock(UserService.class, RETURNS_DEEP_STUBS),
                mock(TrainingHistoryService.class, RETURNS_DEEP_STUBS),
                mock(NextWorkoutService.class, RETURNS_DEEP_STUBS), planned,
                mock(WeightLogService.class, RETURNS_DEEP_STUBS),
                mock(HealthSleepService.class),
                mock(HealthStepsService.class),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS), new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)), new CoachTopicPolicy(),
                mock(ActivityQueryService.class), new LifestyleHours(new app.myono.service.WeekAvailabilityService(mock(app.myono.repository.WeekAvailabilityRepository.class))));
    }

    private String plan() {
        StringBuilder text = new StringBuilder();
        service.appendPlannedAhead(text,
                ATHLETE, new app.myono.dto.AthleteNow(
                        java.time.ZoneId.of("Europe/Rome"), SUNDAY, java.time.LocalTime.NOON), java.util.List.of());
        return text.toString();
    }

    /** Le due settimane arrivano al coach come due elenchi, e quello di là lo dice. */
    @Test
    @DisplayName("le sedute di settimana prossima stanno in un elenco loro, dichiarato non dovuto")
    void nextWeekGetsItsOwnListAndItsOwnWarning() {
        String plan = plan();

        assertThat(plan).contains("BOOKED FOR **NEXT** WEEK, after Sunday 2026-09-13");
        assertThat(plan)
                .as("e il divieto sta con loro, dove serve, non in fondo al prompt")
                .contains("THEY ARE NOT PART OF THIS WEEK AND NOTHING HERE IS OWED NOW")
                .contains("do not call them outstanding");
        assertThat(plan)
                .as("con le parole esatte uscite nel report")
                .contains("by today")
                .contains("to complete the\" + \" week".replace("\" + \"", ""));
    }

    /** E quello che è davvero di questa settimana resta dov'era, con il suo titolo. */
    @Test
    @DisplayName("quello che cade entro domenica resta nell'elenco di questa settimana")
    void thisWeekKeepsItsOwn() {
        assertThat(plan()).contains("for the rest of THIS week, up to Sunday 2026-09-13");
    }

    /**
     * La prova che divide davvero: la seduta di martedì prossimo non deve comparire fra quelle
     * di questa settimana.
     *
     * <p>Si guarda l'ordine dei due titoli e dove cadono le righe: è l'unico modo di verificare una
     * divisione senza fidarsi del fatto che le due intestazioni esistano.
     */
    @Test
    @DisplayName("nessuna seduta di settimana prossima finisce sotto il titolo di questa")
    void nothingFromNextWeekLandsUnderThisWeek() {
        String plan = plan();
        int thisWeekHeading = plan.indexOf("for the rest of THIS week");
        assertThat(thisWeekHeading).as("il titolo di questa settimana c'e'").isGreaterThan(-1);

        String underThisWeek = plan.substring(thisWeekHeading);
        assertThat(underThisWeek)
                .as("lunedi' 14 e martedi' 15 sono di settimana prossima")
                .doesNotContain("2026-09-14")
                .doesNotContain("2026-09-15");
    }
}
