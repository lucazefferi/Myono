package app.myono.dto;



import app.myono.model.Accent;
import app.myono.model.AthleteType;
import app.myono.model.Lifestyle;
import app.myono.model.LookStyle;
import app.myono.model.Sex;
import app.myono.model.SupportedLanguage;
import app.myono.model.Theme;
import app.myono.model.UserAccount;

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
        SupportedLanguage preferredLanguage,
        Theme preferredTheme,
        Accent preferredAccent,
        Sex sex,
        Lifestyle lifestyle,
        /**
         * Come l'atleta si definisce: ibrido, corridore, powerlifter… Null quando non l'ha detto.
         *
         * <p>Qui dentro e non letto a parte per la stessa ragione di tutto il resto: ogni pagina
         * legge gia' questa riga una volta, e una seconda query per una parola disferebbe il lavoro
         * che ha portato una resa a una lettura sola della tabella users.
         */
        AthleteType athleteType,
        BigDecimal waistCm,
        BigDecimal neckCm,
        BigDecimal hipCm,
        /**
         * IANA zone id reported by the athlete's browser, or null when it is not known.
         *
         * <p>Here rather than fetched separately because every page already reads this row once,
         * and the day boundary is needed on the pages that read it - the nutrition monitor, the
         * expenditure tile. A second lookup for one string would have undone the work that got a
         * page render from four reads of the users table down to one.
         */
        String timeZone,

        /**
         * Whether the guided setup is still open for this athlete.
         *
         * <p>Here rather than fetched separately because every page already reads this row once, and
         * the side menu offers the way back into the setup on every page while it is open. A second
         * lookup for one boolean would have undone the work that got a page render down to one read of
         * the users table.
         */
        boolean onboardingPending,

        /**
         * Bento or Vetro (V226), the axis beside the palette: here for the same reason as the accent - every page writes it
         * into {@code <html data-style="…">}, and the row is already read once per page.
         */
        LookStyle preferredStyle,

        /**
         * The drawing the silhouette of the home opens on (V303): the anatomical one when true. Here like the style: the
         * home reads this row already, and a lookup of its own for one boolean would be a second read of the table.
         */
        boolean anatomicalFigure) {

    public static AthleteProfile from(UserAccount account) {
        return new AthleteProfile(
                account.getDisplayName(),
                account.getEmail(),
                account.getBirthDate(),
                account.getWeightKg(),
                account.getHeightCm(),
                account.getMaxHr(),
                account.getPreferredLanguage(),
                account.getPreferredAccent().theme(),
                account.getPreferredAccent(),
                account.getSex(),
                account.getLifestyle(),
                account.getAthleteType(),
                account.getWaistCm(),
                account.getNeckCm(),
                account.getHipCm(),
                account.getTimeZone(),
                account.getOnboardingDoneAt() == null,
                account.getPreferredStyle(),
                account.isAnatomicalFigure());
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

    /**
     * Whether the numbers the application actually needs are missing.
     *
     * <p>Registration asks for an email and a password and nothing else, which is the right trade
     * — nobody should have to fill a medical questionnaire before seeing the product. The cost is
     * that a fresh account can import workouts and get a dashboard that explains nothing, with no
     * hint that the fix is two fields away. This is what the setup banner keys off.
     *
     * <p>Goals count, and are not padding: they are the difference between a coach that answers
     * about training and one that answers about your training.
     */
    public boolean isIncomplete() {
        return effectiveMaxHr() == null
                || weightKg == null
                || heightCm == null
                || sex == null
                // No goals in this list any more. They are not part of the profile: they live on
                // /goals, they are a structured set rather than a paragraph, and a profile is
                // complete when it can support the estimates - weight, height, sex, lifestyle,
                // heart rate. Nagging about goals from the profile banner sent athletes to a page
                // that no longer had a goals field on it.
                || lifestyle == null;
    }

    /**
     * The activity factor to multiply resting metabolism by.
     *
     * <p>Here rather than at each caller so "not answered yet" has one meaning in one place: the
     * middle of the range, which is the constant this application applied to everybody before the
     * question existed.
     */
    public double activityFactor() {
        return (lifestyle == null ? Lifestyle.DEFAULT : lifestyle).activityFactor();
    }

    /**
     * Whether the one gap that breaks arithmetic is present.
     *
     * <p>Without a maximum heart rate — declared, or derived from a birth date — TRIMP cannot be
     * computed, so every workout scores zero training load, and readiness and the acute:chronic
     * ratio have nothing to work from. The dashboard is not merely vaguer; it is empty, and it
     * cannot say why. Everything else on the profile makes the coach's answers better; this one
     * decides whether there are any numbers at all.
     */
    public boolean cannotComputeTrainingLoad() {
        return effectiveMaxHr() == null;
    }
}
