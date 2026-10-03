package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.ProfileForm;
import app.hybrx.repository.UserAccountRepository;

/**
 * Un nome fuori da {@link ProfileForm#FIELDS} non salva in silenzio (verifica delle prove del taglio 10, U1):
 * {@code updateProfile} scrive solo i campi che gli si nominano, e un nome sbagliato - «weight» per
 * {@code weightKg} - senza il controllo era un salva che non scriveva niente e diceva di averlo fatto. Tolto il
 * controllo, la suite restava verde.
 */
class AFieldWithoutANameIsRefusedTest {

    @Test
    @DisplayName("updateProfile con un nome che non è un campo del profilo: rifiutato, non ignorato")
    void aMisspelledFieldIsRefused() {
        UserService users = UserServiceForTests.with(org.mockito.Mockito.mock(UserAccountRepository.class),
                AthleteClockForTests.rome());
        assertThatThrownBy(() -> users.updateProfile(UUID.randomUUID(), new ProfileForm(), List.of("weight")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
