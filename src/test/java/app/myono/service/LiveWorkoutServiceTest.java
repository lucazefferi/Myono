package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.model.SportType;
import app.myono.model.WorkoutSession;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.util.IdGenerator;

/**
 * La corsa dal vivo (lotto 1 dei moduli in esecuzione, 10/10): i numeri del telefono non sono fidati, e il server li
 * controlla prima di scrivere. Ogni bordo dei controlli, l'orologio del telefono che sbaglia, e un doppio «Salva» che fa
 * una seduta sola.
 */
class LiveWorkoutServiceTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-10-10T18:00:00Z");

    private final WorkoutSessionRepository sessions = mock(WorkoutSessionRepository.class);
    private final InAppWorkoutHistory history = mock(InAppWorkoutHistory.class);
    private final LiveWorkoutService live = new LiveWorkoutService(sessions, mock(app.myono.repository.TrainingPlanRepository.class), history, new IdGenerator(),
            new TransactionTemplate(mock(PlatformTransactionManager.class)), bundle());

    private static ReloadableResourceBundleMessageSource bundle() {
        ReloadableResourceBundleMessageSource source = new ReloadableResourceBundleMessageSource();
        source.setBasename("classpath:messages");
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    /** Cinquanta minuti di corsa finiti cinque minuti fa, 10 km, due pause, sull'orologio del server. */
    private static LiveWorkoutService.LiveRun run(SportType sport, int movingSeconds, Integer meters) {
        Instant stop = NOW.minusSeconds(300);
        return new LiveWorkoutService.LiveRun(UUID.randomUUID(), sport, stop.minusSeconds(movingSeconds + 240), stop,
                movingSeconds, meters, 2, NOW, false);
    }

    private static Optional<LiveWorkoutService.Refusal> check(LiveWorkoutService.LiveRun run) {
        return LiveWorkoutService.check(run, NOW);
    }

    @Test
    @DisplayName("una corsa vera passa: 10 km in cinquanta minuti, e senza GPS il solo tempo")
    void aRealRunPasses() {
        assertThat(check(run(SportType.RUNNING, 3000, 10_000))).isEmpty();
        assertThat(check(run(SportType.TRAIL, 3000, null))).isEmpty();
        assertThat(check(run(SportType.CYCLING, 3600, 30_000))).isEmpty();
    }

    @Test
    @DisplayName("i tempi: almeno un minuto, al piu' dodici ore in movimento, il movimento dentro la durata")
    void theTimes() {
        assertThat(check(run(SportType.RUNNING, 59, null))).contains(LiveWorkoutService.Refusal.INVALID);
        assertThat(check(run(SportType.RUNNING, 60, null))).isEmpty();
        assertThat(check(run(SportType.RUNNING, 43_201, null))).contains(LiveWorkoutService.Refusal.INVALID);
        LiveWorkoutService.LiveRun moreMovingThanElapsed = new LiveWorkoutService.LiveRun(UUID.randomUUID(),
                SportType.RUNNING, NOW.minusSeconds(1000), NOW.minusSeconds(500), 600, null, 0, NOW, false);
        assertThat(check(moreMovingThanElapsed)).contains(LiveWorkoutService.Refusal.INVALID);
        LiveWorkoutService.LiveRun overADay = new LiveWorkoutService.LiveRun(UUID.randomUUID(), SportType.RUNNING,
                NOW.minus(Duration.ofHours(25)), NOW.minusSeconds(60), 3600, null, 0, NOW, false);
        assertThat(check(overADay)).contains(LiveWorkoutService.Refusal.INVALID);
    }

    @Test
    @DisplayName("quando: al piu' quarantotto ore fa, e non dopo adesso piu' il viaggio della richiesta")
    void howLongAgo() {
        LiveWorkoutService.LiveRun old = new LiveWorkoutService.LiveRun(UUID.randomUUID(), SportType.RUNNING,
                NOW.minus(Duration.ofHours(49)), NOW.minus(Duration.ofHours(48)), 3000, null, 0, NOW, false);
        assertThat(check(old)).contains(LiveWorkoutService.Refusal.INVALID);
        LiveWorkoutService.LiveRun future = new LiveWorkoutService.LiveRun(UUID.randomUUID(), SportType.RUNNING,
                NOW.minusSeconds(3000), NOW.plusSeconds(180), 3000, null, 0, NOW, false);
        assertThat(check(future)).contains(LiveWorkoutService.Refusal.INVALID);
    }

    @Test
    @DisplayName("i conti: al piu' trecento chilometri e cinquecento pause; uno sport che non si registra dal vivo no")
    void theCounts() {
        assertThat(check(run(SportType.CYCLING, 43_000, 300_001))).contains(LiveWorkoutService.Refusal.INVALID);
        assertThat(check(run(SportType.RUNNING, 3000, 0))).contains(LiveWorkoutService.Refusal.INVALID);
        LiveWorkoutService.LiveRun pauses = new LiveWorkoutService.LiveRun(UUID.randomUUID(), SportType.RUNNING,
                NOW.minusSeconds(4000), NOW.minusSeconds(60), 3000, null, 501, NOW, false);
        assertThat(check(pauses)).contains(LiveWorkoutService.Refusal.INVALID);
        assertThat(check(run(SportType.STRENGTH, 3000, null))).contains(LiveWorkoutService.Refusal.INVALID);
        assertThat(check(run(SportType.SWIMMING, 3000, 2_000))).contains(LiveWorkoutService.Refusal.INVALID);
    }

    @Test
    @DisplayName("camminata e trekking si registrano dal vivo, con i limiti della corsa (Luca, 11/10)")
    void walkingAndHikingAreLive() {
        assertThat(check(run(SportType.WALKING, 3600, 5_000))).isEmpty();
        assertThat(check(run(SportType.HIKING, 7200, 9_000))).isEmpty();
        assertThat(check(run(SportType.WALKING, 1500, 10_100))).contains(LiveWorkoutService.Refusal.IMPLAUSIBLE);
    }

    @Test
    @DisplayName("km scritti a mano senza i km: rifiutata qui, una regola sola (scan del lotto 1b)")
    void typedWithoutKilometres() {
        // Era un 400 nel controller e, nel servizio, il segno tolto in silenzio: due posti per una regola (architetto).
        LiveWorkoutService.LiveRun typed = new LiveWorkoutService.LiveRun(UUID.randomUUID(), SportType.RUNNING,
                NOW.minusSeconds(4000), NOW.minusSeconds(60), 3000, null, 1, NOW, true);
        assertThat(check(typed)).contains(LiveWorkoutService.Refusal.INVALID);
        LiveWorkoutService.LiveRun withKm = new LiveWorkoutService.LiveRun(UUID.randomUUID(), SportType.RUNNING,
                NOW.minusSeconds(4000), NOW.minusSeconds(60), 3000, 8_500, 1, NOW, true);
        assertThat(check(withKm)).isEmpty();
    }

    @Test
    @DisplayName("la velocita' per sport, su ogni distanza: oltre, e' «salva senza distanza»")
    void theSpeed() {
        assertThat(check(run(SportType.RUNNING, 1500, 10_050))).as("6,7 m/s").isEmpty();
        assertThat(check(run(SportType.RUNNING, 1500, 10_100))).contains(LiveWorkoutService.Refusal.IMPLAUSIBLE);
        assertThat(check(run(SportType.TRAIL, 60, 450))).as("anche su poche centinaia di metri")
                .contains(LiveWorkoutService.Refusal.IMPLAUSIBLE);
        assertThat(check(run(SportType.CYCLING, 3600, 79_000))).as("22 m/s in bici").isEmpty();
        assertThat(check(run(SportType.CYCLING, 3600, 80_000))).contains(LiveWorkoutService.Refusal.IMPLAUSIBLE);
    }

    /**
     * Una corsa dal vivo è una seduta, e passa dallo stesso tetto di «Esegui» (14/11, {@code WorkoutStarts}): oltre le
     * sedute del giorno non si scrive niente e il telefono la tiene.
     */
    @Test
    @DisplayName("al tetto delle sedute del giorno la corsa non si scrive, e il perché è suo")
    void theDaysCeilingStopsALiveRun() {
        live.setStarts(new WorkoutStarts(sessions));
        when(sessions.startedSince(any(), any()))
                .thenReturn(java.util.List.<Object[]>of(new Object[] {(long) WorkoutStarts.MOST_PER_DAY, 0L}));

        assertThat(live.save(ATHLETE, run(SportType.RUNNING, 3000, 10_000), NOW, Locale.ITALIAN).refusal())
                .isEqualTo(LiveWorkoutService.Refusal.LIMIT);
        verify(sessions, org.mockito.Mockito.never()).saveAndFlush(any());
        verify(history, org.mockito.Mockito.never()).record(any(), any());
    }

    @Test
    @DisplayName("una corsa che passa diventa una seduta finita, con il nome dello sport, e va nello storico")
    void aGoodRunIsWritten() {
        LiveWorkoutService.LiveRun sent = run(SportType.CYCLING, 3600, 30_000);

        LiveWorkoutService.Saved saved = live.save(ATHLETE, sent, NOW, Locale.ITALIAN);

        assertThat(saved.ok()).isTrue();
        ArgumentCaptor<WorkoutSession> written = ArgumentCaptor.forClass(WorkoutSession.class);
        verify(sessions).saveAndFlush(written.capture());
        WorkoutSession session = written.getValue();
        assertThat(session.getId()).isEqualTo(saved.sessionId());
        assertThat(session.getUserId()).isEqualTo(ATHLETE);
        assertThat(session.getSport()).isEqualTo(SportType.CYCLING);
        assertThat(session.getPlanName()).isEqualTo("Bici");
        assertThat(session.isFinished()).isTrue();
        assertThat(session.isRecordedLive()).isTrue();
        assertThat(session.getDistanceM()).isEqualTo(30_000);
        assertThat(session.getMovingS()).isEqualTo(3600);
        assertThat(session.getPauses()).isEqualTo(2);
        assertThat(session.getStartedAt()).isEqualTo(sent.startedAt());
        verify(history).record(ATHLETE, session);
    }

    @Test
    @DisplayName("l'orologio del telefono avanti di dieci minuti: gli istanti tornano su quello del server, e si salva")
    void aPhoneClockAheadIsCorrected() {
        LiveWorkoutService.LiveRun onTheServer = run(SportType.RUNNING, 3000, 10_000);
        Duration ahead = Duration.ofMinutes(10);
        LiveWorkoutService.LiveRun sent = new LiveWorkoutService.LiveRun(onTheServer.key(), SportType.RUNNING,
                onTheServer.startedAt().plus(ahead), onTheServer.stoppedAt().plus(ahead), 3000, 10_000, 2,
                NOW.plus(ahead), false);

        assertThat(live.save(ATHLETE, sent, NOW, Locale.ITALIAN).ok()).isTrue();
        ArgumentCaptor<WorkoutSession> written = ArgumentCaptor.forClass(WorkoutSession.class);
        verify(sessions).saveAndFlush(written.capture());
        assertThat(written.getValue().getStartedAt()).isEqualTo(onTheServer.startedAt());
        assertThat(written.getValue().getFinishedAt()).isEqualTo(onTheServer.stoppedAt());
    }

    @Test
    @DisplayName("un orologio sbagliato di piu' di un giorno non e' un orologio: un numero inventato")
    void aClockOffByMoreThanADayIsRefused() {
        LiveWorkoutService.LiveRun sent = new LiveWorkoutService.LiveRun(UUID.randomUUID(), SportType.RUNNING,
                NOW.minusSeconds(3600), NOW.minusSeconds(300), 3000, null, 0, NOW.minus(Duration.ofDays(2)), false);

        assertThat(live.save(ATHLETE, sent, NOW, Locale.ITALIAN).refusal())
                .isEqualTo(LiveWorkoutService.Refusal.INVALID);
        verify(sessions, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("la stessa chiave gia' salvata ritrova la sua seduta, e non scrive niente")
    void theSameKeyFindsItsSession() {
        LiveWorkoutService.LiveRun sent = run(SportType.RUNNING, 3000, 10_000);
        WorkoutSession already = mock(WorkoutSession.class);
        UUID first = UUID.randomUUID();
        when(already.getId()).thenReturn(first);
        when(sessions.findByUserIdAndClientKey(ATHLETE, sent.key())).thenReturn(Optional.of(already));

        assertThat(live.save(ATHLETE, sent, NOW, Locale.ITALIAN).sessionId()).isEqualTo(first);
        verify(sessions, never()).saveAndFlush(any());
        verify(history, never()).record(any(), any());
    }

    /** Due «Salva» nello stesso istante: l'indice unico ferma il secondo, che ritrova la seduta del primo. */
    @Test
    @DisplayName("due invii insieme: il secondo urta l'indice e ritrova la seduta del primo")
    void twoAtOnceFindTheFirst() {
        LiveWorkoutService.LiveRun sent = run(SportType.RUNNING, 3000, 10_000);
        WorkoutSession winner = mock(WorkoutSession.class);
        UUID first = UUID.randomUUID();
        when(winner.getId()).thenReturn(first);
        when(sessions.findByUserIdAndClientKey(ATHLETE, sent.key()))
                .thenReturn(Optional.empty()).thenReturn(Optional.of(winner));
        when(sessions.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uq_workout_sessions_client_key"));

        assertThat(live.save(ATHLETE, sent, NOW, Locale.ITALIAN).sessionId()).isEqualTo(first);
    }

    /**
     * Il passo della corsa (13/12): la distanza a ogni punto, e velocita' e passo sugli ultimi trenta secondi. Mai una
     * posizione: i punti sono secondi e metri.
     */
    @Test
    @DisplayName("il passo si legge dai secondi e dai metri, e si ferma a una pausa")
    void aTrailIsItsPace() {
        LiveWorkoutService.LiveRun sent = run(SportType.RUNNING, 3000, 10_000);
        var samples = LiveWorkoutService.trailSamples(sent, new LiveWorkoutService.RunTrail(
                List.of(0, 10, 20, 30, 100, 110), List.of(0, 30, 60, 90, 90, 120))).orElseThrow();

        assertThat(samples).hasSize(6);
        assertThat(samples.get(0).time()).isEqualTo(sent.startedAt());
        assertThat(samples.get(0).speedMs()).as("one point is no pace").isNull();
        assertThat(samples.get(3).speedMs()).isEqualTo(3.0f);
        assertThat(samples.get(3).paceSecKm()).isCloseTo(333.3f, org.assertj.core.data.Offset.offset(0.1f));
        assertThat(samples.get(3).distanceM()).isEqualTo(90f);
        assertThat(samples.get(4).speedMs()).as("after a pause there is no pace").isNull();
        assertThat(samples).allSatisfy(sample -> {
            assertThat(sample.heartRate()).isNull();
            assertThat(sample.altitudeM()).isNull();
        });
    }

    @Test
    @DisplayName("un passo che non regge non si scrive: secondi fermi, metri indietro, oltre la distanza o i km scritti")
    void aTrailThatDoesNotHoldIsLeftOut() {
        LiveWorkoutService.LiveRun sent = run(SportType.RUNNING, 3000, 10_000);
        assertThat(LiveWorkoutService.trailSamples(sent,
                new LiveWorkoutService.RunTrail(List.of(0, 10, 10), List.of(0, 30, 60)))).isEmpty();
        assertThat(LiveWorkoutService.trailSamples(sent,
                new LiveWorkoutService.RunTrail(List.of(0, 10, 20), List.of(0, 30, 20)))).isEmpty();
        assertThat(LiveWorkoutService.trailSamples(sent,
                new LiveWorkoutService.RunTrail(List.of(0, 10), List.of(0, 20_000)))).isEmpty();
        assertThat(LiveWorkoutService.trailSamples(sent,
                new LiveWorkoutService.RunTrail(List.of(0, 100_000), List.of(0, 30)))).as("past the run's end").isEmpty();
        assertThat(LiveWorkoutService.trailSamples(sent,
                new LiveWorkoutService.RunTrail(List.of(0, 10), List.of(0)))).isEmpty();
        LiveWorkoutService.LiveRun typed = new LiveWorkoutService.LiveRun(sent.key(), sent.sport(), sent.startedAt(),
                sent.stoppedAt(), sent.movingSeconds(), sent.distanceMeters(), sent.pauses(), sent.phoneNow(), true);
        assertThat(LiveWorkoutService.trailSamples(typed,
                new LiveWorkoutService.RunTrail(List.of(0, 10), List.of(0, 30)))).as("typed kilometres").isEmpty();
        assertThat(LiveWorkoutService.trailSamples(sent,
                new LiveWorkoutService.RunTrail(List.of(0, 10), List.of(0, 200)))).get()
                .satisfies(samples -> assertThat(samples.get(1).speedMs()).as("20 m/s is no run").isNull());
    }
}
