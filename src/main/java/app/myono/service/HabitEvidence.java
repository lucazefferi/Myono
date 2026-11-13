package app.myono.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import app.myono.model.SportType;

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
 * <p>So the judgement moved out of the model, and on 03/10 the writing did too (Luca: <i>«le note
 * devono diventare delle abitudini che il coach ha capito da te, una derivata calcolata dai dati
 * strutturati»</i>). This class reads the record and returns the habits it can support as
 * {@link HabitFact}s, each with a stable key; {@link HabitSentences} writes them in the athlete's
 * language, and the night keeps one row per key and drops the ones the record no longer supports.
 * When there is nothing to say — the common case, and the whole point — it returns nothing, and the
 * coach stays quiet. That is the state most athletes should be in most weeks.
 *
 * <p>Deliberately conservative on both sides. A habit needs enough sessions behind it to be a habit
 * rather than a fortnight, and the fault being fixed here is a coach that overclaimed, so where the
 * thresholds are arguable they are set high.
 */
public record HabitEvidence(List<HabitFact> facts) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public HabitEvidence {
        facts = facts == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(facts));
    }

    /**
     * Quante settimane intere guarda il conto delle sedute fatte e saltate, e quanti giorni (× 7) i
     * check-up e i pasti: la finestra con cui la notte conta, e quella che la riga dei numeri nomina
     * («ultime 4 settimane»). Un posto solo, da quando i numeri entrano nel dettaglio (03/10).
     */
    public static final int WEEKS = 4;

    /**
     * Sessions that must have been booked in a discipline before its record says anything.
     *
     * <p>Six over four weeks is roughly one and a half a week. Below that, "missed two of three" is a
     * fortnight with a cold in it, and writing it into a memory that is read for months is exactly the
     * overclaiming this class exists to stop.
     */
    private static final int MIN_SESSIONS = 6;

    /**
     * Quante sedute spostate fanno «sposta spesso» (Luca, 22/10: <i>«se sposta spesso delle sedute»</i>): almeno tre,
     * e almeno tre su dieci di quelle in agenda. Tre perche' una o due in un mese sono un imprevisto; il trenta per cento
     * perche' tre su venti sono un atleta che si organizza. Proposte da Claude, da correggere (DECISIONI 2026-10-22 (2)).
     */
    static final int MIN_MOVED = 3;

    /** Il trenta per cento, scritto come decimi: {@code moved * 10 >= planned * MOVED_TENTHS}. */
    static final int MOVED_TENTHS = 3;

    /** Weeks of training needed before the volume of them is called a direction. */
    private static final int MIN_WEEKS_FOR_TREND = 4;

    /** How much the volume has to move across those weeks to be a trend and not a wobble. */
    private static final double TREND_RATIO = 1.2;

    /** Nothing the record supports, so nothing to say. */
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

        List<HabitFact> facts = new ArrayList<>();
        for (Map.Entry<SportType, PlannedSessionService.Adherence> entry : adherence.entrySet()) {
            SportType sport = entry.getKey();
            String discipline = sport.name().toLowerCase(Locale.ROOT);
            PlannedSessionService.Adherence record = entry.getValue();
            if (record.planned() < MIN_SESSIONS) {
                continue;
            }
            if (record.missed() * 3 >= record.planned()) {
                facts.add(HabitFact.about("adherence." + discipline + ".missed",
                        "habit.adherence.missed", sport)
                        .withDetail("habit.detail.adherence.missed", record.missed(), record.planned(), WEEKS));
            } else if (record.missed() == 0) {
                facts.add(HabitFact.about("adherence." + discipline + ".all",
                        "habit.adherence.all", sport)
                        .withDetail("habit.detail.adherence.all", record.planned(), WEEKS));
            }
            // Accanto a fatte e saltate, non al loro posto: una seduta spostata e poi fatta e' fatta, ma dice che la
            // settimana scritta non era quella vera - e chi la riscrive (il coach, WeekHabits) lo deve sapere.
            if (record.moved() >= MIN_MOVED && record.moved() * 10 >= record.planned() * MOVED_TENTHS) {
                facts.add(HabitFact.about("adherence." + discipline + ".moved",
                        "habit.adherence.moved", sport)
                        .withDetail("habit.detail.adherence.moved", record.moved(), record.planned(), WEEKS));
            }
        }

        HabitFact trend = trendIn(weeklyKm);
        if (trend != null) {
            facts.add(trend);
        }
        return new HabitEvidence(List.copyOf(facts));
    }

    /**
     * Whether the weekly distances have been going one way for long enough to say so.
     *
     * <p>Every step in the same direction, and a fifth of movement end to end. Both conditions, because
     * either alone is satisfied by noise: four weeks that creep up by a kilometre are monotonic and
     * mean nothing, and a big week at the end of three flat ones is a big week, not a direction.
     *
     * @return the fact, or null when the weeks show no direction
     */
    private static HabitFact trendIn(List<Double> weeklyKm) {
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
            return HabitFact.of("volume.running.rising", "habit.volume.rising")
                    .withDetail("habit.detail.volume", Math.round(first), Math.round(last), MIN_WEEKS_FOR_TREND);
        }
        if (falling && first >= last * TREND_RATIO) {
            return HabitFact.of("volume.running.falling", "habit.volume.falling")
                    .withDetail("habit.detail.volume", Math.round(first), Math.round(last), MIN_WEEKS_FOR_TREND);
        }
        return null;
    }

    /**
     * The same evidence with the facts another part of the record supports added to it.
     *
     * <p>Training was the only half this class could read, and an athlete who weighs in, checks in
     * and logs meals every day still produced nothing at all — reported as <i>"il sistema non crea
     * più note ai automatiche"</i>. The other halves count their own facts, each with its own
     * threshold, in {@link WeightEvidence}, {@link CheckInEvidence}, {@link NutritionEvidence} and
     * {@link TrainingAfterEffects}; they arrive here as facts with their key, like these.
     */
    public HabitEvidence and(List<HabitFact> more) {
        if (more == null || more.isEmpty()) {
            return this;
        }
        List<HabitFact> together = new ArrayList<>(facts);
        together.addAll(more);
        return new HabitEvidence(List.copyOf(together));
    }
}
