package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;

import app.myono.dto.MemoryEntry;
import app.myono.model.BodyArea;
import app.myono.model.MemorySource;
import app.myono.repository.AiMemoryRepository;
import app.myono.util.IdGenerator;

/**
 * <b>Una nota su un dolore si chiude quando l'atleta dice che è passato.</b>
 *
 * <p>Luca, 07/11: <i>«Le note [...] chiuderle [...] ogni volta che un'azione dell'utente le smentisce (ad esempio, se nel
 * checkup mattutino sui dolori segna è passato, oppure se in chat scrive che non ha più quel dolore)»</i>. Fino ad allora
 * il dolore passato toglieva la riga del dolore e rimetteva le sedute, e la nota «dolore al ginocchio destro durante la
 * corsa» restava aperta, letta dal coach come vera. Si chiude (in «Non più vere», e si riapre) solo una nota che parla di
 * quella zona sola, di un dolore, non del lato opposto, e non di un intervento o di una lesione: quelli restano storia.
 */
class ANoteClosesWhenThePainHasGoneTest {

    private final UUID athlete = UUID.randomUUID();
    private AiMemoryRepository memories;
    private MemoryService memory;

    private static MemoryEntry note(String text, MemorySource source) {
        return new MemoryEntry(UUID.randomUUID(), text, source, Instant.parse("2026-10-13T08:00:00Z"), null, null, null);
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        memories = mock(AiMemoryRepository.class);
        ObjectProvider<EmbeddingModel> provider = mock(ObjectProvider.class);
        memory = new MemoryService(memories, provider, mock(AiBudgetGuard.class), new IdGenerator(), 0.70,
                mock(ApplicationEventPublisher.class));
        when(memories.closeNote(any(), eq(athlete), any())).thenReturn(true);
    }

    @Test
    @DisplayName("quale nota chiude un dolore passato: la sua zona sola, un dolore, non il lato opposto, non un intervento")
    void whichNotes() {
        assertThat(NotesAPainCloses.closes("Dolore al ginocchio destro durante la corsa.", BodyArea.KNEE, BodyArea.Side.RIGHT))
                .isTrue();
        assertThat(NotesAPainCloses.closes("Riporta fastidio al ginocchio dopo le salite.", BodyArea.KNEE, BodyArea.Side.NONE))
                .as("senza lato da una parte o dall'altra").isTrue();
        assertThat(NotesAPainCloses.closes("Dolore al ginocchio sinistro sotto carico.", BodyArea.KNEE, BodyArea.Side.RIGHT))
                .as("il lato opposto").isFalse();
        assertThat(NotesAPainCloses.closes("Dolore al ginocchio e alla spalla destra.", BodyArea.KNEE, BodyArea.Side.NONE))
                .as("due zone: si chiude per una sola no (2026-11-04 (6))").isFalse();
        assertThat(NotesAPainCloses.closes("Dolore al polpaccio destro.", BodyArea.KNEE, BodyArea.Side.RIGHT))
                .as("un'altra zona").isFalse();
        assertThat(NotesAPainCloses.closes("Ha operato il crociato del ginocchio destro nel 2009; a volte fa male.",
                BodyArea.KNEE, BodyArea.Side.RIGHT)).as("un intervento resta storia").isFalse();
        assertThat(NotesAPainCloses.closes("Preferisce correre sul ginocchio... in pista.", BodyArea.KNEE, BodyArea.Side.NONE))
                .as("nessun dolore nominato").isFalse();
    }

    @Test
    @DisplayName("un dolore passato chiude le note aperte su di lui, non le abitudini e non l'obiettivo")
    void aPainGoneClosesItsNotes() {
        MemoryEntry knee = note("Dolore al ginocchio destro durante la corsa.", MemorySource.SELF_REPORT);
        MemoryEntry asked = note("Mi fa male il ginocchio quando scendo le scale.", MemorySource.CHAT_NOTE);
        MemoryEntry summary = note("Fastidio al ginocchio destro dopo il lungo.", MemorySource.CHAT_SUMMARY);
        MemoryEntry calf = note("Dolore al polpaccio destro.", MemorySource.SELF_REPORT);
        MemoryEntry goal = note("Vuole correre senza dolore al ginocchio.", MemorySource.PROFILE);
        when(memories.findOpen(eq(athlete), anyInt())).thenReturn(List.of(knee, asked, summary, calf, goal));

        int closed = memory.closeNotesAboutAPainGone(athlete, BodyArea.KNEE, BodyArea.Side.RIGHT);

        assertThat(closed).isEqualTo(3);
        verify(memories).closeNote(knee.id(), athlete, MemoryService.PAIN_GONE);
        verify(memories).closeNote(asked.id(), athlete, MemoryService.PAIN_GONE);
        verify(memories).closeNote(summary.id(), athlete, MemoryService.PAIN_GONE);
        verify(memories, never()).closeNote(eq(calf.id()), any(), any());
        verify(memories, never()).closeNote(eq(goal.id()), any(), any());
    }

    @Test
    @DisplayName("scritto in chat: «non mi fa più male» chiude, «va meglio» e «fa ancora male» no")
    void theWordsCloseOnlyWhatTheySayPassed() {
        MemoryEntry knee = note("Dolore al ginocchio destro durante la corsa.", MemorySource.SELF_REPORT);
        MemoryEntry shoulder = note("Fastidio alla spalla sinistra in panca.", MemorySource.SELF_REPORT);
        when(memories.findOpen(eq(athlete), anyInt())).thenReturn(List.of(knee, shoulder));

        assertThat(memory.closeNotesTheWordsSayPassed(athlete, "Il ginocchio va meglio, ma lo sento ancora")).isZero();
        assertThat(memory.closeNotesTheWordsSayPassed(athlete, "Oggi tutto bene")).isZero();
        verify(memories, never()).closeNote(any(), any(), any());

        assertThat(memory.closeNotesTheWordsSayPassed(athlete,
                "Il ginocchio non mi fa più male, la spalla invece fa ancora male")).isEqualTo(1);
        verify(memories).closeNote(knee.id(), athlete, MemoryService.PAIN_GONE);
        verify(memories, never()).closeNote(eq(shoulder.id()), any(), any());
    }
}
