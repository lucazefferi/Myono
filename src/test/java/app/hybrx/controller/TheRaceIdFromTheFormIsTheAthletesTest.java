package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L'id della gara che arriva dal modulo del programma vale solo se la gara è dell'atleta.
 *
 * <p>{@code eventId} arrivava dalla richiesta e finiva nel blocco così com'era, mentre il ramo
 * gemello due righe sotto creava l'evento sotto {@code currentUser}: scrittura cross-tenant reale.
 * Audit di sicurezza di settembre 2026, B-1. Dal 24/09 il blocco l'id non lo tiene più (scan S-164,
 * nessuno lo leggeva), e l'id decide solo se la gara è già segnata: un id altrui è come se non fosse
 * arrivato, e la gara si segna.
 *
 * <p>Sorgente e non runtime: la proprietà è «l'id passa dalla query con la proprietà dentro», un
 * fatto sul codice, e il controller ha undici dipendenze da costruire per una riga.
 */
class TheRaceIdFromTheFormIsTheAthletesTest {

    @Test
    @DisplayName("l'id della gara si risolve con l'atleta dentro alla query prima di aprire il blocco")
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
                .as("e il valore grezzo della richiesta non decide niente da solo")
                .doesNotContain("java.util.UUID race = eventId;")
                .doesNotContain("eventId != null ?");
    }
}
