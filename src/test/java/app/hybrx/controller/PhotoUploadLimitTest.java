package app.hybrx.controller;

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

import app.hybrx.util.RateLimiter;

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
     * Every endpoint that reads an upload has to ask, and ask <em>first</em>. A limit applied on five
     * of six paths is a limit on none of them: the loop goes to the sixth.
     */
    @Test
    @DisplayName("every endpoint that reads a photograph checks the limit before reading it")
    void noEndpointIsLeftOut() throws IOException {
        List<String> takingPhotos = List.of("ChatController", "DietPlanController",
                "MemoryController", "NutritionController", "TrainingPlanController",
                "ProfilePhotoController", "OnboardingController");

        for (String controller : takingPhotos) {
            String source = Files.readString(
                    Path.of("src/main/java/app/hybrx/controller/" + controller + ".java"));
            assertThat(source)
                    .as("%s reads uploads into the heap and must be behind the limit", controller)
                    .contains("photoLimit.blocks(");
            assertThat(source.indexOf("photoLimit.blocks("))
                    .as("%s must ask before it calls getBytes(), or the memory is already spent",
                            controller)
                    .isLessThan(source.indexOf(".getBytes()"));
        }
    }
}
