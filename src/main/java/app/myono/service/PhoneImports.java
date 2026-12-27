package app.myono.service;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.repository.AccountResetRepository;
import app.myono.repository.HealthConsentRepository;
import app.myono.repository.ImportJobRepository;
import app.myono.repository.TrashRepository;
import app.myono.util.AfterCommit;

/**
 * «Elimina i dati importati»: everything the phone sent, the workouts of the {@code .FIT} files (25/12), and the consents
 * the phone was read under, in one transaction (taglio 9, D10 and D6, 27/09).
 *
 * <p>Its own class because the erasure belongs to none of the three services that read - steps, nights
 * and workouts each own their table, and the withdrawal is one act by the athlete over all three. It was
 * three calls from the controller, each {@code @Transactional} on its own: when the third failed the
 * workouts and the steps were gone and the nights and their consent stayed, under «qualcosa è andato
 * storto» - a withdrawal of an article 9 consent done by half. Now it is all or nothing.
 *
 * <p><b>The consents go first</b> ({@link HealthConsentRepository#revokeAll}): an upload holds its
 * consent's row from its first statement, so the erasure waits for it to finish and then takes what it
 * wrote. Data first and consent after, a {@code DELETE} did not see the rows of an upload still open, and
 * they stayed under a consent withdrawn (critica al piano, E1). «Ricomincia da zero» and «Elimina
 * l'account» follow the same order ({@code AccountResetRepository.takeTheGates}).
 *
 * <p><b>Not behind the pilot's flag.</b> Erasing reads nothing and costs nothing, and withdrawing a
 * consent to health data must not depend on a switch of the operator: an athlete who synced before the
 * pilot was closed can still take it all back (critica, «la cancellazione con il pilota spento»).
 */
@Service
public class PhoneImports {

    private static final Logger log = LoggerFactory.getLogger(PhoneImports.class);

    private final HealthConsentRepository consents;
    private final ImportJobRepository jobs;
    private final AccountResetRepository gates;
    private final ActivityService activities;
    private final HealthStepsService steps;
    private final HealthSleepService sleep;
    private final HealthHeartService heart;
    private final TrashRepository trash;
    private final TelemetryIntake series;
    private final FitFileStorage files;
    private final DashboardService dashboard;
    private final SixMonths sixMonths;
    private final YearRecapService yearRecap;

    public PhoneImports(HealthConsentRepository consents, ImportJobRepository jobs, AccountResetRepository gates,
            ActivityService activities, HealthStepsService steps, HealthSleepService sleep, HealthHeartService heart,
            TrashRepository trash, TelemetryIntake series, FitFileStorage files,
            DashboardService dashboard, SixMonths sixMonths, YearRecapService yearRecap) {
        this.consents = consents;
        this.jobs = jobs;
        this.gates = gates;
        this.activities = activities;
        this.steps = steps;
        this.sleep = sleep;
        this.heart = heart;
        this.trash = trash;
        this.series = series;
        this.files = files;
        this.dashboard = dashboard;
        this.sixMonths = sixMonths;
        this.yearRecap = yearRecap;
    }

    /**
     * Withdraws every consent, then erases everything imported: what the phone sent and the workouts of the {@code .FIT}
     * files (25/12, Luca: «I file fit sono dati importati»).
     *
     * <p>A workout only an import saw goes with its telemetry and laps; one Myono, the athlete's hand or a screenshot saw too
     * is rebuilt from what remains ({@link ActivityService#deleteAllImported}) and loses the imported readings from its series
     * ({@link TelemetryIntake#forgetTheImports}). The phone's own permissions and its originals are not touched: they are
     * the phone's. After the commit, like the reset ({@link GdprService}): what is kept in memory - the home's
     * figures, the coach's six months and the year recap - and the files still in the queue.
     *
     * <p>And the copies in the bin that hold imported rows (20/11): restored later, they put them back.
     */
    @Transactional
    public void eraseAll(UUID userId) {
        gates.allowALongErasure();
        consents.revokeAll(userId);
        jobs.forgetAllOf(userId);
        series.forgetTheImports(userId);
        activities.deleteAllImported(userId);
        trash.forgetTheImports(userId);
        steps.delete(userId);
        sleep.delete(userId);
        heart.forget(userId);
        AfterCommit.run(() -> {
            dashboard.invalidate(userId);
            sixMonths.forget(userId);
            yearRecap.forget(userId);
            forgetTheFiles(userId);
        });
    }

    /** The rows are gone by now: a file that stays is named in the log for the operator, and is not an error page. */
    private void forgetTheFiles(UUID userId) {
        try {
            files.deleteAllFor(userId);
        } catch (RuntimeException e) {
            log.error("Files left on disk after erasing the imports userId={} ({})", userId, e.getClass().getSimpleName());
        }
    }

    /**
     * Whether the row «Elimina i dati importati» has anything to do: a consent of any text, or anything
     * the phone or a file brought. Read whether or not the pilot is on, like the erasure.
     */
    @Transactional(readOnly = true)
    public boolean somethingToErase(UUID userId) {
        return consents.anythingToErase(userId);
    }
}
