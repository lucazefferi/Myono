package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;

import app.myono.dto.ActivityDetail;
import app.myono.dto.AthleteProfile;
import app.myono.dto.TelemetrySeries;
import app.myono.model.Accent;
import app.myono.model.Activity;
import app.myono.model.Lifestyle;
import app.myono.model.Sex;
import app.myono.model.SupportedLanguage;
import app.myono.model.TelemetryMetric;
import app.myono.model.Theme;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.TelemetryQueryRepository;

/**
 * Potenza e cadenza arrivano sulla pagina dell'allenamento: nei numeri in alto e nei grafici.
 *
 * <p>Chiesto il 24/09: <i>«potenza e cadenza implementa»</i>. I valori c'erano già tutti - il file
 * {@code .FIT} li porta per ogni secondo, le altre fonti e i due telefoni ne portano la media e il massimo, e
 * la fusione dei doppioni li riempie quando arrivano dopo - ma la pagina mostrava la sola potenza
 * media, e i grafici chiedevano battito, passo e quota. La cadenza di corsa, camminata ed escursione
 * è salvata per gamba (Garmin la scrive così: 88 è un corridore a 176 passi al minuto), e
 * si mostra come la legge chi corre; quella della bici è già quella che sembra.
 */
class PowerAndCadenceReachTheWorkoutPageTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID WORKOUT = UUID.randomUUID();

    private static Activity workout(String sport) {
        Activity activity = new Activity(WORKOUT, ATHLETE, Instant.parse("2026-09-22T17:00:00Z"), sport);
        activity.setSource("FIT_UPLOAD");
        activity.setAvgPowerWatts((short) 250);
        activity.setMaxPowerWatts((short) 410);
        activity.setAvgCadence((short) 88);
        return activity;
    }

    private static ActivityDetail detailOf(Activity activity) {
        return detailOf(activity, mock(ActivityQueryRepository.class));
    }

    private static ActivityDetail detailOf(Activity activity, ActivityQueryRepository queries) {
        return detailOf(activity, queries, false);
    }

    private static ActivityDetail detailOf(Activity activity, ActivityQueryRepository queries, boolean watchJoined) {
        ActivityService activities = mock(ActivityService.class);
        when(activities.requireOwned(WORKOUT, ATHLETE)).thenReturn(activity);
        when(activities.measuredBySomething(ATHLETE, WORKOUT)).thenReturn(watchJoined);
        when(activities.caloriesBroughtBySomething(ATHLETE, WORKOUT)).thenReturn(watchJoined);
        // La regola vera, sul servizio finto: chiede al finto se un dispositivo ha portato le calorie.
        when(activities.caloriesMeasured(eq(ATHLETE), any())).thenCallRealMethod();
        UserService users = mock(UserService.class);
        when(users.getProfile(ATHLETE)).thenReturn(new AthleteProfile("Athlete", "a@b.c",
                LocalDate.of(1990, 5, 1), new BigDecimal("80"), new BigDecimal("180"), (short) 190,
                SupportedLanguage.ITALIAN, Theme.DARK, Accent.ATOMIC, Sex.MALE, Lifestyle.ACTIVE,
                null, null, null, null, null, false, app.myono.model.LookStyle.BENTO, false));
        return new ActivityQueryService(queries,
                mock(TelemetryQueryRepository.class), activities, users,
                mock(HeartRateZoneCalculator.class), mock(app.myono.repository.ActivityLapRepository.class))
                .detail(WORKOUT, ATHLETE);
    }

    /**
     * <b>«Calorie (stima)» solo per le nostre</b> (revisione del 15/11): una riga fatta qui a cui si è unito un orologio
     * resta {@code IN_APP}, e la pagina diceva «stima» sulle calorie dell'orologio. Lo decide l'osservazione di un
     * dispositivo ({@link ActivityService#measuredBySomething}), e una fonte che non è nostra resta misurata.
     */
    @Test
    @DisplayName("le calorie sono misurate se un dispositivo ha osservato l'allenamento, anche su una riga fatta qui")
    void aWatchMakesTheCaloriesMeasured() {
        Activity live = workout("OTHER");
        live.setSource(Activity.SOURCE_IN_APP);
        live.setCalories(640);
        assertThat(detailOf(live, mock(ActivityQueryRepository.class), true).caloriesMeasured()).isTrue();
        assertThat(detailOf(live, mock(ActivityQueryRepository.class), false).caloriesMeasured()).isFalse();
        Activity imported = workout("RUNNING");
        imported.setCalories(700);
        assertThat(detailOf(imported).caloriesMeasured()).as("un .FIT è misurato").isTrue();
    }

    @Test
    @DisplayName("una corsa: potenza media e massima, e la cadenza in passi al minuto, contando i due piedi")
    void aRunShowsPowerAndStepsPerMinute() {
        ActivityDetail run = detailOf(workout("RUNNING"));

        assertThat(run.avgPowerWatts()).isEqualTo(250);
        assertThat(run.maxPowerWatts()).isEqualTo(410);
        assertThat(run.cadenceAsRead()).isEqualTo(176);
        assertThat(run.cadenceUnitKey()).isEqualTo("cadence.unit.steps");
    }

    /**
     * Il nome dell'attività arriva alla pagina, che lo fa titolo (taglio 5, 26/09): lo storico lo taglia
     * con i puntini, e un nome tagliato si può solo se aprendo si legge intero. Letto dalla riga che il
     * controllo di proprietà ha già caricato: nessuna query in più.
     */
    @Test
    @DisplayName("il nome dell'attivita' arriva alla pagina; senza nome resta vuoto")
    void theTitleReachesThePage() {
        Activity named = workout("RUNNING");
        named.setTitle("Corsa facile");
        assertThat(detailOf(named).title()).isEqualTo("Corsa facile");
        assertThat(detailOf(workout("RUNNING")).title()).isNull();
    }

    /**
     * Il record arriva alla pagina (verifica delle regole, M1: «si legge aprendo l'allenamento» era
     * falso). Deciso sull'account intero dalla stessa query dello storico e della cartolina, che torna
     * al massimo quattro righe: una query in più per pagina, non una per riga.
     */
    @Test
    @DisplayName("il record dell'atleta arriva alla pagina; un'attivita' che non lo e' non ne ha")
    void theRecordReachesThePage() {
        ActivityQueryRepository queries = mock(ActivityQueryRepository.class);
        when(queries.personalBests(ATHLETE)).thenReturn(java.util.Map.of(WORKOUT, "10k", UUID.randomUUID(), "5k"));
        ActivityDetail best = detailOf(workout("RUNNING"), queries);
        assertThat(best.personalBest()).isEqualTo("10k");
        assertThat(best.isPersonalBest()).isTrue();

        assertThat(detailOf(workout("RUNNING")).isPersonalBest()).isFalse();
    }

    @Test
    @DisplayName("una bici: la cadenza è quella della pedivella, giri al minuto, e non si raddoppia")
    void aRideShowsRevolutionsPerMinute() {
        ActivityDetail ride = detailOf(workout("CYCLING"));

        assertThat(ride.cadenceAsRead()).isEqualTo(88);
        assertThat(ride.cadenceUnitKey()).isEqualTo("cadence.unit.rpm");
    }

    @Test
    @DisplayName("senza cadenza non c'è un numero da mostrare, e nemmeno una unità")
    void noCadenceIsNoNumber() {
        Activity gym = workout("STRENGTH");
        gym.setAvgCadence(null);

        assertThat(detailOf(gym).cadenceAsRead()).isNull();
    }

    private static TelemetrySeries seriesOf(String sport, TelemetryMetric metric) {
        ActivityService activities = mock(ActivityService.class);
        when(activities.requireOwned(WORKOUT, ATHLETE)).thenReturn(workout(sport));
        TelemetryQueryRepository telemetry = mock(TelemetryQueryRepository.class);
        when(telemetry.readSeries(eq(WORKOUT), eq(ATHLETE), any())).thenReturn(List.of(
                new TelemetryQueryRepository.Sample(0, 86.0),
                new TelemetryQueryRepository.Sample(1, null),
                new TelemetryQueryRepository.Sample(2, 90.0)));
        return new TelemetryQueryService(telemetry, activities, new ConcurrentMapCacheManager())
                .series(WORKOUT, ATHLETE, metric);
    }

    @Test
    @DisplayName("il grafico della cadenza di una corsa è in passi al minuto, e un buco resta un buco")
    void theRunningCadenceChartCountsBothFeet() {
        TelemetrySeries cadence = seriesOf("RUNNING", TelemetryMetric.CADENCE);

        assertThat(cadence.values()).containsExactly(172.0, null, 180.0);
        assertThat(cadence.unit()).isEqualTo("spm");
    }

    @Test
    @DisplayName("quello di una bici resta in giri al minuto, e la potenza resta in watt")
    void theRideAndThePowerChartsAreAsRecorded() {
        TelemetrySeries cadence = seriesOf("CYCLING", TelemetryMetric.CADENCE);
        TelemetrySeries power = seriesOf("RUNNING", TelemetryMetric.POWER);

        assertThat(cadence.values()).containsExactly(86.0, null, 90.0);
        assertThat(cadence.unit()).isEqualTo("rpm");
        assertThat(power.values()).containsExactly(86.0, null, 90.0);
        assertThat(power.unit()).isEqualTo("W");
    }

    @Test
    @DisplayName("il nuoto conta le bracciate: al minuto, senza raddoppiare")
    void aSwimCountsStrokesPerMinute() {
        assertThat(detailOf(workout("SWIMMING")).cadenceUnitKey()).isEqualTo("cadence.unit.perMinute");
        assertThat(seriesOf("SWIMMING", TelemetryMetric.CADENCE).unit()).isEqualTo("/min");
    }
}
