package app.hybrx.service;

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

import app.hybrx.dto.MemoryEntry;
import app.hybrx.model.MemorySource;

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
                null, 0.0);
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

    @Test
    @DisplayName("oltre il tetto si dice quante restano, invece di tacerle")
    void beyondTheCapTheRestAreCounted() {
        List<MemoryEntry> open = IntStream.range(0, AthleteNotes.MOST + 2)
                .mapToObj(i -> note("Nota " + i, 1)).toList();
        StringBuilder text = new StringBuilder();
        AthleteNotes.appendTo(text, open, TODAY, ROME);
        assertThat(text.toString()).contains("and 2 older notes still open");
    }

    @Test
    @DisplayName("il coach della palestra manda al modello «ho mal di gamba» insieme all'esercizio")
    void theGymCoachSendsTheNotes() {
        UUID athlete = UUID.randomUUID();
        OneShotCoach oneShot = mock(OneShotCoach.class);
        UserService users = mock(UserService.class);
        AthleteClock clock = mock(AthleteClock.class);
        MemoryService memory = mock(MemoryService.class);
        when(users.getProfile(athlete)).thenReturn(mock(app.hybrx.dto.AthleteProfile.class));
        when(clock.today(athlete)).thenReturn(TODAY);
        when(clock.zoneOf(athlete)).thenReturn(ROME);
        when(memory.listOpen(athlete)).thenReturn(List.of(note("Ricorda che oggi ho mal di gamba", 0)));

        GymCoachService coach = new GymCoachService(oneShot, new GymCoachPrompt(), users,
                new OpenInjuries(mock(HistoryAndRecordsService.class)), clock,
                new AthleteNotes(memory));
        coach.exerciseFeedback(athlete, "EXERCISE: Squat, 4x6");

        ArgumentCaptor<String> context = ArgumentCaptor.forClass(String.class);
        verify(oneShot).ask(eq(athlete), anyString(), any(), context.capture(), any());
        assertThat(context.getValue()).contains("Squat").contains("ho mal di gamba");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ChatService", "DashboardCommentService", "PlanProposalService",
            "GymPlanWriter", "GymCoachService", "WorkoutEffectivenessService"})
    @DisplayName("ogni coach legge le note aperte, tutte")
    void everyCoachReadsThem(String coach) throws IOException {
        String source = Files.readString(
                Path.of("src/main/java/app/hybrx/service/" + coach + ".java"), StandardCharsets.UTF_8)
                .replaceAll("(?s)/\\*.*?\\*/", "")
                .replaceAll("(?m)//.*$", "");
        assertThat(source).as(coach).containsPattern(
                "notes\\.appendTo\\(\\w+, userId, |AthleteNotes\\.appendTo\\(|"
                        + "memory\\.listOpen\\(userId\\)\\.stream\\(\\)\\.limit\\(AthleteNotes\\.MOST\\)");
        assertThat(source).as(coach + ": non più per somiglianza")
                .doesNotContain("memory.recall(userId, question)");
    }
}
