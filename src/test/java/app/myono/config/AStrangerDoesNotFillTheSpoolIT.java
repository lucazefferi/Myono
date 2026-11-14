package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import jakarta.servlet.MultipartConfigElement;
import jakarta.servlet.ServletContext;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;

/**
 * Un multipart di chi non ha fatto l'accesso non arriva allo spool: rifiutato prima che Tomcat ne legga le parti (14/11).
 *
 * <p>Il {@code CsrfFilter} chiama {@code getParameter}, e per un {@code multipart/form-data} Tomcat legge allora il corpo e
 * lo scrive nello spool - su {@code /dev/shm} in produzione, 61 MB - prima che il gettone mancante lo rifiuti. Due
 * richieste anonime da 48 MB lo riempivano. Su un Tomcat vero, perché è lui che scrive lo spool e MockMvc non ne ha uno:
 * una connessione a mano manda le intestazioni e l'inizio di un file, si ferma, e guarda la cartella dove Tomcat appoggia
 * le parti (la cartella temporanea del contesto, quando {@code spring.servlet.multipart.location} è vuota, come qui). Con
 * {@link UploadGate} la risposta arriva subito - il rimando di una sessione scaduta - e la cartella resta senza file;
 * senza, Tomcat sta scrivendo il file e la risposta aspetta il resto del corpo.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@RequiresDocker
class AStrangerDoesNotFillTheSpoolIT extends DatabaseIntegrationTestBase {

    private static final String BOUNDARY = "----confine";

    @Autowired
    private ServletWebServerApplicationContext context;

    @Autowired
    private MultipartConfigElement multipart;

    @Test
    @DisplayName("un multipart anonimo: rimandato all'accesso subito, e nello spool niente")
    void aStrangersUploadNeverReachesTheSpool() throws Exception {
        Path spool = ((File) context.getServletContext().getAttribute(ServletContext.TEMPDIR)).toPath();
        assertThat(uploadsIn(spool)).as("lo spool vuoto prima della prova").isEmpty();

        try (Socket socket = new Socket("localhost", context.getWebServer().getPort())) {
            socket.setSoTimeout(10_000);
            OutputStream out = socket.getOutputStream();
            String start = "--" + BOUNDARY + "\r\n"
                    + "Content-Disposition: form-data; name=\"photo\"; filename=\"pasto.jpg\"\r\n"
                    + "Content-Type: image/jpeg\r\n\r\n";
            long declared = 20L * 1024 * 1024;
            out.write(("POST /nutrition HTTP/1.1\r\n"
                    + "Host: localhost\r\n"
                    + "Content-Type: multipart/form-data; boundary=" + BOUNDARY + "\r\n"
                    + "Content-Length: " + declared + "\r\n"
                    + "Connection: close\r\n\r\n" + start).getBytes(StandardCharsets.US_ASCII));
            out.write(new byte[64 * 1024]);
            out.flush();
            // Il tempo che Tomcat, se legge le parti, apra il file e ci scriva i primi 64 KB.
            Thread.sleep(1_000);

            assertThat(uploadsIn(spool)).as("file di un anonimo nello spool, mentre la richiesta è in corso").isEmpty();
            BufferedReader answer = new BufferedReader(new InputStreamReader(socket.getInputStream(),
                    StandardCharsets.US_ASCII));
            String status = answer.readLine();
            List<String> headers = new ArrayList<>();
            for (String line = answer.readLine(); line != null && !line.isEmpty(); line = answer.readLine()) {
                headers.add(line);
            }

            assertThat(status).as("la risposta, prima che il corpo sia arrivato").contains(" 302 ");
            assertThat(headers).anySatisfy(header -> assertThat(header.toLowerCase(java.util.Locale.ROOT))
                    .startsWith("location:").endsWith("/login?expired"));
        }
    }

    @Test
    @DisplayName("una richiesta della misura massima ci sta da sola nel tetto dello spool")
    void theLargestRequestFitsTheBudget() {
        assertThat(multipart.getMaxRequestSize()).as("spring.servlet.multipart.max-request-size").isPositive();
        assertThat(UploadGate.SPOOL_BUDGET_KB * 1024L).isGreaterThanOrEqualTo(multipart.getMaxRequestSize());
        assertThat(UploadGate.UNKNOWN_LENGTH_KB * 1024L).as("un caricamento senza lunghezza conta per il più grande")
                .isEqualTo(multipart.getMaxRequestSize());
    }

    /** I file che Tomcat scrive per le parti di un multipart ({@code upload_…tmp}), in qualunque sotto-cartella. */
    private static List<Path> uploadsIn(Path spool) throws IOException {
        if (!Files.isDirectory(spool)) {
            return List.of();
        }
        try (Stream<Path> files = Files.walk(spool)) {
            return files.filter(file -> file.getFileName().toString().startsWith("upload_")).toList();
        }
    }
}
