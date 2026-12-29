package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.DisciplineMix;
import app.myono.model.Experience;
import app.myono.model.SportType;
import app.myono.service.WeekShare.Lean;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** «Che giorni puoi? Al resto pensa Myono» (28/12): the days tapped become sessions of each sport ({@link WeekShare}). */
class TheDaysAreSharedAmongTheSportsTest {

    private static final List<SportType> RUN_AND_GYM = List.of(SportType.STRENGTH, SportType.RUNNING);

    @Test
    @DisplayName("corsa e palestra: una a testa, poi il giorno in più alla corsa; con un giorno solo, la palestra")
    void runningAndTheGym() {
        assertThat(week(RUN_AND_GYM, 1, Lean.EVEN, Experience.TWO_TO_FOUR)).isEqualTo("STRENGTH 1");
        assertThat(week(RUN_AND_GYM, 2, Lean.EVEN, Experience.TWO_TO_FOUR)).isEqualTo("RUNNING 1, STRENGTH 1");
        assertThat(week(RUN_AND_GYM, 3, Lean.EVEN, Experience.TWO_TO_FOUR)).isEqualTo("RUNNING 2, STRENGTH 1");
        assertThat(week(RUN_AND_GYM, 4, Lean.EVEN, Experience.TWO_TO_FOUR)).isEqualTo("RUNNING 2, STRENGTH 2");
        assertThat(week(RUN_AND_GYM, 5, Lean.EVEN, Experience.TWO_TO_FOUR)).isEqualTo("RUNNING 3, STRENGTH 2");
    }

    @Test
    @DisplayName("un giorno di riposo resta sempre, e due per chi comincia")
    void aDayOfRestStays() {
        assertThat(total(RUN_AND_GYM, 7, Experience.OVER_FIVE)).isEqualTo(6);
        assertThat(total(RUN_AND_GYM, 7, Experience.JUST_STARTED)).isEqualTo(5);
        assertThat(total(List.of(SportType.WALKING), 7, Experience.OVER_FIVE)).isEqualTo(6);
    }

    /** The numbers Davide is asked to confirm (DECISIONI 2026-12-28 (17)): one that moves by mistake is seen here. */
    @Test
    @DisplayName("uno sport solo non passa le sedute che il suo livello regge; una camminata si fa ogni giorno del piano, da subito")
    void aLevelCarriesItsSessions() {
        assertThat(Stream.of(Experience.values()).map(years -> total(List.of(SportType.RUNNING), 6, years))).containsExactly(3, 3, 4, 5, 6);
        assertThat(total(List.of(SportType.WALKING), 5, Experience.JUST_STARTED)).isEqualTo(5);
        assertThat(total(List.of(SportType.STRENGTH), 6, Experience.OVER_FIVE)).isEqualTo(6);
        assertThat(total(List.of(SportType.RUNNING), 6, null)).isEqualTo(4);
    }

    @Test
    @DisplayName("chi comincia ha due giorni di riposo, tranne quando le sedute le chiede per nome: quattro corse e due palestre sono sei")
    void theSessionsNamedPassTheRestOfWhoIsStarting() {
        Map<SportType, Integer> asked = Map.of(SportType.RUNNING, 4, SportType.STRENGTH, 2);
        assertThat(said(WeekShare.of(RUN_AND_GYM, 6, Lean.EVEN, all(Experience.JUST_STARTED), asked, Map.of()))).isEqualTo("RUNNING 4, STRENGTH 2");
        assertThat(said(WeekShare.of(RUN_AND_GYM, 5, Lean.EVEN, all(Experience.JUST_STARTED), asked, Map.of()))).as("mai più dei giorni")
                .isEqualTo("RUNNING 4, STRENGTH 1");
    }

    @Test
    @DisplayName("«Diventare più forte» dà i giorni alla palestra, un 5 km alla corsa")
    void theReasonLeansTheWeek() {
        assertThat(week(RUN_AND_GYM, 3, Lean.GYM, Experience.TWO_TO_FOUR)).isEqualTo("STRENGTH 2, RUNNING 1");
        assertThat(week(RUN_AND_GYM, 5, Lean.GYM, Experience.TWO_TO_FOUR)).isEqualTo("STRENGTH 3, RUNNING 2");
        assertThat(week(RUN_AND_GYM, 5, Lean.RUN, Experience.TWO_TO_FOUR)).isEqualTo("RUNNING 3, STRENGTH 2");
        assertThat(week(RUN_AND_GYM, 6, Lean.RUN, Experience.TWO_TO_FOUR)).isEqualTo("RUNNING 4, STRENGTH 2");
    }

    @Test
    @DisplayName("tre sport hanno un giorno a testa prima che uno ne abbia due")
    void everySportHasItsDay() {
        List<SportType> three = List.of(SportType.WALKING, SportType.STRENGTH, SportType.RUNNING);
        assertThat(week(three, 3, Lean.EVEN, Experience.TWO_TO_FOUR)).isEqualTo("RUNNING 1, STRENGTH 1, WALKING 1");
        assertThat(week(three, 4, Lean.EVEN, Experience.TWO_TO_FOUR)).isEqualTo("RUNNING 2, STRENGTH 1, WALKING 1");
        assertThat(week(three, 2, Lean.EVEN, Experience.TWO_TO_FOUR)).isEqualTo("RUNNING 1, STRENGTH 1");
    }

    @Test
    @DisplayName("le volte chieste con le parole vengono prima, dentro i giorni")
    void theSessionsAskedForComeFirst() {
        assertThat(asked(RUN_AND_GYM, 4, Map.of(SportType.RUNNING, 3))).isEqualTo("RUNNING 3, STRENGTH 1");
        assertThat(asked(RUN_AND_GYM, 4, Map.of(SportType.STRENGTH, 1))).isEqualTo("RUNNING 3, STRENGTH 1");
        assertThat(asked(RUN_AND_GYM, 3, Map.of(SportType.RUNNING, 5))).isEqualTo("RUNNING 3");
    }

    /** The review of 28/12: a sport asked by name was left out when the days were too few, under a tick with its name. */
    @Test
    @DisplayName("uno sport nominato ha il suo posto prima degli altri, anche con pochi giorni; e un giorno dato è il meno che ha, non il più")
    void aSportNamedIsNeverLeftOut() {
        List<SportType> three = List.of(SportType.RUNNING, SportType.STRENGTH, SportType.WALKING);
        assertThat(asked(three, 2, Map.of(SportType.WALKING, 1))).isEqualTo("RUNNING 1, WALKING 1");
        assertThat(asked(RUN_AND_GYM, 1, Map.of(SportType.RUNNING, 1))).isEqualTo("RUNNING 1");
        assertThat(placed(three, 2, Map.of(SportType.WALKING, 1))).isEqualTo("RUNNING 1, WALKING 1");
        assertThat(placed(RUN_AND_GYM, 1, Map.of(SportType.RUNNING, 1))).isEqualTo("RUNNING 1");
        assertThat(placed(RUN_AND_GYM, 4, Map.of(SportType.RUNNING, 1))).as("la domenica, e quelle che ci stanno").isEqualTo("RUNNING 2, STRENGTH 2");
        assertThat(placed(RUN_AND_GYM, 4, Map.of(SportType.STRENGTH, 3))).isEqualTo("RUNNING 1, STRENGTH 3");
    }

    private static String placed(List<SportType> sports, int days, Map<SportType, Integer> given) {
        return said(WeekShare.of(sports, days, Lean.EVEN, all(Experience.TWO_TO_FOUR), Map.of(), given));
    }

    private static String week(List<SportType> sports, int days, Lean lean, Experience years) {
        return said(WeekShare.of(sports, days, lean, all(years), Map.of(), Map.of()));
    }

    private static String asked(List<SportType> sports, int days, Map<SportType, Integer> times) {
        return said(WeekShare.of(sports, days, Lean.EVEN, all(Experience.TWO_TO_FOUR), times, Map.of()));
    }

    private static int total(List<SportType> sports, int days, Experience years) {
        return WeekShare.of(sports, days, Lean.EVEN, all(years), Map.of(), Map.of()).stream().mapToInt(DisciplineMix.Part::times).sum();
    }

    private static Function<SportType, Experience> all(Experience years) {
        return sport -> years;
    }

    private static String said(List<DisciplineMix.Part> parts) {
        return parts.stream().map(part -> part.sport() + " " + part.times()).collect(Collectors.joining(", "));
    }
}
