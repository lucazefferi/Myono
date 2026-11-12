package app.myono.model;

import java.time.LocalDate;

/**
 * How old somebody has to be to hold an account here.
 *
 * <p>Sixteen, which is the age at which a minor can consent to their own data being processed under
 * the GDPR in Italy (art. 8 GDPR and art. 2-quinquies of the Codice privacy). This application asks
 * for health data on the very first screen and there is no guardian anywhere in the flow to ask
 * instead, so under sixteen the answer is no rather than "ask a parent later".
 *
 * <p>Here, and only here, because the rule was enforced in one place and not the other: registration
 * refused a birth date under sixteen and the guided setup — which asks for the same date again, on
 * the first question — accepted anything in the past. A rule with two homes is a rule with one
 * loophole. Every road that writes a birth date asks it: registration ({@code RegistrationService}) and
 * {@code UserService.updateProfile}, which the setup and the profile go through.
 */
public final class AccountAge {

    /** Years. */
    public static final int MINIMUM = 16;

    private AccountAge() {
    }

    /**
     * Whether somebody born on this date is old enough on this day.
     *
     * <p>Today is passed in, not read here: an annotation has no clock, and a method with one reads the
     * machine's - UTC on Railway, where somebody turning sixteen today and signing up between midnight and
     * one in Rome was refused (taglio 10, D14, 27/09). The one "today" for this rule is the service's,
     * in {@code app.time-zone} ({@code AthleteClock.serviceToday}), never the zone a browser reports: a
     * rule the law sets does not depend on a value the athlete's browser writes (critica del server, E7).
     *
     * @param birthDate the date given, or null
     * @param today     the day to count to, in the service's zone
     * @return false for a null date and for anybody under {@link #MINIMUM}
     */
    public static boolean oldEnough(LocalDate birthDate, LocalDate today) {
        return birthDate != null && !birthDate.isAfter(today.minusYears(MINIMUM));
    }

    /** The most recent birth date that is old enough on this day: the {@code max} of a date field. */
    public static LocalDate latestBirthDate(LocalDate today) {
        return today.minusYears(MINIMUM);
    }
}
