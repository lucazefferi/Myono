package app.koraei.service.strava;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;
import org.junit.jupiter.api.Test;

class TokenCipherTest {

    @Test
    void roundTripsWithoutStoringPlaintext() {
        TokenCipher cipher = new TokenCipher(properties(new byte[32]));

        String encrypted = cipher.encrypt("secret-token");

        assertThat(encrypted).doesNotContain("secret-token");
        assertThat(cipher.decrypt(encrypted)).isEqualTo("secret-token");
    }

    @Test
    void rejectsKeysThatAreNot256Bits() {
        TokenCipher cipher = new TokenCipher(properties(new byte[16]));

        assertThatThrownBy(() -> cipher.encrypt("token"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 base64-encoded bytes");
    }

    @Test
    void usesANewNonceForEveryToken() {
        TokenCipher cipher = new TokenCipher(properties(new byte[32]));

        assertThat(cipher.encrypt("same")).isNotEqualTo(cipher.encrypt("same"));
    }

    private StravaProperties properties(byte[] key) {
        return new StravaProperties("client", "secret", "verify",
                Base64.getEncoder().encodeToString(key), 123, "https://www.strava.com");
    }
}
