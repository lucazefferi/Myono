package app.hybrx.service;



import app.hybrx.dto.RegistrationForm;
import app.hybrx.model.AccountAge;
import app.hybrx.model.Accent;
import app.hybrx.dto.RegistrationResult;
import app.hybrx.security.PasswordPolicy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


/**
 * Creates athlete accounts (RF-01).
 *
 * <p>This module owns the <em>policy</em> around registration — password rules, throttling, what
 * the visitor is told — while the {@code user} module owns the table. That is why account creation
 * goes through {@link UserService} rather than a repository (spec §4.4).
 *
 * <p>The important behaviour here is what the caller is <em>not</em> told. An address that already
 * has an account gets exactly the reply a new one gets — «Account creato», the same page, after the
 * same BCrypt — and nothing is written: otherwise the form is an oracle for checking who has an
 * account on a health-data platform (spec §7.2). Until scan S-026 a taken address answered with a
 * generic failure, which was generic only in its wording: a failure after a valid form can only mean
 * one thing. The operator still sees it in the security log.
 *
 * <p>No email verification in the MVP: it would need an SMTP provider, templates and recovery flows
 * for little value with a small invite-only user base. The {@code enabled} column already exists, so
 * adding it later will not touch the schema.
 */
@Service
public class RegistrationService {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");


    private final UserService users;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final long signUpsPerHour;

    public RegistrationService(UserService users, PasswordEncoder passwordEncoder,
            PasswordPolicy passwordPolicy,
            @Value("${app.ratelimit.registrations-per-hour:50}") long signUpsPerHour) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.signUpsPerHour = signUpsPerHour;
    }

    /**
     * Registers a new athlete.
     *
     * @return a successful result, or a failure carrying the message key to display; "email already
     *     taken" deliberately reads as a success, and creates nothing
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

        // Un tetto per tutta la piattaforma, prima del BCrypt e prima di guardare l'email: il limite
        // per rete ferma una rete, un bacino di reti no, e ogni iscrizione valida costa un quarto di
        // secondo di CPU e una riga che nessuno attiva (scan, giro 3, GDPR-2). Prima dell'email anche
        // perche' la risposta non dica niente sull'indirizzo: al tetto, tutti leggono la stessa cosa.
        if (users.registeredSince(Instant.now().minus(Duration.ofHours(1))) >= signUpsPerHour) {
            securityLog.warn("Registration refused: the platform's hourly ceiling of {} is reached",
                    signUpsPerHour);
            return RegistrationResult.failed("registration.failed.busy");
        }

        if (users.emailInUse(form.getEmail())) {
            // Recorded for operators; shown to the visitor as the account created, because any
            // other answer to a valid form says the address is here (scan S-026). The hash is
            // computed and thrown away so the reply takes as long as the branch that keeps it.
            passwordEncoder.encode(form.getPassword());
            securityLog.info("Registration attempt for an existing email");
            return RegistrationResult.ok();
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
            // that can decide, so a violation means exactly the same thing as "already taken" - and
            // gets the same answer.
            securityLog.info("Registration lost a race against a concurrent signup");
            return RegistrationResult.ok();
        }
    }
}
