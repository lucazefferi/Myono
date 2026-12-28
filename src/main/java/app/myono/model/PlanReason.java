package app.myono.model;

import java.util.List;
import java.util.Locale;

/**
 * Why the athlete trains: «Perché ti alleni?», the first of the two questions of «Nuovo piano» (28/12, Davide: «dobbiamo
 * snellire al massimo»). It took the place of seventeen steps, and says two things to who writes the plan: what the plan is
 * for, and what the gym is for.
 */
public enum PlanReason {

    FIT(PlanPurpose.IMPROVE_SPORT, GymFocus.COACH_DECIDES),
    LEANER(PlanPurpose.IMPROVE_SPORT, GymFocus.FAT_LOSS),
    STRONGER(PlanPurpose.IMPROVE_SPORT, GymFocus.STRENGTH),
    RACE(PlanPurpose.RACE, GymFocus.COACH_DECIDES),

    /** Back to an activity: only from a date marked in the calendar, the page does not offer it. */
    BACK(PlanPurpose.ACTIVITY_RETURN, GymFocus.COMING_BACK),

    /** Back from an injury or an operation: only from a date marked in the calendar. */
    HEALED(PlanPurpose.INJURY_RETURN, GymFocus.COMING_BACK);

    /** The four answers of the page, in its order. */
    public static final List<PlanReason> ASKED = List.of(FIT, LEANER, STRONGER, RACE);

    private final PlanPurpose purpose;
    private final GymFocus gymFocus;

    PlanReason(PlanPurpose purpose, GymFocus gymFocus) {
        this.purpose = purpose;
        this.gymFocus = gymFocus;
    }

    public PlanPurpose purpose() {
        return purpose;
    }

    public GymFocus gymFocus() {
        return gymFocus;
    }

    /** The end of the keys {@code plan.why.*}, and of the photo's class. */
    public String messageSuffix() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** One of the four answers, or null. */
    public static PlanReason fromForm(String typed) {
        return ASKED.stream().filter(one -> one.name().equals(typed)).findFirst().orElse(null);
    }

    /** What a plan made from a marked date is for. */
    public static PlanReason fromDate(EventKind kind) {
        return switch (kind) {
            case RACE, TEST -> RACE;
            case RETURN -> BACK;
            case SURGERY -> HEALED;
            case OTHER -> null;
        };
    }
}
