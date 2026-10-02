package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.view.Cascade.Context;
import app.hybrx.view.Cascade.El;
import app.hybrx.view.Cascade.Winner;

/**
 * <b>Il check-up, la chat e le note prendono il dito</b> (taglio 7, 26/09): ogni comando piccolo delle
 * quattro pagine è largo e alto almeno 44 punti, con lo script e senza, e <b>lo dice la cascata</b>
 * ({@link Cascade}), non l'esistenza di una regola col valore giusto.
 *
 * <p><b>Prima</b>, misurati il 26/09: il salto in fondo alla chat 38×38, i tre intervalli dell'andamento
 * alti 38, il «?» delle testate dove c'era. Ora i segni della testata ({@code +} e «?»), la freccia e la
 * macchina fotografica della chat, il salto, la X di una nota e i tre intervalli. Che a schermo sia così lo
 * misura il controllo col dito (skill {@code controllo-ui}).
 */
class CoachAndChatTakeAFingerTest {

    private static final List<Context> CONTEXTS = List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT);

    @Test
    @DisplayName("la guardia calcola la cascata come il browser")
    void theGuardComputesTheCascade() {
        Cascade.selfCheck();
    }

    @Test
    @DisplayName("i segni della testata, la freccia, la macchina fotografica e il salto: 44 per 44")
    void theChatAndTheHeadingsTake44() throws IOException {
        Cascade css = Cascade.app();
        List<El> chatForm = Cascade.chain("html", "body", "main.app-shell.chat-shell", "div.chat-page", "form.chat-form");
        List<El> memoryTop = Cascade.chain("html", "body", "main.app-shell", "header.page-top.has-sign.has-two-signs");
        List<El> chatTop = Cascade.chain("html", "body", "main.app-shell.chat-shell", "header.page-top.has-sign.chat-top");

        for (Context context : CONTEXTS) {
            square(css, with(chatForm, "button.chat-send"), context);
            square(css, with(chatForm, "label.chat-clip"), context);
            square(css, with(Cascade.chain("html", "body", "main.app-shell.chat-shell", "div.chat-page"),
                    "button.chat-jump"), context);
            square(css, with(with(chatTop, "div.page-top-signs"), "a.page-top-sign"), context);
            // «Conversazioni», in coda alla riga sotto il titolo: 84×20 fino alle verifiche del 27/09.
            square(css, with(with(chatTop, "p.muted"), "a.chat-top-list"), context);
            square(css, with(with(memoryTop, "div.page-top-signs"), "a.page-top-sign"), context);
            square(css, with(with(memoryTop, "details.explain.page-top-explain"), "summary"), context);
        }
    }

    /**
     * I tre bersagli della chat che la prova non vedeva (regole B5, DA-FARE §23; Luca, 02/10, «chat» nell'ordine dei
     * lavori): «Mostra i messaggi precedenti», «Sì»/«No» sotto una proposta, e il collegamento sotto una risposta del
     * coach. I bottoni erano gia' a 44 (misurati: 251,7×44 e 134×44 a 360); il collegamento era una parola sottolineata
     * alta 21,6, e prende il dito con un {@code ::after} alto 44 che non cambia il disegno.
     */
    @Test
    @DisplayName("«Mostra i messaggi precedenti», «Sì»/«No» e il collegamento sotto una risposta: alti 44")
    void theThreeChatTargetsTake44() throws IOException {
        Cascade css = Cascade.app();
        List<El> page = Cascade.chain("html", "body", "main.app-shell.chat-shell", "div.chat-page");
        for (Context context : CONTEXTS) {
            // Larghi quanto la scritta, e la scritta e' una parola o una frase: conta l'altezza.
            tall(css, with(with(page, "p.thread-earlier"), "button.btn.btn-secondary.btn-small"), context);
            List<El> choices = with(with(page, "form.chat-action-choices"), "fieldset");
            tall(css, with(choices, "button.btn.btn-primary.btn-small"), context);
            tall(css, with(choices, "button.btn.btn-secondary.btn-small"), context);

            List<El> link = with(with(with(page, "div.bubble.bubble-coach"), "p.bubble-links"), "a.bubble-link");
            assertThat(css.winner(link, "position", context).value()).as("il collegamento tiene il suo ::after").isEqualTo("relative");
            assertThat(css.winner(link, "position", context, "::after").value()).isEqualTo("absolute");
            assertThat(Cascade.px(css.winner(link, "height", context, "::after"))).as("alto 44").isGreaterThanOrEqualTo(44);
        }
    }

    @Test
    @DisplayName("sulle note il «?» sta accanto al `+`, non sopra, e il titolo lascia il posto a tutti e due")
    void theTwoSignsDoNotOverlap() throws IOException {
        Cascade css = Cascade.app();
        List<El> top = Cascade.chain("html", "body", "main.app-shell", "header.page-top.has-sign.has-two-signs");
        for (Context context : CONTEXTS) {
            int question = px(css, with(with(top, "details.explain.page-top-explain"), "summary"), "right", context);
            int plus = px(css, with(top, "div.page-top-signs"), "right", context);
            assertThat(question - plus).as("il «?» è a sinistra del `+` di almeno 44 punti").isGreaterThanOrEqualTo(44);
            assertThat(px(css, with(top, "h1.page-title"), "padding-right", context))
                    .as("il titolo non passa sotto ai due segni").isGreaterThanOrEqualTo(88);
        }
    }

    @Test
    @DisplayName("la X di una nota: 44 per 44")
    void theNoteXTakes44() throws IOException {
        Cascade css = Cascade.app();
        List<El> x = Cascade.chain("html", "body", "main.app-shell", "div#memory-list", "ul.record-list",
                "li.record-tile.memory-row", "form.record-erase", "button.orb-x");
        for (Context context : CONTEXTS) {
            square(css, x, context);
        }
    }

    @Test
    @DisplayName("i tre intervalli dell'andamento: alti 44, anche nel telefono stretto")
    void theRangesTake44() throws IOException {
        Cascade css = Cascade.ofText(sheet("app.css") + "\n" + sheet("checkin.css"));
        List<El> link = Cascade.chain("html", "body", "main.app-shell", "section#checkup-history.checkin-history",
                "nav.checkin-range", "a");
        for (Context context : CONTEXTS) {
            assertThat(px(css, link, "min-height", context)).isGreaterThanOrEqualTo(44);
        }
    }

    private static String sheet(String name) throws IOException {
        return Files.readString(Path.of("src/main/resources/static/css/" + name), StandardCharsets.UTF_8);
    }

    private static void square(Cascade css, List<El> el, Context context) {
        String name = el.get(el.size() - 1) + " " + context;
        int width = Math.max(size(css, el, "width", context), size(css, el, "min-width", context));
        int height = Math.max(size(css, el, "height", context), size(css, el, "min-height", context));
        assertThat(width).as("%s: largo 44", name).isGreaterThanOrEqualTo(44);
        assertThat(height).as("%s: alto 44", name).isGreaterThanOrEqualTo(44);
        for (String most : List.of("max-width", "max-height")) {
            Integer cap = Cascade.px(css.winner(el, most, context));
            assertThat(cap == null || cap >= 44).as("%s: %s %s", name, most, cap).isTrue();
        }
    }

    private static void tall(Cascade css, List<El> el, Context context) {
        int height = Math.max(size(css, el, "height", context), size(css, el, "min-height", context));
        assertThat(height).as("%s %s: alto 44", el.get(el.size() - 1), context).isGreaterThanOrEqualTo(44);
    }

    private static int size(Cascade css, List<El> el, String property, Context context) {
        Integer px = Cascade.px(css.winner(el, property, context));
        return px == null ? 0 : px;
    }

    private static int px(Cascade css, List<El> el, String property, Context context) {
        Winner winner = css.winner(el, property, context);
        Integer px = Cascade.px(winner);
        assertThat(px).as("%s di %s: «%s»", property, el.get(el.size() - 1),
                winner == null ? null : winner.value() + " da " + winner.selector()).isNotNull();
        return px;
    }

    private static List<El> with(List<El> chain, String spec) {
        List<El> out = new java.util.ArrayList<>(chain);
        out.add(El.of(spec));
        return out;
    }
}
