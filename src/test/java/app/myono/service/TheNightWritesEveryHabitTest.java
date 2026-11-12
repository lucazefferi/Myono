package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.dto.DashboardSummary;
import app.myono.model.SportType;
import app.myono.model.SupportedLanguage;
import app.myono.repository.AiCallRepository;
import app.myono.repository.RememberedDeviceRepository;
import app.myono.repository.UserActivitySummaryRepository;
import app.myono.service.PlannedSessionService.Adherence;

/**
 * La notte scrive tutte le abitudini che il registro regge, a chiave, senza chiamare il modello.
 *
 * <p>Prima scriveva una frase per notte, scelta dal modello fra i fatti contati, e la frase restava
 * a invecchiare quando il fatto non reggeva più. Deciso da Luca il 03/10: <i>«le note devono
 * diventare delle abitudini che il coach ha capito da te, una derivata calcolata dai dati
 * strutturati [...] ogni tot devono essere messe in discussione se magari non sono più vere»</i>.
 * Qui due fatti contati diventano due righe, in italiano, con la loro chiave; il
 * {@code ChatClient} finto non viene mai toccato; e un atleta senza fatti riceve lo stesso una
 * sostituzione con l'insieme vuoto, che è come le abitudini di ieri vengono tolte.
 */
class TheNightWritesEveryHabitTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    /** The athlete's clock, which the after-effects read for the zone and today. */
    private static AthleteClock clock() {
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.zoneOf(ATHLETE)).thenReturn(java.time.ZoneId.of("Europe/Rome"));
        when(clock.today(ATHLETE)).thenReturn(java.time.LocalDate.of(2026, 10, 3));
        return clock;
    }

    @Test
    @DisplayName("due fatti contati sono due righe a chiave, nella lingua dell'atleta, e zero chiamate al modello")
    void everyFactBecomesARow() {
        UserActivitySummaryRepository active = mock(UserActivitySummaryRepository.class);
        when(active.findEngagedSince(any(), any())).thenReturn(List.of(ATHLETE));
        DashboardService dashboard = mock(DashboardService.class);
        DashboardSummary summary = mock(DashboardSummary.class);
        when(summary.hasData()).thenReturn(true);
        when(summary.weeklyVolumes()).thenReturn(List.of());
        when(dashboard.summaryFor(ATHLETE)).thenReturn(summary);
        PlannedSessionService planned = mock(PlannedSessionService.class);
        when(planned.adherence(eq(ATHLETE), anyInt())).thenReturn(Map.of(
                SportType.RUNNING, new Adherence(12, 0),
                SportType.STRENGTH, new Adherence(8, 4)));
        MemoryService memory = mock(MemoryService.class);
        when(memory.replaceHabits(eq(ATHLETE), any())).thenReturn(new MemoryService.HabitsWritten(2, 1));
        CoachClient coach = mock(CoachClient.class);
        AthleteLanguage language = mock(AthleteLanguage.class);
        when(language.of(ATHLETE)).thenReturn(SupportedLanguage.ITALIAN);
        HabitSentences sentences = mock(HabitSentences.class);
        when(sentences.of(any(), eq(SupportedLanguage.ITALIAN)))
                .thenAnswer(call -> "Frase per " + ((HabitFact) call.getArgument(0)).key());
        when(sentences.detailOf(any(), eq(SupportedLanguage.ITALIAN)))
                .thenAnswer(call -> "Numeri per " + ((HabitFact) call.getArgument(0)).key());
        var said = whatTheNightSays();

        NightlyJobs jobs = new NightlyJobs(active, dashboard, planned,
                mock(WeightLogService.class),
                mock(DailyCheckInService.class),
                mock(NutritionService.class), mock(HealthSleepService.class), mock(HealthStepsService.class),
                memory, coach, mock(ChatCompactionService.class), language, sentences,
                mock(TrainingHistoryService.class), clock(), mock(AiCallRepository.class),
                mock(RememberedDeviceRepository.class), mock(app.myono.repository.MorningCheckRepository.class), 30);

        jobs.generateHabitInsights();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, MemoryService.HabitText>> habits = ArgumentCaptor.forClass(Map.class);
        verify(memory).replaceHabits(eq(ATHLETE), habits.capture());
        assertThat(habits.getValue())
                .containsEntry("adherence.running.all", new MemoryService.HabitText(
                        "Frase per adherence.running.all", "Numeri per adherence.running.all"))
                .containsEntry("adherence.strength.missed", new MemoryService.HabitText(
                        "Frase per adherence.strength.missed", "Numeri per adherence.strength.missed"))
                .hasSize(2);
        verifyNoInteractions(coach);
        assertThat(said.get()).as("quante scritte e quante tolte, nella riga della notte")
                .contains("Habits complete: 1 athlete(s) with habits, 2 written or changed, 1 dropped");
    }

    @Test
    @DisplayName("un atleta senza fatti riceve una sostituzione vuota: e' cosi' che cadono le abitudini di ieri")
    void nothingToSayStillTakesDownYesterdays() {
        UserActivitySummaryRepository active = mock(UserActivitySummaryRepository.class);
        when(active.findEngagedSince(any(), any())).thenReturn(List.of(ATHLETE));
        DashboardService dashboard = mock(DashboardService.class);
        DashboardSummary summary = mock(DashboardSummary.class);
        when(summary.hasData()).thenReturn(false);
        when(dashboard.summaryFor(ATHLETE)).thenReturn(summary);
        MemoryService memory = mock(MemoryService.class);
        when(memory.replaceHabits(eq(ATHLETE), any())).thenReturn(new MemoryService.HabitsWritten(0, 3));
        AthleteLanguage language = mock(AthleteLanguage.class);
        when(language.of(ATHLETE)).thenReturn(SupportedLanguage.ENGLISH);
        HabitSentences sentences = mock(HabitSentences.class);

        NightlyJobs jobs = new NightlyJobs(active, dashboard, mock(PlannedSessionService.class),
                mock(WeightLogService.class),
                mock(DailyCheckInService.class),
                mock(NutritionService.class), mock(HealthSleepService.class), mock(HealthStepsService.class),
                memory, mock(CoachClient.class), mock(ChatCompactionService.class), language, sentences,
                mock(TrainingHistoryService.class), clock(), mock(AiCallRepository.class),
                mock(RememberedDeviceRepository.class), mock(app.myono.repository.MorningCheckRepository.class), 30);

        jobs.generateHabitInsights();

        verify(memory).replaceHabits(ATHLETE, Map.of());
        verify(sentences, never()).of(any(), any());
    }

    @Test
    @DisplayName("se la riscrittura di un atleta cade, la notte va avanti con gli altri")
    void oneAthletesNightDoesNotTakeDownTheOthers() {
        UUID other = UUID.randomUUID();
        UserActivitySummaryRepository active = mock(UserActivitySummaryRepository.class);
        when(active.findEngagedSince(any(), any())).thenReturn(List.of(ATHLETE, other));
        DashboardService dashboard = mock(DashboardService.class);
        DashboardSummary summary = mock(DashboardSummary.class);
        when(summary.hasData()).thenReturn(false);
        when(dashboard.summaryFor(any())).thenReturn(summary);
        MemoryService memory = mock(MemoryService.class);
        when(memory.replaceHabits(eq(ATHLETE), any()))
                .thenThrow(new IllegalStateException("il database ha avuto un singhiozzo"));
        when(memory.replaceHabits(eq(other), any())).thenReturn(new MemoryService.HabitsWritten(0, 1));
        AthleteLanguage language = mock(AthleteLanguage.class);
        when(language.of(any())).thenReturn(SupportedLanguage.ENGLISH);
        var said = whatTheNightSays();

        NightlyJobs jobs = new NightlyJobs(active, dashboard, mock(PlannedSessionService.class),
                mock(WeightLogService.class),
                mock(DailyCheckInService.class),
                mock(NutritionService.class), mock(HealthSleepService.class), mock(HealthStepsService.class),
                memory, mock(CoachClient.class), mock(ChatCompactionService.class), language,
                mock(HabitSentences.class), mock(TrainingHistoryService.class), clock(),
                mock(AiCallRepository.class), mock(RememberedDeviceRepository.class), mock(app.myono.repository.MorningCheckRepository.class), 30);

        jobs.generateHabitInsights();

        verify(memory).replaceHabits(other, Map.of());
        assertThat(said.get()).as("una notte che toglie e non scrive lo dice")
                .anyMatch(line -> line.endsWith("0 written or changed, 1 dropped"));
    }

    /**
     * Il fatto sul sorgente: nel metodo della notte non c'è una chiamata al fornitore. La riga che
     * la faceva è quella che costava una chiamata per atleta per notte, e che un giorno qualcuno
     * potrebbe rimettere «per scrivere meglio».
     */
    @Test
    @DisplayName("il metodo della notte non parla al modello, e legge l'ora da una proprieta'")
    void theNightNeverCallsTheProvider() throws IOException {
        String job = Files.readString(
                Path.of("src/main/java/app/myono/service/NightlyJobs.java"), StandardCharsets.UTF_8);
        int start = job.indexOf("public void generateHabitInsights()");
        int end = job.indexOf("private HabitEvidence evidenceFor(", start);
        assertThat(start).isPositive();
        assertThat(end).isGreaterThan(start);
        String night = job.substring(start, end);

        assertThat(night)
                .doesNotContain(".call()")
                .doesNotContain("withoutTools()")
                .doesNotContain("budget.")
                .contains("memory.replaceHabits(athlete, habits)");
        assertThat(job)
                .contains("@Scheduled(cron = \"${app.ai.insight-cron}\", zone = \"Europe/Rome\")");
        assertThat(Files.readString(
                        Path.of("src/main/resources/application.properties"), StandardCharsets.UTF_8))
                .contains("app.ai.insight-cron=0 0 3 * * *");
    }

    /**
     * Le righe che la notte scrive nel registro, da adesso in poi. Fino al 12/11 i due numeri - scritte e tolte -
     * andavano anche a un contatore, tolto con le pagine di Actuator che nessuno poteva leggere: restano nella riga
     * «Habits complete», ed è lì che una notte che non scrive niente e una che toglie tutto si distinguono (03/10).
     */
    private static java.util.function.Supplier<java.util.List<String>> whatTheNightSays() {
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(NightlyJobs.class);
        var lines = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        lines.start();
        logger.addAppender(lines);
        return () -> {
            logger.detachAppender(lines);
            return lines.list.stream().map(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage).toList();
        };
    }
}
