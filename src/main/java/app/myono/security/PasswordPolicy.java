package app.myono.security;

import app.myono.dto.TextLimits;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Password rules, following NIST SP 800-63B (spec §7.2, RF-01).
 *
 * <p>Length is the only structural requirement: no "must contain a symbol" rules. Composition
 * rules push people towards predictable patterns like {@code Password1!} without adding real
 * entropy, so instead we set a decent minimum length and reject passwords already known to
 * attackers via a blocklist of the most common ones.
 *
 * <p>The 72-byte ceiling is BCrypt's own input limit: bytes past it are silently ignored, which
 * would quietly weaken very long passphrases if we let them through.
 *
 * <p>Both numbers live in {@link TextLimits}, not in the configuration: the page repeats them as
 * {@code minlength}/{@code maxlength} on every password field, and a page cannot read a property.
 * They used to be {@code app.auth.password.*} with nobody setting them to anything else.
 */
@Component
public final class PasswordPolicy {

    private static final String BLOCKLIST_RESOURCE = "security/common-passwords.txt";

    private final int minLength;
    private final int maxLength;
    private final Set<String> commonPasswords;

    @Autowired
    public PasswordPolicy() {
        this(TextLimits.PASSWORD_MIN, TextLimits.PASSWORD);
    }

    /** For tests; in the application the two numbers are the ones the page repeats. */
    PasswordPolicy(int minLength, int maxLength) {
        this.minLength = minLength;
        this.maxLength = maxLength;
        this.commonPasswords = loadBlocklist();
    }

    /**
     * Validates a candidate password.
     *
     * @return {@link ValidationResult#ok()} when acceptable, otherwise a result carrying the
     *     message key to show next to the field
     */
    public ValidationResult validate(String password) {
        if (password == null || password.length() < minLength) {
            return ValidationResult.failed("password.too-short");
        }
        // Bytes, not characters: BCrypt reads the first 72 BYTES of UTF-8 and ignores the rest. A
        // 72-character passphrase with accents is ~90 bytes, so its last dozen characters protected
        // nothing and the password worked typed half-way - and it hit exactly the people who choose
        // long, non-ASCII passphrases. Security audit of September 2026, B-2.
        if (password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > maxLength) {
            return ValidationResult.failed("password.too-long");
        }
        if (commonPasswords.contains(password.toLowerCase(Locale.ROOT))) {
            return ValidationResult.failed("password.too-common");
        }
        return ValidationResult.ok();
    }

    public int minLength() {
        return minLength;
    }

    private Set<String> loadBlocklist() {
        ClassPathResource resource = new ClassPathResource(BLOCKLIST_RESOURCE);
        try (InputStream in = resource.getInputStream();
                BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            return reader.lines()
                    .map(String::trim)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .map(line -> line.toLowerCase(Locale.ROOT))
                    .collect(Collectors.toUnmodifiableSet());
        } catch (IOException e) {
            // Starting without the blocklist would silently weaken registration, so fail loudly.
            throw new UncheckedIOException("Cannot read the common-password blocklist: " + BLOCKLIST_RESOURCE, e);
        }
    }

    /** Outcome of a password check: either valid, or invalid with the reason to display. */
    public record ValidationResult(boolean valid, String messageKey) {

        static ValidationResult ok() {
            return new ValidationResult(true, null);
        }

        static ValidationResult failed(String messageKey) {
            return new ValidationResult(false, messageKey);
        }
    }
}
