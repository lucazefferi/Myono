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
 * @param date     the calendar day these messages belong to
 * @param messages the messages of that day, oldest first
 */
public record ChatDay(LocalDate date, List<ChatMessageView> messages) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public ChatDay {
        messages = messages == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(messages));
    }

    /**
     * The zone the day boundary is drawn in.
     *
     * <p>A single zone, not the athlete's: the product is Italian-first and the alternative is
     * asking every athlete for a time zone in order to label a chat separator. If the app ever ships
     * beyond one zone this is the line to change, and the comment is here so it is findable.
     */
    private static final ZoneId ZONE = ZoneId.of("Europe/Rome");

    /**
     * Splits a thread into consecutive days.
     *
     * <p>Assumes the input is in chronological order, which is what {@code messagesOf} returns. It
     * walks once and starts a new group whenever the date changes — no sorting, no map, and the
     * output keeps the order the athlete reads in.
     */
    public static List<ChatDay> group(List<ChatMessageView> messages) {
        List<ChatDay> days = new ArrayList<>();
        LocalDate current = null;
        List<ChatMessageView> bucket = new ArrayList<>();

        // The day is made when it is complete: the record keeps a copy of its list, so a list filled after it was made
        // would be a day without messages (13/11).
        for (ChatMessageView message : messages) {
            LocalDate day = LocalDate.ofInstant(message.createdAt(), ZONE);
            if (!day.equals(current)) {
                if (current != null) {
                    days.add(new ChatDay(current, bucket));
                }
                current = day;
                bucket = new ArrayList<>();
            }
            bucket.add(message);
        }
        if (current != null) {
            days.add(new ChatDay(current, bucket));
        }
        return days;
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
        return date.equals(LocalDate.now(ZONE));
    }

    /** True when these messages are from yesterday. */
    public boolean isYesterday() {
        return date.equals(LocalDate.now(ZONE).minusDays(1));
    }
}
