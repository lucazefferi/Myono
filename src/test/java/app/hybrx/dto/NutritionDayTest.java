package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import app.hybrx.model.NutritionSource;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Summing a day, and the two things that would quietly corrupt the total.
 *
 * <p>The first is treating a null macro as zero. A plate photographed from above gives kcal and
 * little else; counting its missing protein as 0 g is arithmetically identical here but
 * semantically wrong everywhere it is averaged, which is the same reason V1 stores a missing power
 * reading as null.
 *
 * <p>The second is a bar wider than its track. Eating over the target is normal, and a fill of 140%
 * is a rendering bug — the number beside the bar already says the athlete went over.
 */
class NutritionDayTest {

    private static NutritionDay.Entry entry(Integer kcal, String carbs, String protein,
            String fat) {
        return new NutritionDay.Entry(UUID.randomUUID(), "150 g pollo", kcal,
                carbs == null ? null : new BigDecimal(carbs),
                protein == null ? null : new BigDecimal(protein),
                fat == null ? null : new BigDecimal(fat),
                NutritionSource.TEXT, false, Instant.now());
    }

    private static NutritionDay day(List<NutritionDay.Entry> entries) {
        return new NutritionDay(LocalDate.now(), entries,
                new NutritionDay.Targets(2400, 300, 140, 70, false, false));
    }

    @Test
    @DisplayName("totals add up what is known and skip what is not")
    void sumsOnlyWhatIsKnown() {
        NutritionDay today = day(List.of(
                entry(420, "45", "38", "8"),
                entry(180, "20", null, "4"),
                entry(null, null, null, null)));

        assertThat(today.totalKcal()).isEqualTo(600);
        assertThat(today.totalCarbsG()).isEqualByComparingTo("65");
        // The second entry has no protein: 38, not 38 plus a zero that was never measured.
        assertThat(today.totalProteinG()).isEqualByComparingTo("38");
    }

    @Test
    @DisplayName("an empty day sums to zero rather than failing")
    void anEmptyDayIsZero() {
        NutritionDay today = day(List.of());

        assertThat(today.isEmpty()).isTrue();
        assertThat(today.totalKcal()).isZero();
        assertThat(today.totalCarbsG()).isEqualByComparingTo("0");
        assertThat(today.macros()).hasSize(3);
    }

    @Test
    @DisplayName("a bar never exceeds its track, however much was eaten")
    void percentIsCapped() {
        assertThat(NutritionDay.percent(3600, 2400)).isEqualTo(100);
        assertThat(NutritionDay.percent(1200, 2400)).isEqualTo(50);
        assertThat(NutritionDay.percent(0, 2400)).isZero();
        // The calories net of a run before breakfast: an empty bar, not a class fill--15 that does
        // not exist and leaves the bar at its natural width, full.
        assertThat(NutritionDay.percent(-389, 2300)).isZero();
    }

    /** With no target there is nothing to be a percentage of, so the bar stays empty. */
    @Test
    @DisplayName("no target means an empty bar, not a full one")
    void noTargetMeansNoFill() {
        assertThat(NutritionDay.percent(500, null)).isZero();
        assertThat(NutritionDay.percent(500, 0)).isZero();
        assertThat(NutritionDay.percent(null, 2400)).isZero();
    }

    /**
     * Tre barre, e l'idratazione non c'e' piu'.
     *
     * <p>"Rimuovi idratazione da monitor nutrizionale." Era l'unica delle quattro che misurava una
     * cosa che questa applicazione non puo' vedere: chilocalorie, carboidrati, proteine e grassi
     * arrivano da una fotografia o da quello che l'atleta ha scritto, i millilitri d'acqua da
     * nessuno dei due - nessuno fotografa un bicchiere d'acqua. Restava a zero quasi sempre, e
     * faceva sembrare rotte anche le altre tre.
     */
    @Test
    @DisplayName("le tre barre escono nell'ordine in cui la carta le disegna, ognuna con il suo id")
    void macrosCarryTheirOwnIdentity() {
        assertThat(day(List.of()).macros()).extracting(NutritionDay.Macro::id)
                .containsExactly("carbs", "protein", "fat");
    }
}
