package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.AthleteNow;
import app.myono.dto.MemoryEntry;
import app.myono.model.BodyArea;
import app.myono.model.MemorySource;
import app.myono.repository.AiMemoryRepository;
import app.myono.repository.AthleteInjuryRepository;
import app.myono.repository.PainReportRepository;

/**
 * Il coach chiede se una nota su un dolore vale ancora (09/11, Luca: «Dopo un mese da un osservazione deve chiedere in chat e
 * nel check-up [...] tipo "come va il gomito, fa sempre male dopo le partite?"»): quale nota, quando, e le due risposte.
 */
class NoteFollowUpTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 9);
    private static final Instant NOW = Instant.parse("2026-11-09T07:00:00Z");
    private static final UUID ATHLETE = UUID.randomUUID();

    private static MemoryEntry note(String text, LocalDate said, MemorySource source) {
        Instant at = said.atTime(9, 0).atZone(ROME).toInstant();
        return new MemoryEntry(UUID.randomUUID(), text, source, at, at, null, null);
    }

    private static Optional<MemoryEntry> pick(List<MemoryEntry> open, Map<UUID, AiMemoryRepository.FollowUp> checked,
            BodyArea... stillOpen) {
        EnumSet<BodyArea> zones = EnumSet.noneOf(BodyArea.class);
        zones.addAll(List.of(stillOpen));
        return NoteFollowUp.pick(open, checked, zones, TODAY, ROME, NOW);
    }

    @Test
    @DisplayName("una parte del corpo sola, un dolore o un infortunio, non un intervento")
    void whichNotes() {
        assertThat(NoteFollowUp.zoneOf("Dolore al gomito destro dopo le partite di tennis.")).hasValue(BodyArea.ELBOW);
        assertThat(NoteFollowUp.zoneOf("Lussazione della spalla sinistra.")).hasValue(BodyArea.SHOULDER);
        assertThat(NoteFollowUp.zoneOf("Dolore al ginocchio destro e al soleo destro in corsa.")).as("due parti").isEmpty();
        assertThat(NoteFollowUp.zoneOf("Ha operato il crociato del ginocchio destro nel 2009.")).as("intervento").isEmpty();
        assertThat(NoteFollowUp.zoneOf("Preferisce correre in pista.")).isEmpty();
    }

    /**
     * Dal 16/11 una zona con un dolore o un infortunio aperto non si chiede da qui, nemmeno dopo un mese: la chiede la carta
     * di «com'è adesso?» con i bottoni (CoachNudges.Kind.PAIN_CHECK), e due domande sullo stesso dolore sono una di troppo.
     * Fino ad allora il gomito di trenta giorni si chiedeva anche con il dolore aperto.
     */
    @Test
    @DisplayName("con il dolore ancora aperto in «Dolori e infortuni» non si chiede, nemmeno dopo un mese: la chiede la carta")
    void notWhileThePainIsOpen() {
        MemoryEntry elbow = note("Dolore al gomito destro dopo le partite di tennis.", TODAY.minusDays(30),
                MemorySource.SELF_REPORT);
        MemoryEntry knee = note("Dolore al ginocchio destro in discesa.", TODAY.minusDays(29), MemorySource.CHAT_SUMMARY);

        assertThat(pick(List.of(knee, elbow), Map.of(), BodyArea.ELBOW, BodyArea.KNEE)).as("tutti e due aperti").isEmpty();
        assertThat(pick(List.of(knee, elbow), Map.of(), BodyArea.KNEE)).as("il gomito non e' piu' aperto")
                .hasValue(elbow);
    }

    @Test
    @DisplayName("una parte del corpo senza niente di aperto in «Dolori e infortuni» si chiede dopo due giorni")
    void soonerWhenThePainListHasNothing() {
        MemoryEntry calf = note("Fastidio al soleo destro quando spinge di mesopiede.", TODAY.minusDays(2),
                MemorySource.CHAT_NOTE);
        MemoryEntry fresh = note("Fastidio al soleo destro in salita.", TODAY.minusDays(1), MemorySource.CHAT_NOTE);

        assertThat(pick(List.of(calf), Map.of(), BodyArea.KNEE)).hasValue(calf);
        assertThat(pick(List.of(fresh), Map.of(), BodyArea.KNEE)).as("detta ieri").isEmpty();
    }

    @Test
    @DisplayName("mai due volte nello stesso mese, mai un'abitudine o l'obiettivo, e la piu' vecchia per prima")
    void onceAMonth() {
        MemoryEntry elbow = note("Dolore al gomito destro dopo le partite.", TODAY.minusDays(60), MemorySource.SELF_REPORT);
        MemoryEntry shoulder = note("Dolore alla spalla sinistra in panca.", TODAY.minusDays(45), MemorySource.SELF_REPORT);
        MemoryEntry goal = note("Dolore al ginocchio da evitare: obiettivo maratona.", TODAY.minusDays(90),
                MemorySource.PROFILE);

        assertThat(pick(List.of(shoulder, elbow, goal), Map.of())).hasValue(elbow);
        Map<UUID, AiMemoryRepository.FollowUp> asked = Map.of(elbow.id(),
                new AiMemoryRepository.FollowUp(null, NOW.minusSeconds(86_400L * 10)));
        assertThat(pick(List.of(shoulder, elbow), asked)).as("il gomito chiesto dieci giorni fa").hasValue(shoulder);
        Map<UUID, AiMemoryRepository.FollowUp> longAgo = Map.of(elbow.id(),
                new AiMemoryRepository.FollowUp(null, NOW.minusSeconds(86_400L * 31)));
        assertThat(pick(List.of(elbow), longAgo)).as("chiesto un mese fa: si richiede").hasValue(elbow);
    }

    @Test
    @DisplayName("la domanda la scrive il modello con le regole, si segna sulla nota, e oggi non se ne fa una seconda")
    void theQuestion() {
        AiMemoryRepository memories = mock(AiMemoryRepository.class);
        PainReportRepository pains = mock(PainReportRepository.class);
        AthleteInjuryRepository injuries = mock(AthleteInjuryRepository.class);
        OneShotCoach coach = mock(OneShotCoach.class);
        MemoryEntry elbow = note("Dolore al gomito destro dopo le partite di tennis.", TODAY.minusDays(40),
                MemorySource.SELF_REPORT);
        when(memories.pendingQuestion(eq(ATHLETE), any())).thenReturn(Optional.empty());
        when(memories.findOpen(eq(ATHLETE), org.mockito.ArgumentMatchers.anyInt())).thenReturn(List.of(elbow));
        when(memories.followUps(ATHLETE)).thenReturn(Map.of());
        when(coach.writeForTheChat(eq(ATHLETE), eq("note-follow-up"), eq(NoteFollowUp.QUESTION_RULES), anyString()))
                .thenReturn(Optional.of(new OneShotCoach.Said(" Come va il gomito, fa ancora male dopo le partite? ", null)));
        NoteFollowUp followUps = new NoteFollowUp(memories, pains, injuries, coach);
        AthleteNow now = new AthleteNow(ROME, TODAY, LocalTime.of(8, 0));

        assertThat(followUps.questionFor(ATHLETE, now)).map(OneShotCoach.Said::text)
                .hasValue("Come va il gomito, fa ancora male dopo le partite?");
        verify(memories).ask(elbow.id(), ATHLETE, "Come va il gomito, fa ancora male dopo le partite?");

        when(memories.pendingQuestion(eq(ATHLETE), any())).thenReturn(Optional.of(
                new AiMemoryRepository.PendingQuestion(elbow.id(), "Come va il gomito?")));
        // Dal 01/12 la domanda è un messaggio suo, dopo il buongiorno: una già fatta oggi non si rifà, né si ripete.
        assertThat(followUps.questionFor(ATHLETE, now)).as("una sola al giorno").isEmpty();
        verify(coach, org.mockito.Mockito.times(1)).writeForTheChat(any(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("una risposta che non e' una domanda non si segna")
    void notAQuestion() {
        AiMemoryRepository memories = mock(AiMemoryRepository.class);
        OneShotCoach coach = mock(OneShotCoach.class);
        MemoryEntry elbow = note("Dolore al gomito destro.", TODAY.minusDays(40), MemorySource.SELF_REPORT);
        when(memories.pendingQuestion(eq(ATHLETE), any())).thenReturn(Optional.empty());
        when(memories.findOpen(eq(ATHLETE), org.mockito.ArgumentMatchers.anyInt())).thenReturn(List.of(elbow));
        when(memories.followUps(ATHLETE)).thenReturn(Map.of());
        when(coach.writeForTheChat(any(), anyString(), anyString(), anyString()))
                .thenReturn(Optional.of(new OneShotCoach.Said("Ti ho scritto la nota sul gomito.", null)));
        NoteFollowUp followUps = new NoteFollowUp(memories, mock(PainReportRepository.class),
                mock(AthleteInjuryRepository.class), coach);

        assertThat(followUps.questionFor(ATHLETE, new AthleteNow(ROME, TODAY, LocalTime.of(8, 0)))).isEmpty();
        verify(memories, never()).ask(any(), any(), anyString());
    }

    /**
     * A suspected C6 fracture just in, and the home closed asking about the left shoulder with dumbbells, from an old note
     * (13/12). While an injury opened or registered in the last two weeks is open, no question about an old note.
     */
    @Test
    @DisplayName("con un infortunio aperto nelle ultime due settimane non si chiede di una nota vecchia; con uno vecchio sì")
    void notNextToAFreshInjury() {
        AiMemoryRepository memories = mock(AiMemoryRepository.class);
        AthleteInjuryRepository injuries = mock(AthleteInjuryRepository.class);
        OneShotCoach coach = mock(OneShotCoach.class);
        MemoryEntry shoulder = note("Dolore alla spalla sinistra con i manubri.", TODAY.minusDays(40), MemorySource.SELF_REPORT);
        when(memories.pendingQuestion(eq(ATHLETE), any())).thenReturn(Optional.empty());
        when(memories.findOpen(eq(ATHLETE), org.mockito.ArgumentMatchers.anyInt())).thenReturn(List.of(shoulder));
        when(memories.followUps(ATHLETE)).thenReturn(Map.of());
        when(coach.writeForTheChat(any(), anyString(), anyString(), anyString()))
                .thenReturn(Optional.of(new OneShotCoach.Said("Come va la spalla con i manubri?", null)));
        NoteFollowUp followUps = new NoteFollowUp(memories, mock(PainReportRepository.class), injuries, coach);
        AthleteNow now = new AthleteNow(ROME, TODAY, LocalTime.of(8, 0));

        app.myono.model.AthleteInjury neck = new app.myono.model.AthleteInjury(ATHLETE, "Sospetta infrazione C6",
                TODAY.minusDays(3), null);
        neck.recordedAt(NOW);
        when(injuries.findByUserIdAndResolvedOnIsNullOrderByStartedOnDesc(ATHLETE)).thenReturn(List.of(neck));
        assertThat(followUps.questionFor(ATHLETE, now)).as("il collo di tre giorni fa").isEmpty();

        app.myono.model.AthleteInjury old = new app.myono.model.AthleteInjury(ATHLETE, "Tendinite rotulea",
                TODAY.minusDays(60), null);
        old.recordedAt(NOW.minusSeconds(86_400L * 60));
        when(injuries.findByUserIdAndResolvedOnIsNullOrderByStartedOnDesc(ATHLETE)).thenReturn(List.of(old));
        assertThat(followUps.questionFor(ATHLETE, now)).as("un infortunio di due mesi fa non la ferma").isPresent();

        old.recordedAt(NOW.minusSeconds(86_400L * 2));
        assertThat(OpenInjuries.anyFresh(List.of(old), TODAY, ROME)).as("iniziato due mesi fa, registrato ieri l'altro")
                .isTrue();
    }
}
