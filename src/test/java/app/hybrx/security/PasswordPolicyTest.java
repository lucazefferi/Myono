package app.hybrx.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Unit tests for the NIST-style password rules (spec §7.2).
 *
 * <p>These run without Spring: the policy is plain logic plus a file read, and keeping the test
 * fast means it actually gets run.
 */
class PasswordPolicyTest {

    private PasswordPolicy policy;

    @BeforeEach
    void setUp() {
        policy = new PasswordPolicy(10, 72);
    }

    @Test
    @DisplayName("accepts a long passphrase with no special characters")
    void acceptsLongPassphrase() {
        // The point of the NIST guidance: length beats composition rules.
        assertThat(policy.validate("correct horse battery staple").valid()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"short", "123456789"})
    @DisplayName("rejects passwords below the minimum length")
    void rejectsTooShort(String candidate) {
        PasswordPolicy.ValidationResult result = policy.validate(candidate);

        assertThat(result.valid()).isFalse();
        assertThat(result.messageKey()).isEqualTo("password.too-short");
    }

    @Test
    @DisplayName("rejects a null password without throwing")
    void rejectsNull() {
        assertThat(policy.validate(null).valid()).isFalse();
    }

    @Test
    @DisplayName("rejects passwords longer than BCrypt's 72-character input limit")
    void rejectsTooLong() {
        // Beyond 72 bytes BCrypt silently ignores the rest, so a longer value would give the user
        // a false sense of strength.
        String tooLong = "a".repeat(73);

        assertThat(policy.validate(tooLong).messageKey()).isEqualTo("password.too-long");
    }

    /**
     * <b>The ceiling is 72 bytes, not 72 characters.</b> BCrypt hashes the first 72 bytes of UTF-8
     * and ignores the rest; the old check counted characters, so a 72-character passphrase full of
     * accents (~90 bytes) passed validation and then worked typed half-way. Security audit of
     * September 2026, B-2.
     */
    @Test
    @DisplayName("counts bytes like BCrypt does, so an accented passphrase cannot outrun the hash")
    void countsBytesNotCharacters() {
        String accented = "\u00e8".repeat(40); // 40 characters, 80 bytes in UTF-8

        assertThat(accented.length()).isLessThan(72);
        assertThat(policy.validate(accented).messageKey()).isEqualTo("password.too-long");
        assertThat(policy.validate("\u00e8".repeat(36)).valid())
                .as("36 accented characters are exactly 72 bytes, which BCrypt hashes whole")
                .isTrue();
    }

    @ParameterizedTest
    // All at least 10 characters, so they pass the length check and can only be caught by the
    // blocklist - otherwise the test would pass for the wrong reason.
    @ValueSource(strings = {"password123", "PASSWORD123", "letmein123", "welcome123"})
    @DisplayName("rejects well-known passwords regardless of case")
    void rejectsCommonPasswords(String candidate) {
        PasswordPolicy.ValidationResult result = policy.validate(candidate);

        assertThat(result.valid()).isFalse();
        assertThat(result.messageKey()).isEqualTo("password.too-common");
    }
}
