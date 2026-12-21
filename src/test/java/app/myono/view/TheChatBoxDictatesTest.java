package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>La casella della chat ha il suo microfono</b> (21/12, Luca: «manca il bottone del microfono, c'è solo quello della
 * conversazione live»). Fino ad allora si dettava solo dal microfono della barra delle azioni del «+», e nella casella c'erano
 * la chat vocale e la macchina fotografica.
 *
 * <p>È il microfono di casa ({@code button[data-dictate]}): il modulo di {@code app.js} detta nella casella che trova nello
 * stesso contenitore del bottone, quindi il bottone sta nel modulo della chat, fratello della casella, e non dentro un
 * contenitore suo.
 */
class TheChatBoxDictatesTest {

    @Test
    @DisplayName("nel modulo della chat c'è il microfono che detta, fratello della casella, ultimo prima della freccia")
    void theBoxHasItsMicrophone() throws Exception {
        String page = CoachPages.render(new CoachPages.Chat().get("/chat", Map.of()));
        String form = TemplatePages.element(page, "class=\"chat-form");

        assertThat(form).contains("<textarea name=\"message\" id=\"chat-input\"");
        int mic = form.indexOf("class=\"chat-mic\" data-dictate hidden");
        assertThat(mic).as("il microfono è nel modulo").isPositive();
        String micTag = TemplatePages.element(form, "class=\"chat-mic\"");
        assertThat(micTag).contains("aria-label=\"Detta\"").contains("data-listening-label=\"Smetti di dettare\"");
        String between = form.substring(form.indexOf("id=\"chat-input\""), mic);
        for (String tag : new String[] {"div", "span", "label", "p"}) {
            assertThat(count(between, "<" + tag + "[ >]")).as("niente <%s> aperto attorno al microfono: lo script cerca la "
                    + "casella nel genitore", tag).isEqualTo(count(between, "</" + tag + ">"));
        }
        assertThat(mic).as("la fila è foto, chat vocale, microfono, freccia (21/12)")
                .isGreaterThan(form.indexOf("class=\"chat-clip"))
                .isLessThan(form.indexOf("class=\"chat-send\""));
    }

    @Test
    @DisplayName("il microfono è un tondo come la chat vocale, non un bottone di metallo, e in chat vocale si nasconde")
    void theMicrophoneIsTheVoiceChatsTwin() throws java.io.IOException {
        Cascade css = Cascade.app();
        java.util.List<Cascade.El> mic = Cascade.chain("html", "body", "main.app-shell", "form.chat-form", "button.chat-mic");
        java.util.List<Cascade.El> inVoice =
                Cascade.chain("html", "body", "main.app-shell", "form.chat-form.is-voice", "button.chat-mic");

        assertThat(css.winner(mic, "background", Cascade.Context.PHONE).value()).isEqualTo("var(--field)");
        assertThat(css.winner(mic, "border-radius", Cascade.Context.PHONE).value()).isEqualTo("50%");
        assertThat(css.winner(inVoice, "display", Cascade.Context.PHONE).value()).isEqualTo("none");
    }

    private static long count(String text, String regex) {
        return java.util.regex.Pattern.compile(regex).matcher(text).results().count();
    }
}
