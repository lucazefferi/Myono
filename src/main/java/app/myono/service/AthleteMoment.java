package app.myono.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

import app.myono.dto.AthleteNow;

/**
 * When it is for this athlete, and when everything else happened relative to that.
 *
 * <p>Every prompt in this application had the same two holes, and both produced the same complaint:
 * <i>"i consigli non sono aggiornati, alcuni parlano di ieri come fosse oggi"</i>. A card written at
 * 09:05 on the 1st asked how the calves felt "after today's session" — the session had been at 17:14
 * the evening before.
 *
 * <p><b>The first hole was the timestamps.</b> Sessions were handed over as raw instants —
 * {@code 2026-08-31T15:14:00Z} — so before the model could say anything about when, it had to
 * convert a UTC instant into the athlete's zone and then subtract it from a date printed somewhere
 * else in the prompt. That is two derivations, and this codebase already knows what happens to a
 * figure a model has to derive: it gets it wrong. The chat prompt did the conversion itself and did
 * it to {@code ZoneOffset.UTC}, which dates a session started at half past midnight in Italy to the
 * day before.
 *
 * <p><b>The second was that "now" was not stated first.</b> The local date and time were in the
 * prompt, in the middle of the block about where the week stands, twenty lines down. A model reads
 * what it is given in order, and the anchor for every "today" in the text was arriving after most of
 * the text.
 *
 * <p>So both are done here, once, for every prompt that needs them. Not because the arithmetic is
 * hard but because it must come out identical everywhere: the headline under the ring, the chat, the
 * nutrition card and the weight page are one coach, and a coach who thinks it is a different day on
 * two cards is worse than one who says nothing on either.
 */
final class AthleteMoment {

    /** "2026-08-31 17:14", which is how a person reads a time. */
    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT);

    private AthleteMoment() {
    }

    /**
     * The block that opens a prompt: what day it is where the athlete is, and which part of it.
     *
     * <p>First, before the athlete's own figures and long before the section's. Everything after it
     * that says "today", "yesterday" or "N days ago" is measured from here, and it says so — the
     * alternative is a model that re-derives the day from whichever date it read last.
     *
     * <p>Without the minute, since 02/10: the opening of a prompt is what the provider can reuse from a
     * request a few minutes earlier, and a minute here made every request start differently. The exact
     * time is in {@link TrainingWeekPosition}, after the blocks the cards share.
     */
    static void appendNow(StringBuilder text, AthleteNow moment) {
        appendNow(text, moment, true);
    }

    /**
     * Lo stesso, con o senza {@link #HOLDS_FOR_THE_DAY}: senza per il riquadro del cibo (revisione del 27/11), che si
     * riscrive al giorno nuovo e con il suo bottone, e la cui domanda è proprio dell'ora («come sto andando finora?» alle
     * quattro del pomeriggio).
     */
    static void appendNow(StringBuilder text, AthleteNow moment, boolean holdsForTheDay) {
        text.append("RIGHT NOW, WHERE THE ATHLETE IS\n")
                .append("- It is ").append(moment.today().getDayOfWeek()
                        .getDisplayName(TextStyle.FULL, Locale.ENGLISH))
                .append(' ').append(moment.today())
                .append(", local time (").append(moment.zone().getId()).append(").")
                // Il giorno e la parte del giorno, non il minuto (02/10): questo blocco apre il prompt, e un
                // minuto in cima cambiava l'inizio di ogni richiesta, quindi il fornitore non poteva riusare
                // niente di quello che segue - l'atleta, gli obiettivi, le note - fra le cinque carte della
                // home. L'ora esatta la dice il blocco della settimana (TrainingWeekPosition), piu' sotto.
                .append(" The exact time is given further down, where the week is.\n")
                .append("- EVERY date and time below is already in this local time, and every one")
                .append(" that is not today is marked with how long ago it was. Take those markings")
                .append(" as given: do not convert a time zone, do not work out a day from a date,")
                .append(" and never describe something marked YESTERDAY or older as having happened")
                .append(" today.\n")
                .append("- ").append(partOfDay(moment.time())).append('\n');
        if (holdsForTheDay) {
            text.append("- ").append(HOLDS_FOR_THE_DAY).append('\n');
        }
    }

    /**
     * Che il commento resta sullo schermo per il resto del giorno (27/11). Fino ad allora l'impronta dei riquadri portava la
     * fascia del giorno e un commento si riscriveva a ogni fascia, tre volte al giorno; ora si riscrive al giorno nuovo e
     * quando cambia un fatto, quindi un commento scritto alle otto si legge anche alle nove di sera, e non deve dire
     * «stamattina» o «fra poco». Nell'impronta del prompt ({@code DashboardCommentService.PROMPT_FINGERPRINT}).
     */
    static final String HOLDS_FOR_THE_DAY = "What you write stays on screen for the rest of today, until a fact"
            + " changes: it must still read true at any later hour of today. Do not tie it to the hour of writing"
            + " (no \"this morning\", \"in a moment\", \"later\", \"tonight\" for something that may already have"
            + " happened): name the day and the session instead.";

    /**
     * Solo come si leggono le date, senza ripetere che giorno e' oggi.
     *
     * <p>Per i prompt che il giorno e l'ora li dicono gia' - la chat apre con
     * {@link TrainingWeekPosition}, che e' la stessa frase - e a cui serve soltanto la chiave dei
     * contrassegni. Il blocco intero li' sarebbe tre righe di ripetizione su un prompt pagato a ogni
     * messaggio, e un prompt che dice due volte la stessa cosa e' anche un prompt che puo' dirla in
     * due modi il giorno in cui una delle due viene modificata.
     *
     * <p>Due righe e non sei, per la stessa ragione: {@code CoachPromptTest.staysShort} tiene questo
     * blocco sotto i duemila caratteri, ed e' un tetto giusto - si paga a ogni messaggio.
     */
    static void appendDateKey(StringBuilder text) {
        text.append("\nDATES BELOW: the athlete's local time, marked (TODAY), (YESTERDAY, 1 day")
                .append(" ago) or (N days ago). Trust the mark - never speak of anything but TODAY")
                .append(" as just done.\n");
    }

    /**
     * One moment, written so it cannot be misread: local date, local time, and how long ago.
     *
     * <p>The marker is the point. "2026-08-31 17:14" still needs subtracting from today; "(YESTERDAY,
     * 1 day ago)" does not.
     */
    static String stamp(Instant when, ZoneId zone, LocalDate today) {
        return STAMP.format(when.atZone(zone)) + " " + marker(when, zone, today);
    }

    /** How long ago, in the words the prompt tells the model to trust. */
    static String marker(Instant when, ZoneId zone, LocalDate today) {
        return marker(when.atZone(zone).toLocalDate(), today);
    }

    static String marker(LocalDate when, LocalDate today) {
        long days = ChronoUnit.DAYS.between(when, today);
        if (days == 0) {
            return "(TODAY)";
        }
        if (days == 1) {
            return "(YESTERDAY, 1 day ago)";
        }
        if (days > 1) {
            return "(" + days + " days ago)";
        }
        return days == -1 ? "(TOMORROW)" : "(in " + (-days) + " days)";
    }

    /**
     * Morning, afternoon or evening, said in what it means for advice rather than as a label.
     *
     * <p>The hour is what makes the same figures mean different things: "eaten nothing yet" at 08:00
     * is a day ahead to plan and at 21:00 is a day that went wrong, and a card that cannot tell them
     * apart writes the wrong one half the time.
     */
    static String partOfDay(LocalTime now) {
        int hour = now.getHour();
        if (hour < 12) {
            return "It is the morning: most of the day is still ahead, so advise the day rather than"
                    + " judging it.";
        }
        if (hour < 18) {
            return "It is the afternoon: part of the day has happened and part has not.";
        }
        return "It is the evening: the day is nearly over, so advise what is left of it and what the"
                + " next day should look like.";
    }
}
