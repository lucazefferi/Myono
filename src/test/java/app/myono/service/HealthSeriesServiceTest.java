package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.myono.dto.HealthSeriesUpload;
import app.myono.dto.HealthWorkoutUpload;
import app.myono.dto.HealthWorkoutWindow;
import app.myono.dto.NewActivity;
import app.myono.dto.AthleteProfile;
import app.myono.dto.ParsedSample;
import app.myono.model.Activity;
import app.myono.model.PhoneRead;
import app.myono.repository.ActivityRepository;
import app.myono.repository.ActivitySourceRepository;
import app.myono.repository.ActivitySourceRepository.Observed;
import app.myono.repository.HealthConsentRepository;
import app.myono.repository.TelemetryQueryRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

/**
 * Il battito degli allenamenti del telefono (05/12, Luca: «Battito e grafici da Salute strada A»): va sull'allenamento che
 * la pagina mostra, cioè quello a cui l'osservazione del telefono appartiene dopo una fusione, dalla porta di tutte le
 * serie; e il server chiede solo quello che gli manca, i più recenti per primi.
 */
class HealthSeriesServiceTest {

    private static final UUID USER = UUID.randomUUID();
    private static final UUID MERGED = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-05T18:00:00Z");
    /** La corsa dal vivo di Myono è cominciata un minuto prima dell'orologio, e a lei si è unito l'allenamento di Salute. */
    private static final Instant LIVE_START = NOW.minusSeconds(3660);
    private static final Instant WATCH_START = NOW.minusSeconds(3600);

    private ActivitySourceRepository sources;
    private ActivityRepository activities;
    private HealthConsentRepository consents;
    private TelemetryIntake intake;
    private TelemetryQueryRepository telemetry;
    private UserService users;
    private HealthSeriesService service;

    @BeforeEach
    void setUp() {
        sources = mock(ActivitySourceRepository.class);
        activities = mock(ActivityRepository.class);
        consents = mock(HealthConsentRepository.class);
        intake = mock(TelemetryIntake.class);
        when(consents.readUnderConsent(any(), any(), any())).thenReturn(true);
        when(intake.acceptFromThePhone(any(), any(), any(), any(), anyList()))
                .thenReturn(new TelemetryIntake.Result(TelemetryIntake.Outcome.WRITTEN, 3));
        Activity live = new Activity(MERGED, USER, LIVE_START, "RUNNING");
        live.setDurationSeconds(3700);
        when(activities.findByIdAndUserId(MERGED, USER)).thenReturn(Optional.of(live));
        telemetry = mock(TelemetryQueryRepository.class);
        users = mock(UserService.class);
        service = new HealthSeriesService(sources, activities, consents, intake, telemetry,
                new TrainingLoadCalculator(), users, mock(ApplicationEventPublisher.class));
    }

    @Test
    @DisplayName("una corsa del telefono senza battito medio lo prende dalla sua serie, con il massimo e il carico")
    void theHeartRateComesFromTheSeries() {
        when(sources.findObserved(USER, "HEALTHKIT", List.of("watch-1")))
                .thenReturn(Map.of("watch-1", new Observed(MERGED, observed("watch-1", WATCH_START))));
        when(telemetry.heartOf(MERGED, USER)).thenReturn(Optional.of(new TelemetryQueryRepository.Heart(152, 175)));
        AthleteProfile profile = mock(AthleteProfile.class);
        when(profile.effectiveMaxHr()).thenReturn(190);
        when(users.getProfile(USER)).thenReturn(profile);

        service.save(USER, series("watch-1", List.of(0, 5, 10), List.of(120, 130, 140)), window());

        // 21/12, Luca after an interval run read as «fondo lento»: «Perché non indica la bpm media se ha il battito?»
        Activity run = activities.findByIdAndUserId(MERGED, USER).orElseThrow();
        assertThat(run.getAvgHr()).isEqualTo((short) 152);
        assertThat(run.getMaxHr()).isEqualTo((short) 175);
        assertThat(run.getTrainingLoad()).isNotNull()
                .isEqualByComparingTo(java.math.BigDecimal.valueOf(new TrainingLoadCalculator()
                        .calculate(3700, 152, 190, null)).setScale(1, java.math.RoundingMode.HALF_UP));
    }

    @Test
    @DisplayName("un battito medio che il riepilogo ha già non si tocca")
    void aSummarysHeartRateStays() {
        when(sources.findObserved(USER, "HEALTHKIT", List.of("watch-1")))
                .thenReturn(Map.of("watch-1", new Observed(MERGED, observed("watch-1", WATCH_START))));
        Activity run = activities.findByIdAndUserId(MERGED, USER).orElseThrow();
        run.setAvgHr((short) 140);

        service.save(USER, series("watch-1", List.of(0, 5, 10), List.of(120, 130, 140)), window());

        assertThat(run.getAvgHr()).isEqualTo((short) 140);
        verify(telemetry, never()).heartOf(any(), any());
    }

    @Test
    @DisplayName("il battito va sull'allenamento unito, con gli istanti dall'inizio del riepilogo del telefono")
    void theHeartRateLandsOnTheMergedWorkout() {
        when(sources.findObserved(USER, "HEALTHKIT", List.of("watch-1")))
                .thenReturn(Map.of("watch-1", new Observed(MERGED, observed("watch-1", WATCH_START))));

        var outcome = service.save(USER, series("watch-1", List.of(0, 5, 10), List.of(120, 130, 140)), window());

        assertThat(outcome).isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ParsedSample>> samples = ArgumentCaptor.forClass(List.class);
        verify(intake).acceptFromThePhone(eq(USER), eq(MERGED), eq(LIVE_START), eq(3700), samples.capture());
        assertThat(samples.getValue()).extracting(ParsedSample::time)
                .containsExactly(WATCH_START, WATCH_START.plusSeconds(5), WATCH_START.plusSeconds(10));
        assertThat(samples.getValue()).extracting(ParsedSample::heartRate).containsExactly(120, 130, 140);
    }

    @Test
    @DisplayName("passo e cadenza a blocchi di minuti (Garmin Connect in Salute) sono un punto per blocco, con la media del blocco")
    void chunksOfMinutesAreOnePointEach() {
        when(sources.findObserved(USER, "HEALTHKIT", List.of("watch-1")))
                .thenReturn(Map.of("watch-1", new Observed(MERGED, observed("watch-1", WATCH_START))));
        // Twenty minutes at one reading every 10 s: the speed and the cadence hold for 4 minutes at a time, as the phone
        // shares a block of Garmin's distance and steps over its seconds; the heart rate moves like a heart.
        java.util.List<Integer> offsets = new java.util.ArrayList<>();
        java.util.List<Integer> heart = new java.util.ArrayList<>();
        java.util.List<Double> speed = new java.util.ArrayList<>();
        java.util.List<Integer> cadence = new java.util.ArrayList<>();
        java.util.List<Double> distance = new java.util.ArrayList<>();
        for (int i = 0; i < 120; i++) {
            offsets.add(i * 10);
            heart.add(i % 7 == 0 ? 140 + i % 13 : null);
            speed.add(i / 24 % 2 == 0 ? 2.849 : 3.1);
            cadence.add(i / 24 % 2 == 0 ? 170 : 174);
            distance.add(i * 29.0);
        }
        var upload = new HealthSeriesUpload("t", true, "HEALTHKIT", "watch-1", offsets, heart, speed, cadence, null,
                null, distance, null, null, null, null);

        assertThat(service.save(USER, upload, window())).isEqualTo(TelemetryIntake.Outcome.WRITTEN);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ParsedSample>> samples = ArgumentCaptor.forClass(List.class);
        verify(intake).acceptFromThePhone(eq(USER), eq(MERGED), eq(LIVE_START), eq(3700), samples.capture());
        // 17/12, Luca: «Niente screen li importava automaticamente fino a ieri l'altro»: the block's own average, once, in
        // its middle - not spread over its seconds (13/12), and not dropped either.
        List<ParsedSample> got = samples.getValue();
        assertThat(got).extracting(ParsedSample::speedMs).filteredOn(java.util.Objects::nonNull)
                .containsExactly(2.849f, 3.1f, 2.849f, 3.1f, 2.849f);
        assertThat(got.get(11).speedMs()).as("il centro del primo blocco, letture da 0 a 23").isEqualTo(2.849f);
        assertThat(got.get(35).paceSecKm()).isCloseTo(322.58f, org.assertj.core.data.Offset.offset(0.01f));
        assertThat(got).extracting(ParsedSample::cadence).filteredOn(java.util.Objects::nonNull)
                .as("per gamba, come un .FIT").containsExactly(85, 87, 85, 87, 85);
        assertThat(got).extracting(ParsedSample::heartRate).filteredOn(java.util.Objects::nonNull)
                .hasSize(18);
        assertThat(samples.getValue().get(5).distanceM()).isEqualTo(145f);
    }

    @Test
    @DisplayName("una velocità letta secondo per secondo resta, anche con un minuto fermo al semaforo")
    void aMeasuredSpeedStays() {
        java.util.List<Integer> offsets = new java.util.ArrayList<>();
        java.util.List<Double> speed = new java.util.ArrayList<>();
        for (int i = 0; i < 600; i++) {
            offsets.add(i);
            speed.add(i >= 200 && i < 280 ? 0.0 : 3 + Math.sin(i / 7.0) * 0.2);
        }
        assertThat(HealthSeriesService.madeOfChunks(offsets, speed)).isFalse();
        assertThat(HealthSeriesService.madeOfChunks(List.of(0, 30), List.of(3.0, 3.0)))
                .as("troppo corta per dirlo").isFalse();
    }

    @Test
    @DisplayName("ogni serie del telefono arriva: passo dalla velocità, cadenza per gamba, rapporto verticale dalla falcata")
    void everySeriesOfThePhoneArrives() {
        when(sources.findObserved(USER, "HEALTHKIT", List.of("watch-1")))
                .thenReturn(Map.of("watch-1", new Observed(MERGED, observed("watch-1", WATCH_START))));
        var upload = new HealthSeriesUpload("t", true, "HEALTHKIT", "watch-1", List.of(0, 5),
                java.util.Arrays.asList(150, null), List.of(3.2, 0.05), List.of(172, 176), List.of(280, 290),
                List.of(210.5, 211.0), List.of(0.0, 16.0), List.of(240, 250), List.of(80.0, 82.0),
                java.util.Arrays.asList(1.10, null), null);

        assertThat(service.save(USER, upload, window())).isEqualTo(TelemetryIntake.Outcome.WRITTEN);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ParsedSample>> samples = ArgumentCaptor.forClass(List.class);
        verify(intake).acceptFromThePhone(eq(USER), eq(MERGED), eq(LIVE_START), eq(3700), samples.capture());
        ParsedSample first = samples.getValue().get(0);
        assertThat(first.heartRate()).isEqualTo(150);
        assertThat(first.speedMs()).isEqualTo(3.2f);
        assertThat(first.paceSecKm()).isCloseTo(312.5f, org.assertj.core.data.Offset.offset(0.01f));
        assertThat(first.cadence()).as("la corsa si salva per gamba, come un .FIT").isEqualTo(86);
        assertThat(first.powerWatts()).isEqualTo(280);
        assertThat(first.altitudeM()).isEqualTo(210.5f);
        assertThat(first.groundContactMs()).isEqualTo(240);
        assertThat(first.verticalOscillationMm()).isEqualTo(80f);
        assertThat(first.verticalRatio()).isCloseTo(7.27f, org.assertj.core.data.Offset.offset(0.01f));
        ParsedSample second = samples.getValue().get(1);
        assertThat(second.paceSecKm()).as("fermo: niente passo").isNull();
        assertThat(second.verticalRatio()).as("senza falcata niente rapporto").isNull();
        assertThat(second.heartRate()).isNull();
    }

    @Test
    @DisplayName("un telefono che non ha trovato niente non scrive, e lo dice")
    void nothingFoundWritesNothing() {
        when(sources.findObserved(USER, "HEALTHKIT", List.of("watch-1")))
                .thenReturn(Map.of("watch-1", new Observed(MERGED, observed("watch-1", WATCH_START))));
        assertThat(service.save(USER, series("watch-1", List.of(), List.of()), window()))
                .isEqualTo(TelemetryIntake.Outcome.NOTHING_USABLE);
        verify(intake, never()).acceptFromThePhone(any(), any(), any(), any(), anyList());
    }

    @Test
    @DisplayName("una lettura che il telefono non ha potuto fare dice il perché e non scrive niente")
    void aFailedReadWritesNothing() {
        when(sources.findObserved(USER, "HEALTHKIT", List.of("watch-1")))
                .thenReturn(Map.of("watch-1", new Observed(MERGED, observed("watch-1", WATCH_START))));
        var upload = new HealthSeriesUpload("t", true, "HEALTHKIT", "watch-1", List.of(0), List.of(120),
                null, null, null, null, null, null, null, null, "PERMISSION");
        assertThat(service.save(USER, upload, window())).isEqualTo(TelemetryIntake.Outcome.NOTHING_USABLE);
        verify(intake, never()).acceptFromThePhone(any(), any(), any(), any(), anyList());
    }

    @Test
    @DisplayName("un id che questo atleta non ha, o fuori dalla lettura, non scrive niente")
    void anUnknownWorkoutWritesNothing() {
        when(sources.findObserved(any(), any(), any())).thenReturn(Map.of());
        assertThat(service.save(USER, series("someone-else", List.of(0), List.of(120)), window()))
                .isEqualTo(TelemetryIntake.Outcome.NOTHING_USABLE);

        when(sources.findObserved(USER, "HEALTHKIT", List.of("old")))
                .thenReturn(Map.of("old", new Observed(MERGED, observed("old", NOW.minusSeconds(40 * 86400L)))));
        assertThat(service.save(USER, series("old", List.of(0), List.of(120)), window()))
                .isEqualTo(TelemetryIntake.Outcome.NOTHING_USABLE);
        verify(intake, never()).acceptFromThePhone(any(), any(), any(), any(), anyList());
    }

    @Test
    @DisplayName("la lettura spenta non scrive niente, e senza consenso è il rifiuto del consenso")
    void theGateIsTheSameAsTheSummaries() {
        when(consents.isOff(USER, PhoneRead.WORKOUTS)).thenReturn(true);
        assertThat(service.save(USER, series("watch-1", List.of(0), List.of(120)), window()))
                .isEqualTo(TelemetryIntake.Outcome.NOTHING_USABLE);

        when(consents.isOff(USER, PhoneRead.WORKOUTS)).thenReturn(false);
        when(consents.readUnderConsent(any(), any(), any())).thenReturn(false);
        assertThatThrownBy(() -> service.save(USER, series("watch-1", List.of(0), List.of(120)), window()))
                .isInstanceOf(NoHealthConsent.class);
        verify(intake, never()).acceptFromThePhone(any(), any(), any(), any(), anyList());
    }

    @Test
    @DisplayName("il server chiede la serie degli allenamenti arrivati su uno senza serie, i più recenti, al più tre, anche di una seconda app")
    void onlyWhatIsMissingIsAskedFor() {
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        UUID d = UUID.randomUUID();
        UUID e = UUID.randomUUID();
        var upload = new HealthWorkoutUpload("t", true, "HEALTHKIT", List.of(
                workout("a", 5), workout("b", 1), workout("b-bis", 1), workout("c", 2), workout("d", 3),
                workout("e", 4), workout("never-arrived", 0)));
        // «b-bis» è una seconda app dello stesso telefono unita a «b»: nessuna osservazione, ma il salvataggio sa dov'è.
        Map<String, HealthWorkoutService.Landed> landed = new java.util.LinkedHashMap<>();
        landed.put("a", new HealthWorkoutService.Landed(a, NOW));
        landed.put("b", new HealthWorkoutService.Landed(b, NOW));
        landed.put("b-bis", new HealthWorkoutService.Landed(b, NOW));
        landed.put("c", new HealthWorkoutService.Landed(c, NOW));
        landed.put("d", new HealthWorkoutService.Landed(d, NOW));
        landed.put("e", new HealthWorkoutService.Landed(e, NOW));
        // «c» ha già la sua serie: non si chiede.
        when(intake.wantingSeries(eq(USER), any())).thenReturn(Set.of(a, b, d, e));

        assertThat(service.wanted(USER, upload, landed)).containsExactly("b", "b-bis", "d");
        assertThat(service.wanted(USER, upload, Map.of())).isEmpty();
        verify(sources, never()).findObserved(any(), any(), any());
    }

    @Test
    @DisplayName("la serie di una seconda app del telefono va sull'allenamento dove la lettura l'ha vista arrivare")
    void aSecondAppsSeriesGoesWhereItLanded() {
        when(sources.findObserved(USER, "HEALTHKIT", List.of("garmin-copy"))).thenReturn(Map.of());
        when(intake.acceptFromThePhone(any(), any(), any(), any(), anyList()))
                .thenReturn(new TelemetryIntake.Result(TelemetryIntake.Outcome.WRITTEN, 2));
        var upload = series("garmin-copy", List.of(0, 5), List.of(120, 125));

        assertThat(service.save(USER, upload, window())).isEqualTo(TelemetryIntake.Outcome.NOTHING_USABLE);
        assertThat(service.save(USER, upload, window(), new HealthWorkoutService.Landed(MERGED, WATCH_START)))
                .isEqualTo(TelemetryIntake.Outcome.WRITTEN);
        verify(intake).acceptFromThePhone(eq(USER), eq(MERGED), any(), any(), anyList());
    }

    private static HealthWorkoutUpload.Workout workout(String id, int daysAgo) {
        Instant end = NOW.minusSeconds(daysAgo * 86400L + 60);
        return new HealthWorkoutUpload.Workout(id, null, end.minusSeconds(1800), end, "RUNNING", null, null, null,
                null, null, null, null, null, null, null);
    }

    private static NewActivity observed(String id, Instant start) {
        return new NewActivity(start, "RUNNING", 3600, null, null, null, null, null, null, null, null, null, null, null,
                id, "HEALTHKIT");
    }

    private static HealthSeriesUpload series(String id, List<Integer> offsets, List<Integer> beats) {
        return HealthSeriesUpload.ofHeartRate("t", "HEALTHKIT", id, offsets, beats);
    }

    private static HealthWorkoutWindow window() {
        return new HealthWorkoutWindow(NOW.minusSeconds(30 * 86400L), NOW);
    }
}
