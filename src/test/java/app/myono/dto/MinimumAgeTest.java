package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.AccountAge;
import app.myono.service.AthleteClockForTests;
import app.myono.service.UserService;
import app.myono.service.UserServiceForTests;

/**
 * Sixteen, everywhere the birth date is asked for.
 *
 * <p>Reported: <i>"la data di nascita nell'onboarding non deve accettare valori di età minori di 16
 * anni come nel form di registrazione"</i>. It was enforced at registration and nowhere else, so the
 * guided setup asked for the same date again on its first question and took whatever was typed —
 * same field, same person, two answers.
 *
 * <p>Sixteen is not a product preference. It is the age at which a minor can consent to their own
 * data being processed under the GDPR in Italy, and this application asks for health data on the
 * first screen with no guardian anywhere in the flow.
 *
 * <p>Moved on 27/09 (taglio 10, D5): the rule was an {@code @AssertTrue} on {@code ProfileForm}, with the
 * machine's clock, and its error was drawn by no template. It is now {@code UserService.ageRefusal}, on the
 * service's day, asked by every road that writes a birth date - the same four facts, asked of the new home.
 */
class MinimumAgeTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 9, 27);

    private final UserService users = UserServiceForTests.with(
            org.mockito.Mockito.mock(app.myono.repository.UserAccountRepository.class), AthleteClockForTests.rome());

    @Test
    @DisplayName("somebody under sixteen is refused")
    void underSixteenIsRefused() {
        assertThat(AccountAge.oldEnough(TODAY.minusYears(15), TODAY)).isFalse();
        assertThat(AccountAge.oldEnough(TODAY.minusYears(16).plusDays(1), TODAY))
                .as("a day short of the birthday is still a day short")
                .isFalse();
    }

    @Test
    @DisplayName("sixteen today is old enough")
    void sixteenTodayPasses() {
        assertThat(AccountAge.oldEnough(TODAY.minusYears(16), TODAY)).isTrue();
        assertThat(AccountAge.oldEnough(LocalDate.of(1990, 4, 2), TODAY)).isTrue();
    }

    /**
     * Whether the date is required at all is a different question, asked by the screen that needs
     * it. A blank field failing with "you are too young" is an accusation, not an error message.
     */
    @Test
    @DisplayName("a blank field is not an accusation")
    void aBlankDateIsNotTooYoung() {
        assertThat(users.ageRefusal(null)).isNull();
    }

    /** One rule, one definition — the loophole was having it in only one of the two places. */
    @Test
    @DisplayName("the setup's and the profile's rule is the account's rule")
    void oneDefinition() {
        // L'oggi del servizio, quello che users conta: non l'orologio della macchina accanto al suo.
        assertThat(users.ageRefusal(AthleteClockForTests.rome().serviceToday().minusYears(14)))
                .isEqualTo("validation.birthDate.tooYoung");
        assertThat(users.ageRefusal(LocalDate.of(1990, 4, 2))).isNull();
        assertThat(AccountAge.MINIMUM).isEqualTo(16);
        assertThat(AccountAge.oldEnough(null, TODAY))
                .as("the account rule does require a date; the profile's leniency is the service's own")
                .isFalse();
    }
}
