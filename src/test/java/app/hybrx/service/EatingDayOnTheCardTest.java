package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.AthleteProfile;
import app.hybrx.dto.MacroTargetForm;
import app.hybrx.model.Accent;
import app.hybrx.model.Lifestyle;
import app.hybrx.model.Sex;
import app.hybrx.model.SupportedLanguage;
import app.hybrx.model.Theme;
import app.hybrx.repository.NutritionEntryRepository;
import app.hybrx.repository.UserGoalRepository;
import app.hybrx.util.IdGenerator;

/**
 * The card counts the day of eating, which between midnight and five is not today's date.
 *
 * <p>Reported by Davide at 03:20 with a screenshot: "commenta il pasto caricato ma non lo calcola".
 * The meal was in the database and the coach's line about it was on the screen, and the counters
 * said 0 / 2000 kcal.
 *
 * <p>Nothing was lost. Everything that writes a meal files it under {@code dayOfEating} — the day
 * turns at 04:00 (03:00 until 25/09), because the plate somebody finishes at half past midnight belongs to the evening
 * they are still having — and this one reader was asking for {@code today}. The two agree for
 * nineteen hours out of twenty-four, which is exactly why it went unnoticed: the bug is only visible
 * to somebody using the application in the small hours.
 *
 * <p>Guarded by the hour rather than by the code, so the assertion is the athlete's experience: log
 * a meal at three in the morning, and the card that counts it must be looking at the same day the
 * meal was filed under.
 */
class EatingDayOnTheCardTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    /** Ventitre agosto alle 03:20, che e' l'ora dello screenshot. */
    private static final LocalDate CALENDAR_DAY = LocalDate.of(2026, 8, 23);

    /** Lo stesso momento, per chi sta ancora finendo la serata del ventidue. */
    private static final LocalDate DAY_OF_EATING = LocalDate.of(2026, 8, 22);

    @Test
    @DisplayName("at three in the morning the card reads the evening still being had, not the date")
    void theCardCountsTheDayTheMealWasFiledUnder() {
        NutritionEntryRepository entries = mock(NutritionEntryRepository.class);
        UserService users = mock(UserService.class);
        NutritionTargets targets = mock(NutritionTargets.class);
        AthleteClock clock = mock(AthleteClock.class);
        AthleteProfile profile = new AthleteProfile("Davide", "d@e.f", LocalDate.of(1990, 4, 2),
                new BigDecimal("78"), new BigDecimal("182"), null, SupportedLanguage.ITALIAN,
                Theme.DARK, Accent.ATOMIC, Sex.MALE, Lifestyle.ACTIVE, null,
                null, null, null, "Europe/Rome", false);

        when(users.getProfile(ATHLETE)).thenReturn(profile);
        when(users.getMacroTargets(ATHLETE)).thenReturn(new MacroTargetForm());
        when(clock.today(profile)).thenReturn(CALENDAR_DAY);
        when(clock.dayOfEating(profile)).thenReturn(DAY_OF_EATING);
        when(targets.forAthlete(any(), anyList(), any(), org.mockito.ArgumentMatchers.anyBoolean()))
                .thenReturn(new NutritionTargets.Targets(2000, 278, 185, 66));
        when(entries.findByUserIdAndLoggedOnOrderByCreatedAtDesc(ATHLETE, DAY_OF_EATING))
                .thenReturn(List.of());

        NutritionService service = new NutritionService(entries, mock(MealEstimateService.class),
                targets, users, clock, mock(IdGenerator.class), mock(UserGoalRepository.class),
                mock(HealthStepsService.class));

        var day = service.today(ATHLETE);

        verify(entries).findByUserIdAndLoggedOnOrderByCreatedAtDesc(ATHLETE, DAY_OF_EATING);
        verify(entries, never()).findByUserIdAndLoggedOnOrderByCreatedAtDesc(ATHLETE, CALENDAR_DAY);
        assertThat(day.day())
                .as("and the card names that day too, so the heading and the total agree")
                .isEqualTo(DAY_OF_EATING);
    }

    /**
     * La strada B (20/10): con la giornata del telefono di quel giorno alimentare, l'obiettivo parte dalla base senza
     * movimento, perché il movimento lo toglie il monitor misurato. Lo stesso giorno della carta «Bruciate oggi».
     */
    @Test
    @DisplayName("con la giornata del telefono l'obiettivo del giorno si chiede misurato, senza no")
    void aPhoneDayAsksForTheMeasuredTarget() {
        NutritionEntryRepository entries = mock(NutritionEntryRepository.class);
        UserService users = mock(UserService.class);
        NutritionTargets targets = mock(NutritionTargets.class);
        AthleteClock clock = mock(AthleteClock.class);
        HealthStepsService phone = mock(HealthStepsService.class);
        AthleteProfile profile = new AthleteProfile("Davide", "d@e.f", LocalDate.of(1990, 4, 2),
                new BigDecimal("78"), new BigDecimal("182"), null, SupportedLanguage.ITALIAN,
                Theme.DARK, Accent.ATOMIC, Sex.MALE, Lifestyle.ACTIVE, null,
                null, null, null, "Europe/Rome", false);
        when(users.getProfile(ATHLETE)).thenReturn(profile);
        when(users.getMacroTargets(ATHLETE)).thenReturn(new MacroTargetForm());
        when(clock.dayOfEating(profile)).thenReturn(DAY_OF_EATING);
        when(targets.forAthlete(any(), anyList(), any(), org.mockito.ArgumentMatchers.anyBoolean()))
                .thenReturn(new NutritionTargets.Targets(2000, 278, 185, 66));
        when(entries.findByUserIdAndLoggedOnOrderByCreatedAtDesc(ATHLETE, DAY_OF_EATING)).thenReturn(List.of());
        NutritionService service = new NutritionService(entries, mock(MealEstimateService.class),
                targets, users, clock, mock(IdGenerator.class), mock(UserGoalRepository.class), phone);

        service.today(ATHLETE);
        verify(targets).forAthlete(any(), anyList(), any(), org.mockito.ArgumentMatchers.eq(false));

        when(phone.energyOf(ATHLETE, DAY_OF_EATING)).thenReturn(java.util.Optional.of(
                new app.hybrx.repository.HealthStepsRepository.DayEnergy(420, 1350)));
        service.today(ATHLETE);
        verify(targets).forAthlete(any(), anyList(), any(), org.mockito.ArgumentMatchers.eq(true));
    }
}
