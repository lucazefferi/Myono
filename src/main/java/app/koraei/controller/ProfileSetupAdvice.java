package app.koraei.controller;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import app.koraei.dto.AthleteProfile;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.UserService;

/**
 * Tells the layout whether to show the "finish setting up your profile" banner.
 *
 * <p>Registration asks only for an email and a password, deliberately: nobody should have to fill a
 * form about their body before seeing what the product does. The cost lands later — a new athlete
 * imports a workout, gets a dashboard with no readiness and no training load, and has no way to
 * know that two fields on another page are the reason. The banner closes that gap, and disappears
 * on its own once the profile is complete.
 *
 * <p>Not shown on the profile page itself: an invitation to go somewhere you already are is noise,
 * and worse, it reads as though the form you are looking at did not save.
 *
 * <p>Restricted to {@code @Controller} so JSON endpoints do not pay for a lookup they never render,
 * matching {@link ThemeAdvice}. The cost is one primary-key read per page, the same read
 * {@code ThemeAdvice} already makes.
 */
@ControllerAdvice(annotations = Controller.class)
public class ProfileSetupAdvice {

    private final CurrentUserProvider currentUser;
    private final UserService users;

    public ProfileSetupAdvice(CurrentUserProvider currentUser, UserService users) {
        this.currentUser = currentUser;
        this.users = users;
    }

    /**
     * Which banner to show, as a message key, or {@code null} for none.
     *
     * <p>A key rather than a boolean because the two cases deserve different words. A missing
     * maximum heart rate means the dashboard has no numbers at all; missing weight, height or goals
     * means the coach is guessing. Telling an athlete "complete your profile" when the real
     * situation is "nothing can be calculated until you do" understates it.
     */
    @ModelAttribute("setupBannerKey")
    public String setupBannerKey(HttpServletRequest request) {
        // getRequestURI() includes the context path, so the comparison has to as well: under a
        // deployment served from a sub-path, a bare "/profile" check would never match and the
        // banner would sit on top of the very form it points at.
        if (request.getRequestURI().startsWith(request.getContextPath() + "/profile")) {
            return null;
        }
        return currentUser.find()
                .map(user -> users.getProfile(user.id()))
                .filter(AthleteProfile::isIncomplete)
                .map(profile -> profile.cannotComputeTrainingLoad()
                        ? "setup.banner.noMaxHr"
                        : "setup.banner.incomplete")
                .orElse(null);
    }
}
