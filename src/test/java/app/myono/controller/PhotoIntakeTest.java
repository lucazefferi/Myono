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
        PhotoIntake.Taken taken = intake.from(List.of(photo(1024)), PhotoIntake.PAPER);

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

        PhotoIntake.Taken taken = intake.from(List.of(huge), PhotoIntake.PAPER);

        assertThat(taken.errorKey()).isEqualTo("photo.error.tooLarge");
        assertThat(taken.images()).isEmpty();
    }

    @Test
    @DisplayName("a type we do not accept is refused without being read either")
    void aWrongTypeIsNeverReadEither() {
        MultipartFile pdf = unreadableOfSize(1024, "application/pdf");

        assertThat(intake.from(List.of(pdf), PhotoIntake.PAPER).errorKey()).isEqualTo("photo.error.notAnImage");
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
        assertThat(intake.from(many, PhotoIntake.SCHEDULE).errorKey()).isEqualTo("photo.error.tooLarge");
    }

    /**
     * A form with an optional file field posts one whether or not anybody chose a file. Treating that
     * as an error would refuse a chat message for not having a photograph attached to it.
     */
    @Test
    @DisplayName("empty parts are skipped, not refused")
    void emptyPartsAreNotAnError() {
        MultipartFile nothing = new MockMultipartFile("photo", "", "image/jpeg", new byte[0]);

        PhotoIntake.Taken taken = intake.from(List.of(nothing), PhotoIntake.PAPER);

        assertThat(taken.refused()).isFalse();
        assertThat(taken.images()).isEmpty();
        assertThat(intake.from(null, PhotoIntake.PAPER).refused()).isFalse();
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
                photo(1024)), PhotoIntake.PAPER);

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

        PhotoIntake.Taken taken = intake.from(List.of(broken, photo(512)), PhotoIntake.PAPER);

        assertThat(taken.refused()).isFalse();
        assertThat(taken.images()).hasSize(1);
    }


    /**
     * 25/11, Luca, con 36 foto scelte sulla pagina dei referti: oltre il numero della superficie il server risponde con la
     * sua frase e non apre niente. Le parti qui esplodono se qualcuno le legge.
     */
    @Test
    @DisplayName("una foto oltre il numero della superficie: rifiutato, e nessuna parte aperta")
    void overTheMostNothingIsOpened() {
        List<MultipartFile> seven = new java.util.ArrayList<>();
        for (int i = 0; i < PhotoIntake.PAPER.photos() + 1; i++) {
            seven.add(unreadableOfSize(1024, "image/jpeg"));
        }

        assertThat(PhotoIntake.overTheMost(seven, PhotoIntake.PAPER)).isEqualTo("paper.scan.error.tooManyPhotos");
        PhotoIntake.Taken taken = intake.from(seven, PhotoIntake.PAPER);
        assertThat(taken.errorKey()).isEqualTo("paper.scan.error.tooManyPhotos");
        assertThat(taken.images()).isEmpty();
    }

    @Test
    @DisplayName("al numero esatto passa, e le parti vuote di un campo senza scelta non contano")
    void theMostItselfPassesAndEmptyPartsDoNotCount() {
        List<MultipartFile> six = new java.util.ArrayList<>();
        for (int i = 0; i < PhotoIntake.PAPER.photos(); i++) {
            six.add(photo(64));
        }
        six.add(new MockMultipartFile("photo", "", "application/octet-stream", new byte[0]));

        assertThat(PhotoIntake.overTheMost(six, PhotoIntake.PAPER)).isNull();
        assertThat(intake.from(six, PhotoIntake.PAPER).images()).hasSize(PhotoIntake.PAPER.photos());
    }

    @Test
    @DisplayName("ogni superficie prende il numero del servizio che legge")
    void everySurfaceTakesItsReadersNumber() {
        assertThat(PhotoIntake.CHAT.photos()).isEqualTo(app.myono.service.ChatService.MAX_PHOTOS);
        assertThat(PhotoIntake.CHARTS.photos()).isEqualTo(app.myono.service.ChatService.MAX_WORKOUT_PHOTOS);
        assertThat(PhotoIntake.MEAL.photos()).isEqualTo(app.myono.service.MealEstimateService.MAX_PHOTOS);
        assertThat(PhotoIntake.DIET.photos()).isEqualTo(app.myono.service.DietVisionService.MAX_PAGES);
        assertThat(PhotoIntake.PAPER.photos()).isEqualTo(app.myono.service.MedicalPaperReader.MAX_PAGES);
        assertThat(PhotoIntake.SCHEDULE.photos()).isEqualTo(app.myono.service.ScheduleVisionService.MAX_PHOTOS);
    }
}
