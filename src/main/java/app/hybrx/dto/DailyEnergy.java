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

    /** Il raggio dell'anello piccolo, nel riquadro 36 per 36 del template, centrato in 18,18. */
    private static final double R = 15;

    /** Mezza ampiezza massima della sfumatura fra i due colori, in gradi. */
    private static final double BLEND = 22;

    /** Quanto dell'anello e' attivo, in gradi da mezzogiorno in senso orario. */
    private double activeDegrees() {
        int total = trainedKcal + basalKcal();
        return total <= 0 ? 0 : 360.0 * trainedKcal / total;
    }

    /**
     * Tutto l'anello e' attivo: non c'e' riposo da contare (un totale senza durata, o senza peso nel
     * profilo). Allora niente arco e niente sfumature, un cerchio solo.
     */
    public boolean activeIsWhole() {
        return activeDegrees() >= 359.5;
    }

    /**
     * L'arco delle attive, da mezzogiorno in senso orario, come percorso SVG: dal server e come
     * attributo, perche' la CSP non lascia scrivere uno stile nella pagina. Nullo quando non c'e' arco
     * da disegnare (tutto attivo, o niente).
     */
    public String activePath() {
        double a = activeDegrees();
        return a <= 0.5 || activeIsWhole() ? null : arc(0, a);
    }

    /**
     * Le due sfumature fra i colori, dove l'arco delle attive comincia (a mezzogiorno, dal riposo alle
     * attive) e dove finisce (dalle attive al riposo). Luca, 28/09: *«non mettere stacco netto tra i
     * colori ma sfumatura come l'anello della condizione»*. Un gradiente lineare su un tratto corto
     * dell'anello: su un tratto corto la corda segue l'arco, e il colore passa senza scalino. Il tratto
     * e' al piu' un terzo di ciascuno dei due archi, cosi' un arco piccolo resta del suo colore.
     */
    public RingBlend blendStart() {
        double h = blendHalf();
        return h <= 0 ? null : blend(-h, h);
    }

    /** La sfumatura dove finiscono le attive: vedi {@link #blendStart()}. */
    public RingBlend blendEnd() {
        double h = blendHalf();
        double a = activeDegrees();
        return h <= 0 ? null : blend(a - h, a + h);
    }

    private double blendHalf() {
        double a = activeDegrees();
        if (a <= 0.5 || activeIsWhole()) return 0;
        return Math.min(BLEND, Math.min(a, 360 - a) / 3);
    }

    private static RingBlend blend(double from, double to) {
        return new RingBlend(arc(from, to), num(x(from)), num(y(from)), num(x(to)), num(y(to)));
    }

    /** Un arco in senso orario da {@code from} a {@code to} gradi, zero a mezzogiorno. */
    private static String arc(double from, double to) {
        int large = to - from > 180 ? 1 : 0;
        return "M" + num(x(from)) + " " + num(y(from))
                + " A15 15 0 " + large + " 1 " + num(x(to)) + " " + num(y(to));
    }

    private static double x(double deg) { return 18 + R * Math.sin(Math.toRadians(deg)); }

    private static double y(double deg) { return 18 - R * Math.cos(Math.toRadians(deg)); }

    private static String num(double v) { return String.format(java.util.Locale.ROOT, "%.2f", v); }

    /**
     * Un tratto di sfumatura: il percorso e i due capi del gradiente, dal colore di prima a quello di
     * dopo nel senso dell'anello.
     */
    public record RingBlend(String path, String x1, String y1, String x2, String y2) {}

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
