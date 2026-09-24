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

    private static final long LARGEST_REQUEST = 64L * 1024 * 1024;

    @Test
    @DisplayName("la directory di spool configurata viene creata all'avvio, perche' un tmpfs nasce vuoto")
    void theSpoolDirectoryIsCreated(@TempDir Path temp) {
        Path spool = temp.resolve("shm").resolve("hybrx-uploads");
        assertThat(spool).doesNotExist();

        UploadHygieneConfig.ensureUploadDirectoryExists(spool.toString(), LARGEST_REQUEST);

        assertThat(spool).isDirectory();
    }

    @Test
    @DisplayName("senza una posizione configurata non si tocca niente, e lo si dice")
    void withoutALocationNothingHappens() {
        assertThat(UploadHygieneConfig.ensureUploadDirectoryExists("", LARGEST_REQUEST))
                .isEqualTo(UploadHygieneConfig.Spool.NOT_CONFIGURED);
        assertThat(UploadHygieneConfig.ensureUploadDirectoryExists(null, LARGEST_REQUEST))
                .isEqualTo(UploadHygieneConfig.Spool.NOT_CONFIGURED);
    }

    /**
     * Scan S-117: {@code /dev/shm} era una promessa sulla memoria che nessuno controllava. Il
     * giudizio si prova sui tre casi, e poi sul file system vero di questa macchina: una directory
     * sotto la cartella del build sta sul disco, e {@code /dev/shm} - dove c'e' ed e' un tmpfs - no.
     */
    @Test
    @DisplayName("lo spool dice su cosa sta: memoria, disco, o memoria troppo piccola")
    void theSpoolSaysWhatItSitsOn() {
        assertThat(UploadHygieneConfig.judge("tmpfs", 3 * LARGEST_REQUEST, LARGEST_REQUEST))
                .isEqualTo(UploadHygieneConfig.Spool.MEMORY);
        assertThat(UploadHygieneConfig.judge("tmpfs", LARGEST_REQUEST, LARGEST_REQUEST))
                .as("due richieste della misura piu' grande non ci stanno")
                .isEqualTo(UploadHygieneConfig.Spool.TOO_SMALL);
        assertThat(UploadHygieneConfig.judge("ext4", Long.MAX_VALUE, LARGEST_REQUEST))
                .isEqualTo(UploadHygieneConfig.Spool.DISK);
        assertThat(UploadHygieneConfig.judge("overlay", Long.MAX_VALUE, LARGEST_REQUEST))
                .isEqualTo(UploadHygieneConfig.Spool.DISK);
    }

    @Test
    @DisplayName("una directory sul disco si riconosce come disco, sul file system vero")
    void aDirectoryOnDiskIsSaidToBeDisk() throws IOException {
        Path build = Files.createDirectories(Path.of("target", "spool-on-disk"));
        org.junit.jupiter.api.Assumptions.assumeFalse(
                Files.getFileStore(build).type().equals("tmpfs"), "target/ is itself a tmpfs here");

        assertThat(UploadHygieneConfig.ensureUploadDirectoryExists(build.toString(), LARGEST_REQUEST))
                .isEqualTo(UploadHygieneConfig.Spool.DISK);
    }

    @Test
    @DisplayName("/dev/shm, dove e' un tmpfs, si riconosce come memoria")
    void devShmIsMemory() throws IOException {
        Path shm = Path.of("/dev/shm");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isDirectory(shm)
                && Files.getFileStore(shm).type().equals("tmpfs")
                && Files.getFileStore(shm).getUsableSpace() >= 2 * LARGEST_REQUEST,
                "no /dev/shm tmpfs large enough on this machine");
        Path spool = shm.resolve("hybrx-uploads-test-" + ProcessHandle.current().pid());
        try {
            assertThat(UploadHygieneConfig.ensureUploadDirectoryExists(spool.toString(), LARGEST_REQUEST))
                    .isEqualTo(UploadHygieneConfig.Spool.MEMORY);
        } finally {
            Files.deleteIfExists(spool);
        }
    }

    /** Un tmpfs che non si puo' creare non deve degradare in silenzio sul disco. */
    @Test
    @DisplayName("se la directory non si puo' creare l'avvio fallisce, non ripiega sul disco")
    void anUncreatableDirectoryFailsLoudly(@TempDir Path temp) throws IOException {
        Path file = Files.createFile(temp.resolve("not-a-directory"));

        assertThatThrownBy(() ->
                UploadHygieneConfig.ensureUploadDirectoryExists(file.resolve("uploads").toString(),
                        LARGEST_REQUEST))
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

    /**
     * La misura dello spazio è detta, non imposta: se il sistema non sa rispondere, l'avvio va avanti
     * con un avviso. Stava nello stesso {@code try} della creazione della cartella, e un
     * {@code IOException} di {@code getFileStore} fermava l'avvio - il contrario di quello che il
     * javadoc promette (scan, giro 3, S-185).
     */
    @org.junit.jupiter.api.Test
    void aSpoolThatCannotBeMeasuredDoesNotStopTheStart(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) {
        UploadHygieneConfig.Spool spool = UploadHygieneConfig.ensureUploadDirectoryExists(
                dir.resolve("spool").toString(), 64L * 1024 * 1024,
                path -> { throw new java.io.IOException("Mount point not found"); });

        org.assertj.core.api.Assertions.assertThat(spool).isEqualTo(UploadHygieneConfig.Spool.UNKNOWN);
        org.assertj.core.api.Assertions.assertThat(dir.resolve("spool")).isDirectory();
    }
}
