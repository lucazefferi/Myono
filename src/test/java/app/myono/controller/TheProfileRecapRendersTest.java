package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ActivitySummary;
import app.myono.dto.HeartPreview;
import app.myono.dto.LastSessionCard;
import app.myono.dto.PeopleMe;
import app.myono.dto.Person;
import app.myono.dto.ProfileRecap;
import app.myono.dto.WorkoutFires;
import app.myono.model.SportType;
import app.myono.service.PeopleService;
import app.myono.service.PeopleService.Tab;
import app.myono.service.ProfileRecapService;
import app.myono.view.TemplatePages;

/**
 * Another athlete's training on their profile (13/12), with the real templates: the age and the sports, a run with its
 * heart-rate line, a run without the heart with nothing on the right, never a km, a time or a source (Luca, 13/12: «dati
 * troppo specifici»), «Tutti gli allenamenti» and its page; the follower count beside every name, and «Tutti» with every
 * athlete ten to a page.
 */
class TheProfileRecapRendersTest {

    private static final HeartPreview HEART = HeartPreview.of(app.myono.HeartSlices.of(List.of(0, 60, 120), List.of(140.0, 160.0, 150.0)));

    private static Person marco(boolean iFollow) {
        return new Person(UUID.randomUUID(), "0123456789ab", "Marco Rossi", iFollow, true, false, null, null, 12);
    }

    private static LastSessionCard run(double metres) {
        return new LastSessionCard(new ActivitySummary(UUID.randomUUID(), Instant.parse("2026-12-13T06:10:00Z"),
                SportType.RUNNING.id(), null, 1800, metres, null, null, null, null, null, null, null, "FIT_UPLOAD", null, null,
                null, null, null, null, null), null, null, null);
    }

    private static Map<String, Object> model(Person person) {
        Map<String, Object> model = new HashMap<>();
        model.put("person", person);
        model.put("when", new AthleteTimeFormat(ZoneId.of("Europe/Rome")));
        return model;
    }

    @Test
    @DisplayName("chi segue vede età, discipline, il giorno, i km e la linea del battito, mai ora o fonte, e «Tutti gli allenamenti»")
    void theRecap() {
        LastSessionCard withHeart = run(6000).withHeart(HEART);
        LastSessionCard without = run(7400);
        Map<String, Object> model = model(marco(true));
        model.put("recap", new ProfileRecap(true, 32, List.of("RUNNING", "HYROX"), List.of(withHeart, without), true));

        String page = TemplatePages.main("people/profile", model);

        assertThat(page).contains("32 anni").contains("Hyrox");
        assertThat(page.split("class=\"follow-workout-heart\"", -1)).as("una linea sola, sulla corsa che ha il battito")
                .hasSize(2);
        assertThat(page).contains(HEART.path()).contains("13 dic");
        // The stats came back on 14/12 (Luca: «confermo» tempo e distanza, against the rule of 13/12).
        assertThat(page).contains("6,0 km").contains("7,4 km")
                .doesNotContain("07:10").doesNotContain("last-session-source");
        assertThat(page).contains("/persone/p/0123456789ab/allenamenti");
    }

    @Test
    @DisplayName("sotto ogni allenamento il flame: accesa con «Tu e altri 2» dove l'hai messa, spenta dove no")
    void theFlames() {
        LastSessionCard given = run(6000).withHeart(HEART);
        LastSessionCard notYet = run(7400);
        Map<String, Object> model = model(marco(true));
        model.put("recap", new ProfileRecap(true, 32, List.of("RUNNING"), List.of(given, notYet), false));
        model.put("fires", Map.of(given.activity().id(), new WorkoutFires(3, true, List.of("Anna", "Marco"))));

        String page = TemplatePages.main("people/profile", model);

        assertThat(page.split("class=\"follow-fire\"", -1)).as("un flame per allenamento").hasSize(3);
        assertThat(page).contains("/persone/p/0123456789ab/allenamenti/" + given.activity().id() + "/fiamma")
                .contains("Tu e altri 2").contains("aria-pressed=\"true\"").contains("aria-pressed=\"false\"");
        assertThat(page).contains("name=\"back\" value=\"/persone/p/0123456789ab\"");
    }

    @Test
    @DisplayName("chi non segue vede solo «Segui per vedere i suoi allenamenti»")
    void theLockedRecap() {
        Map<String, Object> model = model(marco(false));
        model.put("recap", ProfileRecap.hidden());

        String page = TemplatePages.main("people/profile", model);

        assertThat(page).contains("per vedere i suoi allenamenti").doesNotContain("anni")
                .doesNotContain("follow-workout-figure").doesNotContain("/allenamenti");
    }

    @Test
    @DisplayName("«Tutti gli allenamenti» ha le righe e il pager")
    void allTheWorkouts() {
        LastSessionCard one = run(6000).withHeart(HEART);
        Map<String, Object> model = model(marco(true));
        model.put("workouts", new ProfileRecapService.WorkoutsPage(List.of(one), 1, true));

        String page = TemplatePages.main("people/workouts", model);

        assertThat(page).contains("Tutti gli allenamenti").contains(HEART.path())
                .contains("/persone/p/0123456789ab/allenamenti?pagina=0")
                .contains("/persone/p/0123456789ab/allenamenti?pagina=2");
    }

    @Test
    @DisplayName("il numero di follower sta accanto al nome, e «Tutti» elenca tutti con il pager")
    void everyoneWithTheirFollowers() {
        Person anna = new Person(UUID.randomUUID(), "aaaaaaaaaaa1", "Anna Bianchi", false, false, false, null, null, 1);
        PeopleService.Page people = new PeopleService.Page(new PeopleMe("Luca Zefferi", "abcdef012345", 0, 0, 0),
                Tab.FOLLOWERS, List.of(), 0, false, "", List.of(), false, false, List.of(), null, List.of(anna), 0, true);
        Map<String, Object> model = new HashMap<>();
        model.put("people", people);

        String page = TemplatePages.main("people/index", model);

        assertThat(page).contains("Anna Bianchi").contains("aria-label=\"1 follower\"");
        assertThat(page).contains("/persone?tutti=1").contains("aria-current");
    }
}
