package app.hybrx.service;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
    private final app.hybrx.config.HealthRateLimiter healthLimits;

    public GdprService(
            UserService users,
            AccountResetRepository reset,
            DashboardService dashboard,
            TelemetryQueryService charts,
            FitFileStorage storage,
            PasswordEncoder passwordEncoder,
            app.hybrx.service.strava.StravaSyncService stravaSync,
            app.hybrx.config.HealthRateLimiter healthLimits) {
        this.users = users;
        this.reset = reset;
        this.dashboard = dashboard;
        this.charts = charts;
        this.storage = storage;
        this.passwordEncoder = passwordEncoder;
        this.stravaSync = stravaSync;
        this.healthLimits = healthLimits;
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
    @Transactional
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
        storage.deleteAllFor(userId);
        int rows = reset.deleteRecordedDataOf(userId);
        dashboard.invalidate(userId);
        // The charts too: they answered from memory for a day over rows that were gone (S-137).
        charts.forget(userId);

        securityLog.warn("Recorded data reset userId={} rows={}", userId, rows);
        return true;
    }

    /**
     * Deletes the account and everything attached to it.
     *
     * <p>The database does most of the work: every table cascades from {@code users}, so no code
     * path can forget a table. Stored files are removed separately, since the filesystem has no
     * foreign keys.
     *
     * @param rawPassword the athlete's current password, re-entered to confirm
     * @return true when the account was deleted; false when the password did not match
     */
    @Transactional
    public boolean deleteAccount(UUID userId, String rawPassword) {
        var account = users.findForAuthentication(users.getProfile(userId).email())
                .orElseThrow(() -> new NotFoundException("No account " + userId));

        if (!passwordEncoder.matches(rawPassword, account.passwordHash())) {
            securityLog.info("Account deletion refused, wrong password userId={}", userId);
            return false;
        }

        // Files first: if this fails the transaction rolls back and the account still exists,
        // which is recoverable. The reverse - rows gone, files orphaned - would leave health data
        // on disk belonging to nobody.
        storage.deleteAllFor(userId);
        // Strava before the rows go, and through the same path as the Disconnect button: it revokes
        // our authorisation on Strava's side, deletes the connection, and forgets the event receipts
        // keyed on the athlete's Strava id - rows no cascade reaches, because they carry their id
        // and not ours. Without this an athlete who deleted the account without pressing Disconnect
        // first left Hybrx authorised on Strava with activity:read_all, and a register of when they
        // had trained under a public id. Security audit of September 2026, M-3. Tolerant of there
        // being no connection at all, which is most accounts.
        stravaSync.disconnect(userId);
        // I contatori del limite di richieste della salute. Ridondante: dalla V91 la tabella ha una
        // chiave esterna con ON DELETE CASCADE, e la riga qui sotto li toglie comunque. Era nata
        // quando la chiave non c'era; vedi HealthRateLimiter.forget.
        healthLimits.forget(userId);
        // One DELETE that cascades to every table, the telemetry of a year of training included:
        // past the thirty seconds every connection has, and it must not fail (scan S-135).
        reset.allowALongErasure();
        users.deleteAccount(userId);
        charts.forget(userId);

        securityLog.info("Account deleted userId={}", userId);
        return true;
    }
}
