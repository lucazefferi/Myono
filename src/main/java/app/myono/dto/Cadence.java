package app.myono.dto;

import app.myono.model.SportType;

/**
 * Una cadenza scritta come la legge chi fa quello sport: passi al minuto per chi corre, giri per chi
 * pedala, bracciate per chi nuota.
 *
 * <p><b>Il raddoppio sta qui, e solo qui.</b> Strava e un file Garmin salvano la cadenza della corsa
 * per gamba: un corridore a 176 passi al minuto è salvato come 88. Dato 88 a un coach che sa che
 * l'intervallo giusto è 170-180, il coach risponde con sicurezza «la tua cadenza è molto bassa» a
 * chi è già dove dovrebbe essere. Una conversione che vive in due posti viene applicata una volta
 * sola in uno dei due: per questo il coach ({@code RunningForm}), la pagina dell'allenamento e il
 * suo grafico chiedono tutti a questa classe. Quali sport si salvano per gamba lo dice
 * {@link SportType#cadencePerLeg()}.
 */
public final class Cadence {

    private Cadence() {
    }

    /** L'unità in cui si legge una cadenza: il codice per l'API, la chiave per la pagina. */
    public enum Unit {
        STEPS("spm", "cadence.unit.steps"),
        RPM("rpm", "cadence.unit.rpm"),
        PER_MINUTE("/min", "cadence.unit.perMinute");

        private final String code;
        private final String messageKey;

        Unit(String code, String messageKey) {
            this.code = code;
            this.messageKey = messageKey;
        }

        /** Quello che l'API dei grafici manda accanto ai valori. */
        public String code() {
            return code;
        }

        /** La chiave del messaggio: «passi/min» in italiano, «spm» in inglese. */
        public String messageKey() {
            return messageKey;
        }
    }

    /** L'unità della cadenza di questo sport, come lo scrive {@code activities.sport_type}. */
    public static Unit unitFor(String sportType) {
        SportType sport = SportType.normalize(sportType);
        if (sport.cadencePerLeg()) {
            return Unit.STEPS;
        }
        return sport == SportType.CYCLING ? Unit.RPM : Unit.PER_MINUTE;
    }

    /**
     * Passi al minuto, contando tutti e due i piedi.
     *
     * @param perLeg quello che il dispositivo ha salvato per una corsa
     * @return il numero che un corridore riconosce, o null quando non c'è niente da convertire
     */
    public static Integer stepsPerMinute(Integer perLeg) {
        if (perLeg == null || perLeg <= 0) {
            return null;
        }
        return perLeg * 2;
    }

    /** La cadenza salvata di un allenamento, come si legge; null senza cadenza. */
    public static Integer asRead(String sportType, Integer stored) {
        if (unitFor(sportType) == Unit.STEPS) {
            return stepsPerMinute(stored);
        }
        return stored == null || stored <= 0 ? null : stored;
    }

    /** Un campione del grafico, come si legge; un buco resta un buco. */
    public static Double asRead(String sportType, Double stored) {
        if (stored == null || unitFor(sportType) != Unit.STEPS) {
            return stored;
        }
        return stored * 2;
    }

    /** Il contrario, per chi manda i passi di tutti e due i piedi: il telefono. */
    public static Double asStored(SportType sport, Double asRead) {
        if (asRead == null || !sport.cadencePerLeg()) {
            return asRead;
        }
        return asRead / 2;
    }
}
