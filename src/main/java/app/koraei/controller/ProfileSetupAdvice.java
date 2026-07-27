package app.koraei.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import app.koraei.dto.AthleteProfile;
import app.koraei.dto.SetupBanner;
import app.koraei.security.CurrentUser;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.UserService;
import app.koraei.service.strava.StravaProperties;
import app.koraei.service.strava.StravaSyncService;

/**
 * Builds the "still to do" banners the layout shows above every page.
 *
 * <p>Registration asks only for an email and a password, deliberately: nobody should have to fill a
 * form about their body before seeing what the product does. The cost lands later — a new athlete
 * gets a dashboard with no readiness, no training load and no activities, and nothing on screen
 * explains that the fix is on another page. These banners close that gap and disappear on their own
 * as each thing is done.
 *
 * <p>Restricted to {@code @Controller} so JSON endpoints do not pay for lookups they never render,
 * matching {@link ThemeAdvice}.
 *
 * <p>The cost is two indexed lookups per rendered page, on top of the one {@code ThemeAdvice}
 * already makes. Deliberate, and the same trade made there: caching would need invalidating
 * whenever the athlete fills the form or connects an account, and getting that wrong means someone
 * does the thing and the banner stays — which is a worse bug than two cheap reads.
 */
@ControllerAdvice(annotations = Controller.class)
public class ProfileSetupAdvice {

    private final CurrentUserProvider currentUser;
    private final UserService users;
    private final StravaSyncService strava;
    private final StravaProperties stravaProperties;

    public ProfileSetupAdvice(CurrentUserProvider currentUser, UserService users,
            StravaSyncService strava, StravaProperties stravaProperties) {
        this.currentUser = currentUser;
        this.users = users;
        this.strava = strava;
        this.stravaProperties = stravaProperties;
    }

    /**
     * What is still missing, most consequential first.
     *
     * <p>Order is the message: a missing maximum heart rate means nothing can be calculated at all,
     * an incomplete profile means the coach is guessing, and no Strava connection means data has to
     * be carried in by hand. Fixing them in that order is fixing them in the order that helps.
     *
     * <p>All of them are shown at once rather than one at a time. A queue that reveals the next
     * task only after the previous one is done makes finishing feel like whack-a-mole, and hides
     * how much is left.
     */
    @ModelAttribute("setupBanners")
    public List<SetupBanner> setupBanners(HttpServletRequest request) {
        CurrentUser user = currentUser.find().orElse(null);
        if (user == null) {
            return List.of();
        }
        List<SetupBanner> banners = new ArrayList<>(2);

        AthleteProfile profile = users.getProfile(user.id());
        // Not on the profile page itself: an invitation to go where you already are is noise, and
        // worse, it reads as though the form you are looking at did not save. getRequestURI()
        // includes the context path, so the comparison has to as well.
        boolean onProfilePage = request.getRequestURI().startsWith(request.getContextPath() + "/profile");
        if (profile.isIncomplete() && !onProfilePage) {
            banners.add(new SetupBanner(
                    profile.cannotComputeTrainingLoad() ? "setup.banner.noMaxHr" : "setup.banner.incomplete",
                    "setup.banner.action.profile", "/profile"));
        }

        // Only when the server can actually offer it. Without the STRAVA_* variables there is no
        // connect button behind the link, and inviting an athlete to do something impossible on
        // this deployment is worse than staying quiet — they cannot fix an operator's setting.
        if (stravaProperties.enabled() && strava.connection(user.id()) == null) {
            banners.add(new SetupBanner("setup.banner.strava",
                    "setup.banner.action.strava", "/dashboard#strava-card"));
        }
        return banners;
    }
}
