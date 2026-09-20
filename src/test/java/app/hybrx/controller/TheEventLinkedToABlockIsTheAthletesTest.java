package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Un blocco di preparazione si collega solo a una gara dell'atleta.
 *
 * <p>{@code eventId} arrivava dalla richiesta e finiva in {@code linkTo} così com'era, mentre il
 * ramo gemello due righe sotto creava l'evento sotto {@code currentUser}. Scrittura cross-tenant
 * reale, danno nullo finché nessuno leggeva {@code getEventId()} — e il primo lettore avrebbe
 * stampato il nome della gara di qualcun altro. Audit di sicurezza di settembre 2026, B-1.
 *
 * <p>Sorgente e non runtime: la proprietà è «l'id passa dalla query con la proprietà dentro», un
 * fatto sul codice, e il controller ha undici dipendenze da costruire per una riga.
 */
class TheEventLinkedToABlockIsTheAthletesTest {

    @Test
    @DisplayName("l'id della gara si risolve con l'atleta dentro alla query prima di essere collegato")
    void theEventIsResolvedWithTheOwner() throws IOException {
        String source = Files.readString(
                Path.of("src/main/java/app/hybrx/controller/ProgrammeController.java"),
                StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//.*", "");

        int resolved = source.indexOf(
                "events.view(currentUser.get().id(), eventId, athlete.now().today())");
        int opened = source.indexOf("cycles.open(currentUser.get().id()");
        assertThat(resolved).as("la gara passa da view(userId, eventId, ...)").isGreaterThan(0);
        assertThat(opened).isGreaterThan(resolved);
        assertThat(source)
                .as("e il valore grezzo della richiesta non entra piu' nel blocco")
                .doesNotContain("java.util.UUID race = eventId;");
    }
}
