package app.aicoach.auth;

import java.time.Instant;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.aicoach.common.IdGenerator;
import app.aicoach.user.UserAccount;
import app.aicoach.user.UserAccountRepository;

/**
 * Creates athlete accounts (RF-01).
 *
 * <p>The important behaviour here is what the caller is <em>not</em> told. Whether registration
 * fails because the email is already taken or for any other reason, the outcome exposed to the
 * browser is the same generic failure — otherwise the form becomes an oracle for checking which
 * email addresses have an account on a health-data platform (spec §7.2, user enumeration).
 *
 * <p>No email verification in the MVP: it would require an SMTP provider, templates and recovery
 * flows for little value with a small invite-only user base. The {@code enabled} column already
 * exists, so adding verification later will not touch the schema.
 */
@Service
public class RegistrationService {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    private final UserAccountRepository users;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final IdGenerator idGenerator;

    public RegistrationService(
            UserAccountRepository users,
            PasswordEncoder passwordEncoder,
            PasswordPolicy passwordPolicy,
            IdGenerator idGenerator) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.idGenerator = idGenerator;
    }

    /**
     * Registers a new athlete.
     *
     * @return a successful result, or a failure carrying the message key the controller should
     *     display; "email already taken" deliberately maps to the same generic wording as other
     *     failures
     */
    @Transactional
    public RegistrationResult register(RegistrationForm form) {
        if (!form.isPasswordConfirmed()) {
            return RegistrationResult.failed("registration.failed.password-mismatch");
        }

        PasswordPolicy.ValidationResult passwordCheck = passwordPolicy.validate(form.getPassword());
        if (!passwordCheck.valid()) {
            return RegistrationResult.failed(passwordCheck.messageKey());
        }

        String email = normalizeEmail(form.getEmail());
        if (users.existsByEmailIgnoreCase(email)) {
            // Logged for operators, reported to the visitor as a generic failure.
            securityLog.info("Registration attempt for an existing email");
            return RegistrationResult.failed("registration.failed.generic");
        }

        UserAccount account = new UserAccount(
                idGenerator.newId(),
                email,
                passwordEncoder.encode(form.getPassword()),
                form.getDisplayName().trim(),
                Instant.now());

        try {
            users.save(account);
        } catch (DataIntegrityViolationException e) {
            // Two concurrent registrations for the same email: the unique index is the only place
            // that can settle the race, so treat the violation exactly like a taken email.
            securityLog.info("Registration lost the race against a concurrent signup for the same email");
            return RegistrationResult.failed("registration.failed.generic");
        }

        securityLog.info("New account registered userId={}", account.getId());
        return RegistrationResult.ok();
    }

    /**
     * Trims and lower-cases the address so that {@code Mario.Rossi@Example.com } and {@code
     * mario.rossi@example.com} cannot become two accounts.
     */
    private String normalizeEmail(String rawEmail) {
        return rawEmail.trim().toLowerCase(Locale.ROOT);
    }
}
