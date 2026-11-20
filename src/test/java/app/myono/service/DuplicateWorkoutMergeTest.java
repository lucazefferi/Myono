package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.NewActivity;
import app.myono.model.Activity;
import app.myono.model.SportType;
import app.myono.repository.ActivityRepository;
import app.myono.repository.ActivitySourceRepository;

/**
 * When two recordings are one workout, and — more importantly — when they are not.
 *
 * <p>The reported symptom was a gym session appearing twice, once from the application and once from
 * a watch. The cost was underneath it: the week's totals are {@code count(*)} and {@code sum(distance)}
 * over these rows, so a duplicate is two sessions and twice the distance in the figures the readiness
 * ring, the acute:chronic ratio and every coach prompt are built from.
 *
 * <p>A merge is destructive of information in one direction — two workouts collapsed into one cannot
 * be told apart afterwards — so the tests that matter most here are the ones about <em>refusing</em>
 * to merge.
 */
class DuplicateWorkoutMergeTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final Instant EIGHT_AM = Instant.parse("2026-08-04T08:00:00Z");
    private static final Instant SEVEN_AM = Instant.parse("2026-09-25T07:00:00Z");

    private ActivityRepository activities;
    private ActivitySourceRepository sources;
    private DuplicateWorkoutMerge merge;

    @BeforeEach
    void setUp() {
        activities = mock(ActivityRepository.class);
        sources = mock(ActivitySourceRepository.class);
        merge = new DuplicateWorkoutMerge(activities, sources);
    }

    // ---------- what is one workout ----------

    @Test
    @DisplayName("the same session from two sources becomes one row, not two")
    void twoRecordingsOfOneSession() {
        Activity fromTheApp = inApp(EIGHT_AM);
        onFile(fromTheApp);

        UUID survivor = merge.mergeInto(ATHLETE, providerGym(EIGHT_AM.plusSeconds(7 * 60)));

        assertThat(survivor)
                .as("the caller is handed the surviving row and stores nothing new")
                .isEqualTo(fromTheApp.getId());
        verify(activities).save(fromTheApp);
    }

    /**
     * The row that was here first survives, and that is not sentiment about age.
     *
     * <p>An in-app session's activity carries the workout session's id in {@code external_id}, and
     * that link is the only way the card finds the sets the athlete ticked off. Replacing the row
     * with the provider's copy would keep better numbers and silently lose the sets.
     */
    @Test
    @DisplayName("the row already on file survives, keeping its link to the tracked sets")
    void theExistingRowKeepsItsIdentity() {
        Activity fromTheApp = inApp(EIGHT_AM);
        onFile(fromTheApp);

        merge.mergeInto(ATHLETE, providerGym(EIGHT_AM));

        assertThat(fromTheApp.getSource()).isEqualTo(Activity.SOURCE_IN_APP);
        assertThat(fromTheApp.getExternalId())
                .as("the session id, which is how the sets are found")
                .isEqualTo("the-session-id");
        verify(sources).record(eq(ATHLETE), eq(fromTheApp.getId()), any(NewActivity.class));
    }

    @Test
    @DisplayName("what the newcomer measured fills what the survivor did not know")
    void theSurvivorLearnsFromTheNewcomer() {
        Activity fromTheApp = inApp(EIGHT_AM);
        fromTheApp.setCalories(300);
        onFile(fromTheApp);

        merge.mergeInto(ATHLETE, providerGym(EIGHT_AM));

        assertThat(fromTheApp.getAvgHr()).as("no heart rate in the app; the strap had one").isEqualTo((short) 132);
        assertThat(fromTheApp.getAvgPowerWatts()).isEqualTo((short) 210);
        assertThat(fromTheApp.getMaxPowerWatts()).isEqualTo((short) 480);
        assertThat(fromTheApp.getAvgCadence()).isEqualTo((short) 88);
        assertThat(fromTheApp.getCalories())
                .as("a measured figure replaces our own MET estimate, which is the point for a gym session")
                .isEqualTo(455);
    }

    /**
     * Il «+» di un allenamento (13/10, Luca: «carica file fit [...] associandoli a quell'allenamento»): un trail scritto a
     * mano alle 18:33 e il file del suo orologio, partito alle 17:43. Per orario non si trovano; scelto, il file si unisce
     * a lui, e i numeri dell'orologio prendono il posto di quelli scritti.
     */
    @Test
    @DisplayName("un file scelto dal + si unisce a quell'allenamento anche cinquanta minuti lontano")
    void aFileForTheChosenWorkout() {
        Instant typedAt = Instant.parse("2026-10-13T16:33:00Z");
        Activity written = manual(typedAt, 6000);
        written.setSportType(SportType.TRAIL.id());
        when(activities.findByIdAndUserId(written.getId(), ATHLETE)).thenReturn(java.util.Optional.of(written));
        NewActivity watch = device("fit_upload", SportType.TRAIL, typedAt.minusSeconds(50 * 60), 2029, 6120.0);

        assertThat(merge.mergeInto(ATHLETE, watch)).as("per orario non si trovano").isNull();
        DuplicateWorkoutMerge.Merged merged = merge.mergeOnto(ATHLETE, written.getId(), watch, null);

        assertThat(merged).isNotNull();
        assertThat(merged.activityId()).isEqualTo(written.getId());
        assertThat(written.getAvgHr()).as("il battito dell'orologio").isEqualTo((short) 150);
        assertThat(written.getDistanceMeters()).as("i metri dell'orologio vincono su quelli scritti")
                .isEqualByComparingTo("6120");
        assertThat(merge.mergeOnto(ATHLETE, UUID.randomUUID(), watch, null))
                .as("un allenamento che non c'e' (o di un altro) non si tocca").isNull();
    }

    // ---------- what is not one workout ----------

    /**
     * The assertion that keeps this class safe. A run and weights inside the same twenty minutes is a
     * normal morning, and collapsing them would delete a session from the athlete's week.
     */
    @Test
    @DisplayName("two different sports close together stay two workouts")
    void differentSportsAreNeverMerged() {
        onFile(inApp(EIGHT_AM));

        UUID survivor = merge.mergeInto(ATHLETE,
                new NewActivity(EIGHT_AM.plusSeconds(300), SportType.RUNNING.id(), 1800, 1800,
                        5000.0, 150, 170, 300.0, null, null, null, 40.0, 400, 60.0,
                        "watch-991", "watch"));

        assertThat(survivor).isNull();
        verify(activities, never()).save(any());
    }

    @Test
    @DisplayName("two workouts far enough apart stay two workouts")
    void aLaterSessionIsNotTheSameSession() {
        // Nothing inside the window, which is what the repository would return.
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(any(), any(), any())).thenReturn(List.of());

        assertThat(merge.mergeInto(ATHLETE, providerGym(EIGHT_AM.plusSeconds(3 * 3600)))).isNull();
    }

    /**
     * Fino al 20/11 due registrazioni della stessa fonte restavano due: la fonte le conosce separate. Luca, 20/11: <i>«Se
     * entrano stesse discipline con meno di 1 ora di differenza di orario tra loro deve unirle SEMPRE»</i>. Una riga sola,
     * senza un'osservazione per la seconda (una per fonte per allenamento, V89).
     */
    @Test
    @DisplayName("due palestre dalla stessa fonte a dieci minuti sono un allenamento solo")
    void theSameSourceWithinTheHourIsOne() {
        Activity earlierWatch = new Activity(UUID.randomUUID(), ATHLETE, EIGHT_AM,
                SportType.STRENGTH.id());
        earlierWatch.setSource("watch");
        earlierWatch.setExternalId("watch-990");
        onFile(earlierWatch);

        DuplicateWorkoutMerge.Merged merged = merge.merge(ATHLETE, providerGym(EIGHT_AM.plusSeconds(600)), null);

        assertThat(merged.activityId()).isEqualTo(earlierWatch.getId());
        assertThat(merged.observed()).as("una osservazione per fonte per allenamento").isFalse();
        verify(sources, never()).record(any(), any(), any());
    }

    @Test
    @DisplayName("an import with no start time is left alone rather than guessed at")
    void noStartTimeNoMerge() {
        assertThat(merge.mergeInto(ATHLETE,
                new NewActivity(null, SportType.STRENGTH.id(), 3600, null, null, null, null, null,
                        null, null, null, null, null, null, "watch-991", "watch")))
                .isNull();
        verify(activities, never())
                .findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(any(), any(), any());
    }


    // ---------- two workouts on one day are two workouts ----------

    /**
     * The rule that replaced the one this class tried first.
     *
     * <p>It briefly matched a hand-written entry on the <em>day</em> rather than the minute, because
     * such an entry is stamped when it was typed and can be hours from its own recording. That fixed
     * one case and broke a better one: <i>"più allenamenti dello stesso tipo in un giorno contano
     * come uno ma non devono fondersi"</i>. Two runs in a day are two runs and belong in the history
     * separately; the double count they used to cause is fixed in the counting instead, in
     * {@code WeekProgressRepository.since}, which counts days.
     */
    @Test
    @DisplayName("two runs on one day stay two rows, however they were recorded")
    void twoRunsOnOneDayAreNeverFolded() {
        onFile(manual(Instant.parse("2026-09-01T10:28:00Z"), 2_200));

        assertThat(merge.mergeInto(ATHLETE, watchRun(Instant.parse("2026-09-01T19:20:00Z"), 5_000)))
                .as("the evening run is a workout of its own and has to be stored")
                .isNull();
    }

    /** Dal 20/11 la distanza non veta più dentro l'ora: la stessa corsa dalla stessa fonte è una. */
    @Test
    @DisplayName("una distanza diversa non tiene due la stessa disciplina a un minuto")
    void aDifferentDistanceDoesNotKeepTheHourApart() {
        Activity first = watchRow(EIGHT_AM, 1_000);
        onFile(first);

        assertThat(merge.mergeInto(ATHLETE, watchRun(EIGHT_AM.plusSeconds(60), 10_000))).isEqualTo(first.getId());
    }

    /**
     * Measured beats estimated, and a typed row must not run that rule backwards.
     *
     * <p>The calories on a hand-written row are our own estimate from duration and body mass. The
     * ones on the row it merges into may be what a strap measured, and overwriting those with an
     * estimate is exactly the trade the merge exists to make in the other direction.
     */
    @Test
    @DisplayName("typed-in calories never overwrite a measurement")
    void anEstimateDoesNotOverwriteAMeasurement() {
        Activity recorded = watchRow(EIGHT_AM, 8_500);
        recorded.setCalories(612);
        onFile(recorded);

        merge.mergeInto(ATHLETE, typedIn(EIGHT_AM.plusSeconds(300), 8_000));

        assertThat(recorded.getCalories()).isEqualTo(612);
    }

    // ---------- one phone, many apps ----------

    /**
     * Luca, 25/09: <i>«se la persona che usa Health Connect o Health Kit collega più applicazioni a
     * scrivere su quel database condiviso, quali dati va a prendere? Va a prenderli tutti? Quindi poi
     * duplica gli allenamenti?»</i> Sì: Garmin Connect e l'app di un altro orologio scrivono la stessa corsa in
     * Health Connect, il telefono le consegna tutte e due, e la regola «la stessa fonte non è mai un
     * doppione» - giusta per una fonte esterna - ne faceva due allenamenti.
     */
    @Test
    @DisplayName("la stessa corsa scritta da due app in Health Connect e' un allenamento solo")
    void twoAppsInHealthConnectAreOneRun() {
        Activity garmin = phoneRun("HEALTH_CONNECT", "hc-garmin", SEVEN_AM, 2700, 8_000);
        onFile(garmin);

        UUID survivor = merge.mergeInto(ATHLETE,
                phoneSession("HEALTH_CONNECT", "hc-other-app", SEVEN_AM.plusSeconds(120), 2590, 7_950));

        assertThat(survivor).isEqualTo(garmin.getId());
        assertThat(garmin.getAvgPowerWatts()).as("la potenza che la prima non aveva").isEqualTo((short) 250);
    }

    @Test
    @DisplayName("e lo stesso per HealthKit")
    void twoAppsInHealthKitAreOneRun() {
        Activity watch = phoneRun("HEALTHKIT", "hk-watch", SEVEN_AM, 2700, 8_000);
        onFile(watch);

        assertThat(merge.mergeInto(ATHLETE,
                phoneSession("HEALTHKIT", "hk-other-app", SEVEN_AM.plusSeconds(120), 2590, 7_950)))
                .isEqualTo(watch.getId());
    }

    /**
     * Il caso vero di chi ha anche un orologio collegato: la sua corsa ha gia' l'osservazione di
     * Health Connect scritta da Garmin, e la seconda app di Health Connect trova quella corsa.
     */
    @Test
    @DisplayName("una seconda app del telefono trova anche la corsa dell'orologio che il telefono aveva gia' visto")
    void aSecondPhoneAppFindsTheWatchRunThePhoneAlreadySaw() {
        Activity fromTheWatch = watchRow(SEVEN_AM, 8_000);
        onFile(fromTheWatch);
        when(sources.existsProvider(ATHLETE, fromTheWatch.getId(), "HEALTH_CONNECT")).thenReturn(true);

        assertThat(merge.mergeInto(ATHLETE,
                phoneSession("HEALTH_CONNECT", "hc-second", SEVEN_AM.plusSeconds(60), 2650, 7_950)))
                .isEqualTo(fromTheWatch.getId());
    }

    /**
     * Fino al 20/11 il riscaldamento e la corsa dallo stesso telefono, a dodici minuti, restavano due: non si
     * sovrappongono. Dal 20/11 la stessa disciplina entro l'ora è una sola, sempre (Luca).
     */
    @Test
    @DisplayName("due corse dallo stesso telefono a dodici minuti sono una")
    void twoRunsFromOnePhoneWithinTheHourAreOne() {
        Activity warmUp = phoneRun("HEALTH_CONNECT", "hc-warmup", SEVEN_AM, 600, 2_000);
        onFile(warmUp);

        assertThat(merge.mergeInto(ATHLETE,
                phoneSession("HEALTH_CONNECT", "hc-run", SEVEN_AM.plusSeconds(12 * 60), 600, 2_000)))
                .isEqualTo(warmUp.getId());
    }

    /** Strettamente meno di un'ora: a un'ora esatta, o dopo, restano due (20/11). */
    @Test
    @DisplayName("la stessa disciplina a un'ora esatta resta due allenamenti")
    void anHourApartStaysTwo() {
        onFile(phoneRun("HEALTH_CONNECT", "hc-a", SEVEN_AM, 1200, 4_000));

        assertThat(merge.mergeInto(ATHLETE,
                phoneSession("HEALTH_CONNECT", "hc-b", SEVEN_AM.plusSeconds(3600), 1200, 4_000)))
                .isNull();
        assertThat(merge.mergeInto(ATHLETE,
                phoneSession("HEALTH_CONNECT", "hc-c", SEVEN_AM.plusSeconds(3599), 1200, 4_000)))
                .as("un secondo prima dell'ora").isNotNull();
    }

    /**
     * Una per fonte per allenamento: il database lo impone ({@code uq_activity_sources_activity_provider})
     * e cancellazione e ricostruzione ci si reggono. La seconda app non ha un'osservazione sua.
     */
    @Test
    @DisplayName("la seconda app non ha un'osservazione sua, e le calorie misurate restano quelle")
    void theSecondAppHasNoObservationOfItsOwn() {
        Activity garmin = phoneRun("HEALTH_CONNECT", "hc-garmin", SEVEN_AM, 2700, 8_000);
        onFile(garmin);

        DuplicateWorkoutMerge.Merged merged = merge.merge(ATHLETE,
                phoneSession("HEALTH_CONNECT", "hc-other-app", SEVEN_AM.plusSeconds(120), 2590, 7_950), null);

        assertThat(merged.observed()).isFalse();
        assertThat(merged.changed()).as("ha portato la potenza").isTrue();
        verify(sources, never()).record(any(), any(), any());
        verify(sources, never()).record(any(), any(), any(), any());
        verify(activities).save(garmin);
        assertThat(garmin.getCalories())
                .as("due misure non si danno il cambio: restano le prime")
                .isEqualTo(600);
    }

    /** Il telefono rilegge trenta giorni a ogni sincronizzazione: la seconda app torna ogni volta. */
    @Test
    @DisplayName("la seconda app rimandata uguale non scrive niente")
    void theSecondAppSentAgainWritesNothing() {
        Activity garmin = phoneRun("HEALTH_CONNECT", "hc-garmin", SEVEN_AM, 2700, 8_000);
        onFile(garmin);
        NewActivity again = phoneSession("HEALTH_CONNECT", "hc-other-app", SEVEN_AM.plusSeconds(120), 2590, 7_950);
        merge.merge(ATHLETE, again, null);
        org.mockito.Mockito.clearInvocations(activities);

        DuplicateWorkoutMerge.Merged merged = merge.merge(ATHLETE, again, null);

        assertThat(merged.activityId()).isEqualTo(garmin.getId());
        assertThat(merged.changed()).isFalse();
        verify(activities, never()).save(any());
    }

    @Test
    @DisplayName("due corse dell'orologio a dieci minuti sono una (20/11)")
    void twoWatchRunsTenMinutesApartAreOne() {
        Activity first = watchRow(SEVEN_AM, 8_000);
        onFile(first);

        assertThat(merge.mergeInto(ATHLETE,
                new NewActivity(SEVEN_AM.plusSeconds(600), SportType.RUNNING.id(), 2700, 2650, 8_000.0,
                        141, 167, null, null, null, null, null, 612, null, "watch-992", "watch")))
                .isEqualTo(first.getId());
    }

    // ---------- una scheda eseguita e il suo orologio (10/10) ----------

    /**
     * Il caso da cui è nato: una scheda Hyrox chiusa con «Termina», e il telefono che porta l'orologio come palestra -
     * nessun telefono conosce un Hyrox. Prima erano due allenamenti, con le calorie e la fatica contate due volte.
     */
    @Test
    @DisplayName("«Termina» di un Hyrox e poi l'orologio come palestra: un allenamento solo, che resta Hyrox")
    void aHyroxAndTheWatchAsGymAreOne() {
        Activity hyrox = schedaRow(SportType.HYROX, EIGHT_AM, 3600, 8_000);
        onFile(hyrox);

        DuplicateWorkoutMerge.Merged merged = merge.merge(ATHLETE,
                device("HEALTH_CONNECT", SportType.STRENGTH, EIGHT_AM.minusSeconds(10 * 60), 4500, null), null);

        assertThat(merged.activityId()).isEqualTo(hyrox.getId());
        assertThat(merged.sportChanged()).isFalse();
        assertThat(hyrox.getSportType()).isEqualTo(SportType.HYROX.id());
        assertThat(hyrox.getAvgHr()).as("il battito dell'orologio").isEqualTo((short) 150);
        assertThat(hyrox.getCalories()).as("misurato batte stimato").isEqualTo(720);
        assertThat(hyrox.getDurationSeconds()).as("una seduta a blocchi prende la durata misurata").isEqualTo(4500);
        assertThat(hyrox.getDistanceMeters()).as("i metri restano della scheda").isEqualByComparingTo("8000");
    }

    /**
     * L'altro ordine: l'orologio è arrivato prima di «Termina». La riga resta sua - l'identità non cambia - ma lo sport e
     * il nome sono della scheda, e i metri che l'orologio ha misurato correndo al chiuso non sono quelli dell'Hyrox.
     */
    @Test
    @DisplayName("l'orologio prima e poi «Termina»: la riga dell'orologio prende lo sport, il nome e i metri della scheda")
    void theWatchFirstTakesTheSchedasSportAndName() {
        Activity watch = deviceRow("HEALTH_CONNECT", SportType.RUNNING, EIGHT_AM.minusSeconds(5 * 60), 4200, 9_500);
        watch.setTitle("Corsa");
        onFile(watch);

        DuplicateWorkoutMerge.Merged merged = merge.merge(ATHLETE,
                scheda(SportType.HYROX, EIGHT_AM, 3600, 8_000), "Hyrox simulazione");

        assertThat(merged.activityId()).isEqualTo(watch.getId());
        assertThat(merged.sportChanged()).as("la seduta in programma va rifatta").isTrue();
        assertThat(watch.getSource()).as("l'identità resta quella della riga").isEqualTo("HEALTH_CONNECT");
        assertThat(watch.getSportType()).isEqualTo(SportType.HYROX.id());
        assertThat(watch.getTitle()).isEqualTo("Hyrox simulazione");
        assertThat(watch.getDistanceMeters()).isEqualByComparingTo("8000");
        assertThat(watch.getDurationSeconds()).as("la durata misurata resta").isEqualTo(4200);
        assertThat(watch.getCalories()).as("le calorie misurate restano").isEqualTo(720);
    }

    /**
     * L'OCR si corre all'aperto (Luca: «metri dall'orologio per l'OCR»): il trail dell'orologio misura la strada fatta,
     * e i suoi metri sono quelli della seduta, nei due ordini. L'Hyrox no: vedi sopra.
     */
    @Test
    @DisplayName("un OCR con il trail dell'orologio prende i metri dell'orologio, nei due ordini")
    void anOcrTakesTheTrailsMetres() {
        Activity ocr = schedaRow(SportType.OCR, EIGHT_AM, 5400, 5_000);
        onFile(ocr);
        merge.mergeInto(ATHLETE, device("watch", SportType.TRAIL, EIGHT_AM.minusSeconds(5 * 60), 5700, 7_800.0));
        assertThat(ocr.getDistanceMeters()).isEqualByComparingTo("7800");
        assertThat(ocr.getSportType()).isEqualTo(SportType.OCR.id());

        Activity trail = deviceRow("watch", SportType.TRAIL, EIGHT_AM.minusSeconds(5 * 60), 5700, 7_800);
        onFile(trail);
        merge.merge(ATHLETE, scheda(SportType.OCR, EIGHT_AM, 5400, 5_000), "Spartan Sprint");
        assertThat(trail.getDistanceMeters()).isEqualByComparingTo("7800");
        assertThat(trail.getSportType()).isEqualTo(SportType.OCR.id());
    }

    /**
     * La palestra «c'era già», ma il limite sulla durata la teneva in due: 45 minuti da «Esegui» a «Termina» e 65
     * sull'orologio acceso al riscaldamento sono 20 minuti di differenza, oltre il 25%. In comune hanno il 69% della
     * più lunga, e sono una.
     */
    @Test
    @DisplayName("la palestra con l'orologio acceso al riscaldamento è un allenamento solo, con la sua durata")
    void theGymWithAWarmUpOnTheWatchIsOne() {
        Activity gym = schedaRow(SportType.STRENGTH, EIGHT_AM, 2700, 0);
        onFile(gym);

        UUID survivor = merge.mergeInto(ATHLETE,
                device("watch", SportType.STRENGTH, EIGHT_AM.minusSeconds(20 * 60), 3900, null));

        assertThat(survivor).isEqualTo(gym.getId());
        assertThat(gym.getDurationSeconds()).as("la palestra tiene la sua durata").isEqualTo(2700);
        assertThat(gym.getTrainingLoad()).as("il carico dal battito, che la palestra non ha").isEqualByComparingTo("120");
    }

    @Test
    @DisplayName("la palestra e l'HIIT dell'orologio, che arriva come allenamento: uno, e resta palestra")
    void theGymAndAWatchHiitAreOne() {
        Activity gym = schedaRow(SportType.STRENGTH, EIGHT_AM, 3600, 0);
        onFile(gym);

        assertThat(merge.mergeInto(ATHLETE, device("watch", SportType.TRAINING, EIGHT_AM.plusSeconds(120), 3500, null)))
                .isEqualTo(gym.getId());
        assertThat(gym.getSportType()).isEqualTo(SportType.STRENGTH.id());
    }

    @Test
    @DisplayName("l'orologio acceso venticinque minuti prima di «Esegui» trova ancora la scheda")
    void aWatchStartedTwentyFiveMinutesEarlierStillJoins() {
        Activity crossfit = schedaRow(SportType.CROSSFIT, EIGHT_AM, 3600, 0);
        onFile(crossfit);

        assertThat(merge.mergeInto(ATHLETE,
                device("HEALTHKIT", SportType.STRENGTH, EIGHT_AM.minusSeconds(25 * 60), 5100, null)))
                .isEqualTo(crossfit.getId());
    }

    /** Una scheda e la seconda app del telefono: la riga dell'orologio diventata Hyrox va ancora ritrovata. */
    @Test
    @DisplayName("una seconda app del telefono ritrova la riga che la scheda ha fatto Hyrox")
    void aSecondPhoneAppFindsTheRowTheSchedaMadeHyrox() {
        Activity watch = deviceRow("HEALTH_CONNECT", SportType.HYROX, EIGHT_AM, 4200, 0);
        onFile(watch);
        when(sources.existsProvider(ATHLETE, watch.getId(), Activity.SOURCE_IN_APP)).thenReturn(true);

        DuplicateWorkoutMerge.Merged merged = merge.merge(ATHLETE,
                device("HEALTH_CONNECT", SportType.STRENGTH, EIGHT_AM.plusSeconds(60), 4150, null), null);

        assertThat(merged.activityId()).isEqualTo(watch.getId());
        assertThat(merged.observed()).as("una per fonte per allenamento").isFalse();
        assertThat(watch.getSportType()).isEqualTo(SportType.HYROX.id());
    }

    /**
     * Fino al 20/11 restavano due: l'orologio dimenticato acceso tre ore ha in comune con la seduta un terzo del suo tempo.
     * Dal 20/11 partono a dieci minuti e sono la stessa disciplina: uno, e la scheda decide sport e durata.
     */
    @Test
    @DisplayName("l'orologio dimenticato acceso tre ore si unisce alla scheda, che tiene sport e durata")
    void aWatchForgottenOnForThreeHoursJoinsTheScheda() {
        Activity hyrox = schedaRow(SportType.HYROX, EIGHT_AM, 3600, 8_000);
        onFile(hyrox);

        assertThat(merge.mergeInto(ATHLETE,
                device("HEALTH_CONNECT", SportType.STRENGTH, EIGHT_AM.minusSeconds(10 * 60), 3 * 3600, null)))
                .isEqualTo(hyrox.getId());
        assertThat(hyrox.getSportType()).isEqualTo(SportType.HYROX.id());
        assertThat(hyrox.getDurationSeconds()).isEqualTo(3600);
    }

    /** Restano due: la corsa di riscaldamento registrata a parte finisce cinque minuti dopo «Esegui». */
    @Test
    @DisplayName("la corsa di riscaldamento registrata a parte resta una corsa")
    void aWarmUpRunRecordedApartStaysARun() {
        onFile(schedaRow(SportType.HYROX, EIGHT_AM, 3600, 8_000));

        assertThat(merge.mergeInto(ATHLETE,
                device("watch", SportType.RUNNING, EIGHT_AM.minusSeconds(10 * 60), 15 * 60, 2_500.0)))
                .isNull();
    }

    /** Restano due: la prima frazione di cinque minuti di un multisport sta dentro all'Hyrox, ma è un sedicesimo. */
    @Test
    @DisplayName("la prima frazione di un multisport non diventa l'Hyrox")
    void theFirstLegOfAMultisportIsNotTheHyrox() {
        onFile(schedaRow(SportType.HYROX, EIGHT_AM, 80 * 60, 8_000));

        assertThat(merge.mergeInto(ATHLETE,
                device("watch", SportType.RUNNING, EIGHT_AM.plusSeconds(60), 5 * 60, 1_000.0)))
                .isNull();
    }

    @Test
    @DisplayName("una corsa non è un CrossFit, anche se si sovrappongono")
    void aRunIsNotACrossFit() {
        onFile(schedaRow(SportType.CROSSFIT, EIGHT_AM, 3600, 0));

        assertThat(merge.mergeInto(ATHLETE,
                device("watch", SportType.RUNNING, EIGHT_AM.plusSeconds(60), 3500, 8_000.0)))
                .isNull();
    }

    /** Due dispositivi fra loro restano a sport identico: nessuno dei due è una scheda. */
    @Test
    @DisplayName("il CrossFit dell'orologio e la palestra del telefono, senza una scheda, restano due")
    void twoDevicesOfDifferentSportsStayTwo() {
        onFile(deviceRow("watch", SportType.CROSSFIT, EIGHT_AM, 3600, 0));

        assertThat(merge.mergeInto(ATHLETE,
                device("HEALTH_CONNECT", SportType.STRENGTH, EIGHT_AM.plusSeconds(60), 3550, null)))
                .isNull();
    }

    /**
     * La corsa dal vivo (10/10) e l'orologio della stessa corsa: uno solo, con i metri dell'orologio, che vince sui numeri
     * del telefono. L'orologio acceso due minuti prima, fermato un minuto dopo.
     */
    @Test
    @DisplayName("la corsa dal vivo e l'orologio della stessa corsa sono una, con i metri dell'orologio")
    void aLiveRunAndItsWatchAreOne() {
        Activity live = schedaRow(SportType.RUNNING, EIGHT_AM, 50 * 60, 9_800);
        onFile(live);

        assertThat(merge.mergeInto(ATHLETE,
                device("watch", SportType.RUNNING, EIGHT_AM.minusSeconds(120), 53 * 60, 10_020.0)))
                .isEqualTo(live.getId());
        assertThat(live.getDistanceMeters().intValue()).isEqualTo(10_020);
    }

    /**
     * Il riscaldamento registrato a parte sull'orologio, partito un quarto d'ora prima della corsa dal vivo. Fino al 20/11
     * restavano due; dal 20/11 sono una (Luca: «deve unirle SEMPRE»), ma i 2 km del riscaldamento non prendono il posto
     * dei 10 della corsa: con lunghe molto diverse contano i numeri della più lunga.
     */
    @Test
    @DisplayName("il riscaldamento registrato a parte si unisce alla corsa dal vivo, senza prenderne i metri")
    void aWarmUpApartJoinsTheLiveRunWithoutItsMetres() {
        Activity live = schedaRow(SportType.RUNNING, EIGHT_AM, 50 * 60, 10_000);
        onFile(live);

        assertThat(merge.mergeInto(ATHLETE,
                device("watch", SportType.RUNNING, EIGHT_AM.minusSeconds(15 * 60), 12 * 60, 2_000.0)))
                .isEqualTo(live.getId());
        assertThat(live.getDistanceMeters().intValue()).isEqualTo(10_000);
        assertThat(live.getDurationSeconds()).isEqualTo(50 * 60);
    }

    /** L'altro ordine: il riscaldamento è arrivato prima, e la corsa che arriva dopo porta i suoi numeri (20/11). */
    @Test
    @DisplayName("la corsa arrivata dopo il suo riscaldamento porta i suoi metri nella riga")
    void theRunAfterItsWarmUpBringsItsMetres() {
        Activity warmUp = deviceRow("watch", SportType.RUNNING, EIGHT_AM, 12 * 60, 2_000);
        onFile(warmUp);

        assertThat(merge.mergeInto(ATHLETE,
                device("HEALTHKIT", SportType.RUNNING, EIGHT_AM.plusSeconds(15 * 60), 50 * 60, 10_000.0)))
                .isEqualTo(warmUp.getId());
        assertThat(warmUp.getDistanceMeters().intValue()).isEqualTo(10_000);
        assertThat(warmUp.getDurationSeconds()).isEqualTo(50 * 60);
    }

    /**
     * Il caso da cui è nata la regola (20/11): la palestra chiusa con «Termina» e la «Palestra» di Apple Salute, partite a
     * quaranta minuti - fuori dai trenta della regola di una scheda e del suo orologio. Erano due allenamenti nello storico.
     */
    @Test
    @DisplayName("la palestra dell'app e la Palestra di Salute a quaranta minuti sono una")
    void theAppsGymAndHealthsGymFortyMinutesApartAreOne() {
        Activity fromTheApp = inApp(EIGHT_AM);
        fromTheApp.setDurationSeconds(75 * 60);
        onFile(fromTheApp);

        assertThat(merge.mergeInto(ATHLETE,
                device("HEALTHKIT", SportType.STRENGTH, EIGHT_AM.plusSeconds(40 * 60), 69 * 60, null)))
                .isEqualTo(fromTheApp.getId());
        assertThat(fromTheApp.getCalories()).as("misurato batte stimato").isEqualTo(720);
    }

    /**
     * La revisione del 20/11: la seduta dell'app già unita all'orologio, e lo stesso orologio che manda una seconda
     * registrazione di tre ore (dimenticato acceso). Entra come «la stessa fonte di nuovo», e senza la guardia di
     * theLongerCounts scriveva le sue tre ore e le sue calorie sopra la seduta.
     */
    @Test
    @DisplayName("l'orologio dimenticato acceso tre ore non scrive sopra la seduta dell'app già sua")
    void aForgottenWatchDoesNotRewriteTheAppsSession() {
        Activity fromTheApp = inApp(EIGHT_AM);
        fromTheApp.setDurationSeconds(60 * 60);
        fromTheApp.setCalories(450);
        onFile(fromTheApp);
        when(sources.existsProvider(ATHLETE, fromTheApp.getId(), "GARMIN")).thenReturn(true);

        assertThat(merge.mergeInto(ATHLETE,
                device("GARMIN", SportType.STRENGTH, EIGHT_AM.plusSeconds(40 * 60), 180 * 60, null)))
                .isEqualTo(fromTheApp.getId());
        assertThat(fromTheApp.getDurationSeconds()).isEqualTo(60 * 60);
        assertThat(fromTheApp.getCalories()).isEqualTo(450);
    }

    @Test
    @DisplayName("ricostruendo, la registrazione più lunga del doppio conta, se sono tutte misurate")
    void theLongestCountsWhenRebuilding() {
        NewActivity warmUp = device("HEALTHKIT", SportType.RUNNING, EIGHT_AM, 12 * 60, 2_000.0);
        NewActivity run = device("GARMIN", SportType.RUNNING, EIGHT_AM.plusSeconds(15 * 60), 50 * 60, 10_000.0);
        assertThat(DuplicateWorkoutMerge.theLongestCounts(List.of(warmUp, run))).contains(run);
        assertThat(DuplicateWorkoutMerge.theLongestCounts(List.of(warmUp,
                device("GARMIN", SportType.RUNNING, EIGHT_AM, 20 * 60, 4_000.0)))).as("lunghe simili").isEmpty();
        assertThat(DuplicateWorkoutMerge.theLongestCounts(List.of(warmUp))).isEmpty();
    }

    /** Due sedute dell'app restano due anche entro l'ora: la seconda l'ha aperta l'atleta, e porta le sue serie. */
    @Test
    @DisplayName("due sedute fatte nell'app a venti minuti restano due")
    void twoAppSessionsStayTwo() {
        onFile(inApp(EIGHT_AM));

        assertThat(merge.mergeInto(ATHLETE, new NewActivity(EIGHT_AM.plusSeconds(20 * 60), SportType.STRENGTH.id(),
                1800, null, null, null, null, null, null, null, null, null, 200, null,
                "another-session-id", Activity.SOURCE_IN_APP))).isNull();
    }

    /** La disciplina conta anche entro l'ora: la corsa di riscaldamento prima di un Hyrox è una corsa. */
    @Test
    @DisplayName("una corsa a venti minuti da un Hyrox resta una corsa")
    void aRunNearAHyroxIsStillARun() {
        onFile(schedaRow(SportType.HYROX, EIGHT_AM, 3600, 8_000));

        assertThat(merge.mergeInto(ATHLETE,
                device("watch", SportType.RUNNING, EIGHT_AM.minusSeconds(20 * 60), 15 * 60, 2_500.0)))
                .isNull();
    }

    /**
     * Il trail dal vivo e il telefono che lo registra come corsa (26/10). Luca, con la Home che li mostrava tutti e due alle
     * 17:51: <i>«Non li unisce, forse perché salute lo importa come corsa anziché come trail running?»</i> - si': Apple
     * Salute e Health Connect non hanno un trail, e un trail registrato dal telefono o dall'orologio arriva come corsa. Una
     * sola riga, il trail scelto dall'atleta, con i metri del dispositivo; in tutti e due gli ordini.
     */
    @Test
    @DisplayName("il trail dal vivo e la «Corsa» di Apple Salute della stessa uscita sono uno, e resta un trail")
    void aLiveTrailAndThePhonesRunAreOne() {
        Instant start = Instant.parse("2026-10-26T16:51:00Z");
        Activity trail = schedaRow(SportType.TRAIL, start, 46 * 60 + 42, 8_200);
        onFile(trail);
        assertThat(merge.mergeInto(ATHLETE, device("HEALTHKIT", SportType.RUNNING, start, 46 * 60 + 36, 8_000.0)))
                .isEqualTo(trail.getId());
        assertThat(trail.getSportType()).isEqualTo(SportType.TRAIL.id());
        assertThat(trail.getDistanceMeters().intValue()).as("i metri del dispositivo, che vince").isEqualTo(8_000);

        Activity phone = deviceRow("HEALTHKIT", SportType.RUNNING, start, 46 * 60 + 36, 8_000);
        onFile(phone);
        assertThat(merge.mergeInto(ATHLETE, scheda(SportType.TRAIL, start, 46 * 60 + 42, 8_200)))
                .as("il telefono arrivato prima").isEqualTo(phone.getId());
        assertThat(phone.getSportType()).isEqualTo(SportType.TRAIL.id());
        assertThat(phone.getDistanceMeters().intValue()).isEqualTo(8_000);
    }

    /** Due dispositivi fra loro restano a sport identico: il trail dell'orologio e la corsa del telefono non si cercano. */
    @Test
    @DisplayName("un trail dell'orologio e una corsa del telefono restano due")
    void twoDevicesStayAtTheSameSport() {
        Instant start = Instant.parse("2026-10-26T16:51:00Z");
        onFile(deviceRow("watch", SportType.TRAIL, start, 46 * 60, 8_000));
        assertThat(merge.mergeInto(ATHLETE, device("HEALTHKIT", SportType.RUNNING, start, 46 * 60, 8_000.0))).isNull();
    }

    /**
     * Le ripetute chiuse con «Termina» un'ora dopo l'orologio, perché l'atleta se n'è ricordato a casa: la seduta dura
     * 110 minuti, l'orologio 50, e sono la stessa corsa. Con metà della più lunga restavano due allenamenti, e prima del
     * lotto 1 si univano (revisione dell'architetto dello scan): il tempo di una seduta del telefono si allunga fino a
     * «Termina» o allo STOP, e quello che dice se sono una è la registrazione più corta.
     */
    @Test
    @DisplayName("le ripetute chiuse con «Termina» un'ora dopo l'orologio sono un allenamento solo")
    void aBlockSessionClosedAnHourLateJoinsItsWatch() {
        Activity intervals = schedaRow(SportType.RUNNING, EIGHT_AM, 110 * 60, 4_000);
        onFile(intervals);

        assertThat(merge.mergeInto(ATHLETE,
                device("watch", SportType.RUNNING, EIGHT_AM.plusSeconds(60), 50 * 60, 9_100.0)))
                .isEqualTo(intervals.getId());
        assertThat(intervals.getDurationSeconds()).as("la durata dell'orologio").isEqualTo(50 * 60);
    }

    // ---------- fixtures ----------

    /**
     * Scan S-072: the other order. The watch synced first, and the session is finished in the
     * application afterwards - which now merges instead of being stored as a second workout. The
     * application's calories are our estimate, so the watch's measurement stays.
     */
    @Test
    @DisplayName("a session finished here after the watch synced it joins the watch's row and keeps its calories")
    void anInAppSessionJoinsTheWatchRow() {
        Activity fromTheWatch = new Activity(UUID.randomUUID(), ATHLETE, EIGHT_AM, SportType.STRENGTH.id());
        fromTheWatch.setSource("watch");
        fromTheWatch.setExternalId("watch-991");
        fromTheWatch.setDurationSeconds(3600);
        fromTheWatch.setCalories(455);
        onFile(fromTheWatch);
        NewActivity finishedHere = new NewActivity(EIGHT_AM.plusSeconds(4 * 60), SportType.STRENGTH.id(),
                3500, null, null, null, null, null, null, null, null, null, 320, null,
                "the-session-id", Activity.SOURCE_IN_APP);

        UUID survivor = merge.mergeInto(ATHLETE, finishedHere);

        assertThat(survivor).isEqualTo(fromTheWatch.getId());
        assertThat(fromTheWatch.getCalories()).as("measured beats our estimate").isEqualTo(455);
    }

    // ---------- chi vince: scritto a mano, foto, dispositivo (10/10) ----------

    /**
     * Luca, 10/10: <i>«se arriva allenamento da fonte esterna vince lui, perché l'utente deve caricare foto solo se non ha
     * orologio»</i>. Una corsa scritta a mano o letta da una foto, e poi l'orologio: i numeri sono i suoi, tutti.
     */
    @Test
    @DisplayName("una corsa letta da una foto e poi l'orologio: vince l'orologio, ogni cifra")
    void theWatchBeatsThePhoto() {
        Activity read = photoRow(SEVEN_AM, 7_470);
        onFile(read);

        merge.mergeInto(ATHLETE, watchRun(SEVEN_AM.plusSeconds(60), 7_520));

        assertThat(read.getDistanceMeters()).isEqualByComparingTo("7520.0");
        assertThat(read.getDurationSeconds()).isEqualTo(2700);
        assertThat(read.getAvgHr()).as("il battito dell'orologio, non quello letto").isEqualTo((short) 141);
        assertThat(read.getMaxHr()).isEqualTo((short) 167);
        assertThat(read.getCalories()).isEqualTo(612);
    }

    @Test
    @DisplayName("una corsa scritta a mano e poi l'orologio: i numeri dell'orologio prendono il posto di quelli scritti")
    void theWatchBeatsTheHand() {
        Activity typed = manual(SEVEN_AM, 8_000);
        typed.setDurationSeconds(2_400);
        onFile(typed);

        merge.mergeInto(ATHLETE, watchRun(SEVEN_AM.plusSeconds(60), 7_900));

        assertThat(typed.getDistanceMeters()).isEqualByComparingTo("7900.0");
        assertThat(typed.getDurationSeconds()).isEqualTo(2700);
        assertThat(typed.getAvgHr()).isEqualTo((short) 141);
    }

    @Test
    @DisplayName("la foto vale più dello scritto a mano, e meno di un dispositivo: niente sostituisce l'orologio")
    void thePhotoRanksBetweenTheHandAndTheDevice() {
        assertThat(DuplicateWorkoutMerge.outranks(Activity.SOURCE_PHOTO, Activity.SOURCE_MANUAL)).isTrue();
        assertThat(DuplicateWorkoutMerge.outranks("WATCH", Activity.SOURCE_PHOTO)).isTrue();
        assertThat(DuplicateWorkoutMerge.outranks(Activity.SOURCE_PHOTO, "WATCH")).isFalse();
        assertThat(DuplicateWorkoutMerge.outranks(Activity.SOURCE_MANUAL, Activity.SOURCE_PHOTO)).isFalse();
        assertThat(DuplicateWorkoutMerge.outranks(Activity.SOURCE_PHOTO, Activity.SOURCE_PHOTO)).isFalse();
        assertThat(DuplicateWorkoutMerge.outranks(Activity.SOURCE_IN_APP, Activity.SOURCE_MANUAL))
                .as("una seduta fatta qui ha stime anche lei").isFalse();
    }

    @Test
    @DisplayName("una foto dopo l'orologio non tocca niente di quello che l'orologio ha misurato")
    void aPhotoAfterTheWatchOnlyFillsGaps() {
        Activity watch = watchRow(SEVEN_AM, 7_520);
        watch.setAvgHr((short) 141);
        onFile(watch);

        merge.mergeInto(ATHLETE, photo(SEVEN_AM.plusSeconds(60), 7_470));

        assertThat(watch.getDistanceMeters()).isEqualByComparingTo("7520");
        assertThat(watch.getAvgHr()).isEqualTo((short) 141);
        assertThat(watch.getMaxHr()).as("un buco, che la foto riempie").isEqualTo((short) 176);
    }

    /** Una corsa letta dallo screen di un orologio: il battito, la cadenza per gamba, niente calorie. */
    private static Activity photoRow(Instant start, int metres) {
        Activity activity = new Activity(UUID.randomUUID(), ATHLETE, start, SportType.RUNNING.id());
        activity.setSource(Activity.SOURCE_PHOTO);
        activity.setExternalId(UUID.randomUUID().toString());
        activity.setDistanceMeters(new java.math.BigDecimal(metres));
        activity.setDurationSeconds(2_292);
        activity.setAvgHr((short) 158);
        activity.setMaxHr((short) 176);
        return activity;
    }

    private static NewActivity photo(Instant start, int metres) {
        return new NewActivity(start, SportType.RUNNING.id(), 2_292, 2_292, (double) metres, 158, 176, null, null, null,
                86, null, null, null, UUID.randomUUID().toString(), Activity.SOURCE_PHOTO);
    }

    /** Una scheda chiusa con «Termina»: la sua durata, i metri delle ripetute spuntate, le calorie stimate. */
    private static Activity schedaRow(SportType sport, Instant start, int seconds, int metres) {
        Activity activity = new Activity(UUID.randomUUID(), ATHLETE, start, sport.id());
        activity.setSource(Activity.SOURCE_IN_APP);
        activity.setExternalId("the-session-id");
        activity.setDurationSeconds(seconds);
        if (metres > 0) {
            activity.setDistanceMeters(new java.math.BigDecimal(metres));
        }
        activity.setCalories(500);
        return activity;
    }

    private static NewActivity scheda(SportType sport, Instant start, int seconds, int metres) {
        return new NewActivity(start, sport.id(), seconds, seconds, metres > 0 ? (double) metres : null, null, null,
                null, null, null, null, null, 500, 90.0, "the-session-id", Activity.SOURCE_IN_APP);
    }

    /** Un dispositivo: il battito, le calorie e il carico misurati. */
    private static NewActivity device(String provider, SportType sport, Instant start, int seconds, Double metres) {
        return new NewActivity(start, sport.id(), seconds, seconds, metres, 150, 178, null, null, null, null, null,
                720, 120.0, provider + "-1", provider);
    }

    private static Activity deviceRow(String provider, SportType sport, Instant start, int seconds, int metres) {
        Activity activity = new Activity(UUID.randomUUID(), ATHLETE, start, sport.id());
        activity.setSource(provider);
        activity.setExternalId(provider + "-0");
        activity.setDurationSeconds(seconds);
        if (metres > 0) {
            activity.setDistanceMeters(new java.math.BigDecimal(metres));
        }
        activity.setAvgHr((short) 150);
        activity.setCalories(720);
        return activity;
    }

    private void onFile(Activity existing) {
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(any(), any(), any())).thenReturn(List.of(existing));
    }

    private static Activity inApp(Instant start) {
        Activity activity = new Activity(UUID.randomUUID(), ATHLETE, start, SportType.STRENGTH.id());
        activity.setSource(Activity.SOURCE_IN_APP);
        activity.setExternalId("the-session-id");
        activity.setDurationSeconds(3600);
        return activity;
    }

    /** A gym session as a provider reports it: a heart rate and measured calories, no session id. */
    private static NewActivity providerGym(Instant start) {
        return new NewActivity(start, SportType.STRENGTH.id(), 3600, 3400, null, 132, 158, null,
                210, 480, 88, null, 455, null, "watch-991", "watch");
    }

    /** A run as a provider recorded it: a real clock, and a distance. */
    private static Activity watchRow(Instant start, int metres) {
        Activity activity = new Activity(UUID.randomUUID(), ATHLETE, start, SportType.RUNNING.id());
        activity.setSource("watch");
        activity.setExternalId("watch-991");
        activity.setDistanceMeters(new java.math.BigDecimal(metres));
        activity.setDurationSeconds(2700);
        return activity;
    }

    /** The same run as the athlete typed it: stamped when they typed it, not when they ran. */
    private static Activity manual(Instant typedAt, int metres) {
        Activity activity = new Activity(UUID.randomUUID(), ATHLETE, typedAt, SportType.RUNNING.id());
        activity.setSource(Activity.SOURCE_MANUAL);
        activity.setExternalId(UUID.randomUUID().toString());
        activity.setDistanceMeters(new java.math.BigDecimal(metres));
        activity.setCalories(500);
        return activity;
    }

    private static NewActivity typedIn(Instant typedAt, int metres) {
        return new NewActivity(typedAt, SportType.RUNNING.id(), 2700, 2700, (double) metres,
                null, null, null, null, null, null, null, 500, null,
                UUID.randomUUID().toString(), Activity.SOURCE_MANUAL);
    }

    /** Una corsa gia' salvata da un telefono: il suo inizio, la sua durata, la sua distanza. */
    private static Activity phoneRun(String provider, String id, Instant start, int seconds, int metres) {
        Activity activity = new Activity(UUID.randomUUID(), ATHLETE, start, SportType.RUNNING.id());
        activity.setSource(provider);
        activity.setExternalId(id);
        activity.setDurationSeconds(seconds);
        activity.setDistanceMeters(new java.math.BigDecimal(metres));
        activity.setCalories(600);
        return activity;
    }

    /** La stessa corsa come la scrive un'altra app nello stesso telefono, con la potenza. */
    private static NewActivity phoneSession(String provider, String id, Instant start, int seconds,
            int metres) {
        return new NewActivity(start, SportType.RUNNING.id(), seconds, seconds - 60, (double) metres,
                150, 172, null, 250, 480, null, null, 640, null, id, provider);
    }

    private static NewActivity watchRun(Instant start, int metres) {
        return new NewActivity(start, SportType.RUNNING.id(), 2700, 2650, (double) metres,
                141, 167, null, null, null, null, null, 612, null, "watch-991", "watch");
    }
}
