package app.hybrx.service;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import app.hybrx.exception.NotFoundException;
import app.hybrx.repository.AccountResetRepository;

/**
 * Account-data lifecycle operations: reset recorded data and delete the account.
 *
 * <p>Both destructive operations require the athlete to be signed in and to confirm their
 * password. A borrowed unlocked device should not be enough to erase someone's training history.
 */
@Service
public class GdprService {

    private static final Logger securityLog = LoggerFactory.getLogger("SECURITY");

    private final UserService users;
    private final AccountResetRepository reset;
    private final DashboardService dashboard;
    private final TelemetryQueryService charts;
    private final FitFileStorage storage;
    private final PasswordEncoder passwordEncoder;
    private final app.hybrx.service.strava.StravaSyncService stravaSync;
    private final TransactionTemplate inOneTransaction;

    public GdprService(
            UserService users,
            AccountResetRepository reset,
            DashboardService dashboard,
            TelemetryQueryService charts,
            FitFileStorage storage,
            PasswordEncoder passwordEncoder,
            app.hybrx.service.strava.StravaSyncService stravaSync,
            PlatformTransactionManager transactions) {
        this.users = users;
        this.reset = reset;
        this.dashboard = dashboard;
        this.charts = charts;
        this.storage = storage;
        this.passwordEncoder = passwordEncoder;
        this.stravaSync = stravaSync;
        this.inOneTransaction = new TransactionTemplate(transactions);
    }

    /**
     * Erases everything the athlete has recorded, and keeps their account.
     *
     * <p>Between "delete one activity" and "delete my account" there was nothing, and the gap is a
     * real place to be: a season that ended, a test account full of rubbish, six months of somebody
     * else's watch data imported by mistake. Starting again means keeping the profile while removing
     * the recorded history.
     *
     * <p>Gone: activities and their telemetry, imported files and the jobs that imported them,
     * workouts, gym schedules, meals, the chat, everything the coach remembers, and the advice under
     * the dashboard boxes. Kept: the account, the profile, the goals, the disciplines, the profile
     * photograph, any connected provider - and the AI ledger, which is the record of what was billed.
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

        // Files first, for the same reason as deletion: rows gone with files left behind would
        // leave health data on disk belonging to a history that no longer exists. Failing here
        // rolls the transaction back, which is the recoverable direction.
        int rows = inOneTransaction.execute(status -> {
            storage.deleteAllFor(userId);
            return reset.deleteRecordedDataOf(userId);
        });
        forgetWhatIsInMemory(userId);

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
     * was a 500 (E10). Now both land on the sign-in page, like the first; and Strava is not asked
     * again, there is nothing left to disconnect.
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

        // Strava before the rows go, and through the same path as the Disconnect button: it revokes
        // our authorisation on Strava's side, deletes the connection, and forgets the event receipts
        // keyed on the athlete's Strava id - rows no cascade reaches, because they carry their id
        // and not ours. Without this an athlete who deleted the account without pressing Disconnect
        // first left Hybrx authorised on Strava with activity:read_all, and a register of when they
        // had trained under a public id. Security audit of September 2026, M-3. Tolerant of there
        // being no connection at all, which is most accounts.
        //
        // And before the transaction opens, not inside it: the revocation is a call across the
        // internet, and inside it held one of the ten database connections for up to ~26 s (scan,
        // giro 3, S-178). If the deletion then fails, the account is still there and unlinked from
        // Strava - which the athlete asked for anyway, and can undo by connecting again.
        stravaSync.disconnect(userId);
        boolean deleted = Boolean.TRUE.equals(inOneTransaction.execute(status -> {
            // Files first: if this fails the transaction rolls back and the account still exists,
            // which is recoverable. The reverse - rows gone, files orphaned - would leave health
            // data on disk belonging to nobody.
            storage.deleteAllFor(userId);
            // I contatori del limite di richieste della salute li porta via la cascata della V91
            // (fk_health_request_limits_owner): qui c'era una DELETE a mano, nata quando la chiave
            // non c'era, rimasta ridondante (scan, giro 3).
            // One DELETE that cascades to every table, the telemetry of a year of training
            // included: past the thirty seconds every connection has, and it must not fail (S-135).
            reset.allowALongErasure();
            return users.deleteAccount(userId);
        }));
        forgetWhatIsInMemory(userId);

        if (!deleted) {
            securityLog.info("Account deletion found the account already gone userId={}", userId);
            return Deletion.ALREADY_GONE;
        }
        securityLog.info("Account deleted userId={}", userId);
        return Deletion.DELETED;
    }

    /**
     * The answers kept in memory about this athlete: the charts (S-137) and the home's summary,
     * which the deletion used to leave for up to fifteen minutes.
     *
     * <p>After the commit, which is why the callers run their deletes in a template and not under
     * {@code @Transactional}: cleared inside, a request arriving in the same instant filled them
     * again from rows about to disappear, and they answered from those for a day (scan, giro 3,
     * S-178).
     */
    private void forgetWhatIsInMemory(UUID userId) {
        charts.forget(userId);
        dashboard.invalidate(userId);
    }
}
