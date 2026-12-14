package app.myono.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import app.myono.dto.PeopleMe;
import app.myono.dto.Person;
import app.myono.dto.TextLimits;
import app.myono.event.FollowStarted;
import app.myono.repository.FollowRepository;
import app.myono.repository.FollowRepository.Followed;
import app.myono.util.RateLimiter;

/**
 * Athletes following each other (13/12, Luca: «follower diretti con ricambio»): the search by the name they signed up
 * with, following without asking, following back, removing a follower and blocking. The rules live here; who may see whom lives in the
 * queries ({@link FollowRepository}).
 */
@Service
public class PeopleService {

    /** The fewest characters a search looks for: one letter would list half the athletes. */
    static final int FEWEST_TYPED = 2;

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

    /**
     * The people page: the athlete's own line, the list of the tab, the search, the blocked, when the followers had been
     * seen before this visit (null if never), which tells the new ones, and «Tutti» when it was asked ({@code everyone}
     * null otherwise).
     */
    public record Page(PeopleMe me, Tab tab, List<Person> rows, int page, boolean more, String typed, List<Person> found,
            boolean searched, boolean searchRefused, List<Person> blocked, Instant seenBefore, List<Person> everyone,
            int everyonePage, boolean everyoneMore) {

        public Page {
            rows = rows == null ? null : Collections.unmodifiableList(new ArrayList<>(rows));
            found = found == null ? null : Collections.unmodifiableList(new ArrayList<>(found));
            blocked = blocked == null ? null : Collections.unmodifiableList(new ArrayList<>(blocked));
            everyone = everyone == null ? null : Collections.unmodifiableList(new ArrayList<>(everyone));
        }

        /** A follower who came after the last visit to «Follower». */
        public boolean isNew(Person follower) {
            return follower.followsMe() && follower.since() != null
                    && (seenBefore == null || follower.since().isAfter(seenBefore));
        }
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
    private final ApplicationEventPublisher events;

    public PeopleService(FollowRepository follows, RateLimiter limits, ApplicationEventPublisher events) {
        this.follows = follows;
        this.limits = limits;
        this.events = events;
    }

    /**
     * The page as the athlete asked for it: the tab, its page, a search when something was typed, and every athlete one
     * page at a time when {@code everyonePage} is not null and nothing was typed. Opening it sees the followers, so the
     * «Nuovo» goes from them.
     */
    public Page page(UUID viewer, Tab tab, int page, String typed, Integer everyonePage) {
        Instant seenBefore = follows.seeTheFollowers(viewer).orElse(null);
        PeopleMe me = follows.me(viewer);
        int offset = page * A_PAGE;
        List<Person> rows = tab == Tab.FOLLOWING
                ? follows.following(viewer, offset, A_PAGE + 1)
                : follows.followers(viewer, offset, A_PAGE + 1);
        boolean more = rows.size() > A_PAGE;
        if (more) {
            rows = rows.subList(0, A_PAGE);
        }
        String written = typed == null ? "" : typed.strip();
        if (written.length() > TextLimits.DISPLAY_NAME) {
            written = written.substring(0, TextLimits.DISPLAY_NAME);
        }
        String cleaned = FollowRepository.folded(written);
        List<Person> found = List.of();
        boolean searched = false;
        boolean refused = false;
        if (cleaned.length() >= FEWEST_TYPED) {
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
        List<Person> everyone = null;
        int allPage = 0;
        boolean allMore = false;
        if (everyonePage != null && written.isEmpty()) {
            allPage = Math.max(0, everyonePage);
            everyone = follows.everyone(viewer, allPage * A_PAGE, A_PAGE + 1);
            allMore = everyone.size() > A_PAGE;
            if (allMore) {
                everyone = everyone.subList(0, A_PAGE);
            }
        }
        return new Page(me, tab, rows, page, more, written, found, searched, refused, blocked, seenBefore, everyone,
                allPage, allMore);
    }

    /** Whether the athlete keeps their workouts from whoever does not follow them (14/12, V290). */
    public boolean hidesWorkouts(UUID viewer) {
        return follows.hidesWorkouts(viewer);
    }

    /** «Nascondi i miei allenamenti a chi non mi segue», switched on or off. */
    public void hideWorkouts(UUID viewer, boolean hidden) {
        follows.hideWorkouts(viewer, hidden);
    }

    /** The athlete's own counts, for the two tabs a row's answer brings up to date. */
    public PeopleMe me(UUID viewer) {
        return follows.me(viewer);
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
                if (followed == Followed.FOLLOWED) {
                    events.publishEvent(new FollowStarted(id, viewer));
                }
            }
            case UNFOLLOW -> follows.unfollow(viewer, id);
            case REMOVE -> follows.removeFollower(viewer, id);
            case BLOCK -> follows.block(viewer, id);
            case UNBLOCK -> follows.unblock(viewer, id);
        }
        return Acted.DONE;
    }

}
