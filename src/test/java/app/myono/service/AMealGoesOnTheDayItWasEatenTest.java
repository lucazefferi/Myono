package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.dto.MealEstimate;
import app.myono.dto.MealLogged;
import app.myono.model.NutritionEntry;
import app.myono.repository.NutritionEntryRepository;
import app.myono.repository.NutritionItemRepository;
import app.myono.repository.UserGoalRepository;
import app.myono.util.IdGenerator;

/**
 * Un pasto va sul giorno in cui e' stato mangiato, fino a tre giorni indietro (14/11).
 *
 * <p><b>Prima.</b> Il pasto finiva sempre nel giorno in cui lo si scriveva. Un tester: <i>«non riesco a inserire
 * l'allenamento nella giornata precedente [...] Stessa cosa con l'alimentazione»</i>; Luca, sui mock: <i>«Non può aver
 * senso registrare un pasto anche quello per fino a 3 giorni passati»</i>. Il modulo manda la scelta e il giorno, il
 * server li verifica nel giorno di alimentazione dell'atleta, e il pasto si scrive e si conta su quel giorno.
 */
class AMealGoesOnTheDayItWasEatenTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    /** Il giorno di alimentazione di adesso, fisso: niente orologio vero accanto a una data scritta. */
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 14);

    @Test
    @DisplayName("chiuso e' oggi, Ieri e' ieri, il calendario da tre giorni fa a oggi; fuori, o una scelta che il modulo non manda, e' rifiutato")
    void theDayIsReadAndChecked() {
        assertThat(NutritionService.dayOfMeal(TODAY, null, null)).as("la scelta chiusa non parte").isEqualTo(TODAY);
        assertThat(NutritionService.dayOfMeal(TODAY, "today", "")).isEqualTo(TODAY);
        assertThat(NutritionService.dayOfMeal(TODAY, "yesterday", "")).isEqualTo(TODAY.minusDays(1));
        assertThat(NutritionService.dayOfMeal(TODAY, "date", "2026-11-11")).as("tre giorni fa").isEqualTo(TODAY.minusDays(3));
        assertThat(NutritionService.dayOfMeal(TODAY, "date", " 2026-11-12 ")).isEqualTo(TODAY.minusDays(2));
        assertThat(NutritionService.dayOfMeal(TODAY, "today", "2026-11-13"))
                .as("senza script il giorno scritto nel calendario vince sulla pastiglia rimasta su Oggi")
                .isEqualTo(TODAY.minusDays(1));

        assertThat(NutritionService.dayOfMeal(TODAY, "date", "2026-11-10")).as("quattro giorni fa").isNull();
        assertThat(NutritionService.dayOfMeal(TODAY, "date", "2026-11-15")).as("domani").isNull();
        assertThat(NutritionService.dayOfMeal(TODAY, "date", "")).as("«Scegli la data» senza la data").isNull();
        assertThat(NutritionService.dayOfMeal(TODAY, "date", "13/11/2026")).as("una data che non si legge").isNull();
        assertThat(NutritionService.dayOfMeal(TODAY, "lastweek", null)).as("una scelta che il modulo non ha").isNull();
    }

    @Test
    @DisplayName("oggi e' il giorno di alimentazione dell'atleta, letto dal suo orologio")
    void todayIsTheAthletesDayOfEating() {
        Fixture f = new Fixture();
        when(f.clock.dayOfEating(ATHLETE)).thenReturn(TODAY);

        assertThat(f.service.dayOfMeal(ATHLETE, "yesterday", null)).isEqualTo(TODAY.minusDays(1));
    }

    @Test
    @DisplayName("il pasto si scrive sul giorno detto, e il tetto conta quel giorno")
    void theMealIsWrittenOnTheDaySaid() {
        Fixture f = new Fixture();
        LocalDate twoDaysAgo = TODAY.minusDays(2);
        when(f.entries.countByUserIdAndLoggedOn(ATHLETE, twoDaysAgo)).thenReturn(0L);
        when(f.estimates.estimate(any(), any(), anyList())).thenReturn(new MealEstimate("Pasta al pomodoro", 520,
                new BigDecimal("80"), new BigDecimal("15"), new BigDecimal("12"), null, List.of()));
        when(f.ids.newId()).thenReturn(UUID.randomUUID());

        MealLogged logged = f.service.log(ATHLETE, "pasta al pomodoro", List.of(), twoDaysAgo);

        assertThat(logged.errorKey()).isNull();
        ArgumentCaptor<NutritionEntry> saved = ArgumentCaptor.forClass(NutritionEntry.class);
        verify(f.entries).save(saved.capture());
        assertThat(saved.getValue().getLoggedOn()).isEqualTo(twoDaysAgo);
        verify(f.entries).countByUserIdAndLoggedOn(ATHLETE, twoDaysAgo);
        verify(f.clock, never()).dayOfEating(ATHLETE);
    }

    @Test
    @DisplayName("il parere del cibo guarda i pasti scritti per oggi e per ieri, i due giorni che legge")
    void theAdviceLooksAtTodayAndYesterday() {
        Fixture f = new Fixture();
        Instant lateDinner = Instant.parse("2026-11-14T09:30:00Z");
        when(f.entries.lastLoggedBetween(ATHLETE, TODAY.minusDays(1), TODAY)).thenReturn(lateDinner);

        assertThat(f.service.lastMealAt(ATHLETE, TODAY)).isEqualTo(lateDinner);
    }

    private static final class Fixture {
        final NutritionEntryRepository entries = mock(NutritionEntryRepository.class);
        final MealEstimateService estimates = mock(MealEstimateService.class);
        final AthleteClock clock = mock(AthleteClock.class);
        final IdGenerator ids = mock(IdGenerator.class);
        final NutritionService service = new NutritionService(entries, estimates, mock(NutritionTargets.class),
                mock(UserService.class), clock, ids, mock(UserGoalRepository.class), mock(NutritionItemRepository.class));
    }
}
