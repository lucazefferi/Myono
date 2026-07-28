package app.koraei.controller;

import app.koraei.dto.AthleteProfile;
import app.koraei.dto.StravaConnection;
import app.koraei.security.CurrentUserProvider;
import app.koraei.service.UserService;
import app.koraei.service.strava.StravaProperties;
import app.koraei.service.strava.StravaSyncService;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.RequestScope;

/**
 * The signed-in athlete's profile and connection, read at most once per request.
 *
 * <p>Measured at the database, every page was fetching the same {@code users} row two to four times:
 * once for the colour theme, once for the setup banners, and once or twice more for whatever the page
 * itself needed. On the goals page that was the entire cost of rendering it — four statements, all
 * the same one. Locally it is invisible; against a managed database each of those is a network round
 * trip, which is what "the app feels slow" is actually made of.
 *
 * <p>{@code ThemeAdvice} and {@code ProfileSetupAdvice} both documented the same reasoning for not
 * caching: a cache has to be invalidated when the athlete changes something, and getting that wrong
 * means they flip a switch and nothing happens. That argument is about a cache that outlives the
 * request. This one cannot: the bean is created when the request arrives and discarded when it is
 * answered, so it holds one moment's truth and there is nothing to invalidate. A write followed by a
 * redirect — which is how every form here saves — reads fresh on the next request.
 *
 * <p>Only for the web layer, which is why it lives here rather than in {@code service}: a
 * request-scoped bean has no meaning in a nightly job, and services must stay callable from one.
 */
@Component
@RequestScope
public class CurrentAthlete {

    private final CurrentUserProvider currentUser;
    private final UserService users;
    private final StravaSyncService strava;
    private final StravaProperties stravaProperties;

    private AthleteProfile profile;
    private boolean profileRead;
    private StravaConnection connection;
    private boolean connectionRead;

    public CurrentAthlete(CurrentUserProvider currentUser, UserService users,
            StravaSyncService strava, StravaProperties stravaProperties) {
        this.currentUser = currentUser;
        this.users = users;
        this.strava = strava;
        this.stravaProperties = stravaProperties;
    }

    /**
     * The athlete's profile, or empty on the anonymous pages.
     *
     * <p>The flag is separate from the value because "nobody is signed in" and "not looked up yet"
     * are different states, and a null check alone would repeat the lookup on every anonymous page.
     */
    public Optional<AthleteProfile> profile() {
        if (!profileRead) {
            profileRead = true;
            profile = currentUser.find().map(user -> users.getProfile(user.id())).orElse(null);
        }
        return Optional.ofNullable(profile);
    }

    /**
     * The athlete's Strava connection, or null when there is none.
     *
     * <p>Null rather than empty because the templates test it against null, and because "not
     * connected" is the ordinary case rather than an exceptional one. Skipped entirely when the
     * connector is not configured on this deployment: there is no row to find, so there is no
     * reason to ask.
     */
    public StravaConnection stravaConnection() {
        if (!connectionRead) {
            connectionRead = true;
            connection = stravaProperties.enabled()
                    ? currentUser.find().map(user -> strava.connection(user.id())).orElse(null)
                    : null;
        }
        return connection;
    }
}
