package app.myono.dto;

/**
 * What today's training cost - or, with a phone that sums the day, what the whole day burned - and whether anything
 * actually measured it.
 *
 * <p><b>Dal 20/10 due ambiti, e il secondo e' una misura, non una formula</b> ({@link Scope}). Con Apple Salute o Health
 * Connect collegati il telefono somma le attive di tutta la giornata e il riposo fino a adesso; allora la carta dice
 * quelli, e {@code trainedKcal} sono le attive del giorno (Luca, 20/10: «Bruciate in allenamento» a 0 con una camminata
 * in Salute). Quello che segue vale senza telefono, cioe' per {@link Scope#TRAINING}: il riposo che si era tolto era la
 * formula, sempre uguale; quello del telefono si muove con la giornata.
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
 * @param trainedKcal     what today's workouts cost, summed since the day of eating began: the
 *                        ACTIVE calories, the ones the food monitor subtracts; with {@link Scope#DAY}, the day's
 *                        active calories from the phone plus those of the workouts it did not see
 * @param measured        whether all of the figure came from a device rather than from our estimate
 * @param totalKcal       the same workouts TOTAL, as a watch reports them: active plus the resting cost
 *                        of their minutes. The home draws the two halves in a small ring (28/09). With
 *                        {@link Scope#DAY}, the day's active plus the resting the phone counted so far
 * @param scope           of what: today's workouts, or the whole day as the phone summed it (20/10)
 * @param waiting         the phone sends the day's calories, and today's have not arrived yet: the figures are the
 *                        workouts', and the tile says the day is on its way
 */
public record DailyEnergy(int trainedKcal, boolean measured, int totalKcal, Scope scope, boolean waiting) {

    /**
     * Di cosa parlano i numeri (20/10). {@link #TRAINING}: gli allenamenti di oggi, le loro attive e il riposo dei loro minuti,
     * com'era sempre. {@link #DAY}: il telefono collegato ha sommato la giornata - le attive di tutto il giorno (con gli
     * allenamenti che il telefono non ha visto) e il riposo fino a adesso; allora {@code trainedKcal} sono le attive del
     * giorno, quelle che il monitor dei pasti toglie (Luca, 20/10: «le attive del giorno»).
     */
    public enum Scope { TRAINING, DAY }

    /** Gli allenamenti di oggi, senza un telefono che sommi la giornata. */
    public DailyEnergy(int trainedKcal, boolean measured, int totalKcal) {
        this(trainedKcal, measured, totalKcal, Scope.TRAINING, false);
    }

    /** Senza il totale: per chi non disegna l'anello; il totale e' allora le sole attive. */
    public DailyEnergy(int trainedKcal, boolean measured) {
        this(trainedKcal, measured, trainedKcal);
    }

    /** Se i numeri sono della giornata intera, dal telefono. */
    public boolean wholeDay() {
        return scope == Scope.DAY;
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

    /** Whether anything has been recorded today at all: a workout, or the phone's day. */
    public boolean hasTraining() {
        return trainedKcal > 0 || (wholeDay() && totalKcal > 0);
    }

    /**
     * Whether the athlete should be told this is an approximation.
     *
     * <p>Shown when nothing measured today's training: no workout of the day carried a calorie figure from the
     * device that recorded it, so the number came from a formula.
     *
     * <p>A day with nothing recorded is not approximate, it is empty, and marking a zero as an
     * estimate is noise.
     */
    public boolean isApproximate() {
        return hasTraining() && !measured;
    }
}
