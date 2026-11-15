package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import app.myono.util.RateLimiter;

/**
 * A ceiling on photographs, checked before a single byte is read.
 *
 * <p>Not a second AI budget. {@code AiBudgetGuard} counts completions and is consulted at the moment
 * a model would be called — by which time the upload has already been through {@code getBytes()} and
 * is sitting in the heap in full, and on the valid path Base64-encoded on top of that. A load test
 * watched three simultaneous requests of about 44 MiB each be read in their entirety before the size
 * limit rejected them: the budget could not have helped, because the memory was spent before it was
 * asked.
 *
 * <p>So the two limits bound different things. The budget bounds the bill; this bounds how much of
 * one process's heap a single account can be holding at once. What makes it worth its own test is
 * the part that is easy to get wrong: it must not fire on a request that carries no photograph.
 */
class PhotoUploadLimitTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private final PhotoUploadLimit limit = new PhotoUploadLimit(new RateLimiter(), 3);

    private static MultipartFile photo() {
        return new MockMultipartFile("photo", "meal.jpg", "image/jpeg", new byte[] {1, 2, 3});
    }

    private static MultipartFile nothing() {
        return new MockMultipartFile("photo", "", "image/jpeg", new byte[0]);
    }

    @Test
    @DisplayName("photographs are allowed up to the ceiling, then turned away")
    void theCeilingHolds() {
        assertThat(limit.blocks(ATHLETE, List.of(photo()))).isFalse();
        assertThat(limit.blocks(ATHLETE, List.of(photo()))).isFalse();
        assertThat(limit.blocks(ATHLETE, List.of(photo()))).isFalse();

        assertThat(limit.blocks(ATHLETE, List.of(photo())))
                .as("the fourth in the window, with a ceiling of three")
                .isTrue();
    }

    /**
     * Con il disco quasi pieno la foto la rifiuta {@code PhotoIntake}, e il gettone dell'ora non si spende (15/11, revisione):
     * cinque tentativi con il disco pieno, poi il disco liberato, e le tre foto dell'ora ci sono tutte.
     */
    @Test
    @DisplayName("il disco quasi pieno non spende il gettone delle foto")
    void aFullDiskSpendsNoToken() {
        app.myono.service.DiskSpace disk = org.mockito.Mockito.mock(app.myono.service.DiskSpace.class);
        org.mockito.Mockito.when(disk.almostFull()).thenReturn(true);
        PhotoUploadLimit guarded = new PhotoUploadLimit(new RateLimiter(), 3, disk);
        for (int i = 0; i < 5; i++) {
            assertThat(guarded.blocks(ATHLETE, List.of(photo()))).isFalse();
        }
        org.mockito.Mockito.when(disk.almostFull()).thenReturn(false);
        for (int i = 0; i < 3; i++) {
            assertThat(guarded.blocks(ATHLETE, List.of(photo()))).as("liberato il disco, la foto %d dell'ora", i + 1).isFalse();
        }
        assertThat(guarded.blocks(ATHLETE, List.of(photo()))).as("e la quarta si ferma").isTrue();
    }

    /**
     * The one that would be a bug rather than a limit. A chat message is usually only words, and a
     * text-only turn charged against a photograph budget would be an athlete blocked from writing by
     * a limit on something they never sent.
     */
    @Test
    @DisplayName("a request with no photograph is never charged, and never blocked")
    void wordsAreFree() {
        for (int i = 0; i < 50; i++) {
            assertThat(limit.blocks(ATHLETE, null)).isFalse();
            assertThat(limit.blocks(ATHLETE, List.of())).isFalse();
            assertThat(limit.blocks(ATHLETE, List.of(nothing()))).isFalse();
        }

        assertThat(limit.blocks(ATHLETE, List.of(photo())))
                .as("and the budget is untouched, so a real photograph still goes through")
                .isFalse();
    }

    @Test
    @DisplayName("one athlete's uploads do not count against another's")
    void theBucketIsPerAthlete() {
        UUID other = UUID.randomUUID();
        for (int i = 0; i < 3; i++) {
            limit.blocks(ATHLETE, List.of(photo()));
        }

        assertThat(limit.blocks(ATHLETE, List.of(photo()))).isTrue();
        assertThat(limit.blocks(other, List.of(photo()))).isFalse();
    }

    /**
     * Every endpoint that takes an upload has to ask, and no endpoint may read one itself.
     *
     * <p>Two properties, and the second is what makes the first hold. A limit applied on six paths of
     * seven is a limit on none of them — the loop goes to the seventh — and the way to stop an eighth
     * appearing unguarded is that no controller calls {@code getBytes()} at all: they all hand their
     * parts to {@link PhotoIntake}, which checks the declared size and type before copying anything.
     *
     * <p>That is the fix for what a load test found: three simultaneous requests of about 44 MiB were
     * read into the heap in full and then rejected for being too large. A refusal after the
     * allocation costs exactly as much memory as an acceptance.
     */
    @Test
    @DisplayName("every photo endpoint checks the limit, and none reads an upload itself")
    void noEndpointIsLeftOut() throws IOException {
        // MemoryController left the list on 03/10: the memory page no longer takes a photo, since no note
        // is written by hand any more (docs/DECISIONI.md 2026-10-03 (31)). OnboardingController on 31/10: the
        // picture step left the setup, and the schedule's photos go to TrainingPlanController.
        List<String> takingPhotos = List.of("ChatController", "DietPlanController",
                "NutritionController", "TrainingPlanController",
                "ProfilePhotoController");

        for (String controller : takingPhotos) {
            String source = Files.readString(
                    Path.of("src/main/java/app/myono/controller/" + controller + ".java"));
            assertThat(source)
                    .as("%s takes uploads and must be behind the per-athlete limit", controller)
                    .contains("photoLimit.blocks(");
        }
    }

    /**
     * The one place a <em>photograph</em> is turned into bytes, so the size check cannot be forgotten
     * by the next endpoint somebody adds.
     *
     * <p>{@code ImportController} is deliberately outside this: it takes {@code .FIT} files, not
     * photographs, and that path has its own shape — a cap on the number of files per request, its
     * own per-athlete rate limit, a signature check that rejects anything that is not a FIT before a
     * job is queued, and no Base64 amplification, because a FIT file is parsed here rather than
     * encoded into somebody's prompt. It checks each part's declared size before its own
     * {@code getBytes()} (scan S-014, {@code AnOversizedFitIsNeverReadTest}).
     */
    @Test
    @DisplayName("only the intake copies a photograph into the heap")
    void nobodyElseCallsGetBytes() throws IOException {
        try (var files = Files.walk(Path.of("src/main/java/app/myono/controller"))) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String name = file.getFileName().toString();
                if (name.equals("PhotoIntake.java") || name.equals("ImportController.java")) {
                    continue;
                }
                assertThat(Files.readString(file))
                        .as("%s must hand its parts to PhotoIntake, which checks before it copies",
                                name)
                        .doesNotContain(".getBytes()");
            }
        }
    }
}
