package app.koraei.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Locale;

/**
 * Where the athlete is in their week, and in their day, written for the coach to read.
 *
 * <p>Reported from production twice on one evening, and both are the same missing fact. On a Wednesday,
 * with one of three runs done and another booked for Thursday: <i>"Non sei sulla buona strada... hai
 * completato solo 1 delle 3 sessioni di corsa"</i>. And at 03:53, that the athlete had already skipped
 * today's session - at an hour when they had been asleep.
 *
 * <p>Neither is a reasoning failure. The prompt carried a weekly target and a count of what was done,
 * and nothing that said where in the week or where in the day it stood. So every incomplete target read
 * as a failure, on Monday as much as on Sunday, at four in the morning as much as at ten at night.
 *
 * <p>The arithmetic is done here rather than left to the model, for the same reason "what the week still
 * owes" is: a figure a model has to derive is a figure it gets wrong, and this one decides the tone of
 * the first sentence the athlete reads.
 */
final class TrainingWeekPosition {

    private TrainingWeekPosition() {
    }

    /**
     * Which day of the week it is, and how much of the week is left.
     *
     * <p>Reported from production, on a Wednesday: "Non sei sulla buona strada... hai completato solo 1
     * delle 3 sessioni di corsa". One run of three by Wednesday is not behind - it is Wednesday. The
     * coach was handed a weekly target and a count of what was done and no sense of where in the week
     * it was standing, so it read every incomplete target as a failure, on every day including Monday.
     *
     * <p>The arithmetic is done here rather than left to the model, for the same reason "what the week
     * still owes" is done here: a figure a model has to derive is a figure it gets wrong, and this one
     * decides the tone of the first sentence on the page.
     *
     * <p>Its own class because three surfaces need the same sentence and must not disagree about it: the
     * headline under the readiness ring, the chat, and anything else that comes to judge a week. A rule
     * copied into two prompts is two rules the day one of them is edited.
     */
    static void appendTo(StringBuilder text, LocalDate today, LocalTime now) {
        int dayOfWeek = today.getDayOfWeek().getValue();
        int daysLeft = 8 - dayOfWeek;

        text.append("\nWHERE THE WEEK IS RIGHT NOW - read every weekly target against this:\n")
                .append("- Today is ").append(today.getDayOfWeek().getDisplayName(
                        java.time.format.TextStyle.FULL, Locale.ENGLISH))
                .append(' ').append(today).append(", day ").append(dayOfWeek).append(" of 7, and")
                .append(" the athlete's local time is ")
                .append(now.truncatedTo(java.time.temporal.ChronoUnit.MINUTES)).append(".\n")
                .append("- ").append(daysLeft).append(" day(s) of this week remain, today included.")
                .append(" The week ends on Sunday and a weekly target is not due before then.\n")
                .append("- SO JUDGE PROGRESS AGAINST THE DAYS GONE, NOT AGAINST THE WHOLE WEEK. One")
                .append(" run of three by Wednesday is on schedule, not behind. Say somebody is")
                .append(" behind only when what is left cannot fit in the days that remain, and say")
                .append(" why in those terms.\n")
                .append("- On Monday and Tuesday an empty week is normal. Do not open with a warning")
                .append(" about a target nobody could have met yet.\n")
                .append("- THE DAY IS NOT OVER EITHER. ").append(dayVerdict(now))
                .append(" A session planned for today that has not happened yet is simply not done")
                .append(" YET: never call it missed, skipped or a failure while the day still has")
                .append(" hours in it.\n");
    }

    /**
     * What the hour means for today's training, in a sentence.
     *
     * <p>Reported, at ten to four in the morning: the coach told an athlete they had not done today's
     * session. They had been asleep. The hour was in nobody's hands - the prompt carried the date and
     * not the clock - so "today" read as a finished day at every hour of it.
     *
     * <p>Three bands, because three is what changes the advice: the small hours, when today has barely
     * started; the working day, when it is still open; and the evening, when what has not happened
     * probably will not.
     */
    private static String dayVerdict(LocalTime now) {
        if (now.getHour() < 9) {
            return "It is the very start of the day - most of it has not happened yet, and at this"
                    + " hour the athlete may well have been asleep.";
        }
        if (now.getHour() < 19) {
            return "The day is still open: there are hours left in it for whatever is planned.";
        }
        return "It is late in the day, so what has not been trained today probably will not be -"
                + " but say that as a fact about the day, not as a reproach.";
    }
}
