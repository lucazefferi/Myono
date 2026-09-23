package app.hybrx.controller;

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
 * <p><b>In the athlete's language.</b> It used {@link Locale#ROOT}, on the argument that patterns
 * here are numeric and a month name must not come out in a locale nobody chose - and two templates
 * asked for names anyway ({@code 'd MMM'} on the home, {@code 'EEE dd/MM HH:mm'} on a run), so an
 * Italian page said «23 Sep» and «Tue» (scan S-067). The locale nobody chose was ROOT itself. Now
 * the request's locale comes in with the zone, from the same place that picks the message bundle,
 * so a month name is in the language of the words around it; numeric patterns print the same in
 * every locale.
 */
public final class AthleteTimeFormat {

    private final ZoneId zone;
    private final Locale locale;

    AthleteTimeFormat(ZoneId zone, Locale locale) {
        this.zone = zone;
        this.locale = locale == null ? Locale.ITALIAN : locale;
    }

    /** For a template rendered with no request around it: Italian, the application's own default. */
    AthleteTimeFormat(ZoneId zone) {
        this(zone, Locale.ITALIAN);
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
        return DateTimeFormatter.ofPattern(pattern, locale)
                .withZone(zone)
                .format(moment);
    }

    /**
     * Whether that instant falls on the given day, where the athlete is.
     *
     * <p>Here for the same reason as {@link #format}: an {@code Instant} has no day until somewhere
     * supplies one, and the somewhere Thymeleaf would supply is the container's UTC. The card's
     * status dot asks exactly this question — was this read today — and asking it in the template
     * would have meant comparing two formatted strings, which is a comparison that works until the
     * day somebody changes one of the two patterns.
     *
     * @param moment the instant to place, or null when there is nothing to place
     * @param day    the athlete's own day, as the model already carries it
     */
    public boolean isOn(Instant moment, java.time.LocalDate day) {
        return moment != null && day != null && moment.atZone(zone).toLocalDate().equals(day);
    }

    /**
     * The value an {@code <input type="datetime-local">} expects: {@code 2026-08-07T18:30}.
     *
     * <p>Its own method rather than a pattern passed in from the template, because the pattern
     * needs a literal {@code T} between the date and the time, and quoting that inside a Thymeleaf
     * expression is the kind of line nobody can read or safely change. The format is fixed by the
     * HTML specification, not by us, so there is nothing to parameterise.
     *
     * <p>In the athlete's zone, like everything else this class prints: the control shows a wall
     * clock, and the wall clock that means anything is theirs.
     */
    public String forDateTimeInput(Instant moment) {
        if (moment == null) {
            return "";
        }
        return DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm", Locale.ROOT)
                .withZone(zone)
                .format(moment);
    }

    /**
     * Formats a date that is already a date, in the language the page is being read in.
     *
     * <p>The one place a locale belongs, and the exception the note above anticipated. A
     * {@code LocalDate} needs no zone — it is not an instant, it is a day somebody already decided
     * — so the hazard that made {@link Locale#ROOT} the right answer for instants does not apply.
     * What these patterns do contain is a weekday name, and a weekday is the whole reason the caller
     * is asking: a seven-row history reading "Mon Tue Wed" to somebody using the application in
     * Italian is worse than no history, because it looks like a page half translated.
     *
     * <p>The locale is the one Spring resolved for this request, so it follows the athlete's own
     * choice rather than the server's default — which in a container is the language of nobody.
     *
     * @param day     the date to print, or null when there is nothing to print
     * @param pattern a {@link DateTimeFormatter} pattern, from the template
     */
    public String formatDate(java.time.LocalDate day, String pattern) {
        if (day == null) {
            return "";
        }
        return DateTimeFormatter.ofPattern(pattern,
                        org.springframework.context.i18n.LocaleContextHolder.getLocale())
                .format(day);
    }

    /**
     * Un istante con dentro il nome del giorno, nella lingua in cui la pagina viene letta.
     *
     * <p>Serve un metodo suo e non {@link #format} con un pattern che contenga {@code EEE}, perché
     * quello formatta con {@link Locale#ROOT} — scelta giusta per i pattern numerici, che sono tutti
     * gli altri, e sbagliata qui: <i>"i giorni devono essere in italiano se sto in lingua italiana,
     * inglese se sto in lingua inglese"</i>. «SUN 20/09» su una pagina in italiano è una pagina
     * tradotta a metà.
     *
     * <p>Il giorno però va deciso <b>nel fuso dell'atleta</b> prima di essere nominato, e questa è la
     * ragione per cui non basta {@link #formatDate}: un allenamento delle 00:30 a Roma è il 20 lì e
     * il 19 a Londra, quindi zona e lingua servono tutte e due — la prima per sapere che giorno è,
     * la seconda per come si chiama.
     *
     * @param moment  l'istante da stampare, o null quando non c'è niente da stampare
     * @param pattern un pattern di {@link DateTimeFormatter}, dal template
     */
    public String formatInLanguage(Instant moment, String pattern) {
        if (moment == null) {
            return "";
        }
        return DateTimeFormatter.ofPattern(pattern,
                        org.springframework.context.i18n.LocaleContextHolder.getLocale())
                .withZone(zone)
                .format(moment);
    }

    /** The zone being used, so a template or a test can say which one it was. */
    public ZoneId zone() {
        return zone;
    }
}
