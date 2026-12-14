package app.myono.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;

import app.myono.dto.AthleteNow;
import app.myono.dto.LastSessionCard;
import app.myono.dto.Person;
import app.myono.dto.PhotoDeck;
import app.myono.dto.PlannedSessionView;
import app.myono.dto.WorkoutFires;
import app.myono.model.SportType;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.ActivityQueryRepository.Owned;
import app.myono.repository.FollowRepository;

/**
 * The feed on the home (14/12, Luca: «Feed mostra tutti gli allenamenti caricati di default con selettore "tutti" e si può
 * spostare su "seguiti"»): the workouts of the last {@link #DAYS} days, newest first, ten to a page. «Tutti» has every
 * athlete who does not keep their workouts from strangers, and whoever the viewer follows; «Seguiti» only the followed,
 * with their faces on top. Who may be shown is decided in the query ({@link ActivityQueryRepository#feedPage}).
 */
@Service
public class FeedService {

    /** How far back the feed goes (Luca, 14/12: «14 giorni ok»). */
    public static final int DAYS = 14;

    /** Ten posts to a page, like every list of the app. */
    public static final int A_PAGE = HistoryAndRecordsService.A_PAGE;

    /** The most faces on top of «Seguiti». */
    public static final int STORIES = 20;

    /** The two views of the feed, by the word in the address. */
    public enum View {
        ALL("tutti"), FOLLOWED("seguiti");

        private final String code;

        View(String code) {
            this.code = code;
        }

        public String code() {
            return code;
        }

        /** The view of a word; «Tutti» for anything else, the default. */
        public static View of(String word) {
            return word != null && FOLLOWED.code.equals(word.strip().toLowerCase(Locale.ROOT)) ? FOLLOWED : ALL;
        }
    }

    /**
     * A post: who did the workout, the workout, its flames as the viewer sees them, and the discipline's photo of the home's
     * cards ({@code data-photo}, {@code data-variant}: two gyms on a page are two photos, {@link PhotoDeck}).
     */
    public record Post(Person who, LastSessionCard workout, WorkoutFires fires, String photo, String variant,
            LocalDate day) {
    }

    /** A face on top of «Seguiti»: lit when they trained today. */
    public record Story(Person who, boolean today) {
    }

    /** One page of the feed, with the viewer's today («Oggi», «Ieri» on the posts) and the address it comes back to. */
    public record Feed(View view, List<Post> posts, List<Story> stories, int page, boolean more, LocalDate today) {

        /** The home with this page of the feed open: where a post's forms go back to without the script. */
        public String back() {
            return "/dashboard?tab=feed&vista=" + view.code() + (page > 0 ? "&pagina=" + page : "");
        }

        public Feed {
            posts = List.copyOf(posts);
            stories = List.copyOf(stories);
        }
    }

    private final ActivityQueryRepository activities;
    private final FollowRepository follows;
    private final WorkoutPreviews previews;
    private final WorkoutFireService fires;
    private final AthleteClock clock;

    public FeedService(ActivityQueryRepository activities, FollowRepository follows, WorkoutPreviews previews,
            WorkoutFireService fires, AthleteClock clock) {
        this.activities = activities;
        this.follows = follows;
        this.previews = previews;
        this.fires = fires;
        this.clock = clock;
    }

    /** One page of the feed for the viewer. */
    public Feed page(UUID viewer, View view, int page) {
        int from = Math.max(0, page);
        Instant since = Instant.now().minus(Duration.ofDays(DAYS));
        List<Owned> rows = activities.feedPage(viewer, view == View.ALL, since, from * A_PAGE, A_PAGE + 1);
        boolean more = rows.size() > A_PAGE;
        if (more) {
            rows = rows.subList(0, A_PAGE);
        }
        Set<UUID> owners = new LinkedHashSet<>();
        for (Owned row : rows) {
            owners.add(row.owner());
        }
        Map<UUID, Person> people = byId(follows.people(viewer, owners));
        List<Owned> shown = new ArrayList<>();
        for (Owned row : rows) {
            if (people.containsKey(row.owner())) {
                shown.add(row);
            }
        }
        List<LastSessionCard> cards = previews.of(shown);
        List<UUID> ids = new ArrayList<>();
        for (Owned row : shown) {
            ids.add(row.activity().id());
        }
        Map<UUID, WorkoutFires> given = fires.of(viewer, ids);
        AthleteNow now = clock.now(viewer);
        PhotoDeck deck = new PhotoDeck(viewer, now.today());
        List<Post> posts = new ArrayList<>();
        for (int i = 0; i < shown.size(); i++) {
            UUID id = shown.get(i).activity().id();
            String photo = photoOf(shown.get(i).activity().sportType());
            posts.add(new Post(people.get(shown.get(i).owner()), cards.get(i), given.getOrDefault(id, WorkoutFires.NONE),
                    photo, deck.next(photo), shown.get(i).activity().startTime().atZone(now.zone()).toLocalDate()));
        }
        List<Story> stories = view == View.FOLLOWED && from == 0 ? stories(viewer, since, now) : List.of();
        return new Feed(view, posts, stories, from, more, now.today());
    }

    /** The faces of the followed who trained in the window, the last to train first. */
    private List<Story> stories(UUID viewer, Instant since, AthleteNow now) {
        LinkedHashMap<UUID, Instant> last = activities.followedWhoTrained(viewer, since, STORIES);
        if (last.isEmpty()) {
            return List.of();
        }
        Map<UUID, Person> people = byId(follows.people(viewer, last.keySet()));
        ZoneId zone = now.zone();
        LocalDate today = now.today();
        List<Story> stories = new ArrayList<>();
        for (Map.Entry<UUID, Instant> one : last.entrySet()) {
            Person who = people.get(one.getKey());
            if (who != null) {
                stories.add(new Story(who, one.getValue().atZone(zone).toLocalDate().equals(today)));
            }
        }
        return stories;
    }

    /** The photo of a discipline's card, «other» for a sport without one: a post always has its picture. */
    static String photoOf(String sportType) {
        String photo = PlannedSessionView.photoOf(SportType.normalize(sportType));
        return photo == null ? "other" : photo;
    }

    private static Map<UUID, Person> byId(List<Person> people) {
        Map<UUID, Person> byId = new HashMap<>();
        for (Person person : people) {
            byId.put(person.id(), person);
        }
        return byId;
    }
}
