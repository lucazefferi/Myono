package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.zip.CRC32;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import app.myono.controller.PhotoIntake;
import app.myono.repository.ProfilePhotoRepository;

/**
 * Due foto alla volta si decodificano, in tutto il processo, e la terza aspetta poco e poi dice «riprova» (14/11).
 *
 * <p>Una foto da telefono decodificata e ridisegnata sono 50-60 MB di heap e fino a due secondi di CPU, e con i thread
 * virtuali niente le contava: dieci caricamenti nello stesso istante erano dieci decodifiche su un heap di 1536 MB che
 * all'OutOfMemory chiude il processo. {@link ImageShrink#DECODERS} permessi, {@link ImageShrink#DECODER_WAIT_MS} di
 * attesa, e poi {@link ImageShrink.Busy}, che ogni chiamante dice con la sua frase di foto non letta.
 *
 * <p>Il semaforo è uno per il processo, quindi la prova lo riempie tenendo lei i permessi, da questo thread, e prova
 * dall'altro: il secondo aspetta e viene rifiutato allo scadere. E un permesso si restituisce anche quando la foto
 * solleva, o la terza foto rotta del giorno chiuderebbe le decodifiche per sempre.
 */
class TwoPhotosAreDecodedAtATimeTest {

    private int held;

    @AfterEach
    void giveBack() {
        for (; held > 0; held--) {
            ImageShrink.giveBackADecoder();
        }
        assertThat(ImageShrink.freeDecoders()).as("la prova lascia i permessi come li ha trovati")
                .isEqualTo(ImageShrink.DECODERS);
    }

    private void fillTheDecoders() throws InterruptedException {
        for (int i = 0; i < ImageShrink.DECODERS; i++) {
            assertThat(ImageShrink.holdADecoder()).as("un permesso perso da una prova di prima").isTrue();
            held++;
        }
    }

    @Test
    @DisplayName("con le decodifiche tutte prese, un'altra foto aspetta il suo tempo e poi è rifiutata come «occupato»")
    void theThirdWaitsAndIsRefused() throws Exception {
        byte[] photo = aPhoto();
        fillTheDecoders();

        long started = System.nanoTime();
        CompletableFuture<byte[]> other = CompletableFuture.supplyAsync(() -> {
            try {
                return ImageShrink.toJpeg(photo, ImageShrink.MODEL_EDGE_PX, 0.85f);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });

        assertThatThrownBy(() -> other.get(10, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class)
                .hasRootCauseInstanceOf(ImageShrink.Busy.class);
        long waited = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        assertThat(waited).as("ha aspettato il suo turno prima di rinunciare")
                .isGreaterThanOrEqualTo(ImageShrink.DECODER_WAIT_MS - 50L);
    }

    @Test
    @DisplayName("un permesso che si libera mentre aspetta: la foto passa")
    void aPermitThatComesBackInTimeIsTaken() throws Exception {
        byte[] photo = aPhoto();
        fillTheDecoders();

        CompletableFuture<byte[]> other = CompletableFuture.supplyAsync(() -> {
            try {
                return ImageShrink.toJpeg(photo, ImageShrink.MODEL_EDGE_PX, 0.85f);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
        Thread.sleep(200);
        ImageShrink.giveBackADecoder();
        held--;

        assertThat(other.get(10, TimeUnit.SECONDS)).isNotEmpty();
    }

    @Test
    @DisplayName("una foto che solleva restituisce il suo permesso")
    void aFailingPhotoGivesItsPermitBack() throws IOException {
        byte[] lies = aPngDeclaring(60_000, 60_000);
        for (int i = 0; i < ImageShrink.DECODERS + 1; i++) {
            assertThatThrownBy(() -> ImageShrink.toJpeg(lies, 256, 0.75f))
                    .isInstanceOf(IOException.class)
                    .isNotInstanceOf(ImageShrink.Busy.class);
        }
        assertThat(ImageShrink.freeDecoders()).isEqualTo(ImageShrink.DECODERS);
        assertThat(ImageShrink.toJpeg(aPhoto(), 256, 0.75f)).as("e le decodifiche restano aperte").isNotEmpty();
    }

    @Test
    @DisplayName("le foto per il modello: occupato diventa «riprova fra poco», non «non è una foto»")
    void theIntakeSaysTryAgain() throws Exception {
        MockMultipartFile upload = new MockMultipartFile("photo", "pasto.png", "image/png", aPhoto());
        fillTheDecoders();

        PhotoIntake.Taken taken = new PhotoIntake().from(List.of(upload), app.myono.controller.PhotoIntake.PAPER);

        assertThat(taken.errorKey()).isEqualTo(PhotoIntake.BUSY).isEqualTo("photo.error.busy");
        assertThat(taken.images()).isEmpty();
    }

    @Test
    @DisplayName("la foto del profilo: occupato diventa «riprova fra poco», e niente si scrive")
    void theProfilePhotoSaysTryAgain() throws Exception {
        ProfilePhotoRepository photos = mock(ProfilePhotoRepository.class);
        byte[] photo = aPhoto();
        fillTheDecoders();

        String refusal = new ProfilePhotoService(photos).replace(UUID.randomUUID(), "image/png", photo);

        assertThat(refusal).isEqualTo("photo.error.busy");
        verifyNoInteractions(photos);
    }

    private static byte[] aPhoto() throws IOException {
        BufferedImage image = new BufferedImage(320, 240, BufferedImage.TYPE_INT_RGB);
        Graphics2D pen = image.createGraphics();
        pen.setColor(Color.ORANGE);
        pen.fillRect(0, 0, 320, 240);
        pen.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    /** Pochi byte di PNG che dicono di essere {@code width} per {@code height}: il trucco che il tetto dei pixel ferma. */
    private static byte[] aPngDeclaring(int width, int height) {
        ByteBuffer header = ByteBuffer.allocate(13).putInt(width).putInt(height)
                .put((byte) 8).put((byte) 2).put((byte) 0).put((byte) 0).put((byte) 0);
        byte[] type = "IHDR".getBytes(StandardCharsets.US_ASCII);
        CRC32 crc = new CRC32();
        crc.update(type);
        crc.update(header.array());
        return ByteBuffer.allocate(8 + 4 + 4 + 13 + 4)
                .put(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'})
                .putInt(13).put(type).put(header.array()).putInt((int) crc.getValue())
                .array();
    }
}
