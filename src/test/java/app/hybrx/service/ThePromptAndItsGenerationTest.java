package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Cambiare il testo del prompt senza alzare la generazione è una correzione che nessuno vedrà.
 *
 * <p><b>Segnalato così:</b> <i>"hai risolto il problema del consiglio non aggiornato? Lo vedo sempre
 * uguale."</i> La correzione era in produzione da ore — ogni seduta programmata diceva ormai com'era
 * finita — e sullo schermo c'era ancora la frase di prima.
 *
 * <p>Il consiglio è in cache, e la chiave è <b>l'impronta dei fatti dell'atleta</b>: le sedute, le
 * note, il peso, le date segnate. Se dopo il rilascio non si allena, nessun fatto si muove,
 * l'impronta combacia e la frase restituita è quella scritta <b>contro il prompt vecchio</b>. Il
 * prompt non è un fatto dell'atleta: l'unica cosa che lo rappresenta nella chiave è
 * {@code ADVICE_GENERATION}.
 *
 * <p>La regola era già scritta — la voce {@code g13} la spiega per esteso, a proposito di un caso
 * identico — ed è stata dimenticata lo stesso. Quindi adesso non è più soltanto scritta.
 *
 * <p><b>Come funziona.</b> Questa prova tiene un'impronta delle <b>stringhe letterali</b> della
 * classe, che sono il prompt e nient'altro: i commenti non la muovono, i nomi dei metodi nemmeno, e
 * una parola cambiata dentro una frase sì. Quando cambia, fallisce e chiede due cose insieme —
 * alzare la generazione e aggiornare l'impronta. Stanno sulla stessa riga apposta: aggiornarne una e
 * non l'altra si vede.
 *
 * <p>Non pinza una costante che si muove da sola, che è l'antipatico da cui questo progetto si
 * guarda: non fallisce su un cambiamento che non c'entra, perché il prompt è l'unica cosa che legge.
 */
class ThePromptAndItsGenerationTest {

    private static final Path SERVICE =
            Path.of("src/main/java/app/hybrx/service/DashboardCommentService.java");

    /**
     * L'impronta del prompt e la generazione che le corrisponde, sulla stessa riga.
     *
     * <p>Quando questa prova fallisce si aggiornano <b>tutte e due</b>: la generazione nel servizio e
     * l'impronta qui. Aggiornare solo l'impronta fa passare la prova e lascia l'atleta con la frase
     * di ieri, che è esattamente il difetto che questa classe esiste per non far ripetere.
     */
    private static final String PROMPT = "3da46c8084b0";
    private static final int GENERATION = 14;

    @Test
    @DisplayName("il prompt e la generazione si muovono insieme")
    void thePromptAndTheGenerationMoveTogether() throws IOException {
        String source = Files.readString(SERVICE, StandardCharsets.UTF_8);

        assertThat(generationIn(source))
                .as("la generazione dichiarata nel servizio è quella che questa prova conosce."
                        + " Se hai cambiato il prompt, alzala e aggiorna PROMPT qui sotto")
                .isEqualTo(GENERATION);

        assertThat(fingerprintOf(source))
                .as("IL TESTO DEL PROMPT È CAMBIATO. Alza ADVICE_GENERATION nel servizio e aggiorna"
                        + " PROMPT e GENERATION in questa prova, in un colpo solo: senza alzare la"
                        + " generazione la frase nuova non raggiunge chi non si allena da quando è"
                        + " uscita")
                .isEqualTo(PROMPT);
    }

    private static int generationIn(String source) {
        Matcher declared = Pattern.compile("ADVICE_GENERATION = \"g(\\d+)\"").matcher(source);
        assertThat(declared.find()).as("la costante c'è, e si chiama ancora così").isTrue();
        return Integer.parseInt(declared.group(1));
    }

    /**
     * Le stringhe letterali della classe, in ordine, ridotte a dodici cifre.
     *
     * <p>I commenti si tolgono prima: qui dentro se ne scrivono di lunghi, spesso citando il prompt
     * per spiegarlo, e una prova che li leggesse fallirebbe a ogni riga aggiunta a una spiegazione.
     * È lo stesso inciampo — la scansione che trova il nome dove non c'è l'uso — che questo progetto
     * ha già pagato dieci volte.
     */
    /**
     * Le stringhe della classe, lette a mano invece che con un'espressione regolare.
     *
     * <p>La prima stesura usava {@code "(?:\\.|[^"\\])*"} e non è arrivata in fondo: su questa
     * classe, che porta blocchi di testo lunghi centinaia di caratteri, quell'alternanza ripetuta
     * ricorre una volta per carattere e il motore esaurisce la pila — <b>StackOverflowError</b>, non
     * una prova rossa. Una scansione lineare non ha quel problema e, per giunta, i blocchi di testo
     * ({@code """}) li riconosce davvero invece di spezzarli in mezzo.
     */
    private static List<String> readLiterals(String code) {
        List<String> literals = new ArrayList<>();
        int i = 0;
        while (i < code.length()) {
            char c = code.charAt(i);
            if (c != '"') {
                i++;
                continue;
            }
            boolean block = code.startsWith("\"\"\"", i);
            String close = block ? "\"\"\"" : "\"";
            int from = i + close.length();
            int at = from;
            while (at < code.length()) {
                char here = code.charAt(at);
                if (here == '\\') {
                    at += 2;
                    continue;
                }
                if (code.startsWith(close, at)) {
                    break;
                }
                at++;
            }
            literals.add(code.substring(from, Math.min(at, code.length())));
            i = Math.min(at + close.length(), code.length());
        }
        return literals;
    }

    private static String fingerprintOf(String source) {
        String code = source
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)//[^\n]*", "");

        List<String> literals = readLiterals(code);
        assertThat(literals).as("il prompt è fatto di stringhe, e ce ne sono").isNotEmpty();

        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(String.join("|", literals).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 6; i++) {
                hex.append(String.format("%02x", digest[i]));
            }
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
