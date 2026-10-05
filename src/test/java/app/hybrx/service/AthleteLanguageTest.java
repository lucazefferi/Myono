package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;

import app.hybrx.model.SupportedLanguage;
import app.hybrx.model.UserAccount;
import app.hybrx.repository.UserAccountRepository;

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

    /** La regola dei giorni (05/10, Luca): «quando citi un giorno della settimana devi sempre dire anche la data». */
    @Test
    @DisplayName("ogni giorno della settimana con la sua data, copiata e non calcolata, nella forma della lingua")
    void aWeekdayCarriesItsDate() {
        assertThat(language.instructionFor(SupportedLanguage.ITALIAN))
                .contains("whenever you name a day of the week, write its date beside it")
                .contains("\"lunedì 12/10\"").contains("never work one out");
        assertThat(language.instructionFor(SupportedLanguage.ENGLISH)).contains("\"Monday 12/10\"");
    }

    @Test
    @DisplayName("the language of the page being served wins over the stored column")
    void theRequestWins() {
        // This is the bug the athlete reported as "the texts are still in English": the whole
        // interface in Italian and the coach answering in English. Both were behaving correctly.
        // preferred_language defaults to 'en' and is only written when somebody opens the profile
        // and saves it; the interface language lives in a cookie that ?lang= changes without
        // writing anything back. So the two disagree on every account that has never touched the
        // profile - which is every new account.
        UUID athlete = UUID.randomUUID();
        UserAccount account = mock(UserAccount.class);
        when(account.getPreferredLanguage()).thenReturn(SupportedLanguage.ENGLISH);
        when(users.findById(athlete)).thenReturn(Optional.of(account));

        LocaleContextHolder.setLocale(SupportedLanguage.ITALIAN.toLocale());
        try {
            assertThat(language.of(athlete)).isEqualTo(SupportedLanguage.ITALIAN);
            assertThat(language.instructionFor(athlete)).contains("Italian");
        } finally {
            LocaleContextHolder.resetLocaleContext();
        }
    }

    @Test
    @DisplayName("with no page being served, the stored preference decides")
    void theStoredPreferenceDecides() {
        // A nightly job has no screen to agree with, and LocaleContextHolder would answer with the
        // JVM's default locale - the server's, which is nobody's.
        LocaleContextHolder.resetLocaleContext();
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
        LocaleContextHolder.resetLocaleContext();
        when(users.findById(any())).thenReturn(Optional.empty());

        assertThat(language.of(UUID.randomUUID())).isEqualTo(SupportedLanguage.DEFAULT);
    }
}
