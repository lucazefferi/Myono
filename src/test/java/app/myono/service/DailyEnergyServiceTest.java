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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteProfile;
import app.myono.dto.DailyEnergy;
import app.myono.model.SportType;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.ActivityQueryRepository.TrainedEnergy;

/**
 * The "energy out today" tile, and the reason it used to be stuck.
 *
 * <p>The complaint was a number that never moved: an athlete who synced an outside service saw their resting
 * metabolism, and only their resting metabolism, every day however much they trained. The cause was
 * not in the arithmetic. That service's bulk list of activities returned summary
 * objects, and a summary object had no {@code calories} field — only the per-activity detail
 * endpoint did. So every synced workout was stored with a null calorie figure and summed, in SQL,
 * as nothing at all.
 *
 * <p>A run that happened did not cost zero calories. What follows is the rule that replaced it: use
 * the provider's figure wherever there is one, estimate the rest from the sport and the athlete's
 * weight, and never call a part-estimated total measured.
 *
 * <p><b>And count the active part only.</b> A workout's calories are stored as a total, the way a
 * watch gives them — Garmin's 364 "calorie totali" for a gym session — and a total contains the
 * resting cost of those minutes, which the nutrition target already holds. So the tile takes the
 * resting cost of the workout's own minutes off each figure: {@link #RESTING_HOUR}, computed from
 * the same profile rather than typed, because the profile's age moves with the calendar.
 */
class DailyEnergyServiceTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    /** What a synced workout's source column says: something outside this application measured it. */
    private static final String WATCH = "WATCH";

    private ActivityQueryRepository activities;
    private AthleteClock clock;
    private HealthStepsService phone;
    private DailyEnergyService service;

    /** 80 kg, so the arithmetic below is easy to check by hand. */
    private static final AthleteProfile PROFILE = new AthleteProfile(
            "Tester", "tester@example.com", LocalDate.of(1990, 1, 1),
            new BigDecimal("80"), new BigDecimal("180"), null,
            null, null, null, null, null, null, null, null, null, null, app.myono.model.LookStyle.BENTO, false);

    /** The resting cost of an hour for {@link #PROFILE}: Mifflin × 1.2, by the minute, × 60. */
    private static final double RESTING_HOUR = RestingMetabolism.baseKcalPerMinute(PROFILE) * 60;

    private static int active(int total) {
        return (int) Math.max(0, Math.round(total - RESTING_HOUR));
    }

    @BeforeEach
    void setUp() {
        activities = mock(ActivityQueryRepository.class);
        clock = mock(AthleteClock.class);
        when(clock.startOfDayOfEating(org.mockito.ArgumentMatchers.nullable(AthleteProfile.class)))
                .thenReturn(Instant.parse("2026-08-01T01:00:00Z"));
        when(clock.zoneOf(org.mockito.ArgumentMatchers.nullable(AthleteProfile.class))).thenReturn(java.time.ZoneId.of("Europe/Rome"));
        phone = mock(HealthStepsService.class);
        when(clock.dayOfEating(any(AthleteProfile.class))).thenReturn(java.time.LocalDate.parse("2026-08-01"));
        when(clock.dayOfEating(any(java.util.UUID.class))).thenReturn(java.time.LocalDate.parse("2026-08-01"));
        service = new DailyEnergyService(activities, new WorkoutEnergyEstimate(), clock, phone);
    }

    @Test
    @DisplayName("a workout the provider priced is counted from the provider's figure, active part")
    void aMeasuredWorkoutIsUsedAsIs() {
        given(new TrainedEnergy(SportType.RUNNING, 3600, 700, WATCH, null, null));

        DailyEnergy energy = service.today(ATHLETE, PROFILE);

        assertThat(energy.trainedKcal()).isEqualTo(active(700));
        assertThat(energy.isApproximate()).isFalse();
    }

    @Test
    @DisplayName("a workout a watch returned without calories is estimated, not counted as zero")
    void aWorkoutWithoutCaloriesIsEstimated() {
        given(new TrainedEnergy(SportType.RUNNING, 3600, null, WATCH, null, null));

        DailyEnergy energy = service.today(ATHLETE, PROFILE);

        // 8.3 MET x 3.5 x 80 kg / 200 = 11.62 kcal/min, one hour: 697 in total, then the active part.
        assertThat(energy.trainedKcal()).isEqualTo(active(697));
    }

    @Test
    @DisplayName("and it is labelled an estimate, because it is one")
    void anEstimatedWorkoutMakesTheTotalApproximate() {
        given(new TrainedEnergy(SportType.RUNNING, 3600, null, WATCH, null, null));

        assertThat(service.today(ATHLETE, PROFILE).isApproximate()).isTrue();
    }

    @Test
    @DisplayName("one measured workout does not launder an estimated one beside it")
    void aPartlyEstimatedDayIsStillApproximate() {
        given(new TrainedEnergy(SportType.CYCLING, 3600, 500, WATCH, null, null),
              new TrainedEnergy(SportType.STRENGTH, 3600, null, WATCH, null, null));

        DailyEnergy energy = service.today(ATHLETE, PROFILE);

        // 500 measured on the bike, plus 3.5 MET x 3.5 x 80 / 200 x 60 minutes in the gym, each
        // without the resting cost of its hour.
        assertThat(energy.trainedKcal()).isEqualTo(active(500) + active(294));
        assertThat(energy.isApproximate())
                .as("half of this total is our own guess and the athlete eats against it")
                .isTrue();
    }

    @Test
    @DisplayName("running is not priced as an hour of curls")
    void theSportDecidesTheRate() {
        given(new TrainedEnergy(SportType.RUNNING, 3600, null, WATCH, null, null));
        int running = service.today(ATHLETE, PROFILE).trainedKcal();

        given(new TrainedEnergy(SportType.STRENGTH, 3600, null, WATCH, null, null));
        int lifting = service.today(ATHLETE, PROFILE).trainedKcal();

        assertThat(running).isGreaterThan(lifting);
    }

    @Test
    @DisplayName("without a weight there is no estimate and no invented total")
    void noWeightMeansNoEstimate() {
        given(new TrainedEnergy(SportType.RUNNING, 3600, null, WATCH, null, null));

        DailyEnergy energy = service.today(ATHLETE, null);

        assertThat(energy.trainedKcal()).isZero();
        assertThat(energy.hasTraining()).isFalse();
    }

    @Test
    @DisplayName("a day with no training is zero, and zero is not an estimate")
    void anEmptyDayIsZero() {
        given();

        DailyEnergy energy = service.today(ATHLETE, PROFILE);

        assertThat(energy.trainedKcal()).isZero();
        assertThat(energy.hasTraining()).isFalse();
        assertThat(energy.isApproximate())
                .as("nothing was recorded, so there is nothing to qualify - marking a zero as an "
                        + "estimate is noise on a tile people read every morning")
                .isFalse();
    }

    @Test
    @DisplayName("the resting cost of the workout's minutes is not counted twice")
    void restingMetabolismIsNotIncluded() {
        given(new TrainedEnergy(SportType.RUNNING, 3600, 700, WATCH, null, null));

        // The tile read 1789 for days on end, and the reason was that 1789 was Mifflin-St Jeor over
        // this athlete's weight, height, age and sex - a constant. It is training only since then;
        // and "training" means what it cost on top of standing still, because the target the card
        // measures against already contains resting. A watch's total does not: Garmin's 364 for a
        // gym session held about 150 of resting.
        int tile = service.today(ATHLETE, PROFILE).trainedKcal();
        assertThat(tile)
                .as("training only, and only the active part of it")
                .isEqualTo(active(700))
                .isLessThan(700);
    }

    /**
     * A gym session tracked here carries a calorie figure too, and that figure is ours: the tracker
     * writes the same MET estimate when the session is saved. Reading "there is a number in the
     * column" as "a device measured it" meant a day of nothing but gym work was presented as
     * measured, with no estimate marker, on the tile the athlete eats against.
     */
    @Test
    @DisplayName("our own stored figure is still our own figure")
    void anInAppWorkoutIsNeverMeasured() {
        given(new TrainedEnergy(SportType.STRENGTH, 3600, 294, "IN_APP", null, null));

        DailyEnergy energy = service.today(ATHLETE, PROFILE);

        assertThat(energy.trainedKcal()).isEqualTo(active(294));
        assertThat(energy.isApproximate())
                .as("the tracker wrote that number from this same equation")
                .isTrue();
    }

    /**
     * Scan S-068: a workout written by hand stores calories too, and those are ours as well -
     * worked out from what was typed. Only IN_APP was named, so the tile lost «Stima» on a day of
     * hand-written runs.
     */
    @Test
    @DisplayName("una seduta scritta a mano resta una stima")
    void aHandWrittenWorkoutIsNeverMeasured() {
        given(new TrainedEnergy(SportType.RUNNING, 3600, 640, "MANUAL", 10_000.0, null));

        assertThat(service.today(ATHLETE, PROFILE).isApproximate()).isTrue();
    }

    /**
     * The figure a session tracked here stored is the one that counts. It was ignored and priced
     * again at MET × minutes, so the estimate from the sets actually done never reached the tile.
     */
    @Test
    @DisplayName("una seduta fatta qui conta con la stima salvata, non con i minuti")
    void anInAppWorkoutUsesItsStoredEstimate() {
        given(new TrainedEnergy(SportType.STRENGTH, 3600, 450, "IN_APP", null, null));

        assertThat(service.today(ATHLETE, PROFILE).trainedKcal())
                .as("450 salvate, non 294 ricalcolate a MET per un'ora")
                .isEqualTo(active(450));
    }

    /**
     * <i>«Per la corsa possiamo usare lo stesso metodo senza un wearable, o ne serve uno
     * diverso?»</i> Diverso: correre costa quasi lo stesso a ogni metro, qualunque sia il ritmo
     * (ACSM, circa 1 kcal per kg per km). Il MET per minuti sbagliava nel verso peggiore — sulla
     * stessa distanza, chi andava piu' piano risultava consumare di piu'.
     */
    @Test
    @DisplayName("una corsa senza calorie costa per i km, non per i minuti")
    void aRunIsPricedByTheRoad() {
        given(new TrainedEnergy(SportType.RUNNING, 50 * 60, null, WATCH, 10_000.0, null));
        int veloce = service.today(ATHLETE, PROFILE).trainedKcal();
        given(new TrainedEnergy(SportType.RUNNING, 60 * 60, null, WATCH, 10_000.0, null));
        int lenta = service.today(ATHLETE, PROFILE).trainedKcal();

        assertThat(Math.abs(veloce - lenta))
                .as("10 km a 5:00 e a 6:00 costano quasi uguale: la strada e' la stessa")
                .isLessThan(veloce / 10);
        assertThat(lenta)
                .as("circa 1 kcal per kg per km: 80 kg, 10 km")
                .isBetween(700, 900);
    }

    @Test
    @DisplayName("la salita costa, e camminare costa circa la meta' di correre")
    void theClimbAndTheWalk() {
        given(new TrainedEnergy(SportType.HIKING, 3 * 3600, null, WATCH, 12_000.0, null));
        int piana = service.today(ATHLETE, PROFILE).trainedKcal();
        given(new TrainedEnergy(SportType.HIKING, 3 * 3600, null, WATCH, 12_000.0, 800.0));
        int salita = service.today(ATHLETE, PROFILE).trainedKcal();
        assertThat(salita).as("800 m di dislivello").isGreaterThan(piana + 200);

        given(new TrainedEnergy(SportType.WALKING, 60 * 60, null, WATCH, 5_000.0, null));
        int cammino = service.today(ATHLETE, PROFILE).trainedKcal();
        given(new TrainedEnergy(SportType.RUNNING, 30 * 60, null, WATCH, 5_000.0, null));
        int corsa = service.today(ATHLETE, PROFILE).trainedKcal();
        assertThat(cammino).isLessThan(corsa);
    }

    /**
     * S-080: la spesa dell'allenamento si conta dall'inizio della giornata alimentare, come i pasti,
     * e non da mezzanotte. All'01:30 un allenamento della sera prima è ancora di oggi per il monitor.
     */
    @Test
    @DisplayName("training counts from the start of the day of eating, the same boundary as the meals")
    void trainingCountsFromTheDayOfEating() {
        given();

        service.today(ATHLETE, PROFILE);

        org.mockito.Mockito.verify(activities).energyBetween(ATHLETE, Instant.parse("2026-08-01T01:00:00Z"), Instant.parse("2026-08-02T01:00:00Z"));
    }

    private void given(TrainedEnergy... rows) {
        when(activities.energyBetween(eq(ATHLETE), any(), any())).thenReturn(List.of(rows));
    }

    // ---------- la giornata dal telefono (Luca, 20/10) ----------

    private void phoneSays(int active, Integer basal) {
        when(phone.energyOf(ATHLETE, LocalDate.parse("2026-08-01")))
                .thenReturn(java.util.Optional.of(new app.myono.repository.HealthStepsRepository.DayEnergy(active, basal)));
    }

    @Test
    @DisplayName("senza telefono e senza allenamenti: zero, degli allenamenti, e niente in attesa")
    void noPhoneNoWorkout() {
        given();

        DailyEnergy energy = service.today(ATHLETE, PROFILE);

        assertThat(energy.trainedKcal()).isZero();
        assertThat(energy.hasTraining()).isFalse();
        assertThat(energy.wholeDay()).isFalse();
        assertThat(energy.waiting()).isFalse();
    }

    @Test
    @DisplayName("con il telefono e senza allenamenti: le attive e il riposo della giornata, misurati")
    void thePhonesDay() {
        given();
        phoneSays(420, 1350);

        DailyEnergy energy = service.today(ATHLETE, PROFILE);

        assertThat(energy.wholeDay()).isTrue();
        assertThat(energy.trainedKcal()).as("le attive del giorno, quelle che il monitor toglie").isEqualTo(420);
        assertThat(energy.basalKcal()).isEqualTo(1350);
        assertThat(energy.totalKcal()).isEqualTo(1770);
        assertThat(energy.hasTraining()).isTrue();
        assertThat(energy.isApproximate()).isFalse();
    }

    @Test
    @DisplayName("con il telefono e un allenamento: quello del telefono è già dentro, uno che non ha visto si aggiunge")
    void aWorkoutThePhoneDidNotSeeIsAdded() {
        given(new TrainedEnergy(SportType.WALKING, 1800, 150, "HEALTHKIT", null, null, true),
                new TrainedEnergy(SportType.RUNNING, 3600, 700, WATCH, null, null, false));
        phoneSays(420, 1350);

        DailyEnergy energy = service.today(ATHLETE, PROFILE);

        assertThat(energy.trainedKcal()).as("la camminata del telefono no, la corsa dell'orologio sì")
                .isEqualTo(420 + active(700));
        assertThat(energy.totalKcal()).isEqualTo(420 + active(700) + 1350);
        assertThat(energy.isApproximate()).isFalse();
    }

    /**
     * Davide, 20/11, con Apple Salute e Garmin Connect accanto a Myono: la palestra registrata con il Garmin arriva da Salute
     * con 472 kcal in 69 minuti, ma le «Dispendio calorie attive» di Salute per tutta la giornata sono 264 - Salute tiene, per
     * ogni minuto, una fonte sola, e le calorie della seduta non ci sono. Myono le dava per incluse e non le contava: le attive
     * di oggi dicevano 261, meno della seduta da sola. La giornata del telefono non può valere meno degli allenamenti che il
     * telefono stesso ha portato.
     */
    @Test
    @DisplayName("le attive del giorno non valgono meno dell'allenamento arrivato dal telefono")
    void theDayIsNotLessThanThePhonesOwnWorkout() {
        given(new TrainedEnergy(SportType.STRENGTH, 69 * 60, 472, "HEALTHKIT", null, null, true));
        phoneSays(264, 1235);

        DailyEnergy energy = service.today(ATHLETE, PROFILE);

        int workout = (int) Math.max(0, Math.round(472 - RESTING_HOUR * 69 / 60.0));
        assertThat(workout).as("la prova ha senso solo se la seduta supera la giornata").isGreaterThan(264);
        assertThat(energy.trainedKcal()).isEqualTo(workout);
        assertThat(energy.totalKcal()).isEqualTo(workout + 1235);
    }

    /**
     * Davide, 21/11, «Calorie attive sballate»: la corsa del Garmin da 574 kcal in 38 minuti arriva da Salute, e questa volta
     * Salute l'ha già contata nella giornata (864 attive; Garmin, per tutto il giorno, 808). Con la somma della sera prima
     * Myono diceva 1381: la giornata resta la giornata.
     */
    @Test
    @DisplayName("una corsa che Salute ha già contato non si somma alla giornata")
    void aRunAlreadyInTheDayIsNotAddedAgain() {
        given(new TrainedEnergy(SportType.RUNNING, 38 * 60 + 13, 574, "HEALTHKIT", 7000.0, null, true));
        phoneSays(864, 1360);

        DailyEnergy energy = service.today(ATHLETE, PROFILE);

        assertThat(energy.trainedKcal()).isEqualTo(864);
        assertThat(energy.totalKcal()).isEqualTo(864 + 1360);
    }

    /** La revisione del 20/11: il pavimento si fa con le calorie misurate, non con la nostra stima mostrata come misura. */
    @Test
    @DisplayName("una seduta del telefono senza calorie, stimata qui, non alza le attive del giorno")
    void anEstimatedPhoneWorkoutIsNotTheFloor() {
        given(new TrainedEnergy(SportType.STRENGTH, 69 * 60, null, "HEALTHKIT", null, null, true));
        phoneSays(100, 1235);

        DailyEnergy energy = service.today(ATHLETE, PROFILE);

        assertThat(energy.trainedKcal()).isEqualTo(100);
        assertThat(energy.isApproximate()).isFalse();
    }

    /**
     * Davide, 27/11: la palestra fatta con «Esegui» e registrata dal Garmin. Prima che il Garmin arrivasse da Salute le
     * attive del giorno erano 384 (le 184 del telefono più la seduta); arrivato, la seduta si è unita all'allenamento del
     * Garmin, è diventata «dal telefono» ma è rimasta della fonte di Myono, quindi stimata: né sopra la giornata né come
     * suo pavimento, e le attive sono scese alle 184 del telefono. Le calorie sono quelle del Garmin, e la seduta vale
     * come misurata.
     */
    @Test
    @DisplayName("una seduta di Myono unita all'orologio arrivato da Salute vale come misurata")
    void aSessionJoinedByTheWatchIsMeasured() {
        given(new TrainedEnergy(SportType.STRENGTH, 83 * 60 + 28, 415, app.myono.model.Activity.SOURCE_IN_APP, null, null,
                true, true));
        phoneSays(184, 1451);

        DailyEnergy energy = service.today(ATHLETE, PROFILE);

        int workout = (int) Math.max(0, Math.round(415 - RESTING_HOUR * (83 * 60 + 28) / 3600.0));
        assertThat(workout).as("la prova ha senso solo se la seduta supera la giornata del telefono").isGreaterThan(184);
        assertThat(energy.trainedKcal()).isEqualTo(workout);
        assertThat(energy.isApproximate()).isFalse();
    }

    @Test
    @DisplayName("un allenamento aggiunto con la nostra stima fa dire «stima» alla giornata")
    void anEstimatedWorkoutMarksTheDay() {
        given(new TrainedEnergy(SportType.STRENGTH, 3600, null, app.myono.model.Activity.SOURCE_IN_APP, null, null, false));
        phoneSays(300, null);

        DailyEnergy energy = service.today(ATHLETE, PROFILE);

        assertThat(energy.wholeDay()).isTrue();
        assertThat(energy.isApproximate()).isTrue();
        assertThat(energy.basalKcal()).as("il telefono non ha mandato il riposo").isZero();
    }

    @Test
    @DisplayName("il telefono manda la giornata ma oggi non è arrivata: gli allenamenti, e la carta lo dice")
    void todaysDayIsLate() {
        given(new TrainedEnergy(SportType.RUNNING, 3600, 700, WATCH, null, null));
        when(phone.sendsEnergy(ATHLETE, LocalDate.parse("2026-08-01"))).thenReturn(true);

        DailyEnergy energy = service.today(ATHLETE, PROFILE);

        assertThat(energy.wholeDay()).isFalse();
        assertThat(energy.waiting()).isTrue();
        assertThat(energy.trainedKcal()).isEqualTo(active(700));
    }
}
