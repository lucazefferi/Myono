package app.myono.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * A new user's row says the phone and whether it is the site or the app. Davide, 01/01: «Android» read as the Android app for
 * someone who signed up from the site on an Android phone.
 */
class ANewUserSaysSiteOrAppTest {

    private static AdminUsersPage.Line line(String phone, String seenOn) {
        return new AdminUsersPage.Line(UUID.randomUUID(), "Saverio", "s@example.com", AdminUsersPage.Who.ATHLETE, null,
                null, null, null, null, 0, 0, 0L, "21:03", seenOn, 0, "21:03", phone, false, false, false);
    }

    @Test
    @DisplayName("iscritto da un Android e entrato dal sito: «Android · sito»")
    void anAndroidOnTheSite() {
        assertThat(line("ANDROID", "WEB").deviceKey()).isEqualTo("admin.users.seenOn.ANDROID");
        assertThat(line("ANDROID", "WEB").viaKey()).isEqualTo("admin.users.via.web");
    }

    @Test
    @DisplayName("entrato dall'app: «Android · app», anche senza il telefono dell'iscrizione")
    void anAndroidInTheApp() {
        assertThat(line("ANDROID", "ANDROID").viaKey()).isEqualTo("admin.users.via.app");
        assertThat(line(null, "ANDROID").deviceKey()).isEqualTo("admin.users.seenOn.ANDROID");
        assertThat(line(null, "ANDROID").viaKey()).isEqualTo("admin.users.via.app");
    }

    @Test
    @DisplayName("dal computer resta «Web app», e senza accessi resta il solo telefono")
    void theRestStaysAsItWas() {
        assertThat(line(null, "WEB").deviceKey()).isEqualTo("admin.users.seenOn.WEB");
        assertThat(line(null, "WEB").viaKey()).isNull();
        assertThat(line("IPHONE", null).viaKey()).isNull();
        assertThat(line(null, null).deviceKey()).isNull();
    }
}
