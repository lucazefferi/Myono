package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import app.myono.service.PhotoLimits;

/**
 * Refusing an upload without reading it.
 *
 * <p>A load test watched three simultaneous requests of about 44 MiB each be copied into the heap in
 * full and then rejected for being too large. The rejection was correct and the order was not: a
 * refusal that arrives after the allocation has cost exactly as much memory as an acceptance.
 * {@code MultipartFile} knows its declared size and content type before a byte is copied, and
 * between them they turn away almost everything worth turning away.
 *
 * <p>The test that matters here is {@link #anOversizedUploadIsNeverRead}: it uses a file that throws
 * if anybody touches its bytes, so "checked first" is proven rather than asserted.
 */
class PhotoIntakeTest {

    private final PhotoIntake intake = new PhotoIntake();

    /**
     * A real JPEG of this width, which the intake can decode and write again. Bytes that only claim
     * to be one are refused now (scan S-133), so the fixture has to be a photograph.
     */
    private static MultipartFile photo(int width) {
        java.awt.image.BufferedImage image =
                new java.awt.image.BufferedImage(width, width / 2, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        try {
            javax.imageio.ImageIO.write(image, "jpeg", out);
        } catch (IOException impossible) {
            throw new java.io.UncheckedIOException(impossible);
        }
        return new MockMultipartFile("photo", "meal.jpg", "image/jpeg", out.toByteArray());
    }

    /**
     * A part that reports a size and refuses to be read.
     *
     * <p>Allocating a genuine 11 MiB array would test the limit while doing the very thing the limit
     * exists to prevent. This one makes the property observable: if the intake reads before it
     * checks, the test fails with an exception rather than a wrong answer.
     */
    private static MultipartFile unreadableOfSize(long size, String contentType) {
        return new MockMultipartFile("photo", "huge.jpg", contentType, new byte[0]) {
            @Override
            public long getSize() {
                return size;
            }

            @Override
            public boolean isEmpty() {
                return false;
            }

            @Override
            public byte[] getBytes() {
                throw new AssertionError("the upload was read before its size was checked");
            }

            @Override
            public InputStream getInputStream() {
                throw new AssertionError("the upload was read before its size was checked");
            }
        };
    }

    @Test
    @DisplayName("an ordinary photograph comes through, written again as a JPEG")
    void anOrdinaryPhotographPassesThrough() {
        PhotoIntake.Taken taken = intake.from(List.of(photo(1024)));

        assertThat(taken.refused()).isFalse();
        assertThat(taken.images()).singleElement().satisfies(image -> {
            assertThat(image.contentType()).isEqualTo("image/jpeg");
            assertThat(image.content()).isNotEmpty();
        });
    }

    /** The whole point: judged from the envelope, never copied. */
    @Test
    @DisplayName("an oversized upload is refused without ever being read")
    void anOversizedUploadIsNeverRead() {
        MultipartFile huge = unreadableOfSize(PhotoLimits.maxBytesPerImage() + 1, "image/jpeg");

        PhotoIntake.Taken taken = intake.from(List.of(huge));

        assertThat(taken.errorKey()).isEqualTo("photo.error.tooLarge");
        assertThat(taken.images()).isEmpty();
    }

    @Test
    @DisplayName("a type we do not accept is refused without being read either")
    void aWrongTypeIsNeverReadEither() {
        MultipartFile pdf = unreadableOfSize(1024, "application/pdf");

        assertThat(intake.from(List.of(pdf)).errorKey()).isEqualTo("photo.error.notAnImage");
    }

    /**
     * The per-file ceiling alone does not bound a request: nothing stops forty parts each just under
     * it. And the total is judged across every part before any of them is read — this test is what
     * found the first version doing it as it went, which meant a seven-part request had already
     * copied sixty megabytes by the time the total tripped.
     */
    @Test
    @DisplayName("many parts under the per-file limit still cannot exceed the request limit")
    void theRequestTotalIsBoundedToo() {
        long each = PhotoLimits.maxBytesPerImage();
        List<MultipartFile> many = List.of(
                unreadableOfSize(each, "image/jpeg"), unreadableOfSize(each, "image/jpeg"),
                unreadableOfSize(each, "image/jpeg"), unreadableOfSize(each, "image/jpeg"),
                unreadableOfSize(each, "image/jpeg"), unreadableOfSize(each, "image/jpeg"),
                unreadableOfSize(each, "image/jpeg"));

        assertThat(PhotoLimits.maxBytesPerRequest()).isEqualTo(4 * each);
        assertThat(intake.from(many).errorKey()).isEqualTo("photo.error.tooLarge");
    }

    /**
     * A form with an optional file field posts one whether or not anybody chose a file. Treating that
     * as an error would refuse a chat message for not having a photograph attached to it.
     */
    @Test
    @DisplayName("empty parts are skipped, not refused")
    void emptyPartsAreNotAnError() {
        MultipartFile nothing = new MockMultipartFile("photo", "", "image/jpeg", new byte[0]);

        PhotoIntake.Taken taken = intake.from(List.of(nothing));

        assertThat(taken.refused()).isFalse();
        assertThat(taken.images()).isEmpty();
        assertThat(intake.from(null).refused()).isFalse();
    }

    /**
     * Reading three of six pages and sending them would be worse than refusing: a diet plan read from
     * half a document is wrong in a way the athlete cannot see.
     */
    @Test
    @DisplayName("one bad part refuses the whole request, not just itself")
    void oneBadPartEndsTheRequest() {
        PhotoIntake.Taken taken = intake.from(List.of(
                photo(1024),
                unreadableOfSize(PhotoLimits.maxBytesPerImage() + 1, "image/jpeg"),
                photo(1024)));

        assertThat(taken.refused()).isTrue();
        assertThat(taken.images())
                .as("nothing half-read goes on to a model")
                .isEmpty();
    }

    /**
     * An upload announced and then unreadable — a connection that went away mid-request — is nothing
     * the athlete did wrong and nothing they can fix by being told the file is invalid.
     */
    @Test
    @DisplayName("a part that cannot be read is dropped, and the rest of the request survives")
    void anUnreadablePartDoesNotSinkTheRequest() {
        MultipartFile broken = new MockMultipartFile("photo", "x.jpg", "image/jpeg", new byte[8]) {
            @Override
            public byte[] getBytes() throws IOException {
                throw new IOException("connection reset");
            }

            @Override
            public InputStream getInputStream() {
                return new ByteArrayInputStream(new byte[0]);
            }
        };

        PhotoIntake.Taken taken = intake.from(List.of(broken, photo(512)));

        assertThat(taken.refused()).isFalse();
        assertThat(taken.images()).hasSize(1);
    }

    /**
     * Il disco del database quasi pieno: nessuna foto si legge, su nessuna superficie, e la frase è quella di tutte (15/11,
     * DA-FARE §96). La foto che non si deve toccare lo prova: con il controllo dopo la lettura, la prova solleva. E un modulo
     * senza foto passa, perché il suo salvataggio è piccolo.
     */
    @Test
    @DisplayName("il disco quasi pieno: la foto non si legge e la frase lo dice; senza foto si passa")
    void aFullDiskReadsNoPhoto() {
        app.myono.service.DiskSpace full = org.mockito.Mockito.mock(app.myono.service.DiskSpace.class);
        org.mockito.Mockito.when(full.almostFull()).thenReturn(true);
        PhotoIntake guarded = new PhotoIntake(full);

        PhotoIntake.Taken refused = guarded.from(List.of(unreadableOfSize(1024, "image/jpeg")));
        assertThat(refused.errorKey()).isEqualTo(app.myono.service.DiskSpace.FULL);
        assertThat(refused.images()).isEmpty();

        MultipartFile nothingChosen = new MockMultipartFile("photo", "", "application/octet-stream", new byte[0]);
        assertThat(guarded.from(List.of(nothingChosen)).refused()).as("un modulo senza foto").isFalse();

        app.myono.service.DiskSpace roomy = org.mockito.Mockito.mock(app.myono.service.DiskSpace.class);
        assertThat(new PhotoIntake(roomy).from(List.of(photo(800))).images()).as("con spazio, si legge").hasSize(1);
    }
}
