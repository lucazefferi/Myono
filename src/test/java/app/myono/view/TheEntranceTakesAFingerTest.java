package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.view.Cascade.Context;
import app.myono.view.Cascade.El;

/**
 * <b>L'ingresso prende il dito</b> (taglio 10, 27/09): la riga di «Mantieni l'accesso», i collegamenti ai documenti
 * e all'altra porta, la lingua, i pallini del colore, la penna della riga del nome, «Dal profilo» e «dagli
 * obiettivi», la riga della settimana e il comando che porta avanti - chiesti alla cascata ({@link Cascade}), con lo
 * script e senza. La tessera delle discipline la chiede alla cascata {@link TheDisciplineTileIs64Test}; le sue regole
 * con {@code :has()}, che la cascata non valuta, le misura il controllo col dito (skill {@code controllo-ui}).
 *
 * <p>Le verifiche del taglio 10 (27/09) hanno misurato col dito due righe che rispondevano a metà: i due consensi
 * della registrazione, alti 44 e 50 ma con il dito preso su 20 punti (la casella e l'etichetta, non lo spazio fra
 * le due né sopra e sotto: D-4), e le righe degli obiettivi della configurazione, alte 43 con 22 che rispondevano e
 * la casella del browser da 13 (D-5). E la guardia «solo sotto il contenitore» guardava una finestra del foglio
 * che lasciava fuori due regole del taglio (C2).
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

            // I due consensi (D-4): l'etichetta è la riga - alta 44 almeno, senza aria della riga attorno, dal bordo
            // sinistro con la casella sopra, nel suo rientro. Non uno pseudo-elemento: col dito vero di Chromium il
            // click andava al contenitore, e la casella non si spuntava.
            List<El> consent = with(form, "div.checkbox-row");
            assertThat(value(css.winner(consent, "position", context))).isEqualTo("relative");
            assertThat(size(css, consent, "padding-top", context)).isZero();
            assertThat(size(css, consent, "padding-bottom", context)).isZero();
            List<El> label = with(consent, "label");
            assertThat(height(css, label, context)).as("l'etichetta, alta quanto un dito").isGreaterThanOrEqualTo(44);
            assertThat(css.winner(label, "content", context, "::before")).as("niente pseudo-elemento").isNull();
            List<El> box = with(consent, "input");
            assertThat(value(css.winner(box, "position", context))).as("la casella fuori dal flusso, sopra l'etichetta")
                    .isEqualTo("absolute");
            // La casella è da 20 (.checkbox-row input[type="checkbox"], che la cascata non valuta: tiene i nomi degli
            // attributi, non i valori), e il testo le sta a fianco con l'aria di prima.
            assertThat(size(css, label, "padding-left", context)).as("il rientro dell'etichetta copre la casella")
                    .isGreaterThanOrEqualTo(30);
        }
    }

    @Test
    @DisplayName("la configurazione: Avanti 56, la penna 44 per 44, la riga 66, «Dal profilo» e «dagli obiettivi» 44")
    void theSetupTakes44() throws IOException {
        Cascade css = Cascade.app();
        List<El> shell = Cascade.chain("html", "body", "main.app-shell", "div.onboarding", "div.step-body");
        List<El> who = with(with(with(shell, "form.onboarding-form"), "details.onboarding-who"),
                "summary.record-tile.body-row");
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
            assertThat(Cascade.px(css.winner(note, "height", context, "::after"))).isGreaterThanOrEqualTo(44);
            assertThat(css.winner(note, "box-shadow", context).value()).isEqualTo("none");
            List<El> sex = with(with(with(shell, "form.onboarding-form"), "fieldset.programme-kinds.profile-sex"),
                    "label.programme-pill");
            assertThat(height(css, sex, context)).isGreaterThanOrEqualTo(44);

            // Le righe degli obiettivi (D-5): l'etichetta è la riga, alta 44 almeno, e la riga non ha aria sua che
            // non risponde; la casella da 20, come quelle dei consensi, non la 13 del browser.
            List<El> goal = with(with(with(with(with(with(shell, "form#goals-form"), "div.goal-group"),
                    "div.goal-group-body"), "ul.goal-list"), "li.goal"), "label.goal-pick");
            assertThat(height(css, goal, context)).isGreaterThanOrEqualTo(44);
            assertThat(size(css, goal.subList(0, goal.size() - 1), "padding-top", context)).isZero();
            assertThat(size(css, goal.subList(0, goal.size() - 1), "padding-bottom", context)).isZero();
            List<El> tick = with(goal, "input");
            assertThat(size(css, tick, "width", context)).isEqualTo(20);
            assertThat(size(css, tick, "height", context)).isEqualTo(20);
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
        // E le righe degli obiettivi di /goals restano quelle di prima (D-5 è solo della configurazione).
        List<El> goalRow = Cascade.chain("html", "body", "main.app-shell", "form#goals-form", "div#goals-weight.card",
                "ul.goal-list", "li.goal", "label.goal-pick");
        for (Context context : CONTEXTS) {
            assertThat(size(css, goals, "min-height", context)).isNotEqualTo(64);
            assertThat(css.winner(goals, "border", context)).isNull();
            assertThat(css.winner(goals, "border-radius", context)).isNull();
            assertThat(css.winner(goalRow, "min-height", context)).isNull();
            assertThat(size(css, goalRow.subList(0, goalRow.size() - 1), "padding-top", context)).isEqualTo(8);
            assertThat(css.winner(with(goalRow, "input"), "height", context)).isNull();
        }
    }

    /**
     * Ogni regola del taglio sta nella sezione dell'ingresso, e ogni regola della sezione è sotto {@code .onboarding} o
     * {@code .auth} (C2). La sezione va dal titolo «l'accesso e la registrazione» al segno «fine dell'ingresso», tutti e
     * due commenti del foglio: prima la guardia andava dalla prima regola a «Nel tuo profilo», e due regole del taglio
     * - la casella del testo libero degli obiettivi e il divisore del corpo - stavano più giù, fuori dalla guardia
     * (riscritta {@code .goal-text} senza il contenitore, la prova restava verde). E fuori dalla sezione nessuna regola
     * comincia con il contenitore: una regola dell'ingresso scritta altrove sfuggirebbe alla guardia.
     */
    @Test
    @DisplayName("tutte le regole dell'ingresso stanno nella sua sezione, e tutte sotto .onboarding o .auth")
    void everyEntranceRuleIsUnderItsContainer() throws IOException {
        String raw = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/static/css/app.css"));
        int start = raw.indexOf("---------- l'accesso e la registrazione ----------");
        int end = raw.indexOf("---------- fine dell'ingresso ----------");
        assertThat(start).as("il titolo della sezione").isNotNegative();
        assertThat(end).as("il segno della fine").isGreaterThan(start);
        String section = raw.substring(raw.lastIndexOf("/*", start), raw.lastIndexOf("/*", end))
                .replaceAll("(?s)/\\*.*?\\*/", "");
        List<String> inside = selectors(section);
        // Un pavimento, non un conto: erano piu' di 90, e il 04/10 la barra a trattini e' uscita dalla sezione perche' e'
        // diventata di tutta l'app (.dash-progress), con le sue sei regole.
        assertThat(inside).as("le regole della sezione").hasSizeGreaterThan(84);
        for (String selector : inside) {
            assertThat(selector).as("una regola dell'ingresso fuori dal suo contenitore").matches(SCOPED);
        }
        String outside = (raw.substring(0, raw.lastIndexOf("/*", start)) + "\n" + raw.substring(raw.indexOf("*/", end) + 2))
                .replaceAll("(?s)/\\*.*?\\*/", "");
        for (String selector : selectors(outside)) {
            assertThat(selector).as("una regola dell'ingresso fuori dalla sua sezione")
                    .doesNotMatch("^\\.(onboarding|auth)\\s.*");
        }
    }

    /** La guardia prova anche il suo pattern: quello che deve fermare, e quello che deve lasciar passare. */
    @Test
    @DisplayName("la guardia dell'ingresso ferma un selettore senza contenitore e lascia passare quelli sotto")
    void theGuardSeesASelectorWithoutItsContainer() {
        assertThat(".goal-text").doesNotMatch(SCOPED);
        assertThat(".discipline-pick:has(input:checked)").doesNotMatch(SCOPED);
        assertThat(".onboarding-or").doesNotMatch(SCOPED);
        assertThat("main .onboarding .x").doesNotMatch(SCOPED);
        assertThat(".onboarding .goal-text textarea").matches(SCOPED);
        assertThat(".auth .accent-pick:checked + .swatch::after").matches(SCOPED);
        assertThat(".onboarding").matches(SCOPED);
        assertThat(selectors(".a, .b > .c { x: 1 } .d { y: 2 }")).containsExactly(".a", ".b > .c", ".d");
    }

    private static final String SCOPED = "^\\.(onboarding|auth)([\\s.].*)?$";

    /** Ogni selettore delle regole di un pezzo di foglio senza commenti, uno per voce della lista. */
    private static List<String> selectors(String css) {
        List<String> out = new ArrayList<>();
        java.util.regex.Matcher rule = java.util.regex.Pattern.compile("([^{}]+)\\{[^{}]*\\}").matcher(css);
        while (rule.find()) {
            String head = rule.group(1).strip();
            if (head.startsWith("@")) {
                continue;
            }
            for (String selector : head.split(",")) {
                out.add(selector.strip());
            }
        }
        return out;
    }

    /** Il valore che vince, o null se nessuna regola lo dichiara. */
    /**
     * Il livello di una disciplina, nell'ingresso: un campo per riga, niente accanto agli anni (Davide, 28/11: «il passo sui
     * 5k deve stare sotto agli anni non affianco»). Fino ad allora i campi andavano in fila e il passo sul chilometro secco
     * stava accanto a «Da quanti anni».
     */
    @Test
    @DisplayName("il livello della corsa nell'ingresso: ogni campo sulla sua riga, sotto agli anni")
    void theLevelFieldsAreOneUnderTheOther() throws IOException {
        Cascade css = Cascade.app();
        List<El> level = Cascade.chain("html", "body", "main.app-shell", "div.onboarding", "div.step-body",
                "form", "ul.discipline-list.onboarding-disciplines", "li.discipline",
                "div.discipline-body.card", "div.discipline-level");
        for (Context context : CONTEXTS) {
            assertThat(value(css.winner(with(level, "span.discipline-target"), "flex", context)))
                    .as("ogni campo prende la riga intera").isEqualTo("0 0 100%");
        }
    }

    private static String value(Cascade.Winner winner) {
        return winner == null ? null : winner.value();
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
