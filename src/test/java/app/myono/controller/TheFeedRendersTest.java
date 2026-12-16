package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ActivitySummary;
import app.myono.dto.HeartPreview;
import app.myono.view.TemplatePages;
import app.myono.dto.LastSessionCard;
import app.myono.dto.Person;
import app.myono.dto.WorkoutFires;
import app.myono.model.SportType;
import app.myono.service.FeedService.Feed;
import app.myono.service.FeedService.Post;
import app.myono.service.FeedService.Story;
import app.myono.service.FeedService.View;

/**
 * The feed of the home (14/12), as the server sends it to the tab, with the real templates and messages: «Tutti» on, a
 * post with the discipline's photo, the time and the distance (Luca: «confermo»), «Segui» on whoever the viewer does not
 * follow and the flame on whoever they do; «Seguiti» with the faces on top, and an empty view that says what to do.
 */
class TheFeedRendersTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-12-14");

    private static Person person(String code, String name, boolean iFollow) {
        return new Person(UUID.randomUUID(), code, name, iFollow, false, false, null, null, 3);
    }

    private static LastSessionCard run() {
        return new LastSessionCard(new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-12-14T06:10:00Z"),
                SportType.RUNNING.id(), null, 3134, 10200.0, null, null, null, null, null, null, null, "FIT_UPLOAD", null, null,
                null, null, null, null, null), null, null, null);
    }

    private static String render(Feed feed) {
        Map<String, Object> model = new HashMap<>();
        model.put("feed", feed);
        model.put("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome")));
        return TemplatePages.view("fragments/feed :: feed", model);
    }

    @Test
    @DisplayName("«Tutti»: la foto della disciplina, tempo e distanza, «Segui» a chi non segui e il flame a chi segui")
    void everybody() {
        Post stranger = new Post(person("aaaaaaaaaaaa", "Elena Bianchi", false), run(), WorkoutFires.NONE, "run", "a", TODAY);
        Post followed = new Post(person("bbbbbbbbbbbb", "Marco Rossi", true), run(),
                new WorkoutFires(12, true, List.of("Anna")), "run", "b", TODAY.minusDays(1));
        String page = render(new Feed(View.ALL, List.of(stranger, followed), List.of(), 0, true, TODAY));

        assertThat(page).contains("Elena Bianchi").contains("Marco Rossi").contains("Oggi").contains("Ieri");
        assertThat(page).contains("data-photo=\"run\"").contains("10,2 km").contains("Tempo");
        assertThat(page).contains("/persone/p/aaaaaaaaaaaa/segui").doesNotContain("/persone/p/bbbbbbbbbbbb/segui");
        assertThat(page).contains("/persone/p/bbbbbbbbbbbb/allenamenti/").contains("Tu e altri 11");
        assertThat(page).as("«Tutti» acceso, e la pagina dopo").contains("aria-current=\"page\"")
                .contains("vista=tutti&amp;pagina=1");
        assertThat(page).doesNotContain("class=\"stories\"");
        assertThat(page).as("la lente accanto a «Tutti» e «Seguiti» porta alla ricerca di «Follower» (16/12)")
                .contains("href=\"/persone?cerca=1#cerca\"").contains("aria-label=\"Cerca persone\"");
    }

    @Test
    @DisplayName("«Seguiti»: le facce in cima, acceso chi si è allenato oggi; vuoto, porta a cercare persone")
    void followed() {
        Person anna = person("cccccccccccc", "Anna Verdi", true);
        String page = render(new Feed(View.FOLLOWED, List.of(), List.of(new Story(anna, true)), 0, false, TODAY));

        assertThat(page).contains("class=\"stories\"").contains("Anna Verdi").contains("is-new");
        assertThat(page).contains("href=\"/persone\"");
    }

    /** 15/12, Luca: «Linea cardio e silouette e mettile lì più grandi così riempiamo il vuoto». */
    @Test
    @DisplayName("la linea del battito sta accanto ai numeri, non sulla foto")
    void theHeartLineSitsBesideTheNumbers() {
        HeartPreview heart = HeartPreview.of(List.of(0, 600, 1200, 1800), List.of(110.0, 150.0, 156.0, 152.0));
        LastSessionCard withHeart = new LastSessionCard(run().activity(), null, null, null, null, null, heart);
        Post post = new Post(person("dddddddddddd", "Roberto Vignoli", true), withHeart,
                new WorkoutFires(1, true, List.of()), "run", "a", TODAY);
        String page = render(new Feed(View.ALL, List.of(post), List.of(), 0, false, TODAY));

        String frame = page.substring(page.indexOf("class=\"post-frame\""), page.indexOf("class=\"post-body\""));
        assertThat(frame).doesNotContain("post-graph");
        String body = page.substring(page.indexOf("class=\"post-body\""));
        assertThat(body).contains("class=\"post-numbers\"").contains("class=\"post-graph-heart\"");
        String numbers = body.substring(body.indexOf("class=\"post-numbers\""), body.indexOf("post-graph-heart"));
        assertThat(numbers).as("15/12: «troppo spazio vuoto» - the flames sit under the numbers, not in a row of their own")
                .contains("class=\"post-foot\"");
    }

    /**
     * 16/12, Luca, with a new athlete's feed full of red flames he had not given: «stesso identico meccanismo e funzionamento
     * di Instagram». Whoever sees a workout has the button, grey with the number until they give one; red is their own.
     */
    @Test
    @DisplayName("come su Instagram: anche a chi non segui la fiamma è un bottone, grigia finché non la dai tu")
    void aStrangersFlameIsAGreyButton() {
        Post stranger = new Post(person("eeeeeeeeeeee", "Muhan Na", false), run(),
                new WorkoutFires(2, false, List.of("Davide", "Pino")), "gym", "a", TODAY);
        String page = render(new Feed(View.ALL, List.of(stranger), List.of(), 0, false, TODAY));

        String fire = app.myono.view.TemplatePages.element(page, "class=\"follow-fire\"");
        assertThat(fire).as("il bottone, anche senza seguire").contains("/fiamma").contains("follow-fire-button")
                .contains(">2<").contains("Davide e Pino");
        assertThat(fire).as("grigia: non l'hai data tu").doesNotContain("is-on");
        assertThat(page).doesNotContain("follow-fire is-seen");
    }
}
