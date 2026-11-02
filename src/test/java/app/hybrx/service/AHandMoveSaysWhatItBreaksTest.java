package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.SessionKind;
import app.hybrx.model.SportType;
import app.hybrx.service.WeekRearranger.Broken;

/**
 * M2 (DA-FARE §49, 01/11): uno spostamento fatto a mano - «Sposta a» o il trascinamento nel calendario - che rompe una regola
 * della settimana lo dice, senza spostare niente. Fino al 01/11 metteva la palestra sulla gara o due corse di fila senza una
 * parola. Le regole sono quelle del riorganizzatore, guardate su un giorno solo.
 */
class AHandMoveSaysWhatItBreaksTest {

    private static final LocalDate SATURDAY = LocalDate.of(2026, 11, 7);
    private static final LocalDate SUNDAY = SATURDAY.plusDays(1);

    private static WeekRearranger.Session session(SportType sport, SessionKind kind, LocalDate day) {
        return new WeekRearranger.Session(UUID.randomUUID(), sport, kind, day, new BigDecimal("8"), true, false, null, false);
    }

    private static WeekRearranger.Ask raceOn(LocalDate day) {
        return new WeekRearranger.Ask(day, day, Set.of(), Map.of(), Map.of(), Map.of(day, SportType.RUNNING));
    }

    private static Set<Broken> breaks(WeekRearranger.Session moved, LocalDate to, List<WeekRearranger.Session> others,
            boolean alikeApart, WeekRearranger.Ask ask) {
        return WeekRearranger.breaks(moved, to, others, WeekRearranger.Habits.none().alikeApart(alikeApart), ask);
    }

    @Test
    @DisplayName("la gara: sul suo giorno, la vigilia dello stesso sport, il giorno dopo sulle gambe")
    void theRace() {
        WeekRearranger.Session gym = session(SportType.STRENGTH, SessionKind.STRENGTH, SATURDAY);
        WeekRearranger.Session easy = session(SportType.RUNNING, SessionKind.EASY_RUN, SATURDAY);
        assertThat(breaks(gym, SUNDAY, List.of(), false, raceOn(SUNDAY))).contains(Broken.RACE_DAY);
        assertThat(breaks(easy, SATURDAY, List.of(), false, raceOn(SUNDAY))).containsExactly(Broken.RACE_EVE);
        assertThat(breaks(gym, SATURDAY, List.of(), false, raceOn(SUNDAY)))
                .as("la palestra senza gambe pesanti la vigilia di una corsa va bene").isEmpty();
        assertThat(breaks(easy, SUNDAY.plusDays(1), List.of(), false, raceOn(SUNDAY))).containsExactly(Broken.AFTER_RACE);
    }

    @Test
    @DisplayName("due giorni duri di fila, due uguali di fila per chi ha scelto «Mai», e una zona stanca")
    void theWeek() {
        WeekRearranger.Session intervals = session(SportType.RUNNING, SessionKind.QUALITY, SATURDAY);
        WeekRearranger.Session longRun = session(SportType.RUNNING, SessionKind.LONG_RUN, SUNDAY);
        WeekRearranger.Ask quiet = new WeekRearranger.Ask(SATURDAY, SUNDAY, Set.of(), Map.of(), Map.of(), Map.of());
        assertThat(breaks(intervals, SATURDAY, List.of(longRun), false, quiet)).containsExactly(Broken.HARD_BACK_TO_BACK);

        WeekRearranger.Session easy = session(SportType.RUNNING, SessionKind.EASY_RUN, SATURDAY);
        WeekRearranger.Session another = session(SportType.RUNNING, SessionKind.EASY_RUN, SUNDAY);
        assertThat(breaks(easy, SATURDAY, List.of(another), true, quiet)).containsExactly(Broken.SAME_TWO_DAYS_RUNNING);
        assertThat(breaks(easy, SATURDAY, List.of(another), false, quiet)).as("senza la scelta si può").isEmpty();

        WeekRearranger.Ask tiredLegs = quiet.withTired(Map.of(SATURDAY, Set.of(SessionLoads.Region.LOWER)));
        assertThat(breaks(easy, SATURDAY, List.of(), false, tiredLegs)).containsExactly(Broken.TIRED_ZONE);
    }

    @Test
    @DisplayName("corsa e palestra nello stesso giorno, solo per chi in «Organizza» le ha scelte separate (M4)")
    void runAndGymApart() {
        WeekRearranger.Session gym = session(SportType.STRENGTH, SessionKind.STRENGTH, SUNDAY);
        WeekRearranger.Session easy = session(SportType.RUNNING, SessionKind.EASY_RUN, SATURDAY);
        WeekRearranger.Ask quiet = new WeekRearranger.Ask(SATURDAY, SUNDAY, Set.of(), Map.of(), Map.of(), Map.of());
        WeekRearranger.Habits apart = new WeekRearranger.Habits(true, false, Set.of(), Set.of(), false, false);

        assertThat(WeekRearranger.breaks(easy, SUNDAY, List.of(gym), apart, quiet))
                .containsExactly(Broken.RUN_AND_GYM_SAME_DAY);
        assertThat(WeekRearranger.breaks(easy, SUNDAY, List.of(gym), WeekRearranger.Habits.none(), quiet))
                .as("senza la scelta si può").isEmpty();
        assertThat(WeekRearranger.breaks(easy, SATURDAY, List.of(gym), apart, quiet)).as("un altro giorno").isEmpty();
    }
}
