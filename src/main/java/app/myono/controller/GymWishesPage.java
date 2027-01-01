package app.myono.controller;

import app.myono.dto.CatalogExercise.Muscle;
import app.myono.dto.GymBrief;
import app.myono.dto.GymFigure;
import app.myono.dto.PlanShape;
import app.myono.model.GymSplit;
import app.myono.model.Sex;
import app.myono.service.UserService;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;

/**
 * What «Come vuoi le schede?» ({@code fragments/gym-wishes}) asks of who writes the gym cards (01/01), for «Nuovo piano» and for
 * «Nuova scheda»: the muscles, the minutes and the split, each with «Scegli tu, Myono» already chosen.
 */
@Component
class GymWishesPage {

    private static final Set<Muscle> PUSH = EnumSet.of(Muscle.CHEST, Muscle.SHOULDERS, Muscle.TRICEPS);
    private static final Set<Muscle> PULL = EnumSet.of(Muscle.LATS, Muscle.MIDDLE_BACK, Muscle.LOWER_BACK, Muscle.TRAPS, Muscle.BICEPS,
            Muscle.FOREARMS);
    private static final Set<Muscle> LEGS = EnumSet.of(Muscle.QUADRICEPS, Muscle.HAMSTRINGS, Muscle.GLUTES, Muscle.CALVES,
            Muscle.ADDUCTORS, Muscle.ABDUCTORS);

    private final UserService users;

    GymWishesPage(UserService users) {
        this.users = users;
    }

    /** One small silhouette of a split: the side it shows and what that day trains. */
    public record Day(boolean back, Set<Muscle> muscles) {
        public Day {
            muscles = Set.copyOf(muscles);
        }
    }

    /** @param possible the week has the sessions this split needs */
    public record Split(GymSplit split, boolean possible, List<Day> days) {
        public Split {
            days = List.copyOf(days);
        }
    }

    /** @param minutes what the slider says, and about how many exercises that is */
    public record Length(int minutes, int exercises) {
    }

    /** @param times the gym sessions of a week, or 0 when they are not known yet: then every split can be chosen */
    void ask(Model model, UUID userId, PlanShape shape, int times) {
        var profile = users.getProfile(userId);
        model.addAttribute("figure", GymFigure.of(profile != null && profile.sex() == Sex.FEMALE));
        model.addAttribute("gymMuscles", shape.muscles());
        model.addAttribute("gymLength", shape.minutes());
        model.addAttribute("gymLengths", GymBrief.MINUTES.stream().map(one -> new Length(one, GymBrief.exercisesIn(one))).toList());
        model.addAttribute("gymDivided", shape.split());
        model.addAttribute("gymSplitChoices", Arrays.stream(GymSplit.values()).filter(one -> one != GymSplit.COACH_DECIDES)
                .map(one -> new Split(one, times == 0 || one.orSomethingThatFits(times) == one, daysOf(one))).toList());
    }

    private static List<Day> daysOf(GymSplit split) {
        Set<Muscle> upper = EnumSet.copyOf(PUSH);
        upper.addAll(PULL);
        upper.add(Muscle.ABDOMINALS);
        return switch (split) {
            case UPPER_LOWER -> List.of(new Day(false, upper), new Day(false, LEGS));
            case PUSH_PULL_LEGS -> List.of(new Day(false, PUSH), new Day(true, PULL), new Day(false, LEGS));
            case BY_MUSCLE_GROUP -> List.of(new Day(false, EnumSet.of(Muscle.CHEST)),
                    new Day(true, EnumSet.of(Muscle.LATS, Muscle.MIDDLE_BACK)), new Day(false, EnumSet.of(Muscle.SHOULDERS)));
            case FULL_BODY, COACH_DECIDES -> List.of(new Day(false, EnumSet.allOf(Muscle.class)), new Day(true, EnumSet.allOf(Muscle.class)));
        };
    }

    /** The split, or null: Myono chooses. */
    static GymSplit splitOf(String typed) {
        GymSplit read = GymSplit.fromId(typed);
        return Objects.equals(read, GymSplit.COACH_DECIDES) ? null : read;
    }
}
