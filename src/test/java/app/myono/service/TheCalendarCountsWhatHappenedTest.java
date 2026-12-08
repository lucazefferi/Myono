package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.myono.model.Activity;
import app.myono.model.PlannedSession;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.PlannedSessionRepository;
import app.myono.service.PlannedSessionService.MonthCell;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il calendario del mese conta i giorni in cui ci si è allenati, non solo quelli programmati.
 *
 * <p><b>Segnalato cerchiando un lunedì vuoto:</b> <i>"perché a calendario non risulta memorizzato
 * l'allenamento non programmato che ho fatto ieri e risulta dalle altre parti?"</i>
 *
 * <p>Perché la mappa leggeva una tabella sola. La palestra di lunedì non era stata programmata, e
 * {@code planned_sessions} non ne sapeva niente: la risposta era tecnicamente corretta e inutile —
 * la striscia della home, l'ultima sessione e lo storico mostravano tutti quel lunedì, e solo il
 * calendario no.
 *
 * <p>La domanda che una casella del mese si sente fare non è «cosa avevo in programma», è <b>«quel
 * giorno mi sono allenato»</b>.
 */
class TheCalendarCountsWhatHappenedTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 9, 15);

    private PlannedSessionRepository sessions;
    private ActivityRepository activities;
    private PlannedSessionService service;

    @BeforeEach
    void setUp() {
        sessions = mock(PlannedSessionRepository.class);
        activities = mock(ActivityRepository.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(ATHLETE)).thenReturn(TODAY);
        when(clock.zoneOf(ATHLETE)).thenReturn(ROME);
        service = new PlannedSessionService(sessions, activities, mock(TrainingPlanService.class),
                clock, mock(DashboardService.class), mock(MemoryService.class));
    }

    private static PlannedSession planned(LocalDate day, SportType sport) {
        PlannedSession session = new PlannedSession(ATHLETE);
        session.describe(sport, day, null, null, null, null, null);
        return session;
    }

    private static Activity recorded(LocalDate day, SportType sport) {
        return at(day.atTime(18, 0), sport);
    }

    private static Activity at(java.time.LocalDateTime when, SportType sport) {
        return new Activity(UUID.randomUUID(), ATHLETE, when.atZone(ROME).toInstant(), sport.name());
    }

    private MonthCell cellFor(LocalDate day) {
        return service.month(ATHLETE, 0).cells().stream()
                .filter(cell -> cell.day().equals(day))
                .findFirst()
                .orElseThrow();
    }

    /** Il difetto, com'è stato segnalato: allenato ieri senza averlo programmato, casella vuota. */
    @Test
    @DisplayName("una palestra fatta e mai programmata segna la sua casella")
    void aWorkoutNobodyPlannedStillMarksItsDay() {
        LocalDate yesterday = TODAY.minusDays(1);
        when(sessions.between(eq(ATHLETE), any(), any())).thenReturn(List.of());
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(
                eq(ATHLETE), any(Instant.class), any(Instant.class)))
                .thenReturn(List.of(recorded(yesterday, SportType.STRENGTH)));

        assertThat(cellFor(yesterday).sessions())
                .as("il calendario diceva zero, e la striscia della home diceva uno")
                .isEqualTo(1);
    }

    /**
     * E il caso normale non deve contare due: un martedì andato come doveva è <b>una</b> cosa sola.
     * È la stessa sottrazione della striscia, e senza di essa il giorno più comune di tutti — quello
     * programmato e poi fatto — segnerebbe due.
     */
    @Test
    @DisplayName("una seduta chiusa dal suo allenamento conta una volta, non due")
    void aSessionClosedByItsWorkoutCountsOnce() {
        LocalDate tuesday = TODAY.plusDays(1);
        Activity workout = recorded(tuesday, SportType.RUNNING);

        PlannedSession session = planned(tuesday, SportType.RUNNING);
        session.fulfilledBy(workout.getId());

        when(sessions.between(eq(ATHLETE), any(), any())).thenReturn(List.of(session));
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(
                eq(ATHLETE), any(Instant.class), any(Instant.class)))
                .thenReturn(List.of(workout));

        assertThat(cellFor(tuesday).sessions()).isEqualTo(1);
    }

    /** Una seduta saltata non è un giorno di allenamento, e non lo era nemmeno prima. */
    /**
     * Cosa apre la casella toccata (08/12, Luca: «Se clicco un allenamento presente in calendario deve aprirmi i dettagli di
     * quell'allenamento non la proposta per inserirne uno nuovo»): la seduta da fare apre il suo pannello, una fatta apre
     * l'allenamento che l'ha chiusa, e una non fatta di un mese fa niente, perche' l'agenda non arriva piu' indietro della
     * settimana scorsa e il suo pannello non sarebbe in pagina.
     */
    @Test
    @DisplayName("la casella sa cosa aprire: la seduta da fare, l'allenamento che l'ha chiusa, niente di troppo vecchio")
    void theCellKnowsWhatToOpen() {
        LocalDate thursday = TODAY.plusDays(2);
        LocalDate monday = TODAY.minusDays(1);
        LocalDate longAgo = TODAY.minusDays(14);
        PlannedSession toDo = planned(thursday, SportType.RUNNING);
        Activity workout = recorded(monday, SportType.STRENGTH);
        PlannedSession done = planned(monday, SportType.STRENGTH);
        done.fulfilledBy(workout.getId());
        PlannedSession missed = planned(longAgo, SportType.RUNNING);

        when(sessions.between(eq(ATHLETE), any(), any())).thenReturn(List.of(toDo, done, missed));
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(
                eq(ATHLETE), any(Instant.class), any(Instant.class)))
                .thenReturn(List.of(workout));

        assertThat(cellFor(thursday).sessionId()).isEqualTo(toDo.getId());
        assertThat(cellFor(monday).activityId()).as("la fatta apre i dati, non il pannello").isEqualTo(workout.getId());
        assertThat(cellFor(monday).sessionId()).isNull();
        assertThat(cellFor(longAgo).opensWorkout()).as("due settimane fa: l'agenda non ci arriva").isFalse();
    }

    @Test
    @DisplayName("una seduta saltata non segna niente")
    void aSkippedSessionMarksNothing() {
        LocalDate thursday = TODAY.plusDays(3);
        PlannedSession session = planned(thursday, SportType.RUNNING);
        session.skip();

        when(sessions.between(eq(ATHLETE), any(), any())).thenReturn(List.of(session));
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(
                eq(ATHLETE), any(Instant.class), any(Instant.class)))
                .thenReturn(List.of());

        assertThat(cellFor(thursday).sessions()).isZero();
    }

    /**
     * Il giorno è quello dell'atleta e non quello del server: un allenamento delle 23:30 a Roma è
     * di quel giorno, e letto in UTC sarebbe della notte dopo. È la stessa perdita di fuso che
     * questa applicazione ha già pagato due volte, nel grafico dei volumi e nell'orologio.
     */
    @Test
    @DisplayName("la casella è il giorno dell'atleta, non l'istante in UTC")
    void theDayIsTheAthletesDay() {
        LocalDate saturday = TODAY.plusDays(5);
        Activity late = at(saturday.atTime(23, 30), SportType.RUNNING);

        when(sessions.between(eq(ATHLETE), any(), any())).thenReturn(List.of());
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(
                eq(ATHLETE), any(Instant.class), any(Instant.class)))
                .thenReturn(List.of(late));

        assertThat(cellFor(saturday).sessions()).isEqualTo(1);
        assertThat(cellFor(saturday.plusDays(1)).sessions())
                .as("e non il giorno dopo, che è dove cadrebbe leggendolo in UTC")
                .isZero();
    }
}
