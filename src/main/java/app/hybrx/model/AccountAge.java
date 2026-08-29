package app.hybrx.model;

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
 * loophole.
 */
public final class AccountAge {

    /** Years. */
    public static final int MINIMUM = 16;

    private AccountAge() {
    }

    /**
     * Whether somebody born on this date is old enough today.
     *
     * <p>Computed against the current date rather than declared on a form, because it is a question
     * about today: an annotation has no clock, and a date that was too young last year is not too
     * young for ever.
     *
     * @param birthDate the date given, or null
     * @return false for a null date and for anybody under {@link #MINIMUM}
     */
    public static boolean oldEnough(LocalDate birthDate) {
        return birthDate != null && !birthDate.isAfter(LocalDate.now().minusYears(MINIMUM));
    }
}
