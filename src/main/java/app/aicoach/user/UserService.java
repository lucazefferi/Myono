package app.aicoach.user;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.aicoach.common.NotFoundException;
import app.aicoach.common.SupportedLanguage;

/**
 * Profile reads and updates (RF-03).
 *
 * <p>Every method takes the user id explicitly instead of reaching for the security context
 * internally. That keeps the service easy to test and makes the tenant boundary visible in each
 * signature — the caller (a controller) is the one that resolves identity, always from the server
 * side (spec §7.6).
 */
@Service
public class UserService {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    private final UserAccountRepository users;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserAccountRepository users, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional(readOnly = true)
    public AthleteProfile getProfile(UUID userId) {
        return AthleteProfile.from(require(userId));
    }

    @Transactional
    public void updateProfile(UUID userId, ProfileForm form) {
        UserAccount account = require(userId);
        account.setDisplayName(form.getDisplayName().trim());
        account.setBirthDate(form.getBirthDate());
        account.setWeightKg(form.getWeightKg());
        account.setHeightCm(form.getHeightCm());
        account.setMaxHr(form.getMaxHr());
        account.setGoals(form.getGoals());
        account.setPreferredLanguage(SupportedLanguage.fromTagOrDefault(form.getPreferredLanguage()));
        // No explicit save(): the entity is managed inside this transaction, so JPA flushes the
        // changes on commit.
    }

    /**
     * Reads the athlete's UI language, used at login to apply their saved preference (spec: the
     * frontend is bilingual EN/IT and the default follows the account, not the browser).
     */
    @Transactional(readOnly = true)
    public SupportedLanguage getPreferredLanguage(UUID userId) {
        return require(userId).getPreferredLanguage();
    }

    /**
     * Changes the password after verifying the current one (spec §7.2).
     *
     * <p>Requiring the current password means a hijacked session cannot be turned into permanent
     * account takeover without also knowing the password.
     *
     * @return {@code true} when the password was changed, {@code false} when the current password
     *     did not match
     */
    @Transactional
    public boolean changePassword(UUID userId, String currentPassword, String newPassword) {
        UserAccount account = require(userId);

        if (!passwordEncoder.matches(currentPassword, account.getPasswordHash())) {
            securityLog.warn("Password change rejected: wrong current password userId={}", userId);
            return false;
        }

        account.setPasswordHash(passwordEncoder.encode(newPassword));
        securityLog.info("Password changed userId={}", userId);
        return true;
    }

    private UserAccount require(UUID userId) {
        return users.findById(userId)
                .orElseThrow(() -> new NotFoundException("No account with id " + userId));
    }
}
