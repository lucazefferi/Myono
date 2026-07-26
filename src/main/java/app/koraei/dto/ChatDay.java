package app.koraei.dto;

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
        List<ChatMessageView> bucket = null;

        for (ChatMessageView message : messages) {
            LocalDate day = LocalDate.ofInstant(message.createdAt(), ZONE);
            if (!day.equals(current)) {
                current = day;
                bucket = new ArrayList<>();
                days.add(new ChatDay(day, bucket));
            }
            bucket.add(message);
        }
        return days;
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
