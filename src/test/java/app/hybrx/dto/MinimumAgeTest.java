package app.hybrx.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.model.AccountAge;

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
 */
class MinimumAgeTest {

    private static ProfileForm bornOn(LocalDate day) {
        ProfileForm form = new ProfileForm();
        form.setBirthDate(day);
        return form;
    }

    @Test
    @DisplayName("somebody under sixteen is refused")
    void underSixteenIsRefused() {
        assertThat(bornOn(LocalDate.now().minusYears(15)).isOldEnough()).isFalse();
        assertThat(bornOn(LocalDate.now().minusYears(16).plusDays(1)).isOldEnough())
                .as("a day short of the birthday is still a day short")
                .isFalse();
    }

    @Test
    @DisplayName("sixteen today is old enough")
    void sixteenTodayPasses() {
        assertThat(bornOn(LocalDate.now().minusYears(16)).isOldEnough()).isTrue();
        assertThat(bornOn(LocalDate.of(1990, 4, 2)).isOldEnough()).isTrue();
    }

    /**
     * Whether the date is required at all is a different question, asked by the screen that needs
     * it. A blank field failing with "you are too young" is an accusation, not an error message.
     */
    @Test
    @DisplayName("a blank field is not an accusation")
    void aBlankDateIsNotTooYoung() {
        assertThat(bornOn(null).isOldEnough()).isTrue();
    }

    /** One rule, one definition — the loophole was having it in only one of the two places. */
    @Test
    @DisplayName("the form and the account rule are the same rule")
    void oneDefinition() {
        LocalDate tooYoung = LocalDate.now().minusYears(14);

        assertThat(AccountAge.oldEnough(tooYoung)).isFalse();
        assertThat(bornOn(tooYoung).isOldEnough()).isFalse();
        assertThat(AccountAge.MINIMUM).isEqualTo(16);
        assertThat(AccountAge.oldEnough(null))
                .as("the account rule does require a date; the form's leniency is the form's own")
                .isFalse();
    }
}
