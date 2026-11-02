package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.hybrx.dto.NutritionDay;
import app.hybrx.dto.NutritionHistoryDay;

/**
 * Il riepilogo di una seduta riceve i numeri del cibo di oggi e di ieri.
 *
 * <p>Luca, 28/10, con il riepilogo di una seduta di palestra: <i>«Perché dice che non ha i dati di alimentazione? Il
 * monitor nutrizionale c'è»</i>. Il prompt aveva la seduta, gli infortuni e le note - fra le note l'abitudine delle
 * proteine sotto l'obiettivo - e nessun numero del monitor. Scelta la B il 29/10: oggi e ieri, nel blocco
 * {@link EatingFigures}.
 */
class TheSessionSummaryKnowsWhatWasEatenTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 29);
    private final UUID athlete = UUID.randomUUID();

    private static NutritionDay.Entry meal(int kcal, String protein) {
        return new NutritionDay.Entry(UUID.randomUUID(), "pasto", kcal, new BigDecimal("50"), new BigDecimal(protein),
                new BigDecimal("20"), null, false, null);
    }

    private OneShotCoach oneShot;

    private GymCoachService coach(NutritionService nutrition) {
        return coach(nutrition, app.hybrx.dto.WeightTrend.none());
    }

    private GymCoachService coach(NutritionService nutrition, app.hybrx.dto.WeightTrend weight) {
        WeightLogService weights = mock(WeightLogService.class);
        when(weights.trendFor(athlete)).thenReturn(weight);
        oneShot = mock(OneShotCoach.class);
        UserService users = mock(UserService.class);
        when(users.getProfile(athlete)).thenReturn(mock(app.hybrx.dto.AthleteProfile.class));
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.today(athlete)).thenReturn(TODAY);
        return new GymCoachService(oneShot, new GymCoachPrompt(), users,
                new OpenInjuries(mock(HistoryAndRecordsService.class), mock(app.hybrx.repository.PainReportRepository.class)),
                clock, new AthleteNotes(mock(MemoryService.class)), mock(app.hybrx.repository.WorkoutSessionRepository.class),
                new EatingFigures(nutrition), weights);
    }

    private String sentFor(String feature) {
        ArgumentCaptor<String> context = ArgumentCaptor.forClass(String.class);
        verify(oneShot).ask(eq(athlete), eq(feature), anyString(), context.capture(), any());
        return context.getValue();
    }

    private NutritionService eaten(List<NutritionDay.Entry> today, NutritionHistoryDay yesterday) {
        NutritionService nutrition = mock(NutritionService.class);
        when(nutrition.today(athlete)).thenReturn(new NutritionDay(TODAY, today,
                new NutritionDay.Targets(2600, 300, 166, 75, false, false)));
        when(nutrition.recentDays(athlete)).thenReturn(List.of(yesterday));
        return nutrition;
    }

    @Test
    @DisplayName("il riepilogo porta il mangiato di oggi e di ieri, con gli obiettivi, e la regola di non dire che mancano")
    void theSummaryCarriesTheFigures() {
        NutritionHistoryDay yesterday = NutritionHistoryDay.of(TODAY.minusDays(1), List.of(meal(900, "40"), meal(1300, "70")));
        GymCoachService coach = coach(eaten(List.of(meal(650, "38")), yesterday));

        coach.sessionSummary(athlete, "SESSION: Push Day");

        assertThat(sentFor("gym-summary"))
                .contains("SESSION: Push Day")
                .contains("EATING")
                .contains("- Today so far: 650 kcal, 38 g protein")
                .contains("- Daily targets: 2600 kcal, 166 g protein")
                .contains("- Yesterday: 2200 kcal, 110 g protein")
                .contains("never say you do not have their nutrition data");
    }

    @Test
    @DisplayName("un giorno senza niente scritto si dice, e non e' un giorno senza mangiare")
    void nothingLoggedIsSaid() {
        GymCoachService coach = coach(eaten(List.of(), NutritionHistoryDay.of(TODAY.minusDays(1), List.of())));

        coach.sessionSummary(athlete, "SESSION: Push Day");

        assertThat(sentFor("gym-summary"))
                .contains("- Today: nothing logged yet")
                .contains("- Yesterday: nothing logged")
                .contains("Nothing logged is not nothing eaten");
    }

    @Test
    @DisplayName("e il peso del monitor, con l'andamento e l'obiettivo: «senza il peso attuale non posso indicare i g/kg»")
    void theSummaryKnowsTheWeight() {
        // Luca, 02/11, sul riepilogo di una seduta: «ora dice che non sa il mio peso ma ho uno storico importante nel
        // monitor del peso». Il riepilogo aveva il cibo (29/10) e non il peso: il blocco è lo stesso della chat e della home.
        app.hybrx.dto.WeightTrend weight = new app.hybrx.dto.WeightTrend(TODAY.minusDays(1), new BigDecimal("81.4"),
                new BigDecimal("-0.3"), new BigDecimal("-1.2"), new BigDecimal("78"), 42);
        GymCoachService coach = coach(eaten(List.of(meal(650, "38")), NutritionHistoryDay.of(TODAY.minusDays(1), List.of())),
                weight);

        coach.sessionSummary(athlete, "SESSION: Push Day");

        assertThat(sentFor("gym-summary"))
                .contains("BODY WEIGHT")
                .contains(": 81.4 kg, from 42 reading(s) on file")
                .contains("over the last 30 days: -1.2 kg")
                .contains("their own target: 78 kg");
    }
}
