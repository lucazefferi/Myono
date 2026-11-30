package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PlannedDay;
import app.myono.model.SessionKind;
import app.myono.model.SportType;

/**
 * Un blocco verso una gara accanto agli altri allenamenti (30/11, Luca: «Scelta completa»): il giorno di una seduta dura del
 * blocco ({@link PlanCalendar#hardDayFor}) pesa le sedute d'altri come fa {@link MixedWeeks} per gli altri piani. Una dura
 * non sta nel giorno di una dura d'altri né il giorno dopo una seduta pesante per le gambe, se c'è un altro giorno; senza,
 * dopo le gambe resta, e accanto a una dura resta solo con il sì dell'atleta, detta, o salta, detta anche lei.
 */
class ARaceBlockSitsBesideTheOthersTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 7);
    private static final LocalDate TUESDAY = MONDAY.plusDays(1);
    private static final LocalDate RACE = MONDAY.plusWeeks(16);

    /** Lo scheletro della settimana: le ripetute il martedì, una corsa facile il giovedì, il lungo la domenica. */
    private static List<PlannedDay> week() {
        List<PlannedDay> days = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            LocalDate day = MONDAY.plusDays(i);
            SessionKind kind = switch (day.getDayOfWeek()) {
                case TUESDAY -> SessionKind.QUALITY;
                case THURSDAY -> SessionKind.EASY_RUN;
                case SUNDAY -> SessionKind.LONG_RUN;
                default -> null;
            };
            days.add(kind == null ? PlannedDay.rest(day) : PlannedDay.run(day, kind, new BigDecimal("8"), 330));
        }
        return days;
    }

    /** Una palestra pesante d'altri, nel giorno detto. */
    private static PlanWriter.Session heavyGym(LocalDate day) {
        return new PlanWriter.Session(day, SportType.STRENGTH, null, MixedWeeks.workoutOf(SportType.STRENGTH, null), null,
                null, List.of(), SessionLoads.Load.UNKNOWN, null);
    }

    private static PlanCalendar.RaceBeside beside(boolean hardOk, PlanWriter.Session... others) {
        return new PlanCalendar.RaceBeside(List.of(others), hardOk, new ArrayList<>(), new ArrayList<>());
    }

    private static LocalDate dayFor(PlanCalendar.RaceBeside beside, Set<DayOfWeek> unavailable) {
        Set<LocalDate> hardDays = new HashSet<>(Set.of(TUESDAY, MONDAY.plusDays(6)));
        return PlanCalendar.hardDayFor(TUESDAY, MONDAY, RACE, Set.of(), new HashSet<>(), unavailable, week(), hardDays,
                Set.of(), beside);
    }

    @Test
    @DisplayName("senza sedute d'altri le ripetute restano nel loro giorno, come prima")
    void aloneItStays() {
        assertThat(dayFor(beside(true), Set.of())).isEqualTo(TUESDAY);
    }

    @Test
    @DisplayName("una palestra pesante d'altri il martedì: le ripetute vanno in un altro giorno, né quello né il mercoledì dopo")
    void aHardBesideMovesAway() {
        PlanCalendar.RaceBeside beside = beside(true, heavyGym(TUESDAY));
        LocalDate on = dayFor(beside, Set.of());
        assertThat(on).as("un altro giorno della settimana").isNotNull().isNotEqualTo(TUESDAY)
                .isNotEqualTo(TUESDAY.plusDays(1));
        assertThat(beside.together).as("e niente di duro insieme").isEmpty();
    }

    @Test
    @DisplayName("senza un altro giorno: con il sì le ripetute restano accanto e il giorno si dice, senza saltano e si dice")
    void withoutAnotherDayItIsAsked() {
        Set<DayOfWeek> onlyTheSkeleton = EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY,
                DayOfWeek.SATURDAY);
        PlanCalendar.RaceBeside yes = beside(true, heavyGym(TUESDAY));
        assertThat(dayFor(yes, onlyTheSkeleton)).isEqualTo(TUESDAY);
        assertThat(yes.together).containsExactly(TUESDAY);

        PlanCalendar.RaceBeside no = beside(false, heavyGym(TUESDAY));
        assertThat(dayFor(no, onlyTheSkeleton)).as("«Non metterle»: salta").isNull();
        assertThat(no.skipped).containsExactly(TUESDAY);
        assertThat(no.together).isEmpty();
    }

    @Test
    @DisplayName("il giorno dopo le gambe pesanti d'altri: le ripetute si spostano se possono, se no restano, senza chiedere")
    void afterHeavyLegsIsAPreference() {
        PlanCalendar.RaceBeside beside = beside(false, heavyGym(MONDAY));
        assertThat(dayFor(beside, Set.of())).as("con un giorno libero si spostano").isNotEqualTo(TUESDAY);

        Set<DayOfWeek> onlyTheSkeleton = EnumSet.of(DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY);
        PlanCalendar.RaceBeside stays = beside(false, heavyGym(MONDAY));
        assertThat(dayFor(stays, onlyTheSkeleton)).as("senza, restano").isEqualTo(TUESDAY);
        assertThat(stays.skipped).as("e non è una dura accanto a una dura: niente da dire").isEmpty();
        assertThat(stays.together).isEmpty();
    }
}
