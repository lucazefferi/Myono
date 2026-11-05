package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.TestJson;
import app.hybrx.dto.DisciplineMix;
import app.hybrx.dto.PlanWishes;
import app.hybrx.model.PlanPurpose;
import app.hybrx.model.SportType;

/**
 * Il riquadro di «Nuovo piano» cambia le settimane (05/11, Luca: <i>«deve essere proprio solo un riquadro in cui l'utente può
 * scrivere cose e la creazione del piano le tiene in considerazione»</i>, con «domenica sempre corsa, lunedì sempre palestra,
 * mai attività pesanti al giovedì»). Il modello legge le parole in un elenco chiuso ({@link PlanNoteReader#parse}), e
 * {@link MixedWeeks} dispone ogni settimana rispettandolo.
 */
class TheNoteShapesThePlanWeeksTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 2);
    private static final DisciplineMix MIX = DisciplineMix.read("RUNNING:2,STRENGTH:2,SWIMMING:1");
    private static final PlanWishes LUCA = new PlanWishes(Set.of(),
            Map.of(DayOfWeek.SUNDAY, SportType.RUNNING, DayOfWeek.MONDAY, SportType.STRENGTH), Set.of(DayOfWeek.THURSDAY));

    private static PlanWriter.Spec spec() {
        return new PlanWriter.Spec(PlanPurpose.IMPROVE_SPORT, SportType.RUNNING, null, MONDAY, MONDAY,
                MONDAY.plusWeeks(8).minusDays(1), null, 5, EnumSet.noneOf(DayOfWeek.class), Set.of(), new BigDecimal("25"),
                330, false);
    }

    private static PlanWriter.Session on(MixedWeeks.Week week, DayOfWeek day) {
        return week.sessions().stream().map(MixedWeeks.Placed::session).filter(one -> one.day().getDayOfWeek() == day)
                .findFirst().orElse(null);
    }

    @Test
    @DisplayName("domenica corsa, lunedì palestra, giovedì niente di duro: ogni settimana")
    void everyWeekKeepsTheWords() {
        List<MixedWeeks.Week> weeks = MixedWeeks.write(spec(), MIX, new MixedWeeks.Extras(List.of(), false, List.of(), LUCA));

        assertThat(weeks).hasSize(8);
        for (MixedWeeks.Week week : weeks) {
            assertThat(on(week, DayOfWeek.SUNDAY)).as("settimana " + week.number() + ", domenica").isNotNull()
                    .extracting(PlanWriter.Session::sport).isEqualTo(SportType.RUNNING);
            assertThat(on(week, DayOfWeek.MONDAY)).as("settimana " + week.number() + ", lunedì").isNotNull()
                    .extracting(PlanWriter.Session::sport).isEqualTo(SportType.STRENGTH);
            PlanWriter.Session thursday = on(week, DayOfWeek.THURSDAY);
            assertThat(thursday == null || !thursday.workout().hard())
                    .as("settimana " + week.number() + ", giovedì: " + (thursday == null ? "-" : thursday.workout())).isTrue();
            assertThat(week.sessions()).as("settimana " + week.number() + ": le volte di sempre").hasSize(5);
        }
    }

    @Test
    @DisplayName("senza le parole le settimane sono un'altra cosa: la regola non è verde per caso")
    void withoutTheWordsTheWeeksDiffer() {
        List<MixedWeeks.Week> weeks = MixedWeeks.write(spec(), MIX);

        assertThat(weeks).anyMatch(week -> {
            PlanWriter.Session sunday = on(week, DayOfWeek.SUNDAY);
            PlanWriter.Session monday = on(week, DayOfWeek.MONDAY);
            return sunday == null || sunday.sport() != SportType.RUNNING || monday == null
                    || monday.sport() != SportType.STRENGTH;
        });
    }

    @Test
    @DisplayName("la risposta del modello resta nel vocabolario: giorni veri, discipline del piano, un giorno «no» vince")
    void theReplyStaysInsideTheList() {
        PlanNoteReader reader = new PlanNoteReader(mock(CoachClient.class), mock(AiBudgetGuard.class),
                mock(AiMetrics.class), TestJson.mapper());

        PlanWishes read = reader.parse("""
                {"off":["wednesday","someday"],
                 "sports":[{"day":"sunday","sport":"running"},{"day":"monday","sport":"swimming"},
                           {"day":"wednesday","sport":"strength"},{"day":"friday","sport":"strength"}],
                 "easy":["thursday","wednesday"]}""", List.of(SportType.RUNNING, SportType.STRENGTH));

        assertThat(read.off()).containsExactly(DayOfWeek.WEDNESDAY);
        assertThat(read.sports()).as("il nuoto non è del piano, il mercoledì è un giorno «no»")
                .isEqualTo(Map.of(DayOfWeek.SUNDAY, SportType.RUNNING, DayOfWeek.FRIDAY, SportType.STRENGTH));
        assertThat(read.easy()).containsExactly(DayOfWeek.THURSDAY);
        assertThat(reader.parse("non è JSON", List.of(SportType.RUNNING)).isEmpty()).isTrue();
    }

    @Test
    @DisplayName("il piano tiene le regole nella sua colonna, senza i giorni «no», e le rilegge uguali")
    void theColumnKeepsThem() {
        PlanWishes withOff = new PlanWishes(Set.of(DayOfWeek.MONDAY), LUCA.sports(), LUCA.easy());

        String column = withOff.withoutOff().column();
        assertThat(column).isEqualTo("MONDAY=STRENGTH;THURSDAY=EASY;SUNDAY=RUNNING").hasSizeLessThan(PlanWishes.COLUMN);
        assertThat(PlanWishes.read(column)).isEqualTo(LUCA);
        assertThat(PlanWishes.read("MONDAY=NOT_A_SPORT;NOTADAY=EASY")).isEqualTo(PlanWishes.NONE);
        assertThat(PlanWishes.NONE.column()).isNull();
    }
}
