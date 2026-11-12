package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Una {@code INSERT} con una colonna in più dei suoi segnaposto è un difetto che qui non si vede.
 *
 * <p>Il compilatore non può vederlo — è una stringa. La suite non può vederlo — tutto ciò che apre
 * un database è {@code @RequiresDocker} e si salta dove Docker non c'è, che è ovunque tranne una
 * macchina attrezzata. Lo vede l'atleta, la prima volta che salva, sotto forma di una schermata che
 * non salva niente.
 *
 * <p>È successo aggiungendo due colonne a {@code user_disciplines}: dieci nomi, nove {@code ?},
 * dieci argomenti. Il diff sembrava a posto, e lo sembra sempre — le tre liste stanno su righe
 * diverse e nessuno le conta a mano.
 *
 * <p>Quindi si contano qui. È una scansione del testo, cioè lo strumento giusto per un fatto sul
 * sorgente: quanti nomi ci sono fra le parentesi della {@code INSERT} e quanti {@code ?} fra quelle
 * della {@code VALUES}. Niente di più — che gli argomenti Java siano quelli giusti lo dice solo un
 * database vero, e quella prova esiste già dove Docker c'è.
 */
class EveryInsertCountsItsPlaceholdersTest {

    private static final Path REPOSITORIES = Path.of("src/main/java/app/myono/repository");

    /** Dove comincia una INSERT. Il resto lo legge contando le parentesi, non con una regex. */
    private static final Pattern INSERT =
            Pattern.compile("(?is)INSERT\\s+INTO\\s+(\\w+)\\s*\\(");

    @Test
    @DisplayName("ogni INSERT ha tanti valori quante colonne")
    void everyInsertLinesUp() throws IOException {
        List<String> mismatched = new ArrayList<>();

        int compared = 0;
        for (Path file : repositories()) {
            String source = stripComments(Files.readString(file));
            for (Matcher insert = INSERT.matcher(source); insert.find(); ) {
                String columns = parenthesised(source, insert.end() - 1);
                // +1 per scavalcare la parentesi che chiude l'elenco delle colonne. Senza,
                // `\G` comincia SULLA parentesi chiusa, non trova mai VALUES, e ogni INSERT viene
                // saltata: il setaccio resta verde su qualunque cosa. E' successo scrivendo questa
                // prova, ed e' la ragione per cui il conto delle confronti e' un'asserzione.
                int values = valuesAfter(source, insert.end() + columns.length() + 1);
                if (values < 0) {
                    continue;
                }
                compared++;
                if (count(columns) != values) {
                    mismatched.add("%s → INSERT INTO %s: %d colonne, %d valori"
                            .formatted(file.getFileName(), insert.group(1), count(columns), values));
                }
            }
        }

        assertThat(mismatched)
                .as("il compilatore non lo vede perché è una stringa, e la suite non lo vede perché"
                        + " tutto ciò che apre un database si salta senza Docker. Lo vede l'atleta,"
                        + " come una schermata che non salva niente.")
                .isEmpty();
        // E che abbia confrontato qualcosa, non solo trovato qualcosa: un controllo che sorveglia
        // un'ASSENZA fallisce aperto, e questo l'ha fatto davvero per un indice sbagliato di uno.
        assertThat(compared)
                .as("le INSERT con una VALUES che questa prova ha davvero contato")
                .isGreaterThan(5);
    }

    /**
     * Quanti valori porta la {@code VALUES} che segue, o {@code -1} se non ce n'è una.
     *
     * <p>Niente {@code VALUES} vuol dire {@code INSERT ... SELECT}, che è una forma legittima e
     * non ha niente da contare.
     */
    private static int valuesAfter(String source, int from) {
        Matcher values = Pattern.compile("(?is)\\G\\s*VALUES\\s*\\(").matcher(source);
        values.region(from, source.length());
        return values.find() ? count(parenthesised(source, values.end() - 1)) : -1;
    }

    /**
     * Quante cose separate da virgola, contando solo le virgole di primo livello.
     *
     * <p>È il punto in cui la prima versione di questa prova sbagliava: contava i {@code ?} e si
     * fermava alla prima parentesi annidata, quindi dichiarava rotte due {@code INSERT} sane — una
     * che usa parametri con il nome ({@code :userId}) e una che fra i valori ha {@code now()} e
     * due costanti. Quello che deve tornare non sono i segnaposto: sono i <b>valori</b>, comunque
     * siano scritti.
     */
    private static int count(String list) {
        int depth = 0;
        int items = list.isBlank() ? 0 : 1;
        for (char c : list.toCharArray()) {
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
            } else if (c == ',' && depth == 0) {
                items++;
            }
        }
        return items;
    }

    /** Il contenuto fra la parentesi aperta a {@code open} e la sua chiusa. */
    private static String parenthesised(String source, int open) {
        int depth = 0;
        for (int i = open; i < source.length(); i++) {
            char c = source.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth == 0) {
                    return source.substring(open + 1, i);
                }
            }
        }
        return "";
    }

    /** E che qualche INSERT ci sia: un setaccio che non trova niente passa sempre. */
    @Test
    @DisplayName("e il setaccio guarda davvero dove sono le INSERT")
    void theSieveFindsSomething() throws IOException {
        int found = 0;
        for (Path file : repositories()) {
            for (Matcher insert = INSERT.matcher(stripComments(Files.readString(file)));
                    insert.find(); ) {
                found++;
            }
        }
        assertThat(found).as("le INSERT scritte a mano in questo progetto").isGreaterThan(5);
    }

    /** Un commento che mostra una INSERT d'esempio non è una INSERT. */
    private static String stripComments(String java) {
        return java.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//[^\\n]*", "");
    }

    private static List<Path> repositories() throws IOException {
        try (Stream<Path> files = Files.walk(REPOSITORIES)) {
            return files.filter(file -> file.toString().endsWith(".java")).sorted().toList();
        }
    }
}
