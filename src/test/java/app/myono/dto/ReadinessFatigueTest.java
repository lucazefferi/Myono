package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.Lifestyle;

/**
 * La condizione nuova (07/11), con i casi di Luca: <i>«Sonno buono. Nessun allenamento eseguito nelle scorse 48 o 72 ore,
 * condizione 100%. [...] stima la pesantezza dell'esercizio e si sottrae alla condizione di 100%. Quando l'utente poi sta
 * fermo, gradualmente, ogni tot tempo, la condizione risale piano piano, fino a tornare al 100%. Se nell'arco di 48-72 ore
 * arrivano altri allenamenti, la ritira giù. La condizione massima si raggiunge partendo da un minimo di 10% in 48 ore»</i>;
 * <i>«La condizione non deve essere legata al piano!»</i>; e <i>«deve essere iper personalizzato»</i>.
 *
 * <p>Il caso da cui è partito: l'anello di Davide a 10 per due giorni con «2 / 1 Palestra» e otto ore e tre quarti di sonno.
 */
class ReadinessFatigueTest {

    private static final Instant NOW = Instant.parse("2026-11-07T18:00:00Z");

    private static DashboardSummary with(List<WorkoutCost> costs, RecoveryPace pace) {
        return new DashboardSummary(100, 1.0, List.of(), List.of(), List.of(), DashboardSummary.PlannedWeek.none(),
                ConditionToday.none(), costs, pace);
    }

    private static WorkoutCost endedAgo(Duration ago, double points) {
        return new WorkoutCost(UUID.randomUUID(), NOW.minus(ago), points, WorkoutCost.Basis.EFFORT);
    }

    @Test
    @DisplayName("niente negli ultimi giorni: 100")
    void restedIsAHundred() {
        assertThat(with(List.of(), null).readinessAt(NOW)).isEqualTo(100);
        assertThat(with(List.of(), null).readinessLabel()).isEqualTo("ready");
    }

    @Test
    @DisplayName("da 10 a 100 in 48 ore per l'atleta di riferimento, salendo ogni ora")
    void fromTenToAHundredInTwoDays() {
        DashboardSummary floored = with(List.of(endedAgo(Duration.ZERO, 120)), RecoveryPace.usual());

        assertThat(floored.readinessAt(NOW)).as("appena finito, al pavimento").isEqualTo(10);
        assertThat(floored.readinessAt(NOW.plus(Duration.ofHours(24)))).isEqualTo(55);
        assertThat(floored.readinessAt(NOW.plus(Duration.ofHours(48)))).isEqualTo(100);
        Integer before = null;
        for (int hour = 0; hour <= 48; hour += 4) {
            Integer now = floored.readinessAt(NOW.plus(Duration.ofHours(hour)));
            if (before != null) {
                assertThat(now).as("ora %d", hour).isGreaterThan(before);
            }
            before = now;
        }
    }

    @Test
    @DisplayName("un allenamento nuovo la ritira giù da dove era risalita, non da 100")
    void anotherWorkoutPullsItDownAgain() {
        // Ieri sera 60 punti, risaliti per 24 ore di 45: oggi ne mancano 15; un'ora fa altri 40.
        DashboardSummary twoDays = with(List.of(endedAgo(Duration.ofHours(25), 60), endedAgo(Duration.ofHours(1), 40)),
                RecoveryPace.usual());

        assertThat(twoDays.readinessAt(NOW)).isEqualTo(47);
        assertThat(twoDays.readinessParts()).isNotNull();
    }

    @Test
    @DisplayName("il piano non c'entra: una seduta in più del previsto non porta l'anello a 10 (il caso di Davide)")
    void thePlanDoesNotDecide() {
        DashboardSummary.PlannedWeek twoForOne = new DashboardSummary.PlannedWeek(List.of(
                new DashboardSummary.DisciplineProgress(app.myono.model.SportType.STRENGTH,
                        DashboardSummary.DisciplineProgress.Unit.SESSIONS, 2, 1)));
        DashboardSummary davide = new DashboardSummary(400, 4.0, List.of(), List.of(), List.of(), twoForOne,
                ConditionToday.none(), List.of(endedAgo(Duration.ofHours(20), 45)), RecoveryPace.usual());

        assertThat(davide.readinessAt(NOW)).as("100 - 45 + 20 × 1,875").isEqualTo(93);
    }

    @Test
    @DisplayName("un allenamento di cinque giorni fa non conta più")
    void beyondTheWindow() {
        assertThat(with(List.of(endedAgo(Duration.ofHours(120), 80)), null).readinessAt(NOW)).isEqualTo(100);
    }

    @Test
    @DisplayName("il recupero è suo: a 58 anni e sedentario risale più piano che a 28 e da atleta")
    void theRecoveryIsTheirs() {
        LocalDate today = LocalDate.of(2026, 11, 7);
        RecoveryPace older = RecoveryPace.of(LocalDate.of(1968, 5, 1), Lifestyle.SEDENTARY, today);
        RecoveryPace younger = RecoveryPace.of(LocalDate.of(1998, 5, 1), Lifestyle.ATHLETE, today);
        List<WorkoutCost> sameDay = List.of(endedAgo(Duration.ofHours(24), 80));

        assertThat(older.said()).isEqualTo("slower");
        assertThat(younger.said()).isEqualTo("faster");
        assertThat(RecoveryPace.usual().said()).isEqualTo("usual");
        assertThat(with(sameDay, older).readinessAt(NOW)).isLessThan(with(sameDay, RecoveryPace.usual()).readinessAt(NOW))
                .isLessThan(with(sameDay, younger).readinessAt(NOW));
    }

    @Test
    @DisplayName("lo sforzo detto vince sul cardio, e un «ho dato tutto» costa più di un «tranquillo»")
    void whatTheAthleteSaidDecides() {
        WorkoutCost easy = WorkoutCost.ofEffort(UUID.randomUUID(), NOW, 3600, 2);
        WorkoutCost hard = WorkoutCost.ofEffort(UUID.randomUUID(), NOW, 3600, 10);

        assertThat(easy.points()).isLessThan(20);
        assertThat(hard.points()).isGreaterThan(WorkoutCost.HARD_HOUR).isLessThanOrEqualTo(WorkoutCost.MOST_PER_WORKOUT);
        assertThat(WorkoutCost.ofDuration(UUID.randomUUID(), NOW, 3600, "WALKING").points())
                .as("un'ora di camminata").isLessThan(WorkoutCost.ofDuration(UUID.randomUUID(), NOW, 3600, "HYROX")
                        .points());
    }

    @Test
    @DisplayName("la frase sotto l'anello dice gli allenamenti, o il corpo quando toglie di più")
    void theNoteSaysTheCause() {
        DashboardSummary afterAHardHour = new DashboardSummary(100, 1.0, List.of(), List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), ConditionToday.none(),
                List.of(new WorkoutCost(UUID.randomUUID(), Instant.now().minus(Duration.ofHours(1)), 50,
                        WorkoutCost.Basis.EFFORT)), null);

        assertThat(afterAHardHour.readinessLabel()).isEqualTo("caution");
        assertThat(afterAHardHour.readinessNote()).isEqualTo("fatigue.caution");
    }

    @Test
    @DisplayName("senza niente da cui partire non c'è un numero, invece di uno inventato")
    void nothingToSay() {
        DashboardSummary empty = new DashboardSummary(0, null, List.of(), List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), ConditionToday.none());

        assertThat(empty.readiness()).isNull();
    }

    /**
     * Il commento del coach si riscrive quando la condizione passa da una fascia all'altra (Luca, 17/11). Prima l'impronta
     * prendeva l'anello a decine, e per chi recupera passava una decina ogni due ore: il commento cambiava a caso più
     * volte al giorno (Davide, 17/11: «Bisogna dargli delle regole anche lì»).
     */
    @Test
    @DisplayName("un'ora di riposo in più nella stessa fascia: il commento non si riscrive; una fascia nuova sì")
    void theCoachIsRewrittenOnlyWhenTheBandChanges() {
        DashboardSummary summary = with(List.of(endedAgo(Duration.ZERO, 90)), RecoveryPace.usual());
        int same = 0;
        int moved = 0;
        for (int hour = 0; hour < 24; hour++) {
            Instant one = NOW.plus(Duration.ofHours(hour));
            Instant next = one.plus(Duration.ofHours(1));
            boolean sameBand = DashboardSummary.bandOf(summary.readinessAt(one))
                    .equals(DashboardSummary.bandOf(summary.readinessAt(next)));
            assertThat(summary.factsFingerprintAt(next).equals(summary.factsFingerprintAt(one)))
                    .as("ora %d: stessa fascia, stessa impronta", hour).isEqualTo(sameBand);
            if (sameBand) {
                same++;
            } else {
                moved++;
            }
        }
        assertThat(same).as("ore nella stessa fascia").isPositive();
        assertThat(moved).as("una fascia nuova cambia l'impronta").isPositive();
    }

    /** Davide, 19/11: «è arrivato il sonno, i passi [...] e ancora il messaggio è bloccato». */
    @Test
    @DisplayName("il sonno che arriva cambia l'impronta anche se la fascia resta la stessa")
    void theSleepArrivingMovesTheFingerprint() {
        DashboardSummary without = new DashboardSummary(0, null, List.of(), List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(),
                new ConditionToday(List.of(), java.util.Set.of(ConditionToday.Source.SLEEP)));
        DashboardSummary with = new DashboardSummary(0, null, List.of(), List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), new ConditionToday(List.of(), java.util.Set.of()));

        assertThat(with.factsFingerprintAt(NOW)).isNotEqualTo(without.factsFingerprintAt(NOW));
        assertThat(with.factsFingerprintAt(NOW)).isEqualTo(with.factsFingerprintAt(NOW.plus(Duration.ofHours(1))));
    }

    @Test
    @DisplayName("il foglio della condizione dice ogni allenamento a parole: quanto ha pesato e quanto pesa ancora (21/12)")
    void theSheetSaysEachWorkoutInWords() {
        WorkoutCost hardYesterday = endedAgo(Duration.ofHours(20), 60).named("4x800", "running");
        WorkoutCost lightThisMorning = endedAgo(Duration.ofHours(2), 12).named(null, "STRENGTH");
        WorkoutCost mediumThreeDaysAgo = endedAgo(Duration.ofHours(70), 30).named("Lento", "running");

        var counted = with(List.of(lightThisMorning, hardYesterday, mediumThreeDaysAgo), RecoveryPace.usual())
                .countedWorkoutsAt(NOW);

        assertThat(counted).extracting(DashboardSummary.CountedWorkout::title).as("dal più recente, e il lento di 70 ore fa non c'è: è recuperato (30/12)")
                .containsExactly(null, "4x800");
        assertThat(counted).extracting(DashboardSummary.CountedWorkout::weight).containsExactly(
                DashboardSummary.CountedWorkout.Weight.VERY_LIGHT, DashboardSummary.CountedWorkout.Weight.MAXIMAL);
        assertThat(counted).extracting(DashboardSummary.CountedWorkout::left).as("60 - 20 ore di recupero: 22 restano")
                .containsExactly(DashboardSummary.CountedWorkout.Left.STILL,
                        DashboardSummary.CountedWorkout.Left.MOSTLY_BACK);
        assertThat(counted.get(0).sportKey()).isEqualTo("strength");
        assertThat(counted.get(0).iconName()).isEqualTo("sport-strength");
    }

    /** Two sessions close together are recovered one after the other, so the sheet must not say «hai recuperato tutto» yet (30/12). */
    @Test
    @DisplayName("finché l'anello toglie qualcosa per gli allenamenti, l'ultimo resta nel foglio")
    void theSheetNeverSaysRecoveredBeforeTheRing() {
        DashboardSummary close = with(List.of(endedAgo(Duration.ofHours(33), 60).named("Prima", "running"),
                endedAgo(Duration.ofHours(32), 60).named("Dopo", "running")), RecoveryPace.usual());

        assertThat(close.countedWorkoutsAt(NOW)).singleElement().satisfies(last -> {
            assertThat(last.title()).isEqualTo("Dopo");
            assertThat(last.recovered()).isEqualTo(95);
            assertThat(last.left()).isEqualTo(DashboardSummary.CountedWorkout.Left.MOSTLY_BACK);
        });
        assertThat(close.countedWorkoutsAt(NOW.plus(Duration.ofHours(60)))).isEmpty();
    }

    @Test
    @DisplayName("il foglio disegna il peso a pallini e il recupero a barra, senza numeri scritti (21/12, mock confermato)")
    void theSheetDrawsTheWeightAndTheRecovery() {
        WorkoutCost hardYesterday = endedAgo(Duration.ofHours(20), 60).named("4x800", "running");
        WorkoutCost lightThisMorning = endedAgo(Duration.ofHours(2), 12).named(null, "STRENGTH");
        WorkoutCost mediumThreeDaysAgo = endedAgo(Duration.ofHours(70), 30).named("Lento", "running");

        var counted = with(List.of(lightThisMorning, hardYesterday, mediumThreeDaysAgo), RecoveryPace.usual())
                .countedWorkoutsAt(NOW);

        assertThat(counted).extracting(DashboardSummary.CountedWorkout::dots)
                .as("26/12, a cinque: un'ora dura cinque, mezza tre, un quinto di ora dura uno")
                .containsExactly(1, 5);
        assertThat(counted).extracting(DashboardSummary.CountedWorkout::recovered)
                .as("la parte recuperata, a passi di 5 per la barra: 3,8 di 12, 38 di 60")
                .containsExactly(30, 65);
    }
}
