package app.myono.service;

import java.time.Clock;
import java.time.LocalDate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import app.myono.model.AccountStatus;
import app.myono.repository.SignupDayRepository;
import app.myono.security.AdminAccounts;

/**
 * Whether a new account opens by itself (31/12, Davide: «Possiamo fare che si attiva da solo?», «Abbassa a 10 al giorno»): the
 * first ones of the day do, up to the ceiling, and the others wait for «Attiva» on the «Utenti» page as before.
 *
 * <p>An address of {@code ADMIN_ACCOUNTS} never does: signing up does not verify the email, and a stranger registered with it
 * would be an admin the moment the account opened.
 */
@Service
public class SelfActivation {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    private final SignupDayRepository days;
    private final AdminAccounts admins;
    private final int perDay;
    private final Clock clock;

    @Autowired
    public SelfActivation(SignupDayRepository days, AdminAccounts admins,
            @Value("${app.signup.daily-active-limit:10}") int perDay) {
        this(days, admins, perDay, Clock.systemUTC().withZone(AppOpens.ZONE));
    }

    SelfActivation(SignupDayRepository days, AdminAccounts admins, int perDay, Clock clock) {
        this.days = days;
        this.admins = admins;
        this.perDay = Math.max(0, perDay);
        this.clock = clock;
    }

    /** The status a new account is born with. Inside the transaction that writes it, or a failed sign-up would keep its place. */
    @Transactional(propagation = Propagation.MANDATORY)
    public AccountStatus statusFor(String email) {
        if (admins.listed(email)) {
            securityLog.warn("A sign-up used an admin's address: the account waits, and is activated by hand");
            return AccountStatus.PENDING;
        }
        if (days.take(LocalDate.now(clock), perDay)) {
            return AccountStatus.ACTIVE;
        }
        if (perDay > 0) {
            securityLog.info("The day's {} self-activated accounts are taken: the new account waits", perDay);
        }
        return AccountStatus.PENDING;
    }

    /** Today's places, for the «Utenti» page: how many are taken, and out of how many (0: nobody opens by themselves). */
    public record Today(int taken, int ceiling) {
    }

    @Transactional(readOnly = true)
    public Today today() {
        return new Today(perDay == 0 ? 0 : days.taken(LocalDate.now(clock)), perDay);
    }
}
