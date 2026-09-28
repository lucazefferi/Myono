package app.hybrx.dto;

/**
 * What today's training cost, and whether anything actually measured it.
 *
 * <p><b>Training only. Not a daily total, and that is the point.</b> This tile used to read resting
 * metabolism plus training, and the athlete's complaint was that it had been stuck for days: of
 * course it had. The resting half is Mifflin-St Jeor over weight, height, age and sex — the same
 * number tomorrow and the day after — so on any day without a workout the tile showed a constant and
 * looked broken. It was not broken. It was mostly a formula.
 *
 * <p>Worse than looking frozen, it was a promise the application cannot keep. Real daily expenditure
 * is resting metabolism plus everything a person does: walking to work, standing, carrying shopping,
 * being cold. None of that is visible here — no step count, no all-day heart rate, no biometrics of
 * any kind. Adding a formula to a workout and calling the sum "today's expenditure" puts a confident
 * number beside what somebody has eaten and invites them to eat against it.
 *
 * <p>So the figure is what the workouts cost, which is the one part we can honestly account for:
 * measured where the device reported it, estimated where it did not — and <b>the active part only</b>:
 * a workout's stored calories are a total, the way a watch reports them, and the resting cost of its
 * minutes is taken off, because the target this is subtracted against already contains resting. Zero before the first session of the day is a true statement, and it moves the moment one
 * lands — which is exactly what the athlete expected the tile to do.
 *
 * @param trainedKcal     what today's workouts cost, summed since the athlete's local midnight: the
 *                        ACTIVE calories, the ones the food monitor subtracts
 * @param measured        whether all of the figure came from a device rather than from our estimate
 * @param deviceConnected whether a wearable or provider account is currently syncing
 * @param totalKcal       the same workouts TOTAL, as a watch reports them: active plus the resting cost
 *                        of their minutes. The home draws the two halves in a small ring (28/09)
 */
public record DailyEnergy(int trainedKcal, boolean measured, boolean deviceConnected, int totalKcal) {

    /** Senza il totale: per chi non disegna l'anello; il totale e' allora le sole attive. */
    public DailyEnergy(int trainedKcal, boolean measured, boolean deviceConnected) {
        this(trainedKcal, measured, deviceConnected, trainedKcal);
    }

    /**
     * Il riposo dei minuti degli allenamenti: il totale meno le attive, mai sotto zero. E' la meta'
     * azzurra dell'anello in home (Luca, 28/09: «un piccolo cerchio, con colore principale accentato
     * per le attive e altro colore per le basali bruciate durante quel lasso di tempo»).
     */
    public int basalKcal() {
        return Math.max(0, totalKcal - trainedKcal);
    }

    /** Circonferenza dell'anello piccolo (r = 15 nel riquadro 36): la stessa del template. */
    private static final double RING = 2 * Math.PI * 15;

    /**
     * Quanto dell'anello e' attivo, come lunghezza dell'arco: dal server e come attributo SVG, perche'
     * la CSP non lascia scrivere uno stile nella pagina. Tutto l'anello quando non c'e' riposo da
     * contare (un totale senza durata, o senza peso nel profilo).
     */
    public String activeArc() {
        int total = trainedKcal + basalKcal();
        double arc = total <= 0 ? 0 : RING * trainedKcal / total;
        return String.format(java.util.Locale.ROOT, "%.2f %.2f", arc, RING);
    }

    /** L'anello intero, per l'arco del riposo che sta sotto a quello delle attive. */
    public String fullArc() {
        return String.format(java.util.Locale.ROOT, "%.2f %.2f", RING, RING);
    }

    /** Whether anything has been recorded today at all. */
    public boolean hasTraining() {
        return trainedKcal > 0;
    }

    /**
     * Whether the athlete should be told this is an approximation.
     *
     * <p>Shown when nothing measured today's training — either because no device is connected, or
     * because one is and it recorded nothing carrying a calorie figure. Both mean the same thing to
     * somebody reading the number: it came from a formula.
     *
     * <p>A day with nothing recorded is not approximate, it is empty, and marking a zero as an
     * estimate is noise.
     */
    public boolean isApproximate() {
        return hasTraining() && !measured;
    }

    /** Whether to suggest connecting something, which is only useful when nothing is connected. */
    public boolean shouldSuggestConnecting() {
        return !deviceConnected;
    }
}
