package app.hybrx.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Le fotografie non passano dal disco: né la copia di ImageIO, né lo spool di Tomcat sul disco.
 *
 * <p>Audit di sicurezza di settembre 2026, M-6. Verificato eseguendo, non leggendo: la proprietà
 * che conta è il valore che {@code ImageIO} ha in questo processo, e la directory che esiste.
 */
class PhotosDoNotTouchTheDiskTest {

    @Test
    @DisplayName("ImageIO decodifica in memoria: nessuna copia temporanea dell'originale")
    void imageIoDoesNotCacheToDisk() {
        ImageIO.setUseCache(true); // il default, che e' quello da spegnere

        UploadHygieneConfig.keepImageIoInMemory();

        assertThat(ImageIO.getUseCache())
                .as("con la cache accesa l'originale - EXIF e GPS compresi - finisce in un file")
                .isFalse();
    }

    @Test
    @DisplayName("la directory di spool configurata viene creata all'avvio, perche' un tmpfs nasce vuoto")
    void theSpoolDirectoryIsCreated(@TempDir Path temp) {
        Path spool = temp.resolve("shm").resolve("hybrx-uploads");
        assertThat(spool).doesNotExist();

        UploadHygieneConfig.ensureUploadDirectoryExists(spool.toString());

        assertThat(spool).isDirectory();
    }

    @Test
    @DisplayName("senza una posizione configurata non si tocca niente")
    void withoutALocationNothingHappens() {
        UploadHygieneConfig.ensureUploadDirectoryExists("");
        UploadHygieneConfig.ensureUploadDirectoryExists(null);
    }

    /** Un tmpfs che non si puo' creare non deve degradare in silenzio sul disco. */
    @Test
    @DisplayName("se la directory non si puo' creare l'avvio fallisce, non ripiega sul disco")
    void anUncreatableDirectoryFailsLoudly(@TempDir Path temp) throws IOException {
        Path file = Files.createFile(temp.resolve("not-a-directory"));

        assertThatThrownBy(() ->
                UploadHygieneConfig.ensureUploadDirectoryExists(file.resolve("uploads").toString()))
                .isInstanceOf(UncheckedIOException.class);
    }

    @Test
    @DisplayName("il Dockerfile mette lo spool su tmpfs e le proprieta' leggono quella variabile")
    void theDockerfilePointsAtTmpfs() throws IOException {
        assertThat(Files.readString(Path.of("Dockerfile")))
                .contains("UPLOAD_TMP_DIR=/dev/shm/hybrx-uploads");
        assertThat(Files.readString(Path.of("src/main/resources/application.properties")))
                .contains("spring.servlet.multipart.location=${UPLOAD_TMP_DIR:}");
    }
}
