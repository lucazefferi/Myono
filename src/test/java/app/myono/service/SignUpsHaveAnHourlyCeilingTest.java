package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

import app.myono.dto.RegistrationForm;
import app.myono.dto.RegistrationResult;
import app.myono.security.PasswordPolicy;

/**
 * Le iscrizioni hanno un tetto per tutta la piattaforma, prima del BCrypt.
 *
 * <p>Giro 3 dello scan (GDPR-2). Il limite per rete ferma una rete; un bacino di reti no. Ogni
 * iscrizione valida costa un BCrypt da un quarto di secondo e una riga di un account che nessuno
 * attiva: venti al secondo tenevano piena la CPU - e l'accesso, che è anch'esso un BCrypt, rallentava
 * per tutti - e riempivano il disco in una decina d'ore. Finché gli account li attiva una persona a
 * mano, cinquanta l'ora sono molte più di quante ne arrivino davvero.
 */
class SignUpsHaveAnHourlyCeilingTest {

    @Test
    @DisplayName("al tetto dell'ora l'iscrizione è rifiutata con il suo messaggio, senza BCrypt e senza riga")
    void atTheCeilingNothingIsHashedOrWritten() {
        UserService users = mock(UserService.class);
        when(users.registeredSince(any(Instant.class))).thenReturn(50L);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        PasswordPolicy policy = mock(PasswordPolicy.class);
        when(policy.validate(anyString())).thenReturn(new PasswordPolicy.ValidationResult(true, null));

        RegistrationForm form = new RegistrationForm();
        form.setEmail("someone@example.com");
        form.setConfirmEmail("someone@example.com");
        form.setDisplayName("Athlete");
        form.setPassword("correct horse battery staple");
        form.setConfirmPassword("correct horse battery staple");
        form.setBirthDate(LocalDate.of(1990, 1, 1));

        RegistrationResult result = new RegistrationService(users, encoder, policy, AthleteClockForTests.rome(), 50).register(form);

        assertThat(result).isEqualTo(RegistrationResult.failed("registration.failed.busy"));
        verify(encoder, never()).encode(anyString());
        verify(users, never()).createAccount(any(), any(), any(), any(), any());
    }
}
