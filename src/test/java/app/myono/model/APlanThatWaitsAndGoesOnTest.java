package app.myono.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>Un piano di schede si ferma, riprende e va avanti; e una seduta toccata dall'atleta resta sua</b> (V152, DA-FARE §37
 * L4, decisioni 6 e 8 dell'08/10).
 */
class APlanThatWaitsAndGoesOnTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 12);

    @Test
    @DisplayName("la pausa conta le settimane da lunedi' a lunedi', la fine si sposta - una gara no")
    void aPauseMovesTheEndButNotTheRace() {
        MacroCycle plan = MacroCycle.ofSchedules(UUID.randomUUID(), MONDAY, MONDAY.plusWeeks(8).minusDays(1), false,
                false);
        plan.pause(MONDAY.plusDays(3));
        assertThat(plan.getStatus()).isEqualTo(CycleStatus.PAUSED);
        assertThat(plan.resume(MONDAY.plusWeeks(2).plusDays(1), false)).isEqualTo(2);
        assertThat(plan.getStatus()).isEqualTo(CycleStatus.ACTIVE);
        assertThat(plan.getPausedWeeks()).isEqualTo(2);
        assertThat(plan.getRaceOn()).isEqualTo(MONDAY.plusWeeks(10).minusDays(1));

        MacroCycle race = MacroCycle.ofSchedules(UUID.randomUUID(), MONDAY, MONDAY.plusWeeks(8), false, false);
        race.pause(MONDAY);
        race.resume(MONDAY.plusWeeks(1), true);
        assertThat(race.getRaceOn()).as("la gara e' quel giorno").isEqualTo(MONDAY.plusWeeks(8));
        assertThat(race.getPausedWeeks()).isEqualTo(1);
    }

    @Test
    @DisplayName("«Sempre» finisce dove arriva la finestra, e la segue")
    void foreverFollowsTheWindow() {
        MacroCycle plan = MacroCycle.ofSchedules(UUID.randomUUID(), MONDAY, MONDAY.plusDays(28), false, true);
        plan.writtenThrough(MONDAY.plusDays(35));
        assertThat(plan.getRaceOn()).isEqualTo(MONDAY.plusDays(35));
        MacroCycle fixed = MacroCycle.ofSchedules(UUID.randomUUID(), MONDAY, MONDAY.plusWeeks(12), false, false);
        fixed.writtenThrough(MONDAY.plusDays(28));
        assertThat(fixed.getRaceOn()).as("un piano a durata fissa tiene la sua fine").isEqualTo(MONDAY.plusWeeks(12));
    }

    @Test
    @DisplayName("una seduta spostata, accorciata, riaperta o riscritta dal modulo e' toccata; appena scritta no")
    void aSessionTheAthleteChangedIsTouched() {
        assertThat(born().isTouched()).isFalse();

        PlannedSession moved = loaded();
        moved.moveTo(MONDAY.plusDays(1));
        assertThat(moved.isTouched()).isTrue();

        PlannedSession eased = loaded();
        eased.resize(new BigDecimal("8.0"), java.util.Locale.ITALIAN);
        assertThat(eased.isTouched()).isTrue();

        PlannedSession shorter = loaded();
        shorter.resizeMinutes(30);
        assertThat(shorter.isTouched()).isTrue();

        PlannedSession reopened = loaded();
        reopened.reopen();
        assertThat(reopened.isTouched()).isTrue();

        PlannedSession rewritten = loaded();
        rewritten.describe(SportType.RUNNING, MONDAY, null, new BigDecimal("12.0"), null, null, "Lungo");
        assertThat(rewritten.isTouched()).as("il modulo della seduta, dopo la nascita").isTrue();
    }

    private static PlannedSession born() {
        PlannedSession one = new PlannedSession(UUID.randomUUID());
        one.describe(SportType.RUNNING, MONDAY, null, new BigDecimal("10.0"), null, null, "Lento");
        return one;
    }

    /** Una seduta come la rilegge Hibernate: non e' piu' nuova. */
    private static PlannedSession loaded() {
        PlannedSession one = born();
        one.written();
        return one;
    }
}
