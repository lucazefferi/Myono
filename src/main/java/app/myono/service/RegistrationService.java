package app.myono.service;



import app.myono.dto.RegistrationForm;
import app.myono.model.AccountAge;
import app.myono.dto.RegistrationResult;
import app.myono.security.PasswordPolicy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;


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
 * <p>No confirmation email (31/12, Davide): the address is asked twice instead. A new account opens by itself up to the day's
 * places ({@link SelfActivation}); past them it is {@code PENDING} and an admin activates it.
 */
@Service
public class RegistrationService {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");
    private static final Logger log = LoggerFactory.getLogger(RegistrationService.class);


    private final UserService users;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final AthleteClock clock;
    private final long signUpsPerHour;

    public RegistrationService(UserService users, PasswordEncoder passwordEncoder,
            PasswordPolicy passwordPolicy, AthleteClock clock,
            @Value("${app.ratelimit.registrations-per-hour:50}") long signUpsPerHour) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.clock = clock;
        this.signUpsPerHour = signUpsPerHour;
    }

    /**
     * Why this form cannot become an account, or null: the addresses or the passwords that differ, an age under sixteen, a
     * password the policy refuses. Nothing here reads the database, computes a hash or says anything about
     * any address, which is why the controller asks it <b>before</b> the network's hourly bucket (taglio 10,
     * D4, 27/09): three typing mistakes spent the hour of a whole family's network, and the fourth form - the
     * right one - read «Troppi tentativi da questa rete». {@link #register} asks it again, so a caller that
     * does not go through the controller is still covered: the rule is here once.
     *
     * <p>It writes nothing to the log: the line a refusal deserves is {@link #recordRefusal}'s, written where
     * the refusal is counted.
     */
    public String refusal(RegistrationForm form) {
        if (!form.isEmailConfirmed()) {
            return "registration.failed.email-mismatch";
        }
        if (!form.isPasswordConfirmed()) {
            return "registration.failed.password-mismatch";
        }
        // Sedici anni compiuti, contati sull'oggi del servizio (AccountAge). Prima della password e prima
        // della verifica sull'email di proposito - chi non puo' iscriversi non deve nemmeno sapere se un
        // indirizzo e' gia' registrato.
        if (!AccountAge.oldEnough(form.getBirthDate(), clock.serviceToday())) {
            return TOO_YOUNG;
        }
        PasswordPolicy.ValidationResult passwordCheck = passwordPolicy.validate(form.getPassword());
        return passwordCheck.valid() ? null : passwordCheck.messageKey();
    }

    /**
     * The SECURITY line of the refusal that has one - an age under sixteen - written only by whoever has
     * counted it: the controller once the refusals' bucket has let it through, {@link #register} for a caller
     * that does not go through the controller.
     *
     * <p>Written inside {@link #refusal} it came before the bucket (verifica del server del taglio 10, F1): over
     * the ceiling the visitor read «Troppi tentativi» and the line went into the log anyway - a hundred forms, a
     * hundred lines - so a session with a valid token wrote to the log at the pace of its requests, which is the
     * case the ceiling of twenty is there to close.
     */
    public void recordRefusal(String refusal) {
        if (TOO_YOUNG.equals(refusal)) {
            securityLog.info("Registration refused: below the minimum age");
        }
    }

    /** The refusal of an age under sixteen, the one with a line in the log. */
    private static final String TOO_YOUNG = "registration.failed.tooYoung";

    /** The most recent birth date the form accepts today, for the {@code max} of its field (D14). */
    public java.time.LocalDate latestBirthDate() {
        return AccountAge.latestBirthDate(clock.serviceToday());
    }

    /**
     * Registers a new athlete.
     *
     * <p><b>Not one transaction</b> (14/11): the hash is computed between the reads and the write, and it may wait up
     * to two seconds for its slot ({@code BoundedPasswordEncoder}). Inside a transaction that wait held one of the ten
     * connections of the database; now each read and the write ({@link UserService#createAccount}) have their own, and
     * the hash has none. Nothing is lost by it: the reads never kept a second registration out - the unique index does,
     * and its refusal arrives at the commit of {@code createAccount}, inside the {@code try} below.
     *
     * @return a successful result, or a failure carrying the message key to display; "email already
     *     taken" deliberately reads as a success, and creates nothing
     */
    public RegistrationResult register(RegistrationForm form) {
        String refused = refusal(form);
        if (refused != null) {
            recordRefusal(refused);
            return RegistrationResult.failed(refused);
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

        String hash = passwordEncoder.encode(form.getPassword());
        try {
            UserService.Created created = users.createAccount(
                    form.getEmail(),
                    hash,
                    form.getDisplayName(),
                    Instant.now(),
                    form.getBirthDate());
            securityLog.info("New account registered userId={} status={}", created.id(), created.status());
            keepTheAnswers(created.id(), form);
            return created.status().canSignIn() ? RegistrationResult.entered() : RegistrationResult.ok();

        } catch (DataIntegrityViolationException e) {
            // Two signups for the same email raced each other. The unique index is the only place
            // that can decide, so a violation means exactly the same thing as "already taken" - and
            // gets the same answer.
            securityLog.info("Registration lost a race against a concurrent signup");
            return RegistrationResult.ok();
        }
    }

    /**
     * The sports, the phone and the news, after the account: the setup asks the sports again when they are not there, so losing
     * them is never a reason to refuse an account that exists.
     */
    private void keepTheAnswers(UUID userId, RegistrationForm form) {
        try {
            users.keepSignUpAnswers(userId, form.answers());
        } catch (RuntimeException notKept) {
            log.warn("The answers of the sign-up were not kept, userId={}", userId, notKept);
        }
    }
}
