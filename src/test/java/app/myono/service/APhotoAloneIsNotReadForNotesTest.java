package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;

import app.myono.dto.AthleteNow;
import app.myono.dto.CoachTones;
import app.myono.dto.GoalsForm;
import app.myono.dto.NutritionDay;
import app.myono.dto.WeightTrend;
import app.myono.model.ChatConversation;
import app.myono.model.ChatMessage;
import app.myono.model.SupportedLanguage;
import app.myono.repository.ChatMessageRepository;
import app.myono.repository.ChatRepository;
import app.myono.util.IdGenerator;

/**
 * <b>La riga che il server scrive per una foto sola non si legge per le note</b> (verifica del server del
 * taglio 7, D4, 27/09).
 *
 * <p><b>Prima.</b> Una foto mandata senza testo diventa nel filo «Guarda questa foto e dimmi cosa ne pensi.»,
 * 41 caratteri, scritti dal controller; e {@code ask} la passava a {@code SelfReportNotes}, che legge da 20
 * caratteri in su: ogni foto senza testo era una chiamata in più nella corsia delle note (30 al giorno) e una
 * riga del registro, per leggere parole che nessuno aveva scritto.
 *
 * <p><b>Ora.</b> Il controller dice se le parole sono dell'atleta, e solo quelle si leggono. Il turno arriva
 * al modello lo stesso: la foto è la domanda.
 */
class APhotoAloneIsNotReadForNotesTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID conversationId = UUID.randomUUID();

    UUID athlete() {
        return athlete;
    }

    UUID conversationId() {
        return conversationId;
    }
    private final SelfReportNotes selfReports = mock(SelfReportNotes.class);
    private final TheRecentTrainingIsTheAthletesDataTest.Captured model =
            new TheRecentTrainingIsTheAthletesDataTest.Captured();

    @Test
    @DisplayName("la riga del server per una foto sola: al modello sì, alle note no")
    void theServersLineIsNotRead() {
        service().ask(athlete, conversationId, "Guarda questa foto e dimmi cosa ne pensi.", List.of(), null, false);

        assertThat(model.seen).as("il turno arriva al modello").isNotNull();
        verify(selfReports, never()).readAndRemember(any(), anyString(), anyString());
    }

    @Test
    @DisplayName("le parole dell'atleta si leggono, come sempre")
    void theAthletesWordsAreRead() {
        service().ask(athlete, conversationId, "Da due settimane mi fa male il ginocchio destro.", List.of(), null);

        verify(selfReports).readAndRemember(eq(athlete), eq("Da due settimane mi fa male il ginocchio destro."),
                eq("chat"));
    }

    /** La chat vera fino al modello, con il fornitore finto che tiene la richiesta; la usa anche {@link TenScreenshotsForOneWorkoutTest}. */
    ChatService service() {
        CoachClient coach = mock(CoachClient.class);
        when(coach.get()).thenReturn(Optional.of(ChatClient.builder(model).build()));
        ChatRepository conversations = mock(ChatRepository.class);
        when(conversations.findByIdAndUserId(conversationId, athlete)).thenReturn(
                Optional.of(new ChatConversation(conversationId, athlete, "Foto")));
        ChatMessageRepository messages = mock(ChatMessageRepository.class);
        when(messages.save(any(ChatMessage.class))).thenAnswer(call -> call.getArgument(0));
        AiBudgetGuard budget = mock(AiBudgetGuard.class);
        when(budget.tryAcquireCallSlot(any())).thenReturn(true);
        // Ogni corsia, e quella delle foto (TenScreenshotsForOneWorkoutTest).
        when(budget.reserve(eq(athlete), anyString())).thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        when(budget.reservePhoto(eq(athlete), anyString())).thenReturn(new AiBudgetGuard.Reservation(null, UUID.randomUUID()));
        IdGenerator ids = mock(IdGenerator.class);
        when(ids.newId()).thenAnswer(call -> UUID.randomUUID());
        AthleteClock clock = mock(AthleteClock.class);
        LocalDate today = LocalDate.of(2026, 9, 25);
        when(clock.now(athlete)).thenReturn(new AthleteNow(ZoneId.of("Europe/Rome"), today, LocalTime.of(10, 0)));
        NutritionService nutrition = mock(NutritionService.class);
        when(nutrition.today(athlete)).thenReturn(new NutritionDay(today, List.of(),
                new NutritionDay.Targets(null, null, null, null, false, false)));
        UserService users = mock(UserService.class);
        when(users.getGoalsForm(athlete)).thenReturn(new GoalsForm());
        when(users.getCoachTones(athlete)).thenReturn(CoachTones.balanced());
        WeightLogService weights = mock(WeightLogService.class);
        when(weights.trendFor(athlete)).thenReturn(WeightTrend.none());
        AthleteLanguage language = mock(AthleteLanguage.class);
        when(language.of(athlete)).thenReturn(SupportedLanguage.ITALIAN);
        when(language.instructionFor(SupportedLanguage.ITALIAN)).thenReturn("\nLANGUAGE: Italian\n");
        when(language.registerFor(SupportedLanguage.ITALIAN)).thenReturn("\nREGISTER\n");
        SecureCoachPrompt real = new SecureCoachPrompt();
        CoachPrompt prompt = mock(CoachPrompt.class);
        when(prompt.systemPrompt(any())).thenAnswer(call -> real.systemPrompt(call.getArgument(0)));
        when(prompt.recentTraining(any(), any(), any(), any())).thenReturn("");
        return new ChatService(coach, conversations, messages, mock(MemoryService.class), prompt,
                mock(CoachReplyRenderer.class), budget, users, nutrition,
                mock(DashboardService.class), mock(BodyComposition.class), ids,
                language, new CoachTopicPolicy(), mock(DailyEnergyService.class),
                clock, weights, mock(HealthSleepService.class), mock(HealthStepsService.class),
                mock(DailyCheckInService.class), mock(CoachActionTurns.class),
                selfReports, mock(AthleteEventService.class), mock(PlannedSessionService.class),
                new BoundedToolRounds(mock(org.springframework.ai.model.tool.ToolCallingManager.class), 5),
                new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.myono.repository.PainReportRepository.class)), SecondChecks.off(), SecondChecks.noRewrite(), mock(LifestyleHours.class), mock(SixMonths.class), mock(LookedAt.class), ChatTurnContexts.off(), new LabFacts(org.mockito.Mockito.mock(app.myono.repository.LabRepository.class)), org.mockito.Mockito.mock(ScheduledSessions.class));
    }
}
