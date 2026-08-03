package app.koraei.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;

import com.fasterxml.jackson.databind.ObjectMapper;

import app.koraei.dto.PhotoReading;
import app.koraei.dto.UploadedImage;

/**
 * Reading an arbitrary image the athlete sent, and deciding what of it is worth keeping.
 *
 * <p>Two things are protected here, and neither is the model's opinion of the picture.
 *
 * <p><b>The athlete's allowance.</b> An upload that will be refused — the wrong type, too large, four
 * images instead of three — has to be refused before a byte reaches the provider. A rejection after
 * the image has been base64-encoded into a prompt costs exactly what an answer costs.
 *
 * <p><b>What gets stored.</b> The note goes into the athlete's memory and is read back into every
 * later prompt, and it was produced by a model reading text that somebody else printed. So it is
 * flattened to one line and capped at what the memory accepts, and a reply that is not the agreed
 * JSON stores nothing at all.
 */
class PhotoReadingServiceTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private CoachClient coach;
    private AiBudgetGuard budget;
    private PhotoReadingService service;

    @BeforeEach
    void setUp() {
        coach = mock(CoachClient.class);
        budget = mock(AiBudgetGuard.class);
        AthleteLanguage language = mock(AthleteLanguage.class);
        service = new PhotoReadingService(
                coach, budget, mock(AiMetrics.class), language, new ObjectMapper());
        when(coach.withoutTools()).thenReturn(Optional.of(mock(ChatClient.class)));
    }

    // ---------- what never reaches the provider ----------

    @Test
    @DisplayName("no image is refused before anything is checked or charged")
    void refusesWithoutAnImage() {
        assertThat(service.read(ATHLETE, null, List.of()).messageKey())
                .isEqualTo("photo.read.error.noPhoto");

        verify(budget, never()).checkAllowance(any());
    }

    @Test
    @DisplayName("more images than the cap is one refusal, not several calls")
    void refusesTooManyImages() {
        // Derived from the cap rather than written out, so raising the limit cannot silently turn
        // this into a test that the service accepts a number it is meant to refuse.
        List<UploadedImage> tooMany = java.util.stream.IntStream
                .rangeClosed(0, PhotoReadingService.MAX_PHOTOS)
                .mapToObj(i -> jpeg(10))
                .toList();

        assertThat(service.read(ATHLETE, null, tooMany).messageKey())
                .isEqualTo("photo.read.error.tooMany");
        verify(budget, never()).recordCall(any(), any());
    }

    @Test
    @DisplayName("an oversized image is refused before it is encoded into a prompt")
    void refusesOversizedImages() {
        UploadedImage huge = new UploadedImage(
                "image/jpeg", new byte[(int) AiPhotoRules.MAX_IMAGE_BYTES + 1]);

        assertThat(service.read(ATHLETE, null, List.of(huge)).messageKey())
                .isEqualTo("photo.error.tooLarge");
        verify(budget, never()).recordCall(any(), any());
    }

    /** A PDF, or an executable renamed to .jpg, has no business being sent as an image. */
    @Test
    @DisplayName("anything that is not an allowed image type is refused")
    void refusesNonImages() {
        assertThat(service.read(ATHLETE, null, List.of(new UploadedImage("application/pdf", new byte[10])))
                .messageKey()).isEqualTo("photo.error.notAnImage");
        assertThat(service.read(ATHLETE, null, List.of(new UploadedImage(null, new byte[10])))
                .messageKey()).isEqualTo("photo.error.notAnImage");
    }

    @Test
    @DisplayName("a spent allowance is reported, and nothing is charged for saying so")
    void aSpentAllowanceIsReported() {
        when(budget.checkAllowance(ATHLETE)).thenReturn(AiBudgetGuard.Refusal.DAILY_CAP_REACHED);

        assertThat(service.read(ATHLETE, null, List.of(jpeg(10))).messageKey())
                .isEqualTo("photo.read.error.dailyCap");
        verify(budget, never()).recordCall(any(), any());
    }

    @Test
    @DisplayName("with no provider configured the control reports itself unavailable")
    void noProviderNoControl() {
        when(coach.withoutTools()).thenReturn(Optional.empty());

        assertThat(service.isAvailable()).isFalse();
        assertThat(service.read(ATHLETE, null, List.of(jpeg(10))).messageKey())
                .isEqualTo("photo.read.error.unavailable");
        verify(budget, never()).recordCall(any(), any());
    }

    @Test
    @DisplayName("the call is charged to the athlete's own allowance, and the slot is always released")
    void theCallIsCountedAndTheSlotReleased() {
        when(budget.checkAllowance(ATHLETE)).thenReturn(null);
        when(budget.tryAcquireCallSlot()).thenReturn(true);

        // The client is a bare mock, so the fluent call fails inside the try. That is the point: the
        // ledger entry is written before the provider is spoken to - an attempt is spent whether or
        // not it succeeds - and the concurrency slot comes back either way.
        assertThat(service.read(ATHLETE, null, List.of(jpeg(10))).messageKey())
                .isEqualTo("photo.read.error.providerDown");

        verify(budget).recordCall(ATHLETE, "photo-read");
        verify(budget).releaseCallSlot();
    }

    // ---------- what comes back from the provider ----------

    @Test
    @DisplayName("a reading and a note come back, and the note is what would be stored")
    void aReadingAndANote() {
        PhotoReading reading = service.parse("""
                {"reading":"È il referto di una spalla: borsite subacromiale destra.",
                 "note":"Ha una borsite alla spalla destra"}""");

        assertThat(reading.isRead()).isTrue();
        assertThat(reading.worthRemembering()).isTrue();
        assertThat(reading.note()).isEqualTo("Ha una borsite alla spalla destra");
        assertThat(reading.messageKey()).isNull();
    }

    @Test
    @DisplayName("nothing worth keeping is a reading with no note, not a failure")
    void nothingWorthKeeping() {
        PhotoReading reading = service.parse(
                "{\"reading\":\"È la classifica di una gara, non dice nulla di te.\",\"note\":\"\"}");

        assertThat(reading.isRead()).isTrue();
        assertThat(reading.worthRemembering())
                .as("a leaderboard is perfectly readable and says nothing about this athlete")
                .isFalse();
    }

    @Test
    @DisplayName("the note is flattened and cut to what the athlete's memory accepts")
    void theNoteIsSanitisedAndCapped() {
        // Angle brackets, a newline and a note far past the memory's own limit. All three are
        // ordinary outcomes of reading text off a photograph, and none may reach the store: what is
        // written here is read back to the coach for months.
        PhotoReading reading = service.parse("{\"reading\":\"Referto.\",\"note\":\"<b>Riga uno\\n"
                + "Riga due</b> " + "x".repeat(600) + "\"}");

        assertThat(reading.note()).hasSizeLessThanOrEqualTo(MemoryService.MAX_CONTENT_LENGTH);
        assertThat(reading.note()).doesNotContain("<").doesNotContain(">").doesNotContain("\n");
    }

    @Test
    @DisplayName("a reply that is not the agreed JSON reads as unreadable, never as a note")
    void aReplyThatIsNotJson() {
        assertThat(service.parse("Mi dispiace, non posso aiutarti con questa immagine.").messageKey())
                .isEqualTo("photo.read.error.unreadable");
        assertThat(service.parse("").messageKey()).isEqualTo("photo.read.error.unreadable");
        assertThat(service.parse(null).messageKey()).isEqualTo("photo.read.error.unreadable");
    }

    @Test
    @DisplayName("an empty reading is unreadable, whatever the note says")
    void anEmptyReadingIsNoReading() {
        // The agreed answer for "I cannot make anything out". A note without a reading would be a
        // sentence about the athlete with nothing shown to justify it.
        assertThat(service.parse("{\"reading\":\"\",\"note\":\"\"}").messageKey())
                .isEqualTo("photo.read.error.unreadable");
        assertThat(service.parse("{\"reading\":\"\",\"note\":\"Ha una borsite\"}").isRead())
                .isFalse();
    }

    @Test
    @DisplayName("markdown fences around the JSON are survived, because models add them")
    void fencedJsonIsStillJson() {
        assertThat(service.parse("```json\n{\"reading\":\"Una scheda gambe.\",\"note\":\"\"}\n```")
                .isRead()).isTrue();
    }

    private static UploadedImage jpeg(int bytes) {
        return new UploadedImage("image/jpeg", new byte[bytes]);
    }
}
