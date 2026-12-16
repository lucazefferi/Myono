package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import app.myono.dto.RaceResultForm;
import app.myono.event.RunTestRecorded;
import app.myono.model.AthleteEvent;
import app.myono.model.EventKind;
import app.myono.model.SportType;
import app.myono.repository.AthleteEventRepository;
import app.myono.repository.AthleteResultRepository;

/** 16/12, Luca: «da lì rileva il tempo sui 5k». The recorded test's time is the result of the day's running test. */
class RunTestResultsTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final LocalDate DAY = LocalDate.of(2026, 12, 16);
    private static final Instant RAN = Instant.parse("2026-12-16T17:30:00Z");

    private final AthleteEventRepository events = mock(AthleteEventRepository.class);
    private final AthleteResultRepository results = mock(AthleteResultRepository.class);
    private final AthleteResultService writer = mock(AthleteResultService.class);
    private final AthleteClock clock = mock(AthleteClock.class);
    private final RunTestResults tests = new RunTestResults(events, results, writer, clock);

    private AthleteEvent test(SportType sport) {
        AthleteEvent event = mock(AthleteEvent.class);
        UUID id = UUID.randomUUID();
        when(event.getId()).thenReturn(id);
        when(event.getKind()).thenReturn(EventKind.TEST);
        when(event.getSport()).thenReturn(sport);
        when(event.getEventOn()).thenReturn(DAY);
        return event;
    }

    @Test
    @DisplayName("il tempo della registrazione è il risultato del test di corsa del giorno, con i suoi km")
    void theTimeIsTheResult() {
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        AthleteEvent run = test(SportType.RUNNING);
        when(events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(ATHLETE, DAY, DAY)).thenReturn(List.of(run));
        when(results.findByEventIdAndUserId(run.getId(), ATHLETE)).thenReturn(Optional.empty());

        UUID id = run.getId();
        tests.onRecorded(new RunTestRecorded(ATHLETE, RAN, 1325, 5000));

        ArgumentCaptor<RaceResultForm> typed = ArgumentCaptor.forClass(RaceResultForm.class);
        verify(writer).record(eq(ATHLETE), eq(id), typed.capture());
        assertThat(typed.getValue().durationSeconds()).isEqualTo(1325);
        assertThat(typed.getValue().distanceMetres()).isEqualByComparingTo("5000");
    }

    @Test
    @DisplayName("un risultato già scritto è dell'atleta, e un test di un altro sport non è questo")
    void aWrittenResultStays() {
        when(clock.zoneOf(ATHLETE)).thenReturn(ZoneId.of("Europe/Rome"));
        AthleteEvent run = test(SportType.RUNNING);
        AthleteEvent swim = test(SportType.SWIMMING);
        when(events.findByUserIdAndEventOnBetweenOrderByEventOnAsc(ATHLETE, DAY, DAY)).thenReturn(List.of(swim, run));
        when(results.findByEventIdAndUserId(run.getId(), ATHLETE))
                .thenReturn(Optional.of(mock(app.myono.model.AthleteResult.class)));

        tests.onRecorded(new RunTestRecorded(ATHLETE, RAN, 1325, 5000));

        verify(writer, never()).record(any(), any(), any(RaceResultForm.class));
    }
}
