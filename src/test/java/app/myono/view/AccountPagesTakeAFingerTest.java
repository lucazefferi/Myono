package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.view.Cascade.Context;
import app.myono.view.Cascade.El;

/**
 * <b>Le pagine dell'account prendono il dito</b> (taglio 9, 27/09): il segno della foto nella testata del
 * profilo, «Esci» (un bottone a forma di riga), le pastiglie dei fogli, «Oppure apri il menu» sulla pagina che
 * non c'è, e la X dei fogli - 44 punti almeno, con lo script e senza, chiesti alla cascata ({@link Cascade}) e
 * non all'esistenza di una regola. Che a schermo sia così lo misura il controllo col dito (skill
 * {@code controllo-ui}).
 */
class AccountPagesTakeAFingerTest {

    private static final List<Context> CONTEXTS = List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT);

    @Test
    @DisplayName("la guardia calcola la cascata come il browser")
    void theGuardComputesTheCascade() {
        Cascade.selfCheck();
    }

    @Test
    @DisplayName("il segno della foto, «Esci», le pastiglie, «apri il menu»: 44 almeno")
    void theSmallCommandsTake44() throws IOException {
        Cascade css = Cascade.app();
        List<El> profileTop = Cascade.chain("html", "body", "main.app-shell", "header.page-top.has-sign.profile-top");
        List<El> logout = Cascade.chain("html", "body", "main.app-shell", "section#account-righe",
                "div.card.profile-rows", "ul.record-list", "li.record-tile.body-row", "form.record-open-form",
                "button.record-open");
        List<El> pill = Cascade.chain("html", "body", "main.app-shell", "dialog#tipo.checkin-dialog[id][open]",
                "form.checkin-form", "div.record-sheet-body", "fieldset.programme-kinds.profile-picks",
                "label.programme-pill");
        List<El> sex = Cascade.chain("html", "body", "main.app-shell", "dialog#eta.checkin-dialog[id][open]",
                "form.checkin-form", "div.record-sheet-body", "fieldset.programme-kinds.profile-sex",
                "label.programme-pill");
        List<El> menu = Cascade.chain("html", "body", "main.app-shell", "section.error-page", "label.error-page-menu");
        for (Context context : CONTEXTS) {
            square(css, with(with(profileTop, "div.page-top-signs"), "a.page-top-sign"), context);
            tall(css, logout, context);
            tall(css, pill, context);
            tall(css, sex, context);
            tall(css, menu, context);
        }
    }

    @Test
    @DisplayName("la X di un foglio dell'account: 44 per 44")
    void theSheetXTakes44() throws IOException {
        Cascade css = Cascade.ofText(sheet("app.css") + "\n" + sheet("checkin.css"));
        for (String id : List.of("corpo", "elimina-dati", "elimina")) {
            List<El> x = Cascade.chain("html", "body", "main.app-shell", "dialog#" + id + ".checkin-dialog[id][open]",
                    "form.checkin-form", "header.checkin-dialog-head", "a.orb-x");
            for (Context context : CONTEXTS) {
                square(css, x, context);
            }
        }
    }

    /**
     * «Come li usiamo», in coda alla frase su di chi sono i dati di {@code /connections}, era alto una riga di
     * testo e a 360 andava a capo in due pezzi di 19 punti: il dito al centro della sua scatola cadeva fra i due
     * (verifiche del taglio 9, 27/09). Non va a capo, e il bersaglio è uno pseudo-elemento da 44 che non cambia la
     * frase.
     */
    @Test
    @DisplayName("«Come li usiamo»: una parola sola, e 44 punti di bersaglio")
    void theHowWeUseItLinkTakes44() throws IOException {
        Cascade css = Cascade.app();
        List<El> link = Cascade.chain("html", "body", "main.app-shell", "p.health-privacy-line", "span", "a");
        for (Context context : CONTEXTS) {
            assertThat(css.winner(link, "white-space", context).value()).isEqualTo("nowrap");
            assertThat(css.winner(link, "position", context).value()).isEqualTo("relative");
            assertThat(css.winner(link, "position", context, "::after").value()).isEqualTo("absolute");
            assertThat(Cascade.px(css.winner(link, "height", context, "::after"))).isGreaterThanOrEqualTo(44);
        }
    }

    @Test
    @DisplayName("il valore a destra di una riga del profilo ha un tetto: il nome resta il primo")
    void theValueLeavesRoomForTheName() throws IOException {
        Cascade css = Cascade.app();
        List<El> state = Cascade.chain("html", "body", "main.app-shell", "section#corpo-righe", "div.card.profile-rows",
                "ul.record-list", "li.record-tile.body-row", "a.record-open", "span.record-state");
        for (Context context : CONTEXTS) {
            Cascade.Winner cap = css.winner(state, "max-width", context);
            assertThat(cap).as("un massimo sul valore").isNotNull();
            assertThat(cap.value()).isEqualTo("42%");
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
    }

    private static void tall(Cascade css, List<El> el, Context context) {
        String name = el.get(el.size() - 1) + " " + context;
        int height = Math.max(size(css, el, "height", context), size(css, el, "min-height", context));
        assertThat(height).as("%s: alto 44", name).isGreaterThanOrEqualTo(44);
    }

    private static int size(Cascade css, List<El> el, String property, Context context) {
        Integer px = Cascade.px(css.winner(el, property, context));
        return px == null ? 0 : px;
    }

    private static List<El> with(List<El> chain, String spec) {
        List<El> out = new ArrayList<>(chain);
        out.add(El.of(spec));
        return out;
    }
}
