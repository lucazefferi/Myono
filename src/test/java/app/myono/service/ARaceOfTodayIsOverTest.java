package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.ActivitySummary;
import app.myono.dto.AthleteEventView;
import app.myono.dto.ResultView;
import app.myono.model.EventKind;
import app.myono.model.SportType;
import app.myono.repository.ActivityQueryRepository;
import app.myono.repository.AthleteEventRepository;

/**
 * <b>Quando una gara di oggi è finita, senza chiedere l'ora</b> (29/12: <i>«togli orario e durata […] non li dobbiamo considerare
 * più»</i>). È finita quando arriva la sua corsa o quando il risultato è scritto; se no quando finisce il giorno. Prima lo diceva
 * l'ora di partenza più la durata, e la sera della gara la carta la toglieva dalle prossime grazie a quelle.
 */
class ARaceOfTodayIsOverTest {

    private static final ZoneId ROME = ZoneId.of("Europe/Rome");
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 11);
    private static final UUID ATHLETE = UUID.randomUUID();

    private final ActivityQueryRepository activities = mock(ActivityQueryRepository.class);
    private final AthleteResultService results = mock(AthleteResultService.class);
    private final AthleteEventRepository events = mock(AthleteEventRepository.class);
    private final AthleteClock clock = mock(AthleteClock.class);

    private static AthleteEventView event(EventKind kind, SportType sport, int daysAway) {
        return new AthleteEventView(UUID.randomUUID(), TODAY.plusDays(daysAway), kind, "Data", null, sport, daysAway, null, false);
    }

    private static ActivitySummary workout(String sport, int daysAway) {
        return new ActivitySummary(UUID.randomUUID(), LocalDateTime.of(TODAY.plusDays(daysAway), java.time.LocalTime.of(9, 0))
                .atZone(ROME).toInstant(), sport, null, 3000, 10_000.0, 300.0, 160, null, null, 84, null, null, "WATCH", null, null,
                null, null);
    }

    @Test
    @DisplayName("oggi è finita la gara di cui è arrivata la corsa, e quella con il risultato scritto; un'altra resta fra le prossime")
    void overByItsRunOrItsResult() {
        when(clock.zoneOf(ATHLETE)).thenReturn(ROME);
        AthleteEventView run = event(EventKind.RACE, SportType.RUNNING, 0);
        AthleteEventView gym = event(EventKind.TEST, SportType.STRENGTH, 0);
        AthleteEventView written = event(EventKind.RACE, SportType.HYROX, 0);
        AthleteEventView surgery = event(EventKind.SURGERY, null, 0);
        AthleteEventView tomorrow = event(EventKind.RACE, SportType.RUNNING, 1);
        when(activities.findOnDays(eq(ATHLETE), anyList(), eq(ROME), anyInt())).thenReturn(List.of(workout("RUNNING", 0)));
        when(results.byEvent(eq(ATHLETE), anyList())).thenReturn(Map.of(written.id(), mock(ResultView.class)));
        // HYROX can be recorded as a run: its result alone must be enough.
        AthleteEventService service = new AthleteEventService(events, clock, mock(DashboardService.class), results,
                new RaceRuns(activities, events, clock));

        Set<UUID> over = service.overToday(ATHLETE, List.of(run, gym, surgery, tomorrow));
        assertThat(over).as("la corsa arrivata chiude la gara di corsa, non il test di forza").contains(run.id())
                .doesNotContain(gym.id(), surgery.id(), tomorrow.id());

        when(activities.findOnDays(eq(ATHLETE), anyList(), eq(ROME), anyInt())).thenReturn(List.of());
        assertThat(service.overToday(ATHLETE, List.of(run, written))).as("il risultato scritto, anche senza una corsa")
                .containsExactly(written.id());
    }

    @Test
    @DisplayName("senza una gara oggi non si legge niente")
    void withoutARaceTodayNothingIsRead() {
        AthleteEventService service = new AthleteEventService(events, clock, mock(DashboardService.class), results,
                new RaceRuns(activities, events, clock));

        assertThat(service.overToday(ATHLETE, List.of(event(EventKind.RACE, SportType.RUNNING, 3),
                event(EventKind.SURGERY, null, 0)))).isEmpty();
        verifyNoInteractions(activities, results);
    }
}
