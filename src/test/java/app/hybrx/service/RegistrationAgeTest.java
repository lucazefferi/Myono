package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import app.hybrx.dto.RegistrationForm;
import app.hybrx.security.PasswordPolicy;

/**
 * Sixteen, and not a year less.
 *
 * <p>"Aggiungi anche l'età al form di registrazione, se l'utente ha meno di 16 anni blocca
 * l'iscrizione." Sixteen is the age at which a minor consents for themselves in Italy (art. 8 GDPR
 * with art. 2-quinquies of the Codice privacy), and this application asks for health data on its
 * first screen with no guardian anywhere in the flow to ask instead.
 *
 * <p>Two things are held here beyond the arithmetic.
 *
 * <p><b>The boundary is the birthday, not the year.</b> Somebody turning sixteen today is in;
 * somebody turning sixteen tomorrow is out. Written against {@code LocalDate.now()} rather than a
 * fixed date, because a test pinned to 2026 passes for a year and then quietly starts testing
 * something else.
 *
 * <p><b>The refusal comes first.</b> Before the password rules and before the account is looked up
 * by email — somebody who cannot register must not be able to learn from the reply whether an
 * address is already registered here, which is the anti-enumeration rule this class exists for.
 */
class RegistrationAgeTest {

    private final UserService users = mock(UserService.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final PasswordPolicy policy = mock(PasswordPolicy.class);
    /*
     * La porta della beta chiusa, aperta: qui non e' cio' che si sta provando, e un test che
     * fallisse anche per quella direbbe due cose insieme. Che la porta sia davvero chiusa lo tiene
     * BetaAccessTest, dove e' l'unica cosa in esame.
     */
    private final BetaAccessService beta = mock(BetaAccessService.class);
    private final RegistrationService registration =
            new RegistrationService(users, encoder, policy, beta);

    private RegistrationForm formBornOn(LocalDate birthDate) {
        RegistrationForm form = new RegistrationForm();
        form.setEmail("athlete@hybrx.app");
        form.setDisplayName("Athlete");
        form.setPassword("correct horse battery staple");
        form.setConfirmPassword("correct horse battery staple");
        form.setBirthDate(birthDate);
        return form;
    }

    @Test
    @DisplayName("a day short of sixteen is refused, and nothing else about the account is checked")
    void underSixteenIsRefused() {
        LocalDate tomorrowIsTheBirthday = LocalDate.now().minusYears(16).plusDays(1);

        var result = registration.register(formBornOn(tomorrowIsTheBirthday));

        assertThat(result.success()).isFalse();
        assertThat(result.messageKey()).isEqualTo("registration.failed.tooYoung");
        verify(users, never()).createAccount(any(), any(), any(), any(), any(), any());
        // Ne' la password ne' l'indirizzo vengono guardati: la risposta non deve poter dire se
        // un'email e' gia' registrata a chi non puo' comunque iscriversi.
        verifyNoInteractions(policy, encoder);
        verify(users, never()).emailInUse(anyString());
    }

    @Test
    @DisplayName("sixteen today is old enough")
    void sixteenTodayIsAllowed() {
        when(policy.validate(anyString()))
                .thenReturn(new PasswordPolicy.ValidationResult(true, null));
        when(encoder.encode(anyString())).thenReturn("hashed");
        when(beta.isAllowed(anyString())).thenReturn(true);
        when(users.emailInUse(anyString())).thenReturn(false);
        when(users.createAccount(anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn(UUID.randomUUID());

        LocalDate sixteenExactly = LocalDate.now().minusYears(16);
        assertThat(registration.register(formBornOn(sixteenExactly)).success()).isTrue();

        // E la data finisce sull'account: chiederla due volte sarebbe la stessa domanda due volte.
        verify(users).createAccount(anyString(), anyString(), anyString(), any(), any(),
                org.mockito.ArgumentMatchers.eq(sixteenExactly));
    }

    @Test
    @DisplayName("no date at all is refused rather than treated as an adult")
    void aMissingDateIsRefused() {
        var result = registration.register(formBornOn(null));

        assertThat(result.success()).isFalse();
        assertThat(result.messageKey()).isEqualTo("registration.failed.tooYoung");
        verify(users, never()).createAccount(any(), any(), any(), any(), any(), any());
    }
}
