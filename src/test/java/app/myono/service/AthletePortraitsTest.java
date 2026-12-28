package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import app.myono.dto.YearRecap;
import app.myono.dto.YearRecap.Discipline;
import app.myono.dto.YearRecap.Kind;
import app.myono.dto.YearRecap.Portrait;

/** 28/12, Luca: «usala per dire che tipo di sportivo è», «fai varie varianti per ogni situazione possibile». */
class AthletePortraitsTest {

    @ParameterizedTest(name = "{0}/{1}/{2}/{3}/{4} è {5}, {6}%")
    @CsvSource({
            "5,10,10,70,5,ALL_OUT,70", "5,15,25,35,20,ALL_OUT,55", "10,20,20,20,30,FEARLESS,30", "5,20,55,15,5,RHYTHM,55",
            "20,58,5,12,5,STRATEGIC,78", "60,20,15,5,0,RELAXED,60", "10,77,10,3,0,CAREFUL,77", "35,30,25,10,0,CAREFUL,65",
            "15,35,45,5,0,PATIENT,80", "5,15,45,30,5,GRITTY,80", "7,30,30,31,2,COMPLETE,31", "0,55,5,40,0,COMPLETE,55"})
    @DisplayName("le zone dicono il tipo, e il numero è quello su cui si decide")
    void theZonesSayTheKind(int one, int two, int three, int four, int five, Kind kind, int number) {
        Portrait portrait = AthletePortraits.ofZones(List.of(one, two, three, four, five), 40);

        assertThat(portrait.kind()).isEqualTo(kind);
        assertThat(portrait.number()).isEqualTo(number);
    }

    @Test
    @DisplayName("ogni divisione possibile del tempo ha un tipo, e la frase non dice mai il falso")
    void everySplitHasAKind() {
        Set<Kind> met = EnumSet.noneOf(Kind.class);
        for (int one = 0; one <= 100; one += 5) {
            for (int two = 0; one + two <= 100; two += 5) {
                for (int three = 0; one + two + three <= 100; three += 5) {
                    for (int four = 0; one + two + three + four <= 100; four += 5) {
                        List<Integer> zones = List.of(one, two, three, four, 100 - one - two - three - four);
                        Portrait told = AthletePortraits.ofZones(zones, 1);
                        met.add(told.kind());
                        int easy = one + two;
                        int hard = 100 - easy - three;
                        assertThat(told.number()).as(zones + " " + told.kind()).isGreaterThanOrEqualTo(20)
                                .isEqualTo(zones.subList(told.from() - 1, told.to()).stream().mapToInt(Integer::intValue).sum());
                        switch (told.kind()) {
                            case CAREFUL, RELAXED -> assertThat(easy).as(zones + "").isGreaterThanOrEqualTo(50).isGreaterThan(hard);
                            case PATIENT -> assertThat(hard).as(zones + "").isLessThan(10);
                            case COMPLETE -> assertThat(Math.min(easy, hard)).as(zones + "").isGreaterThanOrEqualTo(10);
                            case STRATEGIC -> assertThat(hard).as(zones + "").isGreaterThan(three).isLessThan(easy);
                            default -> assertThat(three + hard).as(zones + "").isGreaterThanOrEqualTo(25);
                        }
                    }
                }
            }
        }
        assertThat(met).containsExactlyInAnyOrderElementsOf(EnumSet.range(Kind.FEARLESS, Kind.COMPLETE));
    }

    private static Portrait sports(int weeksInARow, int daysElapsed, Discipline... slices) {
        return AthletePortraits.ofSports(List.of(slices), new YearRecap.Totals(weeksInARow, 0, slices.length, 60), daysElapsed);
    }

    private static Discipline slice(String sport, int percent) {
        return new Discipline(sport, percent, percent, 0);
    }

    @Test
    @DisplayName("senza battito lo dicono le settimane di fila e gli sport")
    void withoutAHeartRate() {
        assertThat(sports(31, 361, slice("RUNNING", 100)).kind()).isEqualTo(Kind.UNSHAKEABLE);
        assertThat(sports(12, 361, slice("RUNNING", 100)).kind()).as("dodici settimane su un anno sono poche").isEqualTo(Kind.LOYAL);
        assertThat(sports(12, 96, slice("RUNNING", 100)).number()).as("ma non su tre mesi").isEqualTo(12);
        assertThat(sports(3, 361, slice("RUNNING", 87), slice("WALKING", 13))).isEqualTo(new Portrait(Kind.LOYAL, 87, 0, 0, "RUNNING", null, null));
        assertThat(sports(3, 361, slice("STRENGTH", 47), slice("RUNNING", 35), slice("WALKING", 18)))
                .isEqualTo(new Portrait(Kind.HYBRID, 82, 0, 0, "STRENGTH", "RUNNING", null));
        assertThat(sports(3, 361, slice("STRENGTH", 40), slice("RUNNING", 30), slice("WALKING", 30)))
                .isEqualTo(new Portrait(Kind.CURIOUS, 3, 0, 0, null, null, null));
        assertThat(sports(3, 361, slice("RUNNING", 60), slice(null, 40)).kind()).isEqualTo(Kind.LOYAL);
        assertThat(sports(3, 361, slice(null, 100))).as("uno sport senza nome non dice niente").isNull();
    }
}
