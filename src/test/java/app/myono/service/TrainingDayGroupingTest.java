package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ActivitySummary;
import app.myono.dto.AthleteEventView;
import app.myono.dto.AthleteNow;
import app.myono.dto.FinishedRace;
import app.myono.dto.ResultView;
import app.myono.dto.TrainingDay;
import app.myono.model.EventKind;
import app.myono.model.SportType;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.WorkoutSessionRepository;

/**
 * The last-session card groups by the day trained, and the day is the athlete's own.
 *
 * <p>This has been reported twice from the same screenshot. The card drew the newest workout of all,
 * which is half an answer for somebody who lifts and runs; then it drew the newest workout in each
 * sport, which is not an answer at all — <i>"deve mostrare solo l'ultima giornata di allenamento e ad
 * espansione la penultima"</i>. A day is the unit training is remembered in.
 *
 * <p>Two things here are easy to get wrong and invisible when they are. A Wednesday of weights and a
 * walk has to arrive as one day holding two workouts, not as two answers; and which day a workout
 * falls on is a question about the athlete's time zone, not the server's — a session at half past
 * midnight in Rome is a Tuesday to them and a Monday in UTC.
 */
class TrainingDayGroupingTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    /** Sunday 16 August 2026, eight in the evening in Rome: the moment the whole page reads. */
    private static final AthleteNow NOW = new AthleteNow(ROME, LocalDate.of(2026, 8, 16), java.time.LocalTime.of(20, 0));

    private final ActivityQueryRepository activities = mock(ActivityQueryRepository.class);
    private final AthleteResultService results = mock(AthleteResultService.class);
    private final AthleteClock clock = mock(AthleteClock.class);

    private LastSessionsService serviceReading(ActivitySummary... rows) {
        when(clock.zoneOf(eq(ATHLETE))).thenReturn(ROME);
        when(activities.since(eq(ATHLETE), any(Instant.class), anyInt())).thenReturn(List.of(rows));

        UserService users = mock(UserService.class);
        // No profile means no maximum heart rate, which means no zone. The service is written to
        // survive that, and this test is not about zones.
        when(users.getProfile(any())).thenThrow(new IllegalStateException("no profile"));
        return new LastSessionsService(activities, mock(WorkoutSessionRepository.class),
                mock(HeartRateZoneCalculator.class), users, results, clock, planned, muscles,
                telemetry, mock(app.myono.repository.WorkoutFireRepository.class), namedSports);
    }

    private final app.myono.repository.TelemetryQueryRepository telemetry =
            mock(app.myono.repository.TelemetryQueryRepository.class);
    private final NamedSports namedSports = mock(NamedSports.class);

    private final app.myono.repository.PlannedSessionRepository planned =
            mock(app.myono.repository.PlannedSessionRepository.class);

    /** The session of a day, as the calendar holds it, skipped with «non l'ho fatto» or still to do. */
    private static app.myono.model.PlannedSession plannedOn(String day, SportType sport, boolean skipped) {
        app.myono.model.PlannedSession one = new app.myono.model.PlannedSession(ATHLETE);
        one.describe(sport, LocalDate.parse(day), null, null, null, null);
        if (skipped) {
            one.skip();
        }
        return one;
    }

    /** A workout at a wall-clock time in Rome, which is what the athlete would call it. */
    private static ActivitySummary at(String localDateTime, String sport) {
        Instant when = LocalDateTime.parse(localDateTime).atZone(ROME).toInstant();
        return new ActivitySummary(UUID.randomUUID(), when, sport, null, 3600, 10_000.0,
                null, null, null, null, null, null, null, "WATCH", null, null, null, null);
    }

    private final MuscleWork muscles = mock(MuscleWork.class);

    /** A gym workout done here, with its session. */
    private static ActivitySummary gymHere(String localDateTime) {
        Instant when = LocalDateTime.parse(localDateTime).atZone(ROME).toInstant();
        return new ActivitySummary(UUID.randomUUID(), when, "STRENGTH", null, 3600, null,
                null, null, null, null, null, null, null, "IN_APP", UUID.randomUUID(), null, null, null);
    }

    /**
     * The silhouettes in place of the tonnage (13/12): the muscle maps of every gym workout on the card come from one read,
     * never one per block, and each block gets its own.
     */
    @Test
    @DisplayName("the muscle maps of the card's gym workouts are read once, and each block has its own")
    void theMuscleMapsAreOneRead() {
        ActivitySummary today = gymHere("2026-08-15T18:00");
        ActivitySummary before = gymHere("2026-08-14T18:00");
        app.myono.dto.MuscleMap todays = new app.myono.dto.MuscleMap(false, 100, List.of());
        when(muscles.ofSessions(eq(ATHLETE), any(), any(), anyBoolean()))
                .thenReturn(java.util.Map.of(today.inAppSessionId(), todays));

        List<TrainingDay> days = serviceReading(today, before, at("2026-08-14T08:00", "RUNNING"))
                .forAthlete(ATHLETE, NOW, List.of());

        org.mockito.Mockito.verify(muscles, org.mockito.Mockito.times(1)).ofSessions(eq(ATHLETE),
                eq(List.of(today.inAppSessionId(), before.inAppSessionId())), any(), anyBoolean());
        assertThat(days.get(0).sessions().get(0).muscles()).isSameAs(todays);
        assertThat(days.get(1).sessions()).extracting(app.myono.dto.LastSessionCard::muscles)
                .as("a gym workout without a map, and a run, keep the tonnage and the rest").containsOnlyNulls();
    }

    /** A minute of heart rate every thirty seconds, enough for a line. */
    private static List<app.myono.dto.HeartPreview.Slice> beats() {
        return java.util.stream.IntStream.range(0, 60)
                .mapToObj(i -> new app.myono.dto.HeartPreview.Slice(1, i * 30, 120.0 + i % 7)).toList();
    }

    /**
     * Luca, 22/12: «Attività recenti deve sempre mostrare battito o silouette». Until then a run without heart rate, a gym
     * workout from a watch and a race had neither. The line when it was recorded, also for the gym from a watch; if not, what
     * the sport works, and the grey silhouette for a gym workout that does not say.
     */
    @Test
    @DisplayName("every row has a heart line or a silhouette: of its exercises, else of its sport")
    void everyRowHasAHeartLineOrASilhouette() {
        ActivitySummary withHeart = at("2026-08-15T18:00", "RUNNING");
        ActivitySummary bare = at("2026-08-14T18:00", "RUNNING");
        ActivitySummary gymWithHeart = at("2026-08-13T18:00", "STRENGTH");
        ActivitySummary gymBare = at("2026-08-12T18:00", "STRENGTH");
        AthleteEventView half = marked(EventKind.RACE, "2026-08-11");
        when(results.byEvent(eq(ATHLETE), any())).thenReturn(java.util.Map.of());
        when(telemetry.heartSlicesOf(eq(ATHLETE), any())).thenReturn(
                java.util.Map.of(withHeart.id(), beats(), gymWithHeart.id(), beats()));

        List<TrainingDay> days = serviceReading(withHeart, bare, gymWithHeart, gymBare)
                .forAthlete(ATHLETE, NOW, List.of(half));

        List<app.myono.dto.LastSessionCard> cards = days.stream().flatMap(day -> day.sessions().stream()).toList();
        assertThat(cards.get(0).rowHeart()).as("the line it recorded").isNotNull();
        assertThat(cards.get(0).rowMuscles()).as("one of the two, not both").isNull();
        assertThat(cards.get(1).rowHeart()).isNull();
        assertThat(cards.get(1).rowMuscles().groups()).as("a run: the calves first, and only the legs")
                .extracting(app.myono.dto.MuscleMap.Group::muscle)
                .startsWith(app.myono.dto.CatalogExercise.Muscle.CALVES).hasSize(4);
        assertThat(cards.get(2).rowHeart()).as("a gym workout from a watch draws its line too").isNotNull();
        assertThat(cards.get(3).rowMuscles().groups()).as("it does not say what it worked: the grey silhouette").isEmpty();
        FinishedRace race = days.get(4).races().get(0);
        assertThat(race.rowMuscles().groups()).as("a race without its workout: what its sport works").hasSize(4);
        org.mockito.Mockito.verify(namedSports, org.mockito.Mockito.never()).of(any(), anyCollection());
    }

    private static final SportLoad UPPER_BODY =
            new SportLoad(null, SessionLoads.Intensity.MODERATE, null, false, SportLoad.Effort.MODERATE);

    /** A sport written in «Altro» colours what its name was read to load, with one read for all the names of the card. */
    @Test
    @DisplayName("a sport the athlete wrote colours what its name loads, in one read")
    void aNamedSportColoursWhatItLoads() {
        Instant when = Instant.parse("2026-08-15T16:00:00Z");
        ActivitySummary canoe = new ActivitySummary(UUID.randomUUID(), when, "OTHER", "Canoa", 3600, null,
                null, null, null, null, null, null, null, "MANUAL", null, null, null, null);
        when(namedSports.of(eq(ATHLETE), anyCollection())).thenReturn(java.util.Map.of("canoa", UPPER_BODY));

        List<TrainingDay> days = serviceReading(canoe, at("2026-08-14T18:00", "RUNNING"))
                .forAthlete(ATHLETE, NOW, List.of());

        assertThat(days.get(0).sessions().get(0).rowMuscles().groups())
                .extracting(app.myono.dto.MuscleMap.Group::muscle)
                .startsWith(app.myono.dto.CatalogExercise.Muscle.MIDDLE_BACK)
                .doesNotContain(app.myono.dto.CatalogExercise.Muscle.CALVES);
        org.mockito.Mockito.verify(namedSports, org.mockito.Mockito.times(1)).of(ATHLETE, List.of("Canoa"));
    }

    /**
     * Davide's own screenshot: a run on the Saturday, weights and a walk on the Tuesday before.
     *
     * <p>The Tuesday is one day with two workouts in it. Under the old grouping it was two blocks
     * with two headings, which read as two separate answers to the same question.
     */
    @Test
    @DisplayName("a day of two workouts is one day, not two answers")
    void aDayHoldsEverythingDoneOnIt() {
        List<TrainingDay> days = serviceReading(
                at("2026-08-15T20:14", "RUNNING"),
                at("2026-08-11T14:28", "WALKING"),
                at("2026-08-11T13:47", "STRENGTH")).forAthlete(ATHLETE, NOW, List.of());

        assertThat(days).hasSize(2);
        assertThat(days.get(0).day()).isEqualTo(LocalDate.of(2026, 8, 15));
        assertThat(days.get(0).count()).isEqualTo(1);
        assertThat(days.get(1).day()).isEqualTo(LocalDate.of(2026, 8, 11));
        assertThat(days.get(1).count())
                .as("the walk and the weights are the same Tuesday")
                .isEqualTo(2);
        assertThat(days.get(1).sessions())
                .extracting(card -> card.activity().sportType())
                .as("newest first inside the day, as the query returned them")
                .containsExactly("WALKING", "STRENGTH");
    }

    /**
     * Fifteen activities and no more, however much is behind them (16/12, Luca: «tornare indietro alle ultime 15 attività
     * (3 pagine in tutto)»). The rest of the history is /sessions, one tap below the list. Until 16/12 the card was two days.
     */
    @Test
    @DisplayName("only the last fifteen activities are drawn, newest day first")
    void onlyTheLastFifteenAreDrawn() {
        ActivitySummary[] rows = new ActivitySummary[17];
        for (int i = 0; i < rows.length; i++) {
            rows[i] = at(LocalDate.of(2026, 8, 15).minusDays(i) + "T18:00", i % 2 == 0 ? "RUNNING" : "STRENGTH");
        }

        List<TrainingDay> days = serviceReading(rows).forAthlete(ATHLETE, NOW, List.of());

        assertThat(days.stream().mapToInt(TrainingDay::count).sum()).isEqualTo(LastSessionsService.SHOWN);
        assertThat(days.get(0).day()).isEqualTo(LocalDate.of(2026, 8, 15));
        assertThat(days.get(days.size() - 1).day()).isEqualTo(LocalDate.of(2026, 8, 1));
    }

    /**
     * The day is the athlete's, not the server's.
     *
     * <p>00:30 in Rome is 22:30 the previous day in UTC. Grouped on the wrong one, a late Tuesday
     * session and a Tuesday-morning session land on different days and the card shows a Tuesday cut
     * in half — which is exactly the kind of fault that never reproduces on a machine set to UTC.
     */
    @Test
    @DisplayName("a session after midnight belongs to the day the athlete says it does")
    void theDayIsTheAthletesOwn() {
        List<TrainingDay> days = serviceReading(
                at("2026-08-11T00:30", "RUNNING"),
                at("2026-08-10T19:00", "STRENGTH")).forAthlete(ATHLETE, NOW, List.of());

        assertThat(days.get(0).day())
                .as("half past midnight in Rome is the 11th, and 22:30 UTC on the 10th")
                .isEqualTo(LocalDate.of(2026, 8, 11));
        assertThat(days.get(1).day()).isEqualTo(LocalDate.of(2026, 8, 10));
    }

    @Test
    @DisplayName("an athlete who has not trained lately gets no card at all")
    void nothingTrainedMeansNoDays() {
        assertThat(serviceReading().forAthlete(ATHLETE, NOW, List.of())).isEmpty();
    }

    // ---------- le gare finite (04/10) ----------

    /** A marked date, as the dashboard reads it. */
    private static AthleteEventView marked(EventKind kind, String day) {
        LocalDate on = LocalDate.parse(day);
        return new AthleteEventView(UUID.randomUUID(), on, kind, "Mezza di Verona", null, SportType.RUNNING,
                java.time.temporal.ChronoUnit.DAYS.between(NOW.today(), on), null, false);
    }

    /**
     * Luca, 04/10: «le gare completate devono apparire in allenamenti». The Sunday of the half marathon
     * is a day of the card even when no watch recorded it, newest first, as a newer workout would be.
     */
    @Test
    @DisplayName("a finished race is a day of the card, with its result, even with no workout on it")
    void aFinishedRaceIsADayOfTheCard() {
        AthleteEventView half = marked(EventKind.RACE, "2026-08-15");
        when(results.byEvent(eq(ATHLETE), any())).thenReturn(java.util.Map.of(half.id(),
                new ResultView("1:42:07", new java.math.BigDecimal("21.1"), (short) 168, null, null)));

        List<TrainingDay> days = serviceReading(
                at("2026-08-13T18:00", "RUNNING"),
                at("2026-08-11T18:00", "STRENGTH")).forAthlete(ATHLETE, NOW, List.of(half));

        assertThat(days).extracting(TrainingDay::day)
                .containsExactly(LocalDate.of(2026, 8, 15), LocalDate.of(2026, 8, 13), LocalDate.of(2026, 8, 11));
        assertThat(days.get(0).sessions()).isEmpty();
        assertThat(days.get(0).count()).isEqualTo(1);
        FinishedRace race = days.get(0).races().get(0);
        assertThat(race.event().id()).isEqualTo(half.id());
        assertThat(race.hasResult()).isTrue();
        assertThat(race.pace()).as("6127 s over 21,1 km").isEqualTo("4:50");
    }

    /**
     * The race and the run the watch recorded are one row (04/10: «bisogna che siano collegate»): the run
     * leaves the day's sessions and travels with the race, and its figures fill what the athlete has not
     * written. Until then they were two rows, and the count said two.
     */
    @Test
    @DisplayName("the race and the run its watch recorded are one row, with the run's figures")
    void aRaceAndItsRunAreOneRow() {
        AthleteEventView half = marked(EventKind.RACE, "2026-08-15");
        when(results.byEvent(eq(ATHLETE), any())).thenReturn(java.util.Map.of());
        ActivitySummary watch = at("2026-08-15T09:31", "RUNNING");

        List<TrainingDay> days = serviceReading(watch, at("2026-08-15T17:00", "WALKING"))
                .forAthlete(ATHLETE, NOW, List.of(half));

        assertThat(days).hasSize(1);
        assertThat(days.get(0).count()).as("the race and the evening walk").isEqualTo(2);
        assertThat(days.get(0).sessions()).extracting(card -> card.activity().sportType()).containsExactly("WALKING");
        FinishedRace race = days.get(0).races().get(0);
        assertThat(race.run().activity().id()).isEqualTo(watch.id());
        assertThat(race.hasResult()).as("no result written yet").isFalse();
        assertThat(race.hasFigures()).isTrue();
        assertThat(race.time()).as("the watch's hour, 3600 s").isEqualTo("1:00:00");
        assertThat(race.distance(java.util.Locale.ITALIAN)).isEqualTo("10,0");
    }

    /** What the athlete wrote wins, figure by figure; what they left empty the watch says. */
    @Test
    @DisplayName("a written figure wins over the watch, and an empty one comes from it")
    void theWrittenFigureWins() {
        AthleteEventView half = marked(EventKind.RACE, "2026-08-15");
        when(results.byEvent(eq(ATHLETE), any())).thenReturn(java.util.Map.of(half.id(),
                new ResultView("1:42:07", null, null, null, null)));

        FinishedRace race = serviceReading(at("2026-08-15T09:31", "RUNNING"))
                .forAthlete(ATHLETE, NOW, List.of(half)).get(0).races().get(0);

        assertThat(race.time()).isEqualTo("1:42:07");
        assertThat(race.distance(java.util.Locale.ITALIAN)).as("not written: the watch's").isEqualTo("10,0");
    }

    /**
     * Only what is over: today's race with neither its run nor its result is still ahead. Neither a date
     * that is not a race or a test, nor a race older than the card's window.
     */
    @Test
    @DisplayName("a race still ahead, a date that is not a race and an old race are not on the card")
    void onlyFinishedRacesAndTests() {
        when(results.byEvent(eq(ATHLETE), any())).thenReturn(java.util.Map.of());
        AthleteEventView tonight = marked(EventKind.RACE, "2026-08-16");
        AthleteEventView comingBack = marked(EventKind.RETURN, "2026-08-14");
        AthleteEventView longAgo = marked(EventKind.RACE, "2026-04-10");
        AthleteEventView test = marked(EventKind.TEST, "2026-08-12");

        List<TrainingDay> days = serviceReading().forAthlete(ATHLETE, NOW,
                List.of(tonight, comingBack, longAgo, test));

        assertThat(days).hasSize(1);
        assertThat(days.get(0).day()).isEqualTo(LocalDate.of(2026, 8, 12));
        assertThat(days.get(0).races()).extracting(race -> race.event().id()).containsExactly(test.id());
    }

    /** Today's race is over once its run has arrived, or its result is written (29/12): the start time is no longer asked. */
    @Test
    @DisplayName("today's race is on the card with its run, or with its result")
    void todaysRaceIsOverWithItsRun() {
        AthleteEventView today = marked(EventKind.RACE, "2026-08-16");
        when(results.byEvent(eq(ATHLETE), any())).thenReturn(java.util.Map.of());

        List<TrainingDay> withItsRun = serviceReading(at("2026-08-16T09:31", "RUNNING")).forAthlete(ATHLETE, NOW, List.of(today));
        assertThat(withItsRun.get(0).races()).extracting(race -> race.event().id()).containsExactly(today.id());
        assertThat(withItsRun.get(0).sessions()).as("the run is the race, not one more activity").isEmpty();

        assertThat(serviceReading(at("2026-08-16T09:31", "STRENGTH")).forAthlete(ATHLETE, NOW, List.of(today)).get(0).races())
                .as("a gym session is not a running race").isEmpty();
        when(results.byEvent(eq(ATHLETE), any())).thenReturn(java.util.Map.of(today.id(),
                new ResultView("1:42:07", null, null, null, null)));
        assertThat(serviceReading().forAthlete(ATHLETE, NOW, List.of(today)).get(0).races()).hasSize(1);
    }

    /** The results are read once, and only for the races drawn: a race older than the window costs nothing. */
    @Test
    @DisplayName("the results are read in one query, for the races on the card only")
    void theResultsAreReadOnceForTheRacesDrawn() {
        AthleteEventView drawn = marked(EventKind.RACE, "2026-08-15");
        AthleteEventView behind = marked(EventKind.RACE, "2026-04-01");
        when(results.byEvent(eq(ATHLETE), any())).thenReturn(java.util.Map.of());

        serviceReading(at("2026-08-14T18:00", "RUNNING")).forAthlete(ATHLETE, NOW, List.of(drawn, behind));

        org.mockito.Mockito.verify(results).byEvent(ATHLETE, List.of(drawn.id()));
    }

    /** The watch's kilometres read as on the workout's own tile: 21,15 km is «21,1» on both, not «21,2» on one. */
    @Test
    @DisplayName("the watch's distance is rounded as the workout tiles round it")
    void theWatchDistanceMatchesTheTiles() {
        ActivitySummary watch = new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-08-15T07:31:00Z"),
                "RUNNING", null, 6127, 21_150.0, null, null, null, null, null, null, null, "WATCH", null, null,
                null, null);
        FinishedRace race = new FinishedRace(marked(EventKind.RACE, "2026-08-15"), null, null,
                new app.myono.dto.LastSessionCard(watch, null, app.myono.dto.WorkoutRating.none(), null));

        assertThat(race.distance(java.util.Locale.ITALIAN)).isEqualTo("21,1");
    }

    /**
     * Luca, 14/11, sulla Home: «Ho già risposto che il test di forza non l'ho fatto, perché rimane quello?». Detto «non
     * l'ho fatto», la seduta del test è saltata e la carta del risultato in cima se ne va (RacesWaitingForAResult, 13/11);
     * «Attività recenti» lo teneva come ultima sessione, con «Com'è andata? Da scrivere». Un test annullato con la sua seduta
     * non è un giorno della carta, con la regola della Home e del coach (CoachNudges.isCalledOff) - tranne quando quel giorno
     * c'è il suo allenamento: allora il test c'è stato.
     */
    @Test
    @DisplayName("a test called off with its session is not a day of the card, unless its workout is there")
    void aTestCalledOffIsNotADayOfTheCard() {
        AthleteEventView test = marked(EventKind.TEST, "2026-08-12");
        when(results.byEvent(eq(ATHLETE), any())).thenReturn(java.util.Map.of());
        when(planned.between(eq(ATHLETE), any(), any()))
                .thenReturn(List.of(plannedOn("2026-08-12", SportType.RUNNING, true)));

        List<TrainingDay> days = serviceReading(
                at("2026-08-13T18:00", "STRENGTH"),
                at("2026-08-10T18:00", "STRENGTH")).forAthlete(ATHLETE, NOW, List.of(test));
        assertThat(days).as("il test annullato lascia il posto al giorno prima").extracting(TrainingDay::day)
                .containsExactly(LocalDate.of(2026, 8, 13), LocalDate.of(2026, 8, 10));

        List<TrainingDay> withItsRun = serviceReading(
                at("2026-08-13T18:00", "STRENGTH"),
                at("2026-08-12T07:05", "RUNNING")).forAthlete(ATHLETE, NOW, List.of(test));
        assertThat(withItsRun.get(1).races()).as("con il suo allenamento il test c'è stato").hasSize(1);

        when(planned.between(eq(ATHLETE), any(), any()))
                .thenReturn(List.of(plannedOn("2026-08-12", SportType.RUNNING, false)));
        List<TrainingDay> notCalledOff = serviceReading(at("2026-08-13T18:00", "STRENGTH"))
                .forAthlete(ATHLETE, NOW, List.of(test));
        assertThat(notCalledOff).as("senza il «non l'ho fatto» resta, e chiede il risultato").extracting(TrainingDay::day)
                .containsExactly(LocalDate.of(2026, 8, 13), LocalDate.of(2026, 8, 12));

        when(planned.between(eq(ATHLETE), any(), any()))
                .thenReturn(List.of(plannedOn("2026-08-12", SportType.STRENGTH, true)));
        assertThat(serviceReading(at("2026-08-13T18:00", "STRENGTH")).forAthlete(ATHLETE, NOW, List.of(test)))
                .as("saltata una seduta d'altro, il test della corsa resta").extracting(TrainingDay::day)
                .containsExactly(LocalDate.of(2026, 8, 13), LocalDate.of(2026, 8, 12));
    }

    /**
     * Detto «non l'ho fatto» e poi fatto lo stesso, senza orologio, con il risultato scritto a mano: il test resta, con il suo
     * risultato. La carta del risultato guarda solo i test senza risultato; questa li vede tutti (revisione indipendente, 14/11).
     */
    @Test
    @DisplayName("a test called off but with its result written stays on the card")
    void aTestWithItsResultStays() {
        AthleteEventView test = marked(EventKind.TEST, "2026-08-12");
        when(results.byEvent(eq(ATHLETE), any())).thenReturn(java.util.Map.of(test.id(),
                new ResultView("0:22:10", new java.math.BigDecimal("5"), null, null, null)));
        when(planned.between(eq(ATHLETE), any(), any()))
                .thenReturn(List.of(plannedOn("2026-08-12", SportType.RUNNING, true)));

        List<TrainingDay> days = serviceReading(at("2026-08-13T18:00", "STRENGTH")).forAthlete(ATHLETE, NOW, List.of(test));

        assertThat(days).extracting(TrainingDay::day).containsExactly(LocalDate.of(2026, 8, 13), LocalDate.of(2026, 8, 12));
        assertThat(days.get(1).races().get(0).hasResult()).isTrue();
    }

    /** Senza un test finito il calendario non si legge: la carta non paga una query per una regola che non serve. */
    @Test
    @DisplayName("without a finished test the calendar is not read")
    void withoutATestTheCalendarIsNotRead() {
        when(results.byEvent(eq(ATHLETE), any())).thenReturn(java.util.Map.of());
        serviceReading(at("2026-08-13T18:00", "STRENGTH"))
                .forAthlete(ATHLETE, NOW, List.of(marked(EventKind.RACE, "2026-08-15")));
        org.mockito.Mockito.verify(planned, org.mockito.Mockito.never()).between(any(), any(), any());
    }
}
