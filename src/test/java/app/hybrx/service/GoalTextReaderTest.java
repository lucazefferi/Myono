package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.hybrx.model.AthleteGoal;

import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Reading a sentence about training and finding this application's goals in it.
 *
 * <p>Eighteen checkboxes in four groups is a wall to hunt through on a phone, on the one setup screen
 * athletes are most likely to abandon — so they can write "voglio correre la maratona di Roma a marzo e
 * perdere quattro chili" instead, and the coach turns that into MARATHON and WEIGHT_LOSS.
 *
 * <p>Everything interesting is what happens to a <b>bad</b> reply, which is why the parsing is tested
 * directly rather than through a mocked model: reaching it through a stub would be testing the stub.
 * Three properties matter, and each one has a way of going wrong that costs the athlete something:
 *
 * <ul>
 *   <li><b>an id we do not know is dropped, never approximated.</b> "TRIATHLON" is a goal this
 *       application does not have, and mapping it to the nearest thing would put a tick in front of
 *       somebody for a goal they never chose — which then shapes every answer the coach gives;
 *   <li><b>nothing survives a reply that is not JSON.</b> The screen falls back to the checkboxes,
 *       which were never taken away;
 *   <li><b>the same goal twice is one goal</b>, and the list is capped, because every tick that comes
 *       back is one the athlete has to read and judge.
 * </ul>
 *
 * <p>And one that is not about parsing at all: with no model configured the button is not drawn, and
 * asking anyway costs nothing and stores nothing.
 */
class GoalTextReaderTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private CoachClient coach;
    private AiBudgetGuard budget;
    private MemoryService memory;
    private GoalTextReader reader;

    @BeforeEach
    void setUp() {
        coach = mock(CoachClient.class);
        budget = mock(AiBudgetGuard.class);
        memory = mock(MemoryService.class);
        reader = new GoalTextReader(coach, budget, mock(AiMetrics.class), memory, new ObjectMapper());
    }

    @Test
    @DisplayName("the goals named in the reply are the goals returned")
    void readsTheGoalsNamed() {
        assertThat(reader.parse("{\"goals\":[\"MARATHON\",\"WEIGHT_LOSS\"]}"))
                .containsExactly(AthleteGoal.MARATHON, AthleteGoal.WEIGHT_LOSS);
    }

    /** Fenced JSON is an ordinary reply, not a failure: models wrap answers in markdown constantly. */
    @Test
    @DisplayName("a reply wrapped in a code fence is still read")
    void readsThroughAFence() {
        assertThat(reader.parse("```json\n{\"goals\":[\"HYROX\"]}\n```"))
                .containsExactly(AthleteGoal.HYROX);
    }

    @Test
    @DisplayName("a goal this application does not have is dropped, not approximated")
    void dropsWhatWeDoNotKnow() {
        assertThat(reader.parse("{\"goals\":[\"TRIATHLON\",\"RUN_10K\",\"\",null]}"))
                .containsExactly(AthleteGoal.RUN_10K);
    }

    @Test
    @DisplayName("the same goal twice is one goal")
    void deduplicates() {
        assertThat(reader.parse("{\"goals\":[\"MARATHON\",\"marathon\",\"MARATHON\"]}"))
                .containsExactly(AthleteGoal.MARATHON);
    }

    /** A reply that ticks the whole vocabulary is a malfunctioning reply, and it is cut to size. */
    @Test
    @DisplayName("a reply that ticks everything is capped")
    void capsTheList() {
        String everything = java.util.Arrays.stream(AthleteGoal.values())
                .map(goal -> '"' + goal.id() + '"')
                .collect(java.util.stream.Collectors.joining(","));

        assertThat(reader.parse("{\"goals\":[" + everything + "]}")).hasSize(6);
    }

    @Test
    @DisplayName("prose, an empty answer or the wrong shape all read as nothing")
    void survivesAnythingElse() {
        assertThat(reader.parse("Sure! You want to run a marathon.")).isEmpty();
        assertThat(reader.parse("{\"goals\":[]}")).isEmpty();
        assertThat(reader.parse("{\"objectives\":[\"MARATHON\"]}")).isEmpty();
        assertThat(reader.parse("")).isEmpty();
        assertThat(reader.parse(null)).isEmpty();
    }

    /**
     * A sentence too short to hold a goal never reaches the model.
     *
     * <p>Two characters cannot say what somebody is training for, and sending them would spend an
     * interaction from the athlete's daily allowance to be told so.
     */
    @Test
    @DisplayName("a sentence with nothing in it costs nothing")
    void refusesEmptyTextBeforeSpendingAnything() {
        GoalTextReader.Reading reading = reader.read(ATHLETE, "  no ");

        assertThat(reading.failed()).isTrue();
        assertThat(reading.errorKey()).isEqualTo("onboarding.goals.error.tooShort");
        verify(budget, never()).recordCall(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
        verify(memory, never()).rememberIfNew(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    /** No provider, no button - and asking anyway is refused before the ledger is touched. */
    @Test
    @DisplayName("with no model configured there is nothing to press")
    void saysSoWhenThereIsNoModel() {
        when(coach.withoutTools()).thenReturn(Optional.empty());

        assertThat(reader.isAvailable()).isFalse();

        GoalTextReader.Reading reading =
                reader.read(ATHLETE, "Voglio correre la maratona di Roma a marzo");
        assertThat(reading.errorKey()).isEqualTo("onboarding.goals.error.unavailable");
        verify(budget, never()).recordCall(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }

    /**
     * Nothing is stored by a reading, and that is the whole design.
     *
     * <p>The goals come back as ticks on a form the athlete then confirms. A service that saved them
     * would be the application deciding what somebody is training for from one sentence — and a
     * misreading would go into the record that shapes every answer the coach gives afterwards, instead
     * of costing a glance.
     */
    @Test
    @DisplayName("a reading proposes and never stores")
    void storesNothingButTheirOwnWords() throws java.io.IOException {
        String source = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/java/app/hybrx/service/GoalTextReader.java"),
                java.nio.charset.StandardCharsets.UTF_8);

        // The only write in the file is the athlete's own sentence, kept as a note - filed as PROFILE
        // rather than as one they wrote, so the setup's last question still gets asked. And only if
        // it is new: every «Analizza» with the same sentence added the same note again, with no
        // ceiling (scan, giro 4).
        assertThat(source).contains("memory.rememberIfNew(userId, cleaned, MemorySource.PROFILE)")
                .doesNotContain("memory.addNote(");
        assertThat(source)
                .as("no goals repository here: the form the athlete confirms is what writes them")
                .doesNotContain("UserGoalRepository")
                .doesNotContain("updateGoals");
    }
}
