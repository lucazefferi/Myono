package app.myono.dto;

import app.myono.model.SportType;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * «Ecco la tua settimana» (28/12): the week a plan repeats, a row a day and the days of rest with them. It took the place of the
 * months, the legend and the weeks in their carousels: testers asked which weekday does what, and had to read three cards to
 * know it.
 *
 * @param days Monday to Sunday
 */
public record ProposedWeek(List<Day> days) {

    /** No plan, no week. */
    public static final ProposedWeek NONE = new ProposedWeek(List.of());

    public ProposedWeek {
        days = List.copyOf(days);
    }

    /** The sessions of the week, in its order. */
    public List<Session> sessions() {
        return days.stream().flatMap(day -> day.sessions().stream()).toList();
    }

    /** What a weekday has. */
    public List<Session> on(DayOfWeek day) {
        return days.stream().filter(one -> one.on().getDayOfWeek() == day).flatMap(one -> one.sessions().stream()).toList();
    }

    /** Whether a weekday has a session of this sport. */
    public boolean has(DayOfWeek day, SportType sport) {
        return on(day).stream().anyMatch(one -> one.is(sport));
    }

    /** The sessions of a sport; {@link SportType#OTHER} is the one written by hand. */
    public int times(SportType sport) {
        return (int) sessions().stream().filter(one -> one.is(sport)).count();
    }

    /** Whether a sport is there two days in a row, from Sunday to Monday too: the week repeats. */
    public boolean repeatsASport() {
        return Arrays.stream(DayOfWeek.values()).anyMatch(day -> on(day).stream()
                .anyMatch(one -> on(day.plus(1)).stream().anyMatch(next -> Objects.equals(one.sport(), next.sport()))));
    }

    /** Whether some of its gym cards are missing: Myono writes them at the yes, and the page says so. */
    public boolean hasGymWithoutCard() {
        return sessions().stream().anyMatch(one -> one.sport() == SportType.STRENGTH && one.card() == null);
    }

    /** A day of the week, with nothing in it when it is of rest. */
    public record Day(LocalDate on, List<Session> sessions) {

        public Day {
            sessions = List.copyOf(sessions);
        }

        /** «Lun». */
        public String shortName(Locale locale) {
            return named(on.getDayOfWeek(), TextStyle.SHORT, locale);
        }

        /** «Lunedì», for who hears the page. */
        public String name(Locale locale) {
            return named(on.getDayOfWeek(), TextStyle.FULL, locale);
        }

        private static String named(DayOfWeek day, TextStyle style, Locale locale) {
            String name = day.getDisplayName(style, locale).replace(".", "");
            return name.substring(0, 1).toUpperCase(locale) + name.substring(1);
        }
    }

    /**
     * What a day has.
     *
     * @param sport  the discipline, null for a sport the app does not have
     * @param icon   the discipline's icon
     * @param title  «Corsa lunga»; null for a gym session, which is called by its sport
     * @param detail the name of its card («Parte alta»), or whose session it is; null when there is nothing to add
     * @param amount «9 km», «3 × 5′», or null
     * @param minutes how long a gym card of Myono's lasts, or null: without a card the words say how long, and it is another number
     * @param card   the gym card, opened by a tap; null for the other sports, or while it is not written
     * @param blocks the blocks of a run, or of a Hyrox, opened by a tap
     * @param how    what to do, in words, for a session with neither
     * @param hard   whether the plan counts it as a hard one
     * @param tint   its colour in the calendar ({@link SessionTint}), {@link #TEST} for a day that measures something
     */
    public record Session(SportType sport, String icon, String title, String detail, String amount, Integer minutes,
            GymCard card, List<PlanBlocksForm.BlockRow> blocks, String how, boolean hard, String tint) {

        public static final String TEST = "test";

        public Session {
            blocks = blocks == null ? List.of() : List.copyOf(blocks);
        }

        /** A session that does not say what kind it is. */
        public Session(SportType sport, String icon, String title, String detail, String amount, Integer minutes,
                GymCard card, List<PlanBlocksForm.BlockRow> blocks, String how, boolean hard) {
            this(sport, icon, title, detail, amount, minutes, card, blocks, how, hard, SessionTint.of(sport == null ? null : sport.name().toLowerCase(Locale.ROOT), null));
        }

        /** Whether it measures something: a test is not one of the cards that come back. */
        public boolean isTest() {
            return TEST.equals(tint);
        }

        boolean is(SportType one) {
            return sport == one || sport == null && one == SportType.OTHER;
        }

        /** The colour of its icon, {@code data-sport}. */
        public String sportKey() {
            return sport == null ? "other" : sport.name().toLowerCase(Locale.ROOT);
        }

        /** Whether a tap has something to open. */
        public boolean opens() {
            return card != null || !blocks.isEmpty() || how != null && !how.isBlank();
        }
    }
}
