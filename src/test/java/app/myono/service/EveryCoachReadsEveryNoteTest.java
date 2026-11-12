package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import app.myono.dto.MemoryEntry;
import app.myono.model.MemorySource;

/**
 * Ogni coach legge tutte le note aperte.
 *
 * <p>Chiesto così: <i>«le note AI sono usate? Mi sembra di no»</i>, e poi <i>«tutti devono leggere
 * tutte le note e risolvi il problema del coach palestra»</i>. Erano usate a metà: la chat ne vedeva
 * otto scelte per somiglianza, la home le prime venti, e il coach della palestra, la scheda scritta
 * da Hybrx e il voto della seduta nessuna. «Ho mal di gamba» non arrivava al commento dello squat.
 *
 * <p>Il blocco si rende qui davvero, il coach della palestra si esegue con il servizio vero e si
 * guarda il testo che arriva al modello; per gli altri, il cui costruttore porta venti dipendenze,
 * la prova è la chiamata nel sorgente, senza commenti - un fatto sul sorgente, come in
 * {@link EveryCoachKnowsTheInjuriesTest}.
 */
class EveryCoachReadsEveryNoteTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 9, 23);
    private static final ZoneId ROME = ZoneId.of("Europe/Rome");

    private static MemoryEntry note(String text, int daysAgo) {
        Instant written = TODAY.minusDays(daysAgo).atStartOfDay(ZoneOffset.UTC).plusHours(10)
                .toInstant();
        return new MemoryEntry(UUID.randomUUID(), text, MemorySource.CHAT_NOTE, written, written,
                null);
    }

    @Test
    @DisplayName("il blocco porta tutte le note aperte, non le prime venti, con la data e i giorni")
    void everyOpenNoteIsWritten() {
        List<MemoryEntry> open = IntStream.range(0, 25)
                .mapToObj(i -> note("Nota numero " + i, i)).toList();
        StringBuilder text = new StringBuilder();
        AthleteNotes.appendTo(text, open, TODAY, ROME);

        assertThat(text.toString())
                .contains("Nota numero 0").contains("Nota numero 24")
                .as("i giorni li conta Java").contains("(24 days ago)")
                .contains("These override every recommendation");
    }

    /**
     * Una riga del blocco e' una nota: un a capo dentro le parole dell'atleta chiuderebbe la riga del
     * server e ne aprirebbe una che il modello prende per nostra (analisi di sicurezza del 03/10).
     */
    @Test
    @DisplayName("una nota con un a capo dentro sta su una riga sola")
    void aNoteStaysOnItsLine() {
        StringBuilder text = new StringBuilder();
        AthleteNotes.appendTo(text, List.of(note("Prima parte\ndella nota\r\n  seconda parte", 2)), TODAY, ROME);

        assertThat(text.toString()).contains("]: Prima parte della nota seconda parte\n")
                .doesNotContain("Prima parte\n");
    }

    /**
     * I due blocchi del 03/10: le abitudini contate dal server, senza data; le note dell'atleta con la
     * data e i giorni. Un'abitudine non e' una nota e non si fa «ricontrollare»: la notte la riscrive.
     */
    @Test
    @DisplayName("le abitudini e le note sono due blocchi: le prime senza data, le seconde con la data e l'id")
    void habitsAndNotesAreTwoBlocks() {
        Instant written = TODAY.minusDays(70).atStartOfDay(ZoneOffset.UTC).toInstant();
        MemoryEntry counted = new MemoryEntry(UUID.randomUUID(), "Tende a saltare circa una seduta di forza su tre.",
                MemorySource.INSIGHT, TODAY.minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant(),
                TODAY.minusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant(), null, null,
                "7 sedute di forza saltate su 12 in agenda, ultime 4 settimane");
        assertThat(AthleteNotes.appendTo(new StringBuilder(), List.of(counted), TODAY, ROME)).isFalse();
        StringBuilder withNumbers = new StringBuilder();
        AthleteNotes.appendTo(withNumbers, List.of(counted), TODAY, ROME);
        assertThat(withNumbers.toString())
                .as("i numeri accanto al fatto, e la regola di nominarlo e chiedere (03/10)")
                .contains("- Tende a saltare circa una seduta di forza su tre. (7 sedute di forza saltate su 12 in agenda, ultime 4 settimane)\n")
                .contains("ask whether it still holds");

        MemoryEntry habit = new MemoryEntry(UUID.randomUUID(), "Tende a fare tutte le corse che mette in agenda.",
                MemorySource.INSIGHT, written, written, null);
        MemoryEntry told = note("Riporta dolore al ginocchio destro sotto carico", 70);
        StringBuilder text = new StringBuilder();

        boolean toCheck = AthleteNotes.appendTo(text, List.of(told, habit), TODAY, ROME);

        String block = text.toString();
        assertThat(block.indexOf("WHAT THE COACH HAS LEARNED")).isLessThan(block.indexOf("WHAT THE ATHLETE HAS TOLD"));
        assertThat(block).contains("- Tende a fare tutte le corse che mette in agenda.\n")
                .as("l'abitudine non ha data ne' segno di eta'")
                .doesNotContain("Tende a fare tutte le corse che mette in agenda. [")
                .contains("(70 days ago)").contains("[noteId " + told.id() + "]")
                .contains("proposeNoteClosed");
        assertThat(toCheck).as("la nota di 70 giorni e' da ricontrollare, l'abitudine no").isTrue();
        assertThat(AthleteNotes.appendTo(new StringBuilder(), List.of(habit), TODAY, ROME))
                .as("sole abitudini: niente da ricontrollare").isFalse();
    }

    private static MemoryEntry summary(String text, int daysAgo) {
        Instant written = TODAY.minusDays(daysAgo).atStartOfDay(ZoneOffset.UTC).plusHours(3).toInstant();
        return new MemoryEntry(UUID.randomUUID(), text, MemorySource.CHAT_SUMMARY, written, written, null);
    }

    /**
     * I riassunti di chat: al piu' cinque nel blocco, marcati, e senza l'invecchiamento di una nota -
     * un riassunto e' un fatto datato, non una cosa da chiedere se e' «ancora cosi'» (Luca, 03/10).
     */
    @Test
    @DisplayName("al piu' cinque riassunti di chat, marcati, senza «da ricontrollare»; le note restano tutte")
    void chatSummariesAreCappedAndDoNotAge() {
        List<MemoryEntry> open = new java.util.ArrayList<>();
        for (int i = 0; i < 7; i++) {
            open.add(summary("Riassunto " + i, 100 + i));
        }
        open.add(note("Nota vecchia", 100));
        StringBuilder text = new StringBuilder();
        AthleteNotes.appendTo(text, open, TODAY, ROME);
        String block = text.toString();

        assertThat(block.split("\\[chat summary\\] ")).as("cinque riassunti, non sette").hasSize(6);
        assertThat(block).contains("Riassunto 0").contains("Riassunto 4").doesNotContain("Riassunto 5");
        String ageing = NoteAgeing.marker(100, 100);
        assertThat(ageing).isNotEmpty();
        assertThat(block.lines().filter(line -> line.contains("[chat summary]")))
                .as("un riassunto non invecchia").noneMatch(line -> line.contains(ageing));
        assertThat(block.lines().filter(line -> line.contains("Nota vecchia")))
                .as("una nota si'").anyMatch(line -> line.contains(ageing));
    }

    @Test
    @DisplayName("oltre il tetto si dice quante restano, invece di tacerle")
    void beyondTheCapTheRestAreCounted() {
        List<MemoryEntry> open = IntStream.range(0, AthleteNotes.MOST_TOLD + 2)
                .mapToObj(i -> note("Nota " + i, 1)).toList();
        StringBuilder text = new StringBuilder();
        AthleteNotes.appendTo(text, open, TODAY, ROME);
        // E dice come arrivarci: il 03/10 il coach ha risposto «non ho accesso» a una domanda sul tempo di
        // contatto che stava in una nota del 30/07, oltre le trenta del blocco, senza cercarla.
        assertThat(text.toString()).contains("and 2 older notes still open").contains("searchTrainingMemory");
    }

    @Test
    @DisplayName("il coach della palestra manda al modello «ho mal di gamba» insieme alla seduta")
    void theGymCoachSendsTheNotes() {
        UUID athlete = UUID.randomUUID();
        OneShotCoach oneShot = mock(OneShotCoach.class);
        UserService users = mock(UserService.class);
        AthleteClock clock = mock(AthleteClock.class);
        MemoryService memory = mock(MemoryService.class);
        when(users.getProfile(athlete)).thenReturn(mock(app.myono.dto.AthleteProfile.class));
        when(clock.today(athlete)).thenReturn(TODAY);
        when(clock.zoneOf(athlete)).thenReturn(ROME);
        when(memory.listOpen(athlete)).thenReturn(List.of(note("Ricorda che oggi ho mal di gamba", 0)));

        GymCoachService coach = new GymCoachService(oneShot, new GymCoachPrompt(), users,
                new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)), clock,
                new AthleteNotes(memory), mock(app.myono.repository.WorkoutSessionRepository.class), mock(EatingFigures.class), org.mockito.Mockito.mock(WeightLogService.class, ignored -> app.myono.dto.WeightTrend.none()));
        coach.sessionSummary(athlete, "WORKOUT: Gambe\nEXERCISE: Squat, 4x6");

        ArgumentCaptor<String> context = ArgumentCaptor.forClass(String.class);
        verify(oneShot).ask(eq(athlete), anyString(), any(), context.capture(), any());
        assertThat(context.getValue()).contains("Squat").contains("ho mal di gamba");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ChatService", "DashboardCommentService",
            "GymPlanWriter", "GymPlanFromCatalog", "GymCoachService", "WorkoutEffectivenessService"})
    @DisplayName("ogni coach legge le note aperte, tutte")
    void everyCoachReadsThem(String coach) throws IOException {
        String source = Files.readString(
                Path.of("src/main/java/app/myono/service/" + coach + ".java"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)//.*$", "");
        // Chi scrive un piano o una scheda legge le note dentro al ritratto completo (AthletePortrait,
        // 03/10), che EveryPlanWriterSeesTheWholePortraitTest tiene fermo sulle note e sugli infortuni.
        assertThat(source).as(coach).containsPattern(
                "notes\\.appendTo\\(\\w+, userId, |AthleteNotes\\.appendTo\\(|portrait\\.appendTo\\(");
        assertThat(source).as(coach + ": non più per somiglianza")
                .doesNotContain("memory.recall(userId, question)");
    }
}
