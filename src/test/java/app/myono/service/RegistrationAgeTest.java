package app.myono.service;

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

import app.myono.dto.RegistrationForm;
import app.myono.security.PasswordPolicy;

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
 * somebody turning sixteen tomorrow is out. Written against the service's today rather than a
 * fixed date, because a test pinned to 2026 passes for a year and then quietly starts testing
 * something else; and the service's today, not {@code LocalDate.now()}, because the two are a day
 * apart every night between midnight in Rome and midnight UTC, and the test went red there (02/10).
 *
 * <p><b>The refusal comes first.</b> Before the password rules and before the account is looked up
 * by email — somebody who cannot register must not be able to learn from the reply whether an
 * address is already registered here, which is the anti-enumeration rule this class exists for.
 */
class RegistrationAgeTest {

    private final UserService users = mock(UserService.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final PasswordPolicy policy = mock(PasswordPolicy.class);
    private final AthleteClock clock = AthleteClockForTests.rome();
    private final RegistrationService registration =
            new RegistrationService(users, encoder, policy, clock, 1_000);

    private RegistrationForm formBornOn(LocalDate birthDate) {
        RegistrationForm form = new RegistrationForm();
        form.setEmail("athlete@myono.app");
        form.setConfirmEmail("athlete@myono.app");
        form.setDisplayName("Athlete");
        form.setPassword("correct horse battery staple");
        form.setConfirmPassword("correct horse battery staple");
        form.setBirthDate(birthDate);
        return form;
    }

    @Test
    @DisplayName("a day short of sixteen is refused, and nothing else about the account is checked")
    void underSixteenIsRefused() {
        LocalDate tomorrowIsTheBirthday = clock.serviceToday().minusYears(16).plusDays(1);

        var result = registration.register(formBornOn(tomorrowIsTheBirthday));

        assertThat(result.success()).isFalse();
        assertThat(result.messageKey()).isEqualTo("registration.failed.tooYoung");
        verify(users, never()).createAccount(any(), any(), any(), any(), any());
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
        when(users.emailInUse(anyString())).thenReturn(false);
        when(users.createAccount(anyString(), anyString(), anyString(), any(), any()))
                .thenReturn(new UserService.Created(UUID.randomUUID(), app.myono.model.AccountStatus.PENDING));

        LocalDate sixteenExactly = clock.serviceToday().minusYears(16);
        assertThat(registration.register(formBornOn(sixteenExactly)).success()).isTrue();

        // E la data finisce sull'account: chiederla due volte sarebbe la stessa domanda due volte.
        verify(users).createAccount(anyString(), anyString(), anyString(), any(),
                org.mockito.ArgumentMatchers.eq(sixteenExactly));
    }

    @Test
    @DisplayName("no date at all is refused rather than treated as an adult")
    void aMissingDateIsRefused() {
        var result = registration.register(formBornOn(null));

        assertThat(result.success()).isFalse();
        assertThat(result.messageKey()).isEqualTo("registration.failed.tooYoung");
        verify(users, never()).createAccount(any(), any(), any(), any(), any());
    }
}
