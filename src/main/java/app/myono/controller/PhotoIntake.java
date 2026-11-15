package app.myono.controller;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import app.myono.dto.UploadedImage;
import app.myono.service.ImageShrink;
import app.myono.service.PhotoLimits;

/**
 * Turning what arrived in a request into photographs, and refusing what should never be read.
 *
 * <p>The order is the whole point. Every one of these uploads used to be materialised with {@code
 * getBytes()} first and judged afterwards, so a 44 MiB request was read into the heap in full and
 * then rejected for being too large — a refusal that costs exactly as much memory as an acceptance.
 * A load test watched three of those land at once. {@code MultipartFile.getSize()} and the declared
 * content type are both known before a byte is copied, and between them they answer the two
 * questions that reject almost everything worth rejecting.
 *
 * <p>The same loop was also written out five times, once per controller that takes a photograph, and
 * a size check added to four of them would be a size check on none: the loop goes to the fifth.
 *
 * <p>In the controller package, because it is the one place that knows what a
 * {@link MultipartFile} is. The limits it applies are not written here: they are read through
 * {@link PhotoLimits}, the public door to the ceiling and the accepted types that the services
 * keep package-private - copying them next door is how two files start disagreeing about what an
 * image is.
 */
@Component
public class PhotoIntake {

    private static final Logger log = LoggerFactory.getLogger(PhotoIntake.class);

    /** La frase di una foto che non si è potuta leggere adesso: il server era occupato con altre (14/11). */
    public static final String BUSY = "photo.error.busy";

    /**
     * Il volume del database ({@code DiskSpace}): quasi pieno, nessuna foto si legge (15/11, DA-FARE §96). Null nelle prove
     * che costruiscono la classe a mano senza: lì il disco non c'è.
     */
    private final app.myono.service.DiskSpace disk;

    /** Senza il controllo del disco: le prove che costruiscono la classe a mano. */
    public PhotoIntake() {
        this(null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PhotoIntake(app.myono.service.DiskSpace disk) {
        this.disk = disk;
    }

    /**
     * What came in, or the first reason none of it will be used.
     *
     * @param images  the photographs, read and ready; empty when nothing usable arrived
     * @param errorKey the message to show instead, or null when everything passed
     */
    public record Taken(List<UploadedImage> images, String errorKey) {
        /** Le collezioni ricevute, copiate: il record non cambia con chi le ha passate (DECISIONI 2026-11-13 (17)). */
        public Taken {
            images = images == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(images));
        }

        public boolean refused() {
            return errorKey != null;
        }
    }

    /**
     * Reads the uploads that are worth reading, and says why it stopped if it stopped.
     *
     * <p>Empty parts are skipped rather than refused: a form with an optional file field posts one
     * whether or not anybody chose a file, and treating that as an error would refuse a chat message
     * for not having a photograph attached to it.
     *
     * <p>The first genuine problem ends the whole request. Reading three of six pages and sending
     * them would be worse than refusing: a diet plan read from half a document is wrong in a way the
     * athlete cannot see.
     */
    public Taken from(List<MultipartFile> uploads) {
        List<UploadedImage> images = new ArrayList<>();
        if (uploads == null) {
            return new Taken(images, null);
        }

        // First pass: judge every part, read none of them.
        //
        // Two passes and not one, and a test is what settled it. Checking the running total as it
        // went meant a seven-part request had already copied the first six before the total tripped -
        // sixty megabytes allocated to reach a refusal. The declared sizes are all known up front, so
        // a request that is going to be turned away can be turned away having read nothing at all.
        long total = 0;
        List<MultipartFile> worthReading = new ArrayList<>();
        for (MultipartFile upload : uploads) {
            if (upload == null || upload.isEmpty()) {
                // A form with an optional file field posts one whether or not anybody chose a file.
                continue;
            }
            if (upload.getSize() > PhotoLimits.maxBytesPerImage()) {
                return new Taken(List.of(), "photo.error.tooLarge");
            }
            if (!PhotoLimits.accepts(upload.getContentType())) {
                return new Taken(List.of(), "photo.error.notAnImage");
            }
            total += upload.getSize();
            if (total > PhotoLimits.maxBytesPerRequest()) {
                return new Taken(List.of(), "photo.error.tooLarge");
            }
            worthReading.add(upload);
        }

        // Il disco del database quasi pieno (15/11): una foto letta diventa righe - il pasto, la scheda, i valori delle
        // analisi, il messaggio - e una chiamata pagata al modello. Rifiutata qui, prima di decodificarla, con la frase di
        // tutte le superfici; un modulo senza foto passa, perché il suo salvataggio è piccolo. Fino al 15/11 il controllo
        // c'era solo sulla chat, sui .FIT, sul telefono e sulle sedute (DA-FARE §96).
        if (!worthReading.isEmpty() && disk != null && disk.almostFull()) {
            log.info("Photo not read: the database volume is almost full");
            return new Taken(List.of(), app.myono.service.DiskSpace.FULL);
        }

        // Second pass: now copy what has already been agreed to.
        for (MultipartFile upload : worthReading) {
            try {
                // Smaller before anything else holds it: the model's request copies the base64 of
                // every photo several times over, and six phone photos at full size were enough
                // to end the process (scan S-048). See ImageShrink.
                UploadedImage written = ImageShrink.forTheModel(
                        new UploadedImage(upload.getContentType(), upload.getBytes()));
                if (written == null) {
                    // Declared as a photo and not one: what cannot be written again here does not
                    // leave with its metadata (scan S-133), and it ends the request like any other
                    // genuine problem.
                    return new Taken(List.of(), "photo.error.notAnImage");
                }
                images.add(written);
            } catch (ImageShrink.Busy busy) {
                // Il server sta già decodificando altre foto (14/11, ImageShrink.DECODERS): la foto è buona, è il momento
                // che non lo è. Finisce la richiesta come ogni problema vero - mezza scheda letta sarebbe peggio - e la
                // frase dice di riprovare, non che il file è sbagliato.
                log.info("Photo not read: the image decoders are busy");
                return new Taken(List.of(), BUSY);
            } catch (IOException unreadable) {
                // The upload was announced and then could not be read: a connection that went away
                // mid-request, most likely. Nothing the athlete did wrong and nothing they can fix by
                // being told the file is invalid, so it is logged and the request carries on with
                // what did arrive.
                log.warn("Could not read an uploaded photograph: {}", unreadable.toString());
            }
        }
        return new Taken(images, null);
    }
}
