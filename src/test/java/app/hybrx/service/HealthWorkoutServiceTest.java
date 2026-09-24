package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.hybrx.dto.AthleteProfile;
import app.hybrx.dto.HealthWorkoutUpload;
import app.hybrx.dto.HealthWorkoutWindow;
import app.hybrx.dto.NewActivity;
import app.hybrx.event.ActivityChangedEvent;
import app.hybrx.event.ActivityImportedEvent;
import app.hybrx.service.ActivityService.WriteDisposition;
import app.hybrx.service.ActivityService.WriteResult;
import app.hybrx.model.Accent;
import app.hybrx.model.Lifestyle;
import app.hybrx.model.Sex;
import app.hybrx.model.SupportedLanguage;
import app.hybrx.model.Theme;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

class HealthWorkoutServiceTest {
    private static final UUID USER = UUID.randomUUID();
    private static final UUID ACTIVITY = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-15T12:00:00Z");
    private ActivityService activities;
    private TrainingLoadCalculator load;
    private HealthWorkoutService service;
    private ApplicationEventPublisher events;
    private app.hybrx.repository.HealthConsentRepository consents;

    @BeforeEach
    void setUp() {
        activities = mock(ActivityService.class);
        load = mock(TrainingLoadCalculator.class);
        UserService users = mock(UserService.class);
        when(users.getProfile(USER)).thenReturn(profile());
        when(load.calculate(any(), any(), any(), any())).thenReturn(42.0);
        when(activities.alreadyObserved(eq(USER), eq("HEALTHKIT"), any()))
                .thenReturn(java.util.Map.of());
        when(activities.createKnownNewWithResult(eq(USER), any(NewActivity.class), any()))
                .thenReturn(new WriteResult(ACTIVITY, WriteDisposition.CREATED));
        events = mock(ApplicationEventPublisher.class);
        consents = mock(app.hybrx.repository.HealthConsentRepository.class);
        service = new HealthWorkoutService(activities, load, users, events, consents);
    }

    @Test
    void mapsTheStravaEquivalentSummaryAndNormalizesRunningCadence() {
        var upload = upload(List.of(workout("apple-1", NOW.minusSeconds(3600), NOW)));

        assertThat(service.save(USER, upload, window())).isEqualTo(1);

        var captured = ArgumentCaptor.forClass(NewActivity.class);
        verify(activities).createKnownNewWithResult(eq(USER), captured.capture(), eq("Morning Run"));
        verify(activities).lockSource(USER, "HEALTHKIT");
        verify(events).publishEvent(new ActivityImportedEvent(USER, ACTIVITY));
        NewActivity activity = captured.getValue();
        assertThat(activity.sportType()).isEqualTo("RUNNING");
        assertThat(activity.durationSeconds()).isEqualTo(3600);
        assertThat(activity.movingTimeSeconds()).isEqualTo(3500);
        assertThat(activity.distanceMeters()).isEqualTo(10_000d);
        assertThat(activity.avgPaceSecondsPerKm()).isEqualTo(350d);
        assertThat(activity.avgCadence()).isEqualTo(88);
        assertThat(activity.avgPowerWatts()).isEqualTo(245);
        assertThat(activity.maxPowerWatts()).isEqualTo(510);
        assertThat(activity.trainingLoad()).isEqualTo(42d);
        assertThat(activity.source()).isEqualTo("HEALTHKIT");
    }

    /**
     * Le calorie del telefono sono attive, e si salvano totali.
     *
     * <p>Scan S-070. Health Connect manda {@code ActiveCaloriesBurnedRecord}, HealthKit il
     * {@code totalEnergyBurned} di un allenamento, che per Apple e' energia attiva. La colonna invece
     * vuol dire TOTALE - attive piu' il riposo dei minuti, come un orologio - e il monitor ne toglie il
     * riposo: 620 attive salvate cosi' com'erano diventavano circa 530 nel conto del giorno.
     */
    @Test
    void thePhonesActiveCaloriesAreStoredAsTotal() {
        service.save(USER, upload(List.of(workout("kcal", NOW.minusSeconds(3600), NOW))), window());

        var captured = ArgumentCaptor.forClass(NewActivity.class);
        verify(activities).createKnownNewWithResult(eq(USER), captured.capture(), any());
        assertThat(captured.getValue().calories())
                .isEqualTo(RestingMetabolism.totalKcal(620, 3600, profile()))
                .isGreaterThan(620);
    }

    /**
     * Scan S-065: uno yoga di mezz'ora con dieci metri registrati dava un passo di 180.000 s/km, oltre
     * la colonna {@code NUMERIC(6,1)}: l'inserimento falliva e con lui tutto il lotto, a ogni
     * sincronizzazione. E il dislivello accettato arrivava fino a 100.000, che la colonna non tiene.
     */
    @Test
    void aDistanceByAccidentIsNotAPace() {
        var yoga = new HealthWorkoutUpload.Workout("yoga-1", "Yoga",
                NOW.minusSeconds(1800), NOW, "YOGA", null, 10d, null, null,
                null, null, null, 100_000d, 120);

        service.save(USER, upload(List.of(yoga)), window());

        var captured = ArgumentCaptor.forClass(NewActivity.class);
        verify(activities).createKnownNewWithResult(eq(USER), captured.capture(), any());
        assertThat(captured.getValue().avgPaceSecondsPerKm()).isNull();
        assertThat(captured.getValue().elevationGainMeters()).isNull();
    }

    @Test
    void replayDoesNotPublishAnotherBusinessEventButMergePublishesAChange() {
        when(activities.alreadyObserved(eq(USER), eq("HEALTHKIT"), any()))
                .thenReturn(java.util.Map.of("replay", known()), java.util.Map.of());
        service.save(USER, upload(List.of(workout("replay", NOW.minusSeconds(3600), NOW))), window());
        verify(events, org.mockito.Mockito.never()).publishEvent(any());
        verify(activities, org.mockito.Mockito.never())
                .createKnownNewWithResult(any(), any(NewActivity.class), any());

        when(activities.createKnownNewWithResult(eq(USER), any(NewActivity.class), any()))
                .thenReturn(new WriteResult(ACTIVITY, WriteDisposition.MERGED));
        service.save(USER, upload(List.of(workout("merged", NOW.minusSeconds(3600), NOW))), window());
        verify(events).publishEvent(new ActivityChangedEvent(USER, ACTIVITY));
    }

    /**
     * Un allenamento gia' arrivato che torna con valori nuovi li porta sull'allenamento, e lo dice a
     * chi ne tiene i conti: *«quando ci sono o si ricevono dopo si fa il solito merge dei dati»*.
     */
    @Test
    void aKnownWorkoutWithNewValuesFillsItsGapsAndAnnouncesTheChange() {
        when(activities.alreadyObserved(eq(USER), eq("HEALTHKIT"), any()))
                .thenReturn(java.util.Map.of("late-power", known()));
        when(activities.fillGaps(eq(USER), eq(known()), any(NewActivity.class))).thenReturn(true);

        service.save(USER, upload(List.of(workout("late-power", NOW.minusSeconds(3600), NOW))), window());

        var captured = ArgumentCaptor.forClass(NewActivity.class);
        verify(activities).fillGaps(eq(USER), eq(known()), captured.capture());
        assertThat(captured.getValue().avgPowerWatts()).isEqualTo(245);
        assertThat(captured.getValue().avgCadence()).as("per gamba, come ogni cadenza di corsa").isEqualTo(88);
        verify(events).publishEvent(new ActivityChangedEvent(USER, ACTIVITY));
        verify(activities, org.mockito.Mockito.never())
                .createKnownNewWithResult(any(), any(NewActivity.class), any());
    }

    /** La stessa corsa com'era arrivata la prima volta: senza potenza e senza cadenza. */
    private static app.hybrx.repository.ActivitySourceRepository.Observed known() {
        return new app.hybrx.repository.ActivitySourceRepository.Observed(ACTIVITY,
                new NewActivity(NOW.minusSeconds(3600), "RUNNING", 3600, 3500, 10_000d, 145, 171,
                        350d, null, null, null, 52d, 700, 42d, "late-power", "HEALTHKIT"));
    }

    @Test
    void rejectsDuplicatesOutsideWindowsAndContradictoryMovingTime() {
        var first = workout("same", NOW.minusSeconds(3600), NOW);
        assertThatThrownBy(() -> service.save(USER, upload(List.of(first, first)), window()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.save(USER,
                upload(List.of(workout("old", NOW.minusSeconds(31 * 86400L), NOW))), window()))
                .isInstanceOf(IllegalArgumentException.class);
        var impossible = new HealthWorkoutUpload.Workout("bad", null,
                NOW.minusSeconds(60), NOW, "RUNNING", 61, null, null, null,
                null, null, null, null, null);
        assertThatThrownBy(() -> service.save(USER, upload(List.of(impossible)), window()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /**
     * La cancellazione nomina i due provider del telefono, e nessun altro.
     *
     * <p>Prima il provider arrivava dall'URL e il metodo rifiutava qualunque altra stringa. Adesso
     * non c'e' piu' un parametro da rifiutare - il comando e' uno solo perche' lo e' anche la
     * lettura - quindi la garanzia da verificare e' cambiata: che tocchi tutte e due le sorgenti
     * del telefono (senza, chi cambia telefono si porta dietro le importazioni del precedente) e
     * che non tocchi Strava o i file FIT, che non sono roba sua.
     */
    @Test
    void deletionCoversBothPhoneProvidersAndNothingElse() {
        service.deleteAll(USER);

        verify(activities).deleteAllFromSource(USER, "HEALTHKIT");
        verify(activities).deleteAllFromSource(USER, "HEALTH_CONNECT");
        verify(activities, org.mockito.Mockito.never())
                .deleteAllFromSource(org.mockito.ArgumentMatchers.eq(USER),
                        org.mockito.ArgumentMatchers.argThat(provider ->
                                !"HEALTHKIT".equals(provider) && !"HEALTH_CONNECT".equals(provider)));
    }

    /**
     * Passati vuol dire finiti.
     *
     * <p><i>"Devo prendere tutti gli allenamenti passati, ovviamente finiti. Quelli in corso
     * verranno presi dopo."</i> Un allenamento ancora in corso importato adesso entrerebbe con
     * durata e distanza di metà lavoro, e quella metà andrebbe poi corretta; alla lettura
     * successiva arriva intero. Il limite superiore sull'inizio è scritto per esteso perché la
     * regola si legga tutta qui, invece di dipendere dal fatto che una fine passata implichi un
     * inizio passato.
     */
    @Test
    @DisplayName("finito dentro la finestra entra; ancora in corso no, e nemmeno domani")
    void onlyFinishedWorkoutsAreImported() {
        // Abbastanza lungo da reggere i 3500 secondi di movimento che il fixture mette in ogni riga.
        var done = workout("finito", NOW.minusSeconds(5400), NOW.minusSeconds(600));
        assertThat(service.save(USER, upload(List.of(done)), window())).isEqualTo(1);
        verify(activities).createKnownNewWithResult(eq(USER), any(NewActivity.class), any());

        var running = workout("in-corso", NOW.minusSeconds(3600), NOW.plusSeconds(900));
        assertThatThrownBy(() -> service.save(USER, upload(List.of(running)), window()))
                .isInstanceOf(IllegalArgumentException.class);

        var tomorrow = workout("domani", NOW.plusSeconds(600), NOW.plusSeconds(5100));
        assertThatThrownBy(() -> service.save(USER, upload(List.of(tomorrow)), window()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private HealthWorkoutUpload upload(List<HealthWorkoutUpload.Workout> workouts) {
        return new HealthWorkoutUpload("ticket", true, "HEALTHKIT", workouts);
    }

    private HealthWorkoutWindow window() {
        return new HealthWorkoutWindow(NOW.minusSeconds(30 * 86400L), NOW);
    }

    private HealthWorkoutUpload.Workout workout(String id, Instant start, Instant end) {
        return new HealthWorkoutUpload.Workout(id, "Morning Run",
                start, end, "RUNNING", 3500, 10_000d, 145, 171,
                245, 510, 176d, 52d, 620);
    }

    private AthleteProfile profile() {
        return new AthleteProfile("Athlete", "a@b.c", LocalDate.of(1990, 5, 1),
                new BigDecimal("80"), new BigDecimal("180"), (short) 190,
                SupportedLanguage.ENGLISH, Theme.DARK, Accent.PINK,
                Sex.MALE, Lifestyle.ACTIVE, null, null, null, null, null, false);
    }
}
