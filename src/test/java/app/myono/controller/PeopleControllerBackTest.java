package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** A people form goes back to the people page or the profile, never to an address the form made up. */
class PeopleControllerBackTest {

    @Test
    @DisplayName("si torna a «Persone» con la sua scheda e la sua pagina, o al profilo")
    void backIsThePeoplePageOrTheProfile() {
        assertThat(PeopleController.backOf("/persone", "abc")).isEqualTo("/persone");
        assertThat(PeopleController.backOf("/persone?tab=segui&pagina=2", "abc")).isEqualTo("/persone?tab=segui&pagina=2");
        assertThat(PeopleController.backOf("https://example.com", "abc")).isEqualTo("/persone/p/abc");
        assertThat(PeopleController.backOf("//example.com/persone", "abc")).isEqualTo("/persone/p/abc");
        assertThat(PeopleController.backOf("/persone/../logout", "abc")).isEqualTo("/persone/p/abc");
        assertThat(PeopleController.backOf("/persone?q=a\r\nSet-Cookie:x", "abc")).isEqualTo("/persone/p/abc");
        assertThat(PeopleController.backOf(null, "abc")).isEqualTo("/persone/p/abc");
    }
}
