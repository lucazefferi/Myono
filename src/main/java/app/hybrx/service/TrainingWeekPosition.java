package app.hybrx.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Locale;

import app.hybrx.dto.AthleteNow;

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
    static void appendTo(StringBuilder text, AthleteNow moment) {
        LocalDate today = moment.today();
        LocalTime now = moment.time();
        TrainingWeek week = TrainingWeek.containing(today);
        int dayOfWeek = TrainingWeek.dayNumber(today);
        int daysLeft = week.daysLeft(today);

        text.append("\nWHERE THE WEEK IS RIGHT NOW - read every weekly target against this:\n")
                .append("- THE WEEK RUNS MONDAY TO SUNDAY. This one started on ")
                .append(week.monday()).append(" and ends on ").append(week.sunday())
                .append(". That is the only week there is: never measure a week as \"the last seven")
                .append(" days\" and never call a stretch that starts on any other day a week.\n")
                .append("- Today is ").append(today.getDayOfWeek().getDisplayName(
                        java.time.format.TextStyle.FULL, Locale.ENGLISH))
                .append(' ').append(today).append(", day ").append(dayOfWeek).append(" of 7, and")
                .append(" the athlete's local time is ")
                .append(now.truncatedTo(java.time.temporal.ChronoUnit.MINUTES)).append(".\n")
                .append("- ").append(daysLeft).append(" day(s) of this week remain, today included.")
                .append(" A weekly target is not due before Sunday night.\n")
                .append(theDays(today, week))
                .append("- SO JUDGE PROGRESS AGAINST THE DAYS GONE, NOT AGAINST THE WHOLE WEEK. One")
                .append(" run of three by Wednesday is on schedule, not behind. Say somebody is")
                .append(" behind only when what is left cannot fit in the days that remain, and say")
                .append(" why in those terms.\n")
                .append("- On Monday and Tuesday an empty week is normal. Do not open with a warning")
                .append(" about a target nobody could have met yet.\n")
                .append("- ").append(weekVerdict(week, today))
                .append("- THE DAY IS NOT OVER EITHER. ").append(dayVerdict(now))
                .append(" A session planned for today that has not happened yet is simply not done")
                .append(" YET: never call it missed, skipped or a failure while the day still has")
                .append(" hours in it.\n");
    }

    /** «05/10»: il giorno e il mese, come la regola dei giorni chiede di scriverli. */
    private static final java.time.format.DateTimeFormatter DAY_MONTH =
            java.time.format.DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT);

    /**
     * I giorni da oggi alla domenica della settimana dopo, ognuno con la sua data, da copiare.
     *
     * <p>Per la regola dei giorni ({@link AthleteLanguage#instructionFor}): un giorno della settimana si
     * scrive con la data accanto. Il prompt dava le date di questa settimana e, solo verso la domenica, il
     * lunedì dopo: «giovedì prossimo» la data doveva calcolarla il modello, e un numero derivato dal modello
     * è un numero sbagliato. Fino alla domenica dopo perché le proposte del coach arrivano lì (una seduta
     * di questa settimana o della prossima). Al più quattordici giorni, una riga, con il nome corto del
     * giorno: questo blocco si paga a ogni messaggio della chat ({@code CoachPromptTest.staysShort}).
     */
    static String theDays(LocalDate today, TrainingWeek week) {
        StringBuilder days = new StringBuilder("- THE DAYS, to copy whenever you name one: ");
        for (LocalDate day = today; !day.isAfter(week.next().sunday()); day = day.plusDays(1)) {
            if (!day.equals(today)) {
                days.append(", ");
            }
            days.append(day.getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH))
                    .append(' ').append(DAY_MONTH.format(day));
            if (day.equals(today)) {
                days.append(" (today)");
            }
        }
        return days.append(".\n").toString();
    }

    /**
     * What the end of the week means for the advice, in a sentence.
     *
     * <p>The other half of Davide's report. Knowing it is Saturday is not enough on its own: the
     * coach also has to know what Saturday <em>implies</em>, which is that this week is all but
     * spent and the useful conversation has moved on to the next one. Left to work that out from the
     * day number, it kept writing plans for a week with a day left in it.
     *
     * <p>Three bands, because three is what changes what to say: the week is still open, the week is
     * closing, or the week is over tonight and the next one is what to talk about. Next week is talked
     * about as what the plan already holds, not as something to plan by hand: that invitation went with
     * the proposed week (09/10, L7).
     */
    private static String weekVerdict(TrainingWeek week, LocalDate today) {
        if (!week.isClosing(today)) {
            return "There is still real week left: talk about the days that remain in it.\n";
        }
        String common = " Say where the week ended up rather than what it is still short of - a week"
                + " missing a few kilometres is a week nearly complete, and describing it that way is"
                + " both honest and what they want to read. Then point them at the week starting"
                + " Monday " + week.next().monday() + " and at what their plan already has in it, from"
                + " their planned sessions (never invented): that is the useful thing to look at now,"
                + " and catching up is not.\n";
        if (week.daysLeft(today) == 1) {
            return "THIS IS THE LAST DAY OF THE WEEK. Whatever is outstanding closes out as it is,"
                    + " so do not set new work for it." + common;
        }
        return "THE WEEK ENDS TOMORROW, so there is no room left to plan into it. Anything not done"
                + " by Sunday night stays undone." + common;
    }

    /**
     * L'ora in cui la giornata di allenamento e' di fatto finita.
     *
     * <p>Una costante e non un 19 scritto due volte: la usa anche la tabella della settimana in
     * {@code DashboardCommentService}, per marcare le sedute di oggi che a quest'ora non si faranno
     * piu'. Le due frasi parlano della stessa ora, e quando la soglia viveva solo qui dentro il
     * prompt diceva "e' tardi" in un blocco e "ancora da venire" nell'altro - alle 22 di domenica.
     */
    static final int EVENING_BEGINS = 19;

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
        if (now.getHour() < EVENING_BEGINS) {
            return "The day is still open: there are hours left in it for whatever is planned.";
        }
        return "It is late in the day, so what has not been trained today probably will not be -"
                + " but say that as a fact about the day, not as a reproach.";
    }
}
