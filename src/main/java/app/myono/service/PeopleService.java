package app.myono.service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import app.myono.dto.PeopleMe;
import app.myono.dto.Person;
import app.myono.dto.TextLimits;
import app.myono.repository.FollowRepository;
import app.myono.repository.FollowRepository.Followed;
import app.myono.util.RateLimiter;

/**
 * Athletes following each other (13/12, Luca: «follower diretti con ricambio»): the user name, the search, following
 * without asking, following back, removing a follower and blocking. The rules live here; who may see whom lives in the
 * queries ({@link FollowRepository}).
 */
@Service
public class PeopleService {

    /** A user name: lowercase letters, digits, dot and underscore, 3 to {@link TextLimits#HANDLE}. */
    public static final Pattern HANDLE = Pattern.compile("[a-z0-9._]{3," + TextLimits.HANDLE + "}");

    /** What a search may be: the start of a user name, at least two characters. */
    static final Pattern TYPED = Pattern.compile("[a-z0-9._]{2," + TextLimits.HANDLE + "}");

    /** One page of a list, like every other list of the app. */
    public static final int A_PAGE = HistoryAndRecordsService.A_PAGE;

    /** The most people a search shows. */
    public static final int MOST_FOUND = 20;

    /** The most blocked people the page lists. */
    public static final int MOST_BLOCKED_LISTED = 50;

    /** Follows, unfollows, removals and blocks in an hour: a person, not a script. */
    static final int ACTS_AN_HOUR = 120;

    /** Searches in a minute. */
    static final int SEARCHES_A_MINUTE = 30;

    /** User name changes in a day. */
    static final int NAMES_A_DAY = 10;

    /** Which list the page shows. */
    public enum Tab {
        FOLLOWERS("seguono"), FOLLOWING("segui");

        private final String code;

        Tab(String code) {
            this.code = code;
        }

        public String code() {
            return code;
        }

        /** The tab of the address; anything else is the followers. */
        public static Tab of(String code) {
            return FOLLOWING.code.equals(code) ? FOLLOWING : FOLLOWERS;
        }
    }

    /** The people page: the athlete's own line, the list of the tab, the search and the blocked. */
    public record Page(PeopleMe me, Tab tab, List<Person> rows, int page, boolean more, String typed, List<Person> found,
            boolean searched, boolean searchRefused, List<Person> blocked) {

        public Page {
            rows = rows == null ? null : Collections.unmodifiableList(new ArrayList<>(rows));
            found = found == null ? null : Collections.unmodifiableList(new ArrayList<>(found));
            blocked = blocked == null ? null : Collections.unmodifiableList(new ArrayList<>(blocked));
        }
    }

    /** What saving the user name came to. */
    public enum Named {
        SAVED, CLEARED, BAD, TAKEN, TOO_OFTEN
    }

    /** What an act on a person came to. */
    public enum Acted {
        DONE, FULL, NOT_THERE, TOO_OFTEN
    }

    /** What the athlete does to a person. */
    public enum Act {
        FOLLOW, UNFOLLOW, REMOVE, BLOCK, UNBLOCK
    }

    private final FollowRepository follows;
    private final RateLimiter limits;

    public PeopleService(FollowRepository follows, RateLimiter limits) {
        this.follows = follows;
        this.limits = limits;
    }

    /** The page as the athlete asked for it: the tab, its page, and a search when something was typed. */
    public Page page(UUID viewer, Tab tab, int page, String typed) {
        PeopleMe me = follows.me(viewer);
        int offset = page * A_PAGE;
        List<Person> rows = tab == Tab.FOLLOWING
                ? follows.following(viewer, offset, A_PAGE + 1)
                : follows.followers(viewer, offset, A_PAGE + 1);
        boolean more = rows.size() > A_PAGE;
        if (more) {
            rows = rows.subList(0, A_PAGE);
        }
        String cleaned = typed == null ? "" : cleaned(typed);
        List<Person> found = List.of();
        boolean searched = false;
        boolean refused = false;
        if (TYPED.matcher(cleaned).matches()) {
            if (limits.tryConsumeFor(viewer, "people-search", SEARCHES_A_MINUTE, Duration.ofMinutes(1))) {
                found = follows.search(viewer, cleaned, MOST_FOUND);
                searched = true;
            } else {
                refused = true;
            }
        } else if (!cleaned.isEmpty()) {
            searched = true;
        }
        List<Person> blocked = me.blocked() > 0 ? follows.blocked(viewer, MOST_BLOCKED_LISTED) : List.of();
        return new Page(me, tab, rows, page, more, cleaned, found, searched, refused, blocked);
    }

    /** Chooses, changes or clears the user name; an empty one clears it. */
    public Named name(UUID viewer, String typed) {
        String handle = typed == null ? "" : cleaned(typed);
        if (!handle.isEmpty() && !HANDLE.matcher(handle).matches()) {
            return Named.BAD;
        }
        if (!limits.tryConsumeFor(viewer, "people-name", NAMES_A_DAY, Duration.ofDays(1))) {
            return Named.TOO_OFTEN;
        }
        if (handle.isEmpty()) {
            follows.setHandle(viewer, null);
            return Named.CLEARED;
        }
        return follows.setHandle(viewer, handle) ? Named.SAVED : Named.TAKEN;
    }

    /** The person behind a link, or empty when the athlete may not see them. */
    public Optional<Person> person(UUID viewer, String code) {
        if (code == null || !code.matches("[0-9a-f]{12}")) {
            return Optional.empty();
        }
        return follows.byCode(viewer, code);
    }

    /** Does something to the person behind a link: follow, stop following, remove, block, unblock. */
    public Acted act(UUID viewer, String code, Act act) {
        Optional<Person> person = person(viewer, code);
        if (person.isEmpty() || person.get().id().equals(viewer)) {
            return Acted.NOT_THERE;
        }
        if (!limits.tryConsumeFor(viewer, "people-acts", ACTS_AN_HOUR, Duration.ofHours(1))) {
            return Acted.TOO_OFTEN;
        }
        UUID id = person.get().id();
        switch (act) {
            case FOLLOW -> {
                Followed followed = follows.follow(viewer, id);
                if (followed == Followed.FULL) {
                    return Acted.FULL;
                }
                if (followed == Followed.NOT_THERE) {
                    return Acted.NOT_THERE;
                }
            }
            case UNFOLLOW -> follows.unfollow(viewer, id);
            case REMOVE -> follows.removeFollower(viewer, id);
            case BLOCK -> follows.block(viewer, id);
            case UNBLOCK -> follows.unblock(viewer, id);
        }
        return Acted.DONE;
    }

    /** What was typed, as a user name is written: no spaces, no leading «@», lowercase. */
    static String cleaned(String typed) {
        String text = typed.strip().toLowerCase(Locale.ROOT);
        if (text.startsWith("@")) {
            text = text.substring(1);
        }
        return text.length() > TextLimits.HANDLE_TYPED ? text.substring(0, TextLimits.HANDLE_TYPED) : text;
    }
}
