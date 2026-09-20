package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * In fondo all'allenamento si parla con il coach, e lo si vede.
 *
 * <p><b>Era un collegamento sottolineato</b>, e nessuno capiva cosa fosse: <i>"box di testo qua per
 * far capire che è un posto di interazione con coach (pure io non lo avevo capito)"</i>. Una riga
 * di testo in fondo a una pagina si legge come una nota a piè di pagina, non come un posto dove si
 * parla con qualcuno — e a chiederlo è stata la stessa persona che l'aveva disegnato, che è il
 * segno più chiaro che il disegno non diceva quello che faceva.
 */
class TheCoachIsABoxNotALinkTest {

    private static final Path TRACKER =
            Path.of("src/main/resources/templates/fragments/workout-tracker.html");
    private static final Path HOME =
            Path.of("src/main/resources/templates/fragments/box-comment.html");

    private static String senzaCommenti(Path file) throws IOException {
        return Files.readString(file, StandardCharsets.UTF_8).replaceAll("(?s)<!--.*?-->", "");
    }

    /**
     * <b>È la riga della home, non un secondo disegno.</b> Dove il gesto è lo stesso — scrivi al
     * coach e premi la freccia — la forma è una sola; due righe che fanno la stessa cosa restano
     * uguali solo finché nessuno tocca la prima.
     */
    @Test
    @DisplayName("e' un campo con la freccia, lo stesso della home")
    void itIsTheSameBoxAsTheHome() throws IOException {
        String tracker = senzaCommenti(TRACKER);

        int box = tracker.indexOf("class=\"session-ask\"");
        assertThat(box).as("la riga c'e'").isGreaterThan(0);
        String riga = tracker.substring(box, tracker.indexOf("</form>", box));

        assertThat(riga)
                .as("campo e freccia, le classi della home")
                .contains("class=\"box-chat-ask\"")
                .contains("class=\"box-chat-ask-input\"")
                .contains("class=\"box-chat-ask-send\"")
                .as("con un nome sopra, perche' qui non segue nessun consiglio")
                .contains("class=\"microlbl\"");

        assertThat(senzaCommenti(HOME))
                .as("e la home disegna le stesse")
                .contains("class=\"box-chat-ask-input\"")
                .contains("class=\"box-chat-ask-send\"");
    }

    /**
     * <b>Un POST, e la domanda parte.</b> Il collegamento di prima era un GET con la domanda nella
     * query: si arrivava in chat con le proprie parole da inviare una seconda volta. E un GET non
     * deve mai spendere una chiamata a pagamento — un prefetch, uno scanner o una scheda
     * ripristinata lo seguono da soli — quindi mandare davvero la domanda è possibile solo da qui.
     */
    @Test
    @DisplayName("posta a /chat/ask, e il vecchio collegamento non c'e' piu'")
    void itPostsInsteadOfLinking() throws IOException {
        String tracker = senzaCommenti(TRACKER);

        int box = tracker.indexOf("class=\"session-ask\"");
        String riga = tracker.substring(box, tracker.indexOf("</form>", box));
        assertThat(riga)
                .contains("action=\"@{/chat/ask}\"")
                .contains("method=\"post\"")
                .contains("name=\"ask\"");

        assertThat(tracker)
                .as("niente piu' collegamento con la domanda nella query")
                .doesNotContain("@{/chat(ask=");
    }

    /**
     * <b>La domanda arriva già scritta e nomina la scheda</b>, così «com'è andato» ha qualcosa a cui
     * riferirsi. Restano parole dell'atleta: è il suo turno nella conversazione. Quello che un
     * browser non può fare è scrivere il turno del <i>coach</i> — per quello c'è {@code askedBy},
     * che legge la domanda dai consigli salvati e mai dalla richiesta.
     */
    @Test
    @DisplayName("la domanda e' gia' scritta e nomina la scheda")
    void theQuestionArrivesWritten() throws IOException {
        String tracker = senzaCommenti(TRACKER);
        int box = tracker.indexOf("class=\"session-ask\"");
        String riga = tracker.substring(box, tracker.indexOf("</form>", box));

        assertThat(riga)
                .contains("session.askCoach.question(${workout.planName()})")
                .contains("th:value=\"${question}\"");

        assertThat(Files.readString(Path.of("src/main/resources/messages_it.properties"),
                        StandardCharsets.UTF_8))
                .contains("session.askCoach.question=Come è andato il mio allenamento «{0}» oggi?");
    }

    /**
     * <b>Il campo sta fuori da ogni altro modulo.</b> Un {@code <form>} dentro a un altro il browser
     * lo butta via in silenzio, e quello che viene dopo resta attaccato a ciò che rimane: qui
     * vorrebbe dire che scrivere al coach manda la seduta a {@code /finish}.
     */
    @Test
    @DisplayName("il modulo del coach non sta dentro a un altro modulo")
    void theFormIsNotNested() throws IOException {
        String tracker = senzaCommenti(TRACKER);
        // Tagliato prima del TAG, non prima della classe: dentro il taglio finirebbe il "<form"
        // di questo stesso modulo, che e' aperto per definizione.
        String prima = tracker.substring(0, tracker.indexOf("<form class=\"session-ask\""));

        assertThat(prima.lastIndexOf("<form"))
                .as("l'ultimo modulo aperto prima si e' gia' chiuso")
                .isLessThan(prima.lastIndexOf("</form>"));
    }
}
