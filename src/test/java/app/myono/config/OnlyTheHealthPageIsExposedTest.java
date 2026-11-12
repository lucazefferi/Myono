package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Di Actuator si espone la pagina di salute, e nient'altro: è una pagina pubblica dal 12/11.
 *
 * <p>Fino al 12/11 questa prova si chiamava {@code ManagementPortGuardTest} e teneva un'altra regola: Actuator su una
 * porta a parte, mai quella pubblica (audit di settembre 2026, M-13). La porta a parte non c'è più - Luca: <i>«userei
 * /actuator/health con la config che ti ho detto»</i> - quindi tutta la sicurezza sta nell'elenco di quello che si
 * espone, e in quello che la pagina dice. Qui si guarda il file che parte in produzione, perché un elenco è un fatto
 * della configurazione; la risposta vera la guarda {@code TheHealthPageSaysOnlyUpIT}, su un server acceso.
 */
class OnlyTheHealthPageIsExposedTest {

    private static Properties committed(String file) throws IOException {
        Properties properties = new Properties();
        try (var in = Files.newBufferedReader(Path.of("src/main/resources", file), StandardCharsets.UTF_8)) {
            properties.load(in);
        }
        return properties;
    }

    /**
     * Le righe {@code management.*} sono quelle di Fedelix e nessun'altra (Luca, 12/11: <i>«devi usare quelle»</i>): tre.
     * Una quarta, messa il 12/11 senza che nessuno l'avesse chiesta, spegneva le sonde e allontanava le due
     * applicazioni; se ne serve un'altra, la si decide prima in tutte e due.
     */
    @Test
    @DisplayName("le righe di Actuator sono le tre di Fedelix, senza aggiunte")
    void theLinesAreTheThreeAndNoOther() throws IOException {
        assertThat(committed("application.properties").stringPropertyNames())
                .filteredOn(name -> name.startsWith("management."))
                .containsExactlyInAnyOrder("management.endpoints.web.exposure.include",
                        "management.endpoints.web.discovery.enabled", "management.health.db.enabled");
    }

    @Test
    @DisplayName("si espone solo health, senza indice e senza interrogare il database")
    void onlyHealthWithoutIndexOrDatabase() throws IOException {
        Properties properties = committed("application.properties");

        assertThat(properties.getProperty("management.endpoints.web.exposure.include"))
                .as("metrics, env, heapdump e loggers su una porta pubblica sono una fuga di notizie")
                .isEqualTo("health");
        assertThat(properties.getProperty("management.endpoints.web.discovery.enabled")).isEqualTo("false");
        assertThat(properties.getProperty("management.health.db.enabled"))
                .as("una pagina aperta a tutti non fa una query per chiamata").isEqualTo("false");
    }

    @Test
    @DisplayName("nessun file accende i dettagli, una porta a parte, o un altro percorso")
    void nothingTurnsOnDetailsOrMovesThePage() throws IOException {
        for (String file : List.of("application.properties", "application-prod.properties",
                "application-local.properties")) {
            Properties properties = committed(file);
            assertThat(properties.stringPropertyNames()).as(file)
                    .doesNotContain("management.endpoint.health.show-details",
                            "management.endpoint.health.show-components",
                            // Le sonde restano accese, come in Fedelix: Railway chiama /actuator/health/readiness.
                            "management.endpoint.health.probes.enabled",
                            // Con una porta a parte SecurityConfig non aprirebbe la pagina, e il deploy non passerebbe.
                            "management.server.port",
                            // Railway la chiama a /actuator/health: spostarla la toglie da sotto al deploy.
                            "management.endpoints.web.base-path",
                            "management.endpoints.web.path-mapping.health");
            if (!file.equals("application.properties")) {
                assertThat(properties.stringPropertyNames()).as(file)
                        .doesNotContain("management.endpoints.web.exposure.include");
            }
        }
    }
}
