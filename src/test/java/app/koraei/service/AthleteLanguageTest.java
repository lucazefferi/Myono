package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.koraei.model.SupportedLanguage;
import app.koraei.model.UserAccount;
import app.koraei.repository.UserAccountRepository;

/**
 * The coach writes in the language the athlete chose for the application.
 *
 * <p>It used to write in English to Italian athletes. The chat mostly escaped it — its prompt said
 * "reply in the language the athlete writes in", and an Italian question is a strong hint — but
 * everything the coach produces unprompted has no athlete sentence to take a hint from. The advice
 * under each dashboard box, the nightly observation, the reading of a finished session: each is
 * generated from a list of figures and a rule sheet written in English.
 */
class AthleteLanguageTest {

    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final AthleteLanguage language = new AthleteLanguage(users);

    @Test
    @DisplayName("the instruction names the athlete's chosen language")
    void theInstructionNamesTheLanguage() {
        assertThat(language.instructionFor(SupportedLanguage.ITALIAN)).contains("Italian");
        assertThat(language.instructionFor(SupportedLanguage.ENGLISH)).contains("English");
    }

    @Test
    @DisplayName("it holds even when the figures and the athlete's words are in another language")
    void itOverridesTheHintFromTheContent() {
        // The rule this replaced was "reply in the language the athlete writes in", which answers
        // a one-word English question in English to somebody using the application in Italian.
        assertThat(language.instructionFor(SupportedLanguage.ITALIAN))
                .contains("even when")
                .contains("another language");
    }

    @Test
    @DisplayName("an athlete's stored preference is what decides it")
    void theStoredPreferenceDecides() {
        UUID athlete = UUID.randomUUID();
        UserAccount account = mock(UserAccount.class);
        when(account.getPreferredLanguage()).thenReturn(SupportedLanguage.ITALIAN);
        when(users.findById(athlete)).thenReturn(Optional.of(account));

        assertThat(language.of(athlete)).isEqualTo(SupportedLanguage.ITALIAN);
        assertThat(language.instructionFor(athlete)).contains("Italian");
    }

    @Test
    @DisplayName("an account that cannot be read falls back to English rather than failing a call")
    void anUnreadableAccountFallsBack() {
        when(users.findById(any())).thenReturn(Optional.empty());

        assertThat(language.of(UUID.randomUUID())).isEqualTo(SupportedLanguage.DEFAULT);
    }
}
