package app.hybrx.service;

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

    private static final Path PROMPT = Path.of("src/main/java/app/hybrx/service/CoachPrompt.java");
    private static final Path CHAT = Path.of("src/main/java/app/hybrx/service/ChatService.java");
    private static final Path RENDERER =
            Path.of("src/main/java/app/hybrx/service/CoachReplyRenderer.java");
    private static final Path CSS = Path.of("src/main/resources/static/css/app.css");
    private static final Path PROPERTIES = Path.of("src/main/resources/application.properties");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("il prompt chiede la forma intera: lettura, meccanismo, sezione, domanda")
    void thePromptAsksForTheWholeShape() throws IOException {
        String prompt = read(PROMPT);

        assertThat(prompt)
                .contains("OPEN BY READING THEIR OWN NUMBERS BACK")
                .contains("EXPLAIN THE MECHANISM")
                .contains("CLOSE WITH ONE QUESTION")
                .as("ogni punto porta una cifra, o e' un'opinione")
                .contains("A bullet without a number is an")
                .contains("opinion.");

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
                .as("applicato sulla chiamata, non sulla configurazione condivisa")
                .contains(".options(ChatOptions.builder().maxTokens(MAX_REPLY_TOKENS).build())");

        assertThat(read(PROPERTIES))
                .as("il tetto condiviso non si e' mosso: e' quello dei commenti brevi")
                .contains("spring.ai.openai.chat.options.max-tokens=700");
    }
}
