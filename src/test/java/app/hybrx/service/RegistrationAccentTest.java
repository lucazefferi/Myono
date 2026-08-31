package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.security.crypto.password.PasswordEncoder;

import app.hybrx.dto.RegistrationForm;
import app.hybrx.model.Accent;
import app.hybrx.security.PasswordPolicy;

/**
 * The colour picked on the sign-up form is the colour of the first screen after signing in.
 *
 * <p>That is the whole point of asking for it there: an athlete who chose green while reading the
 * public page and chose it again on the form must not arrive in pink and have to go and find the
 * selector. The value travels form → service → account, and this is the only place where it could
 * quietly be dropped and nobody would see a failure — the account is created, the athlete is signed
 * in, and the page is simply the wrong colour.
 *
 * <p>The other half is that a colour can never cost somebody an account. It arrives from a form as a
 * string, so it is read through the enum: anything unrecognised becomes the brand pink instead of a
 * validation error, which would be an absurd thing to refuse a registration over.
 */
class RegistrationAccentTest {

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

    private RegistrationForm formWith(String accent) {
        when(policy.validate(anyString())).thenReturn(new PasswordPolicy.ValidationResult(true, null));
        when(encoder.encode(anyString())).thenReturn("hashed");
        when(beta.isAllowed(anyString())).thenReturn(true);
        when(users.emailInUse(anyString())).thenReturn(false);
        when(users.createAccount(anyString(), anyString(), anyString(), any(), any(), any()))
                .thenReturn(UUID.randomUUID());

        RegistrationForm form = new RegistrationForm();
        form.setEmail("athlete@hybrx.app");
        form.setDisplayName("Athlete");
        form.setPassword("correct horse battery staple");
        form.setConfirmPassword("correct horse battery staple");
        form.setPreferredAccent(accent);
        // Maggiorenne per abbondanza: sotto i sedici anni la registrazione si ferma prima, ed e'
        // quello che verifica RegistrationAgeTest.
        form.setBirthDate(LocalDate.of(1990, 4, 2));
        return form;
    }

    @ParameterizedTest
    @DisplayName("the accent picked on the form is the one the account is created with")
    @EnumSource(Accent.class)
    void theChosenColourIsStored(Accent accent) {
        assertThat(registration.register(formWith(accent.id())).success()).isTrue();

        verify(users).createAccount(
                anyString(), anyString(), anyString(), any(Instant.class), eq(accent), any());
    }

    /** Nobody picked one: the account gets the brand colour, exactly as it did before the field. */
    @Test
    @DisplayName("no choice means the default, not a failure")
    void noChoiceIsTheDefault() {
        assertThat(registration.register(formWith(null)).success()).isTrue();

        verify(users).createAccount(
                anyString(), anyString(), anyString(), any(Instant.class), eq(Accent.DEFAULT), any());
    }

    /**
     * And a hand-made value is a colour that does not exist, not an attack surface: it is matched
     * against the enum before it is stored, so it can never reach the {@code data-accent} attribute.
     */
    @Test
    @DisplayName("an invented value becomes the default rather than refusing the account")
    void aMadeUpValueIsHarmless() {
        assertThat(registration.register(formWith("\" onload=alert(1) x=\"")).success()).isTrue();

        verify(users).createAccount(
                anyString(), anyString(), anyString(), any(Instant.class), eq(Accent.DEFAULT), any());
    }
}
