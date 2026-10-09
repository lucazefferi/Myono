package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.PlanBlockView;
import app.hybrx.dto.TrainingPlanView;
import app.hybrx.model.PlannedSession;
import app.hybrx.model.SportType;
import app.hybrx.model.TrainingPlanBlock;

/**
 * <b>Il carico che cresce, in un piano di schede</b> (DA-FARE §37 L3, decisione 12 dell'08/10): la settimana del piano
 * fa crescere la seduta solo se l'atleta l'ha chiesto, lo scarico verso la gara prevale sempre, e la pagina dice di
 * quanto («+14% sul carico della prima», «17 km (+1)»).
 */
class TheLoadGrowsOnASchedulePlanTest {

    private static final TrainingPlanView LONG = new TrainingPlanView(UUID.randomUUID(), "Lungo", null, List.of(), 0,
            SportType.RUNNING, List.of(app.hybrx.dto.UniformBlocks.view(UUID.randomUUID(), TrainingPlanBlock.Kind.WORK, 1, 16000,
                    null, "6:00/km", null, null)));

    private static ScheduleWeeks.Slot week(int number, LoadGrowth.RaceDay day) {
        return new ScheduleWeeks.Slot(LocalDate.of(2026, 10, 12).plusWeeks(number - 1L), LONG, number, day);
    }

    @Test
    @DisplayName("cresce solo se chiesto; la gara prevale sulla crescita")
    void growthIsAChoiceAndTheRaceWins() {
        assertThat(PlanCalendar.factorOf(week(3, LoadGrowth.RaceDay.NORMAL), SportType.RUNNING, false)).isEqualTo(1.0);
        assertThat(PlanCalendar.factorOf(week(3, LoadGrowth.RaceDay.NORMAL), SportType.RUNNING, true)).isEqualTo(1.14);
        assertThat(PlanCalendar.factorOf(week(3, LoadGrowth.RaceDay.EASY), SportType.RUNNING, true)).isEqualTo(0.5);
        assertThat(PlanCalendar.factorOf(week(4, LoadGrowth.RaceDay.NORMAL), SportType.STRENGTH, true))
                .as("il fattore c'e', ma la palestra non cresce qui: LoadGrowth.grow la lascia com'e'")
                .isEqualTo(LoadGrowth.factor(4, SportType.STRENGTH));
        assertThat(LoadGrowth.grow(SportType.STRENGTH, null, 50, 1.14).minutes()).isEqualTo(50);
    }

    @Test
    @DisplayName("la carta: la prima settimana e' la scheda, poi +7% e +14%, la quarta scarica e dice da quando si riparte")
    void theCardSaysTheWeek() {
        assertThat(SchedulePlanService.growthOf(0)).isNull();
        assertThat(SchedulePlanService.growthOf(1)).isEqualTo(new app.hybrx.dto.SchedulePlanView.Growth(0, false, 4));
        assertThat(SchedulePlanService.growthOf(3)).isEqualTo(new app.hybrx.dto.SchedulePlanView.Growth(14, false, 4));
        assertThat(SchedulePlanService.growthOf(4).deload()).isTrue();
        assertThat(SchedulePlanService.growthOf(5)).isEqualTo(new app.hybrx.dto.SchedulePlanView.Growth(7, false, 8));
    }

    @Test
    @DisplayName("la riga della seduta: «(+1)» sopra la scheda, «(−5,5)» nello scarico, niente sulla scheda com'e'")
    void theRowSaysHowMuch() {
        assertThat(SchedulePlanService.deltaOf(session(new BigDecimal("17.0")), LONG)).isEqualTo("+1");
        assertThat(SchedulePlanService.deltaOf(session(new BigDecimal("10.5")), LONG)).isEqualTo("−5,5");
        assertThat(SchedulePlanService.deltaOf(session(new BigDecimal("16.0")), LONG)).isNull();
        assertThat(SchedulePlanService.deltaOf(session(new BigDecimal("16.0")), null)).isNull();
    }

    private static PlannedSession session(BigDecimal km) {
        PlannedSession one = new PlannedSession(UUID.randomUUID());
        one.describe(SportType.RUNNING, LocalDate.of(2026, 10, 17), null, km, null, LONG.id(), "Lungo");
        return one;
    }
}
