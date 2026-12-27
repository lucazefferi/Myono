package app.myono.service;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import app.myono.exception.NotFoundException;
import app.myono.repository.AccountResetRepository;

/**
 * Account-data lifecycle operations: reset recorded data and delete the account.
 *
 * <p>Both destructive operations require the athlete to be signed in and to confirm their
 * password. A borrowed unlocked device should not be enough to erase someone's training history.
 * The one other way an account goes is an admin's, from the «Utenti» page, with the athlete's email
 * typed again ({@link AdminUsers#deleteAccount}, 22/11): it goes down the same road, {@link #erase}.
 */
@Service
public class GdprService {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    private final UserService users;
    private final AccountResetRepository reset;
    private final DashboardService dashboard;
    private final TelemetryQueryService charts;
    private final SixMonths sixMonths;
    private final YearRecapService yearRecap;
    private final FitFileStorage storage;
    private final PasswordEncoder passwordEncoder;
    private final TransactionTemplate inOneTransaction;

    public GdprService(
            UserService users,
            AccountResetRepository reset,
            DashboardService dashboard,
            TelemetryQueryService charts,
            SixMonths sixMonths,
            YearRecapService yearRecap,
            FitFileStorage storage,
            PasswordEncoder passwordEncoder,
            PlatformTransactionManager transactions) {
        this.users = users;
        this.reset = reset;
        this.dashboard = dashboard;
        this.charts = charts;
        this.sixMonths = sixMonths;
        this.yearRecap = yearRecap;
        this.storage = storage;
        this.passwordEncoder = passwordEncoder;
        this.inOneTransaction = new TransactionTemplate(transactions);
    }

    /**
     * Takes the athlete back to the onboarding: erases everything they have, and keeps their account.
     *
     * <p>Between "delete one activity" and "delete my account" there was nothing, and the gap is a
     * real place to be: a season that ended, a test account full of rubbish, six months of somebody
     * else's watch data imported by mistake. Starting again means what it says: the athlete answers the
     * onboarding like somebody who has just signed up (25/12; until then the profile stayed).
     *
     * <p>Gone: activities and their telemetry, imported files and the jobs that imported them,
     * workouts, gym schedules, meals, the chat, everything the coach remembers, and the advice under
     * the dashboard boxes, the body figures, the goals, the disciplines and the photograph. Kept: the way in,
     * the plan, the agreements, the look, the people followed or blocked - and the AI ledger, which is the
     * record of what was billed.
     *
     * <p>Password-confirmed, exactly like account deletion. Irreversible; the page states that there
     * is no copy created by this operation.
     *
     * @param rawPassword the athlete's current password, re-entered to confirm
     * @return true when the data was erased; false when the password did not match
     */
    public boolean resetRecordedData(UUID userId, String rawPassword) {
        var account = users.findForAuthentication(users.getProfile(userId).email())
                .orElseThrow(() -> new NotFoundException("No account " + userId));

        if (!passwordEncoder.matches(rawPassword, account.passwordHash())) {
            securityLog.info("Data reset refused, wrong password userId={}", userId);
            return false;
        }

        // The rows, then the files: see forgetTheFiles.
        int rows = inOneTransaction.execute(status -> reset.deleteRecordedDataOf(userId));
        forgetWhatIsInMemory(userId);
        forgetTheFiles(userId);

        securityLog.warn("Recorded data reset userId={} rows={}", userId, rows);
        return true;
    }

    /** What asking to delete the account came to. */
    public enum Deletion {
        /** Gone, with everything under it. */
        DELETED,
        /** The password did not match: nothing was touched. */
        WRONG_PASSWORD,
        /**
         * There was no account to delete: an earlier request of the same athlete - the second tap of a
         * double tap without a script, or two devices - got there first. The page after is the same.
         */
        ALREADY_GONE
    }

    /**
     * Deletes the account and everything attached to it.
     *
     * <p>The database does most of the work: every table cascades from {@code users}, so no code
     * path can forget a table. Stored files are removed separately, since the filesystem has no
     * foreign keys.
     *
     * <p><b>An account already gone is an answer, not an error</b> (taglio 9, D8, 27/09). Without a script
     * a double tap sends two requests: the second, already in, asked for the profile of an account the
     * first had just deleted, and the athlete who had just erased everything read «Non trovato». And two
     * that both passed the password reached the deletion together: the second found no row, and that
     * was a 500 (E10). Now both land on the sign-in page, like the first; and only the request that
     * deleted the row clears the disk.
     *
     * <p><b>The gates first, and what is outside the database after the commit</b> (verifiche del taglio
     * 9, 27/09). It began with {@code DELETE FROM users}, and with a {@code .FIT} being imported or the
     * phone uploading that was a deadlock: the deletion held the athlete's row and waited for the job's,
     * the job held its own and waited for the athlete's to write its first row. PostgreSQL killed the
     * deletion three times out of five, and the athlete read «Qualcosa è andato storto» with the account
     * still there - after the files had been removed, because those came first. Now the transaction takes
     * the two gates first, like the reset ({@link AccountResetRepository#takeTheGates}): it waits for the
     * job, which finishes, and takes what it wrote with the rest. And the disk comes after the commit: a
     * deletion that fails leaves the account whole, files included.
     *
     * @param rawPassword the athlete's current password, re-entered to confirm
     */
    public Deletion deleteAccount(UUID userId, String rawPassword) {
        var profile = users.findProfile(userId);
        if (profile.isEmpty()) {
            securityLog.info("Account deletion asked for an account already gone userId={}", userId);
            return Deletion.ALREADY_GONE;
        }
        var account = users.findForAuthentication(profile.get().email()).orElse(null);
        if (account == null) {
            return Deletion.ALREADY_GONE;
        }

        if (!passwordEncoder.matches(rawPassword, account.passwordHash())) {
            securityLog.info("Account deletion refused, wrong password userId={}", userId);
            return Deletion.WRONG_PASSWORD;
        }
        return erase(userId);
    }

    /**
     * The one road that deletes an account and everything under it, after the caller has decided it may: the athlete with
     * the password ({@link #deleteAccount}), an admin from the «Utenti» page with the email typed again
     * ({@link AdminUsers#deleteAccount}, 22/11). Package-private on purpose: nothing outside the services can reach a
     * deletion without a confirmation. The gates, then the one cascading {@code DELETE} with the remembered devices, then
     * what is kept in memory, then the files - see {@link #deleteAccount} for why in that order.
     *
     * @return {@link Deletion#DELETED}, or {@link Deletion#ALREADY_GONE} when another request got there first
     */
    Deletion erase(UUID userId) {
        boolean deleted = Boolean.TRUE.equals(inOneTransaction.execute(status -> {
            // One DELETE that cascades to every table, the telemetry of a year of training
            // included: past the thirty seconds every connection has, and it must not fail (S-135).
            reset.allowALongErasure();
            // The gates first: a job in flight finishes, and its rows go with the account.
            reset.takeTheGates(userId);
            // I contatori del limite di richieste della salute li porta via la cascata della V91
            // (fk_health_request_limits_owner): qui c'era una DELETE a mano, nata quando la chiave
            // non c'era, rimasta ridondante (scan, giro 3).
            return users.deleteAccount(userId);
        }));
        forgetWhatIsInMemory(userId);

        if (!deleted) {
            securityLog.info("Account deletion found the account already gone userId={}", userId);
            return Deletion.ALREADY_GONE;
        }
        forgetTheFiles(userId);
        securityLog.info("Account deleted userId={}", userId);
        return Deletion.DELETED;
    }

    /**
     * The files on disk, after the rows: a {@code .FIT} waiting in the queue is all there can be, since an
     * imported one is thrown away when its job ends ({@code FitImportService.forgetTheFile}).
     *
     * <p>After the commit, and no longer first inside the transaction (verifiche del taglio 9, 27/09): first,
     * a transaction that failed afterwards - the deadlock of the deletion, before the gates - left the account
     * and its jobs standing with the files gone. Now a failure of the database leaves everything as it was, and
     * a failure here leaves files the athlete asked to erase: they are named in the log - the athlete's id and
     * nothing else - for the operator to remove ({@code OPERAZIONI.md}), and the page is not a 500 over an
     * erasure that did happen.
     */
    private void forgetTheFiles(UUID userId) {
        try {
            storage.deleteAllFor(userId);
        } catch (RuntimeException e) {
            securityLog.error("Files left on disk after an erasure userId={} ({})", userId,
                    e.getClass().getSimpleName());
        }
    }

    /**
     * The answers kept in memory about this athlete: the charts (S-137), the home's summary,
     * which the deletion used to leave for up to fifteen minutes, the six months and the year recap.
     *
     * <p>After the commit, which is why the callers run their deletes in a template and not under
     * {@code @Transactional}: cleared inside, a request arriving in the same instant filled them
     * again from rows about to disappear, and they answered from those for a day (scan, giro 3,
     * S-178).
     */
    private void forgetWhatIsInMemory(UUID userId) {
        charts.forget(userId);
        dashboard.invalidate(userId);
        sixMonths.forget(userId);
        yearRecap.forget(userId);
    }
}
