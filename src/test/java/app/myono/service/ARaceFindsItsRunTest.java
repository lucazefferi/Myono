package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ActivitySummary;
import app.myono.dto.AthleteEventView;
import app.myono.model.AthleteEvent;
import app.myono.model.EventKind;
import app.myono.model.SportType;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.AthleteEventRepository;

/**
 * Una gara trova la sua corsa (Luca, 04/10: <i>«la gara e la corsa dello stesso giorno: bisogna che siano
 * collegate»</i>, automatico e modificabile).
 *
 * <p>La regola: lo stesso giorno, uno sport che può essere la gara, la più lunga (dal 29/12 l'ora della gara non si chiede
 * più: prima vinceva la partenza più vicina). E quello che l'atleta sceglie vince: una corsa, o «nessuna».
 */
class ARaceFindsItsRunTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate SUNDAY = LocalDate.of(2026, 9, 27);
    private static final UUID ATHLETE = UUID.randomUUID();

    private static AthleteEventView race(SportType sport, UUID chosen, boolean isChosen) {
        return new AthleteEventView(UUID.randomUUID(), SUNDAY, EventKind.RACE, "Mezza di Verona", null, sport, -7, chosen, isChosen);
    }

    private static ActivitySummary run(String sport, String localStart, int seconds) {
        return new ActivitySummary(UUID.randomUUID(),
                LocalDateTime.parse(localStart).atZone(ROME).toInstant(), sport, null, seconds, 21_100.0,
                290.0, 168, null, null, 84, null, null, "WATCH", null, null, null, null);
    }

    @Test
    @DisplayName("la più lunga del giorno dello sport giusto: non il riscaldamento, non la bici")
    void theLongestRunOfTheRightSport() {
        ActivitySummary warmUp = run("RUNNING", "2026-09-27T08:40", 900);
        ActivitySummary race = run("RUNNING", "2026-09-27T09:31", 6127);
        ActivitySummary ride = run("CYCLING", "2026-09-27T15:30", 9000);

        assertThat(RaceRuns.pick(race(SportType.RUNNING, null, false),
                List.of(warmUp, race, ride), ROME)).isEqualTo(race);
    }

    @Test
    @DisplayName("una corsa di un altro giorno non è la gara, e una gara di trail può essere registrata come corsa")
    void onlyOfItsDay() {
        ActivitySummary saturday = run("RUNNING", "2026-09-26T09:30", 6000);
        ActivitySummary sunday = run("RUNNING", "2026-09-27T10:00", 5000);

        assertThat(RaceRuns.pick(race(SportType.RUNNING, null, false), List.of(saturday), ROME)).isNull();
        assertThat(RaceRuns.pick(race(SportType.TRAIL, null, false), List.of(saturday, sunday), ROME)).isEqualTo(sunday);
    }

    /** The day of the race: over once its run has arrived, and a run under half of its kilometres is the warm-up (29/12). */
    @Test
    @DisplayName("oggi una gara è già corsa quando arriva la sua corsa: due chilometri di riscaldamento per una mezza no")
    void theWarmUpIsNotTheRace() {
        AthleteEventView half = new AthleteEventView(UUID.randomUUID(), SUNDAY, EventKind.RACE, "Mezza di Verona", null,
                SportType.RUNNING, 0, null, false, app.myono.dto.RaceCourse.typed("21,1", "", ""));
        ActivitySummary warmUp = new ActivitySummary(UUID.randomUUID(), LocalDateTime.parse("2026-09-27T08:40").atZone(ROME)
                .toInstant(), "RUNNING", null, 700, 2_000.0, 350.0, 130, null, null, 84, null, null, "WATCH", null, null, null, null);

        assertThat(RaceRuns.hasBeenRun(half, List.of(warmUp), ROME)).isFalse();
        assertThat(RaceRuns.hasBeenRun(half, List.of(warmUp, run("RUNNING", "2026-09-27T09:31", 6127)), ROME)).isTrue();
        assertThat(RaceRuns.hasBeenRun(race(SportType.RUNNING, null, false), List.of(warmUp), ROME))
                .as("una gara che non dice i chilometri").isTrue();
        assertThat(RaceRuns.hasBeenRun(half, List.of(), ROME)).isFalse();
    }

    @Test
    @DisplayName("quali sport possono essere la gara")
    void whichSportCanBeTheRace() {
        assertThat(RaceRuns.canBe(null, "CYCLING")).as("una gara senza sport è di tutti").isTrue();
        assertThat(RaceRuns.canBe(SportType.RUNNING, "TRAIL")).isTrue();
        assertThat(RaceRuns.canBe(SportType.RUNNING, "CYCLING")).isFalse();
        assertThat(RaceRuns.canBe(SportType.HYROX, "TRAINING")).isTrue();
        assertThat(RaceRuns.canBe(SportType.OCR, "RUNNING")).isTrue();
        assertThat(RaceRuns.canBe(SportType.SWIMMING, "RUNNING")).isFalse();
        assertThat(RaceRuns.canBe(SportType.HYROX, "RUNNING"))
                .as("un Hyrox registrato come corsa, come lo trova una scheda eseguita").isTrue();
        assertThat(RaceRuns.canBe(SportType.CROSSFIT, "RUNNING")).isFalse();
    }

    /** Quello che l'atleta ha scelto vince sulla regola: una corsa, anche più corta, o nessuna. */
    @Test
    @DisplayName("la scelta dell'atleta vince: una corsa, o nessuna")
    void theAthletesChoiceWins() {
        ActivitySummary evening = run("RUNNING", "2026-09-27T18:00", 1800);
        ActivitySummary race = run("RUNNING", "2026-09-27T09:31", 6127);

        assertThat(RaceRuns.linkedFrom(race(SportType.RUNNING, evening.id(), true),
                List.of(evening, race), ROME)).isEqualTo(evening);
        assertThat(RaceRuns.linkedFrom(race(SportType.RUNNING, null, true),
                List.of(evening, race), ROME)).as("«nessuna»").isNull();
        assertThat(RaceRuns.linkedFrom(race(SportType.RUNNING, null, false),
                List.of(evening, race), ROME)).as("senza scelta, la regola").isEqualTo(race);
    }

    // ---------- la scelta nel foglio ----------

    private final ActivityQueryRepository activities = mock(ActivityQueryRepository.class);
    private final AthleteEventRepository events = mock(AthleteEventRepository.class);

    private RaceRuns raceRuns(EventKind kind) {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(ATHLETE)).thenReturn(ROME);
        AthleteEvent event = mock(AthleteEvent.class);
        when(event.getKind()).thenReturn(kind);
        when(event.getEventOn()).thenReturn(SUNDAY);
        when(events.findByIdAndUserId(any(), eq(ATHLETE))).thenReturn(Optional.of(event));
        when(events.chooseRun(eq(ATHLETE), any(), any())).thenReturn(1);
        return new RaceRuns(activities, events, clock);
    }

    @Test
    @DisplayName("si sceglie una corsa di quel giorno, o «nessuna»; un'altra no")
    void choosingWritesOnlyARunOfThatDay() {
        UUID raceId = UUID.randomUUID();
        ActivitySummary ofThatDay = run("RUNNING", "2026-09-27T09:31", 6127);
        when(activities.findOnDays(eq(ATHLETE), eq(List.of(SUNDAY)), eq(ROME), anyInt())).thenReturn(List.of(ofThatDay));
        RaceRuns raceRuns = raceRuns(EventKind.RACE);

        assertThat(raceRuns.choose(ATHLETE, raceId, ofThatDay.id().toString())).isTrue();
        verify(events).chooseRun(ATHLETE, raceId, ofThatDay.id());
        assertThat(raceRuns.choose(ATHLETE, raceId, "none")).isTrue();
        verify(events).chooseRun(ATHLETE, raceId, null);

        UUID elsewhere = UUID.randomUUID();
        assertThat(raceRuns.choose(ATHLETE, raceId, elsewhere.toString()))
                .as("un'attività che quel giorno non c'è - di un altro giorno, o di un altro atleta").isFalse();
        verify(events, never()).chooseRun(ATHLETE, raceId, elsewhere);
        assertThat(raceRuns.choose(ATHLETE, raceId, "domenica")).isFalse();
    }

    @Test
    @DisplayName("una data che non è una gara né un test non ha una corsa")
    void onlyARaceOrATestHasARun() {
        RaceRuns raceRuns = raceRuns(EventKind.RETURN);

        assertThat(raceRuns.choose(ATHLETE, UUID.randomUUID(), "none")).isFalse();
        verify(events, never()).chooseRun(any(), any(), any());
    }
}
