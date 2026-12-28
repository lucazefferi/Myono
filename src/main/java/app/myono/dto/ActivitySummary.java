package app.myono.dto;

import app.myono.model.WorkoutEffectiveness;
import java.time.Instant;
import java.util.UUID;

/**
 * One row of the activity list (RF-07).
 *
 * <p>A projection, not the entity: the list query selects only these columns, so a page of twenty
 * workouts never loads fields nobody is going to render. Values stay in their storage units and
 * are formatted by the view, keeping the same numbers available to the JSON API unchanged.
 *
 * @param distanceMeters   total distance, or {@code null} for sports that record none
 * @param paceSecondsPerKm average pace; null when there is no distance to divide by
 * @param trainingLoad     TRIMP score, null when the session had no heart-rate data
 */
public record ActivitySummary(
        UUID id,
        Instant startTime,
        String sportType,
        /**
         * What the athlete called this workout, or null.
         *
         * <p>Set for workouts performed in the application, where it is the name of the schedule
         * followed. An imported run is identified well enough by its sport and its date; four
         * "Strength training" rows in a week are not.
         */
        String title,
        Integer durationSeconds,
        Double distanceMeters,
        Double paceSecondsPerKm,
        Integer avgHeartRate,
        Integer maxHeartRate,
        Double trainingLoad,
        /**
         * Cadence as the source reports it, and for running that is <b>per leg</b>.
         *
         * <p>A Garmin FIT session stores a runner turning over at 176 steps a minute
         * as 88. It is carried here exactly as it arrived and doubled once, where it is described to
         * the coach — converting on the way in would leave a column whose meaning depends on which
         * sport the row happens to be.
         */
        Integer avgCadence,
        Integer avgPowerWatts,
        Integer calories,
        /**
         * Where the workout came from: {@code FIT_UPLOAD}, {@code HEALTHKIT}, {@code HEALTH_CONNECT} and the others.
         *
         * <p>On the last-session card this is the badge. "Synced" on its own would be a claim
         * without content — an athlete who uses both wants to know which of the two brought this
         * one in, because that is what tells them whether the connector is working.
         */
        String source,
        /**
         * The workout session behind this row, for the ones performed in the application.
         *
         * <p>Null for imports. It is what lets the history link an in-app workout to its tracker
         * page — the sets, the notes, the coach's analysis — rather than to the telemetry page,
         * which for a gym session has nothing on it.
         */
        UUID inAppSessionId,
        /**
         * The coach's grade for this workout, or null when it has not been written yet.
         *
         * <p>Carried on the summary rather than fetched per row, and that is a measurement rather
         * than a preference. The last-session card reads a grade for every workout it draws, and the
         * only way to get one used to be {@code findByIdAndUserId} — a second read, by primary key,
         * of a row this record was already built from. Two queries a workout, on the page an athlete
         * opens more often than any other.
         */
        WorkoutEffectiveness effectiveness,
        /**
         * The highest power of the workout, in watts, or null without a power meter.
         *
         * <p>With the climb below, the two figures of the workout page's charts that the summary did
         * not carry, so the coach could not see them (Luca, 04/10: <i>«deve valere per tutti i dati
         * presenti nei grafici»</i>). At the end of the record so that adding them moved no other
         * component.
         */
        Integer maxPowerWatts,
        /** The metres climbed, as the device counted them, or null when nothing was. */
        Double elevationGainMeters,
        /**
         * Il nome che l'atleta ha scritto per un «Altro» a mano o dal vivo, o null (15/11, Luca: <i>«Il titolo della carta
         * deve sempre dire lo sport inserito dall'utente o il nome inserito dall'utente»</i>). Lo decide la query
         * dall'osservazione {@code MANUAL} o {@code IN_APP} della riga, non dalla sua fonte: un orologio arrivato prima di
         * una registrazione dal vivo tiene la fonte sua, e la carta diceva «Altro».
         */
        String ownName,
        /**
         * Il telefono che ha visto questo allenamento, {@code HEALTHKIT} o {@code HEALTH_CONNECT}, o null (05/12): per una
         * riga dell'app unita a un allenamento del telefono, e per una riga del telefono. Con {@link #phoneBrand} fa la
         * targhetta ({@link #sourceKey}).
         */
        String phoneProvider,
        /** La marca dell'app che l'ha registrato sul telefono ({@link app.myono.model.DeviceBrand}), o null. */
        String phoneBrand) {

    /** Senza il telefono: le righe costruite prima del 05/12, e quelle delle prove che non lo guardano. */
    public ActivitySummary(UUID id, Instant startTime, String sportType, String title, Integer durationSeconds,
            Double distanceMeters, Double paceSecondsPerKm, Integer avgHeartRate, Integer maxHeartRate,
            Double trainingLoad, Integer avgCadence, Integer avgPowerWatts, Integer calories, String source,
            UUID inAppSessionId, WorkoutEffectiveness effectiveness, Integer maxPowerWatts, Double elevationGainMeters,
            String ownName) {
        this(id, startTime, sportType, title, durationSeconds, distanceMeters, paceSecondsPerKm, avgHeartRate,
                maxHeartRate, trainingLoad, avgCadence, avgPowerWatts, calories, source, inAppSessionId, effectiveness,
                maxPowerWatts, elevationGainMeters, ownName, null, null);
    }

    /** Senza il nome scritto: le righe costruite prima del 15/11, e quelle delle prove che non lo guardano. */
    public ActivitySummary(UUID id, Instant startTime, String sportType, String title, Integer durationSeconds,
            Double distanceMeters, Double paceSecondsPerKm, Integer avgHeartRate, Integer maxHeartRate,
            Double trainingLoad, Integer avgCadence, Integer avgPowerWatts, Integer calories, String source,
            UUID inAppSessionId, WorkoutEffectiveness effectiveness, Integer maxPowerWatts, Double elevationGainMeters) {
        this(id, startTime, sportType, title, durationSeconds, distanceMeters, paceSecondsPerKm, avgHeartRate,
                maxHeartRate, trainingLoad, avgCadence, avgPowerWatts, calories, source, inAppSessionId, effectiveness,
                maxPowerWatts, elevationGainMeters, null, null, null);
    }

    /**
     * La chiave della targhetta «da dove viene» (05/12, Luca: <i>«Etichetta myono+salute o myono+garmin, myono+suunto
     * ecc»</i>). Una seduta dell'app unita a un allenamento del telefono dice «Myono+Garmin» quando il telefono ha
     * riconosciuto la marca, altrimenti «Myono+Salute» o «Myono+Health Connect»; un allenamento solo del telefono dice
     * «Garmin» invece di «Salute». Tutto il resto, come prima: {@code source.<fonte>}.
     */
    public String sourceKey() {
        String own = "source." + String.valueOf(source).toLowerCase(java.util.Locale.ROOT);
        if (phoneProvider == null) {
            return own;
        }
        String brand = app.myono.model.DeviceBrand.ofId(phoneBrand).map(app.myono.model.DeviceBrand::id).orElse(null);
        if (app.myono.model.Activity.SOURCE_IN_APP.equalsIgnoreCase(source)) {
            return "source.myono." + (brand != null ? brand : phoneProvider.toLowerCase(java.util.Locale.ROOT));
        }
        return brand != null && phoneProvider.equalsIgnoreCase(source) ? "source.brand." + brand : own;
    }

    /** The page of this workout: the sets of a session done here, the telemetry of an imported one (Luca, 25/09). */
    public String detailsHref() {
        return inAppSessionId != null ? "/sessions/" + inAppSessionId : "/activities/" + id;
    }

    /** The sign of its sport. */
    public String iconName() {
        return app.myono.model.SportType.iconFor(sportType);
    }

    /** The name the athlete wrote for a sport the app does not have, or null: then the pages say the sport. */
    public String writtenName() {
        return ownName == null || ownName.isBlank() ? null : ownName.strip();
    }

    /**
     * Which heart-rate zone the average sat in, 1 to 5, or null when it cannot be said.
     *
     * <p>Derived rather than stored: the zone depends on the athlete's maximum heart rate, which
     * they can correct on their profile at any time, and a number frozen at import would then
     * disagree with every other zone figure in the application.
     *
     * @param zoneBounds the lower bpm bound of each zone, ascending, from
     *                   {@code HeartRateZoneCalculator.zoneBounds} for the athlete's own maximum —
     *                   not this session's peak
     */
    public Integer zoneOf(int[] zoneBounds) {
        return HeartRateZone.numberOf(avgHeartRate, zoneBounds);
    }

    /** "5:09" — minutes and seconds per kilometre, or null when the sport has no pace. */
    public String describePace() {
        return Pace.perKm(paceSecondsPerKm);
    }

    /** Le discipline in cui un dispositivo misura il battito, la cadenza o la potenza, e lo screenshot li porta. */
    private static final java.util.Set<app.myono.model.SportType> MEASURED_ON_THE_WRIST = java.util.EnumSet.of(
            app.myono.model.SportType.RUNNING, app.myono.model.SportType.TRAIL, app.myono.model.SportType.CYCLING,
            app.myono.model.SportType.SWIMMING);

    /**
     * Un allenamento di corsa, trail, bici o nuoto arrivato con la sola distanza, il tempo e il passo: niente battito,
     * cadenza né potenza (Davide, 22/11: Garmin a Salute non li manda). Il commento in Home lo legge con quello che c'è e
     * sotto chiede gli screenshot del dispositivo; con quei dati lo smonta. Una regola sola per la pagina e per il prompt.
     */
    public boolean onlyTheBasics() {
        return MEASURED_ON_THE_WRIST.contains(app.myono.model.SportType.normalize(sportType))
                && avgHeartRate == null && avgCadence == null && avgPowerWatts == null;
    }
}
