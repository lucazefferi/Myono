package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import app.myono.model.MemorySource;

/**
 * What the athlete writes has to end up somewhere the coach reads tomorrow.
 *
 * <p>Reported in one sentence: <i>"il check-up deve generare note ma anche qualsiasi cosa scritta
 * ovunque alla chat deve generarle"</i>. Both halves were true, for different reasons. The
 * check-up's free-text box led nowhere at all — the words reached that evening's prompt and became
 * nothing, so an athlete reporting a painful knee had told the coach the most important thing
 * anyone had said to it all month and by morning it did not know. In chat it depended on the model
 * choosing to call {@code saveAthleteNote} while it was busy composing an answer, which works often
 * enough to look implemented and misses often enough to be the complaint.
 *
 * <p>What is pinned here is the extraction and its refusals — and, separately, that all three
 * surfaces where an athlete types prose actually call it. A service that works perfectly and is
 * wired to nothing is the same bug wearing a hat.
 */
class SelfReportNotesTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private final CoachClient coach = mock(CoachClient.class);
    private final ChatClient client = mock(ChatClient.class, RETURNS_DEEP_STUBS);
    private final MemoryService memory = mock(MemoryService.class);
    private final AiBudgetGuard budget = mock(AiBudgetGuard.class);
    private final AthleteLanguage language = mock(AthleteLanguage.class);

    private SelfReportNotes notes;

    @BeforeEach
    void setUp() {
        when(coach.withoutTools()).thenReturn(Optional.of(client));
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        when(budget.reserveNoteRead(any(UUID.class), anyString()))
                .thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        when(language.instructionFor(any(UUID.class))).thenReturn("");
        when(memory.rememberIfNew(any(), anyString(), any(), any()))
                .thenReturn(MemoryService.Remembered.STORED);
        notes = new SelfReportNotes(coach, memory, budget, language, org.mockito.Mockito.mock(NoteMerger.class));
    }

    /**
     * «Ginocchio passato», scritto in chat (07/11, Luca: «se in chat scrive che non ha più quel dolore»): le note su quel
     * dolore si chiudono subito, con Java e senza il modello, anche sotto il minimo di lunghezza della chat.
     */
    @Test
    @DisplayName("le parole che dicono passato un dolore chiudono le sue note, anche corte e senza chiamare il modello")
    void theWordsCloseTheNotesFirst() {
        notes.readAndRemember(ATHLETE, "Ginocchio passato", "chat");

        org.mockito.Mockito.verify(memory).closeNotesTheWordsSayPassed(ATHLETE, "Ginocchio passato");
        org.mockito.Mockito.verifyNoInteractions(client);
    }

    private void modelAnswers(String answer) {
        when(client.prompt().advisors(any(Consumer.class)).system(anyString()).user(anyString())
                .call().chatResponse().getResult().getOutput().getText()).thenReturn(answer);
    }

    /**
     * The one call that keeps the medicine's name (scan S-104): every coach reads the athlete's
     * words unnamed, but the note is theirs and they read it back on their notes page. Through a
     * client built as {@code AiConfig} builds it, advisor included.
     */
    @Test
    @DisplayName("the note reader reads the medicine by name, where every coach reads it unnamed")
    void theNoteKeepsTheMedicinesName() {
        List<Prompt> sent = new ArrayList<>();
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(org.springframework.ai.chat.prompt.ChatOptions.builder().build());
        when(model.call(any(Prompt.class))).thenAnswer(call -> {
            sent.add(call.getArgument(0));
            return new ChatResponse(List.of(new Generation(new AssistantMessage("NOTHING"))));
        });
        CoachClient realClient = new CoachClient(null,
                ChatClient.builder(model).defaultAdvisors(new UnnamedMedicines()).build());

        new SelfReportNotes(realClient, memory, budget, language, org.mockito.Mockito.mock(NoteMerger.class))
                .readAndRemember(ATHLETE, "Per il ginocchio prendo l'Oki prima di correre", "check-up");

        assertThat(sent).singleElement().satisfies(prompt -> assertThat(
                prompt.getUserMessage().getText()).contains("prendo l'Oki"));
    }

    /**
     * In chat, what has a place of its own is not a note (25/09, the notes put back in their place):
     * the coach proposes the injury, the race or the goal in the same turn, with the athlete's yes,
     * and a note beside it would be a second copy that drifts - the injury marked healed on its page
     * and the note still saying it hurts. From the check-up and a session's note nobody proposes
     * anything, so there the note is still how the coach hears of it.
     */
    @Test
    @DisplayName("in chat injuries, races and goals are not notes; from the check-up a pain still is")
    void whatHasAPlaceIsNotANoteInChat() {
        List<Prompt> sent = new ArrayList<>();
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(org.springframework.ai.chat.prompt.ChatOptions.builder().build());
        when(model.call(any(Prompt.class))).thenAnswer(call -> {
            sent.add(call.getArgument(0));
            return new ChatResponse(List.of(new Generation(new AssistantMessage("NOTHING"))));
        });
        SelfReportNotes reader = new SelfReportNotes(new CoachClient(null, ChatClient.builder(model).build()),
                memory, budget, language, org.mockito.Mockito.mock(NoteMerger.class));

        reader.readAndRemember(ATHLETE, "Da due settimane mi fa male il ginocchio destro.", "chat");
        reader.readAndRemember(ATHLETE, "Da due settimane mi fa male il ginocchio destro.", "check-up");

        assertThat(sent).hasSize(2);
        assertThat(sent.get(0).getSystemMessage().getText()).contains(SelfReportNotes.IN_CHAT);
        assertThat(sent.get(1).getSystemMessage().getText()).doesNotContain(SelfReportNotes.IN_CHAT)
                .contains("pain, an injury");
    }

    /** The reported case, end to end: a knee described in the check-up becomes a standing note. */
    @Test
    @DisplayName("something that will still be true in a month is kept, as the athlete's own words")
    void aReportedInjuryIsRemembered() {
        modelAnswers("Riferisce dolore al ginocchio destro sotto carico da due settimane.");

        notes.readAndRemember(ATHLETE,
                "Da due settimane il ginocchio destro fa male sotto carico, soprattutto negli squat.",
                "check-up");

        verify(memory).rememberIfNew(eq(ATHLETE),
                eq("Riferisce dolore al ginocchio destro sotto carico da due settimane."),
                eq(MemorySource.SELF_REPORT), any());
    }

    /**
     * A note about a day is refused, whatever the prompt asked for.
     *
     * <p>The prompt says not to write one and this is the guarantee, for the reason the insight job
     * has the same one: a note has no date on it when it is read back, so "oggi" read in a month is
     * simply false — and false is worse than absent, because the coach acts on it.
     */
    @Test
    @DisplayName("a note that is about today is thrown away rather than stored")
    void aNoteAboutOneDayIsRefused() {
        modelAnswers("Oggi si sente molto stanco.");

        notes.readAndRemember(ATHLETE, "Oggi mi sento distrutto, non ho dormito niente.", "check-up");

        verify(memory, never()).rememberIfNew(any(), anyString(), any(), any());
    }

    /** And when there is nothing durable in it, nothing is stored. */
    @Test
    @DisplayName("NOTHING stores nothing")
    void nothingIsNothing() {
        modelAnswers("NOTHING");

        notes.readAndRemember(ATHLETE, "Quanto ho corso la settimana scorsa in totale?", "chat");

        verify(memory, never()).rememberIfNew(any(), anyString(), any(), any());
    }

    /**
     * Short text is not read at all, and that is free rather than cheap.
     *
     * <p>"ok", "grazie" and a two-word question are the bulk of what gets typed into a chat. None
     * of them holds a fact about a person, and buying a completion to discover that on every one
     * would be the largest cost in the feature by a wide margin.
     */
    @Test
    @DisplayName("a handful of characters never reaches the provider")
    void shortTextCostsNothing() {
        notes.readAndRemember(ATHLETE, "ok grazie", "chat");

        verify(coach, never()).withoutTools();
        verify(budget, never()).tryAcquireCallSlot(any());
    }

    /**
     * Una riga della configurazione e' una risposta, non una chiacchiera: «Celiaco» sono sette caratteri e
     * un fatto per la vita, e la soglia della chat la buttava via senza una parola (analisi del 03/10).
     */
    @Test
    @DisplayName("a line typed on purpose is read however short")
    void aLineTypedOnPurposeIsReadHoweverShort() {
        modelAnswers("Soffre di celiachia.");

        notes.readEveryLine(ATHLETE, List.of("Celiaco"), "onboarding");

        verify(memory).rememberIfNew(eq(ATHLETE), eq("Soffre di celiachia."), eq(MemorySource.SELF_REPORT), any());
    }

    /**
     * <b>Listening to the athlete is a completion, and a completion is counted.</b>
     *
     * <p>This test used to assert the opposite — that the call went under the uncapped prefix so
     * as not to "spend the athlete's questions". The security audit of September 2026 (C-1) showed
     * what that bought: a billed completion invisible to the athlete's cap, to the platform cap and
     * to every rate limiter, behind the check-up endpoint that nothing throttled. The uncapped
     * prefix is for embeddings, which always ride inside a completion that has already passed the
     * gate; this <em>is</em> the completion.
     */
    @Test
    @DisplayName("the extraction is reserved like any other completion, in the note-reading lane")
    void theCallIsCounted() {
        modelAnswers("NOTHING");

        notes.readAndRemember(ATHLETE, "Da lunedì vado in palestra tre volte a settimana.", "chat");

        // Its own lane, not the twenty-five questions: there it made every message cost two (S-053).
        verify(budget).reserveNoteRead(ATHLETE, "self-report");
        verify(budget, never()).reserve(any(UUID.class), anyString());
        verify(budget, never()).recordCall(any(), contains(AiBudgetGuard.UNCAPPED_PREFIX));
        verify(budget).releaseCallSlot(any());
    }

    /** And when the caps say no, nothing is called and the slot is given back. */
    @Test
    @DisplayName("at the cap the extraction is skipped, and the slot is given back")
    void atTheCapNothingIsCalled() {
        when(budget.reserveNoteRead(any(UUID.class), anyString())).thenReturn(
                new AiBudgetGuard.Reservation(AiBudgetGuard.Refusal.DAILY_CAP_REACHED, null));

        notes.readAndRemember(ATHLETE, "Da lunedì vado in palestra tre volte a settimana.", "chat");

        verify(client, never()).prompt();
        verify(budget).releaseCallSlot(any());
        verify(memory, never()).rememberIfNew(any(), anyString(), any(), any());
    }

    /**
     * <b>No free slot, no row in the ledger.</b> The reservation writes the row; taken before the
     * slot, a busy moment left a row for a call that never went out, and the note-reading
     * allowance was spent on nothing (scan S-053).
     */
    @Test
    @DisplayName("with no call slot free nothing is reserved, so nothing is counted")
    void noSlotNoRow() {
        when(budget.tryAcquireCallSlot(any())).thenReturn(false);

        notes.readAndRemember(ATHLETE, "Da lunedì vado in palestra tre volte a settimana.", "chat");

        verify(budget, never()).reserveNoteRead(any(UUID.class), anyString());
        verify(budget, never()).reserve(any(UUID.class), anyString());
        verify(client, never()).prompt();
    }

    /** With no provider configured nothing happens, and nothing fails either. */
    @Test
    @DisplayName("no AI provider is a quiet no-op, not an error")
    void withoutAProviderNothingBreaks() {
        when(coach.withoutTools()).thenReturn(Optional.empty());

        notes.readAndRemember(ATHLETE, "Sono intollerante al lattosio da sempre.", "chat");

        verify(memory, never()).rememberIfNew(any(), anyString(), any(), any());
        verify(budget, never()).tryAcquireCallSlot(any());
    }

    /**
     * And all three places an athlete types prose are wired to it.
     *
     * <p>Read from the source, because being called is the whole feature and no unit test of this
     * class can see it. Comments stripped first: every one of those three call sites has a
     * paragraph above it explaining what used to be lost there, and those paragraphs name the
     * method. That trap has now caught this project six times.
     */
    @Test
    @DisplayName("chat, the check-up, a finished workout and the setup all hand their text over")
    void everySurfaceThatTakesProseIsWired() throws IOException {
        assertThat(sourceOf("ChatService"))
                .as("what the athlete just said, before any path that can return early")
                .contains("selfReports.readAndRemember(userId, cleaned, \"chat\")");
        assertThat(sourceOf("DailyCheckInService"))
                .as("the free-text box, after the ratings are safely written")
                .contains("selfReports.readAndRemember(userId, feedback, \"check-up\")");
        assertThat(sourceOf("WorkoutSessionService"))
                .as("the session note and every exercise note, once, when the workout ends")
                .contains("selfReports.readAndRemember(userId, written.get(), \"workout\")");
        assertThat(Files.readString(Path.of("src/main/java/app/myono/controller/OnboardingController.java"),
                        StandardCharsets.UTF_8))
                .as("and the setup's «anything I should know?», every line however short (03/10), in one job (14/11)")
                .contains("selfReports.readEveryLine(userId, read, \"onboarding\")");
    }

    /**
     * The date rule is one rule, not two copies of one.
     *
     * <p>Both writers of durable notes need it, and two word lists diverge: one of them gains
     * "stamattina" and the other does not, and nothing fails. What is <em>not</em> shared is the
     * digit rule — an insight may never carry a figure, and a self-report often must ("voglio
     * perdere 4 kg"), so that half stays where it is right.
     */
    @Test
    @DisplayName("both writers of lasting notes use the same date rule")
    void theDateRuleIsSharedAndTheDigitRuleIsNot() throws IOException {
        assertThat(DurableNote.tiedToTheDay("Oggi si sente stanco")).isTrue();
        assertThat(DurableNote.tiedToTheDay("Soffre di fascite plantare")).isFalse();

        assertThat(sourceOf("SelfReportNotes")).contains("DurableNote.tiedToTheDay(written)");

        // The habits the night writes are Java's own sentences since 03/10, with no figure in any of
        // them (HabitSentencesTest): the digit half of the rule lives there now, not in a guard.
        assertThat(DurableNote.tiedToTheDay("Vuole perdere 4 kg entro ottobre"))
                .as("but a figure the athlete stated themselves is the point of the note")
                .isFalse();
    }

    /** One service's source with its comments removed, so a scan cannot match an explanation. */
    private static String sourceOf(String service) throws IOException {
        return Files.readString(
                        Path.of("src/main/java/app/myono/service/" + service + ".java"),
                        StandardCharsets.UTF_8)
                .replaceAll("(?m)^\\s*//.*$", "");
    }
}
