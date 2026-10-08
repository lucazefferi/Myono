package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.AthleteDiscipline;
import app.hybrx.dto.DashboardSummary;
import app.hybrx.dto.PlannedWeekCount;
import app.hybrx.model.SportType;
import app.hybrx.repository.ActivityQueryRepository;
import app.hybrx.repository.PlannedSessionRepository;
import app.hybrx.repository.UserDisciplineRepository;

/**
 * La casella «Questa settimana» conta il calendario, da qualunque sezione arrivi.
 *
 * <p><b>Il difetto</b> (Luca, 01/10, con la home di Davide): 17% e «0 / 3 Camminata, e altre 1» in una
 * settimana con lunedi' palestra, martedi' e giovedi' le corse del piano per la 10k, tutte fatte. La
 * casella misurava solo gli obiettivi della pagina Discipline - tre camminate, tre palestre - e le corse
 * del piano non erano fra quelli: <i>«qualsiasi allenamento programmato da qualsiasi sezione deve venire
 * conteggiato»</i>. Le risposte alle due domande: il calendario sempre, gli obiettivi solo a calendario
 * vuoto; e una seduta saltata conta come non fatta.
 */
class TheWeekCountsTheCalendarTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    private UserDisciplineRepository disciplines;
    private PlannedSessionRepository calendar;
    private ActivityQueryRepository activities;
    private app.hybrx.repository.WeekProgressRepository weekProgress;
    private DashboardService dashboard;

    @BeforeEach
    void setUp() {
        activities = mock(ActivityQueryRepository.class);
        weekProgress = mock(app.hybrx.repository.WeekProgressRepository.class);
        disciplines = mock(UserDisciplineRepository.class);
        calendar = mock(PlannedSessionRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(ATHLETE)).thenReturn(ROME);
        when(clock.today(ATHLETE)).thenReturn(LocalDate.now(ROME));
        when(activities.weeklyVolumes(any(), anyInt(), any(), any())).thenReturn(List.of());
        when(activities.trainingLoadOverLastDays(any(), anyInt())).thenReturn(0.0);
        // Gli obiettivi di Davide: tre camminate e tre palestre a settimana.
        List<AthleteDiscipline> obiettivi = List.of(
                new AthleteDiscipline(SportType.WALKING, null, 3),
                new AthleteDiscipline(SportType.STRENGTH, null, 3));
        when(disciplines.findFor(ATHLETE)).thenReturn(obiettivi);
        when(disciplines.findForWeek(eq(ATHLETE), any())).thenReturn(obiettivi);
        dashboard = new DashboardService(activities, disciplines, calendar, clock, weekProgress);
    }

    private DashboardSummary.PlannedWeek settimana() {
        return dashboard.summaryFor(ATHLETE).plannedWeek();
    }

    @Test
    @DisplayName("le corse del piano per la gara contano, anche se non sono fra gli obiettivi")
    void theRacePlansRunsCount() {
        LocalDate lunedi = LocalDate.now(ROME).with(DayOfWeek.MONDAY);
        // Il calendario della settimana dello screenshot: tre corse (due fatte, la gara domenica), due
        // palestre (una fatta), una camminata da fare.
        when(calendar.countBySportBetween(ATHLETE, lunedi, lunedi.plusDays(6))).thenReturn(List.of(
                new PlannedWeekCount(SportType.RUNNING, 3, 2),
                new PlannedWeekCount(SportType.STRENGTH, 2, 1),
                new PlannedWeekCount(SportType.WALKING, 1, 0)));

        DashboardSummary.PlannedWeek week = settimana();

        assertThat(week.counters())
                .as("una riga per sport del calendario, fatte su programmate")
                .extracting(row -> row.sport() + " " + (int) row.done() + "/" + (int) row.planned())
                .containsExactly("WALKING 0/1", "STRENGTH 1/2", "RUNNING 2/3");
        assertThat(week.counters())
                .as("in sedute: il calendario conta sedute")
                .allMatch(row -> row.unit() == DashboardSummary.DisciplineProgress.Unit.SESSIONS);
        assertThat(Math.round(week.ratio() * 100))
                .as("la media fra gli sport, come prima: (0 + 50 + 67) / 3")
                .isEqualTo(39);
        assertThat(week.counters())
                .as("l'obiettivo delle tre camminate non vale piu' quando il calendario c'e'")
                .noneMatch(row -> row.sport() == SportType.WALKING && row.planned() == 3);
    }

    @Test
    @DisplayName("a calendario vuoto restano gli obiettivi della pagina Discipline")
    void anEmptyCalendarFallsBackToTheTargets() {
        when(calendar.countBySportBetween(eq(ATHLETE), any(), any())).thenReturn(List.of());

        assertThat(settimana().counters())
                .extracting(row -> row.sport() + " " + (int) row.done() + "/" + (int) row.planned())
                .containsExactly("WALKING 0/3", "STRENGTH 0/3");
    }

    /**
     * Quello fatto fuori calendario conta come in piu' (Luca, 02/10). Due corse in calendario, fatte tutte e
     * due, e una terza il sabato che nessuno aveva programmato: 3 su 2, la settimana oltre il 100%. Prima
     * restava 2 su 2, e l'avviso «piu' del previsto» non poteva piu' scattare.
     */
    @Test
    @DisplayName("una corsa fuori calendario conta come in piu', e la settimana passa il 100%")
    void anUnplannedRunCountsAsExtra() {
        LocalDate lunedi = LocalDate.now(ROME).with(DayOfWeek.MONDAY);
        when(calendar.countBySportBetween(ATHLETE, lunedi, lunedi.plusDays(6))).thenReturn(List.of(
                new PlannedWeekCount(SportType.RUNNING, 2, 2)));
        when(weekProgress.since(eq(ATHLETE), any(), any())).thenReturn(java.util.Map.of(
                SportType.RUNNING, new app.hybrx.repository.WeekProgressRepository.WeekTotals(3, 21000)));

        DashboardSummary.PlannedWeek week = settimana();

        assertThat(week.counters()).extracting(row -> row.sport() + " " + (int) row.done() + "/" + (int) row.planned())
                .containsExactly("RUNNING 3/2");
        assertThat(week.ratio()).isGreaterThan(1.0);
    }

    /**
     * Uno sport fatto che il calendario non ha entra lo stesso, e si aggiunge alle fatte (Luca, 08/10: «Il fatto
     * conta sempre e alza la media, se faccio più del previsto supero il 100%»). Due corse in calendario, fatte,
     * e una nuotata che nessuno aveva programmato: «Nuoto 1 in più» accanto a «Corsa 2/2», e il 150%. Dal 05/10
     * all'08/10 la nuotata era una riga 1/1 e la settimana restava al 100%.
     */
    @Test
    @DisplayName("uno sport fatto e mai in calendario si aggiunge alle fatte, e la settimana passa il 100%")
    void aSportNeverPlannedCountsAsDone() {
        LocalDate lunedi = LocalDate.now(ROME).with(DayOfWeek.MONDAY);
        when(calendar.countBySportBetween(ATHLETE, lunedi, lunedi.plusDays(6))).thenReturn(List.of(
                new PlannedWeekCount(SportType.RUNNING, 2, 2)));
        when(weekProgress.since(eq(ATHLETE), any(), any())).thenReturn(java.util.Map.of(
                SportType.RUNNING, new app.hybrx.repository.WeekProgressRepository.WeekTotals(2, 14000),
                SportType.SWIMMING, new app.hybrx.repository.WeekProgressRepository.WeekTotals(1, 1500)));

        DashboardSummary.PlannedWeek week = settimana();

        assertThat(week.counters()).extracting(row -> row.sport() + " " + (int) row.done() + "/" + (int) row.planned())
                .containsExactly("RUNNING 2/2", "SWIMMING 1/0");
        assertThat(week.counters().get(1).isExtra()).isTrue();
        assertThat(week.counters().get(1).unitSuffix()).isEqualTo("extra");
        assertThat(week.ratio()).isEqualTo(1.5);
    }

    /**
     * Il caso segnalato il 05/10: corsa 0/2, palestra 0/1 e una camminata da 2 km programmata e fatta (16 km)
     * davano 33%. Cancellata la seduta di camminata, la casella diceva 0%: *«Cancellare un'attivita'
     * programmata non deve rendere invisibili le altre»*. La camminata fatta resta, 1 su 1.
     */
    @Test
    @DisplayName("cancellare la seduta di una camminata fatta non toglie la camminata dalla settimana")
    void deletingThePlannedWalkKeepsTheWalk() {
        LocalDate lunedi = LocalDate.now(ROME).with(DayOfWeek.MONDAY);
        when(calendar.countBySportBetween(ATHLETE, lunedi, lunedi.plusDays(6))).thenReturn(List.of(
                new PlannedWeekCount(SportType.RUNNING, 2, 0),
                new PlannedWeekCount(SportType.STRENGTH, 1, 0)));
        when(weekProgress.since(eq(ATHLETE), any(), any())).thenReturn(java.util.Map.of(
                SportType.WALKING, new app.hybrx.repository.WeekProgressRepository.WeekTotals(1, 16000)));

        DashboardSummary.PlannedWeek week = settimana();

        assertThat(week.counters()).extracting(row -> row.sport() + " " + (int) row.done() + "/" + (int) row.planned())
                .contains("WALKING 1/0");
        assertThat(Math.round(week.ratio() * 100)).as("1 fatta su 3 programmate").isEqualTo(33);
    }

    /**
     * La frase dell'08/10, per intero: tutto il programma fatto, e in piu' una palestra non programmata. La
     * settimana e' oltre il 100%: 3 corse su 3 e una palestra fanno 4 su 3, il 133%.
     */
    @Test
    @DisplayName("fatto tutto il previsto e qualcosa in piu', la settimana supera il 100%")
    void moreThanPlannedPassesTheHundred() {
        LocalDate lunedi = LocalDate.now(ROME).with(DayOfWeek.MONDAY);
        when(calendar.countBySportBetween(ATHLETE, lunedi, lunedi.plusDays(6))).thenReturn(List.of(
                new PlannedWeekCount(SportType.RUNNING, 3, 3)));
        when(weekProgress.since(eq(ATHLETE), any(), any())).thenReturn(java.util.Map.of(
                SportType.RUNNING, new app.hybrx.repository.WeekProgressRepository.WeekTotals(3, 21000),
                SportType.STRENGTH, new app.hybrx.repository.WeekProgressRepository.WeekTotals(1, 0)));

        assertThat(Math.round(settimana().ratio() * 100)).isEqualTo(133);
    }

    @Test
    @DisplayName("due sedute chiuse nello stesso giorno restano due, anche se il giorno e' uno")
    void twoSessionsOnOneDayStayTwo() {
        LocalDate lunedi = LocalDate.now(ROME).with(DayOfWeek.MONDAY);
        when(calendar.countBySportBetween(ATHLETE, lunedi, lunedi.plusDays(6))).thenReturn(List.of(
                new PlannedWeekCount(SportType.STRENGTH, 2, 2)));
        when(weekProgress.since(eq(ATHLETE), any(), any())).thenReturn(java.util.Map.of(
                SportType.STRENGTH, new app.hybrx.repository.WeekProgressRepository.WeekTotals(1, 0)));

        assertThat(settimana().counters()).extracting(row -> (int) row.done()).containsExactly(2);
    }
}
