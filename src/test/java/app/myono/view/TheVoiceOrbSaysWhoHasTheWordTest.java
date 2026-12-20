package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.PlanInForce;
import app.myono.security.AdminAccounts;
import app.myono.service.TestPlans;
import app.myono.service.VoiceChat;

/**
 * <b>Il globo della chat vocale dice chi ha la parola, e si muove senza far muovere niente da leggere</b> (25/11).
 *
 * <p>Luca, vista la prima barra, che lo stato lo diceva con un puntino da otto punti: <i>«rendi la gui e l'animazione di
 * chat vocale più figa»</i>. Ora un tondo da 56 con cinque barrette e tre movimenti: svelte con un anello che si allarga
 * mentre il telefono ascolta, puntini che passano l'onda mentre il coach pensa, larghe e lente nel colore di dettaglio
 * mentre parla; e un battito a ogni parola capita.
 *
 * <p>Com'è a schermo si è guardato nel browser, nei due stili. Qui le regole di casa che il disegno non deve perdere: si
 * animano solo {@code transform} e {@code opacity}; con «riduci movimento» niente; nessun alone fuori da Galassia, dove il
 * globo è vetro come ogni pieno; le parole - lo stato, quello che si è capito - non si animano mai; e l'anello resta dentro
 * alla casella (una volta e mezza il tondo: il doppio, quello del microfono che detta, usciva dal bordo).
 */
class TheVoiceOrbSaysWhoHasTheWordTest {

    private static final Path SHEET = Path.of("src/main/resources/static/css/app.css");

    /** Il foglio senza commenti, con i fine riga di ogni macchina. */
    private static String sheet() throws IOException {
        return Files.readString(SHEET, StandardCharsets.UTF_8).replace("\r\n", "\n").replaceAll("(?s)/\\*.*?\\*/", "");
    }

    /** Le dichiarazioni di ogni regola il cui selettore contiene {@code name}, una dopo l'altra. */
    private static String rulesNaming(String css, String name) {
        StringBuilder found = new StringBuilder();
        Matcher rule = Pattern.compile("([^{}]+)\\{([^{}]*)\\}").matcher(css);
        while (rule.find()) {
            if (rule.group(1).contains(name)) {
                found.append(rule.group(1).strip()).append(" { ").append(rule.group(2).strip()).append(" }\n");
            }
        }
        return found.toString();
    }

    @Test
    @DisplayName("la barra porta il globo con le sue cinque barrette, ed è solo un disegno: lo stato lo dice la frase")
    void theBarCarriesTheOrb() {
        String page = CoachPages.render(new CoachPages.Chat()
                .voice(new VoiceChat(TestPlans.on(PlanInForce.PRO), AdminAccounts.none(), "plans")).get("/chat", Map.of()));
        String orb = TemplatePages.element(page, "data-voice-orb");

        assertThat(orb).contains("class=\"chat-voice-orb\"").contains("aria-hidden=\"true\"");
        assertThat(orb.split("<span></span>", -1)).as("cinque barrette").hasSize(6);
        assertThat(page).doesNotContain("chat-voice-dot");
        assertThat(TemplatePages.element(page, "data-voice-status")).as("lo stato, a parole").contains("role=\"status\"");
    }

    @Test
    @DisplayName("un movimento per stato: ascolta, pensa, parla; e fuori dagli stati il globo è fermo")
    void oneMovementPerState() throws IOException {
        String css = sheet();
        String listening = rulesNaming(css, ".chat-voice-bar[data-state=\"listening\"] .chat-voice-orb");
        String thinking = rulesNaming(css, ".chat-voice-bar[data-state=\"thinking\"] .chat-voice-orb");
        String speaking = rulesNaming(css, ".chat-voice-bar[data-state=\"speaking\"] .chat-voice-orb");

        assertThat(listening).contains("background: var(--accent);").contains("animation: voice-bar")
                .as("e l'anello che si allarga").contains("::after { animation: voice-ring");
        assertThat(thinking).contains("animation: voice-think").doesNotContain("voice-ring");
        assertThat(speaking).contains("background: var(--accent-2);").contains("color: var(--on-accent-2);")
                .contains("animation: voice-bar").as("niente anello: il microfono è chiuso").doesNotContain("voice-ring");
        assertThat(rulesNaming(css, ".chat-voice-orb > span")).as("ogni barretta col suo passo").contains(":nth-child(5)");
        assertThat(css).as("senza uno stato, fermo: nessuna animazione sulla regola di base")
                .containsPattern("(?m)^\\.chat-voice-orb > span \\{[^}]*transform: scaleY\\(\\.2\\);[^}]*\\}")
                .doesNotContainPattern("(?m)^\\.chat-voice-orb > span \\{[^}]*animation[^}]*\\}");
    }

    @Test
    @DisplayName("si muovono solo transform e opacity, e con «riduci movimento» niente")
    void onlyTransformAndOpacityMove() throws IOException {
        String css = sheet();
        for (String name : new String[] {"voice-in", "voice-ring", "voice-bar", "voice-think"}) {
            Matcher frames = Pattern.compile("@keyframes " + name + " \\{((?:[^{}]*\\{[^{}]*\\})+)\\s*\\}").matcher(css);
            assertThat(frames.find()).as("@keyframes %s", name).isTrue();
            Matcher declared = Pattern.compile("([a-z-]+)\\s*:").matcher(frames.group(1).replaceAll("[0-9.%, ]+\\{", "{"));
            while (declared.find()) {
                assertThat(declared.group(1)).as("in @keyframes %s", name).isIn("transform", "opacity");
            }
        }
        int reduced = css.indexOf("@media (prefers-reduced-motion: reduce) {\n  .chat-voice-bar:not([hidden]),");
        assertThat(reduced).as("il blocco di «riduci movimento» della barra").isPositive();
        String still = css.substring(reduced, css.indexOf(".chat-voice-status", reduced));
        assertThat(still).contains(".chat-voice-bar[data-state] .chat-voice-orb > span,")
                .contains(".chat-voice-bar[data-state] .chat-voice-orb::after { animation: none; }")
                .as("ferme ma alte, così il colore non è l'unico segno").contains("transform: scaleY(.6);");
        assertThat(rulesNaming(css, ".chat-voice-status") + rulesNaming(css, ".chat-voice-heard"))
                .as("le parole non hanno un movimento loro").doesNotContain("animation").doesNotContain("transition");
        assertThat(rulesNaming(css, ".chat-voice-orb")).as("i colori del tondo cambiano di colpo: una sfumatura si ridipinge")
                .doesNotContain("transition");
    }

    /**
     * Chiesto alla cascata, non al foglio (revisione del 25/11): le regole del blocco «riduci movimento» c'erano, e
     * perdevano. Quelle che accendono un movimento nominano lo stato e pesano (0,3,1); quelle che lo spengono, scritte
     * senza lo stato, pesavano (0,2,1): barrette e anello continuavano a muoversi per chi aveva chiesto meno movimento, e
     * la prova di sopra, che cercava le frasi, restava verde. Qui il blocco si mette nel foglio come se la richiesta ci
     * fosse, e si guarda chi vince.
     */
    @Test
    @DisplayName("con «riduci movimento» vince «fermo», in ogni stato: barrette e anello, alla cascata")
    void withReducedMotionStillWins() throws IOException {
        String css = sheet();
        String head = "@media (prefers-reduced-motion: reduce) {";
        int start = css.indexOf(head + "\n  .chat-voice-bar:not([hidden]),");
        int end = css.indexOf("\n}", start);
        assertThat(start).isPositive();
        Cascade asked = Cascade.ofText(css.substring(0, start) + css.substring(start + head.length(), end) + css.substring(end + 2));
        Cascade plain = Cascade.ofText(css);

        for (String state : List.of("listening", "thinking", "speaking")) {
            List<Cascade.El> orb = List.of(Cascade.El.of("form.chat-form.is-voice"),
                    Cascade.El.of("div.chat-voice-bar[data-state=" + state + "]"), Cascade.El.of("span.chat-voice-orb"));
            List<Cascade.El> stick = List.of(orb.get(0), orb.get(1), orb.get(2), Cascade.El.of("span"));

            assertThat(plain.winner(stick, "animation", Cascade.Context.PHONE).value()).as("%s, di solito", state)
                    .startsWith("voice-");
            assertThat(asked.winner(stick, "animation", Cascade.Context.PHONE).value()).as("%s, le barrette", state)
                    .isEqualTo("none");
            Cascade.Winner ring = asked.winner(orb, "animation", Cascade.Context.PHONE, "::after");
            assertThat(ring == null ? "none" : ring.value()).as("%s, l'anello", state).isEqualTo("none");
        }
    }

    @Test
    @DisplayName("nessun alone fuori da Galassia, dove il globo è vetro come ogni pieno: accento mentre ascolta, dettaglio mentre parla")
    void inGalassiaTheOrbIsGlass() throws IOException {
        String css = sheet();
        String bento = rulesNaming(css.substring(0, css.indexOf(":root[data-style=\"galassia\"]")), ".chat-voice");
        assertThat(bento).as("in Bento nessuna ombra sul globo").doesNotContain("box-shadow: 0 0").doesNotContain("drop-shadow");

        int glass = css.indexOf(":root[data-style=\"galassia\"] .btn-primary:not(:disabled),");
        String list = css.substring(glass, css.indexOf('{', glass));
        assertThat(list).contains(":root[data-style=\"galassia\"] .chat-voice-bar[data-state=\"listening\"] .chat-voice-orb")
                .contains(":root[data-style=\"galassia\"] .chat-voice-bar[data-state=\"speaking\"] .chat-voice-orb");
        assertThat(css).contains(
                ":root[data-style=\"galassia\"] .chat-voice-bar[data-state=\"speaking\"] .chat-voice-orb,\n"
                + ":root[data-style=\"bento\"] .chat-voice-bar[data-state=\"speaking\"] .chat-voice-orb { --vetro: var(--accent-2); --on-vetro: var(--on-detail-fill); }");
    }

    @Test
    @DisplayName("a ogni parola capita il globo ha un battito, che non parte con «riduci movimento» né sopra a quello di prima")
    void theOrbBeatsAtEveryWord() throws IOException {
        String code = ScriptSource.code(ScriptSource.APP);
        assertThat(ScriptSource.function(code, "heardInVoiceChat")).contains("beatTheOrb();");
        assertThat(ScriptSource.function(code, "beatTheOrb"))
                .contains("orb.getAnimations().length")
                .contains("window.matchMedia('(prefers-reduced-motion: reduce)').matches")
                .contains("{ duration: 120, easing: 'ease-out' }");
    }
}
