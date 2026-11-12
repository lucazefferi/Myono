package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;

import app.myono.dto.ImportJobView;
import app.myono.model.Activity;
import app.myono.model.ImportJob;
import app.myono.repository.ActivityRepository;
import app.myono.repository.ImportJobRepository;

/**
 * <b>La data dell'allenamento di un import si legge una volta per tutto l'elenco</b> (04/10, <i>«sotto la
 * card del file fit devi mettere oltre la data caricamento anche data allenamento»</i>). L'elenco ha fino a
 * trenta righe e, mentre un import e' in corso, si richiede ogni tre secondi: una lettura per riga sarebbero
 * trenta query ogni tre secondi per ogni pagina aperta. Una sola, con l'atleta dentro
 * ({@code findByUserIdAndIdIn}), e nessuna quando nessun import ha ancora un'attivita'.
 */
class TheImportListReadsItsWorkoutsOnceTest {

    private static final UUID ATHLETE = UUID.randomUUID();

    private final ImportJobRepository jobs = mock(ImportJobRepository.class);
    private final ActivityRepository activities = mock(ActivityRepository.class);
    private final ImportJobService service = new ImportJobService(jobs, activities);

    @Test
    @DisplayName("una query sola per gli allenamenti di tutte le righe, e ognuno sulla sua")
    void oneReadForEveryRow() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        Instant firstStart = Instant.parse("2026-09-22T16:30:00Z");
        Instant secondStart = Instant.parse("2026-09-20T06:05:00Z");
        when(jobs.findByUserIdOrderByCreatedAtDesc(eq(ATHLETE), any(Pageable.class))).thenReturn(List.of(
                completed("a.fit", first), running("b.fit"), completed("c.fit", second)));
        when(activities.findByUserIdAndIdIn(eq(ATHLETE), anyCollection()))
                .thenReturn(List.of(activity(second, secondStart), activity(first, firstStart)));

        List<ImportJobView> views = service.recentFor(ATHLETE);

        assertThat(views).extracting(ImportJobView::workoutAt).containsExactly(firstStart, null, secondStart);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<UUID>> ids = ArgumentCaptor.forClass(Collection.class);
        verify(activities, times(1)).findByUserIdAndIdIn(eq(ATHLETE), ids.capture());
        assertThat(ids.getValue()).containsExactlyInAnyOrder(first, second);
    }

    @Test
    @DisplayName("nessun import con l'attivita', nessuna query")
    void noWorkoutsNoRead() {
        when(jobs.findByUserIdOrderByCreatedAtDesc(eq(ATHLETE), any(Pageable.class)))
                .thenReturn(List.of(running("b.fit")));

        assertThat(service.recentFor(ATHLETE)).singleElement()
                .satisfies(view -> assertThat(view.workoutAt()).isNull());
        verify(activities, never()).findByUserIdAndIdIn(any(), anyCollection());
    }

    private static ImportJob running(String name) {
        ImportJob job = new ImportJob(UUID.randomUUID(), ATHLETE, name, "x/" + name, "sha-" + name);
        job.markRunning(UUID.randomUUID());
        return job;
    }

    private static ImportJob completed(String name, UUID activityId) {
        ImportJob job = running(name);
        job.markCompleted(activityId);
        return job;
    }

    /** Un'attivita' con solo quello che l'elenco legge: l'id e l'inizio. */
    private static Activity activity(UUID id, Instant start) {
        return new Activity(id, ATHLETE, start, "RUNNING");
    }
}
