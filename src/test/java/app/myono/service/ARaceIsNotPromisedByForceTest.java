package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.AthleteDiscipline;
import app.myono.dto.CycleWeek;
import app.myono.dto.ProgrammeSetup;
import app.myono.dto.RaceAnswer;
import app.myono.model.CyclePhase;
import app.myono.model.RaceDistance;
import app.myono.model.RaceGoal;
import app.myono.model.SportType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** «No incrementi folli per raggiungere per forza target, avvisare se non è possibile» (Davide, 01/01): {@link RaceOutlook}. */
class ARaceIsNotPromisedByForceTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 1, 1);
    private static final LocalDate IN_TWO_MONTHS = LocalDate.of(2027, 3, 7);

    /** Who runs a kilometre in 4:30 since a year or two: a 10 km in about 51:40. */
    private static final List<AthleteDiscipline> RUNNER = List.of(new AthleteDiscipline(SportType.RUNNING, null, null,
            new AthleteDiscipline.Level(1, 270, null, null, null)));
    private static final List<AthleteDiscipline> UNKNOWN = List.of(new AthleteDiscipline(SportType.RUNNING, null, null));

    private static RaceAnswer road(RaceDistance far, Integer target) {
        return RaceAnswer.NONE.is(SportType.RUNNING, null, far, null, null, null).in(target);
    }

    private static RaceOutlook of(RaceAnswer race, List<AthleteDiscipline> mine, int km, LocalDate on) {
        return RaceOutlook.of(race, mine, BigDecimal.valueOf(km), TODAY, on);
    }

    @Test
    @DisplayName("45:00 sui 10 km da 51:40 in due mesi è troppo: dice dove si arriva, e da quale domenica ci si arriva davvero")
    void aTimeTooFast() {
        RaceOutlook said = of(road(RaceDistance.KM10, 45 * 60), RUNNER, 20, IN_TWO_MONTHS);
        assertThat(said.tooFast()).isTrue();
        assertThat(said.now()).isBetween(51 * 60, 52 * 60);
        assertThat(said.reachable()).isBetween(45 * 60, said.now());
        assertThat(said.enoughOn()).isAfter(IN_TWO_MONTHS);
        assertThat(of(road(RaceDistance.KM10, 45 * 60), RUNNER, 20, said.enoughOn()).tooMuch()).as("quella data basta").isFalse();
        assertThat(of(road(RaceDistance.KM10, said.reachable()), RUNNER, 20, IN_TWO_MONTHS).tooMuch()).as("quel tempo ci sta").isFalse();
    }

    @Test
    @DisplayName("senza un passo misurato non si dice a nessuno che il suo tempo è troppo")
    void nothingIsSaidOfAnUnknownPace() {
        RaceOutlook said = of(road(RaceDistance.KM10, 35 * 60), UNKNOWN, 20, IN_TWO_MONTHS);
        assertThat(said.tooMuch()).isFalse();
        assertThat(said.now()).isNull();
        assertThat(said.target()).isEqualTo(35 * 60);
    }

    @Test
    @DisplayName("una mezza da 8 km a settimana in due mesi è troppo lunga: la data che basta, e la distanza che ci sta")
    void aDistanceTooFar() {
        RaceAnswer half = road(RaceDistance.HALF, null);
        RaceOutlook said = of(half, UNKNOWN, 8, IN_TWO_MONTHS);
        assertThat(said.tooFar()).isTrue();
        assertThat(of(half, UNKNOWN, 8, said.enoughOn()).tooMuch()).isFalse();
        assertThat(RaceOutlook.shorterThan(half, said)).isEqualTo(RaceDistance.KM5);
        assertThat(of(half, UNKNOWN, 30, IN_TWO_MONTHS).tooMuch()).as("chi corre già 30 km").isFalse();
        assertThat(RaceOutlook.of(half, UNKNOWN, null, TODAY, IN_TWO_MONTHS).tooMuch()).as("senza chilometri detti").isFalse();
    }

    @Test
    @DisplayName("«1:45» per una mezza è un'ora e tre quarti, «50» sono minuti, e un tempo che non è di quella gara non si legge")
    void theTimeAsItIsTyped() {
        assertThat(RaceOutlook.timeOf("1:45", road(RaceDistance.HALF, null))).isEqualTo(6300);
        assertThat(RaceOutlook.timeOf("50", road(RaceDistance.KM10, null))).isEqualTo(3000);
        assertThat(RaceOutlook.timeOf("49:30", road(RaceDistance.KM10, null))).isEqualTo(2970);
        assertThat(RaceOutlook.timeOf("3:30:00", road(RaceDistance.MARATHON, null))).isEqualTo(12600);
        assertThat(RaceOutlook.timeOf("veloce", road(RaceDistance.KM10, null))).isNull();
        assertThat(RaceOutlook.timeOf("9:00:00", road(RaceDistance.KM5, null))).isNull();
    }

    @Test
    @DisplayName("il ritmo gara va da quello di adesso a quello del tempo voluto, un passo a settimana, e mai oltre un decimo")
    void theRacePaceGetsThereAStepAWeek() {
        int now = ProgrammeWriter.racePace(RaceGoal.HALF_MARATHON, 270);
        assertThat(paceIn(1, now - 20)).isEqualTo(now);
        assertThat(paceIn(6, now - 20)).isBetween(now - 19, now - 1);
        assertThat(paceIn(12, now - 20)).isEqualTo(now - 20);
        assertThat(paceIn(12, now - 100)).as("quello che chiede è troppo").isEqualTo((int) Math.round(now * 0.9));
        assertThat(paceIn(1, now + 30)).as("più piano si può subito").isEqualTo(now + 30);
        assertThat(paceIn(8, null)).isEqualTo(now);
    }

    private static int paceIn(int week, Integer wanted) {
        return ProgrammeWriter.racePaceOf(RaceGoal.HALF_MARATHON, new CycleWeek(week, 12, CyclePhase.BUILD, false, TODAY, TODAY.plusDays(6)),
                new ProgrammeSetup((short) 4, BigDecimal.TEN, 270, BigDecimal.ONE, Set.of(), wanted));
    }
}
