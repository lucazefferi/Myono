package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.MealCorrectionForm;
import app.myono.dto.MealEstimate;
import app.myono.model.NutritionEntry;
import app.myono.model.NutritionSource;
import app.myono.repository.NutritionEntryRepository;
import app.myono.repository.UserGoalRepository;
import app.myono.util.IdGenerator;

/**
 * Correcting a meal changes the words; the figures follow.
 *
 * <p>Reported with a screenshot of the pencil dialog: a description box, then boxes for calories,
 * protein, carbohydrate and fat, all typed by hand. Davide: <i>"quando modifico un pasto registrato
 * deve permettermi solo di modificare grammatura totale e testo, i macro deve poi ricalcolarli lui.
 * Nessuna modifica da solo i macro assunti se usa l'app apposta per calcolarli"</i>.
 *
 * <p>The old design was built to make a correction free — hand-typed numbers call no model — and had
 * the reasoning inside out: the athlete came to the pencil because the numbers were wrong, and was
 * asked to supply the right ones. Nobody knows that 150 g of grilled beef is 60 g of protein.
 *
 * <p>So it costs what a new estimate costs, and the three ways it does not are what this pins: words
 * that did not change, words already on file, and a correction that could not be read.
 */
class MealCorrectionTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID ENTRY = UUID.randomUUID();

    private NutritionEntryRepository entries;
    private MealEstimateService estimates;
    private NutritionService service;
    private NutritionEntry stored;
    private app.myono.repository.NutritionItemRepository foods;

    @BeforeEach
    void setUp() {
        entries = mock(NutritionEntryRepository.class);
        estimates = mock(MealEstimateService.class);
        foods = mock(app.myono.repository.NutritionItemRepository.class);

        AthleteClock clock = mock(AthleteClock.class);
        when(clock.dayOfEating(ATHLETE)).thenReturn(LocalDate.of(2026, 8, 20));

        service = new NutritionService(entries, estimates, mock(NutritionTargets.class),
                mock(UserService.class), clock, mock(IdGenerator.class),
                mock(UserGoalRepository.class), foods);

        stored = entry("150 g di carne di manzo grigliata", 550, NutritionSource.PHOTO);
        when(entries.findByIdAndUserId(ENTRY, ATHLETE)).thenReturn(Optional.of(stored));
        when(entries.lastMatching(eq(ATHLETE), anyString())).thenReturn(Optional.empty());
    }

    /**
     * The reported case: the athlete fixes the weight, and the application does the arithmetic.
     *
     * <p>Everything moves together — the words, the five figures, and the source, which becomes the
     * model's again because these numbers are the model's reading of the corrected words.
     */
    @Test
    @DisplayName("correcting the words re-estimates the figures from them")
    void theFiguresAreWorkedOutAgain() {
        when(estimates.estimate(eq(ATHLETE), eq("100 g di carne di manzo grigliata"), any()))
                .thenReturn(new MealEstimate("100 g di carne di manzo grigliata", 370,
                        BigDecimal.ZERO, new BigDecimal("40.0"), new BigDecimal("23.0"), null));

        var result = service.correct(ATHLETE, ENTRY,
                new MealCorrectionForm("100 g di carne di manzo grigliata"));

        assertThat(result.errorKey()).isNull();
        assertThat(stored.getDescription()).isEqualTo("100 g di carne di manzo grigliata");
        assertThat(stored.getKcal()).isEqualTo(370);
        assertThat(stored.getProteinG()).isEqualByComparingTo("40.0");
        assertThat(stored.getSource())
                .as("the figures are the model's reading of the new words, not hand-typed")
                .isEqualTo(NutritionSource.TEXT);
        verify(entries).save(stored);
    }

    /**
     * Gli alimenti (03/11) seguono le parole come le cifre: quelli di prima descrivevano il pasto sbagliato, e la
     * correzione li sostituisce con quelli della stima nuova - anche con nessuno, se la stima nuova non ne ha.
     */
    @Test
    @DisplayName("una correzione sostituisce gli alimenti del pasto con quelli della stima nuova")
    void theFoodsFollowTheWords() {
        var beef = new app.myono.dto.MealItem("Manzo alla griglia", "100 g", 370, 0, 40, 23);
        when(estimates.estimate(eq(ATHLETE), eq("100 g di carne di manzo grigliata"), any()))
                .thenReturn(new MealEstimate("100 g di carne di manzo grigliata", 370,
                        BigDecimal.ZERO, new BigDecimal("40.0"), new BigDecimal("23.0"), null, List.of(beef)));
        service.correct(ATHLETE, ENTRY, new MealCorrectionForm("100 g di carne di manzo grigliata"));
        verify(foods).replace(ATHLETE, ENTRY, List.of(beef));

        when(estimates.estimate(eq(ATHLETE), eq("un panino"), any()))
                .thenReturn(new MealEstimate("un panino", 400, null, null, null, null));
        service.correct(ATHLETE, ENTRY, new MealCorrectionForm("un panino"));
        verify(foods).replace(ATHLETE, ENTRY, List.of());
    }

    /**
     * The key follows the words, or the corrected figures answer for the meal that was wrong.
     *
     * <p>The column was {@code updatable = false} when a correction changed only the numbers, and
     * leaving it that way would have filed the new figures under the old description — silently,
     * because Hibernate drops a non-updatable column from the UPDATE without a word.
     */
    @Test
    @DisplayName("the reuse key is rewritten to the corrected words")
    void theKeyFollowsTheWords() {
        when(estimates.estimate(any(), anyString(), any()))
                .thenReturn(new MealEstimate("x", 370, null, null, null, null));

        service.correct(ATHLETE, ENTRY, new MealCorrectionForm("100 g di carne di manzo grigliata"));

        assertThat(stored.getDescriptionKey())
                .isEqualTo(NutritionService.reuseKey("100 g di carne di manzo grigliata", List.of()));
    }

    /**
     * Correcting into something already on file spends nothing.
     *
     * <p>The same reuse rule as logging, deliberately reusing the same method: a correction and a
     * fresh entry cannot disagree about what counts as the same meal.
     */
    @Test
    @DisplayName("correcting into a meal already logged costs no interaction")
    void aKnownMealIsNotEstimatedAgain() {
        NutritionEntry known = entry("100 g di pasta", 350, NutritionSource.TEXT);
        when(entries.lastMatching(eq(ATHLETE),
                eq(NutritionService.reuseKey("100 g di pasta", List.of()))))
                .thenReturn(Optional.of(known));

        service.correct(ATHLETE, ENTRY, new MealCorrectionForm("100 g di pasta"));

        verify(estimates, never()).estimate(any(), anyString(), any());
        assertThat(stored.getKcal()).isEqualTo(350);
        assertThat(stored.isReused()).isTrue();
    }

    /**
     * Opening the pencil and saving without typing costs nothing and changes nothing.
     *
     * <p>The estimate on file is already the estimate for those words: asking again would spend an
     * interaction to be told the same thing.
     */
    @Test
    @DisplayName("words that did not change are not re-estimated")
    void anUnchangedCorrectionIsFree() {
        service.correct(ATHLETE, ENTRY,
                new MealCorrectionForm("150 g di carne di manzo grigliata"));
        service.correct(ATHLETE, ENTRY, new MealCorrectionForm("   "));

        verify(estimates, never()).estimate(any(), anyString(), any());
        verify(entries, never()).save(any());
    }

    /**
     * A correction that cannot be read leaves the row alone.
     *
     * <p>The old figures under the old words are a worse answer than the new ones, and a better
     * answer than new words with nothing underneath them.
     */
    @Test
    @DisplayName("an unreadable correction changes nothing and says why")
    void anUnreadableCorrectionKeepsTheOldRow() {
        when(estimates.estimate(any(), anyString(), any()))
                .thenReturn(new MealEstimate(null, null, null, null, null,
                        "nutrition.error.providerDown"));

        var result = service.correct(ATHLETE, ENTRY, new MealCorrectionForm("qwertyuiop"));

        assertThat(result.errorKey()).isEqualTo("nutrition.error.providerDown");
        assertThat(stored.getDescription()).isEqualTo("150 g di carne di manzo grigliata");
        assertThat(stored.getKcal()).isEqualTo(550);
        verify(entries, never()).save(any());
    }

    /** Somebody else's entry id is simply not there, and nothing is estimated for it. */
    @Test
    @DisplayName("an entry belonging to another athlete is not corrected")
    void anotherAthletesEntryIsNotFound() {
        UUID stranger = UUID.randomUUID();
        when(entries.findByIdAndUserId(ENTRY, stranger)).thenReturn(Optional.empty());

        assertThat(service.correct(stranger, ENTRY, new MealCorrectionForm("100 g di pasta"))
                .errorKey()).isNull();
        verify(estimates, never()).estimate(any(), anyString(), any());
        verify(entries, never()).save(any());
    }

    private static NutritionEntry entry(String description, int kcal, NutritionSource source) {
        return new NutritionEntry(UUID.randomUUID(), ATHLETE, LocalDate.of(2026, 8, 20),
                description, NutritionService.reuseKey(description, List.of()), kcal,
                new BigDecimal("0.0"), new BigDecimal("60.0"), new BigDecimal("35.0"),
                source, false);
    }
}
