package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The readiness ring, and the three days the week could not see.
 *
 * <p>Reported from a live screen: 100/100, PRONTO, on an evening whose athlete had run two days
 * earlier and trained legs the day before. Nothing was broken. The figure was the acute:chronic ratio
 * alone — a seven-day average — and an average is exactly the instrument that cannot tell two hard
 * days back to back from the same two spread across a week. The totals are identical; what it is like
 * to train on top of them is not.
 *
 * <p>So the week now sets a ceiling and the last three days pull it down. These are the two examples
 * the athlete gave, as assertions, plus the case a naive version would break.
 */
class ReadinessFatigueTest {

    /** A week matching what the athlete is adapted to, so the ceiling stays at 100. */
    private static DashboardSummary withRecent(List<ActivitySummary> recent) {
        return new DashboardSummary(100, 1.0, List.of(),
                recent, List.of(),
                DashboardSummary.PlannedWeek.none(), app.hybrx.dto.ConditionToday.none());
    }

    private static ActivitySummary session(Duration ago, Double trainingLoad, Integer seconds) {
        return new ActivitySummary(UUID.randomUUID(), Instant.now().minus(ago), "RUNNING", null,
                seconds, null, null, null, null, trainingLoad, null, null, null, null, null, null, null, null);
    }

    @Test
    @DisplayName("nothing in three days: fully ready to train")
    void nothingRecentIsFullyReady() {
        DashboardSummary summary = withRecent(List.of());

        assertThat(summary.readiness()).isEqualTo(100);
        // "Ready": this athlete has a full week of load behind them, they simply have not trained in the last three
        // days. Dal 03/10 non c'e' piu' «Riposato» come stato a se' («Riposato nelle fasce»).
        assertThat(summary.readinessLabel()).isEqualTo("ready");
    }

    /**
     * The athlete's first example: ran, then two days off. This is the case the previous curve got
     * right, and the one a naive "recent training lowers readiness" rule would get wrong.
     */
    @Test
    @DisplayName("a hard run two days ago, rested since: still ready to train")
    void twoDaysAfterARun() {
        DashboardSummary summary = withRecent(List.of(session(Duration.ofHours(50), 100.0, 3600)));

        assertThat(summary.readiness())
                .as("some residue, nowhere near enough to hold them back")
                .isBetween(80, 96);
        assertThat(summary.readinessLabel()).isEqualTo("ready");
    }

    /**
     * The second example, and the one that read 100/100 on a real phone: trained the day before
     * yesterday and again yesterday.
     */
    @Test
    @DisplayName("ran two days ago and trained legs yesterday: low, and told to ease off")
    void twoHardDaysBackToBack() {
        DashboardSummary summary = withRecent(List.of(
                session(Duration.ofHours(14), null, 5400),      // legs yesterday evening
                session(Duration.ofHours(44), 100.0, 3600)));   // the run before that

        assertThat(summary.readiness()).isLessThan(45);
        assertThat(summary.readinessLabel())
                .as("the state the athlete described as wanting to be told to rest")
                .isEqualTo("easeOff");
    }

    @Test
    @DisplayName("one hard session yesterday leaves them trained, not wrecked")
    void oneHardSessionYesterday() {
        DashboardSummary summary = withRecent(List.of(session(Duration.ofHours(16), 100.0, 3600)));

        assertThat(summary.readiness()).isBetween(45, 74);
        assertThat(summary.readinessLabel()).isEqualTo("caution");
    }

    /**
     * A gym session has no heart rate and so no training load, and duration stands in. It has to cost
     * something: a leg day counting for nothing is the whole complaint.
     */
    @Test
    @DisplayName("a session with no heart rate still costs readiness")
    void durationStandsInForLoad() {
        DashboardSummary gymOnly = withRecent(List.of(session(Duration.ofHours(12), null, 5400)));

        assertThat(gymOnly.readiness()).isLessThan(70);
        assertThat(gymOnly.readinessLabel()).isNotEqualTo("ready");
    }

    @Test
    @DisplayName("a session four days ago no longer counts against readiness")
    void beyondTheWindow() {
        assertThat(withRecent(List.of(session(Duration.ofHours(96), 100.0, 3600))).readiness())
                .isEqualTo(100);
    }

    /**
     * The ceiling still applies. A week far above the athlete's usual load caps the figure however
     * long ago the training was — the original signal is added to, not replaced.
     */
    @Test
    @DisplayName("an overloaded week caps the ring even with nothing in the last three days")
    void theWeeksCeilingStillApplies() {
        DashboardSummary overloaded = new DashboardSummary(200, 2.0, List.of(),
                List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), app.hybrx.dto.ConditionToday.none());

        assertThat(overloaded.readiness()).isLessThan(100);
    }

    @Test
    @DisplayName("with no history at all there is no figure, rather than a made-up one")
    void nothingToSay() {
        DashboardSummary empty = new DashboardSummary(0, null, List.of(),
                List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), app.hybrx.dto.ConditionToday.none());

        assertThat(empty.readiness()).isNull();
    }

    /**
     * La frase sotto l'anello dice la causa vera. Il 02/10 l'anello faceva 54 con la settimana al 61%: niente
     * dalla settimana, 46 dalla fatica degli ultimi tre giorni. La frase, scelta dalla sola etichetta, diceva
     * «Hai già fatto più sedute di quelle che ti eri dato», che era falso.
     */
    @Test
    @DisplayName("«attenzione» per la fatica dei tre giorni dice la fatica, non le troppe sedute")
    void theNoteSaysTheFatigue() {
        DashboardSummary summary = withRecent(List.of(session(Duration.ofHours(16), 100.0, 3600)));

        assertThat(summary.readinessLabel()).isEqualTo("caution");
        assertThat(summary.readinessParts().ceiling()).as("la settimana non toglie niente").isEqualTo(100);
        assertThat(summary.readinessNote()).isEqualTo("fatigue.caution");
    }

    @Test
    @DisplayName("«attenzione» per una settimana oltre il solito dice la settimana")
    void theNoteSaysTheWeek() {
        DashboardSummary summary = new DashboardSummary(160, 1.6, List.of(),
                List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), app.hybrx.dto.ConditionToday.none());

        assertThat(summary.readinessLabel()).isEqualTo("caution");
        assertThat(summary.readinessParts().fatigue()).isZero();
        assertThat(summary.readinessNote()).isEqualTo("caution");
    }

    /**
     * Davide, 11/10, con l'anello a 10 da sabato a domenica sera dopo una settimana al 175%: <i>«La condizione fisica è
     * ferma a 10 da ieri, perché? Dovrebbe salire gradualmente»</i>, e scelta la strada: <i>«A ma la condizione deve
     * salire ogni ora»</i>. Il tetto della settimana non scendeva col riposo, e la fatica che calava stava sotto al 10.
     */
    @Test
    @DisplayName("una settimana al 175% e poi riposo: l'anello sale ogni ora, e non resta fermo a 10")
    void restRaisesTheRingEveryHour() {
        Integer before = null;
        for (int hour = 0; hour <= 12; hour++) {
            DashboardSummary summary = new DashboardSummary(175, 1.75, List.of(),
                    List.of(session(Duration.ofHours(30 + hour), 100.0, 3600),
                            session(Duration.ofHours(54 + hour), 100.0, 3600)),
                    List.of(), DashboardSummary.PlannedWeek.none(), app.hybrx.dto.ConditionToday.none());
            Integer now = summary.readiness();
            assertThat(now).as("ora %d", hour).isGreaterThan(10);
            if (before != null) {
                assertThat(now).as("ora %d dopo %d", hour, before).isGreaterThan(before);
            }
            before = now;
        }
    }

    /** Appena finito, la settimana pesa tutta: il riposo si conta dalla fine dell'ultima seduta. */
    @Test
    @DisplayName("appena finita una seduta il tetto della settimana è intero")
    void justAfterASessionTheWeekWeighsInFull() {
        DashboardSummary summary = new DashboardSummary(175, 1.75, List.of(),
                List.of(session(Duration.ofHours(1), 100.0, 3600)), List.of(),
                DashboardSummary.PlannedWeek.none(), app.hybrx.dto.ConditionToday.none());

        assertThat(summary.readinessParts().ceiling()).isEqualTo(33);
    }

    /** Un giorno intero di riposo dimezza quello che la settimana ha sopra il 130%. */
    @Test
    @DisplayName("un giorno di riposo dimezza il di più della settimana")
    void aDayOfRestHalvesTheExcess() {
        DashboardSummary summary = new DashboardSummary(175, 1.75, List.of(),
                List.of(session(Duration.ofHours(25), 100.0, 3600)), List.of(),
                DashboardSummary.PlannedWeek.none(), app.hybrx.dto.ConditionToday.none());

        assertThat(summary.readinessParts().ceiling()).as("100 - 67,5 / 2").isEqualTo(66);
    }

    /** Un anello che sale ogni ora non fa riscrivere il commento del coach ogni ora: l'impronta lo prende a decine. */
    @Test
    @DisplayName("un'ora di riposo in più, nella stessa decina: il commento del coach non si riscrive")
    void theCoachIsNotRewrittenEveryHour() {
        DashboardSummary summary = new DashboardSummary(175, 1.75, List.of(),
                List.of(session(Duration.ofHours(30), 100.0, 3600)), List.of(), DashboardSummary.PlannedWeek.none(), app.hybrx.dto.ConditionToday.none());
        Instant now = Instant.now();
        int same = 0;
        int moved = 0;
        for (int hour = 0; hour < 12; hour++) {
            Instant one = now.plus(Duration.ofHours(hour));
            Instant next = one.plus(Duration.ofHours(1));
            assertThat(summary.readinessAt(next)).isGreaterThan(summary.readinessAt(one));
            boolean sameTen = summary.readinessAt(one) / 10 == summary.readinessAt(next) / 10;
            assertThat(summary.factsFingerprintAt(next).equals(summary.factsFingerprintAt(one)))
                    .as("ora %d: stessa decina, stessa impronta", hour).isEqualTo(sameTen);
            if (sameTen) {
                same++;
            } else {
                moved++;
            }
        }
        assertThat(same).as("ore nella stessa decina").isPositive();
        assertThat(moved).as("una decina nuova cambia l'impronta").isPositive();
    }
}
