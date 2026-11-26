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

    /**
     * Quante foto prende al più un invio di una superficie, e la frase che lo dice quando sono di più (25/11, Luca, sui
     * referti con 36 foto scelte e «fino a 6» scritto sopra: *«ogni selettore di foto non deve permettere di selezionare
     * più delle foto possibili, e lato be [...] se superiore a max errore, non deve nemmeno leggerli o aprirli»*).
     *
     * <p>Un posto solo per il numero: il server lo chiede qui prima di ogni altra cosa ({@link #overTheMost}), e la pagina lo
     * scrive sul selettore ({@code data-files-most}), che oltre il numero si svuota da sé (app.js, «Al più N file»). Il
     * numero viene dal servizio che legge, che lo ricontrolla per i chiamanti che non passano da qui.
     *
     * @param photos   le foto che un invio può portare
     * @param errorKey la frase del rifiuto, quella che il servizio usava già
     */
    public record Most(int photos, String errorKey) {
    }

    /** Un messaggio in chat. */
    public static final Most CHAT = new Most(app.myono.service.ChatService.MAX_PHOTOS, "photo.read.error.tooMany");
    /** Gli screenshot del «+» dei grafici di un allenamento, insieme o una raccolta alla volta ({@code of}). */
    public static final Most CHARTS = new Most(app.myono.service.ChatService.MAX_WORKOUT_PHOTOS,
            "photo.read.error.tooManyWorkout");
    /** Un pasto. */
    public static final Most MEAL = new Most(app.myono.service.MealEstimateService.MAX_PHOTOS, "nutrition.error.tooManyPhotos");
    /** Le pagine di una scheda alimentare. */
    public static final Most DIET = new Most(app.myono.service.DietVisionService.MAX_PAGES, "diet.scan.error.tooManyPhotos");
    /** Le pagine di analisi e referti, anche aggiunte a una voce. */
    public static final Most PAPER = new Most(app.myono.service.MedicalPaperReader.MAX_PAGES, "paper.scan.error.tooManyPhotos");
    /** Una scheda di palestra o una seduta a blocchi fotografata. */
    public static final Most SCHEDULE = new Most(app.myono.service.ScheduleVisionService.MAX_PHOTOS,
            "plan.scan.error.tooManyPhotos");

    /** La foto del profilo: il campo ne porta una sola, quindi non scatta mai; c'è perché ogni lettura dica il suo numero. */
    public static final Most PROFILE = new Most(1, "photo.error.missing");

    /**
     * Quante foto ha scelto davvero chi manda: le parti vuote non contano, perché un campo file senza scelta ne manda una.
     * Non legge niente: guarda solo se la parte c'è.
     */
    public static int chosen(List<MultipartFile> uploads) {
        if (uploads == null) {
            return 0;
        }
        int chosen = 0;
        for (MultipartFile upload : uploads) {
            if (upload != null && !upload.isEmpty()) {
                chosen++;
            }
        }
        return chosen;
    }

    /**
     * La frase del rifiuto quando le foto sono più di quelle che {@code most} prende, o null. Si chiede prima di tutto -
     * del tetto delle foto all'ora, del tetto dei messaggi, della lettura -: un invio troppo grande non apre un file e non
     * consuma niente. Prima del 25/11 il numero lo contavano solo i servizi, cioè dopo che ogni foto era stata copiata e
     * decodificata: 36 foto scelte su una pagina da sei erano 36 decodifiche per arrivare a «al massimo sei».
     */
    public static String overTheMost(List<MultipartFile> uploads, Most most) {
        return chosen(uploads) > most.photos() ? most.errorKey() : null;
    }

    /** La frase di una foto che non si è potuta leggere adesso: il server era occupato con altre (14/11). */
    public static final String BUSY = "photo.error.busy";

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
     * <p>More photographs than {@code most} end it before anything else, with nothing read.
     *
     * <p>The first genuine problem ends the whole request. Reading three of six pages and sending
     * them would be worse than refusing: a diet plan read from half a document is wrong in a way the
     * athlete cannot see.
     */
    public Taken from(List<MultipartFile> uploads, Most most) {
        List<UploadedImage> images = new ArrayList<>();
        if (uploads == null) {
            return new Taken(images, null);
        }
        // Prima ancora di guardare le misure: oltre il numero della superficie non si apre niente (25/11). I controller lo
        // chiedono già in cima; qui resta perché nessuna strada nuova arrivi alla lettura senza.
        String tooMany = overTheMost(uploads, most);
        if (tooMany != null) {
            return new Taken(List.of(), tooMany);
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
