package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import app.myono.dto.AthleteProfile;
import app.myono.model.Accent;
import app.myono.model.Lifestyle;
import app.myono.model.Sex;
import app.myono.model.SupportedLanguage;
import app.myono.model.Theme;

/**
 * Ogni coach che consiglia sa chi è l'atleta (07/11, Luca: <i>«Il modello deve sempre considerare anche età, sesso, stile di
 * vita, quanto è attivo utente ecc deve essere iper personalizzato e l'utente deve percepire lo sia»</i>; <i>«Deve SEMPRE
 * considerare tutto non solo per condizione ecc, sempre per qualsiasi cosa»</i>). Fino ad allora il riepilogo della
 * palestra, il voto di un allenamento, il controllo del mattino e la stima di un pasto non avevano né l'età né il sesso, e i
 * riquadri della home non avevano il livello di attività.
 *
 * <p>Il blocco si rende davvero, il coach della palestra si esegue con il servizio vero; per gli altri, con venti dipendenze
 * nel costruttore, la prova è la chiamata nel sorgente, come in {@link EveryCoachReadsEveryNoteTest}.
 */
class EveryCoachKnowsWhoTheAthleteIsTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 7);

    private static AthleteProfile davide() {
        return new AthleteProfile("Davide", "d@example.com", LocalDate.of(1991, 2, 3), new BigDecimal("78.5"),
                new BigDecimal("181"), null, SupportedLanguage.ITALIAN, Theme.DARK, Accent.ATOMIC, Sex.MALE,
                Lifestyle.ATHLETE, null, null, null, null, null, false, app.myono.model.LookStyle.BENTO);
    }

    @Test
    @DisplayName("il blocco: età, peso, altezza, sesso, livello di attività, e l'istruzione di farlo sentire; niente nome")
    void theBlock() {
        UserService users = mock(UserService.class);
        UUID athlete = UUID.randomUUID();
        when(users.getProfile(athlete)).thenReturn(davide());
        StringBuilder text = new StringBuilder();

        new AthleteBasics(users).appendTo(text, athlete, TODAY);

        assertThat(text.toString()).contains("WHO THE ATHLETE IS").contains("- Age: 35\n").contains("- Weight: 78.5 kg\n")
                .contains("- Height: 181 cm\n").contains("- Sex: male\n").contains("- Weekly activity: athlete")
                .contains("so they can tell it was written for them").doesNotContain("Davide");
    }

    @Test
    @DisplayName("senza un profilo leggibile, niente")
    void withoutAProfileNothing() {
        UserService users = mock(UserService.class);
        when(users.getProfile(any())).thenThrow(new IllegalStateException("nessun profilo"));
        StringBuilder text = new StringBuilder();

        new AthleteBasics(users).appendTo(text, UUID.randomUUID(), TODAY);

        assertThat(text).isEmpty();
    }

    @Test
    @DisplayName("il riepilogo della palestra manda al modello chi è l'atleta insieme alla seduta")
    void theGymCoachSendsIt() {
        UUID athlete = UUID.randomUUID();
        OneShotCoach oneShot = mock(OneShotCoach.class);
        UserService users = mock(UserService.class);
        AthleteClock clock = mock(AthleteClock.class);
        when(users.getProfile(athlete)).thenReturn(davide());
        when(clock.today(athlete)).thenReturn(TODAY);
        when(clock.zoneOf(athlete)).thenReturn(ZoneId.of("Europe/Rome"));
        MemoryService memory = mock(MemoryService.class);
        when(memory.listOpen(athlete)).thenReturn(List.of());

        GymCoachService coach = new GymCoachService(oneShot, new GymCoachPrompt(), users,
                new OpenInjuries(mock(HistoryAndRecordsService.class), mock(app.myono.repository.PainReportRepository.class)),
                clock, new AthleteNotes(memory), mock(app.myono.repository.WorkoutSessionRepository.class),
                mock(EatingFigures.class), mock(WeightLogService.class, ignored -> app.myono.dto.WeightTrend.none()),
                new AthleteBasics(users));
        coach.sessionSummary(athlete, "WORKOUT: Gambe\nEXERCISE: Squat, 4x6");

        ArgumentCaptor<String> context = ArgumentCaptor.forClass(String.class);
        verify(oneShot).ask(eq(athlete), anyString(), any(), context.capture(), any());
        assertThat(context.getValue()).contains("Squat").contains("- Age: 35").contains("- Weekly activity: athlete");
    }

    @ParameterizedTest
    @ValueSource(strings = {"CoachPrompt", "DashboardCommentService", "GymCoachService", "WorkoutEffectivenessService",
            "MorningCheck", "MealEstimateService"})
    @DisplayName("ogni coach che consiglia scrive le righe di AthleteBasics")
    void everyCoachWritesThem(String coach) throws IOException {
        String source = Files.readString(Path.of("src/main/java/app/myono/service/" + coach + ".java"),
                StandardCharsets.UTF_8).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
        // La chat e chi scrive un piano o una scheda passano da CoachPrompt.athleteContext (AthletePortrait).
        assertThat(source).as(coach).containsPattern("basics\\.appendTo\\(|AthleteBasics\\.lines\\(");
        assertThat(source).as(coach + ": e l'istruzione, dove le righe si scrivono a mano")
                .containsPattern("basics\\.appendTo\\(|AthleteBasics\\.INSTRUCTIONS");
    }
}
