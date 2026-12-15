package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.TestJson;
import app.myono.repository.AiMemoryRepository;

/** The server keeps a rewrite of the notes only when it holds: one per note, none blank, none too long. */
class NotesSpeakToYouTest {

    private final NotesSpeakToYou job = new NotesSpeakToYou(mock(AiMemoryRepository.class), mock(CoachClient.class),
            mock(AiBudgetGuard.class), mock(AthleteLanguage.class), mock(CoachTopicPolicy.class), TestJson.mapper());

    @Test
    @DisplayName("one rewrite per note, in order, is kept")
    void oneEach() {
        assertThat(job.read("{\"notes\": [\"Hai dolore al ginocchio.\", \"Lavori su turni.\"]}", 2))
                .contains(List.of("Hai dolore al ginocchio.", "Lavori su turni."));
        assertThat(job.read("```json\n{\"notes\": [\"Hai dolore.\"]}\n```", 1)).contains(List.of("Hai dolore."));
    }

    @Test
    @DisplayName("a count that differs, a blank, a note too long or no JSON: nothing is kept")
    void otherwiseNothing() {
        assertThat(job.read("{\"notes\": [\"Hai dolore.\"]}", 2)).isEmpty();
        assertThat(job.read("{\"notes\": [\"Hai dolore.\", \" \"]}", 2)).isEmpty();
        assertThat(job.read("{\"notes\": [\"" + "x".repeat(MemoryService.MAX_CONTENT_LENGTH + 1) + "\"]}", 1)).isEmpty();
        assertThat(job.read("Ecco le note riscritte.", 1)).isEmpty();
        assertThat(job.read(null, 1)).isEmpty();
    }

    @Test
    @DisplayName("the instruction asks for the second person and forbids adding or dropping anything")
    void theInstruction() {
        assertThat(NotesSpeakToYou.PROMPT).contains("second person singular").contains("add nothing, drop nothing");
    }
}
