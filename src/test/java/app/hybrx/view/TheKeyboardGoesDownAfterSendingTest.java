package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Dopo l'invio in chat la tastiera del telefono si chiude (Luca, 12/10: <i>«una volta che ho finito di scrivere e
 * premo invio la tastiera deve sparire così libera spazio alla chat e vedo più messaggi»</i>).
 *
 * <p><b>Prima.</b> Safari non dà il fuoco al bottone toccato: la casella lo teneva dopo l'invio, e la tastiera
 * restava aperta sopra la conversazione. Visto in Chromium con il tocco e il bottone che non prende il fuoco, come
 * su iPhone: dopo l'invio l'elemento attivo era ancora {@code #chat-input}.
 *
 * <p><b>È una guardia sul sorgente, detta tale</b>: il fuoco si vede a runtime, e la verifica è quella nel browser
 * (telefono: il fuoco esce; computer: resta). Qui si tiene la forma: nel gestore della partenza della domanda la
 * casella perde il fuoco, e solo con un dito ({@code pointer: coarse}) - sul computer si scrive la domanda dopo.
 */
class TheKeyboardGoesDownAfterSendingTest {

    @Test
    @DisplayName("alla partenza di una domanda, sul telefono, la casella della chat perde il fuoco")
    void theBoxLetsGoOfTheFocus() throws IOException {
        String body = ScriptSource.handler(ScriptSource.code(ScriptSource.APP), "htmx:beforeRequest", "\"chat-form\"");
        assertThat(body).as("il gestore della partenza della chat").isNotEmpty();
        assertThat(Pattern.compile("if \\(input && window\\.matchMedia\\(\"\\(pointer: coarse\\)\"\\)\\.matches\\) \\{\\s*"
                + "input\\.blur\\(\\);\\s*\\}").matcher(body).find())
                .as("input.blur() solo con un dito").isTrue();
    }
}
