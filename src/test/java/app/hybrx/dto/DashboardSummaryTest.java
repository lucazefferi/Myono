package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;

import app.hybrx.model.SportType;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The readiness scale.
 *
 * <p>Worth testing directly: it is the single number the whole dashboard is built around, it is
 * pure arithmetic with no dependencies, and it already shipped once with the curve pointing the
 * wrong way — an athlete who had rested all week was told "caution, 64/100".
 */
class DashboardSummaryTest {

    /**
     * Le cinque fasce di Luca (03/10): «0/20 riposo assoluto, 20/40 consigliato il riposo, 40/60 attenzione, 60/80 buona
     * condizione, 80/100 pronto a spingere». Il difetto: «Attenzione» sotto un 73, con la fascia da 45 a 74.
     */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({"100, ready", "80, ready", "79, good", "73, good", "60, good", "59, caution", "40, caution",
            "39, easeOff", "20, easeOff", "19, rest", "10, rest"})
    @DisplayName("cinque fasce: 73 e' buona condizione, non attenzione")
    void theFiveBands(int score, String label) {
        assertThat(DashboardSummary.bandOf(score)).isEqualTo(label);
    }

    /** A summary with only the two figures readiness depends on. */
    private static DashboardSummary withLoad(double acute, double chronic) {
        Double ratio = chronic > 0 ? acute / chronic : null;
        return new DashboardSummary(acute, ratio, List.of(),
                List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), app.hybrx.dto.ConditionToday.none());
    }

    @Test
    @DisplayName("a week with no training at all is full readiness, not a warning")
    void restedWeekIsReady() {
        DashboardSummary summary = withLoad(0, 25);

        assertThat(summary.readiness()).isEqualTo(100);
        // «Riposato» era uno stato a se'; dal 03/10 e' la fascia del 100 («Riposato nelle fasce»).
        assertThat(summary.readinessLabel()).isEqualTo("ready");
        assertThat(summary.isLoadSpiking()).isFalse();
    }

    @Test
    @DisplayName("a lighter-than-usual week is still full readiness")
    void taperIsReady() {
        assertThat(withLoad(12, 25).readiness()).isEqualTo(100);
        assertThat(withLoad(12, 25).readinessLabel()).isEqualTo("ready");
    }

    @Test
    @DisplayName("a week matching the usual load is full readiness")
    void matchedWeekIsReady() {
        assertThat(withLoad(25, 25).readiness()).isEqualTo(100);
        assertThat(withLoad(25, 25).readinessLabel()).isEqualTo("ready");
    }

    @Test
    @DisplayName("the score and the spike warning never contradict each other")
    void warningLineIsNotLabelledReady() {
        // 1.5 is where isLoadSpiking() starts warning. The ring must not still say "ready" there,
        // or the page tells the athlete two opposite things at once.
        DashboardSummary atTheLine = withLoad(37.5, 25);
        assertThat(atTheLine.acuteChronicRatio()).isEqualTo(1.5);
        assertThat(atTheLine.readinessLabel()).isNotEqualTo("ready");

        DashboardSummary spiking = withLoad(40, 25);
        assertThat(spiking.isLoadSpiking()).isTrue();
        assertThat(spiking.readinessLabel()).isNotEqualTo("ready");
    }

    @ParameterizedTest(name = "ratio {0} -> {1}")
    @DisplayName("the curve is flat up to 1.3 and falls only above it")
    @CsvSource({
        "0.0,  100",
        "0.4,  100",
        "0.8,  100",
        "1.0,  100",
        "1.3,  100",
        "1.5,   70",
        "1.7,   40",
        "2.0,   10",
        "5.0,   10",
    })
    void curveShape(double ratio, int expected) {
        assertThat(withLoad(ratio * 100, 100).readiness()).isEqualTo(expected);
    }

    @Test
    @DisplayName("the score never leaves 10-100, however extreme the ratio")
    void scoreStaysInRange() {
        assertThat(withLoad(10_000, 1).readiness()).isEqualTo(10);
        assertThat(withLoad(0, 1).readiness()).isEqualTo(100);
    }

    @Test
    @DisplayName("no baseline means no score, rather than a made-up one")
    void firstEverWeekHasNoScore() {
        DashboardSummary summary = withLoad(120, 0);

        assertThat(summary.acuteChronicRatio()).isNull();
        assertThat(summary.readiness()).isNull();
        assertThat(summary.readinessLabel()).isEqualTo("unknown");
    }

    @Test
    @DisplayName("the ring is empty when there is no score, and full at 100")
    void dashOffsetMatchesTheScore() {
        double circumference = 400;

        assertThat(withLoad(120, 0).readinessDashOffset(circumference)).isEqualTo(400);
        assertThat(withLoad(0, 25).readinessDashOffset(circumference)).isEqualTo(0);
        // 1.7 scores 40, so 60% of the ring is left unfilled.
        assertThat(withLoad(170, 100).readinessDashOffset(circumference)).isEqualTo(240);
    }

    // ---------- the plan beats the history ----------

    /** The same summary, plus the week the athlete said they would have. */
    private static DashboardSummary withPlan(double acute, double chronic, int planned, int done) {
        Double ratio = chronic > 0 ? acute / chronic : null;
        return new DashboardSummary(acute, ratio, List.of(),
                List.of(), List.of(),
                new DashboardSummary.PlannedWeek(List.of(
                        new DashboardSummary.DisciplineProgress(SportType.STRENGTH,
                                DashboardSummary.DisciplineProgress.Unit.SESSIONS, done, planned))), app.hybrx.dto.ConditionToday.none());
    }

    /**
     * The number this whole basis exists because of.
     *
     * <p>An athlete came back from an injury layoff and did two easy runs. The acute:chronic ratio
     * divides the last seven days by the average of the last twenty-eight, and after weeks off the
     * denominator is almost nothing — so two runs read as <b>162% of your usual week</b>, scored 10
     * out of 100, and raised a red warning telling them to ease off. Arithmetically correct, and
     * the exact opposite of useful.
     *
     * <p>They had already said what a normal week is: three gym sessions and three runs. Two of six
     * is 33%.
     */
    @Test
    @DisplayName("coming back from injury reads against the plan, not against the empty weeks")
    void theLayoffCaseThatStartedThis() {
        // Two runs on a chronic baseline flattened by the layoff: the old basis said 162%.
        DashboardSummary historyOnly = withLoad(162, 100);
        assertThat(historyOnly.weekPercent()).isEqualTo(162);
        assertThat(historyOnly.readiness()).isEqualTo(52);
        assertThat(historyOnly.readinessLabel()).isEqualTo("caution");
        assertThat(historyOnly.isLoadSpiking()).isTrue();

        // The same athlete, with "3 gym + 3 running" on file and two sessions done.
        DashboardSummary againstPlan = withPlan(162, 100, 6, 2);
        assertThat(againstPlan.weekPercent()).isEqualTo(33);
        assertThat(againstPlan.isAgainstPlan()).isTrue();
        assertThat(againstPlan.readiness())
                .as("behind your own plan is the most ready anybody ever is")
                .isEqualTo(100);
        assertThat(againstPlan.isLoadSpiking())
                .as("two of six planned sessions is not a spike")
                .isFalse();
    }

    @Test
    @DisplayName("without a plan the historical basis is untouched")
    void noPlanKeepsTheOldBehaviour() {
        DashboardSummary summary = withLoad(88, 100);

        assertThat(summary.isAgainstPlan()).isFalse();
        assertThat(summary.weekPercent()).isEqualTo(88);
        assertThat(summary.effectiveRatio()).isEqualTo(0.88);
    }

    @Test
    @DisplayName("a finished plan is 100%, and going past it still warns")
    void thePlanCanStillBeExceeded() {
        assertThat(withPlan(0, 0, 6, 6).weekPercent()).isEqualTo(100);
        assertThat(withPlan(0, 0, 6, 6).isLoadSpiking()).isFalse();

        // Ten sessions against six planned is 167%: over the warning line, and it should say so.
        DashboardSummary overreaching = withPlan(0, 0, 6, 10);
        assertThat(overreaching.weekPercent()).isEqualTo(167);
        assertThat(overreaching.isLoadSpiking()).isTrue();
        // Ma l'anello no, dal 07/11: andare oltre il piano non è essere stanchi (ExceedingThePlanIsNotFatigue, qui sotto).
        assertThat(overreaching.readiness()).isEqualTo(100);
    }

    /**
     * <b>Andare oltre il piano non è essere stanchi</b> (07/11, Luca, sull'anello di Davide a 10 per due giorni con «2 / 1
     * Palestra»: <i>«se anche io avevo in programma solamente due palestre ma ne riesco a fare tre per i fatti miei, non vuol
     * dire che la condizione deve stare a zero [...] non esiste che gli venga data la condizione al minimo sempre»</i>). Il
     * tetto della settimana scende solo se il carico è sopra le settimane dell'atleta, e il piano può solo tenerlo su.
     */
    @Test
    @DisplayName("oltre il piano ma nel solito carico: l'anello non scende; oltre il solito sì")
    void exceedingThePlanIsNotFatigue() {
        DashboardSummary davide = withPlan(110, 100, 1, 2);
        assertThat(davide.weekPercent()).as("la casella dice il 200%").isEqualTo(200);
        assertThat(davide.readiness()).as("ma il carico è il solito: l'anello è pieno").isEqualTo(100);
        assertThat(davide.readinessNote()).as("e la frase non dice «oltre le sedute che ti eri dato»").isEqualTo("ready");

        DashboardSummary reallyMore = withPlan(200, 100, 1, 2);
        assertThat(reallyMore.readiness()).as("il doppio del solito, e oltre il piano: scende").isLessThan(75);
        assertThat(reallyMore.readinessNote()).doesNotStartWith("plan.");

        DashboardSummary comingBack = withPlan(162, 100, 6, 2);
        assertThat(comingBack.readiness()).as("il ritorno da un infortunio: il piano lo tiene su").isEqualTo(100);
        assertThat(comingBack.readinessNote()).as("dentro al piano, la frase del piano").isEqualTo("plan.ready");
    }

    /**
     * Senza piano, il primo mese (07/11, Luca: <i>«un utente [che] usa l'app solo per allenarsi e registrare gli
     * allenamenti»</i>): le quattro settimane contengono solo questa, il rapporto è il 400% per chiunque cominci, e l'anello
     * era al minimo. Senza allenamenti prima di questa settimana il tetto non scende.
     */
    @Test
    @DisplayName("senza piano e senza settimane prima: l'anello non è al minimo")
    void aFirstWeekIsNotFatigue() {
        DashboardSummary first = new DashboardSummary(400, 4.0, List.of(), List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), app.hybrx.dto.ConditionToday.none(), false);
        assertThat(first.readiness()).isEqualTo(100);
        DashboardSummary later = new DashboardSummary(400, 4.0, List.of(), List.of(), List.of(),
                DashboardSummary.PlannedWeek.none(), app.hybrx.dto.ConditionToday.none(), true);
        assertThat(later.readiness()).as("con le settimane prima, quattro volte il solito è troppo").isEqualTo(10);
    }

    /**
     * Monday morning is genuinely zero, and the word for it is "ready" rather than a warning (it was "rested", its
     * own state, until 03/10: «Riposato nelle fasce»). The
     * old basis decided this from the training load of the last seven days, which is a different
     * question once the denominator is a plan.
     */
    @Test
    @DisplayName("nothing done yet this week reads as ready, whatever last week's load was")
    void mondayMorningIsRested() {
        DashboardSummary monday = withPlan(300, 100, 6, 0);

        assertThat(monday.weekPercent()).isZero();
        assertThat(monday.readinessLabel()).isEqualTo("ready");
    }

    /**
     * The fingerprint has to fit the column it is stored in.
     *
     * <p>It did not. Spelled out, it was the figures joined with slashes — the per-discipline rows
     * and an activity id among them — which for an athlete with two disciplines came to roughly 130
     * characters going into {@code varchar(64)}. Every write of advice failed with "value too long",
     * so the coach's reading of the week could never be stored: the athlete got a 500 where the
     * paragraph belonged and the dashboard showed its generic fallback sentence instead, on every
     * visit, permanently.
     *
     * <p>The bound is asserted with the widest plan the disciplines allow, because that is the case
     * that broke it. A digest of a fixed width cannot be outgrown, and a length assertion is what
     * says so from outside.
     */
    @Test
    @DisplayName("the fingerprint fits its column however many disciplines are declared")
    void theFingerprintFitsTheColumn() {
        List<DashboardSummary.DisciplineProgress> everyDiscipline =
                Arrays.stream(SportType.values())
                        .map(sport -> new DashboardSummary.DisciplineProgress(sport,
                                DashboardSummary.DisciplineProgress.Unit.KILOMETRES, 7.5, 12))
                        .toList();
        DashboardSummary crowded = new DashboardSummary(0, null, List.of(),
                List.of(), List.of(),
                new DashboardSummary.PlannedWeek(everyDiscipline), app.hybrx.dto.ConditionToday.none());

        assertThat(crowded.factsFingerprint().length())
                .as("dashboard_comments.facts_fingerprint is varchar(64)")
                .isLessThanOrEqualTo(64);
        // Still a fingerprint: figures that differ must not hash the same, or advice outlives them.
        assertThat(withPlan(0, 0, 6, 2).factsFingerprint())
                .isNotEqualTo(withPlan(0, 0, 6, 3).factsFingerprint());
        assertThat(withPlan(0, 0, 6, 2).factsFingerprint())
                .as("and the same figures must hash the same, or every render rewrites the advice")
                .isEqualTo(withPlan(0, 0, 6, 2).factsFingerprint());
    }

    @Test
    @DisplayName("declaring no sessions a week falls back rather than dividing by zero")
    void anEmptyPlanIsNoPlan() {
        DashboardSummary summary = withPlan(88, 100, 0, 0);

        assertThat(summary.isAgainstPlan()).isFalse();
        assertThat(summary.weekPercent()).isEqualTo(88);
    }

    /**
     * <b>La barra della settimana è quella delle macro</b> (Luca, 28/09: «con barra percentuale nel
     * completamento settimanale (come macro)»): a passi di cinque, piena da 100 in su, e nessuna barra
     * dove non c'è una percentuale.
     */
    @Test
    @DisplayName("la barra della settimana: a passi di cinque, piena da 100 in su")
    void theWeekBarFillsLikeAMacro() {
        assertThat(withLoad(33, 100).weekBar().fill()).isEqualTo(30);
        assertThat(withLoad(100, 100).weekBar().fill()).isEqualTo(100);
        assertThat(withLoad(140, 100).weekBar().fill()).as("oltre il solito resta piena").isEqualTo(100);
        assertThat(withLoad(140, 100).weekBar().over()).isTrue();
        assertThat(withLoad(10, 0).weekBar()).as("senza storia, niente barra").isNull();
    }
}
