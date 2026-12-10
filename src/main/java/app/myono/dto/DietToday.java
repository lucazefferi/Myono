package app.myono.dto;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * What the athlete's plan says to eat today, and which meal is the next one.
 *
 * <p>The weekday is selected on the server using the athlete's own timezone. A weekly plan is
 * filtered before this DTO reaches Thymeleaf, so the view cannot append Tuesday's breakfast below
 * Monday's dinner. A legacy or EVERY_DAY plan has no weekday tags and still applies every day.
 */
public record DietToday(List<Meal> meals, boolean byWindow) {
    /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
    public DietToday {
        meals = meals == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(meals));
    }

    /** A day read by the written times, or with nothing to read. */
    public DietToday(List<Meal> meals) {
        this(meals, false);
    }

    /**
     * When each meal of a plan with no times begins, from its name (Luca, 01/12, with «Oggi dal piano · Colazione» at 23:28:
     * <i>«deve essere scorrevole in base all'ora, da mezzanotte colazione, dalle 9 spuntino, dalle 12 pranzo, dalle 15
     * merenda, dalle 19 cena»</i>). A snack «serale» is the evening's, after dinner; one «pomeridiano» is the afternoon's.
     */
    static final LocalTime BREAKFAST = LocalTime.MIDNIGHT;
    static final LocalTime SNACK = LocalTime.of(9, 0);
    static final LocalTime LUNCH = LocalTime.of(12, 0);
    static final LocalTime AFTERNOON = LocalTime.of(15, 0);
    static final LocalTime DINNER = LocalTime.of(19, 0);
    static final LocalTime EVENING_SNACK = LocalTime.of(21, 0);

    /** How many of the day's meals have their time behind: «4 di 5» beside «Dal tuo piano». */
    public long pastCount() {
        return meals == null ? 0 : meals.stream().filter(Meal::past).count();
    }

    /**
     * Whether the clock cannot tell which meal is the one of now: no meal says when, and their names are not the ones the
     * windows know ({@link #byWindow} false).
     */
    public boolean untimed() {
        return !byWindow && meals != null && meals.stream().noneMatch(Meal::hasTime);
    }

    /** Nothing to show: no plan, or no meals for the selected weekday. */
    public boolean isEmpty() {
        return meals == null || meals.isEmpty();
    }

    /**
     * The meal marked «Adesso», or null when the day's meals are all behind us: the card «Prossimo dal piano» on the home's
     * nutrition box (Luca, 01/12, from the approved mock: <i>«deve anche esserci il reminder di cosa è previsto da piano
     * nutrizionale se presente»</i>).
     */
    public Meal next() {
        if (meals == null) {
            return null;
        }
        return meals.stream().filter(Meal::next).findFirst().orElse(null);
    }

    /**
     * @param kcal the calories the plan writes for the meal, or null where it writes none
     * @param past whether its time has gone by: the tick of «Dal tuo piano» on the home (01/12, the approved mock). Only the
     *             clock says it, not the meals logged: a plan's «Pranzo» and a photo of a plate are not matched to each other
     * @param items the dishes one by one, for the detail of the meal that opens from the reminder (10/12)
     */
    public record Meal(String name, String at, String dishes, boolean next, Integer kcal, boolean past,
                       List<WrittenDiet.Dish> items) {

        /** The dishes received, copied: the record does not change with whoever passed them. */
        public Meal {
            items = items == null ? List.of() : List.copyOf(items);
        }

        public boolean hasTime() {
            return at != null && !at.isBlank();
        }
    }

    /**
     * Reads the stored plan against the athlete's local weekday and clock.
     *
     * @param plan the plan on file, or null
     * @param day  the weekday where the athlete is
     * @param now  the local time where the athlete is
     */
    public static DietToday of(WrittenDiet plan, DayOfWeek day, LocalTime now) {
        if (plan == null || !plan.exists()) {
            return new DietToday(List.of());
        }
        List<WrittenDiet.Meal> mealsForToday = plan.mealsFor(day);
        if (mealsForToday.isEmpty()) {
            return new DietToday(List.of());
        }
        if (mealsForToday.stream().allMatch(meal -> timeOf(meal.at()) == null)) {
            DietToday byName = byWindow(mealsForToday, now);
            if (byName != null) {
                return byName;
            }
        }
        int nextIndex = nextIndexIn(mealsForToday, now);

        List<Meal> meals = new java.util.ArrayList<>();
        for (int i = 0; i < mealsForToday.size(); i++) {
            WrittenDiet.Meal meal = mealsForToday.get(i);
            LocalTime at = timeOf(meal.at());
            meals.add(new Meal(meal.name(), meal.at(), dishesOf(meal), i == nextIndex, meal.kcal(),
                    at != null && at.isBefore(now), itemsOf(meal)));
        }
        return new DietToday(List.copyOf(meals));
    }

    /**
     * A plan with no times, by the windows of its meals' names: the meal of now is the one whose window has begun last - at
     * 23:28 dinner, from midnight breakfast - and the ones before it are past. Null when a name is not one the windows know:
     * then the day stays untimed, as before.
     */
    private static DietToday byWindow(List<WrittenDiet.Meal> mealsForToday, LocalTime now) {
        List<LocalTime> starts = mealsForToday.stream().map(meal -> windowOf(meal.name())).toList();
        if (starts.contains(null)) {
            return null;
        }
        int current = -1;
        for (int i = 0; i < starts.size(); i++) {
            if (!starts.get(i).isAfter(now) && (current < 0 || !starts.get(i).isBefore(starts.get(current)))) {
                current = i;
            }
        }
        List<Meal> meals = new java.util.ArrayList<>();
        for (int i = 0; i < mealsForToday.size(); i++) {
            WrittenDiet.Meal meal = mealsForToday.get(i);
            boolean past = current >= 0 && i != current && starts.get(i).isBefore(starts.get(current));
            meals.add(new Meal(meal.name(), meal.at(), dishesOf(meal), i == current, meal.kcal(), past, itemsOf(meal)));
        }
        return new DietToday(List.copyOf(meals), true);
    }

    /** When a meal's window begins, from its name; null for a name the windows do not know. */
    static LocalTime windowOf(String name) {
        if (name == null) {
            return null;
        }
        String said = name.toLowerCase(java.util.Locale.ITALIAN);
        if (said.contains("colazione")) {
            return BREAKFAST;
        }
        if (said.contains("pranzo")) {
            return LUNCH;
        }
        if (said.contains("merenda")) {
            return AFTERNOON;
        }
        if (said.contains("cena")) {
            return DINNER;
        }
        if (said.contains("spuntino")) {
            if (said.contains("sera") || said.contains("notte")) {
                return EVENING_SNACK;
            }
            return said.contains("pomerid") ? AFTERNOON : SNACK;
        }
        return null;
    }

    /** The first meal whose time has not passed, or -1 when the day's meals are all behind us. */
    private static int nextIndexIn(List<WrittenDiet.Meal> meals, LocalTime now) {
        int nextIndex = -1;
        LocalTime soonest = null;
        for (int i = 0; i < meals.size(); i++) {
            LocalTime at = timeOf(meals.get(i).at());
            if (at == null || at.isBefore(now)) {
                continue;
            }
            if (soonest == null || at.isBefore(soonest)) {
                soonest = at;
                nextIndex = i;
            }
        }
        return nextIndex;
    }

    /** "08:00" as a time, or null for anything that is not one. */
    private static LocalTime timeOf(String at) {
        if (at == null || at.isBlank()) {
            return null;
        }
        try {
            return LocalTime.parse(at.strip());
        } catch (DateTimeParseException notATime) {
            return null;
        }
    }

    /** The meal's dishes with a food, in the plan's order. */
    private static List<WrittenDiet.Dish> itemsOf(WrittenDiet.Meal meal) {
        if (meal.dishes() == null) {
            return List.of();
        }
        return meal.dishes().stream().filter(dish -> dish != null && dish.food() != null && !dish.food().isBlank()).toList();
    }

    /** The dishes on one line, for the closed reminder and the rows of the day; opened, the reminder lists them one by one. */
    private static String dishesOf(WrittenDiet.Meal meal) {
        if (meal.dishes() == null || meal.dishes().isEmpty()) {
            return "";
        }
        return meal.dishes().stream()
                .map(dish -> dish.hasAmount() ? dish.food() + " " + dish.amount() : dish.food())
                .filter(java.util.Objects::nonNull)
                .reduce((a, b) -> a + ", " + b)
                .orElse("");
    }
}
