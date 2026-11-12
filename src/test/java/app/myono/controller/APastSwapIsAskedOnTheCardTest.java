package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;

import app.myono.dto.PastSwapOffer;
import app.myono.dto.WorkoutSessionView;
import app.myono.model.WorkoutExerciseLog.SetFigures;
import app.myono.service.WorkoutSessionService;

/**
 * La sostituzione dell'ultima volta sulla carta (Luca, 19/10): un bottone per ogni esercizio fatto al posto di questo, con
 * il giorno e il carico di allora, e «No»; ripreso uno, «per sempre nella scheda?». E l'indirizzo che risponde: la chiave
 * arriva al servizio così com'è, e «per sempre» chiude la domanda solo se la scheda l'ha presa.
 */
class APastSwapIsAskedOnTheCardTest {

    @BeforeEach
    void italian() {
        LocaleContextHolder.setLocale(Locale.ITALIAN);
    }

    @AfterEach
    void forget() {
        LocaleContextHolder.resetLocaleContext();
    }

    private static PastSwapOffer.Option option(String name, String day, String... kg) {
        return new PastSwapOffer.Option("name:" + name.toLowerCase(Locale.ROOT), name, null, LocalDate.parse(day),
                java.util.Arrays.stream(kg).map(w -> new SetFigures("10", new BigDecimal(w), (short) 60)).toList());
    }

    @Test
    @DisplayName("la carta chiede con un bottone per esercizio, il giorno, le serie e il carico di allora, e «No»")
    void theCardAsks() {
        WorkoutSessionView workout = TrackerPages.inCorso();
        UUID first = workout.exercises().get(0).id();
        TrackerPages pages = new TrackerPages().with(workout);
        when(pages.sessions.pastSwaps(TrackerPages.ATHLETE, workout.id())).thenReturn(Map.of(first, new PastSwapOffer(
                "Squat con bilanciere", List.of(option("Hack squat", "2026-10-12", "60", "70"),
                        option("Pressa", "2026-10-05", "120")), null)));

        String page = pages.open(workout.id()).page();
        String ask = page.substring(page.indexOf("class=\"coach-raise-ask past-swap\""));
        ask = ask.substring(0, ask.indexOf("</div>\n        </div>"));

        assertThat(ask).contains("al posto di «Squat con bilanciere» hai fatto questi esercizi")
                .contains("Sì, con Hack squat").contains("Ultima volta il 12/10 · 2 serie · 70 kg")
                .contains("Sì, con Pressa").contains("Ultima volta il 05/10 · 1 serie · 120 kg")
                .contains("No, faccio Squat con bilanciere")
                .contains("name=\"key\" value=\"name:hack squat\"")
                .contains("hx-post=\"/sessions/" + workout.id() + "/exercises/" + first + "/past-swap\"");
        assertThat(page.split("class=\"coach-raise-ask past-swap\"", -1)).as("una carta sola chiede").hasSize(2);
    }

    @Test
    @DisplayName("ripreso, la carta chiede «per sempre nella scheda?» con «Sì, nella scheda» e «Solo oggi»")
    void thenItAsksForGood() {
        WorkoutSessionView workout = TrackerPages.inCorso();
        UUID first = workout.exercises().get(0).id();
        TrackerPages pages = new TrackerPages().with(workout);
        when(pages.sessions.pastSwaps(TrackerPages.ATHLETE, workout.id())).thenReturn(Map.of(first,
                new PastSwapOffer("Squat con bilanciere", List.of(), "Hack squat")));

        String page = pages.open(workout.id()).page();

        assertThat(page).contains("Metto «Hack squat» nella scheda al posto di «Squat con bilanciere», per sempre?")
                .contains("Sì, nella scheda").contains("Solo oggi")
                .contains("name=\"answer\" value=\"forever\"").contains("name=\"answer\" value=\"today\"");
    }

    @Test
    @DisplayName("«per sempre»: prima la scheda, e la domanda si chiude solo se la scheda l'ha presa")
    void foreverChangesTheScheduleFirst() {
        WorkoutSessionView workout = TrackerPages.inCorso();
        UUID first = workout.exercises().get(0).id();
        UUID planId = UUID.randomUUID();
        UUID voice = UUID.randomUUID();
        TrackerPages pages = new TrackerPages().with(workout);
        when(pages.sessions.pastSwapForGood(TrackerPages.ATHLETE, workout.id(), first)).thenReturn(Optional.of(
                new WorkoutSessionService.ForGood(planId, voice, "Hack squat", null)));

        when(pages.plans.replaceForGood(any(), any(), any(), anyString(), any(), anyString())).thenReturn(false);
        pages.pastSwap(workout.id(), first, "forever", null);
        verify(pages.sessions, never()).keptInThePlan(any(), any(), any());

        when(pages.plans.replaceForGood(TrackerPages.ATHLETE, planId, voice, "Hack squat", null, "it")).thenReturn(true);
        TrackerPages.Answer answer = pages.pastSwap(workout.id(), first, "forever", null);
        verify(pages.sessions).keptInThePlan(TrackerPages.ATHLETE, workout.id(), first);
        assertThat(answer.view()).as("torna la carta").contains("exercise");

        pages.pastSwap(workout.id(), first, "take", "name:hack squat");
        verify(pages.sessions).takePastSwap(TrackerPages.ATHLETE, workout.id(), first, "name:hack squat");
        pages.pastSwap(workout.id(), first, "no", null);
        verify(pages.sessions).declinePastSwap(TrackerPages.ATHLETE, workout.id(), first);
        pages.pastSwap(workout.id(), first, "today", null);
        verify(pages.sessions).keepPastSwapToday(TrackerPages.ATHLETE, workout.id(), first);
    }
}
