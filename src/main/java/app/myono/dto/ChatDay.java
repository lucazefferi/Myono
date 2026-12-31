package app.myono.dto;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * One day's worth of chat messages, so the thread can be broken up by date.
 *
 * <p>The grouping is done here rather than in the template on purpose: deciding where a day ends
 * needs a time zone and a comparison with today, and a view that starts doing date arithmetic is a
 * view that will get it wrong. The template places the label and the messages, nothing more.
 *
 * @param date     the calendar day these messages belong to, in the athlete's zone
 * @param messages the messages of that day, oldest first
 * @param today    the athlete's today when the thread was grouped, which «Oggi» and «Ieri» are said against
 */
public record ChatDay(LocalDate date, List<ChatMessageView> messages, LocalDate today) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public ChatDay {
        messages = messages == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(messages));
    }

    /**
     * Splits a thread into consecutive days, in the athlete's zone ({@code AthleteClock.zoneOf}).
     *
     * <p>Assumes the input is in chronological order, which is what {@code messagesOf} returns. It
     * walks once and starts a new group whenever the date changes — no sorting, no map, and the
     * output keeps the order the athlete reads in.
     *
     * <p>The zone is the athlete's since 22/11 (Luca, thinking of athletes abroad): it was Rome for everyone, and an
     * athlete in New York writing at eight in the evening read the message under the next day, because in Rome it was
     * two in the morning. The same zone the rest of the app dates their day in.
     */
    public static List<ChatDay> group(List<ChatMessageView> messages, ZoneId zone) {
        LocalDate today = LocalDate.now(zone);
        List<ChatDay> days = new ArrayList<>();
        LocalDate current = null;
        List<ChatMessageView> bucket = new ArrayList<>();

        // The day is made when it is complete: the record keeps a copy of its list, so a list filled after it was made
        // would be a day without messages (13/11).
        for (ChatMessageView message : messages) {
            LocalDate day = LocalDate.ofInstant(message.createdAt(), zone);
            if (!day.equals(current)) {
                if (current != null) {
                    days.add(new ChatDay(current, bucket, today));
                }
                current = day;
                bucket = new ArrayList<>();
            }
            bucket.add(message);
        }
        if (current != null) {
            days.add(new ChatDay(current, bucket, today));
        }
        return days;
    }

    /** The same days, with the one of {@code at} among them even if nobody wrote on it: a notice needs a day to stand in. */
    public static List<ChatDay> withDayOf(List<ChatDay> days, java.time.Instant at, ZoneId zone) {
        LocalDate day = LocalDate.ofInstant(at, zone);
        if (days.stream().anyMatch(one -> one.date().equals(day))) {
            return days;
        }
        List<ChatDay> all = new ArrayList<>(days);
        all.add(new ChatDay(day, List.of(), LocalDate.now(zone)));
        all.sort(java.util.Comparator.comparing(ChatDay::date));
        return all;
    }

    /**
     * L'ultimo messaggio della giornata di oggi - il buongiorno, la buonanotte o la risposta al check-up -, o null (10/11). La
     * chat lo richiama con una pastiglia in cima: ogni messaggio nuovo lo spinge in su, e si perdeva (Luca: «con chat corta
     * ogni nuovo messaggio lo manda indietro e si perdono anche io non li avevo visti»).
     */
    public static ChatMessageView lastOfToday(List<ChatDay> days) {
        if (days == null || days.isEmpty() || !days.get(days.size() - 1).isToday()) {
            return null;
        }
        ChatMessageView last = null;
        for (ChatMessageView message : days.get(days.size() - 1).messages()) {
            if (message.fromCoach() && message.ofTheDay() != null) {
                last = message;
            }
        }
        return last;
    }

    /** True when these messages are from today, which the separator says in words. */
    public boolean isToday() {
        return date.equals(today);
    }

    /** True when these messages are from yesterday. */
    public boolean isYesterday() {
        return date.equals(today.minusDays(1));
    }
}
