package app.hybrx.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import app.hybrx.model.SportType;

/**
 * What the athlete's record actually supports, before a word of it is written.
 *
 * <p>Reported from production, with two screenshots a day apart. The coach's memory held <i>"tende a
 * interrompere frequentemente le sessioni di allenamento, con periodi di inattività seguiti da un
 * aumento repentino del volume di corsa"</i> and, the next day, <i>"tende a saltare le sessioni di
 * corsa dopo un aumento significativo del volume settimanale"</i>. Davide had run on the Sunday and
 * was running again that evening, as planned. Both notes were invented.
 *
 * <p>Not a prompt problem, though the prompt made it worse. The nightly job handed the model one line
 * — a list of weekly kilometres — and asked it for a habit, with <i>"tends to skip the second strength
 * session of the week"</i> as the worked example. There was no session data in the prompt at all, so
 * there was nothing for a claim about skipped sessions to be true or false against; the model filled
 * the shape it had been shown. Ask for a habit every night and you will get one every night.
 *
 * <p>So the judgement moved out of the model. This class reads the record and returns the habits it
 * can support, in plain sentences; the model is given those and may only phrase one of them. When
 * there is nothing to say — the common case, and the whole point — it returns nothing, no call is
 * made, and the coach stays quiet. That is the state most athletes should be in most weeks.
 *
 * <p>Deliberately conservative on both sides. A habit needs enough sessions behind it to be a habit
 * rather than a fortnight, and the fault being fixed here is a coach that overclaimed, so where the
 * thresholds are arguable they are set high.
 */
public record HabitEvidence(List<String> facts, boolean coversAdherence) {

    /**
     * Se fra i fatti ce n'e' uno su un sintomo.
     *
     * <p><b>Oggi sempre falso, e detto invece che taciuto.</b> Questo tipo raccoglie l'aderenza e
     * l'andamento dei chilometri: nessuno raccoglie i giorni in cui l'atleta ha riferito un dolore,
     * quindi non c'e' niente su cui fondare un'osservazione che ne parli.
     *
     * <p>Eppure una era comparsa - <i>"tende a riferire indolenzimento alle gambe"</i>, il giorno
     * dopo una gara - copiata dall'esempio del prompt. Questo metodo esiste perche' la guardia in
     * {@code NightlyJobs} possa rifiutarla senza dover sapere com'e' fatta l'evidenza: il giorno in
     * cui quei giorni verranno raccolti davvero, si cambia qui e la guardia si apre da sola.
     *
     * <p>Un metodo che restituisce una costante e' di solito codice morto. Questo no: e' il posto
     * dove andra' la condizione vera, ed e' l'unico punto da cambiare.
     */
    public boolean coversSymptoms() {
        return false;
    }

    /**
     * Sessions that must have been booked in a discipline before its record says anything.
     *
     * <p>Six over four weeks is roughly one and a half a week. Below that, "missed two of three" is a
     * fortnight with a cold in it, and writing it into a memory that is read for months is exactly the
     * overclaiming this class exists to stop.
     */
    private static final int MIN_SESSIONS = 6;

    /** Weeks of training needed before the volume of them is called a direction. */
    private static final int MIN_WEEKS_FOR_TREND = 4;

    /** How much the volume has to move across those weeks to be a trend and not a wobble. */
    private static final double TREND_RATIO = 1.2;

    /** Nothing the record supports, so nothing to say and no call to make. */
    public boolean isEmpty() {
        return facts.isEmpty();
    }

    /**
     * The habits the record supports.
     *
     * @param adherence what each discipline booked and how much of it happened, over whole past weeks
     * @param weeklyKm  weekly distances, oldest first — the order the dashboard chart is drawn in
     */
    public static HabitEvidence of(
            Map<SportType, PlannedSessionService.Adherence> adherence, List<Double> weeklyKm) {

        List<String> facts = new ArrayList<>();
        boolean coversAdherence = false;

        for (Map.Entry<SportType, PlannedSessionService.Adherence> entry : adherence.entrySet()) {
            String sport = entry.getKey().name().toLowerCase(Locale.ROOT);
            PlannedSessionService.Adherence record = entry.getValue();
            if (record.planned() < MIN_SESSIONS) {
                continue;
            }
            if (record.missed() * 3 >= record.planned()) {
                facts.add("Of the %d %s sessions booked in the last whole weeks, %d did not happen."
                        .formatted(record.planned(), sport, record.missed()));
                coversAdherence = true;
            } else if (record.missed() == 0) {
                facts.add("Every one of the %d %s sessions booked in the last whole weeks happened."
                        .formatted(record.planned(), sport));
                coversAdherence = true;
            }
        }

        String trend = trendIn(weeklyKm);
        if (trend != null) {
            facts.add(trend);
        }
        return new HabitEvidence(List.copyOf(facts), coversAdherence);
    }

    /**
     * Whether the weekly distances have been going one way for long enough to say so.
     *
     * <p>Every step in the same direction, and a fifth of movement end to end. Both conditions, because
     * either alone is satisfied by noise: four weeks that creep up by a kilometre are monotonic and
     * mean nothing, and a big week at the end of three flat ones is a big week, not a direction.
     *
     * @return the sentence, or null when the weeks show no direction
     */
    private static String trendIn(List<Double> weeklyKm) {
        if (weeklyKm == null || weeklyKm.size() < MIN_WEEKS_FOR_TREND) {
            return null;
        }
        List<Double> recent = weeklyKm.subList(weeklyKm.size() - MIN_WEEKS_FOR_TREND, weeklyKm.size());
        double first = recent.get(0);
        double last = recent.get(recent.size() - 1);
        if (first <= 0 || last <= 0) {
            // A week at zero makes every ratio either infinite or undefined, and a month with a blank
            // week in it is not a month with a direction.
            return null;
        }

        boolean rising = true;
        boolean falling = true;
        for (int i = 1; i < recent.size(); i++) {
            rising &= recent.get(i) > recent.get(i - 1);
            falling &= recent.get(i) < recent.get(i - 1);
        }
        if (rising && last >= first * TREND_RATIO) {
            return "Weekly running distance has risen in each of the last %d weeks."
                    .formatted(MIN_WEEKS_FOR_TREND);
        }
        if (falling && first >= last * TREND_RATIO) {
            return "Weekly running distance has fallen in each of the last %d weeks."
                    .formatted(MIN_WEEKS_FOR_TREND);
        }
        return null;
    }

    /**
     * The same evidence with the facts another part of the record supports added to it.
     *
     * <p>Training was the only half this class could read, and an athlete who weighs in, checks in
     * and logs meals every day still produced nothing at all — reported as <i>"il sistema non crea
     * più note ai automatiche"</i>. The other halves count their own facts, each with its own
     * threshold, in {@link WeightEvidence}, {@link CheckInEvidence} and {@link NutritionEvidence};
     * they arrive here as finished sentences and are handed to the model the same way these are.
     *
     * <p>{@code coversAdherence} is deliberately left where it was. It means one narrow thing — that
     * a line of evidence is about training sessions that did not happen — and it is what
     * {@code NightlyJobs.claimsSkipping} consults before allowing an observation about skipping. A
     * fact about sleep must not buy the right to say somebody skips their runs.
     */
    public HabitEvidence and(List<String> more) {
        if (more == null || more.isEmpty()) {
            return this;
        }
        List<String> together = new ArrayList<>(facts);
        together.addAll(more);
        return new HabitEvidence(List.copyOf(together), coversAdherence);
    }

    /** The facts as the model is given them, one per line. */
    public String asPrompt() {
        return String.join("\n", facts);
    }
}
