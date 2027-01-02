package app.myono.controller;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import app.myono.dto.GymCard;
import app.myono.dto.PlanWeek;
import app.myono.dto.ProposedWeek;
import app.myono.model.PlanReason;
import app.myono.model.SportType;
import app.myono.service.Durations;
import app.myono.service.PlanProposals;

/**
 * «Il tuo piano» (01/01): every week with its bar, the months, the gym cards, and why the plan is so. Until then the proposal was
 * one week, and the others were a list behind a fold (Davide: <i>«Non posso vedere le settimane successive, metti anche un
 * collegamento a calendario mensile»</i>, <i>«Ci vuole anche una spiegazione in alto»</i>).
 */
@Component
public class PlanPage {

    /** The lowest bar, so that a light week is a bar too. */
    private static final int LOWEST = 40;

    private final GymCarousel gym;

    PlanPage(GymCarousel gym) {
        this.gym = gym;
    }

    /** @param height per cent of the strip, in the steps of the {@code line-N} classes: a style attribute is blocked by the CSP */
    public record Bar(PlanWeek week, int height) {
    }

    /** @param sessions what the day has: none outside the plan, and on a day of rest */
    public record Cell(LocalDate day, List<ProposedWeek.Session> sessions) {
        public Cell {
            sessions = List.copyOf(sessions);
        }
    }

    /** @param blanks the empty cells before the first, to start on a Monday */
    public record Month(YearMonth month, int firstWeek, int lastWeek, int blanks, List<Cell> days) {
        public Month {
            days = List.copyOf(days);
        }

        /** «Gennaio 2027». */
        public String name(Locale locale) {
            return StringUtils.capitalize(DateTimeFormatter.ofPattern("MMMM yyyy", locale).format(month));
        }
    }

    /** One reason of «Perché questo piano»: its sign, its colour, and the sentence with what it says. */
    public record Why(String icon, String tint, String key, List<Object> args) {
        public Why {
            args = Collections.unmodifiableList(new ArrayList<>(args));
        }

        static Why of(String icon, String tint, String key, Object... args) {
            return new Why(icon, tint, key, Arrays.asList(args));
        }
    }

    /**
     * @param deloads whether a week is a deload: the legend says what green is
     * @param legDays the cards for the legs in a week, when there are runs too; 0 when there is nothing to say
     * @param runs    the runs of that week
     */
    public record View(List<Bar> bars, List<Month> months, List<GymCarousel.Item> cards, List<Why> why, boolean deloads, int legDays,
            int runs) {
        public View {
            bars = List.copyOf(bars);
            months = List.copyOf(months);
            cards = List.copyOf(cards);
            why = List.copyOf(why);
        }

        /** With one more reason, the first. */
        View because(Why first) {
            List<Why> all = new ArrayList<>(why);
            all.add(0, first);
            return new View(bars, months, cards, all, deloads, legDays, runs);
        }

        /** Whether the legs are trained on one day only: not when another card has a little work for them (01/01). */
        public boolean legsOnce() {
            return legDays == 1 && cards.stream().noneMatch(GymCarousel.Item::recall);
        }

        /** Which card of the carousel a session opens, or -1. */
        public int cardOf(ProposedWeek.Session session) {
            for (int i = 0; !session.isTest() && session.card() != null && i < cards.size(); i++) {
                if (cards.get(i).card().equals(session.card())) {
                    return i;
                }
            }
            return -1;
        }
    }

    /** The page of a plan towards a time: what they want, and what they are worth now where a pace is known. */
    static View towards(View page, app.myono.service.RaceOutlook race) {
        return race.target() == null ? page : page.because(race.now() == null
                ? Why.of("race-flag", "race", "plan.page.why.target.unknown", Durations.asWritten(race.target()))
                : Why.of("race-flag", "race", "plan.page.why.target", Durations.asWritten(race.target()), Durations.asWritten(race.now())));
    }

    /**
     * @param main the sport chosen as the main one, or null
     * @param km   the kilometres a week it starts from, or null when the page has nothing to say of them
     */
    View of(PlanProposals.Proposal proposal, SportType main, Object km, Locale locale) {
        List<PlanWeek> weeks = proposal.weeks();
        ProposedWeek typical = proposal.week();
        List<GymCarousel.Item> cards = cardsOf(weeks.isEmpty() ? List.of(typical) : weeks.stream().map(PlanWeek::week).toList(), locale);
        int runs = typical.times(SportType.RUNNING) + typical.times(SportType.TRAIL);
        int legs = runs == 0 ? 0 : (int) typical.sessions().stream().filter(one -> one.card() != null)
                .filter(one -> cards.stream().anyMatch(card -> card.legs() && card.card().equals(one.card()))).count();
        boolean deloads = weeks.stream().anyMatch(PlanWeek::lighter);
        List<Why> why = new ArrayList<>(sports(typical, main, km));
        if (legs > 0) {
            why.add(Why.of("sport-strength", "metcon", legs == 1
                    ? cards.stream().anyMatch(GymCarousel.Item::recall) ? "plan.page.why.legs.recall" : "plan.page.why.legs" : "plan.page.why.legs.more", legs, runs));
        }
        typical.sessions().stream().filter(one -> one.sport() == SportType.OTHER && one.hard() && legsRestBefore(weeks, cards)).findFirst()
                .ifPresent(one -> why.add(Why.of(one.icon(), one.tint(), "plan.page.why.own", one.title())));
        if (daysChange(weeks)) {
            why.add(Why.of("calendar", "test", "plan.page.why.days"));
        }
        if (deloads) {
            why.add(Why.of("trend-up", "easy", "plan.page.why.deloads"));
        }
        return new View(bars(weeks), months(weeks), cards, why, deloads, legs, runs);
    }

    /** Whether the plan trains the legs in the gym, and never the day before the sport written by hand (01/01). */
    private static boolean legsRestBefore(List<PlanWeek> weeks, List<GymCarousel.Item> cards) {
        List<ProposedWeek.Day> days = weeks.stream().flatMap(week -> week.week().days().stream()).toList();
        boolean trained = false;
        for (int i = 0; i < days.size(); i++) {
            boolean legs = days.get(i).sessions().stream().anyMatch(one -> cards.stream().anyMatch(card -> card.legs() && card.card().equals(one.card())));
            trained |= legs;
            if (legs && i + 1 < days.size() && days.get(i + 1).sessions().stream().anyMatch(one -> one.sport() == SportType.OTHER)) {
                return false;
            }
        }
        return trained;
    }

    /** How many times each sport, the one with more sessions first; and why, where there is a why. */
    private static List<Why> sports(ProposedWeek typical, SportType main, Object km) {
        Map<String, ProposedWeek.Session> first = new LinkedHashMap<>();
        Map<String, Integer> times = new LinkedHashMap<>();
        for (ProposedWeek.Session one : typical.sessions()) {
            first.putIfAbsent(one.sportKey(), one);
            times.merge(one.sportKey(), 1, Integer::sum);
        }
        int most = times.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        boolean alone = times.values().stream().filter(many -> many == most).count() == 1;
        List<Why> why = new ArrayList<>();
        times.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).forEach(one -> {
            ProposedWeek.Session session = first.get(one.getKey());
            boolean isMain = main != null && session.sport() == main && times.size() > 1 && alone && one.getValue() == most;
            boolean runs = session.sport() == SportType.RUNNING && km != null;
            String key = isMain && runs ? "plan.page.why.main.km" : isMain ? "plan.page.why.main"
                    : runs ? "plan.page.why.sport.km" : "plan.page.why.sport";
            why.add(Why.of(session.icon(), "strength".equals(one.getKey()) ? "gym" : runs || session.sport() != null && session.sport().isRun()
                    ? "hard" : session.tint(), key, session.sport() == null || session.sport() == SportType.OTHER ? session.title() : null, one.getValue(), km, "sport." + one.getKey()));
        });
        return why;
    }

    private List<GymCarousel.Item> cardsOf(List<ProposedWeek> weeks, Locale locale) {
        Map<GymCard, GymCarousel.Item> cards = new LinkedHashMap<>();
        for (ProposedWeek week : weeks) {
            for (ProposedWeek.Day day : week.days()) {
                for (ProposedWeek.Session one : day.sessions()) {
                    if (one.card() != null && !one.isTest()) {
                        cards.computeIfAbsent(one.card(), card -> gym.item(card, day.shortName(locale), one.minutes()));
                    }
                }
            }
        }
        return List.copyOf(cards.values());
    }

    /** Whether the same sessions change day between two weeks with the same number of them. */
    private static boolean daysChange(List<PlanWeek> weeks) {
        List<PlanWeek> full = weeks.stream().filter(week -> !week.lighter()).toList();
        for (int i = 1; i < full.size(); i++) {
            List<List<String>> before = shape(full.get(i - 1));
            List<List<String>> now = shape(full.get(i));
            if (!before.equals(now) && full.get(i - 1).sessions().size() == full.get(i).sessions().size()) {
                return true;
            }
        }
        return false;
    }

    private static List<List<String>> shape(PlanWeek week) {
        return week.week().days().stream().map(day -> day.sessions().stream()
                .map(one -> one.sportKey() + (one.card() == null ? "" : one.card().name())).toList()).toList();
    }

    /** The lowest is the lightest whole week: the first may start on a Friday, and beside it all the others were as tall. */
    private static List<Bar> bars(List<PlanWeek> weeks) {
        int most = weeks.stream().mapToInt(PlanWeek::minutes).max().orElse(0);
        int least = weeks.stream().skip(weeks.size() > 1 ? 1 : 0).mapToInt(PlanWeek::minutes).min().orElse(0);
        return weeks.stream().map(week -> new Bar(week, most <= least ? 100
                : Math.round((LOWEST + (100 - LOWEST) * Math.max(0, week.minutes() - least) / (most - least)) / 5f) * 5)).toList();
    }

    private static List<Month> months(List<PlanWeek> weeks) {
        Map<LocalDate, List<ProposedWeek.Session>> byDay = new LinkedHashMap<>();
        weeks.forEach(week -> week.week().days().forEach(day -> byDay.put(day.on(), day.sessions())));
        if (byDay.isEmpty()) {
            return List.of();
        }
        List<LocalDate> trained = byDay.entrySet().stream().filter(day -> !day.getValue().isEmpty()).map(Map.Entry::getKey).sorted().toList();
        List<Month> months = new ArrayList<>();
        for (YearMonth month = YearMonth.from(trained.get(0)); !month.isAfter(YearMonth.from(trained.get(trained.size() - 1)));
                month = month.plusMonths(1)) {
            YearMonth shown = month;
            List<Cell> days = month.atDay(1).datesUntil(month.atEndOfMonth().plusDays(1))
                    .map(day -> new Cell(day, byDay.getOrDefault(day, List.of()))).toList();
            List<Integer> numbers = weeks.stream().filter(week -> week.week().days().stream()
                    .anyMatch(day -> !day.sessions().isEmpty() && YearMonth.from(day.on()).equals(shown))).map(PlanWeek::number).toList();
            months.add(new Month(month, numbers.isEmpty() ? 0 : numbers.get(0), numbers.isEmpty() ? 0 : numbers.get(numbers.size() - 1),
                    month.atDay(1).getDayOfWeek().getValue() - 1, days));
        }
        return months;
    }

    /** The key of «Ti alleni per…». */
    static String reasonKey(PlanReason reason) {
        return "plan.page.for." + (reason == null ? PlanReason.FIT : reason).name();
    }
}
