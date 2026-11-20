package app.myono.service;

import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import app.myono.dto.AthleteProfile;
import app.myono.dto.DailyEnergy;
import app.myono.repository.ActivityQueryRepository;

/**
 * What today's training cost, since the day of eating began (the same boundary as the meals) - or, when the athlete's
 * phone sends the day's calories, what the whole day burned so far.
 *
 * <p><b>I quattro casi (20/10).</b> Senza calorie del telefono: gli allenamenti, zero se non ce ne sono. Con le calorie
 * di oggi dal telefono: le attive del giorno, piu' quelle degli allenamenti che il telefono non ha visto (una seduta
 * fatta qui, un .FIT, uno scritto a mano; quelli arrivati da Salute o Health Connect si danno per dentro), contro il riposo
 * contato dal telefono fino a adesso - e dal 20/11 mai meno degli allenamenti arrivati dal telefono, che la sua somma del
 * giorno può lasciare fuori (la palestra del Garmin in Apple Salute). Il telefono le manda ma quelle di oggi non sono arrivate: gli allenamenti, e la carta
 * dice che la giornata sta arrivando ({@link DailyEnergy#waiting()}).
 *
 * <p><b>Training only, without the phone.</b> It used to add resting metabolism on top, and the athlete's complaint was
 * that the tile had been stuck for days - which it had, because the resting half is a formula over
 * weight, height, age and sex and is the same every day. See {@link DailyEnergy} for why the total
 * was not merely frozen but dishonest: real daily expenditure needs everything a person does off
 * the training field, and this application can see none of it.
 *
 * <p>This also replaces a calculation done inline on the dashboard that had three faults, all of
 * which showed up as the same complaint — a number that would not move.
 *
 * <ol>
 *   <li><b>The day started in UTC.</b> In Rome that is one or two in the morning, so for the first
 *       hours of a new day the tile still showed yesterday's training and had not reset.
 *   <li><b>Today's training was summed from the recent-activities list</b>, which is capped at five
 *       rows because that is all the card below it draws. A fourth or fifth workout in a day was not
 *       counted, and the numbers came from whatever happened to be in a list built for something
 *       else. It is now a query with a {@code WHERE}.
 *   <li><b>Nothing said the figure was an estimate.</b> The resting half always is, and without a
 *       calorie figure from a device the training half is too. An athlete eating against that number is
 *       entitled to know which of the two they are reading.
 * </ol>
 *
 * <p>Not cached, deliberately, unlike the dashboard summary beside it. A figure whose whole purpose
 * is to reset when the day of eating turns and to move when a workout lands is the wrong thing to serve from a
 * fifteen-minute cache; it is three indexed queries (four when the day has not arrived).
 */
@Service
public class DailyEnergyService {

    private final ActivityQueryRepository activities;
    private final WorkoutEnergyEstimate estimate;
    private final AthleteClock clock;
    /** Le calorie del giorno che il telefono ha sommato (20/10, V168). */
    private final HealthStepsService phone;

    public DailyEnergyService(ActivityQueryRepository activities,
            WorkoutEnergyEstimate estimate, AthleteClock clock, HealthStepsService phone) {
        this.activities = activities;
        this.estimate = estimate;
        this.clock = clock;
        this.phone = phone;
    }

    /**
     * @param profile the athlete's profile, already read for this request
     */
    @Transactional(readOnly = true)
    public DailyEnergy today(UUID userId, AthleteProfile profile) {
        // Dall'inizio della giornata alimentare e non da mezzanotte (Davide, 25/09, S-080): questa
        // spesa si toglie dai pasti, e i pasti contano da quell'ora. Da mezzanotte, fra le 00:00 e
        // le 03:00 (oggi le 04:00) il monitor metteva i pasti di un giorno contro l'allenamento di un altro.
        Instant dayBegan = clock.startOfDayOfEating(profile);

        // Each of today's workouts, priced by the provider where the provider said, and by us where
        // it did not. That second half is the fix for a tile that would not move: a provider's
        // summary can come with no calories field at all, so an athlete who synced a watch had a
        // full week of training stored as costing nothing, and the tile showed their resting
        // metabolism every single day. A run that happened did not cost zero calories, and
        // a zero here is not caution — it is a wrong number presented as a measured one.
        int trainedKcal = 0;
        int totalKcal = 0;
        boolean anyMeasured = false;
        boolean anyGuessedByUs = false;
        // Le attive degli allenamenti che la giornata del telefono non conta: con lei si sommano (20/10, e dal 20/11 anche
        // quelli arrivati dal telefono senza il suo segno «già nel mio giorno»).
        int notOnThePhone = 0;
        boolean notOnThePhoneGuessed = false;
        // E le attive di quelli che il telefono dice già nel suo giorno (V243): il pavimento della giornata, sotto.
        int onThePhone = 0;
        //
        // ATTIVE, e non totali. Le calorie di un allenamento sono salvate totali, come le da' un
        // orologio (le 364 "calorie totali" di Garmin per una seduta di pesi), e il totale contiene
        // il riposo dei suoi minuti - che l'obiettivo del monitor conta gia'. Qui entra solo quello
        // che l'allenamento e' costato in piu' (RestingMetabolism.activeKcal).
        //
        // E la stima salvata di una seduta fatta nell'app si usa: veniva ignorata e ricalcolata a
        // MET per minuti, quindi le calorie dal lavoro fatto non arrivavano mai fin qui.
        for (var workout : activities.energySince(userId, dayBegan)) {
            Integer total;
            if (workout.isMeasured()) {
                total = workout.providerKcal();
                anyMeasured = true;
            } else {
                // Senza calorie: una corsa, una camminata o un'escursione dalla strada fatta e
                // dalla salita (ACSM), e solo tutto il resto dal MET della disciplina per i minuti.
                total = workout.providerKcal() != null ? workout.providerKcal()
                        : WorkoutEnergyEstimate.totalKcalFromDistance(workout.sport(),
                                workout.distanceMeters(), workout.durationSeconds(),
                                workout.elevationGainMeters(), profile);
                if (total == null && workout.providerKcal() == null) {
                    total = estimate.estimateKcal(workout.sport(), workout.durationSeconds(),
                            profile == null ? null : profile.weightKg());
                }
                if (total != null) {
                    anyGuessedByUs = true;
                }
            }
            Integer active = RestingMetabolism.activeKcal(total, workout.durationSeconds(), profile);
            if (active != null) {
                trainedKcal += active;
                totalKcal += total;
                if (!(workout.fromPhone() && workout.inThePhoneDay())) {
                    notOnThePhone += active;
                    notOnThePhoneGuessed |= !workout.isMeasured();
                } else if (workout.isMeasured()) {
                    // Solo le calorie misurate fanno il pavimento (revisione del 20/11): una seduta del telefono senza
                    // calorie, stimata qui dal MET, sarebbe una stima mostrata come misura.
                    onThePhone += active;
                }
            }
        }

        // IL TELEFONO COLLEGATO SOMMA LA GIORNATA (Luca, 20/10, con «Bruciate in allenamento» a 0 e Apple Salute collegato).
        // Le attive di tutto il giorno e il riposo fino a adesso, come le ha sommate il telefono, PIÙ GLI ALLENAMENTI (Davide,
        // 20/11, con 369 attive in tutto il giorno, cioè la sola palestra: «Alimentazione e home devono mostrare il totale
        // delle attive della giornata + allenamenti fatti»). Si sommano tutti, quelli arrivati dal telefono compresi, tranne
        // quelli che il telefono dice già nel suo giorno: su iPhone, registrati da Apple (V243). Salute tiene una fonte sola
        // per minuto e un allenamento di Garmin Connect di solito resta fuori, uno dell'Apple Watch è dentro. Finché l'app non
        // è aggiornata il segno non arriva, e anche un allenamento dell'Apple Watch si somma: contato due volte, scelto da
        // Davide il 20/11 sapendolo, fino alla build nuova. È una misura, non la formula del riposo che questa carta aveva
        // tolto (vedi DailyEnergy): l'aveva tolta perché era una costante, e questa la conta il telefono.
        // Il giorno alimentare, non la data: fra mezzanotte e le 04:00 i pasti sono ancora di ieri, e anche la giornata
        // del telefono contro cui stanno (la regola di S-080 qui sopra).
        java.time.LocalDate today = profile == null ? clock.dayOfEating(userId) : clock.dayOfEating(profile);
        var day = phone.energyOf(userId, today);
        if (day.isPresent()) {
            // E per quelli che il telefono dice già dentro, non meno di loro: una giornata più piccola dei suoi allenamenti
            // non è una misura del giorno (Davide, 20/11: 264 di giornata con una palestra da 472 kcal).
            int active = Math.max(day.get().activeKcal(), onThePhone) + notOnThePhone;
            int basal = day.get().basalKcal() == null ? 0 : day.get().basalKcal();
            return new DailyEnergy(active, !notOnThePhoneGuessed, active + basal, DailyEnergy.Scope.DAY, false);
        }

        // "Measured" has to mean all of it. A day with one synced ride and one gym session we
        // priced ourselves is a day whose total is part guess, and the tile says so — telling the
        // athlete a half-estimated figure was measured is worse than telling them nothing was.
        boolean measured = anyMeasured && !anyGuessedByUs;

        // Il telefono manda la giornata, e quella di oggi non è ancora arrivata (una sincronizzazione in ritardo): gli
        // allenamenti, e la carta lo dice.
        return new DailyEnergy(trainedKcal, measured, totalKcal, DailyEnergy.Scope.TRAINING,
                phone.sendsEnergy(userId, today));
    }
}
