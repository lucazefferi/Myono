package app.myono.service;

import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.repository.HealthConsentRepository;

/**
 * «Elimina i dati importati»: everything the phone sent, and the consents it was read under, in one
 * transaction (taglio 9, D10 and D6, 27/09).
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

    private final HealthConsentRepository consents;
    private final HealthWorkoutService workouts;
    private final HealthStepsService steps;
    private final HealthSleepService sleep;
    private final HealthHeartService heart;
    private final app.myono.repository.TrashRepository trash;
    private final TelemetryIntake series;

    public PhoneImports(HealthConsentRepository consents, HealthWorkoutService workouts,
            HealthStepsService steps, HealthSleepService sleep, HealthHeartService heart,
            app.myono.repository.TrashRepository trash, TelemetryIntake series) {
        this.series = series;
        this.heart = heart;
        this.trash = trash;
        this.consents = consents;
        this.workouts = workouts;
        this.steps = steps;
        this.sleep = sleep;
    }

    /**
     * Withdraws every consent, then erases the workouts, the steps, the nights and the heart days the phone sent.
     *
     * <p>A workout seen by the phone only goes with its telemetry and laps; one seen by a
     * {@code .FIT} too is rebuilt from the sources that remain ({@code ActivityService.deleteAllFromSource}), and one
     * seen by Myono or a screenshot too loses the phone's readings from its series ({@link TelemetryIntake#forgetThePhone}).
     * The phone's own permissions and its originals are not touched: they are the phone's.
     *
     * <p>E le copie del Cestino che hanno righe del telefono (revisione del 20/11): ripristinate dopo il ritiro rimettevano
     * nel database un allenamento di Salute senza un consenso a tenerlo ({@code TrashRepository.forgetThePhone}).
     */
    @Transactional
    public void eraseAll(UUID userId) {
        consents.revokeAll(userId);
        series.forgetThePhone(userId);
        workouts.deleteAll(userId);
        trash.forgetThePhone(userId);
        steps.delete(userId);
        sleep.delete(userId);
        heart.forget(userId);
    }

    /**
     * Whether the row «Elimina i dati importati» has anything to do: a consent of any text, or anything
     * the phone sent. Read whether or not the pilot is on, like the erasure.
     */
    @Transactional(readOnly = true)
    public boolean somethingToErase(UUID userId) {
        return consents.anythingToErase(userId);
    }
}
