package app.myono.util;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Il cookie del tema ha cambiato nome con l'app, il 12/11: da {@code hybrx_look} a {@code myono_look}. Cambiarlo e
 * basta avrebbe rimesso a tutti la tavolozza di partenza sulla pagina d'ingresso, che è il difetto per cui il cookie
 * esiste («quando faccio logout devo mantenere lo stesso tema»). Il nome di prima si legge ancora, quando il nuovo manca.
 */
class TheLookSurvivesTheNewNameTest {

    private static MockHttpServletRequest with(Cookie... cookies) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setCookies(cookies);
        return request;
    }

    @Test
    @DisplayName("il tema scritto con il nome di prima si legge ancora, e si sa che va riscritto")
    void theOldNameIsStillRead() {
        MockHttpServletRequest request = with(new Cookie("hybrx_look", "dark.neon"));

        assertThat(LookCookie.read(request)).map(look -> look.accent().id()).contains("neon");
        assertThat(LookCookie.onlyUnderTheOldName(request)).isTrue();
    }

    @Test
    @DisplayName("con tutti e due vale il nuovo, e non c'è niente da riscrivere")
    void theNewNameWins() {
        MockHttpServletRequest request = with(
                new Cookie("hybrx_look", "dark.neon"), new Cookie("myono_look", "dark.tiffany"));

        assertThat(LookCookie.read(request)).map(look -> look.accent().id()).contains("tiffany");
        assertThat(LookCookie.onlyUnderTheOldName(request)).isFalse();
        assertThat(LookCookie.onlyUnderTheOldName(new MockHttpServletRequest())).isFalse();
    }

    @Test
    @DisplayName("il vecchio si butta con lo stesso percorso con cui era stato scritto, o il browser non lo trova")
    void theOldNameIsDroppedWhereItWasWritten() {
        MockHttpServletResponse response = new MockHttpServletResponse();

        LookCookie.forgetTheOldName(response);

        Cookie gone = response.getCookie("hybrx_look");
        assertThat(gone.getMaxAge()).isZero();
        assertThat(gone.getPath()).isEqualTo("/");
        assertThat(gone.getSecure()).as("un cookie che cancella è Secure sempre: non costa niente (13/11, SpotBugs)").isTrue();
    }
}
