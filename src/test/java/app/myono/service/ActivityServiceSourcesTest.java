package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.myono.dto.NewActivity;
import app.myono.event.ActivityChangedEvent;
import app.myono.event.ActivityRemovedEvent;
import app.myono.event.ActivitySportChanged;
import app.myono.model.Activity;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.ActivitySourceRepository;
import app.myono.repository.ActivitySourceRepository.StoredSource;
import app.myono.service.ActivityService.WriteDisposition;
import app.myono.util.IdGenerator;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/** The provider lifecycle must not depend on which source happened to arrive first. */
class ActivityServiceSourcesTest {

    private static final UUID USER = UUID.randomUUID();
    private static final UUID ACTIVITY = UUID.randomUUID();
    private static final Instant START = Instant.parse("2026-09-14T07:00:00Z");

    private ActivityRepository activities;
    private ActivitySourceRepository sources;
    private DuplicateWorkoutMerge merge;
    private ApplicationEventPublisher events;
    private app.myono.repository.ActivityLapRepository laps;
    private ActivityService service;

    @BeforeEach
    void setUp() {
        activities = mock(ActivityRepository.class);
        sources = mock(ActivitySourceRepository.class);
        merge = mock(DuplicateWorkoutMerge.class);
        events = mock(ApplicationEventPublisher.class);
        laps = mock(app.myono.repository.ActivityLapRepository.class);
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenReturn(ACTIVITY);
        service = new ActivityService(activities, sources, ids, merge, events,
                mock(app.myono.repository.WorkoutSessionRepository.class), new TrainingLoadCalculator(), null,
                laps);
    }

    /**
     * A source's workouts go a thousand at a time: each id is a bind parameter, a statement takes at
     * most 65,535, and an outside source has no ceiling on a history (giro 6).
     */
    @Test
    @DisplayName("a long history is removed in slices a statement can carry")
    void aLongHistoryGoesInSlices() {
        List<UUID> history = java.util.stream.Stream.generate(UUID::randomUUID).limit(2_500).toList();
        when(sources.deleteProvider(USER, "WATCH")).thenReturn(history);
        when(sources.unobserved(USER, history)).thenReturn(history);

        assertThat(service.deleteAllFromSource(USER, "WATCH")).isEqualTo(2_500);

        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<java.util.Collection<UUID>> slices =
                org.mockito.ArgumentCaptor.forClass(java.util.Collection.class);
        verify(activities, org.mockito.Mockito.atLeastOnce()).deleteOwned(any(), slices.capture());
        assertThat(slices.getAllValues()).allSatisfy(slice -> assertThat(slice).hasSizeLessThanOrEqualTo(1_000));
        assertThat(slices.getAllValues().stream().mapToInt(java.util.Collection::size).sum()).isEqualTo(2_500);
    }

    /**
     * Una seconda app dello stesso telefono: il merge la riunisce senza un'osservazione, e il
     * servizio non ne scrive una (violerebbe l'indice di V89). Rimandata uguale e' REPLAYED, cioe'
     * nessun evento; con qualcosa di nuovo e' MERGED.
     */
    @Test
    @DisplayName("una seconda app del telefono non scrive un'osservazione, e uguale e' un rinvio")
    void aSecondPhoneAppWritesNoObservation() {
        NewActivity second = workout("HEALTH_CONNECT", "hc-2", 8_000.0);
        when(merge.merge(USER, second, "Corsa")).thenReturn(new DuplicateWorkoutMerge.Merged(ACTIVITY, false, false));

        var written = service.createKnownNewWithResult(USER, second, "Corsa");

        assertThat(written.activityId()).isEqualTo(ACTIVITY);
        assertThat(written.disposition()).isEqualTo(WriteDisposition.REPLAYED);
        verify(sources, never()).record(any(), any(), any(), any());
        verify(sources, never()).record(any(), any(), any());

        when(merge.merge(USER, second, "Corsa")).thenReturn(new DuplicateWorkoutMerge.Merged(ACTIVITY, false, true));
        assertThat(service.createKnownNewWithResult(USER, second, "Corsa").disposition())
                .isEqualTo(WriteDisposition.MERGED);
        verify(sources, never()).record(any(), any(), any(), any());
    }

    /**
     * I lap hanno la loro fonte (V121): togliere il telefono, o un'attività dell'orologio, toglie i lap
     * che quella fonte ha portato anche da un allenamento che resta.
     */
    @Test
    @DisplayName("togliere una fonte toglie anche i lap che ha portato")
    void removingASourceRemovesItsLaps() {
        when(sources.deleteProvider(USER, "HEALTH_CONNECT")).thenReturn(List.of());
        when(sources.unobserved(USER, List.of())).thenReturn(List.of());
        service.deleteAllFromSource(USER, "HEALTH_CONNECT");
        verify(laps).deleteFrom(USER, "HEALTH_CONNECT");

        when(sources.deleteOne(USER, "WATCH", "991")).thenReturn(Optional.of(ACTIVITY));
        service.deleteFromSource(USER, "WATCH", "991");
        verify(laps).deleteFrom(USER, ACTIVITY, "WATCH");
    }

    @Test
    @DisplayName("a repeated provider id returns the same activity without another merge")
    void providerIdIsIdempotentAcrossCanonicalSources() {
        NewActivity input = workout("WATCH", "991", 8_000.0);
        when(sources.findActivityId(USER, "WATCH", "991")).thenReturn(Optional.of(ACTIVITY));

        var result = service.createWithResult(USER, input, null);
        assertThat(result.activityId()).isEqualTo(ACTIVITY);
        assertThat(result.disposition()).isEqualTo(WriteDisposition.REPLAYED);

        verifyNoInteractions(merge);
        verifyNoInteractions(activities);
        verify(sources, never()).record(any(), any(), any());
    }

    @Test
    @DisplayName("a new canonical activity and its source observation commit together")
    void aNewActivityRecordsItsObservation() {
        NewActivity input = workout("HEALTHKIT", "apple-1", 5_000.0);
        when(sources.findActivityId(USER, "HEALTHKIT", "apple-1")).thenReturn(Optional.empty());

        var result = service.createWithResult(USER, input, null);
        assertThat(result.activityId()).isEqualTo(ACTIVITY);
        assertThat(result.disposition()).isEqualTo(WriteDisposition.CREATED);

        verify(activities).saveAndFlush(any(Activity.class));
        verify(sources).record(USER, ACTIVITY, input, null);
    }

    @Test
    @DisplayName("removing one provider rebuilds rather than deleting a shared workout")
    void removingOneProviderKeepsTheOthers() {
        Activity canonical = canonical("WATCH", "991");
        NewActivity healthKit = workout("HEALTHKIT", "apple-1", 8_050.0);
        StoredSource remaining = new StoredSource(healthKit, null);
        when(sources.deleteOne(USER, "WATCH", "991")).thenReturn(Optional.of(ACTIVITY));
        when(activities.findByIdAndUserId(ACTIVITY, USER)).thenReturn(Optional.of(canonical));
        when(sources.findForActivity(USER, ACTIVITY)).thenReturn(List.of(remaining));

        assertThat(service.deleteFromSource(USER, "WATCH", "991")).isTrue();

        assertThat(canonical.getSource()).isEqualTo("HEALTHKIT");
        assertThat(canonical.getExternalId()).isEqualTo("apple-1");
        assertThat(canonical.getDistanceMeters()).isEqualByComparingTo("8050.0");
        verify(activities).save(canonical);
        verify(events).publishEvent(new ActivityChangedEvent(USER, ACTIVITY));
        verify(events, never()).publishEvent(new ActivityRemovedEvent(USER, ACTIVITY));
    }

    /**
     * <b>Un nome vuoto, o di soli spazi, diventa null</b> (verifica del server, B2): la sorgente rimasta
     * portava il suo titolo così com'era scritto - una fonte esterna può mandare un nome vuoto - e la pagina
     * dell'attività, che ripiega sulla disciplina solo per un titolo null, aveva un titolo vuoto. Il vuoto
     * diventa null dove ogni titolo di un'attività passa, {@code cleanTitle}, come per un import.
     */
    @Test
    @DisplayName("a blank title of the remaining provider becomes no title, not an empty one")
    void aBlankTitleBecomesNull() {
        for (String blank : new String[] {"", "   ", "\t\n"}) {
            Activity canonical = canonical("WATCH", "991");
            canonical.setTitle("Corsa facile");
            when(sources.deleteOne(USER, "WATCH", "991")).thenReturn(Optional.of(ACTIVITY));
            when(activities.findByIdAndUserId(ACTIVITY, USER)).thenReturn(Optional.of(canonical));
            when(sources.findForActivity(USER, ACTIVITY))
                    .thenReturn(List.of(new StoredSource(workout("HEALTHKIT", "apple-1", 8_050.0), blank)));

            service.deleteFromSource(USER, "WATCH", "991");

            assertThat(canonical.getTitle()).as("«%s»", blank).isNull();
        }
        Activity named = canonical("WATCH", "991");
        when(activities.findByIdAndUserId(ACTIVITY, USER)).thenReturn(Optional.of(named));
        when(sources.findForActivity(USER, ACTIVITY))
                .thenReturn(List.of(new StoredSource(workout("HEALTHKIT", "apple-1", 8_050.0), "  Lungo  ")));
        service.deleteFromSource(USER, "WATCH", "991");
        assertThat(named.getTitle()).as("un nome vero resta, pulito").isEqualTo("Lungo");
    }

    /**
     * La ricostruzione segue la stessa regola della fusione (10/10): una scheda Hyrox che resta tiene il suo sport, il suo
     * nome e i suoi metri anche quando l'identità passa al telefono, che aveva registrato l'orologio come palestra. Prima
     * togliere l'orologio ridava all'Hyrox lo sport del telefono.
     */
    @Test
    @DisplayName("togliere una fonte da un Hyrox unito all'orologio lascia lo sport e il nome della scheda")
    void aRebuiltHyroxKeepsTheSchedasSport() {
        Activity canonical = canonical("WATCH", "991");
        canonical.setSportType(SportType.HYROX.id());
        NewActivity phone = new NewActivity(START, SportType.STRENGTH.id(), 4_500, 4_500, 9_400.0,
                152, 181, null, null, null, null, null, 760, 130.0, "android-1", "HEALTH_CONNECT");
        NewActivity scheda = new NewActivity(START.plusSeconds(600), SportType.HYROX.id(), 3_600, 3_600, 8_000.0,
                null, null, 450.0, null, null, null, null, 520, 95.0, "session-1", Activity.SOURCE_IN_APP);
        when(sources.deleteOne(USER, "WATCH", "991")).thenReturn(Optional.of(ACTIVITY));
        when(activities.findByIdAndUserId(ACTIVITY, USER)).thenReturn(Optional.of(canonical));
        when(sources.findForActivity(USER, ACTIVITY))
                .thenReturn(List.of(new StoredSource(phone, "Forza"), new StoredSource(scheda, "Hyrox simulazione")));

        service.deleteFromSource(USER, "WATCH", "991");

        assertThat(canonical.getSource()).as("l'identità passa al telefono").isEqualTo("HEALTH_CONNECT");
        assertThat(canonical.getSportType()).isEqualTo(SportType.HYROX.id());
        assertThat(canonical.getTitle()).isEqualTo("Hyrox simulazione");
        assertThat(canonical.getDistanceMeters()).as("i metri della scheda, non dell'orologio").isEqualByComparingTo("8000");
        assertThat(canonical.getDurationSeconds()).as("una seduta a blocchi lascia la durata all'orologio").isEqualTo(4_500);
        assertThat(canonical.getAvgHr()).isEqualTo((short) 152);
        verify(events, never()).publishEvent(new ActivitySportChanged(USER, ACTIVITY));
    }

    /** Cancellata la scheda, l'allenamento torna dell'orologio: con il suo sport, e la seduta in programma si rifa'. */
    @Test
    @DisplayName("cancellata la scheda, l'allenamento riprende lo sport dell'orologio e lo annuncia")
    void withoutTheSchedaTheWatchsSportComesBack() {
        Activity canonical = canonical(Activity.SOURCE_IN_APP, "session-1");
        canonical.setSportType(SportType.HYROX.id());
        NewActivity phone = new NewActivity(START, SportType.STRENGTH.id(), 4_500, 4_500, null,
                152, 181, null, null, null, null, null, 760, 130.0, "android-1", "HEALTH_CONNECT");
        when(sources.deleteOne(USER, Activity.SOURCE_IN_APP, "session-1")).thenReturn(Optional.of(ACTIVITY));
        when(activities.findByIdAndUserId(ACTIVITY, USER)).thenReturn(Optional.of(canonical));
        when(sources.findForActivity(USER, ACTIVITY)).thenReturn(List.of(new StoredSource(phone, null)));

        service.deleteFromSource(USER, Activity.SOURCE_IN_APP, "session-1");

        assertThat(canonical.getSportType()).isEqualTo(SportType.STRENGTH.id());
        verify(events).publishEvent(new ActivitySportChanged(USER, ACTIVITY));
    }

    @Test
    @DisplayName("una scheda che cambia lo sport dell'orologio arrivato prima lo annuncia")
    void aSchedaThatChangesTheSportAnnouncesIt() {
        NewActivity scheda = new NewActivity(START, SportType.HYROX.id(), 3_600, 3_600, 8_000.0,
                null, null, null, null, null, null, null, 520, 95.0, "session-1", Activity.SOURCE_IN_APP);
        when(merge.merge(USER, scheda, "Hyrox")).thenReturn(new DuplicateWorkoutMerge.Merged(ACTIVITY, true, true, true));

        assertThat(service.createKnownNewWithResult(USER, scheda, "Hyrox").disposition())
                .isEqualTo(WriteDisposition.MERGED);
        verify(events).publishEvent(new ActivitySportChanged(USER, ACTIVITY));

        when(merge.merge(USER, scheda, "Hyrox")).thenReturn(new DuplicateWorkoutMerge.Merged(ACTIVITY, true, true, false));
        org.mockito.Mockito.clearInvocations(events);
        service.createKnownNewWithResult(USER, scheda, "Hyrox");
        verify(events, never()).publishEvent(new ActivitySportChanged(USER, ACTIVITY));
    }

    @Test
    @DisplayName("removing the last provider removes the canonical workout")
    void removingLastProviderDeletesTheWorkout() {
        Activity canonical = canonical("HEALTH_CONNECT", "android-1");
        when(sources.deleteOne(USER, "HEALTH_CONNECT", "android-1"))
                .thenReturn(Optional.of(ACTIVITY));
        when(activities.findByIdAndUserId(ACTIVITY, USER)).thenReturn(Optional.of(canonical));
        when(sources.findForActivity(USER, ACTIVITY)).thenReturn(List.of());

        assertThat(service.deleteFromSource(USER, "HEALTH_CONNECT", "android-1")).isTrue();

        verify(activities).deleteByIdAndUserId(ACTIVITY, USER);
        verify(events).publishEvent(new ActivityRemovedEvent(USER, ACTIVITY));
    }

    @Test
    @DisplayName("a direct legacy source deletion still announces the removed activity")
    void legacySourceDeletionPublishesTheRemoval() {
        Activity canonical = canonical("IN_APP", "session-1");
        when(sources.deleteOne(USER, "IN_APP", "session-1")).thenReturn(Optional.empty());
        when(activities.findByUserIdAndSourceAndExternalId(USER, "IN_APP", "session-1"))
                .thenReturn(Optional.of(canonical));
        when(activities.deleteByUserIdAndSourceAndExternalId(USER, "IN_APP", "session-1"))
                .thenReturn(1L);

        assertThat(service.deleteFromSource(USER, "IN_APP", "session-1")).isTrue();

        verify(events).publishEvent(new ActivityRemovedEvent(USER, ACTIVITY));
    }

    @Test
    @DisplayName("moving a source updates its observation and its canonical identity")
    void movingTheCanonicalSourceKeepsBothLayersAligned() {
        Instant moved = START.minusSeconds(86_400);
        Activity canonical = canonical("IN_APP", "session-1");
        when(sources.findActivityId(USER, "IN_APP", "session-1"))
                .thenReturn(Optional.of(ACTIVITY));
        when(sources.updateStartTime(USER, "IN_APP", "session-1", moved)).thenReturn(true);
        when(activities.findByIdAndUserId(ACTIVITY, USER)).thenReturn(Optional.of(canonical));

        assertThat(service.moveFromSource(USER, "IN_APP", "session-1", moved)).isTrue();

        assertThat(canonical.getStartTime()).isEqualTo(moved);
        verify(activities).save(canonical);
        verify(events).publishEvent(new ActivityChangedEvent(USER, ACTIVITY));
    }

    @Test
    @DisplayName("moving a secondary source does not rewrite the canonical provider timestamp")
    void movingASecondarySourceOnlyUpdatesItsObservation() {
        Instant moved = START.minusSeconds(86_400);
        Activity canonical = canonical("WATCH", "991");
        when(sources.findActivityId(USER, "IN_APP", "session-1"))
                .thenReturn(Optional.of(ACTIVITY));
        when(sources.updateStartTime(USER, "IN_APP", "session-1", moved)).thenReturn(true);
        when(activities.findByIdAndUserId(ACTIVITY, USER)).thenReturn(Optional.of(canonical));

        assertThat(service.moveFromSource(USER, "IN_APP", "session-1", moved)).isTrue();

        assertThat(canonical.getStartTime()).isEqualTo(START);
        verify(activities, never()).save(canonical);
        verify(events, never()).publishEvent(new ActivityChangedEvent(USER, ACTIVITY));
    }

    private static Activity canonical(String provider, String externalId) {
        Activity activity = new Activity(ACTIVITY, USER, START, SportType.RUNNING.id());
        activity.setSource(provider);
        activity.setExternalId(externalId);
        return activity;
    }

    /**
     * <b>Le calorie dell'orologio non sono una stima</b> (revisione del 15/11): una registrazione dal vivo a cui si è unito
     * il Garmin resta una riga {@code IN_APP}, e «Cosa hai fatto» diceva «Calorie (stima)» sulle calorie che l'orologio
     * aveva misurato. Misurate o no lo dice l'osservazione di un dispositivo ({@link ActivityService#measuredBySomething}),
     * non la fonte della riga.
     */
    @Test
    @DisplayName("le calorie di una riga fatta qui a cui si è unito un orologio sono misurate; senza orologio, stimate")
    void theCaloriesOfAWatchAreMeasuredEvenOnARowMadeHere() {
        Activity live = new Activity(ACTIVITY, USER, START, SportType.OTHER.id());
        live.setSource(Activity.SOURCE_IN_APP);
        live.setCalories(640);
        when(activities.findByIdAndUserId(ACTIVITY, USER)).thenReturn(Optional.of(live));
        when(sources.findForActivity(USER, ACTIVITY)).thenReturn(List.of(
                new StoredSource(workout(Activity.SOURCE_IN_APP, ACTIVITY.toString(), 25_000.0), "Motocross"),
                new StoredSource(workout("GARMIN", "garmin-1", 25_000.0), null)));
        assertThat(service.caloriesOf(USER, ACTIVITY)).contains(new ActivityService.Spent(640, true));

        when(sources.findForActivity(USER, ACTIVITY)).thenReturn(List.of(
                new StoredSource(workout(Activity.SOURCE_IN_APP, ACTIVITY.toString(), 25_000.0), "Motocross")));
        assertThat(service.caloriesOf(USER, ACTIVITY)).contains(new ActivityService.Spent(640, false));

        // Revisione indipendente del 27/11: un orologio unito senza calorie lascia la nostra stima, e la giornata la dice
        // stima (ActivityQueryRepository.DEVICE_KCAL); la pagina la diceva misurata.
        NewActivity silent = workout("GARMIN", "garmin-2", 25_000.0);
        NewActivity withoutCalories = new NewActivity(silent.startTime(), silent.sportType(), silent.durationSeconds(),
                silent.movingTimeSeconds(), silent.distanceMeters(), silent.avgHeartRate(), silent.maxHeartRate(),
                silent.avgPaceSecondsPerKm(), silent.avgPowerWatts(), silent.maxPowerWatts(),
                silent.avgCadence(), silent.elevationGainMeters(), null, silent.trainingLoad(),
                silent.externalId(), silent.source());
        when(sources.findForActivity(USER, ACTIVITY)).thenReturn(List.of(
                new StoredSource(workout(Activity.SOURCE_IN_APP, ACTIVITY.toString(), 25_000.0), "Motocross"),
                new StoredSource(withoutCalories, null)));
        assertThat(service.caloriesOf(USER, ACTIVITY)).as("un orologio senza calorie: la stima resta nostra")
                .contains(new ActivityService.Spent(640, false));
    }

    private static NewActivity workout(String provider, String externalId, double distance) {
        return new NewActivity(START, SportType.RUNNING.id(), 2_700, 2_650, distance,
                145, 171, 331.3, 245, 510, 88, 52.0, 620, 76.0,
                externalId, provider);
    }
}
