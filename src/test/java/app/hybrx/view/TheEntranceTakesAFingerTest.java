package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.view.Cascade.Context;
import app.hybrx.view.Cascade.El;

/**
 * <b>L'ingresso prende il dito</b> (taglio 10, 27/09): la riga di «Mantieni l'accesso», i collegamenti ai documenti
 * e all'altra porta, la lingua, i pallini del colore, la penna della riga del nome, «Nel tuo profilo», la riga
 * della settimana e il comando che porta avanti - chiesti alla cascata ({@link Cascade}), con lo script e senza.
 * Le tessere delle discipline hanno regole con {@code :has()}, che la cascata non valuta: le misura il controllo
 * col dito (skill {@code controllo-ui}).
 */
class TheEntranceTakesAFingerTest {

    private static final List<Context> CONTEXTS = List.of(Context.PHONE, Context.PHONE_WITHOUT_SCRIPT);

    @Test
    @DisplayName("l'accesso e la registrazione: 44 almeno, la riga 64, il bottone 56")
    void theSignInAndSignUpTake44() throws IOException {
        Cascade css = Cascade.app();
        List<El> auth = Cascade.chain("html", "body", "main.app-shell.auth");
        List<El> form = with(auth, "form.auth-form");
        for (Context context : CONTEXTS) {
            assertThat(height(css, with(form, "label.auth-remember"), context)).isGreaterThanOrEqualTo(64);
            assertThat(height(css, with(form, "button.btn.btn-primary.auth-go"), context)).isGreaterThanOrEqualTo(56);
            assertThat(height(css, with(with(auth, "p.auth-other"), "a"), context)).isGreaterThanOrEqualTo(44);
            assertThat(height(css, with(with(auth, "p.lang-switch.auth-lang"), "a"), context)).isGreaterThanOrEqualTo(44);
            assertThat(height(css, with(with(form, "p.auth-consent-links"), "a"), context)).isGreaterThanOrEqualTo(44);
            // Il pallino da 34 e il suo bersaglio da 44: la misura più il margine interno, per lato.
            List<El> swatch = with(with(form, "div.pick-row.accent-choice"), "label.swatch.swatch-pink");
            int side = size(css, swatch, "width", context) + size(css, swatch, "padding-left", context)
                    + size(css, swatch, "padding-right", context);
            assertThat(size(css, swatch, "width", context)).isEqualTo(34);
            assertThat(side).isGreaterThanOrEqualTo(44);
        }
    }

    @Test
    @DisplayName("la configurazione: Avanti 56, la penna 44 per 44, le righe 66, «Nel tuo profilo» 44")
    void theSetupTakes44() throws IOException {
        Cascade css = Cascade.app();
        List<El> shell = Cascade.chain("html", "body", "main.app-shell", "div.onboarding", "div.step-body");
        List<El> who = with(with(with(shell, "form.onboarding-form"), "details.onboarding-who"),
                "summary.record-tile.body-row");
        List<El> week = with(with(with(with(with(shell, "form.onboarding-close"), "div.card.profile-rows.onboarding-week"),
                "ul.record-list"), "li.record-tile.body-row"), "button.record-open");
        List<El> note = with(with(with(with(shell, "form.onboarding-close"), "p.setup-note"), "span"),
                "button.onboarding-note-link");
        for (Context context : CONTEXTS) {
            assertThat(height(css, with(shell, "a.btn.btn-primary.btn-block.onboarding-go"), context))
                    .isGreaterThanOrEqualTo(56);
            assertThat(height(css, with(with(shell, "div.onboarding-nav"), "a.btn.btn-quiet.onboarding-back"), context))
                    .isGreaterThanOrEqualTo(56);
            assertThat(height(css, with(who, "span.record-open"), context)).isGreaterThanOrEqualTo(66);
            List<El> pen = with(with(who, "span.record-open"), "span.onboarding-who-pen");
            assertThat(height(css, pen, context)).isGreaterThanOrEqualTo(44);
            assertThat(size(css, pen, "width", context)).isGreaterThanOrEqualTo(44);
            assertThat(height(css, week, context)).isGreaterThanOrEqualTo(66);
            assertThat(css.winner(week, "box-shadow", context).value()).as("la riga non e' una tessera metallica")
                    .isEqualTo("none");
            assertThat(Cascade.px(css.winner(note, "height", context, "::after"))).isGreaterThanOrEqualTo(44);
            assertThat(css.winner(note, "box-shadow", context).value()).isEqualTo("none");
            List<El> sex = with(with(with(shell, "form.onboarding-form"), "fieldset.programme-kinds.profile-sex"),
                    "label.programme-pill");
            assertThat(height(css, sex, context)).isGreaterThanOrEqualTo(44);
        }
    }

    /**
     * Le tessere delle discipline non escono dalla configurazione: {@code /goals} monta lo stesso elenco con le stesse
     * classi, e una regola scritta per il mock 42 senza {@code .onboarding} davanti la ridisegnerebbe (mutazione 18
     * del piano). La riga di {@code /goals} resta la riga di prima: nessuna altezza da 64, nessun bordo.
     */
    @Test
    @DisplayName("le tessere del mock 42 non toccano /goals, che usa le stesse classi")
    void theTilesStayInTheSetup() throws IOException {
        Cascade css = Cascade.app();
        List<El> goals = Cascade.chain("html", "body", "main.app-shell", "form#goals-form",
                "details#disciplines.card.card-fold.discipline-card", "ul.discipline-list", "li.discipline",
                "label.discipline-pick");
        for (Context context : CONTEXTS) {
            assertThat(size(css, goals, "min-height", context)).isNotEqualTo(64);
            assertThat(css.winner(goals, "border", context)).isNull();
            assertThat(css.winner(goals, "border-radius", context)).isNull();
        }
        // E la sezione dell'ingresso nel foglio di stile ha solo regole sotto .onboarding o .auth.
        String sheet = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"))
                .replaceAll("(?s)/\\*.*?\\*/", "");
        String section = sheet.substring(sheet.indexOf(".auth .brand.auth-mark"),
                sheet.indexOf(".onboarding .setup-note button.onboarding-note-link::after"));
        java.util.regex.Matcher rule = java.util.regex.Pattern.compile("([^{}]+)\\{[^{}]*\\}").matcher(section);
        while (rule.find()) {
            for (String selector : rule.group(1).split(",")) {
                assertThat(selector.strip()).as("una regola dell'ingresso fuori dal suo contenitore")
                        .matches("^\\.(onboarding|auth)([\\s.].*)?$");
            }
        }
    }

    private static int height(Cascade css, List<El> el, Context context) {
        return Math.max(size(css, el, "height", context), size(css, el, "min-height", context));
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
