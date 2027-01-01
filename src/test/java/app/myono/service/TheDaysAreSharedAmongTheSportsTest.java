package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.dto.DisciplineMix;
import app.myono.model.Experience;
import app.myono.model.SportType;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** «Pari divisione equità, dispari a favore del principale» (01/01, Davide), and the week towards a race that is run ({@link WeekShare}). */
class TheDaysAreSharedAmongTheSportsTest {

    private static final List<SportType> RUN_AND_GYM = List.of(SportType.STRENGTH, SportType.RUNNING);
    private static final List<SportType> THREE = List.of(SportType.WALKING, SportType.STRENGTH, SportType.RUNNING);

    @Test
    @DisplayName("due sport: a metà quando le sedute sono pari, quella in più al principale")
    void twoSports() {
        assertThat(weeks(RUN_AND_GYM, SportType.STRENGTH, 2, 3, 4, 5, 6)).containsExactly("STRENGTH 1, RUNNING 1",
                "STRENGTH 2, RUNNING 1", "STRENGTH 2, RUNNING 2", "STRENGTH 3, RUNNING 2", "STRENGTH 3, RUNNING 3");
        assertThat(weeks(RUN_AND_GYM, SportType.RUNNING, 3, 5)).containsExactly("RUNNING 2, STRENGTH 1", "RUNNING 3, STRENGTH 2");
    }

    @Test
    @DisplayName("tre sport: uguali, e quello che avanza al principale; con meno sedute che sport, il principale c'è")
    void threeSports() {
        assertThat(weeks(THREE, SportType.STRENGTH, 2, 3, 4, 5, 6)).containsExactly("STRENGTH 1, RUNNING 1",
                "STRENGTH 1, RUNNING 1, WALKING 1", "STRENGTH 2, RUNNING 1, WALKING 1", "STRENGTH 3, RUNNING 1, WALKING 1",
                "STRENGTH 2, RUNNING 2, WALKING 2");
        assertThat(weeks(THREE, SportType.WALKING, 2)).containsExactly("WALKING 1, RUNNING 1");
    }

    @Test
    @DisplayName("uno sport solo ha tutte le sedute dette, senza un tetto del livello: il numero è dell'atleta")
    void aSportAlone() {
        assertThat(weeks(List.of(SportType.RUNNING), SportType.RUNNING, 2, 6)).containsExactly("RUNNING 2", "RUNNING 6");
    }

    @Test
    @DisplayName("il numero da cui parte la pagina: tre per chi comincia, quattro da un anno, cinque con di più, e mai meno degli sport")
    void theNumberThePageStartsFrom() {
        assertThat(Stream.of(Experience.values()).map(years -> WeekShare.suggested(RUN_AND_GYM, all(years)))).containsExactly(3, 3, 4, 5, 5);
        assertThat(WeekShare.suggested(RUN_AND_GYM, sport -> null)).isEqualTo(4);
        List<SportType> four = List.of(SportType.RUNNING, SportType.STRENGTH, SportType.WALKING, SportType.HIKING);
        assertThat(WeekShare.suggested(four, all(Experience.JUST_STARTED))).isEqualTo(4);
    }

    @Test
    @DisplayName("le volte chieste con le parole vengono prima, dentro le sedute, e gli altri si dividono il resto")
    void theSessionsAskedForComeFirst() {
        assertThat(asked(RUN_AND_GYM, 4, Map.of(SportType.RUNNING, 3))).isEqualTo("STRENGTH 1, RUNNING 3");
        assertThat(asked(RUN_AND_GYM, 4, Map.of(SportType.STRENGTH, 1))).isEqualTo("STRENGTH 1, RUNNING 3");
        assertThat(asked(RUN_AND_GYM, 3, Map.of(SportType.RUNNING, 5))).isEqualTo("RUNNING 3");
        assertThat(asked(THREE, 5, Map.of(SportType.WALKING, 2))).isEqualTo("STRENGTH 2, RUNNING 1, WALKING 2");
    }

    /** The review of 28/12: a sport asked by name was left out when the days were too few, under a tick with its name. */
    @Test
    @DisplayName("uno sport nominato ha il suo posto prima degli altri; e un giorno dato è il meno che ha, non il più")
    void aSportNamedIsNeverLeftOut() {
        assertThat(asked(THREE, 2, Map.of(SportType.WALKING, 1))).isEqualTo("STRENGTH 1, WALKING 1");
        assertThat(placed(THREE, 2, Map.of(SportType.WALKING, 1))).isEqualTo("STRENGTH 1, WALKING 1");
        assertThat(placed(RUN_AND_GYM, 4, Map.of(SportType.RUNNING, 1))).as("la domenica, e quelle che ci stanno").isEqualTo("STRENGTH 2, RUNNING 2");
        assertThat(placed(RUN_AND_GYM, 4, Map.of(SportType.RUNNING, 3))).isEqualTo("STRENGTH 1, RUNNING 3");
    }

    @Test
    @DisplayName("verso una gara di corsa i giorni vanno alla corsa, entro quello che il livello regge")
    void towardsARunTheRunLeads() {
        assertThat(race(RUN_AND_GYM, 5, Experience.TWO_TO_FOUR)).isEqualTo("RUNNING 3, STRENGTH 2");
        assertThat(race(RUN_AND_GYM, 6, Experience.TWO_TO_FOUR)).isEqualTo("RUNNING 4, STRENGTH 2");
        assertThat(race(RUN_AND_GYM, 7, Experience.OVER_FIVE)).as("un giorno di riposo resta").isEqualTo("RUNNING 4, STRENGTH 2");
        assertThat(Stream.of(Experience.values()).map(years -> race(List.of(SportType.RUNNING), 6, years)))
                .containsExactly("RUNNING 3", "RUNNING 3", "RUNNING 4", "RUNNING 5", "RUNNING 6");
    }

    @Test
    @DisplayName("chi comincia ha due giorni di riposo, tranne quando le sedute le chiede per nome: quattro corse e due palestre sono sei")
    void theSessionsNamedPassTheRestOfWhoIsStarting() {
        Map<SportType, Integer> asked = Map.of(SportType.RUNNING, 4, SportType.STRENGTH, 2);
        assertThat(said(WeekShare.towardsARun(RUN_AND_GYM, 6, all(Experience.JUST_STARTED), asked, Map.of()))).isEqualTo("RUNNING 4, STRENGTH 2");
        assertThat(said(WeekShare.towardsARun(RUN_AND_GYM, 5, all(Experience.JUST_STARTED), asked, Map.of()))).as("mai più dei giorni")
                .isEqualTo("RUNNING 4, STRENGTH 1");
    }

    private static List<String> weeks(List<SportType> sports, SportType main, int... sessions) {
        return java.util.Arrays.stream(sessions).mapToObj(many -> said(WeekShare.even(sports, main, many, Map.of(), Map.of()))).toList();
    }

    private static String placed(List<SportType> sports, int sessions, Map<SportType, Integer> given) {
        return said(WeekShare.even(sports, SportType.STRENGTH, sessions, Map.of(), given));
    }

    private static String asked(List<SportType> sports, int sessions, Map<SportType, Integer> times) {
        return said(WeekShare.even(sports, SportType.STRENGTH, sessions, times, Map.of()));
    }

    private static String race(List<SportType> sports, int days, Experience years) {
        return said(WeekShare.towardsARun(sports, days, all(years), Map.of(), Map.of()));
    }

    private static Function<SportType, Experience> all(Experience years) {
        return sport -> years;
    }

    private static String said(List<DisciplineMix.Part> parts) {
        return parts.stream().map(part -> part.sport() + " " + part.times()).collect(Collectors.joining(", "));
    }
}
