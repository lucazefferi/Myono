package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * La generazione del consiglio è il prompt stesso, e non un numero che qualcuno deve ricordarsi.
 *
 * <p><b>Come si arriva qui.</b> Il consiglio è in cache sotto un'impronta dei fatti dell'atleta, e
 * il prompt non è un fatto dell'atleta: cambiarne il testo non muove niente, quindi chi non si
 * allena continua a leggere la frase scritta contro il prompt vecchio. Per quattordici generazioni
 * la soluzione è stata una costante alzata a mano, {@code ADVICE_GENERATION = "g14"}, difesa da un
 * test che ricordava di alzarla — e dimenticata lo stesso, l'ultima volta riferita dall'atleta:
 * <i>«lo vedo sempre uguale»</i>, su una correzione live da ore.
 *
 * <p><b>Un passo umano difeso da un promemoria è un passo umano.</b> Adesso la generazione si
 * calcola dal testo delle istruzioni, e questo test ha smesso di essere un promemoria: verifica che
 * il calcolo sia davvero derivato dal prompt, che cambi quando il prompt cambia, e soprattutto che
 * <b>non</b> cambi per nient'altro — perché un'impronta che si muove da sola farebbe riscrivere ogni
 * casella a ogni visita, e ogni riscrittura è una chiamata pagata.
 */
class ThePromptDecidesItsOwnGenerationTest {

    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/DashboardCommentService.java");

    private static Object read(String name) throws Exception {
        Field field = DashboardCommentService.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    private static String digest(String text) throws Exception {
        Method method = DashboardCommentService.class
                .getDeclaredMethod("shortDigest", String.class);
        method.setAccessible(true);
        return (String) method.invoke(null, text);
    }

    /**
     * L'impronta è quella delle due istruzioni, e di nient'altro.
     *
     * <p>Ricalcolata qui dagli stessi due testi: se qualcuno scrivesse un valore a mano — tornando
     * di fatto alla costante di prima — questo confronto non tornerebbe.
     */
    @Test
    @DisplayName("la generazione è calcolata dal testo del prompt, non scritta")
    void theGenerationIsDerivedFromThePrompt() throws Exception {
        String atteso = "p" + digest((String) read("COMMENT_RULES")
                + (String) read("JUDGE_BY_EXERCISES"));

        assertThat(read("PROMPT_FINGERPRINT"))
                .as("l'impronta deve venire dalle istruzioni, altrimenti è di nuovo un numero"
                        + " che qualcuno deve ricordarsi di alzare")
                .isEqualTo(atteso);
    }

    /** Due testi diversi, due impronte diverse: è tutto quello che serve perché funzioni. */
    @Test
    @DisplayName("cambiare una parola cambia la generazione")
    void oneChangedWordMovesIt() throws Exception {
        assertThat(digest("Dai un consiglio, non un riassunto."))
                .isNotEqualTo(digest("Dai un consiglio, non un riassunto!"));
    }

    /**
     * E non cambia per nient'altro: questa è la garanzia sul costo.
     *
     * <p>Otto cifre esadecimali e una {@code p} davanti. Se ci finisse dentro una data, un id
     * dell'atleta o un numero casuale, ogni visita alla dashboard troverebbe un'impronta diversa da
     * quella salvata e riscriverebbe tutte e cinque le caselle — cinque chiamate al modello per
     * apertura, contro un tetto di venticinque interazioni al giorno. Il difetto sarebbe una
     * bolletta, non una frase sbagliata, e nessuno lo vedrebbe guardando lo schermo.
     */
    @Test
    @DisplayName("la generazione non dipende dall'atleta né dall'orologio")
    void itDependsOnNothingThatMoves() throws Exception {
        assertThat((String) read("PROMPT_FINGERPRINT"))
                .as("un'impronta che si muove da sola riscrive cinque caselle a ogni visita")
                .matches("^p[0-9a-f]{8}$");
    }

    /**
     * E il passo a mano non c'è più.
     *
     * <p>Controllo su un'assenza, quindi ristretto alla forma della dichiarazione e non alla parola:
     * il nome vecchio compare ancora nei commenti che raccontano com'era, ed è giusto che ci resti.
     */
    @Test
    @DisplayName("non c'è più una generazione da alzare a mano")
    void nobodyHasToRememberAnything() throws IOException {
        String source = Files.readString(SERVICE, StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)//[^\n]*", "");

        assertThat(source)
                .as("una costante dichiarata a mano è il passo che questo cambiamento ha tolto")
                .doesNotContain("ADVICE_GENERATION =");
    }
}
