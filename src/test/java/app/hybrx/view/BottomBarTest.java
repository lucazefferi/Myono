package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The bottom bar must not be able to go lopsided or inert again.
 *
 * <p>Two defects lived in the same decision — a microphone {@code <button>} hidden until script
 * confirmed the browser could transcribe. The bar was five fixed grid columns wide, and a
 * {@code display:none} grid item vacates its column instead of collapsing it, so on every page
 * without a chat field the four icons packed to the left and left an empty column on the right.
 * And where the button did appear without a chat field to dictate into, the script returned early,
 * so it was there and did nothing at all when tapped.
 *
 * <p>Both fixes are properties of two files rather than of any Java class, which is why this test
 * reads them. A future change that hides the control again, drops its {@code href}, or pins the bar
 * back to a fixed number of columns brings one of the two defects back with it, and nothing else in
 * the suite would notice.
 */
class BottomBarTest {

    private static final Path LAYOUT = Path.of("src/main/resources/templates/layout.html");
    private static final Path STYLES = Path.of("src/main/resources/static/css/app.css");
    private static final Path SCRIPT = Path.of("src/main/resources/static/js/app.js");

    /** The microphone element, from its id to the end of its opening tag. */
    private static final Pattern MIC_TAG =
            Pattern.compile("<(\\w+)([^>]*\\bid=\"mic-button\"[^>]*)>", Pattern.DOTALL);

    /** The declarations inside {@code .bottom-bar { ... }}. */
    private static final Pattern BAR_RULE =
            Pattern.compile("\\.bottom-bar\\s*\\{([^}]*)}", Pattern.DOTALL);

    @Test
    @DisplayName("the microphone leads somewhere even with no JavaScript, and is never hidden")
    void theMicrophoneIsAlwaysUsable() throws IOException {
        Matcher mic = MIC_TAG.matcher(Files.readString(LAYOUT, StandardCharsets.UTF_8));
        assertThat(mic.find()).as("no element with id=\"mic-button\" in the layout").isTrue();

        String tag = mic.group(1);
        String attributes = mic.group(2);

        // A link, so the control works before app.js runs and on browsers that never upgrade it.
        assertThat(tag).as("the microphone must be an anchor, not a button").isEqualTo("a");
        assertThat(attributes)
                .as("it needs an href: without one it is a control that does nothing")
                .containsPattern("th:href=|href=");
        // "hidden" here would take the middle slot out of the bar and unbalance the icons.
        assertThat(attributes)
                .as("the microphone must not start hidden")
                .doesNotContainPattern("(?<![-\\w])hidden(?![-\\w])");
    }

    /**
     * The microphone dictates, and while it is dictating it is the send button.
     *
     * <p>"Quando premo microfono deve iniziare a registrare e trascrivere in tempo reale, dopodiche'
     * l'icona del microfono deve diventare l'icona con la freccia dell'invio e premendo di nuovo
     * deve inviare la domanda." Three things, and each one is a line that is easy to lose: the two
     * recogniser flags that make it live and continuous rather than one phrase at a time, the two
     * drawings in the markup with the stylesheet showing one at a time, and the submit at the end.
     *
     * <p>Guarded here because none of it is visible from a unit test of any Java class, and because
     * a dictation that transcribes but never sends looks like it works right up to the last press.
     */
    @Test
    @DisplayName("dictation is live, and the microphone becomes the send arrow while it listens")
    void theMicrophoneTurnsIntoSend() throws IOException {
        String layout = Files.readString(LAYOUT, StandardCharsets.UTF_8);
        String styles = Files.readString(STYLES, StandardCharsets.UTF_8);
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);

        // Due disegni nel markup, non uno costruito da app.js: un SVG fatto in JavaScript va fatto
        // bene su ogni percorso di uscita, e qui basta che il foglio di stile ne nasconda uno.
        assertThat(layout).contains("class=\"mic-fab-mic\"").contains("class=\"mic-fab-send\"");
        assertThat(layout)
                .as("and the button carries both names, so it can say what pressing it will do")
                .contains("data-dictate-label=#{chat.dictate}")
                .contains("data-send-label=#{chat.send}");

        assertThat(styles)
                .as("one drawing at a time, decided by the stylesheet")
                .contains(".mic-fab-send { display: none; }")
                .contains(".mic-fab.listening .mic-fab-mic { display: none; }")
                .contains(".mic-fab.listening .mic-fab-send { display: block; }");

        assertThat(script)
                .as("live: the words appear while they are spoken, not in one block at the end")
                .contains("recognition.interimResults = true;")
                .as("and the session survives a breath: without this it closes at the first pause")
                .contains("recognition.continuous = true;");
        assertThat(script)
                .as("the second press sends, by the same road as the send button")
                .contains("dove.form.requestSubmit()");
    }

    /**
     * Sent means gone from the box - and refused means back in it.
     *
     * <p>"Quando invio un messaggio non deve rimanere il testo nel box scrittura." It stayed, and
     * the reason is the thing that makes the chat quick: HTMX swaps the thread and not the form
     * under it, so the box is the same element from one message to the next and nobody had ever
     * emptied it. The athlete saw their question twice — once in the new bubble and once still in
     * the field — and a second press of the arrow sent it again.
     *
     * <p><b>Rewritten on 26/09 (taglio 7, D1 e D3).</b> It guarded a second emptying on
     * {@code htmx:afterRequest}, "only when the request succeeded", and that was two defects: a
     * question refused before it was stored is a 200, so it was emptied and lost (the athlete at the
     * daily cap lost what they had just written), and what was typed during the wait was emptied when
     * the answer arrived. Now the box and the photograph empty once, when the request leaves, and a
     * refusal or a failed request gives them back. The behaviour is proved with a finger on the bench
     * with a fake provider, and {@code WhatYouTypeWhileItAnswersStaysTest} keeps the shape.
     *
     * <p><b>And on 27/09 the guard reads conditions, not words</b> (verifica delle prove, V6 and V7): on the code
     * without comments, the refused thread compared with the very value the controller writes, and the failure
     * handler putting the question back for any status. Before, it found {@code data-question-kept} in a comment
     * and the handler's name in a list, and a comparison broken to {@code === "no"} or a handler limited to a 422
     * stayed green.
     */
    @Test
    @DisplayName("a sent message leaves the box empty, and a refused or failed one comes back")
    void theComposerEmptiesOnlyOnASend() throws IOException {
        // The code without its comments (verifica delle prove del taglio 7, V7, 27/09): the slice used to start
        // at a comment that names data-question-kept, and a comparison broken to === "no" stayed green on the
        // word in the comment.
        String code = ScriptSource.code(ScriptSource.APP);

        String leaving = ScriptSource.handler(code, "htmx:beforeRequest", "chat-form");
        assertThat(leaving).as("when the request leaves, and only for the chat's forms")
                .contains("classList.contains(\"chat-form\")");
        assertThat(leaving).as("the box and the photograph go with the question")
                .contains("input.value = \"\"")
                .contains("file.value = \"\"");

        // Refused: the thread the server sends back says so, and the script reads exactly what it writes.
        String swapped = ScriptSource.handler(code, "htmx:afterSwap", "data-question-kept");
        Matcher kept = Pattern.compile("if\\s*\\(thread && thread\\.getAttribute\\(\"data-question-kept\"\\)\\s*===\\s*"
                + "\"([^\"]*)\"\\)\\s*\\{\\s*rimettiLaDomanda\\(\\);").matcher(swapped);
        assertThat(kept.find()).as("a refused thread puts the question back: " + swapped).isTrue();
        assertThat(kept.group(1)).as("the value the server writes on a refused thread").isEqualTo(refusedThreadMark());

        // Failed: an error status or no network, whatever the status - a 5xx and a lost connection are the
        // ones where the words were lost (V6: the handler that put them back on a 422 only stayed green). And
        // from 05/10 an upload closed because it had stopped (app.js, «Una foto parte piccola»): the question
        // and the photograph that did not arrive come back the same way.
        Matcher failed = Pattern.compile("\\[\\s*\"htmx:responseError\"\\s*,\\s*\"htmx:sendError\"\\s*,"
                + "\\s*\"htmx:sendAbort\"\\s*\\]\\.forEach\\(").matcher(code);
        assertThat(failed.find()).as("both failures and the closed upload, in one list").isTrue();
        String onFailure = ScriptSource.block(code, code.indexOf('{', code.indexOf("function", failed.end())));
        assertThat(onFailure).as("the failure puts the question back").contains("rimettiLaDomanda()");
        assertThat(onFailure).as("for any status and for no status at all: the handler reads no status")
                .doesNotContain("status").doesNotContain("xhr");
    }

    /** What the thread of a refusal carries, rendered by the real controller: the other side of the link. */
    private static String refusedThreadMark() {
        CoachPages.Chat chat = new CoachPages.Chat().answering(app.hybrx.dto.ChatReply.unavailable("chat.error.dailyCap"));
        String thread = CoachPages.render(chat.send(true, null, "message", "Quanti chilometri domenica?"));
        Matcher mark = Pattern.compile("data-question-kept=\"([^\"]*)\"").matcher(thread);
        assertThat(mark.find()).as("the refused thread carries the mark").isTrue();
        return mark.group(1);
    }

    /**
     * The page ends where it ends, and the room for the bar is reserved once.
     *
     * <p>"Quando arrivi in fondo alla home fa scorrere ancora e sposta la tab rapida, fissare tab
     * rapida sotto e far finire correttamente la home" — with two screenshots: a wide empty band
     * above the footer, and the bar sitting near the top of the screen.
     *
     * <p><b>The bar never came loose.</b> It is {@code position: fixed} and always was; what moved
     * was the whole page. Dragging past the last pixel makes the browser rubber-band the document,
     * and anything fixed on top of it travels along — which reads as a piece of the interface coming
     * unstuck. The first fix was {@code overscroll-behavior-y: none}, which says there is nothing
     * past the end.
     *
     * <p><b>That rule is gone, and this test now holds the opposite.</b> The price of it was
     * pull-to-refresh, called worth paying here, and it was not: <i>"perché non funziona più il
     * refresh scrollando in basso la scheda, e rimettilo"</i>. There is no middle setting — the
     * bounce at the bottom and the pull at the top are one browser behaviour seen at the two ends of
     * the page, and {@code contain} drops the pull as well — so the property is left at its default
     * and the rule is asserted absent, which is what stops it being reintroduced by somebody reading
     * the paragraph above and not this one.
     *
     * <p><b>And the room was reserved twice.</b> Space for the bar belongs to whatever is last on the
     * page, and that is always the footer — it is in the shared layout with no condition on it. The
     * content shell never touches the bar, because the footer is between them, so the allowance it
     * was keeping was a second guard against a danger somebody else already had: on screen, a hundred
     * and eighty pixels of nothing between the last card and the footer.
     */
    @Test
    @DisplayName("the footer alone reserves room for the bar, and the page does not scroll past its end")
    void thePageEndsProperly() throws IOException {
        String styles = Files.readString(STYLES, StandardCharsets.UTF_8);

        assertThat(styles)
                .as("the shell only needs to breathe before the footer")
                .contains(".app-shell { padding-bottom: 56px; }")
                .as("and the footer carries the bar's height, plus the home indicator on iOS")
                .contains(".site-footer { padding-bottom: calc(var(--bar-h) + 28px + "
                        + "env(safe-area-inset-bottom, 0px)); }");
        assertThat(styles)
                .as("il trascinamento per ricaricare e' un gesto del telefono e resta acceso: "
                        + "overscroll-behavior lo governa insieme al rimbalzo di fine pagina, "
                        + "quindi spegnere il secondo spegne il primo")
                .doesNotContain("overscroll-behavior-y: none;")
                .doesNotContain("overscroll-behavior-y: contain;");

        // Il pie' e' nel guscio comune e senza condizioni: e' quello che rende sicuro togliere la
        // riserva al contenuto. Se un giorno diventasse facoltativo, questa riga cadrebbe.
        String layout = Files.readString(LAYOUT, StandardCharsets.UTF_8);
        // Dal 24/10 porta is-bare nelle pagine a schermo intero, dove non si vede: c'e' lo stesso nel markup, senza th:if.
        String footer = layout.substring(layout.indexOf("<footer class=\"site-footer\""));
        assertThat(footer.substring(0, footer.indexOf('>'))).doesNotContain("th:if").doesNotContain("th:unless");
        assertThat(layout.split("<footer", -1).length - 1)
                .as("one footer, unconditional: every page ends with it")
                .isEqualTo(1);
    }

    @Test
    @DisplayName("the bar's layout does not depend on how many children it has")
    void theBarCannotGoLopsided() throws IOException {
        Matcher rule = BAR_RULE.matcher(Files.readString(STYLES, StandardCharsets.UTF_8));
        assertThat(rule.find()).as("no .bottom-bar rule in the stylesheet").isTrue();

        String declarations = rule.group(1);
        assertThat(declarations)
                .as("flex spaces out whatever children are actually present")
                .contains("display: flex");
        assertThat(declarations)
                .as("named columns leave a hole behind any child that is not rendered")
                .doesNotContain("grid-template-columns");
    }

    /**
     * The keyboard covers the bar; it does not lift it into the middle of the screen.
     *
     * <p>Reported from production with a screenshot of an iPhone: the quick tab sitting halfway up
     * the page, on top of the text, with the keyboard under it. "Quando si apre la tastiera deve
     * coprire il tab rapido, non spostarlo sopra la tastiera."
     *
     * <p>It was our own doing. The bar is lifted by {@code --viewport-bottom} — the distance between
     * what the page was laid out against and what is actually visible — which is the fix for a
     * different defect: the address bar slides away, the visible area grows, and a bar left at the
     * old bottom edge ends up part-way up the screen. The keyboard changes the same measurement in
     * the same direction, so the same correction fired, and lifted the bar by the height of the
     * keyboard.
     *
     * <p>The two look identical to arithmetic and are opposites in intent, so they are told apart by
     * the only thing that distinguishes them: the keyboard is open because something you can type
     * into has focus.
     *
     * <p><b>E non basta non sollevarla: bisogna riportarla giù.</b> Riferito una seconda volta, con
     * la stessa fotografia — <i>«quando si apre la tastiera deve coprire la barra, e la barra
     * rimanere ancorata al fondo della schermata, non deve mai muoversi in alto o in basso»</i>.
     * Con lo scarto a zero la barra saliva lo stesso, perché <b>iOS sposta da solo gli elementi
     * fissi</b> insieme al viewport visivo quando la tastiera si apre. Per rimetterla dov'era
     * bisogna scendere di quanto il browser l'ha alzata: lo stesso scarto, col segno meno.
     *
     * <p>Il segno è tutta la correzione, ed è una riga: senza, la seconda versione è
     * indistinguibile dalla prima.
     */
    @Test
    @DisplayName("con la tastiera aperta la barra scende, invece di salire")
    void theKeyboardCoversTheBarInsteadOfMovingIt() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);

        assertThat(script)
                .as("col segno meno: il browser l'ha gia' alzata, e questo la riporta giu'")
                .contains("var below = tastieraAperta() ? -scarto");

        // Le caselle e i bottoni non aprono nessuna tastiera: se contassero, il rialzo verrebbe
        // annullato mentre la barra dell'indirizzo scorre via, cioe' il difetto di prima.
        int elenco = script.indexOf("var SCRIVIBILI =");
        assertThat(elenco).as("what counts as a field is written down").isGreaterThan(0);
        String scrivibili = script.substring(elenco, script.indexOf(";", elenco));
        assertThat(scrivibili)
                .contains("textarea")
                .contains("contenteditable")
                .as("a checkbox opens no keyboard")
                .contains(":not([type=checkbox])")
                .contains(":not([type=button])");

        assertThat(script)
                .as("and it is re-measured when focus moves, because the keyboard takes half a "
                        + "second to finish rising and the viewport shrinks in steps")
                .contains("document.addEventListener('focusin', place);")
                .contains("document.addEventListener('focusout', place);");
    }

    /**
     * <b>E non si solleva mai di mezzo schermo.</b>
     *
     * <p>Riferito con la fotografia della barra ferma a metà pagina, su una schermata senza nessuna
     * tastiera aperta: <i>«la barra spesso si bugga e non rimane in basso, deve stare sempre in
     * basso»</i>.
     *
     * <p>Due cause, e una correzione per ciascuna. Lo scarto che quel codice compensa è la barra
     * dell'indirizzo di un telefono — sessanta o novanta pixel, mai centoventi — quindi una misura
     * più grande parla d'altro: la tastiera che si chiude mentre il fuoco è già andato via, un
     * pizzico di zoom, un fotogramma preso dentro a un rimbalzo elastico. Sopra il tetto si pubblica
     * zero, cioè la barra resta attaccata al fondo: nel peggiore dei casi qualcosa la copre, che è
     * l'inconveniente da cui si partiva — non un comando in mezzo al testo.
     *
     * <p>E il valore resta quello dell'ultima misura: su iOS l'ultimo evento di una sequenza ogni
     * tanto non arriva, e la barra resta appesa a un numero di mezzo secondo fa finché non si scorre
     * di nuovo. Una rimisurata trecento millisecondi dopo che tutto si è fermato la stacca da lì.
     *
     * <p><b>Misurato</b> con un {@code visualViewport} finto pilotato da Playwright, perché è
     * l'unico modo di rifare a mano quello che iOS fa da sé: con uno scarto di 700 pixel e nessun
     * campo a fuoco la barra stava a 718 pixel dal fondo — la fotografia — e adesso sta a 18, cioè
     * dove sta ferma. Il ramo della tastiera stampa −400 prima e dopo.
     */
    @Test
    @DisplayName("uno scarto assurdo non la solleva: sopra il tetto vale zero")
    void anAbsurdGapDoesNotLiftIt() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8);

        // Il tetto c'e' e si applica al ramo POSITIVO soltanto: il negativo e' la tastiera, dove i
        // quattrocento pixel sono giusti e servono tutti.
        assertThat(script).contains("var SCARTO_MASSIMO = ");
        assertThat(script).contains("(scarto > SCARTO_MASSIMO ? 0 : scarto)");

        // E il valore non puo' restare appeso all'ultima misura.
        assertThat(script)
                .as("una rimisurata quando tutto si e' fermato")
                .contains("quiete = window.setTimeout(place, 300);")
                .contains("viewport.addEventListener('scroll', rimisuraQuandoSiFerma);")
                .contains("window.addEventListener('scroll', rimisuraQuandoSiFerma);")
                .as("e al ritorno dalla cache di navigazione")
                .contains("window.addEventListener('pageshow', place);");
    }

    /**
     * Il rimbalzo elastico in fondo alla pagina sposta la barra, e lo scarto della barra dell'indirizzo restava
     * scritto sopra (Luca, 29/09, con la fotografia: <i>«la barra continua a sganciarsi dal fondo, capisci perché»</i>):
     * il pie' di pagina a 32 punti dal bordo invece di 138 (pagina salita di ~106) e la barra a 269 punti dal fondo
     * invece di 52 - i 106 del rimbalzo e altri 110 dello scarto. Misurato con {@code scrollY} e {@code pageTop}
     * finti: −106 in fondo, 0 in cima e a riposo (29/09, Davide: tirando la home verso il basso la barra saliva di 400 punti). Sul telefono vero non si prova qui.
     */
    @Test
    @DisplayName("il rimbalzo elastico: in fondo la barra scende, in cima resta ferma, a riposo zero")
    void theElasticBounceIsCompensated() throws IOException {
        String script = Files.readString(SCRIPT, StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "");
        assertThat(script).contains("function rimbalzo()")
                .contains("document.documentElement.scrollHeight - document.documentElement.clientHeight")
                .contains("(scarto > SCARTO_MASSIMO ? 0 : scarto) + rimbalzo()")
                .as("in cima non si compensa: il telefono lascia la barra dov'e' e la compensazione la alzava di 400 punti")
                .contains("window.scrollY < 0 ? 0 :").doesNotContain("Math.round(-y)")
                .as("oltre il massimo in fondo: scende").contains("Math.round(massimo - y)");
    }
}
