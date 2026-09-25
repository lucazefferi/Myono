package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import app.hybrx.dto.NewActivity;
import app.hybrx.model.Activity;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.ActivitySourceRepository;
import app.hybrx.repository.ActivitySourceRepository.Observed;
import app.hybrx.util.IdGenerator;

/**
 * Un allenamento che il telefono manda di nuovo, con valori che la prima volta non aveva, li porta
 * sull'allenamento: il solito merge, riempire quello che manca e non toccare quello che c'è.
 *
 * <p>Chiesto il 24/09: <i>«potenza e cadenza implementa, quando ci sono o si ricevono dopo si fa il
 * solito merge dei dati»</i>, e subito dopo <i>«anche da kit e health»</i>. Il telefono rilegge
 * ogni volta gli ultimi trenta giorni, e un allenamento già arrivato veniva saltato per intero: la
 * potenza e la cadenza che arrivavano dopo - il permesso dato in un secondo momento, o l'app
 * dell'orologio che le scrive in Health Connect qualche minuto dopo la seduta - non entravano mai.
 */
class AWorkoutSentAgainFillsWhatItLackedTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID WORKOUT = UUID.randomUUID();
    private static final Instant START = Instant.parse("2026-09-22T06:30:00Z");

    private ActivityRepository activities;
    private ActivitySourceRepository sources;
    private ApplicationEventPublisher events;
    private ActivityService service;

    @BeforeEach
    void setUp() {
        activities = mock(ActivityRepository.class);
        sources = mock(ActivitySourceRepository.class);
        events = mock(ApplicationEventPublisher.class);
        service = new ActivityService(activities, sources, mock(IdGenerator.class),
                mock(DuplicateWorkoutMerge.class), events,
                mock(app.hybrx.repository.WorkoutSessionRepository.class), new TrainingLoadCalculator(), null,
                mock(app.hybrx.repository.ActivityLapRepository.class));
    }

    /** La corsa come il telefono la manda: battito sempre, potenza e cadenza se ci sono. */
    private static NewActivity run(Integer avgPower, Integer maxPower, Integer cadence) {
        return new NewActivity(START, "RUNNING", 3_600, 3_500, 10_000.0, 145, 171, 350.0,
                avgPower, maxPower, cadence, 52.0, 700, 76.0, "hc-run-1", "HEALTH_CONNECT");
    }

    private Activity onFile(Short power) {
        Activity activity = new Activity(WORKOUT, ATHLETE, START, "RUNNING");
        activity.setSource("HEALTH_CONNECT");
        activity.setExternalId("hc-run-1");
        activity.setAvgHr((short) 145);
        activity.setAvgPowerWatts(power);
        when(activities.findByIdAndUserId(WORKOUT, ATHLETE)).thenReturn(Optional.of(activity));
        return activity;
    }

    @Test
    @DisplayName("la seconda volta porta potenza e cadenza: entrano, e il resto non si muove")
    void theValuesThatArriveLaterFillTheGaps() {
        Activity activity = onFile(null);
        Observed known = new Observed(WORKOUT, run(null, null, null));

        assertThat(service.fillGaps(ATHLETE, known, run(245, 510, 88))).isTrue();

        assertThat(activity.getAvgPowerWatts()).isEqualTo((short) 245);
        assertThat(activity.getMaxPowerWatts()).isEqualTo((short) 510);
        assertThat(activity.getAvgCadence()).isEqualTo((short) 88);
        assertThat(activity.getAvgHr()).isEqualTo((short) 145);
        verify(activities).save(activity);

        ArgumentCaptor<NewActivity> observation = ArgumentCaptor.forClass(NewActivity.class);
        verify(sources).record(org.mockito.ArgumentMatchers.eq(ATHLETE),
                org.mockito.ArgumentMatchers.eq(WORKOUT), observation.capture());
        assertThat(observation.getValue()).as("l'osservazione del telefono, completa")
                .isEqualTo(run(245, 510, 88));
    }

    @Test
    @DisplayName("quello che c'è non si riscrive: una potenza diversa la seconda volta resta fuori")
    void aKnownValueIsNotOverwritten() {
        Activity activity = onFile((short) 245);
        Observed known = new Observed(WORKOUT, run(245, null, null));

        assertThat(service.fillGaps(ATHLETE, known, run(300, 510, null))).isTrue();

        assertThat(activity.getAvgPowerWatts()).isEqualTo((short) 245);
        assertThat(activity.getMaxPowerWatts()).isEqualTo((short) 510);
        ArgumentCaptor<NewActivity> observation = ArgumentCaptor.forClass(NewActivity.class);
        verify(sources).record(any(), any(), observation.capture());
        assertThat(observation.getValue().avgPowerWatts()).isEqualTo(245);
    }

    @Test
    @DisplayName("un allenamento che torna uguale non scrive niente: è quasi ogni sincronizzazione")
    void theSameWorkoutAgainWritesNothing() {
        Observed known = new Observed(WORKOUT, run(245, 510, 88));

        assertThat(service.fillGaps(ATHLETE, known, run(245, 510, 88))).isFalse();
        assertThat(service.fillGaps(ATHLETE, known, run(null, null, null))).isFalse();

        verifyNoInteractions(activities, events);
        verify(sources, never()).record(any(), any(), any());
    }

    @Test
    @DisplayName("sull'allenamento fuso con un altro, la potenza dell'orologio resta quella dell'orologio")
    void theMergedWorkoutKeepsWhatAnotherSourceMeasured() {
        Activity activity = onFile((short) 262);
        activity.setSource("FIT_UPLOAD");
        Observed known = new Observed(WORKOUT, run(null, null, null));

        assertThat(service.fillGaps(ATHLETE, known, run(245, 510, 88))).isTrue();

        assertThat(activity.getAvgPowerWatts()).as("quella del file").isEqualTo((short) 262);
        assertThat(activity.getAvgCadence()).as("che il file non aveva").isEqualTo((short) 88);
    }
}
