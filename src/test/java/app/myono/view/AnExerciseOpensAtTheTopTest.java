package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * An exercise of the workout opens in one place only (28/12, Davide, with a video of the page landing halfway through the
 * exercise he had tapped: «Ogni esercizio deve aprirsi con questa vista, non casuale»): its card right under the running one.
 *
 * <p>Seen in Chromium with a real finger, seven openings in a row at 430 points: before, the name was covered every time, the
 * top of the card from 95 to 582 points under the running card; now it is always 16 points below it, with the rest on
 * too, and at 360 in Bento. Here stay the shapes that behaviour leans on.
 */
class AnExerciseOpensAtTheTopTest {

    private static String between(String code, String from, String to) {
        int start = code.indexOf(from);
        assertThat(start).as(from).isNotNegative();
        int end = code.indexOf(to, start);
        assertThat(end).as(to).isPositive();
        return code.substring(start, end);
    }

    @Test
    @DisplayName("aprire un esercizio chiude gli altri e porta la sua carta in cima, sotto «In esecuzione»")
    void openingOnePutsItsCardAtTheTop() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        String accordion = between(code, "card.matches('details.session-exercise')", "}, true);");
        assertThat(accordion.indexOf("other.open = false"))
                .as("prima si chiudono le altre: la misura giusta è quella dopo")
                .isPositive().isLessThan(accordion.indexOf("window.myonoExerciseOnTop(card);"));

        String place = between(code, "window.myonoExerciseOnTop = function (card)", "function scarto(");
        assertThat(place).as("si torna anche verso l'alto").doesNotContain("Math.max")
                .contains("behavior: 'instant'").contains("requestAnimationFrame(place)");
    }

    @Test
    @DisplayName("la carta ferma e il recupero contano fra i limiti dello schermo")
    void theCardsThatStandStillAreCounted() throws IOException {
        String limits = between(ScriptSource.code(ScriptSource.APP), "function limiti(scorre)", "window.myonoExerciseOnTop");
        assertThat(limits).contains(".session-top.is-running").contains("running.offsetHeight")
                .contains("[data-rest-timer]:not([hidden])");
    }

    @Test
    @DisplayName("la regola generale delle pieghe lascia stare gli esercizi, e il successivo si apre nello stesso posto")
    void thereIsOnePlaceForAnExercise() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        assertThat(between(code, "piega.tagName !== 'DETAILS'", "seguiDopo(piega"))
                .as("due regole sulla stessa carta se la contendevano").contains("piega.matches('.session-exercise')");
        assertThat(between(code, ".session-exercise[data-next-exercise]", "})();"))
                .contains("window.myonoExerciseOnTop(prossima);").doesNotContain("scrollTo");
    }
}
