package app.myono.dto;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * One of the weeks of a plan that is not written yet, whole (01/01): «Il tuo piano» shows every week and not only the one that
 * repeats (Davide: <i>«Non posso vedere le settimane successive»</i>).
 *
 * @param lighter a deload week
 * @param minutes about how long it trains, for the height of its bar
 */
public record PlanWeek(int number, int total, boolean lighter, int minutes, ProposedWeek week) {

    public LocalDate monday() {
        return week.days().get(0).on();
    }

    /** «4-10 gennaio», or «28 dicembre - 3 gennaio» across two months. */
    public String dates(Locale locale) {
        LocalDate from = monday();
        LocalDate to = from.plusDays(6);
        DateTimeFormatter whole = DateTimeFormatter.ofPattern("d MMMM", locale);
        return from.getMonth() == to.getMonth() ? from.getDayOfMonth() + "-" + whole.format(to)
                : DateTimeFormatter.ofPattern("d MMM", locale).format(from) + " - " + DateTimeFormatter.ofPattern("d MMM", locale).format(to);
    }

    public List<ProposedWeek.Session> sessions() {
        return week.sessions();
    }
}
