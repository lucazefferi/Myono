package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.PeopleMe;
import app.myono.dto.Person;
import app.myono.service.PeopleService;
import app.myono.service.PeopleService.Tab;

/**
 * «Follower» and the profile behind a link (13/12), rendered with the real templates and messages: «Ricambia» on whoever
 * follows you and you do not follow, «Segui già» on whoever you follow, the X only on your followers, «Blocca» only on the
 * profile, «Nuovo» on a follower since the last visit, and your own name the one you signed up with.
 */
class ThePeoplePagesRenderTest {

    private static final Instant SEEN = Instant.parse("2026-12-13T10:00:00Z");

    private static Person marco(boolean iFollow, boolean followsMe) {
        return new Person(UUID.randomUUID(), "0123456789ab", "Marco Rossi", iFollow, followsMe, false, null, null, 0);
    }

    private static String page(PeopleService.Page people) {
        Map<String, Object> model = new HashMap<>();
        model.put("people", people);
        return TemplatePages.main("people/index", model);
    }

    private static PeopleService.Page followers(List<Person> rows) {
        return new PeopleService.Page(new PeopleMe("Luca Zefferi", "abcdef012345", rows.size(), 0, 0), Tab.FOLLOWERS, rows,
                0, false, "", List.of(), false, false, List.of(), SEEN, null, 0, false);
    }

    @Test
    @DisplayName("chi ti segue e non segui ha «Ricambia» e la X; il tuo nome è quello dell'iscrizione")
    void aFollowerToFollowBack() {
        String page = page(followers(List.of(marco(false, true))));

        assertThat(page).contains("Ricambia").contains("Luca Zefferi").contains("/profile?nome=true#nome")
                .doesNotContain("@").contains("/persone/p/0123456789ab/segui")
                .contains("/persone/p/0123456789ab/togli").doesNotContain("/blocca");
        assertThat(page).contains("data-share-path=\"/persone/p/abcdef012345\"");
        assertThat(page).as("il segno della X ha la sua conferma").contains("data-confirm=");
    }

    @Test
    @DisplayName("chi segui già ha «Segui già», che smette con una conferma, e senza la X fra chi segui")
    void someoneYouFollow() {
        PeopleService.Page following = new PeopleService.Page(new PeopleMe("Luca", "abcdef012345", 0, 1, 0), Tab.FOLLOWING,
                List.of(marco(true, false)), 0, false, "", List.of(), false, false, List.of(), SEEN, null, 0, false);
        String page = page(following);

        assertThat(page).contains("Segui già").contains("/persone/p/0123456789ab/smetti")
                .doesNotContain("/persone/p/0123456789ab/togli").doesNotContain("class=\"checkin-dialog\"");
    }

    @Test
    @DisplayName("una lista vuota dice cosa fare, e la ricerca prende un nome lungo quanto un nome")
    void emptyAndTheSearch() {
        String page = page(followers(List.of()));

        assertThat(page).contains("Cerca per nome").contains("maxlength=\"80\"").contains("Condividi");
        assertThat(page).contains("id=\"cerca\"").doesNotContain("autofocus");

        Map<String, Object> model = new HashMap<>();
        model.put("people", followers(List.of()));
        model.put("searchFocus", true);
        assertThat(TemplatePages.main("people/index", model)).as("dalla lente del Feed la ricerca ha il fuoco (16/12)")
                .contains("autofocus=\"autofocus\"");
    }

    @Test
    @DisplayName("chi ti segue da dopo l'ultima visita ha «Nuovo», chi c'era già no")
    void theNewOnesSaySo() {
        Person fresh = new Person(UUID.randomUUID(), "0123456789ab", "Marco", false, true, false,
                SEEN.plusSeconds(60), null, 0);
        Person old = new Person(UUID.randomUUID(), "ba9876543210", "Elena", false, true, false,
                SEEN.minusSeconds(60), null, 0);

        String page = page(followers(List.of(fresh, old)));
        assertThat(page.split("follow-new\"", -1)).as("una sola riga nuova").hasSize(2);
        assertThat(page.substring(page.indexOf("Marco"), page.indexOf("Elena"))).contains(">Nuovo<");
    }

    @Test
    @DisplayName("il profilo: un comando solo, e «Blocca» piccolo sotto")
    void theProfile() {
        Map<String, Object> model = new HashMap<>();
        model.put("recap", app.myono.dto.ProfileRecap.hidden());
        model.put("person", marco(false, true));
        String page = TemplatePages.main("people/profile", model);

        assertThat(page).contains("Marco Rossi").contains("ti segue").contains("Ricambia")
                .contains("/persone/p/0123456789ab/blocca").contains("/persone/p/0123456789ab/togli");
    }

    @Test
    @DisplayName("un profilo bloccato ha solo «Sblocca»")
    void aBlockedProfile() {
        Map<String, Object> model = new HashMap<>();
        model.put("recap", app.myono.dto.ProfileRecap.hidden());
        model.put("person", new Person(UUID.randomUUID(), "0123456789ab", "Marco", false, false, true, null, null, 0));
        String page = TemplatePages.main("people/profile", model);

        assertThat(page).contains("/sblocca").doesNotContain("/segui\"").doesNotContain("/blocca\"");
    }

    @Test
    @DisplayName("chi ha caricato la foto profilo ha la sua foto sulla riga e sul profilo, chi no l'iniziale")
    void theFaceIsTheirPhoto() {
        Person withPhoto = new Person(UUID.randomUUID(), "0123456789ab", "Marco Rossi", false, true, false,
                null, 1765600000L, 0);
        Person without = new Person(UUID.randomUUID(), "ba9876543210", "Elena", false, true, false, null, null, 0);

        String list = page(followers(List.of(withPhoto, without)));
        assertThat(list).contains("src=\"/persone/p/0123456789ab/foto?v=1765600000\"")
                .doesNotContain("/persone/p/ba9876543210/foto").contains(">E</span>");

        Map<String, Object> model = new HashMap<>();
        model.put("recap", app.myono.dto.ProfileRecap.hidden());
        model.put("person", withPhoto);
        assertThat(TemplatePages.main("people/profile", model))
                .containsPattern("<img[^>]*follow-face-big[^>]*/persone/p/0123456789ab/foto\\?v=1765600000");
    }
}
