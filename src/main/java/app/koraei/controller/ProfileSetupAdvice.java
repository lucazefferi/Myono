package app.koraei.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import app.koraei.dto.AthleteProfile;
import app.koraei.dto.SetupBanner;
import app.koraei.service.strava.StravaProperties;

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
 * <p>Both lookups come from {@link CurrentAthlete} now, so the banners cost nothing beyond what the
 * page was already reading. The trade documented here — that a cache would have to be invalidated
 * when the athlete fills the form or connects an account, and a missed invalidation leaves the
 * banner up after the work is done — is why the sharing lasts one request and no longer.
 */
@ControllerAdvice(annotations = Controller.class)
public class ProfileSetupAdvice {

    private final CurrentAthlete athlete;
    private final StravaProperties stravaProperties;

    public ProfileSetupAdvice(CurrentAthlete athlete, StravaProperties stravaProperties) {
        this.athlete = athlete;
        this.stravaProperties = stravaProperties;
    }

    /**
     * The athlete themselves, for the two things the layout decides rather than a page.
     *
     * <p>Today that is one: whether to offer the way back into the guided setup. It rides on the same
     * per-request read the banners below already do, so the menu costs nothing to draw. Null on the
     * anonymous pages, which have no menu either.
     */
    @ModelAttribute("athlete")
    public AthleteProfile athlete() {
        return athlete.profile().orElse(null);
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
        AthleteProfile profile = athlete.profile().orElse(null);
        if (profile == null) {
            return List.of();
        }

        // Never on the guided setup itself. The banner says "your profile is incomplete, open the
        // profile" on top of a screen that is about to ask for those very fields - two instructions
        // pointing at two different pages, on the athlete's first minute. Same reasoning as the
        // profile page below, and the same getRequestURI() detail: it carries the context path.
        if (request.getRequestURI().startsWith(request.getContextPath() + "/welcome")) {
            return List.of();
        }
        List<SetupBanner> banners = new ArrayList<>(3);

        // First, and above everything else: the guided setup is still open.
        //
        // Reported by Davide, from the step that sends the athlete to the schedule builder - "dopo
        // salva scheda rimane bloccato, manca bottone avanti". He was right: the setup deliberately
        // hands them over to real pages (the builder, the importer, Strava's own site) and the only
        // way back was the menu entry, which is behind the hamburger. This is the way back, on every
        // page, for as long as the setup is unfinished.
        if (profile.onboardingPending()) {
            banners.add(new SetupBanner(
                    "setup.banner.onboarding", "setup.banner.action.onboarding", "/welcome"));
        }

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
        if (stravaProperties.enabled() && athlete.stravaConnection() == null) {
            banners.add(new SetupBanner("setup.banner.strava",
                    "setup.banner.action.strava", "/dashboard#strava-card"));
        }
        return banners;
    }
}
