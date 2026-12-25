package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.Person;
import app.myono.dto.WorkoutFires;
import app.myono.event.FlameGiven;
import app.myono.repository.WorkoutFireRepository;
import app.myono.service.WorkoutFireService.Tapped;
import app.myono.util.RateLimiter;
import org.springframework.context.ApplicationEventPublisher;

/**
 * Who may tap a flame (16/12, like Instagram): whoever may see the workout, not on themselves, within the hour's taps; a
 * second tap takes it back.
 */
class WorkoutFireServiceTest {

    private final WorkoutFireRepository repository = mock(WorkoutFireRepository.class);
    private final RateLimiter limits = mock(RateLimiter.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final WorkoutFireService service = new WorkoutFireService(repository, limits, events);
    private final UUID viewer = UUID.randomUUID();
    private final UUID run = UUID.randomUUID();

    private static Person person(boolean iFollow, boolean iBlocked) {
        return person(iFollow, iBlocked, false);
    }

    private static Person person(boolean iFollow, boolean iBlocked, boolean hidesWorkouts) {
        return new Person(UUID.randomUUID(), "0123456789ab", "Marco", iFollow, false, iBlocked, null, null, 0,
                hidesWorkouts);
    }

    @Test
    @DisplayName("chi non vede l'allenamento - bloccato, o nascosto a chi non segue - non tocca niente")
    void notWhoMayNotSeeIt() {
        assertThat(service.tap(viewer, person(true, true), run).tapped()).isEqualTo(Tapped.NOT_THERE);
        assertThat(service.tap(viewer, person(false, false, true), run).tapped()).isEqualTo(Tapped.NOT_THERE);
        verify(repository, never()).give(any(), any(), any());
    }

    @Test
    @DisplayName("come su Instagram, anche chi non segue mette un flame a un allenamento che vede")
    void aStrangerGivesOne() {
        Person marco = person(false, false);
        when(limits.tryConsumeFor(eq(viewer), any(), anyLong(), any(Duration.class))).thenReturn(true);
        when(repository.give(viewer, marco.id(), run)).thenReturn(true);

        assertThat(service.tap(viewer, marco, run).tapped()).isEqualTo(Tapped.DONE);
        verify(repository).give(viewer, marco.id(), run);
    }

    @Test
    @DisplayName("il primo tocco mette il flame e lo dice al proprietario, il secondo lo toglie senza dire niente")
    void giveThenTake() {
        Person marco = person(true, false);
        when(limits.tryConsumeFor(eq(viewer), any(), anyLong(), any(Duration.class))).thenReturn(true);
        when(repository.give(viewer, marco.id(), run)).thenReturn(true);

        assertThat(service.tap(viewer, marco, run).tapped()).isEqualTo(Tapped.DONE);
        verify(repository).give(viewer, marco.id(), run);
        verify(events).publishEvent(new FlameGiven(marco.id(), viewer, run));

        when(repository.take(viewer, marco.id(), run)).thenReturn(true);
        assertThat(service.tap(viewer, marco, run).tapped()).isEqualTo(Tapped.DONE);
        verify(events, times(1)).publishEvent(any(Object.class));
    }

    @Test
    @DisplayName("oltre i tocchi dell'ora non si scrive niente")
    void tooMany() {
        Person marco = person(true, false);
        when(limits.tryConsumeFor(eq(viewer), any(), anyLong(), any(Duration.class))).thenReturn(false);
        when(repository.isOf(marco.id(), run)).thenReturn(true);

        assertThat(service.tap(viewer, marco, run).tapped()).isEqualTo(Tapped.TOO_MANY);
        verify(repository, never()).give(any(), any(), any());
        verify(repository, never()).take(any(), any(), any());
        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    @DisplayName("oltre i tocchi dell'ora l'allenamento di un altro resta «non trovato», e i suoi flame non si leggono")
    void tooManyOnAStrangersWorkout() {
        Person marco = person(true, false);
        when(limits.tryConsumeFor(eq(viewer), any(), anyLong(), any(Duration.class))).thenReturn(false);

        assertThat(service.tap(viewer, marco, run)).isEqualTo(new WorkoutFireService.Tap(Tapped.NOT_THERE, WorkoutFires.NONE));
        verify(repository, never()).of(any(), any());
    }
}
