package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.support.ReloadableResourceBundleMessageSource;

import app.myono.dto.NewActivity;
import app.myono.model.Activity;
import app.myono.model.SportType;
import app.myono.repository.ActivityLapRepository;
import app.myono.repository.ActivityRepository;

/**
 * Un allenamento letto dallo screen di un orologio (10/10): quello che si accetta, dove va, e come lo legge l'atleta.
 *
 * <p>Luca: <i>«le foto devono anche associarsi ad allenamenti inseriti a mano [...] se ha un dubbio deve chiedere»</i>, e
 * <i>«se arriva allenamento da fonte esterna vince lui»</i>. Le due regole che contano qui sono quelle: un dispositivo
 * batte uno scritto a mano accanto, e uno scritto a mano che non torna è una domanda, non un'unione.
 */
class WorkoutFromPhotoTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 10);
    private static final Locale ITALIAN = Locale.ITALIAN;

    private ActivityRepository activities;
    private ActivityService writer;
    private WorkoutFromPhoto photos;
    private TelemetryIntake intake;
    private ActivityLapRepository laps;

    @BeforeEach
    void setUp() {
        activities = mock(ActivityRepository.class);
        writer = mock(ActivityService.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(any(UUID.class))).thenReturn(ROME);
        photos = new WorkoutFromPhoto(activities, writer, laps = mock(ActivityLapRepository.class),
                new TrainingLoadCalculator(), new ManualEffort(new TrainingLoadCalculator()), mock(UserService.class),
                clock, messages(), mock(ApplicationEventPublisher.class), intake = mock(TelemetryIntake.class));
    }

    private static ReloadableResourceBundleMessageSource messages() {
        ReloadableResourceBundleMessageSource source = new ReloadableResourceBundleMessageSource();
        source.setBasename("file:" + Path.of("src/main/resources/messages").toString().replace('\\', '/'));
        source.setDefaultEncoding("UTF-8");
        source.setFallbackToSystemLocale(false);
        return source;
    }

    /** La corsa di ripetute di Luca come la legge il modello: 7,47 km in 38:12, battito 158 e 176, cadenza 172. */
    private static WorkoutFromPhoto.Read theRun() {
        return WorkoutFromPhoto.check("RUNNING", "2026-10-10", "18:30", 7.47, 2292, 158, 176, 172, null, null, null, null,
                List.of(new WorkoutFromPhoto.Lap(1700, 600), new WorkoutFromPhoto.Lap(800, 221),
                        new WorkoutFromPhoto.Lap(800, 222)), TODAY).read();
    }

    // ---------- quello che si accetta ----------

    @Test
    @DisplayName("una lettura buona passa intera; il giorno mancante è oggi")
    void aGoodReadingPasses() {
        WorkoutFromPhoto.Read read = theRun();
        assertThat(read.sport()).isEqualTo(SportType.RUNNING);
        assertThat(read.km()).isEqualByComparingTo("7.47");
        assertThat(read.start()).isEqualTo(LocalTime.of(18, 30));
        assertThat(read.laps()).hasSize(3);
        assertThat(WorkoutFromPhoto.check("RUNNING", null, null, null, 1800, null, null, null, null, null, null, null, null, TODAY)
                .read().day()).isEqualTo(TODAY);
    }

    @Test
    @DisplayName("un numero fuori misura rifiuta la lettura intera: è lo screen letto male")
    void aFigureOutOfRangeRefusesTheReading() {
        assertThat(WorkoutFromPhoto.check("RUNNING", null, null, 7.0, 2000, 180, 160, null, null, null, null, null, null, TODAY)
                .reason()).as("il massimo sotto la media").isEqualTo("heart_rate_out_of_range");
        assertThat(WorkoutFromPhoto.check("RUNNING", null, null, 7.0, 30, null, null, null, null, null, null, null, null, TODAY)
                .reason()).isEqualTo("duration_out_of_range");
        assertThat(WorkoutFromPhoto.check("RUNNING", "2026-10-11", null, 7.0, 2000, null, null, null, null, null, null, null, null,
                TODAY).reason()).as("domani").isEqualTo("date_out_of_range");
        assertThat(WorkoutFromPhoto.check("YOGA FLOW", null, null, null, 2000, null, null, null, null, null, null, null, null, TODAY)
                .reason()).isEqualTo("unknown_sport");
    }

    /**
     * Luca, 17/10, con cinque screen Garmin di un 4x800 e una corsa scritta a mano: «Non ha caricato i dati». Un 4x800
     * con i recuperi da fermo ha giri a zero metri (il «Riposo» di Garmin, 0:53 di inattivita'), e un giro a zero metri
     * rifiutava la lettura intera: niente battito, niente giri, niente grafici, per un giro che diceva il vero. Ora un
     * giro da fermo resta, senza distanza; un giro che non si legge esce lui solo, come una curva.
     */
    @Test
    @DisplayName("un giro da fermo resta senza distanza, e un giro illeggibile esce da solo senza rifiutare la lettura")
    void aStandingLapStaysAndAnUnreadableOneLeavesAlone() {
        WorkoutFromPhoto.Read read = WorkoutFromPhoto.check("RUNNING", null, null, 6.0, 2059, 150, 174, null, null, null,
                null, null, List.of(new WorkoutFromPhoto.Lap(1200, 420), new WorkoutFromPhoto.Lap(800, 230),
                        new WorkoutFromPhoto.Lap(0, 53), new WorkoutFromPhoto.Lap(800, 0),
                        new WorkoutFromPhoto.Lap(800, 228)), TODAY).read();

        assertThat(read).as("la lettura vale").isNotNull();
        assertThat(read.laps()).containsExactly(new WorkoutFromPhoto.Lap(1200, 420), new WorkoutFromPhoto.Lap(800, 230),
                new WorkoutFromPhoto.Lap(null, 53), new WorkoutFromPhoto.Lap(800, 228));
        assertThat(read.avgHr()).isEqualTo(150);
    }

    // ---------- dove va ----------

    private void thatDayHas(Activity... rows) {
        when(activities.findByUserIdAndStartTimeBetweenOrderByStartTimeAsc(eq(ATHLETE), any(), any()))
                .thenReturn(List.of(rows));
    }

    private static Activity row(String source, SportType sport, Integer metres, int seconds) {
        Activity activity = new Activity(UUID.randomUUID(), ATHLETE, Instant.parse("2026-10-10T19:29:00Z"), sport.id());
        activity.setSource(source);
        activity.setDurationSeconds(seconds);
        if (metres != null) {
            activity.setDistanceMeters(new BigDecimal(metres));
        }
        return activity;
    }

    @Test
    @DisplayName("niente quel giorno, o solo un altro sport: un allenamento nuovo")
    void nothingThatDayIsNew() {
        thatDayHas(row(Activity.SOURCE_MANUAL, SportType.STRENGTH, null, 3600));
        assertThat(photos.find(ATHLETE, theRun()).where()).isEqualTo(WorkoutFromPhoto.Where.NEW);
    }

    @Test
    @DisplayName("uno scritto a mano che torna (7,5 km contro 7,47): la foto va su quello")
    void theOneWrittenByHand() {
        Activity typed = row(Activity.SOURCE_MANUAL, SportType.RUNNING, 7_500, 2280);
        thatDayHas(typed);
        WorkoutFromPhoto.Found found = photos.find(ATHLETE, theRun());
        assertThat(found.where()).isEqualTo(WorkoutFromPhoto.Where.ON_THE_ONE_WRITTEN);
        assertThat(found.activity()).isSameAs(typed);
    }

    @Test
    @DisplayName("uno scritto a mano che non torna (5 km contro 7,47), o due: si chiede, con il più vicino")
    void aDoubtIsAsked() {
        thatDayHas(row(Activity.SOURCE_MANUAL, SportType.RUNNING, 5_000, 1500));
        assertThat(photos.find(ATHLETE, theRun()).where()).isEqualTo(WorkoutFromPhoto.Where.IN_DOUBT);

        Activity close = row(Activity.SOURCE_MANUAL, SportType.RUNNING, 7_400, 2300);
        thatDayHas(row(Activity.SOURCE_MANUAL, SportType.RUNNING, 3_000, 900), close);
        WorkoutFromPhoto.Found found = photos.find(ATHLETE, theRun());
        assertThat(found.where()).isEqualTo(WorkoutFromPhoto.Where.IN_DOUBT);
        assertThat(found.activity()).isSameAs(close);
    }

    @Test
    @DisplayName("un dispositivo ha già la corsa, anche accanto a una scritta a mano: vince lui")
    void aDeviceWins() {
        thatDayHas(row(Activity.SOURCE_MANUAL, SportType.RUNNING, 7_500, 2280),
                row("STRAVA", SportType.RUNNING, 7_480, 2290));
        assertThat(photos.find(ATHLETE, theRun()).where()).isEqualTo(WorkoutFromPhoto.Where.ALREADY_RECORDED);
    }

    /** Luca, 10/10: «non ha caricato tutti i dati che gli ho dato» - rimandati gli screen, la lettura nuova ci va sopra. */
    @Test
    @DisplayName("una corsa letta da una foto di prima: la lettura nuova ci va sopra, non «c'è già»")
    void aSecondReadingGoesOnTheFirst() {
        Activity read = row(Activity.SOURCE_PHOTO, SportType.RUNNING, 7_470, 2292);
        thatDayHas(read);
        WorkoutFromPhoto.Found found = photos.find(ATHLETE, theRun());
        assertThat(found.where()).isEqualTo(WorkoutFromPhoto.Where.ON_THE_ONE_WRITTEN);
        assertThat(found.activity()).isSameAs(read);
        assertThat(photos.origin(read, ITALIAN)).isEqualTo("letto da una foto prima");
    }

    @Test
    @DisplayName("l'orologio con un'altra corsa quel giorno (15 km al mattino) non ferma la foto della sera")
    void anotherRunOnTheWatchIsAnotherRun() {
        thatDayHas(row("STRAVA", SportType.RUNNING, 15_000, 4_800));
        assertThat(photos.find(ATHLETE, theRun()).where()).isEqualTo(WorkoutFromPhoto.Where.NEW);
    }

    @Test
    @DisplayName("uno scritto a mano a cui un orologio si è già unito non è più solo scritto a mano: vince l'orologio")
    void aHandWrittenRowWithAWatchIsTheWatch() {
        Activity typed = row(Activity.SOURCE_MANUAL, SportType.RUNNING, 7_500, 2280);
        thatDayHas(typed);
        when(writer.measuredBySomething(ATHLETE, typed.getId())).thenReturn(true);
        assertThat(photos.find(ATHLETE, theRun()).where()).isEqualTo(WorkoutFromPhoto.Where.ALREADY_RECORDED);
    }

    /**
     * Il «+» di un allenamento (13/10, Luca: «carica screenshot dei dati [...] associandoli a quell'allenamento»): lo
     * screen va su quello scelto, anche se il giorno e i km non sono quelli che la ricerca avrebbe trovato.
     */
    @Test
    @DisplayName("dal + di un allenamento la lettura va su quello, anche un altro giorno; un dispositivo vince ancora")
    void theChosenWorkoutTakesTheReading() {
        Activity typed = row(Activity.SOURCE_MANUAL, SportType.TRAIL, 6_000, 2029);
        when(activities.findByIdAndUserId(typed.getId(), ATHLETE)).thenReturn(java.util.Optional.of(typed));

        WorkoutFromPhoto.Found found = photos.find(ATHLETE, theRun(), typed.getId());
        assertThat(found.where()).isEqualTo(WorkoutFromPhoto.Where.ON_THE_ONE_WRITTEN);
        assertThat(found.activity()).isSameAs(typed);

        when(writer.measuredBySomething(ATHLETE, typed.getId())).thenReturn(true);
        assertThat(photos.find(ATHLETE, theRun(), typed.getId()).where()).isEqualTo(WorkoutFromPhoto.Where.ALREADY_RECORDED);
        assertThat(photos.find(ATHLETE, theRun(), UUID.randomUUID()).where())
                .as("un allenamento che non c'e' (o di un altro): come senza scelta").isEqualTo(WorkoutFromPhoto.Where.NEW);
    }

    // ---------- come si scrive e come si legge ----------

    @Test
    @DisplayName("la riga: fonte foto, la cadenza della corsa per gamba, il passo dal tempo, il carico dal battito")
    void theRowIsWrittenLikeAnImport() {
        NewActivity row = photos.asImport(ATHLETE, theRun(), Instant.parse("2026-10-10T16:30:00Z"), "x");
        assertThat(row.source()).isEqualTo(Activity.SOURCE_PHOTO);
        assertThat(row.avgCadence()).as("172 passi sono 86 per gamba, come li salva Garmin").isEqualTo(86);
        assertThat(row.avgPaceSecondsPerKm()).isCloseTo(306.8, org.assertj.core.data.Offset.offset(0.1));
        assertThat(row.distanceMeters()).isCloseTo(7470.0, org.assertj.core.data.Offset.offset(0.01));
        assertThat(row.trainingLoad()).isNotNull();
        assertThat(row.calories()).as("lo screen non le dice: le stima la pagina, come stima").isNull();
    }

    @Test
    @DisplayName("la potenza dello screen arriva nella riga e nel riepilogo; una massima sotto la media no")
    void thePowerIsKept() {
        WorkoutFromPhoto.Read read = WorkoutFromPhoto.check("RUNNING", "2026-10-06", "18:41", 4.01, 1365, 149, 166, 163,
                null, 315, 348, 536, List.of(), TODAY).read();
        NewActivity row = photos.asImport(ATHLETE, read, Instant.parse("2026-10-06T16:41:00Z"), "x");
        assertThat(row.avgPowerWatts()).isEqualTo(348);
        assertThat(row.maxPowerWatts()).isEqualTo(536);
        assertThat(row.calories()).isEqualTo(315);
        assertThat(photos.describe(read, ITALIAN)).contains("315 kcal").contains("potenza media 348 W, massima 536 W");
        assertThat(WorkoutFromPhoto.check("RUNNING", null, null, 4.0, 1365, null, null, null, null, null, 348, 300,
                null, TODAY).reason()).isEqualTo("power_out_of_range");
    }

    @Test
    @DisplayName("l'atleta legge i numeri prima di confermarli: distanza, tempo, passo, battito, cadenza, giri")
    void theFiguresAreReadBack() {
        assertThat(photos.describe(theRun(), ITALIAN)).isEqualTo(
                "Corsa del 10/10: 7,47 km in 38:12 (5:07/km), battito medio 158, massimo 176, cadenza 172, 3 giri");
        assertThat(photos.describe(row(Activity.SOURCE_MANUAL, SportType.RUNNING, 7_500, 2280), ITALIAN))
                .isEqualTo("«Corsa» delle 21:29, 7,5 km in 38:00");
    }

    // ---------- la dinamica di corsa e i grafici (14/10) ----------

    /** La stessa corsa con tre grafici e la dinamica: «deve ricreare qualsiasi grafico gli venga caricato». */
    private static WorkoutFromPhoto.Read withCharts(List<WorkoutFromPhoto.Curve> curves) {
        return WorkoutFromPhoto.check("RUNNING", "2026-10-10", "18:30", 7.47, 2292, 158, 176, 172, null, null, null, null,
                null, 8.4, 7.8, 245, curves, TODAY).read();
    }

    @Test
    @DisplayName("oscillazione, rapporto verticale e tempo di contatto si leggono; uno impossibile si toglie lui solo")
    void theRunningFormIsRead() {
        WorkoutFromPhoto.Read read = withCharts(List.of());
        assertThat(read.form().verticalOscillationMm()).isEqualByComparingTo("84.0");
        assertThat(read.form().verticalRatioPercent()).isEqualByComparingTo("7.80");
        assertThat(read.form().groundContactMs()).isEqualTo(245);
        WorkoutFromPhoto.Read wrong = WorkoutFromPhoto.check("RUNNING", "2026-10-10", null, 7.47, 2292, 158, 176, null,
                null, null, null, null, null, 40.0, 7.8, 245, null, TODAY).read();
        assertThat(wrong.form().verticalOscillationMm()).as("40 cm").isNull();
        assertThat(wrong.form().groundContactMs()).isEqualTo(245);
        assertThat(photos.describe(read, ITALIAN)).endsWith(
                "oscillazione verticale 8,4 cm, rapporto verticale 7,8%, tempo di contatto 245 ms");
    }

    @Test
    @DisplayName("una curva di una misura che non si legge, o troppo fitta, si toglie lei sola")
    void aBadCurveGoesAlone() {
        List<Double> many = java.util.Collections.nCopies(WorkoutFromPhoto.MOST_POINTS + 1, 150.0);
        WorkoutFromPhoto.Read read = withCharts(List.of(
                new WorkoutFromPhoto.Curve("heart_rate", List.of(140.0, 160.0)),
                new WorkoutFromPhoto.Curve("TEMPERATURE", List.of(20.0, 21.0)),
                new WorkoutFromPhoto.Curve("POWER", many),
                new WorkoutFromPhoto.Curve("HEART_RATE", List.of(100.0, 110.0))));
        assertThat(read.curves()).extracting(WorkoutFromPhoto.Curve::metric).containsExactly("HEART_RATE");
        assertThat(read.curves().get(0).values()).as("la prima, non la doppia").containsExactly(140.0, 160.0);
    }

    @Test
    @DisplayName("le curve diventano letture ogni dieci secondi su tutta la durata, nelle unita' del database")
    void theCurvesBecomeReadings() {
        WorkoutFromPhoto.Read read = withCharts(List.of(
                new WorkoutFromPhoto.Curve("HEART_RATE", List.of(140.0, 160.0, 180.0)),
                new WorkoutFromPhoto.Curve("PACE", List.of(300.0, 300.0)),
                new WorkoutFromPhoto.Curve("CADENCE", List.of(172.0, 172.0)),
                new WorkoutFromPhoto.Curve("VERTICAL_OSCILLATION", Arrays.asList(8.0, null, 9.0))));
        Instant start = Instant.parse("2026-10-10T16:30:00Z");

        List<app.myono.dto.ParsedSample> samples = WorkoutFromPhoto.samplesOf(read, start);

        assertThat(samples).hasSize(2292 / WorkoutFromPhoto.GRID_SECONDS + 1);
        assertThat(samples.get(0).time()).isEqualTo(start);
        assertThat(samples.get(samples.size() - 1).time()).isEqualTo(start.plusSeconds(2292));
        int middle = samples.size() / 2;
        assertThat(samples.get(middle).heartRate()).as("a meta', fra 140, 160 e 180").isBetween(158, 162);
        assertThat(samples.get(0).speedMs()).as("5:00/km").isCloseTo(1000f / 300f, org.assertj.core.data.Offset.offset(0.01f));
        assertThat(samples.get(0).cadence()).as("per gamba, come la salva ogni import").isEqualTo(86);
        assertThat(samples.get(0).verticalOscillationMm()).as("in millimetri").isEqualTo(80f);
        assertThat(samples.get(middle).verticalOscillationMm()).as("un buco resta un buco").isNull();
        assertThat(samples.get(0).powerWatts()).as("una curva che non c'e'").isNull();
    }

    @Test
    @DisplayName("un allenamento nuovo da una foto porta la sua dinamica e i suoi grafici, come stima")
    void aNewWorkoutCarriesItsCharts() {
        UUID created = UUID.randomUUID();
        when(writer.createWithResult(eq(ATHLETE), any(), any()))
                .thenReturn(new ActivityService.WriteResult(created, ActivityService.WriteDisposition.CREATED));
        when(intake.acceptEstimate(any(), any(), any(), any(), anyList()))
                .thenReturn(new TelemetryIntake.Result(TelemetryIntake.Outcome.WRITTEN, 230));
        WorkoutFromPhoto.Read read = withCharts(List.of(new WorkoutFromPhoto.Curve("HEART_RATE", List.of(140.0, 160.0))));

        photos.create(ATHLETE, read, ITALIAN);

        verify(writer).recordRunningForm(ATHLETE, created, read.form());
        verify(intake).acceptEstimate(eq(ATHLETE), eq(created), any(), eq(2292), anyList());
    }

    // ---------- su un allenamento di un dispositivo: solo quello che manca (01/11) ----------

    /**
     * Luca, 01/11, con la corsa di HealthKit e gli screenshot dell'orologio: <i>«ho caricato screen ma non ha voluto
     * integrare i dati mancanti solo perché alcuni lo aveva già»</i>. Il dispositivo ha la distanza, il tempo e il battito;
     * gli mancano la cadenza, i giri e i grafici. La foto porta solo quelli.
     */
    @Test
    @DisplayName("al dispositivo manca la cadenza, i giri e i grafici: la foto porta solo quelli, il suo battito resta")
    void onlyWhatTheDeviceLacks() {
        Activity fromHealth = new Activity(UUID.randomUUID(), ATHLETE, Instant.parse("2026-10-10T16:30:00Z"), "running");
        fromHealth.setSource("HEALTHKIT");
        fromHealth.setAvgHr((short) 160);
        fromHealth.setMaxHr((short) 181);
        when(laps.withLaps(eq(ATHLETE), any())).thenReturn(java.util.Set.of());
        when(intake.hasSeries(ATHLETE, fromHealth.getId())).thenReturn(false);

        WorkoutFromPhoto.Read missing = photos.missingFrom(ATHLETE, fromHealth, theRun());
        assertThat(missing.avgHr()).as("il battito del dispositivo resta").isNull();
        assertThat(missing.maxHr()).isNull();
        assertThat(missing.cadence()).isEqualTo(172);
        assertThat(missing.laps()).hasSize(3);
        assertThat(WorkoutFromPhoto.addsSomething(missing)).isTrue();
        assertThat(photos.describeTheExtras(missing, ITALIAN)).contains("cadenza 172").contains("3 giri")
                .doesNotContain("battito");

        when(laps.withLaps(eq(ATHLETE), any())).thenReturn(java.util.Set.of(fromHealth.getId()));
        fromHealth.setAvgCadence((short) 86);
        assertThat(WorkoutFromPhoto.addsSomething(photos.missingFrom(ATHLETE, fromHealth, theRun())))
                .as("con giri e cadenza gia' suoi non c'e' niente da aggiungere").isFalse();
    }
}
