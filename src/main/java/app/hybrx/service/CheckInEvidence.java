package app.hybrx.service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import app.hybrx.model.DailyCheckIn;
import app.hybrx.model.SorenessArea;

/**
 * What the daily check-up supports saying about an athlete, before a word of it is written.
 *
 * <p>The lifestyle and injury half of the same gap {@link WeightEvidence} opens with. The twenty
 * seconds an athlete spends every evening rating sleep, fatigue, soreness, stress and motivation
 * were read by the dashboard and by nothing else: no observation could ever be written from them,
 * so a coach that is supposed to be an assistant on <i>"alimentazione allenamento infortuni e stile
 * di vita"</i> knew about one of the four.
 *
 * <p><b>The soreness areas are the point.</b> A body part ticked on a third of the evenings for a
 * month is the closest thing this application has to an injury it noticed by itself, rather than
 * one the athlete had to write down. It is still not a diagnosis and the sentence must not read
 * like one: what is established here is that they reported it that often, which is a fact about
 * what they said, not about their calf.
 *
 * <p>Deliberately conservative, like every other collector here. A rating is a mood as much as a
 * measurement, so nothing is said below {@value #MIN_CHECK_INS} check-ins in the window, and a
 * level has to hold across two thirds of them.
 */
final class CheckInEvidence {

    /**
     * Check-ins needed in the window before any of them mean anything.
     *
     * <p>Ten over four weeks. Below that, "rated their sleep poorly on most days" is four bad
     * nights, and four bad nights is a week, not a person.
     */
    static final int MIN_CHECK_INS = 10;

    /** A rating at or below this is the bad end of the five-point scale. */
    private static final int LOW = 2;

    /** A rating at or above this is the heavy end. */
    private static final int HIGH = 4;

    /**
     * How many check-ins a body part has to appear on before it is a recurrence.
     *
     * <p>A third of them, and never fewer than four evenings. Soreness after a hard session is
     * training working; the same calf on a third of the month is something else, and it is the
     * something else that is worth a coach remembering.
     */
    private static final int RECURRING_AT_LEAST = 4;

    /**
     * Facts at most, so the model is choosing between sentences rather than reading a report.
     *
     * <p>Three. An athlete having a bad month can trip every threshold here at once, and handing
     * the model six lines about how tired and sore and unmotivated they are invites it to write the
     * summary of a bad month - which is a paragraph, not a habit, and reads as a verdict.
     */
    private static final int MAX_FACTS = 3;

    private CheckInEvidence() {
    }

    /**
     * The facts the check-ins support, in plain sentences, most specific first.
     *
     * @param days every check-in in the window, in any order
     */
    static List<HabitFact> of(List<DailyCheckIn> days) {
        if (days == null || days.size() < MIN_CHECK_INS) {
            return List.of();
        }
        int total = days.size();

        Map<SorenessArea, Integer> sore = new EnumMap<>(SorenessArea.class);
        int poorSleep = 0;
        int lowMotivation = 0;
        int highStress = 0;
        int highFatigue = 0;
        for (DailyCheckIn day : days) {
            for (SorenessArea area : SorenessArea.fromMask(day.getSorenessAreasMask())) {
                sore.merge(area, 1, Integer::sum);
            }
            poorSleep += day.getSleepQuality() <= LOW ? 1 : 0;
            lowMotivation += day.getMotivationLevel() <= LOW ? 1 : 0;
            highStress += day.getStressLevel() >= HIGH ? 1 : 0;
            highFatigue += day.getFatigueLevel() >= HIGH ? 1 : 0;
        }

        List<HabitFact> facts = new ArrayList<>();
        // The body part first: it is the one thing here the athlete cannot see for themselves by
        // scrolling their own check-ins, and the one an insight changes what the coach prescribes.
        Map.Entry<SorenessArea, Integer> worst = sore.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .orElse(null);
        if (worst != null && worst.getValue() >= RECURRING_AT_LEAST
                && worst.getValue() * 3 >= total) {
            SorenessArea area = worst.getKey();
            facts.add(HabitFact.about("checkin.sore." + area.name().toLowerCase(Locale.ROOT),
                    "habit.checkin.sore", area)
                    .withDetail("habit.detail.checkin", worst.getValue(), total));
        }
        add(facts, poorSleep, total, "checkin.sleep.poor", "habit.checkin.sleep");
        add(facts, lowMotivation, total, "checkin.motivation.low", "habit.checkin.motivation");
        add(facts, highStress, total, "checkin.stress.high", "habit.checkin.stress");
        add(facts, highFatigue, total, "checkin.fatigue.high", "habit.checkin.fatigue");
        return List.copyOf(facts.size() > MAX_FACTS ? facts.subList(0, MAX_FACTS) : facts);
    }

    /** One rating's fact, when it held on two thirds of the check-ins and there is room. */
    private static void add(List<HabitFact> facts, int count, int total, String key, String sentence) {
        if (facts.size() >= MAX_FACTS || count * 3 < total * 2) {
            return;
        }
        facts.add(HabitFact.of(key, sentence).withDetail("habit.detail.checkin", count, total));
    }
}
