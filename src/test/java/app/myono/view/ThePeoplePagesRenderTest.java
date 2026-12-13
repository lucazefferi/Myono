package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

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
 * «Persone» and the profile behind a link (13/12), rendered with the real templates and messages: «Ricambia» on whoever
 * follows you and you do not follow, «Segui già» on whoever you follow, the X only on your followers, «Blocca» only on the
 * profile, and the user name as it was typed.
 */
class ThePeoplePagesRenderTest {

    private static Person marco(boolean iFollow, boolean followsMe) {
        return new Person(UUID.randomUUID(), "0123456789ab", "Marco Rossi", "marco.r", iFollow, followsMe, false, null, null);
    }

    private static String page(PeopleService.Page people, String openSheet) {
        Map<String, Object> model = new HashMap<>();
        model.put("people", people);
        model.put("openSheet", openSheet);
        return TemplatePages.main("people/index", model);
    }

    private static PeopleService.Page followers(List<Person> rows) {
        return new PeopleService.Page(new PeopleMe("Luca.Z", "abcdef012345", rows.size(), 0, 0), Tab.FOLLOWERS, rows, 0,
                false, "", List.of(), false, false, List.of());
    }

    @Test
    @DisplayName("chi ti segue e non segui ha «Ricambia» e la X; il nome utente com'è scritto")
    void aFollowerToFollowBack() {
        String page = page(followers(List.of(marco(false, true))), null);

        assertThat(page).contains("Ricambia").contains("@marco.r").contains("/persone/p/0123456789ab/segui")
                .contains("/persone/p/0123456789ab/togli").doesNotContain("/blocca");
        assertThat(page).contains("data-share-path=\"/persone/p/abcdef012345\"");
        assertThat(page).as("il segno della X ha la sua conferma").contains("data-confirm=");
    }

    @Test
    @DisplayName("chi segui già ha «Segui già», che smette con una conferma, e senza la X fra chi segui")
    void someoneYouFollow() {
        PeopleService.Page following = new PeopleService.Page(new PeopleMe(null, "abcdef012345", 0, 1, 0), Tab.FOLLOWING,
                List.of(marco(true, false)), 0, false, "", List.of(), false, false, List.of());
        String page = page(following, null);

        assertThat(page).contains("Segui già").contains("/persone/p/0123456789ab/smetti")
                .doesNotContain("/persone/p/0123456789ab/togli");
        assertThat(page).as("senza nome utente si sceglie dal foglio").contains("data-sheet-open=\"nome\"");
    }

    @Test
    @DisplayName("una lista vuota dice cosa fare, e il foglio del nome si apre dal server")
    void emptyAndTheSheet() {
        String page = page(followers(List.of()), "nome");

        assertThat(page).contains("data-sheet-autoopen").contains("name=\"handle\"").contains("maxlength=\"24\"");
        assertThat(page).contains("Condividi");
    }

    @Test
    @DisplayName("il profilo: un comando solo, e «Blocca» piccolo sotto")
    void theProfile() {
        Map<String, Object> model = new HashMap<>();
        model.put("person", marco(false, true));
        String page = TemplatePages.main("people/profile", model);

        assertThat(page).contains("Marco Rossi").contains("ti segue").contains("Ricambia")
                .contains("/persone/p/0123456789ab/blocca").contains("/persone/p/0123456789ab/togli");
    }

    @Test
    @DisplayName("un profilo bloccato ha solo «Sblocca»")
    void aBlockedProfile() {
        Map<String, Object> model = new HashMap<>();
        model.put("person", new Person(UUID.randomUUID(), "0123456789ab", "Marco", null, false, false, true, null, null));
        String page = TemplatePages.main("people/profile", model);

        assertThat(page).contains("/sblocca").doesNotContain("/segui\"").doesNotContain("/blocca\"");
    }

    @Test
    @DisplayName("chi ha caricato la foto profilo ha la sua foto sulla riga e sul profilo, chi no l'iniziale")
    void theFaceIsTheirPhoto() {
        Person withPhoto = new Person(UUID.randomUUID(), "0123456789ab", "Marco Rossi", "marco.r", false, true, false,
                null, 1765600000L);
        Person without = new Person(UUID.randomUUID(), "ba9876543210", "Elena", null, false, true, false, null, null);

        String list = page(followers(List.of(withPhoto, without)), null);
        assertThat(list).contains("src=\"/persone/p/0123456789ab/foto?v=1765600000\"")
                .doesNotContain("/persone/p/ba9876543210/foto").contains(">E</span>");

        Map<String, Object> model = new HashMap<>();
        model.put("person", withPhoto);
        assertThat(TemplatePages.main("people/profile", model))
                .containsPattern("<img[^>]*follow-face-big[^>]*/persone/p/0123456789ab/foto\\?v=1765600000");
    }
}
