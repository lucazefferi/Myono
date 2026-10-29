package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.AthleteNow;
import app.hybrx.dto.BoxAdvice;
import app.hybrx.model.DashboardBox;
import app.hybrx.repository.DashboardCommentRepository;
import app.hybrx.repository.UserGoalRepository;

/**
 * Il coach rilegge quello che ha scritto, e non può prenderne un numero.
 *
 * <p><b>La nota nascosta.</b> Riferito così: <i>«sotto il box dell'ultimo allenamento continua a
 * parlare di gara domani, ma la nota l'ho cancellata — perciò o c'è una nota nascosta da qualche
 * parte che non è possibile cancellare da utente (inammissibile), o non capisco quale sia il
 * problema»</i>. Aveva ragione su tutta la linea, e la nota nascosta era <b>il testo che il coach
 * aveva scritto prima</b>: memorizzato in {@code dashboard_comments}, rimesso nel prompt a ogni
 * riscrittura, invisibile all'atleta e non cancellabile da nessuna schermata.
 *
 * <p><b>E lo stesso difetto spiegava il numero fermo.</b> Due riquadri sulla stessa schermata,
 * scritti nello stesso minuto: uno diceva <i>«hai chiuso la settimana con 19.4 km di corsa»</i> —
 * giusto — e l'altro <i>«con 14.5 km»</i>, cioè il totale senza la corsa di quel pomeriggio. Quel
 * 14,5 non era in nessuna riga del database alle 22:55: era nella frase che il riquadro aveva
 * pubblicato ore prima, e che si ritrovava davanti.
 *
 * <p><b>Perché era autosufficiente.</b> Il blocco entrava con una sola istruzione — non ripeterti —
 * e con dentro le sue cifre e le sue date. Un modello che ha 19,4 nei fatti e 14,5 in una frase che
 * ha già pubblicato tende a restare coerente con se stesso, il che è ragionevole e sbagliato. E
 * nessun dato poteva correggerlo, perché l'errore non stava più in nessun dato: si riscriveva da
 * solo ogni volta. Cancellare la nota d'origine non cambiava niente, ed è esattamente ciò che
 * l'atleta ha osservato.
 *
 * <p>Fra i riquadri era anche peggio: l'istruzione era <i>«do not contradict these»</i>, quindi una
 * cifra sbagliata in un riquadro diventava una cosa da non contraddire negli altri quattro.
 */
class ItsOwnWordsAreNotFactsTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate SUNDAY = LocalDate.of(2026, 9, 13);
    private static final AthleteNow NOW = new AthleteNow(ROME, SUNDAY, LocalTime.of(22, 55));
    private static final UUID ATHLETE = UUID.randomUUID();

    /** La frase davvero pubblicata, con dentro il totale vecchio e la gara sbagliata. */
    private static final String WHAT_IT_SAID =
            "<p>Hai chiuso la settimana con 14.5 km di corsa, sotto il target di 20 km."
                    + " Con la gara di domani, mantieni un ritmo controllato.</p>";

    private static DashboardCommentService serviceWith(Map<DashboardBox, BoxAdvice> stored) {
        DashboardCommentRepository comments = mock(DashboardCommentRepository.class);
        when(comments.advice(ATHLETE)).thenReturn(stored);

        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(any(UUID.class))).thenReturn(SUNDAY);
        when(clock.zoneOf(any(UUID.class))).thenReturn(ROME);

        return new DashboardCommentService(
                comments, mock(OneShotCoach.class),
                mock(DashboardService.class, RETURNS_DEEP_STUBS),
                mock(NutritionService.class, RETURNS_DEEP_STUBS),
                mock(DailyEnergyService.class, RETURNS_DEEP_STUBS),
                mock(TrainingPlanService.class, RETURNS_DEEP_STUBS),
                mock(WorkoutSessionService.class, RETURNS_DEEP_STUBS),
                mock(UserGoalRepository.class), mock(MemoryService.class), clock,
                mock(UserService.class, RETURNS_DEEP_STUBS),
                mock(TrainingHistoryService.class, RETURNS_DEEP_STUBS),
                mock(NextWorkoutService.class, RETURNS_DEEP_STUBS),
                mock(PlannedSessionService.class, RETURNS_DEEP_STUBS),
                mock(WeightLogService.class, RETURNS_DEEP_STUBS),
                mock(HealthSleepService.class),
                mock(HealthStepsService.class),
                mock(AthleteEventService.class, RETURNS_DEEP_STUBS), new OpenInjuries(mock(HistoryAndRecordsService.class), org.mockito.Mockito.mock(app.hybrx.repository.PainReportRepository.class)), new CoachTopicPolicy(),
                mock(ActivityQueryService.class), new LifestyleHours(new app.hybrx.service.WeekAvailabilityService(mock(app.hybrx.repository.WeekAvailabilityRepository.class))));
    }

    private static BoxAdvice advice(LocalDate day) {
        return new BoxAdvice(WHAT_IT_SAID, Instant.now(), day, false, 1, "facts");
    }

    private static String previousAdviceFor(LocalDate writtenOn) {
        Map<DashboardBox, BoxAdvice> stored = new EnumMap<>(DashboardBox.class);
        stored.put(DashboardBox.LOAD, advice(writtenOn));
        StringBuilder text = new StringBuilder();
        serviceWith(stored).appendPreviousAdvice(text, ATHLETE, NOW, DashboardBox.LOAD);
        return text.toString();
    }

    @Test
    @DisplayName("le sue parole di prima sono citate, ma dichiarate non una fonte di fatti")
    void itsOwnWordsCarryNoFigures() {
        String block = previousAdviceFor(SUNDAY);

        assertThat(block)
                .as("la frase c'è, perché serve a non ripetersi: è il motivo per cui il blocco esiste")
                .contains("14.5 km");
        assertThat(block)
                .as("ma è dichiarato cosa non è, prima ancora di citarla")
                .contains("THIS IS NOT A SOURCE OF FACTS");
        assertThat(block)
                .as("e il divieto nomina proprio le cose che ne erano uscite: un totale e una data")
                .contains("do not carry a")
                .contains("total, a distance, a day or a race date out of it");
        assertThat(block.indexOf("THIS IS NOT A SOURCE OF FACTS"))
                .as("prima della citazione, non dopo: si legge in ordine")
                .isLessThan(block.indexOf("14.5 km"));
    }

    /**
     * Con la data addosso, perché una frase di ieri letta come di oggi è la forma originale del
     * difetto — la gara che era «domani» quando fu scritta e non lo è più.
     */
    @Test
    @DisplayName("la frase di ieri è marcata come di ieri")
    void yesterdaysSentenceSaysSo() {
        assertThat(previousAdviceFor(SUNDAY.minusDays(1)))
                .contains("2026-09-12")
                .contains("(YESTERDAY, 1 day ago)");
        assertThat(previousAdviceFor(SUNDAY))
                .contains("(TODAY)");
    }

    /**
     * E fra i riquadri: non contraddire vale per il piano, non per le misure.
     *
     * <p>L'istruzione nuda faceva sì che una cifra sbagliata in un riquadro diventasse una cosa da
     * non contraddire negli altri quattro. L'errore non restava dov'era nato: si propagava.
     */
    @Test
    @DisplayName("fra i riquadri si eredita il piano, non i numeri")
    void acrossBoxesOnlyThePlanIsShared() {
        Map<DashboardBox, BoxAdvice> stored = new EnumMap<>(DashboardBox.class);
        stored.put(DashboardBox.LOAD, advice(SUNDAY));
        StringBuilder text = new StringBuilder();
        serviceWith(stored).appendOtherBoxes(text, ATHLETE, NOW, DashboardBox.NUTRITION);

        String block = text.toString();
        assertThat(block)
                .as("il piano resta uno solo: è il motivo per cui i riquadri si leggono a vicenda")
                .contains("Do not propose a plan that conflicts with these");
        assertThat(block)
                .as("ma le cifre no, altrimenti un errore si moltiplica per cinque")
                .contains("BUT THESE ARE NOT FACTS EITHER")
                .contains("spread the mistake");
    }
}
