package app.hybrx.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * One set as the builder shows it.
 *
 * <p>No {@code completed} here: since V12 a template carries no notion of having been done, only of
 * being planned. That belongs to a {@code WorkoutSetLogView}, made when the athlete executes it.
 *
 * @param reps     text, not a number: "8-10", "max", "30s per side" are all real
 * @param weightKg null when bodyweight, or when the athlete has not decided yet
 */
public record PlanSetView(UUID id, short position, String reps, BigDecimal weightKg, Short restSeconds) {

    /** "8 × 10 kg" — or whichever half of it exists. */
    public String describe() {
        return SetDescription.of(reps, weightKg);
    }

    /**
     * A set nobody has written anything into yet.
     *
     * <p>The builder shows these as their own fields rather than as a line to read, because there is
     * nothing to read: a row saying <i>"1  90s"</i> and nothing else is what a schedule looks like
     * when three serie are opened at once, and it was reported exactly that way — <i>"ti sembra una
     * cosa sensata?"</i>. A virgin row is a row to fill in, so it arrives already open.
     *
     * <p>Rest counts. It is filled in from the textbook when the schedule is saved, so a set that
     * only has a rest has still had nothing said about it by the athlete.
     */
    public boolean isVirgin() {
        return reps == null && weightKg == null && restSeconds == null;
    }
}
