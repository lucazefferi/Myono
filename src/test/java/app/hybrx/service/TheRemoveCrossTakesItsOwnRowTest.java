package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.hybrx.dto.TrainingPlanView;
import app.hybrx.model.SportType;
import app.hybrx.service.SchedulePlanService.Entry;

/**
 * <b>La X di una scheda nella settimana toglie quella scheda</b> (DA-FARE §37 L2, verifica del 09/10). La pagina mostra le
 * schede nell'ordine dei giorni e i campi nascosti partono in quell'ordine; il numero della X era invece la posizione
 * nell'ordine in cui erano state aggiunte, e con un sabato aggiunto prima di un lunedi' la X del lunedi' toglieva il
 * sabato.
 */
class TheRemoveCrossTakesItsOwnRowTest {

    @Test
    @DisplayName("il numero di ogni riga e' la sua posizione nell'ordine dei giorni, quello in cui partono i campi")
    void theNumberIsThePositionShown() {
        UUID athlete = UUID.randomUUID();
        TrainingPlanView legs = new TrainingPlanView(UUID.randomUUID(), "Gambe", null, List.of(), 0);
        TrainingPlanView run = new TrainingPlanView(UUID.randomUUID(), "Lungo", null, List.of(), 0,
                SportType.RUNNING, List.of());
        TrainingPlanService library = mock(TrainingPlanService.class);
        when(library.library(athlete)).thenReturn(List.of(legs, run));
        AthleteEventService events = mock(AthleteEventService.class);
        when(events.between(any(), any(), any())).thenReturn(List.of());
        AthleteClock clock = mock(AthleteClock.class);
        when(clock.now(athlete)).thenReturn(new app.hybrx.dto.AthleteNow(ZoneId.of("Europe/Rome"),
                LocalDate.of(2026, 10, 9), LocalTime.NOON));
        SchedulePlanService service = new SchedulePlanService(null, null, null, null, library, events, null, null,
                clock, null);

        var composer = service.composer(athlete, List.of(new Entry(DayOfWeek.SATURDAY, run.id()),
                new Entry(DayOfWeek.MONDAY, legs.id())), 8, false, null, Locale.ITALIAN);

        assertThat(composer.entries()).extracting(SchedulePlanComposer -> SchedulePlanComposer.schedule().name())
                .containsExactly("Gambe", "Lungo");
        assertThat(composer.entries()).extracting(app.hybrx.dto.SchedulePlanComposer.Entry::index)
                .containsExactly(0, 1);
    }
}
