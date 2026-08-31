package app.hybrx.service;



import app.hybrx.dto.RegistrationForm;
import app.hybrx.model.AccountAge;
import app.hybrx.model.Accent;
import app.hybrx.dto.RegistrationResult;
import app.hybrx.security.PasswordPolicy;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


/**
 * Creates athlete accounts (RF-01).
 *
 * <p>This module owns the <em>policy</em> around registration — password rules, throttling, what
 * the visitor is told — while the {@code user} module owns the table. That is why account creation
 * goes through {@link UserService} rather than a repository (spec §4.4).
 *
 * <p>The important behaviour here is what the caller is <em>not</em> told. Whether registration
 * fails because the email is already taken or for another reason, the browser sees the same generic
 * message — otherwise the form becomes an oracle for checking who has an account on a health-data
 * platform (spec §7.2).
 *
 * <p>No email verification in the MVP: it would need an SMTP provider, templates and recovery flows
 * for little value with a small invite-only user base. The {@code enabled} column already exists, so
 * adding it later will not touch the schema.
 */
@Service
public class RegistrationService {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    /** The youngest an athlete may be, and why — one definition, in {@link AccountAge}. */
    static final int MINIMUM_AGE = AccountAge.MINIMUM;

    private final UserService users;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final BetaAccessService beta;

    public RegistrationService(UserService users, PasswordEncoder passwordEncoder,
            PasswordPolicy passwordPolicy, BetaAccessService beta) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.beta = beta;
    }

    /**
     * Registers a new athlete.
     *
     * @return a successful result, or a failure carrying the message key to display; "email already
     *     taken" deliberately maps to the same generic wording as other failures
     */
    @Transactional
    public RegistrationResult register(RegistrationForm form) {
        if (!form.isPasswordConfirmed()) {
            return RegistrationResult.failed("registration.failed.password-mismatch");
        }

        // Sedici anni compiuti, e il conto si fa qui perche' e' una domanda su oggi: un'annotazione
        // sul form non ha un orologio. Il controllo sta prima della password e prima della verifica
        // sull'email di proposito - chi non puo' iscriversi non deve nemmeno sapere se un indirizzo
        // e' gia' registrato.
        if (!AccountAge.oldEnough(form.getBirthDate())) {
            securityLog.info("Registration refused: below the minimum age");
            return RegistrationResult.failed("registration.failed.tooYoung");
        }

        PasswordPolicy.ValidationResult passwordCheck = passwordPolicy.validate(form.getPassword());
        if (!passwordCheck.valid()) {
            return RegistrationResult.failed(passwordCheck.messageKey());
        }

        // ---------- la porta della beta chiusa ----------
        //
        // Qui e non nel controller, e non nel template: questo e' l'unico punto in cui un account
        // viene creato, quindi e' l'unico posto dove chiuderla che valga anche per la strada che
        // qualcuno aggiungera' il mese prossimo. Un controllo nella pagina e' un suggerimento; un
        // controllo qui e' una porta (OWASP A01, controllo di accesso applicato lato server).
        //
        // Dopo l'eta' e dopo la password, prima della verifica sull'email: chi non puo' registrarsi
        // non deve nemmeno scoprire se un indirizzo e' gia' preso.
        if (!beta.isAllowed(form.getEmail())) {
            securityLog.info("Registration refused: the address is not in the closed beta");
            return RegistrationResult.failed("registration.failed.notInBeta");
        }

        if (users.emailInUse(form.getEmail())) {
            // Recorded for operators; shown to the visitor as an ordinary failure.
            securityLog.info("Registration attempt for an existing email");
            return RegistrationResult.failed("registration.failed.generic");
        }

        try {
            UUID userId = users.createAccount(
                    form.getEmail(),
                    passwordEncoder.encode(form.getPassword()),
                    form.getDisplayName(),
                    Instant.now(),
                    // Il colore scelto sul form, convalidato contro l'enum: un valore inventato a
                    // mano diventa il rosa e non un account rifiutato. Non e' una preferenza che
                    // possa essere sbagliata, e non e' il caso di far fallire una registrazione
                    // per un colore.
                    Accent.fromIdOrDefault(form.getPreferredAccent()),
                    form.getBirthDate());
            securityLog.info("New account registered userId={}", userId);
            return RegistrationResult.ok();

        } catch (DataIntegrityViolationException e) {
            // Two signups for the same email raced each other. The unique index is the only place
            // that can decide, so a violation means exactly the same thing as "already taken".
            securityLog.info("Registration lost a race against a concurrent signup");
            return RegistrationResult.failed("registration.failed.generic");
        }
    }
}
