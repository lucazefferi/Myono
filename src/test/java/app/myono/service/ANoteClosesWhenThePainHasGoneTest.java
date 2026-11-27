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
    private ApplicationEventPublisher events;
    private EmbeddingModel model;

    private static MemoryEntry note(String text, MemorySource source) {
        return new MemoryEntry(UUID.randomUUID(), text, source, Instant.parse("2026-10-13T08:00:00Z"), null, null, null);
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        memories = mock(AiMemoryRepository.class);
        ObjectProvider<EmbeddingModel> provider = mock(ObjectProvider.class);
        events = mock(ApplicationEventPublisher.class);
        model = mock(EmbeddingModel.class);
        when(model.embed(org.mockito.ArgumentMatchers.anyString())).thenReturn(new float[] {1f});
        when(provider.getIfAvailable()).thenReturn(model);
        memory = new MemoryService(memories, provider, mock(AiBudgetGuard.class), new IdGenerator(), 0.70, events);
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
        assertThat(NotesAPainCloses.closes("Riferisce tensione al polpaccio destro sotto sforzo.", BodyArea.CALF,
                BodyArea.Side.RIGHT)).as("la tensione è un dolore anche lei (27/11)").isTrue();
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

    /**
     * 27/11, la cattura dell'atleta: alle 16:31 «ho tolto il dolore (polpaccio, lato destro)», e la nota aperta «fastidio agli
     * ischiocrurali sinistri [...] tensione al polpaccio destro» restava com'era - due zone, e la regola del 04/11 non la
     * chiude per una sola. Ora chi ha il modello la divide, e il pezzo sul polpaccio si chiude; quello sugli ischiocrurali resta.
     */
    @Test
    @DisplayName("una nota con il dolore passato e un'altra zona si divide, e si chiude il pezzo del dolore passato")
    void aMixedNoteIsSplitAndItsPieceClosed() {
        MemoryEntry mixed = note("Riferisce fastidio agli ischiocrurali sinistri e tensione al polpaccio destro sotto sforzo.",
                MemorySource.SELF_REPORT);
        when(memories.findOpen(eq(athlete), anyInt())).thenReturn(List.of(mixed));

        assertThat(memory.closeNotesAboutAPainGone(athlete, BodyArea.CALF, BodyArea.Side.RIGHT)).isZero();
        verify(memories, never()).closeNote(any(), any(), any());
        verify(events).publishEvent(new MemoryService.MixedNoteOnAPainGone(athlete, mixed.id(), BodyArea.CALF,
                BodyArea.Side.RIGHT));

        MemoryService.NoteMerging splits = new MemoryService.NoteMerging() {
            @Override
            public java.util.Optional<MemoryService.Merge> merge(String note, List<MemoryEntry> older) {
                return java.util.Optional.empty();
            }

            @Override
            public java.util.Optional<List<String>> split(String note) {
                return java.util.Optional.of(List.of("Riferisce fastidio agli ischiocrurali sinistri sotto sforzo.",
                        "Riferisce tensione al polpaccio destro sotto sforzo."));
            }
        };
        MemoryEntry thigh = note("Riferisce fastidio agli ischiocrurali sinistri sotto sforzo.", MemorySource.SELF_REPORT);
        MemoryEntry calf = note("Riferisce tensione al polpaccio destro sotto sforzo.", MemorySource.SELF_REPORT);
        when(memories.findOpen(eq(athlete), anyInt())).thenReturn(List.of(mixed), List.of(thigh, calf));

        assertThat(memory.splitAndClose(athlete, mixed.id(), splits, BodyArea.CALF, BodyArea.Side.RIGHT)).isEqualTo(1);
        verify(memories).saveReplacing(eq(athlete), org.mockito.ArgumentMatchers.argThat(notes -> notes.size() == 2),
                eq(List.of(mixed.id())), eq(MemoryService.SPLIT));
        verify(memories).closeNote(calf.id(), athlete, MemoryService.PAIN_GONE);
        verify(memories, never()).closeNote(eq(thigh.id()), any(), any());
        verify(events, org.mockito.Mockito.times(1)).publishEvent(any(Object.class));
    }

    @Test
    @DisplayName("una nota con due zone senza parole del dolore, o con un intervento, non si divide")
    void onlyAPainAmongOthersAsksToSplit() {
        assertThat(NotesAPainCloses.namesItAmongOthers("Dolore al ginocchio e alla spalla destra.", BodyArea.KNEE,
                BodyArea.Side.NONE)).isTrue();
        assertThat(NotesAPainCloses.namesItAmongOthers("Dolore al ginocchio destro.", BodyArea.KNEE, BodyArea.Side.RIGHT))
                .as("una zona sola la chiude la regola di sempre").isFalse();
        assertThat(NotesAPainCloses.namesItAmongOthers("Corre in pista per il ginocchio e il polpaccio.", BodyArea.KNEE,
                BodyArea.Side.NONE)).as("nessun dolore").isFalse();
        assertThat(NotesAPainCloses.namesItAmongOthers("Ha operato il menisco; dolore al polpaccio.", BodyArea.KNEE,
                BodyArea.Side.NONE)).as("la storia di una zona resta").isFalse();
    }

    /**
     * 27/11, le due note aperte sugli stessi ischiocrurali: la seconda era stata salvata senza unione né divisione perché la
     * corsia del budget aveva detto no, e il riordino della notte gira una volta sola. Ora quella nota si salva com'è e
     * l'atleta torna fra quelli da riordinare.
     */
    @Test
    @DisplayName("un no del budget all'unione o alla divisione: la nota si salva com'è, e la notte la riprende")
    void aNoteStoredWithoutTheModelIsTidiedAtNight() {
        when(memories.findSimilar(eq(athlete), any(), org.mockito.ArgumentMatchers.anyDouble(), anyInt()))
                .thenReturn(List.of(note("Dolore agli ischiocrurali sinistri.", MemorySource.SELF_REPORT)));
        MemoryService.NoteMerging refused = new MemoryService.NoteMerging() {
            @Override
            public java.util.Optional<MemoryService.Merge> merge(String note, List<MemoryEntry> older) {
                throw new MemoryService.NoteMerging.NotNow("DAILY_CAP_REACHED");
            }

            @Override
            public java.util.Optional<List<String>> split(String note) {
                throw new MemoryService.NoteMerging.NotNow("DAILY_CAP_REACHED");
            }
        };

        assertThat(memory.remember(athlete, "Fastidio agli ischiocrurali sinistri e tensione al polpaccio destro.",
                MemorySource.SELF_REPORT, refused)).isTrue();
        assertThat(memory.remember(athlete, "Fastidio agli ischiocrurali sinistri dopo la moto.",
                MemorySource.SELF_REPORT, refused)).isTrue();

        verify(memories, org.mockito.Mockito.times(2)).save(any(), eq(athlete), any(), any(), eq(MemorySource.SELF_REPORT));
        verify(memories, org.mockito.Mockito.times(2)).markToTidy(athlete);
    }
}
