package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;

import app.myono.service.PhotoLimits;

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
        Path spool = temp.resolve("shm").resolve("myono-uploads");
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
     *
     * <p>Scan S-241: il confronto e' con <b>una</b> richiesta, non due. In produzione lo spool ha 61 MB
     * liberi e la richiesta piu' grande era 64 MB: il WARN diceva «due la riempiono» quando non ci
     * stava nemmeno una.
     */
    @Test
    @DisplayName("lo spool dice su cosa sta: memoria, disco, o memoria che non tiene una richiesta")
    void theSpoolSaysWhatItSitsOn() {
        assertThat(UploadHygieneConfig.judge("tmpfs", 3 * LARGEST_REQUEST, LARGEST_REQUEST))
                .isEqualTo(UploadHygieneConfig.Spool.MEMORY);
        assertThat(UploadHygieneConfig.judge("tmpfs", LARGEST_REQUEST + LARGEST_REQUEST / 2, LARGEST_REQUEST))
                .as("una richiesta della misura piu' grande ci sta: memoria, senza avviso")
                .isEqualTo(UploadHygieneConfig.Spool.MEMORY);
        assertThat(UploadHygieneConfig.judge("tmpfs", LARGEST_REQUEST - 1, LARGEST_REQUEST))
                .as("nemmeno una richiesta della misura piu' grande ci sta")
                .isEqualTo(UploadHygieneConfig.Spool.TOO_SMALL);
        assertThat(UploadHygieneConfig.judge("ext4", Long.MAX_VALUE, LARGEST_REQUEST))
                .isEqualTo(UploadHygieneConfig.Spool.DISK);
        assertThat(UploadHygieneConfig.judge("overlay", Long.MAX_VALUE, LARGEST_REQUEST))
                .isEqualTo(UploadHygieneConfig.Spool.DISK);
    }

    /**
     * Scan S-241, il numero letto: la riga d'avvio di produzione del 02/10 dice 61 MB liberi su
     * {@code /dev/shm}. La richiesta piu' grande che il servlet accetta sta sotto, e il tetto delle foto
     * che l'applicazione conta sta sotto a quella - se no il suo messaggio non arriva mai.
     */
    @Test
    @DisplayName("la richiesta piu' grande sta nei 61 MB dello spool di produzione")
    void theLargestRequestFitsTheProductionSpool() throws IOException {
        long productionSpool = 61L * 1024 * 1024;
        Properties properties = new Properties();
        try (var in = Files.newInputStream(Path.of("src/main/resources/application.properties"))) {
            properties.load(in);
        }
        long largest = DataSize.parse(properties.getProperty("spring.servlet.multipart.max-request-size")).toBytes();
        long perFile = DataSize.parse(properties.getProperty("spring.servlet.multipart.max-file-size")).toBytes();

        assertThat(UploadHygieneConfig.judge("tmpfs", productionSpool, largest))
                .isEqualTo(UploadHygieneConfig.Spool.MEMORY);
        assertThat(perFile).isLessThanOrEqualTo(largest);
        assertThat(PhotoLimits.maxBytesPerRequest())
                .as("il tetto delle foto sotto quello del servlet, o «foto troppo grandi» non si legge mai")
                .isLessThan(largest);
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
                && Files.getFileStore(shm).getUsableSpace() >= LARGEST_REQUEST,
                "no /dev/shm tmpfs large enough on this machine");
        Path spool = shm.resolve("myono-uploads-test-" + ProcessHandle.current().pid());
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
                .contains("UPLOAD_TMP_DIR=/dev/shm/myono-uploads");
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
