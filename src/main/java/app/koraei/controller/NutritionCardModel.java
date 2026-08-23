package app.koraei.controller;

import java.time.format.TextStyle;
import java.util.Locale;
import java.util.UUID;

import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.ui.Model;

import app.koraei.service.NutritionService;
import app.koraei.service.UserService;

/**
 * Everything the nutrition card reads, put on the model in one place.
 *
 * <p>It exists because of a bug this codebase has already shipped once and would ship again. The card
 * is drawn from two controllers — the dashboard renders it with the page, and every action on it
 * (logging, correcting, deleting, editing targets) swaps the fragment back on its own — so an
 * attribute added to one and not the other produces a control that is present on load and vanishes
 * the moment the athlete uses it. That is precisely how the photo button disappeared: it was added to
 * the GET and not to the swap, and it looked like an intermittent fault rather than a missing line.
 *
 * <p>So the list of what the card needs lives here, once, and both callers ask for it. A new field on
 * the card is one edit, and it is impossible for the two paths to disagree.
 */
@Component
public class NutritionCardModel {

    private final NutritionService nutrition;
    private final UserService users;

    public NutritionCardModel(NutritionService nutrition, UserService users) {
        this.nutrition = nutrition;
        this.users = users;
    }

    /**
     * @param errorKey a message key to show above the card, or null
     */
    public void putOn(Model model, UUID userId, String errorKey) {
        putOn(model, userId, errorKey, null);
    }

    /**
     * The same, plus the coach's sentence about the meal that was just logged.
     *
     * <p>An overload rather than a fourth argument everywhere: only one of the five things that
     * re-render this card has an opinion to carry, and the other four should not have to say "null"
     * to prove it.
     *
     * @param advice one sentence about the meal just logged, or null - it is shown once and never
     *               stored, so it is here and nowhere else
     */
    public void putOn(Model model, UUID userId, String errorKey, String advice) {
        var today = nutrition.today(userId);
        model.addAttribute("nutrition", today);
        model.addAttribute("nutritionEstimateAvailable", nutrition.isEstimateAvailable());
        // What the edit form needs: the athlete's own ceilings to fill the boxes, and the untouched
        // estimate as each placeholder, so they can see the number they are replacing.
        model.addAttribute("nutritionEstimate", nutrition.estimatedTargets(userId));
        model.addAttribute("macroTargets", users.getMacroTargets(userId));
        model.addAttribute("nutritionHistory", nutrition.recentDays(userId));
        // The name of the day the counter is about, in the athlete's language.
        //
        // Not decoration. A day of eating runs 03:00 to 03:00, so at one in the morning this card
        // shows figures the athlete would call yesterday's, correctly — and without the day named
        // above it that reads as a counter that failed to reset. The name is what makes the boundary
        // explain itself, on the one screen where it could otherwise look like a fault.
        //
        // The request's locale, not the server's default: the latter is how an application being read
        // in Italian comes to print "Tuesday".
        Locale locale = LocaleContextHolder.getLocale();
        model.addAttribute("nutritionDayName",
                today.day().getDayOfWeek().getDisplayName(TextStyle.FULL, locale));
        model.addAttribute("nutritionError", errorKey);
        model.addAttribute("nutritionAdvice", advice);
    }
}
