package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Upload validation tests (spec §7.7, §13.4). */
class FitFileValidatorTest {

    private final FitFileValidator validator = new FitFileValidator();

    /**
     * <b>A file above four megabytes is refused before a byte is decoded.</b> A real workout is
     * under one; the security audit of September 2026 (C-2) showed a ~7 MB one ending the process
     * before the parser streamed. The parser no longer needs this to survive - it is the cheaper
     * refusal of the two.
     */
    @org.junit.jupiter.api.Test
    @org.junit.jupiter.api.DisplayName("a file above four megabytes is rejected as too large")
    void rejectsAFileAboveFourMegabytes() {
        byte[] huge = new byte[FitFileValidator.MAX_SIZE + 1];
        System.arraycopy(".FIT".getBytes(java.nio.charset.StandardCharsets.US_ASCII), 0, huge, 8, 4);

        assertThat(validator.validate("long-ride.fit", huge))
                .isEqualTo(FitFileValidator.Rejection.TOO_LARGE);
    }

    @Test
    @DisplayName("accepts a genuine FIT file")
    void acceptsRealFitFile() throws IOException {
        byte[] content = Files.readAllBytes(Path.of("src/test/resources/fixtures/running.fit"));

        assertThat(validator.validate("running.fit", content)).isNull();
    }

    @Test
    @DisplayName("rejects a file that only pretends to be FIT by its name")
    void rejectsDisguisedFile() {
        // The attack this closes: rename anything to .fit and upload it. The extension is a
        // convention, the header is evidence.
        byte[] notFit = "#!/bin/sh\necho definitely not telemetry\n".getBytes();

        assertThat(validator.validate("payload.fit", notFit))
                .isEqualTo(FitFileValidator.Rejection.NOT_A_FIT_FILE);
    }

    @Test
    @DisplayName("rejects a non-.fit extension before reading content")
    void rejectsWrongExtension() {
        byte[] anything = new byte[64];

        assertThat(validator.validate("photo.jpg", anything))
                .isEqualTo(FitFileValidator.Rejection.WRONG_EXTENSION);
    }

    @Test
    @DisplayName("rejects an empty or truncated upload without reading past the buffer")
    void rejectsEmptyFile() {
        // Guards the header check itself: reading offset 8 of a 3-byte array would throw.
        assertThat(validator.validate("empty.fit", new byte[0]))
                .isEqualTo(FitFileValidator.Rejection.EMPTY);
        assertThat(validator.validate("tiny.fit", new byte[] {1, 2, 3}))
                .isEqualTo(FitFileValidator.Rejection.EMPTY);
        assertThat(validator.validate("null.fit", null))
                .isEqualTo(FitFileValidator.Rejection.EMPTY);
    }

    @Test
    @DisplayName("the extension check is case-insensitive")
    void acceptsUppercaseExtension() throws IOException {
        byte[] content = Files.readAllBytes(Path.of("src/test/resources/fixtures/running.fit"));

        assertThat(validator.validate("RUNNING.FIT", content)).isNull();
    }

    @Test
    @DisplayName("a corrupt file still passes validation and is caught later by the parser")
    void acceptsCorruptFileWithValidHeader() throws IOException {
        // Validation is a cheap pre-filter, not a full decode. A truncated file has a perfectly
        // good header, so it is queued and then fails cleanly in the worker (spec §7.7).
        byte[] content = Files.readAllBytes(Path.of("src/test/resources/fixtures/corrupt.fit"));

        assertThat(validator.validate("corrupt.fit", content)).isNull();
    }

    @Test
    @DisplayName("a file whose magic bytes are altered is rejected")
    void rejectsTamperedHeader() throws IOException {
        byte[] content = Files.readAllBytes(Path.of("src/test/resources/fixtures/running.fit"));
        byte[] tampered = Arrays.copyOf(content, content.length);
        tampered[8] = 'X';

        assertThat(validator.validate("running.fit", tampered))
                .isEqualTo(FitFileValidator.Rejection.NOT_A_FIT_FILE);
    }
}
