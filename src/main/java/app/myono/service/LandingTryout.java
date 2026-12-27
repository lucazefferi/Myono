package app.myono.service;

import app.myono.dto.CatalogExercise.Muscle;
import app.myono.dto.ConditionToday;
import app.myono.dto.ConditionToday.Reason;
import app.myono.dto.DashboardSummary;
import app.myono.dto.LandingTry;
import app.myono.dto.LandingTry.Answer;
import app.myono.dto.LandingTry.Calves;
import app.myono.dto.LandingTry.Night;
import app.myono.dto.RecoveryFigure;
import app.myono.model.BodyArea;
import app.myono.model.BodyPlace;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The nine answers of the card on the landing, counted with the rules an athlete lives with: the points of the condition
 * ({@link ConditionToday}), its bands ({@link DashboardSummary#labelOf}) and what a pain does to a session
 * ({@link PainAdaptation}). The day is invented, an athlete who starts from {@value #BASE} with intervals on the plan; the
 * arithmetic is not.
 */
public final class LandingTryout {

    /** The condition of the invented day, before the night and the calves. */
    static final int BASE = 90;

    private static final int REPEATS = 5;
    private static final int MINUTES = 60;

    /** The same card for everybody: nothing in it is about who looks at it. */
    private static final LandingTry CARD = new LandingTry(figure(), answers());

    private LandingTryout() {
    }

    public static LandingTry card() {
        return CARD;
    }

    private static List<Answer> answers() {
        List<Answer> answers = new ArrayList<>();
        for (Night night : Night.values()) {
            for (Calves calves : Calves.values()) {
                answers.add(answer(night, calves));
            }
        }
        return answers;
    }

    private static Answer answer(Night night, Calves calves) {
        List<Reason> slept = switch (night) {
            case FULL -> List.of();
            case SHORT -> List.of(Reason.SLEEP_UNDER_7);
            case SHORTER -> List.of(Reason.SLEEP_UNDER_6);
        };
        PainAdaptation.Band pain = PainAdaptation.Band.of(calves.pain());
        List<Reason> reasons = new ArrayList<>(slept);
        if (calves != Calves.FINE) {
            reasons.add(pain == PainAdaptation.Band.SEVERE ? Reason.PAIN_STRONG : Reason.PAIN_MODERATE);
        }
        ConditionToday condition = new ConditionToday(reasons, Set.of(), null, true, calves.pain());
        int score = BASE - condition.points();
        BigDecimal keeps = switch (pain) {
            case MILD -> BigDecimal.ONE;
            case MODERATE -> PainAdaptation.MODERATE_KEEPS;
            case SEVERE -> BigDecimal.ZERO;
        };
        return new Answer(night, calves, score, DashboardSummary.labelOf(score, condition),
                new ConditionToday(slept, Set.of()).points(), left(REPEATS, keeps), left(MINUTES, keeps));
    }

    private static int left(int whole, BigDecimal keeps) {
        return keeps.multiply(BigDecimal.valueOf(whole)).intValue();
    }

    /** Yesterday it was an upper body day; the calves are hatched and dotted as on the home, and the page hides them until they hurt. */
    private static RecoveryFigure figure() {
        return new RecoveryFigure(false,
                List.of(load(Muscle.SHOULDERS, .9), load(Muscle.TRICEPS, .7), load(Muscle.BICEPS, .7), load(Muscle.CHEST, .35),
                        load(Muscle.FOREARMS, .15)),
                List.of(new RecoveryFigure.Sore(BodyPlace.CALF, BodyArea.Side.BOTH, Calves.SORE.pain(), false)));
    }

    private static RecoveryFigure.Load load(Muscle muscle, double share) {
        return new RecoveryFigure.Load(muscle, share, null, false);
    }
}
