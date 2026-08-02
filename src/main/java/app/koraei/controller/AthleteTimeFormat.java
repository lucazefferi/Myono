package app.koraei.controller;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Formats an instant as a clock time where the athlete is.
 *
 * <p>Every timestamp in this application is an {@code Instant}, and a bare instant has no time of
 * day — it needs a place before "23:36" means anything. Thymeleaf's {@code #temporals.format}
 * supplies one, and the one it supplies is {@code ZoneId.systemDefault()}: UTC in a container. So
 * a run finished at 23:36 in Rome was printed as 21:36 on every page at once — the chat, the
 * history, the meal log, the last session. Two hours behind, all summer.
 *
 * <p>Attaching the zone in the template does not fix it. Thymeleaf's formatter re-zones whatever it
 * is handed: give it a {@code ZonedDateTime} and it calls {@code withZoneSameInstant} with its own
 * default and prints UTC anyway. There is no argument for a zone, and the dialect that could carry
 * one is a singleton shared by every request, while the zone is per-athlete. So the formatting has
 * to happen somewhere that knows both, and this is that place.
 *
 * <p>One instance per request, put in the model by {@link ThemeAdvice}, holding the zone
 * {@code AthleteClock} already knows. The pattern stays in the template, where it was and where it
 * is readable: {@code ${when.format(row.startTime(), 'dd/MM/yyyy HH:mm')}}.
 *
 * <p>{@link Locale#ROOT} on purpose. Every caller passes a numeric pattern, so there is nothing to
 * translate, and a month name is the one thing that must not be formatted with a locale nobody
 * chose. A template that wants "3 agosto" should format a {@code LocalDate} through the ordinary
 * message machinery instead.
 */
public final class AthleteTimeFormat {

    private final ZoneId zone;

    AthleteTimeFormat(ZoneId zone) {
        this.zone = zone;
    }

    /**
     * @param moment  the instant to print, or null when there is nothing to print
     * @param pattern a {@link DateTimeFormatter} pattern, from the template
     * @return the formatted time, or an empty string for a null instant
     */
    public String format(Instant moment, String pattern) {
        if (moment == null) {
            return "";
        }
        return DateTimeFormatter.ofPattern(pattern, Locale.ROOT)
                .withZone(zone)
                .format(moment);
    }

    /** The zone being used, so a template or a test can say which one it was. */
    public ZoneId zone() {
        return zone;
    }
}
