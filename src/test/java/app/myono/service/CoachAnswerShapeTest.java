package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La forma che è stata chiesta alle risposte del coach, e i due vincoli che la reggono.
 *
 * <p><i>"Le interazioni e la qualità delle risposte dei coach devono essere simili a questa come
 * approfondimenti, lunghezza ed utilità"</i>, con accanto una consulenza vera: i numeri dell'atleta
 * riletti, il meccanismo spiegato, una sezione con quattro punti che portano ognuno una cifra, e una
 * domanda in fondo per andare piu' a fondo.
 *
 * <p>Il prompt diceva l'esatto contrario - <i>"at most 6-8 sentences"</i> e <i>"no numbered lists of
 * tips, no headings"</i> - quindi la modifica e' un ribaltamento, non una limatura. Questo controllo
 * tiene fermi i due punti in cui il ribaltamento si romperebbe in silenzio.
 */
class CoachAnswerShapeTest {

    private static final Path PROMPT = Path.of("src/main/java/app/myono/service/CoachPrompt.java");
    private static final Path CHAT = Path.of("src/main/java/app/myono/service/ChatService.java");
    private static final Path RENDERER =
            Path.of("src/main/java/app/myono/service/CoachReplyRenderer.java");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path PROPERTIES = Path.of("src/main/resources/application.properties");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("il prompt chiede la forma intera: lettura, il perché a parole, sezione, domanda")
    void thePromptAsksForTheWholeShape() throws IOException {
        String prompt = read(PROMPT);

        assertThat(prompt)
                .contains("OPEN WITH WHAT THEIR OWN NUMBERS MEAN")
                .contains("SAY WHY, IN WORDS")
                .contains("CLOSE WITH ONE QUESTION")
                .as("ogni punto porta una cifra di cosa fare, o e' un'opinione")
                .contains("A bullet without one is an opinion.");

        assertThat(prompt)
                .as("il perché è la causa dell'atleta, non una regola di Myono, e i punti non chiedono percentuali né «la"
                        + " regola del 10%» (Luca, 02/11: «segreti industriali»)")
                .contains("never one of Myono's own rules or thresholds")
                .doesNotContain("EXPLAIN THE MECHANISM")
                .doesNotContain("Regola del 10%")
                .doesNotContain("a cadence, a percentage");

        assertThat(prompt)
                .as("la domanda in fondo porta avanti la conversazione, non chiede sempre del dolore (Luca, 16/10:"
                        + " «a me chiede sempre dei dolori»)")
                .contains("Never the")
                .contains("same question twice in a conversation")
                .contains("the pain scale is the server's, not yours")
                .doesNotContain("Which injury, how many times a week, whether it hurts under");

        assertThat(prompt)
                .as("la vecchia forma e' andata, non e' rimasta accanto alla nuova a contraddirla")
                .doesNotContain("at most 6-8 sentences")
                .doesNotContain("No numbered lists of tips, no headings");

        assertThat(prompt)
                .as("le regole generali non contraddicono quelle degli screenshot (22/11, Davide: «prolissa», ripeteva i"
                        + " dati del grafico): niente «rileggi i numeri», niente giro per giro, e lo screenshot e' il dato")
                .doesNotContain("READING THEIR OWN NUMBERS BACK")
                .doesNotContain("lap by lap")
                .doesNotContain("say briefly what you see")
                .contains("SCREENSHOTS ARE THE DATA OF THAT SESSION")
                .contains("Never say the data lacks a figure the screenshot shows");

        assertThat(prompt)
                .as("la seduta con pochi dati e' la stessa della Home: non solo quella scritta a mano")
                .doesNotContain("source MANUAL, with no heart rate and no laps")
                .contains("A WORKOUT WITH ONLY DISTANCE, TIME AND PACE")
                .contains("The workout card on their home asks for the same screenshots");

        assertThat(prompt)
                .as("piu' lunga non vuol dire generica: e' il modo in cui una risposta generica si "
                        + "traveste, e il prompt lo dice")
                .contains("length is the usual way a")
                .contains("generic answer disguises itself");
    }

    /**
     * Quattro cancelli e non tre, ed e' un accordo fra tre file.
     *
     * <p>Il ripulitore consente {@code h4}, {@code h5} e {@code h6} e butta via gli altri: un
     * {@code ###} del modello perderebbe il tag e resterebbe una riga di testo indistinguibile dal
     * resto. Il prompt chiede quattro cancelli per questo, e il foglio di stile disegna l'h4 che ne
     * esce. Se uno dei tre cambia da solo, i titoli spariscono senza che niente fallisca.
     */
    @Test
    @DisplayName("il titolo chiesto e' quello che il ripulitore lascia passare e il foglio disegna")
    void theHeadingLevelIsAgreedAcrossTheThreeFiles() throws IOException {
        assertThat(read(PROMPT))
                .as("il prompt chiede quattro cancelli")
                .contains("four hashes")
                .contains("\"#### Come proteggerti\"");
        assertThat(read(RENDERER))
                .as("e il ripulitore lascia passare h4, non h3")
                .contains("\"ul\", \"ol\", \"li\", \"h4\", \"h5\", \"h6\"");
        assertThat(read(CSS))
                .as("e la bolla lo disegna come un titolo")
                .contains(".bubble-text h4, .bubble-text h5, .bubble-text h6 {");
    }

    /**
     * Il tetto lungo e' della chat e di nessun altro.
     *
     * <p>Quello globale serve ai commenti sotto le carte, che devono restare di poche righe:
     * alzarlo li' avrebbe allungato anche quelli, che e' il contrario di cio' che sono.
     */
    @Test
    @DisplayName("solo la chat ha il tetto lungo; il resto dell'applicazione resta breve")
    void onlyTheChatGotTheLongerCeiling() throws IOException {
        assertThat(ChatService.MAX_REPLY_TOKENS)
                .as("una corsa letta tratto per tratto ci deve stare (15/10): almeno 3000, e mai sotto")
                .isGreaterThanOrEqualTo(3000);
        assertThat(read(CHAT))
                .as("applicato sulla chiamata, non sulla configurazione condivisa; dal 25/11 una risposta detta a voce "
                        + "nella chat vocale ha il suo tetto, più corto, e tutte le altre quello lungo")
                .contains(".maxTokens(aloud ? MAX_SPOKEN_REPLY_TOKENS : MAX_REPLY_TOKENS)");
        assertThat(ChatService.MAX_SPOKEN_REPLY_TOKENS).isLessThan(ChatService.MAX_REPLY_TOKENS);

        assertThat(read(PROPERTIES))
                .as("il tetto condiviso non si e' mosso: e' quello dei commenti brevi")
                .contains("spring.ai.openai.chat.options.max-tokens=700");
    }

    /**
     * Luca, 17/10, con la risposta del coach a cinque screenshot Garmin di un 4x800 accanto a quella di Gemini: <i>«Deve
     * commentare i dati come gemini»</i> - dire quale media racconta il vero e cosa la sporca, e leggere le ripetute da sole.
     * Davide, 22/11, con l'analisi di una corsa da cinque screenshot: approfondita e giusta, ma <i>«un po' prolissa e ripete
     * quelli che sono i dati che sono già evidenti dal grafico»</i>. Il prompt tiene le letture e toglie l'elenco: niente
     * tempi uno per riga, nessun riepilogo delle medie, una cifra solo come prova di una lettura.
     */
    @Test
    @DisplayName("uno screen dell'allenamento si legge come un allenatore, senza ripetere quello che l'atleta vede")
    void aWatchScreenshotIsReadPartByPart() throws IOException {
        String prompt = read(PROMPT);

        assertThat(prompt).as("i tempi non si elencano più").doesNotContain("1. THE TIMES");
        int never = prompt.indexOf("NEVER list back what it shows");
        int average = prompt.indexOf("WHICH AVERAGE TELLS THE TRUTH");
        int work = prompt.indexOf("THE WORK ITSELF");
        int dynamics = prompt.indexOf("THE DYNAMICS");
        assertThat(never).as("prima di tutto, non ripetere lo schermo").isPositive();
        assertThat(average).as("la media vera").isGreaterThan(never);
        assertThat(work).as("la parte di lavoro, dopo la media").isGreaterThan(average);
        assertThat(dynamics).as("e le dinamiche lette insieme").isGreaterThan(work);
        assertThat(prompt).as("i passi si leggono, non si calcolano").contains("Quote only paces the screen or the laps show");

        assertThat(read(Path.of("src/main/java/app/myono/service/CoachOperations.java")))
                .as("la frase su uno screen gia' registrato e' per l'atleta, non per il sistema")
                .contains("Never write about an association, a step or a passage")
                .doesNotContain("Say so in one sentence, and still read the screenshot for them.");
    }
}
