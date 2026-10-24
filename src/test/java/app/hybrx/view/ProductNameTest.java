package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Il prodotto si chiama Hybrx, e lo dice ovunque una persona possa leggerlo.
 *
 * <p>Il nome precedente e' sopravvissuto al rinominio in sedici stringhe dei due dizionari, ed e'
 * rimasto li' per settimane: nei file {@code .properties} era scritto con la sequenza di escape
 * {@code Kor\u00E6i}, quindi nessuna ricerca del nome in chiaro lo trovava. Si vedeva solo a
 * schermo — <i>"Koræi is writing…"</i> sotto una barra che dice Hybrx — e si e' visto per caso.
 *
 * <p>Da qui un controllo meccanico invece di un'altra ricerca a mano: cerca la sequenza di escape,
 * che e' la forma in cui il nome si nascondeva, oltre alle due scritture in chiaro.
 *
 * <p><b>E senza guardare le maiuscole</b> (24/10, Luca: <i>«Sistema questo refuso»</i>, sul disclaimer di «Obiettivi»):
 * {@code KORÆI}, tutto maiuscolo e con l'escape in minuscolo, e' passato davanti a questa prova, che confrontava le
 * tre forme lettera per lettera.
 *
 * <p>Le migrazioni sono escluse apposta e non per dimenticanza. Due commenti di {@code V44} e
 * {@code V51} nominano il prodotto come si chiamava quando sono state scritte, ed e' corretto che
 * restino: una migrazione applicata e' immutabile, commenti compresi — cambiarne uno cambia il
 * checksum e l'applicazione non parte piu'. Non le legge nessun atleta.
 */
class ProductNameTest {

    /**
     * Le forme in cui il nome vecchio puo' presentarsi: due in chiaro e due nascoste - la seconda e' la Æ maiuscola, che e' un
     * altro carattere ({@code Æ} e non {@code æ}): KORÆI nel disclaimer di «Obiettivi», fino al 24/10.
     */
    private static final List<String> GONE = List.of("Koraei", "Koræi", "Kor\\u00E6i", "Kor\\u00C6i");

    /** Dove una persona legge davvero: dizionari, pagine, script e fogli di stile. */
    private static final List<Path> ROOTS = List.of(
            Path.of("src/main/resources/messages.properties"),
            Path.of("src/main/resources/messages_it.properties"),
            Path.of("src/main/resources/templates"),
            Path.of("src/main/resources/static"));

    private static List<Path> readable() throws IOException {
        List<Path> files = new ArrayList<>();
        for (Path root : ROOTS) {
            if (Files.isRegularFile(root)) {
                files.add(root);
                continue;
            }
            try (Stream<Path> walk = Files.walk(root)) {
                walk.filter(Files::isRegularFile)
                        .filter(p -> {
                            String name = p.getFileName().toString();
                            return name.endsWith(".html") || name.endsWith(".js")
                                    || name.endsWith(".css") || name.endsWith(".json");
                        })
                        .forEach(files::add);
            }
        }
        return files;
    }

    @Test
    @DisplayName("il nome precedente non compare da nessuna parte che un atleta possa leggere")
    void theOldNameIsGone() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : readable()) {
            String old = oldNameIn(Files.readString(file, StandardCharsets.UTF_8));
            if (old != null) {
                offenders.add(file + " -> " + old);
            }
        }

        assertThat(offenders)
                .as("nei .properties si nasconde come sequenza di escape, che nessuna ricerca del"
                        + " nome in chiaro trova")
                .isEmpty();
    }

    /** La forma del nome vecchio trovata nel testo, o {@code null}: senza guardare le maiuscole, ne' del nome ne' dell'escape. */
    static String oldNameIn(String content) {
        String lower = content.toLowerCase(java.util.Locale.ROOT);
        return GONE.stream().filter(old -> lower.contains(old.toLowerCase(java.util.Locale.ROOT))).findFirst().orElse(null);
    }

    @Test
    @DisplayName("la guardia vede ogni grafia del nome vecchio, e lascia passare il nome nuovo")
    void theGuardSeesEverySpelling() {
        for (String spelling : List.of("Koraei", "KORAEI", "Koræi", "KORÆI", "Kor\\u00E6i", "KOR\\u00c6I", "kor\\u00e6i")) {
            assertThat(oldNameIn("x=" + spelling + " non offre")).as(spelling).isNotNull();
        }
        assertThat(oldNameIn("x=Hybrx non offre consigli")).isNull();
    }

    @Test
    @DisplayName("e i due dizionari il nome nuovo lo dicono davvero")
    void andTheNewOneIsThere() throws IOException {
        // Senza questa meta' il test sopra passerebbe anche su due dizionari vuoti.
        assertThat(Files.readString(Path.of("src/main/resources/messages.properties")))
                .contains("Hybrx");
        assertThat(Files.readString(Path.of("src/main/resources/messages_it.properties")))
                .contains("Hybrx");
    }
}
