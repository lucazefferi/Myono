package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.dto.Person;
import app.myono.repository.WorkoutFireRepository;
import app.myono.service.WorkoutFireService.Tapped;
import app.myono.util.RateLimiter;

/** Who may tap a flame (14/12): a follower, not on themselves, within the hour's taps; a second tap takes it back. */
class WorkoutFireServiceTest {

    private final WorkoutFireRepository repository = mock(WorkoutFireRepository.class);
    private final RateLimiter limits = mock(RateLimiter.class);
    private final WorkoutFireService service = new WorkoutFireService(repository, limits);
    private final UUID viewer = UUID.randomUUID();
    private final UUID run = UUID.randomUUID();

    private static Person person(boolean iFollow, boolean iBlocked) {
        return new Person(UUID.randomUUID(), "0123456789ab", "Marco", iFollow, false, iBlocked, null, null, 0);
    }

    @Test
    @DisplayName("chi non segue, o ha bloccato, non tocca niente")
    void notAFollower() {
        assertThat(service.tap(viewer, person(false, false), run).tapped()).isEqualTo(Tapped.NOT_THERE);
        assertThat(service.tap(viewer, person(true, true), run).tapped()).isEqualTo(Tapped.NOT_THERE);
        verify(repository, never()).give(any(), any(), any());
    }

    @Test
    @DisplayName("il primo tocco mette la fiammella, il secondo la toglie")
    void giveThenTake() {
        Person marco = person(true, false);
        when(limits.tryConsumeFor(eq(viewer), any(), anyLong(), any(Duration.class))).thenReturn(true);
        when(repository.give(viewer, marco.id(), run)).thenReturn(true);

        assertThat(service.tap(viewer, marco, run).tapped()).isEqualTo(Tapped.DONE);
        verify(repository).give(viewer, marco.id(), run);

        when(repository.take(viewer, marco.id(), run)).thenReturn(true);
        assertThat(service.tap(viewer, marco, run).tapped()).isEqualTo(Tapped.DONE);
    }

    @Test
    @DisplayName("oltre i tocchi dell'ora non si scrive niente")
    void tooMany() {
        Person marco = person(true, false);
        when(limits.tryConsumeFor(eq(viewer), any(), anyLong(), any(Duration.class))).thenReturn(false);

        assertThat(service.tap(viewer, marco, run).tapped()).isEqualTo(Tapped.TOO_MANY);
        verify(repository, never()).give(any(), any(), any());
        verify(repository, never()).take(any(), any(), any());
    }
}
