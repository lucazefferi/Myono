package app.myono.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Scan S-046: un ordinamento con {@code LIMIT} decide anche i pari merito.
 *
 * <p>Senza un secondo criterio unico, due righe con lo stesso istante (un orologio e una fonte esterna, una
 * seduta scritta a mano) sono un pareggio che PostgreSQL può rompere in modo diverso a ogni query:
 * al confine fra due pagine una riga compare due volte e l'altra mai, e il suggerimento della home
 * fra le schede mai usate cambia da una resa all'altra. Un fatto sul testo SQL, e leggere il testo è
 * il modo giusto di guardarlo: il difetto non si riproduce a comando su un database di prova.
 */
class ATieIsBrokenTheSameWayTest {

    private static String read(String name) throws IOException {
        return Files.readString(Path.of("src/main/java/app/myono/repository/" + name),
                StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("le tre pagine ordinate finiscono sull'id")
    void everyPagedOrderEndsOnTheId() throws IOException {
        // Dal 04/10 gli allenamenti si leggono anche dal più vecchio (lo strumento del coach per le prime
        // corse): tutti e due i versi finiscono sull'id.
        assertThat(read("ActivityQueryRepository.java"))
                .contains("ORDER BY start_time DESC, id DESC LIMIT ?")
                .contains("ORDER BY start_time ASC, id ASC LIMIT ?");
        // Dal 03/10 la pagina e la finestra per data sono un testo solo, con il LIMIT in un segnaposto: l'ordine
        // finisce sull'id prima del segnaposto, e il segnaposto e' una delle due forme.
        assertThat(read("TrainingHistoryRepository.java"))
                .contains("ORDER BY started_at DESC, id DESC\n                %5$s")
                .contains("String paging = since ? \"LIMIT ?\" : \"LIMIT ? OFFSET ?\";");
        assertThat(read("WeekProgressRepository.java"))
                .contains("ORDER BY last_run ASC NULLS FIRST, p.id\n                LIMIT ?");
    }
}
