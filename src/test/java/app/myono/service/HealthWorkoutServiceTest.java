package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.myono.dto.AthleteProfile;
import app.myono.dto.HealthWorkoutUpload;
import app.myono.dto.HealthWorkoutWindow;
import app.myono.dto.NewActivity;
import app.myono.event.ActivityChangedEvent;
import app.myono.event.ActivityImportedEvent;
import app.myono.service.ActivityService.WriteDisposition;
import app.myono.service.ActivityService.WriteResult;
import app.myono.model.Accent;
import app.myono.model.Lifestyle;
import app.myono.model.Sex;
import app.myono.model.SupportedLanguage;
import app.myono.model.Theme;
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
    private app.myono.repository.HealthConsentRepository consents;
    private app.myono.repository.ActivityLapRepository laps;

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
        consents = mock(app.myono.repository.HealthConsentRepository.class);
        // Il consenso c'e': dal taglio 9 (D6) e' il cancello di ogni caricamento, e queste prove guardano
        // cosa si scrive sotto un consenso dato.
        org.mockito.Mockito.when(consents.readUnderConsent(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(true);
        laps = mock(app.myono.repository.ActivityLapRepository.class);
        service = new HealthWorkoutService(activities, load, users, events, consents, laps);
    }

    @Test
    void mapsTheFullSummaryAndNormalizesRunningCadence() {
        var upload = upload(List.of(workout("apple-1", NOW.minusSeconds(3600), NOW)));

        assertThat(service.save(USER, upload, window()).received()).isEqualTo(1);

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
     * Le calorie del telefono arrivano gia' totali, e si salvano come arrivano.
     *
     * <p>Dal 20/10 il plugin manda il totale dell'allenamento (su iPhone le statistiche, attive piu' riposo; su Android
     * {@code TotalCaloriesBurnedRecord}), e il server ci aggiungeva ancora il riposo dei minuti, come quando arrivavano le
     * attive (scan S-070). Davide, 27/11, la palestra del Garmin: «415 calorie totali» in Garmin, «539 kcal, di cui 415
     * attive» in Myono.
     */
    @Test
    void thePhonesCaloriesAreAlreadyTotal() {
        service.save(USER, upload(List.of(workout("kcal", NOW.minusSeconds(3600), NOW))), window());

        var captured = ArgumentCaptor.forClass(NewActivity.class);
        verify(activities).createKnownNewWithResult(eq(USER), captured.capture(), any());
        assertThat(captured.getValue().calories()).isEqualTo(620);
    }

    /**
     * Scan S-065: uno yoga di mezz'ora con dieci metri registrati dava un passo di 180.000 s/km, oltre
     * la colonna {@code NUMERIC(6,1)}: l'inserimento falliva e con lui tutto il lotto, a ogni
     * sincronizzazione. E il dislivello accettato arrivava fino a 100.000, che la colonna non tiene.
     */
    /**
     * La riga del log dice quanto e' recente l'ultimo allenamento mandato (30/11): la corsa di Davide arrivata a Salute e
     * non alla Home, con tre invii accettati e niente che dicesse se c'era.
     */
    @Test
    void theLogSaysHowRecentTheNewestWorkoutIs() {
        var older = new HealthWorkoutUpload.Workout("old-1", null, NOW.minusSeconds(90_000), NOW.minusSeconds(86_400),
                "RUNNING", null, null, null, null, null, null, null, null, null, null);
        var newer = new HealthWorkoutUpload.Workout("new-1", null, NOW.minusSeconds(3_600), NOW.minusSeconds(1_200),
                "RUNNING", null, null, null, null, null, null, null, null, null, null);

        assertThat(HealthWorkoutService.newestEnd(List.of(older, newer), NOW)).isEqualTo("20 min ago");
        assertThat(HealthWorkoutService.newestEnd(List.of(), NOW)).isEqualTo("never");
    }

    @Test
    void aDistanceByAccidentIsNotAPace() {
        var yoga = new HealthWorkoutUpload.Workout("yoga-1", "Yoga",
                NOW.minusSeconds(1800), NOW, "YOGA", null, 10d, null, null,
                null, null, null, 100_000d, 120, null);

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
    private static app.myono.repository.ActivitySourceRepository.Observed known() {
        return new app.myono.repository.ActivitySourceRepository.Observed(ACTIVITY,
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
                null, null, null, null, null, null);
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
     * che non tocchi le altre fonti o i file FIT, che non sono roba sua.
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
        assertThat(service.save(USER, upload(List.of(done)), window()).received()).isEqualTo(1);
        verify(activities).createKnownNewWithResult(eq(USER), any(NewActivity.class), any());

        var running = workout("in-corso", NOW.minusSeconds(3600), NOW.plusSeconds(900));
        assertThatThrownBy(() -> service.save(USER, upload(List.of(running)), window()))
                .isInstanceOf(IllegalArgumentException.class);

        var tomorrow = workout("domani", NOW.plusSeconds(600), NOW.plusSeconds(5100));
        assertThatThrownBy(() -> service.save(USER, upload(List.of(tomorrow)), window()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---------- i lap ----------

    /**
     * Luca, 25/09: <i>«I lap servono assolutamente anche con healthkit e connect»</i>. Il telefono li
     * manda con l'allenamento, e arrivano alla sua tabella con la loro fonte, perché «cancella i dati
     * del telefono» deve poterli togliere.
     */
    @Test
    @DisplayName("i lap del telefono arrivano all'allenamento, con la loro fonte")
    void thePhonesLapsReachTheWorkout() {
        service.save(USER, upload(List.of(withLaps(workout("laps", NOW.minusSeconds(3600), NOW),
                new HealthWorkoutUpload.Lap(317.7, 1000d), new HealthWorkoutUpload.Lap(309.8, null)))),
                window());

        verify(laps).writeIfNone(USER, ACTIVITY, "HEALTHKIT", List.of(
                new app.myono.dto.ActivityLap(1, 317.7, 1000d), new app.myono.dto.ActivityLap(2, 309.8, null)));
    }

    /**
     * L'app nuova rilegge i trenta giorni: un allenamento arrivato prima, senza lap, li prende adesso.
     */
    @Test
    @DisplayName("un allenamento già arrivato prende i lap quando il telefono li manda")
    void aWorkoutAlreadyHereGetsItsLaps() {
        when(activities.alreadyObserved(eq(USER), eq("HEALTHKIT"), any()))
                .thenReturn(java.util.Map.of("late-power", known()));

        service.save(USER, upload(List.of(withLaps(workout("late-power", NOW.minusSeconds(3600), NOW),
                new HealthWorkoutUpload.Lap(600d, 2000d)))), window());

        verify(laps).writeIfNone(eq(USER), eq(ACTIVITY), eq("HEALTHKIT"), any());
    }

    /**
     * Vince la prima fonte, e il telefono rilegge ogni volta: chi ha già i suoi lap non si tocca, con
     * una query per sincronizzazione e non un lucchetto per allenamento.
     */
    @Test
    @DisplayName("un allenamento che ha già i suoi lap non si riscrive; senza lap non si chiede niente")
    void lapsAlreadyThereAreLeftAlone() {
        service.save(USER, upload(List.of(workout("no-laps", NOW.minusSeconds(3600), NOW))), window());
        verify(laps, org.mockito.Mockito.never()).withLaps(any(), any());

        when(laps.withLaps(eq(USER), any())).thenReturn(java.util.Set.of(ACTIVITY));
        service.save(USER, upload(List.of(withLaps(workout("again", NOW.minusSeconds(3600), NOW),
                new HealthWorkoutUpload.Lap(600d, 2000d)))), window());

        verify(laps, org.mockito.Mockito.never()).writeIfNone(any(), any(), any(), any());
    }

    /**
     * Al più {@link HealthWorkoutService#MOST_LAPS_PER_MONTH} giri per atleta e telefono in trenta giorni, contati dal
     * database (14/11): prima il tetto era solo per allenamento, cinquemila allenamenti per cinquecento giri. Oltre,
     * l'allenamento arriva senza i giri. La query vera la prova {@code TheCountsThatFillTheDiskIT}.
     */
    @Test
    @DisplayName("al tetto dei giri del mese l'allenamento arriva, e i suoi giri no")
    void pastTheMonthsLapsTheWorkoutComesWithoutThem() {
        when(laps.writtenSince(eq(USER), eq("HEALTHKIT"), any())).thenReturn((long) HealthWorkoutService.MOST_LAPS_PER_MONTH - 1);

        int saved = service.save(USER, upload(List.of(withLaps(workout("over", NOW.minusSeconds(3600), NOW),
                new HealthWorkoutUpload.Lap(600d, 2000d), new HealthWorkoutUpload.Lap(600d, 2000d)))), window()).received();

        assertThat(saved).as("l'allenamento c'e'").isEqualTo(1);
        verify(activities).createKnownNewWithResult(eq(USER), any(NewActivity.class), any());
        verify(laps, org.mockito.Mockito.never()).writeIfNone(any(), any(), any(), any());
    }

    @Test
    @DisplayName("sotto il tetto dei giri si scrivono come sempre")
    void underTheMonthsLapsTheyAreWritten() {
        when(laps.writtenSince(eq(USER), eq("HEALTHKIT"), any())).thenReturn((long) HealthWorkoutService.MOST_LAPS_PER_MONTH - 2);

        service.save(USER, upload(List.of(withLaps(workout("under", NOW.minusSeconds(3600), NOW),
                new HealthWorkoutUpload.Lap(600d, 2000d), new HealthWorkoutUpload.Lap(600d, 2000d)))), window());

        verify(laps).writeIfNone(eq(USER), eq(ACTIVITY), eq("HEALTHKIT"), any());
    }

    @Test
    @DisplayName("lap più lunghi dell'allenamento sono una contraddizione")
    void lapsLongerThanTheWorkoutAreRefused() {
        var twice = withLaps(workout("twice", NOW.minusSeconds(3600), NOW),
                new HealthWorkoutUpload.Lap(2000d, null), new HealthWorkoutUpload.Lap(2000d, null));

        assertThatThrownBy(() -> service.save(USER, upload(List.of(twice)), window()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /**
     * La marca dell'app che ha registrato l'allenamento (05/12, Luca: «Etichetta myono+salute o myono+garmin, myono+suunto
     * ecc») va sulla sua osservazione, per un lotto in una volta; un allenamento senza marca - un'app di prima, o un'app
     * che il telefono non conosce - non toglie quella scritta prima.
     */
    @Test
    @DisplayName("la marca di ogni allenamento va sulla sua osservazione, e senza marca non si toglie niente")
    void theBrandOfEachWorkoutIsWritten() {
        var garmin = withBrand(workout("garmin-1", NOW.minusSeconds(7200), NOW.minusSeconds(3600)), "garmin");
        var unknown = workout("other-1", NOW.minusSeconds(3600), NOW);

        service.save(USER, upload(List.of(garmin, unknown)), window());

        verify(activities).writeBrands(USER, "HEALTHKIT", java.util.Map.of("garmin-1", "garmin"));
    }

    private static HealthWorkoutUpload.Workout withBrand(HealthWorkoutUpload.Workout w, String brand) {
        return new HealthWorkoutUpload.Workout(w.externalId(), w.title(), w.startTime(), w.endTime(),
                w.sportType(), w.movingTimeSeconds(), w.distanceMeters(), w.averageHeartRate(),
                w.maxHeartRate(), w.averagePowerWatts(), w.maxPowerWatts(), w.averageCadenceSpm(),
                w.elevationGainMeters(), w.calories(), w.laps(), brand);
    }

    private static HealthWorkoutUpload.Workout withLaps(HealthWorkoutUpload.Workout w,
            HealthWorkoutUpload.Lap... laps) {
        return new HealthWorkoutUpload.Workout(w.externalId(), w.title(), w.startTime(), w.endTime(),
                w.sportType(), w.movingTimeSeconds(), w.distanceMeters(), w.averageHeartRate(),
                w.maxHeartRate(), w.averagePowerWatts(), w.maxPowerWatts(), w.averageCadenceSpm(),
                w.elevationGainMeters(), w.calories(), List.of(laps));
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
                245, 510, 176d, 52d, 620, null);
    }

    private AthleteProfile profile() {
        return new AthleteProfile("Athlete", "a@b.c", LocalDate.of(1990, 5, 1),
                new BigDecimal("80"), new BigDecimal("180"), (short) 190,
                SupportedLanguage.ENGLISH, Theme.DARK, Accent.ATOMIC,
                Sex.MALE, Lifestyle.ACTIVE, null, null, null, null, null, false, app.myono.model.LookStyle.BENTO, false);
    }
}
