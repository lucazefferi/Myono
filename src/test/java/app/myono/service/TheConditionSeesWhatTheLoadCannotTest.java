package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ConditionToday;
import app.myono.dto.ConditionToday.Reason;
import app.myono.dto.ConditionToday.Source;
import app.myono.dto.InstantEnergy.State;
import app.myono.dto.DailyCheckInView;
import app.myono.dto.DashboardSummary;
import app.myono.repository.HealthStepsRepository.StepsAverage;

/**
 * La condizione completa (Luca, 29/10: <i>«Condizione deve sempre considerare anche sonno, check-up, trend passi e macro
 * assunti»</i>), con i numeri approvati lo stesso giorno: {@code docs/lavoro/SETTIMANA-ADATTIVA.md} §3.0. Le righe della
 * fase B0 del piano, una per prova. Dal 07/11 al 30/12 senza i pasti, e con i dolori e gli infortuni (Luca: «In assenza di dolori,
 * infortuni [...] le calorie lasciamole fuori»).
 */
class TheConditionSeesWhatTheLoadCannotTest {

    private static final LocalDate YESTERDAY = LocalDate.of(2026, 10, 28);

    private static DailyCheckInView checkUp(int sleep, int fatigue, int soreness) {
        return new DailyCheckInView(YESTERDAY.plusDays(1), sleep, fatigue, soreness, 2, 3, Set.of(), null,
                Instant.now());
    }

    private static ConditionToday of(Integer sleepMinutes, DailyCheckInView checkUp, StepsAverage lastThree,
            StepsAverage usual, int worstPain, boolean injured) {
        return Condition.of(sleepMinutes, checkUp, YESTERDAY.plusDays(1), lastThree, usual, worstPain, injured,
                null);
    }

    private static ConditionToday withEnergy(State energy) {
        return Condition.of(480, checkUp(4, 1, 1), YESTERDAY.plusDays(1), null, null, 0, false, energy);
    }

    /** 30/12, Davide: «Energia verde -0 condizione, arancione -5, rossa -10. Grigia -0». */
    @Test
    @DisplayName("l'energia: gialla toglie 5, rossa 10, verde e grigia niente")
    void theEnergyWeighs() {
        assertThat(withEnergy(State.READY).points()).isZero();
        assertThat(withEnergy(State.LOW).points()).isEqualTo(5);
        assertThat(withEnergy(State.EMPTY).points()).isEqualTo(10);
        assertThat(withEnergy(State.UNKNOWN).points()).isZero();
        assertThat(withEnergy(State.UNKNOWN).missing()).as("l'impronta dei consigli legge le fonti che mancano").doesNotContain(
                Source.SLEEP).isEqualTo(withEnergy(null).missing());
        assertThat(rested(withEnergy(State.EMPTY)).readiness()).isEqualTo(90);
        assertThat(Condition.forThePrompt(withEnergy(State.LOW))).contains("ate less than was burned yesterday and today (-5)");
        assertThat(Condition.forThePrompt(withEnergy(State.EMPTY))).contains("ate much less than was burned").contains("(-10)");
    }

    /**
     * 01/12, Davide: il sonno non arrivato e il check-up di oggi «Da fare», e «Cosa ho guardato» diceva il sonno «in ordine»:
     * la qualità era quella del check-up di ieri, cioè la notte di due giorni fa. La fatica e l'indolenzimento di ieri
     * valgono ancora (48 ore, regola di Davide); il sonno no, e il check-up si sa che non è di oggi.
     */
    @Test
    @DisplayName("il check-up di ieri: la fatica conta ancora, il sonno detto lì no, e si sa che non è di oggi")
    void yesterdaysCheckUpSaysNothingOfLastNight() {
        DailyCheckInView yesterdays = new DailyCheckInView(YESTERDAY, 1, 4, 2, 2, 3, Set.of(), null, Instant.now());

        ConditionToday today = of(null, yesterdays, null, null, 0, false);

        assertThat(today.reasons()).containsExactly(Reason.FATIGUE_4);
        assertThat(today.missing()).contains(Source.SLEEP).doesNotContain(Source.CHECK_UP);
        assertThat(today.checkUpToday()).isFalse();
        assertThat(of(null, checkUp(1, 4, 2), null, null, 0, false).checkUpToday()).isTrue();
    }

    @Test
    @DisplayName("una notte da 5 h 30' toglie 10, e la qualità del check-up non si conta sopra")
    void aShortNight() {
        ConditionToday today = of(330, checkUp(1, 2, 2), null, null, 0, false);

        assertThat(today.reasons()).containsExactly(Reason.SLEEP_UNDER_6);
        assertThat(today.points()).isEqualTo(10);
    }

    @Test
    @DisplayName("senza il telefono, la qualità del sonno del check-up: 2 toglie 5, 1 toglie 10")
    void theCheckUpSleepWithoutThePhone() {
        assertThat(of(null, checkUp(2, 2, 2), null, null, 0, false).points()).isEqualTo(5);
        assertThat(of(null, checkUp(1, 2, 2), null, null, 0, false).points()).isEqualTo(10);
        assertThat(of(null, checkUp(3, 2, 2), null, null, 0, false).points()).isZero();
    }

    @Test
    @DisplayName("fatica 5 toglie 10, fatica 4 toglie 5, l'indolenzimento da 4 toglie 5")
    void fatigueAndSoreness() {
        assertThat(of(480, checkUp(4, 5, 2), null, null, 0, false).reasons()).containsExactly(Reason.FATIGUE_5);
        assertThat(of(480, checkUp(4, 4, 4), null, null, 0, false).reasons())
                .containsExactly(Reason.FATIGUE_4, Reason.SORENESS);
    }

    @Test
    @DisplayName("tre giorni oltre il 150% dei passi soliti e sopra 15.000: −5; sotto i 15.000 niente")
    void theStepsTrend() {
        assertThat(of(480, null, new StepsAverage(16_500, 3), new StepsAverage(10_000, 28), 0, false).reasons())
                .containsExactly(Reason.STEPS_SPIKE);
        assertThat(of(480, null, new StepsAverage(14_000, 3), new StepsAverage(8_000, 28), 0, false).reasons())
                .isEmpty();
    }

    @Test
    @DisplayName("i pasti di ieri non tolgono niente e non mancano (07/11): la condizione non li conta più")
    void theMealsAreLeftOut() {
        ConditionToday today = of(480, null, null, null, 0, false);

        assertThat(today.points()).isZero();
        assertThat(today.missing()).containsExactlyInAnyOrder(Source.CHECK_UP, Source.STEPS);
    }

    /**
     * 01/12, Luca: «ogni punto di dolore toglie [...] 3 punti dalla condizione totale», «e infortunio deve rimanere come prima».
     * Fino ad allora un dolore da 3 a 5 toglieva 5 e uno da 6 ne toglieva 10, dentro al tetto dei trenta.
     */
    @Test
    @DisplayName("un dolore aperto toglie 3 punti per grado, fuori dal tetto; un infortunio aperto toglie 10, come prima")
    void painsAndInjuries() {
        assertThat(of(480, null, null, null, 2, false).reasons()).containsExactly(Reason.PAIN_MILD);
        assertThat(of(480, null, null, null, 2, false).points()).isEqualTo(6);
        assertThat(of(480, null, null, null, 3, false).reasons()).containsExactly(Reason.PAIN_MODERATE);
        assertThat(of(480, null, null, null, 6, false).reasons()).containsExactly(Reason.PAIN_STRONG);
        assertThat(of(480, null, null, null, 8, false).points()).as("il polpaccio di Davide").isEqualTo(24);
        assertThat(of(480, null, null, null, 0, true).reasons()).containsExactly(Reason.INJURY);
        assertThat(of(480, null, null, null, 0, true).points()).isEqualTo(10);
        assertThat(of(480, null, null, null, 7, true).points()).isEqualTo(31);
        assertThat(of(480, null, null, null, 0, false).points()).isZero();
        // Il dolore sta fuori dal tetto dei trenta: un 10 con la notte corta, la fatica e i passi toglie 30 più 30.
        assertThat(new ConditionToday(List.of(Reason.SLEEP_UNDER_5, Reason.FATIGUE_5, Reason.STEPS_SPIKE, Reason.INJURY,
                Reason.PAIN_STRONG), Set.of(), null, true, 10).points()).isEqualTo(60);
    }

    @Test
    @DisplayName("tutto insieme, tranne il dolore, non toglie oltre 30; il dolore si aggiunge (01/12)")
    void neverMoreThanThirty() {
        ConditionToday today = of(240, checkUp(1, 5, 5), new StepsAverage(20_000, 3), new StepsAverage(9_000, 28),
                8, true);

        assertThat(today.reasons().stream().mapToInt(Reason::points).sum()).isGreaterThan(30);
        assertThat(today.points()).as("30 dal resto, 24 dal dolore a 8").isEqualTo(54);
    }

    @Test
    @DisplayName("senza telefono né check-up l'anello è il carico di oggi")
    void nothingKnownIsTheLoad() {
        ConditionToday today = of(null, null, null, null, 0, false);

        assertThat(today.points()).isZero();
        assertThat(today.missing()).containsExactlyInAnyOrder(Source.values());
    }

    @Test
    @DisplayName("l'anello toglie la condizione dal carico, e non scende sotto 10")
    void theRingSubtractsIt() {
        ConditionToday ten = new ConditionToday(List.of(Reason.SLEEP_UNDER_6), Set.of());

        assertThat(rested(ten).readiness()).isEqualTo(90);
        assertThat(rested(ten).readinessParts().body()).isEqualTo(10);
        assertThat(rested(ConditionToday.none()).readiness()).isEqualTo(100);
    }

    @Test
    @DisplayName("quando il corpo toglie più degli allenamenti, la frase sotto lo dice")
    void theSentenceNamesTheBody() {
        ConditionToday thirty = new ConditionToday(
                List.of(Reason.SLEEP_UNDER_5, Reason.FATIGUE_5, Reason.STEPS_SPIKE), Set.of());

        assertThat(rested(thirty).readiness()).isEqualTo(70);
        assertThat(rested(thirty).readinessNote()).isEqualTo("body.good");
    }

    /**
     * 01/12, Davide con il polpaccio a 8: l'anello a 83 diceva «Pronto a spingere», e sotto «Hai recuperato: puoi allenarti
     * come vuoi» con la seduta di qualità «il giorno giusto». Il dolore toglie i suoi 10 punti (Davide), e la parola, la
     * frase e il consiglio non sono più quelli di chi è pronto.
     */
    @Test
    @DisplayName("un dolore forte aperto: a 90 la condizione non è «Ottima», al più «Buona»")
    void aStrongPainIsNeverReady() {
        // Con il polpaccio a 6 il dolore toglie 18: da 100 a 82, ancora nella fascia di chi è pronto, e la parola non lo dice.
        DashboardSummary hurting = rested(new ConditionToday(List.of(Reason.PAIN_STRONG), Set.of(), null, true, 6));

        assertThat(hurting.readiness()).as("tre punti per grado").isEqualTo(82);
        assertThat(hurting.readinessLabel()).isEqualTo("good");
        assertThat(hurting.readinessNote()).isEqualTo("body.good");
        assertThat(rested(new ConditionToday(List.of(Reason.PAIN_MODERATE), Set.of(), null, true, 3)).readinessLabel())
                .as("un dolore medio non cambia la parola").isEqualTo("ready");
        assertThat(rested(new ConditionToday(List.of(Reason.PAIN_STRONG), Set.of(), null, true, 10)).readiness())
                .as("un 10 da 80 porterebbe a 50; da 100 a 70").isEqualTo(70);
    }

    /** Revisione del 01/12: l'impronta dei consigli segue la parola dell'anello, o il consiglio di chi è pronto restava. */
    @Test
    void theAdviceFollowsTheRingWord() {
        // Lo stesso punteggio (il dolore qui non toglie punti), una parola diversa.
        DashboardSummary ready = rested(new ConditionToday(List.of(), Set.of(), null, true, 0));
        DashboardSummary hurting = rested(new ConditionToday(List.of(Reason.PAIN_STRONG), Set.of(), null, true, 0));

        assertThat(hurting.readiness()).isEqualTo(ready.readiness());
        assertThat(hurting.factsFingerprint()).isNotEqualTo(ready.factsFingerprint());
    }

    @Test
    @DisplayName("il coach legge cosa la condizione ha tolto e cosa non sapeva, e che è già dentro al numero")
    void theCoachReadsTheSameFigure() {
        String line = Condition.forThePrompt(new ConditionToday(List.of(Reason.SLEEP_UNDER_6, Reason.PAIN_MODERATE),
                Set.of(Source.CHECK_UP), null, false, 4));

        assertThat(line).contains("takes off 22 for what training cannot see (at most 30 for everything but pain and fever, and 3 for")
                .contains("slept under 6 hours last night (-10)")
                .contains("an open pain, moderate, 4/10 (-12)")
                .contains("not known today, so it takes nothing off: check-up")
                .contains("already inside the readiness score");
    }

    /** Una settimana nella norma e niente negli ultimi giorni: gli allenamenti da soli direbbero 100. */
    private static DashboardSummary rested(ConditionToday condition) {
        return new DashboardSummary(100, 1.0, List.of(), List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), condition);
    }

    /** 02/01, Davide: «Ho scritto che ho la febbre [...] che venga considerato abbassando la condizione». */
    @Test
    @DisplayName("la febbre scritta nel check-up toglie 70, fuori dal tetto dei trenta, e l'anello dice di non allenarsi")
    void aFeverTakesTheConditionDown() {
        ConditionToday ill = of(480, saying("Ho la febbre", YESTERDAY.plusDays(1)), null, null, 0, false);

        assertThat(ill.fever()).isTrue();
        assertThat(ill.points()).isEqualTo(ConditionToday.FEVER_POINTS);
        assertThat(rested(ill).readiness()).isEqualTo(30);
        assertThat(rested(ill).readinessNote()).isEqualTo("fever");
        assertThat(rested(ill).readinessTip()).isEqualTo("fever");
        assertThat(Condition.forThePrompt(ill)).contains("fever");
        assertThat(of(480, saying("Non ho più la febbre", YESTERDAY.plusDays(1)), null, null, 0, false).fever()).isFalse();
    }

    private static DailyCheckInView saying(String words, LocalDate day) {
        return new DailyCheckInView(day, 4, 1, 1, 2, 3, Set.of(), words, Instant.now());
    }
}
