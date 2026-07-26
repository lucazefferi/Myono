package app.koraei.dto;



import app.koraei.model.SupportedLanguage;
import app.koraei.model.Theme;
import app.koraei.model.UserAccount;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Period;


/**
 * Read model of the athlete profile handed to views and, later, to the AI coach.
 *
 * <p>A DTO rather than the entity itself, because entities must not leave their module or reach
 * templates (spec §4.4): the view gets exactly these fields, with no lazy loading and no risk of a
 * template accidentally exposing the password hash.
 */
public record AthleteProfile(
        String displayName,
        String email,
        LocalDate birthDate,
        BigDecimal weightKg,
        BigDecimal heightCm,
        Short declaredMaxHr,
        String goals,
        SupportedLanguage preferredLanguage,
        Theme preferredTheme) {

    /** Default resting heart rate assumed when the athlete has not declared one (spec §9.4). */
    public static final int ASSUMED_RESTING_HR = 60;

    public static AthleteProfile from(UserAccount account) {
        return new AthleteProfile(
                account.getDisplayName(),
                account.getEmail(),
                account.getBirthDate(),
                account.getWeightKg(),
                account.getHeightCm(),
                account.getMaxHr(),
                account.getGoals(),
                account.getPreferredLanguage(),
                account.getPreferredTheme());
    }

    /**
     * Maximum heart rate to use in calculations: the declared value when present, otherwise the
     * classic 220 − age estimate (spec RF-08).
     *
     * @return the max HR in bpm, or empty when it cannot be determined because neither a declared
     *     value nor a birth date is available
     */
    public Integer effectiveMaxHr() {
        if (declaredMaxHr != null) {
            return declaredMaxHr.intValue();
        }
        if (birthDate == null) {
            return null;
        }
        return 220 - Period.between(birthDate, LocalDate.now()).getYears();
    }
}
