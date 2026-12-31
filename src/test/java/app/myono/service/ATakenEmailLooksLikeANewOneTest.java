package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import app.myono.dto.RegistrationForm;
import app.myono.dto.RegistrationResult;
import app.myono.security.PasswordPolicy;

/**
 * Scan S-026: the reply to a registration must not say whether the address is already here.
 *
 * <p>Before, a taken address answered «Registrazione non riuscita: i dati non sono validi o sono già
 * in uso» and a free one «Account creato» - on a platform that holds health data, the form was a way
 * to learn who trains here. Now both answer the same, and the taken branch also spends the BCrypt the
 * other one spends, so the time of the reply does not say it either. Nothing is created or changed:
 * the owner of the address still signs in with their own password.
 */
class ATakenEmailLooksLikeANewOneTest {

    private final UserService users = mock(UserService.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final PasswordPolicy policy = mock(PasswordPolicy.class);
    private final RegistrationService registration = new RegistrationService(users, encoder, policy, AthleteClockForTests.rome(), 1_000);

    @BeforeEach
    void aPasswordThatPasses() {
        when(policy.validate(anyString())).thenReturn(new PasswordPolicy.ValidationResult(true, null));
        when(encoder.encode(anyString())).thenReturn("hashed");
    }

    @Test
    @DisplayName("a taken address gets the same reply as a new one, and nothing is written")
    void takenAnswersLikeNew() {
        when(users.emailInUse(anyString())).thenReturn(true);

        RegistrationResult result = registration.register(form());

        assertThat(result).isEqualTo(RegistrationResult.ok());
        verify(users, never()).createAccount(any(), any(), any(), any(), any());
        // Lo stesso lavoro del ramo che crea l'account: senza, la risposta arriva 250 ms prima.
        verify(encoder).encode("correct horse battery staple");
    }

    @Test
    @DisplayName("two signups racing for one address both read as done")
    void theRaceAnswersLikeNew() {
        when(users.emailInUse(anyString())).thenReturn(false);
        when(users.createAccount(anyString(), anyString(), anyString(), any(), any()))
                .thenThrow(new DataIntegrityViolationException("uq_users_email"));

        assertThat(registration.register(form())).isEqualTo(RegistrationResult.ok());
    }

    @Test
    @DisplayName("a new address still creates the account")
    void newIsCreated() {
        when(users.emailInUse(anyString())).thenReturn(false);
        when(users.createAccount(anyString(), anyString(), anyString(), any(), any()))
                .thenReturn(new UserService.Created(UUID.randomUUID(), app.myono.model.AccountStatus.PENDING));

        assertThat(registration.register(form())).isEqualTo(RegistrationResult.ok());
        verify(users).createAccount(anyString(), anyString(), anyString(), any(), any());
    }

    private static RegistrationForm form() {
        RegistrationForm form = new RegistrationForm();
        form.setEmail("someone@example.com");
        form.setConfirmEmail("someone@example.com");
        form.setDisplayName("Athlete");
        form.setPassword("correct horse battery staple");
        form.setConfirmPassword("correct horse battery staple");
        form.setBirthDate(LocalDate.of(1990, 1, 1));
        return form;
    }
}
