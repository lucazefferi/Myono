package app.hybrx.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import app.hybrx.dto.AthleteProfile;
import app.hybrx.dto.ParsedActivity;
import app.hybrx.dto.ParsedSample;
import app.hybrx.model.ImportJob;
import app.hybrx.service.ActivityService.WriteDisposition;
import app.hybrx.service.ActivityService.WriteResult;
import app.hybrx.service.fit.FitParser;

/**
 * Un file letto una seconda volta non scrive i suoi campioni una seconda volta.
 *
 * <p>Trovato il 24/09 portando potenza e cadenza sui grafici. L'importazione si chiude, e lo stato
 * del lavoro si scrive dopo, in un'altra transazione: se quella scrittura cade, il lavoro torna in
 * coda e il file si rilegge. L'allenamento c'è già e si riconosce (lo stesso file, lo stesso
 * {@code external_id}), ma i campioni si scrivevano di nuovo sopra ai primi: ogni secondo due
 * volte, nei grafici e nel tempo per zona. Un allenamento che si FONDE con un altro invece li
 * porta all'ingresso delle serie ({@link TelemetryIntake}): è il caso del file che arriva dopo
 * Strava, e i grafici vanno sull'allenamento che resta - se non ha già una serie sua, perché dal
 * 25/09 vince la prima arrivata.
 */
class AFitFileReadTwiceKeepsOneSetOfSamplesTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID WORKOUT = UUID.randomUUID();
    private static final Instant START = Instant.parse("2026-09-22T06:30:00Z");

    private ActivityService activities;
    private TelemetryIntake samples;
    private ApplicationEventPublisher events;
    private FitImportService importer;
    private final ImportJob job = new ImportJob(UUID.randomUUID(), ATHLETE, "corsa.fit", "u/corsa.fit", "sha");

    @BeforeEach
    void setUp() {
        var jobs = mock(app.hybrx.repository.ImportJobRepository.class);
        FitParser parser = mock(FitParser.class);
        List<ParsedSample> readings = List.of(
                new ParsedSample(START, 140, 3.0f, 333f, 250, 86, 120f, 0f),
                new ParsedSample(START.plusSeconds(1), 141, 3.0f, 333f, 255, 87, 120f, 3f));
        when(parser.parse(any())).thenReturn(new ParsedActivity(START, "RUNNING", 60, 60, 180.0,
                140, 141, 252, 255, 86, 0.0, 12, readings, List.of(), null));
        FitFileStorage storage = mock(FitFileStorage.class);
        when(storage.resolve(any())).thenReturn(Path.of("u/corsa.fit"));
        UserService users = mock(UserService.class);
        when(users.getProfile(ATHLETE)).thenReturn(mock(AthleteProfile.class));
        activities = mock(ActivityService.class);
        samples = mock(TelemetryIntake.class);
        when(samples.accept(any(), any(), any(), any(), any()))
                .thenReturn(new TelemetryIntake.Result(TelemetryIntake.Outcome.WRITTEN, 2));
        events = mock(ApplicationEventPublisher.class);
        importer = new FitImportService(parser, storage, activities, samples,
                mock(TrainingLoadCalculator.class), users, mock(ImportMetrics.class), events,
                mock(app.hybrx.repository.ActivityLapRepository.class), jobs);
        when(jobs.holdForImport(any(), any())).thenReturn(1L);
    }

    private void theWorkoutIs(WriteDisposition disposition) {
        when(activities.createWithResult(eq(ATHLETE), any(), any()))
                .thenReturn(new WriteResult(WORKOUT, disposition));
    }

    @Test
    @DisplayName("lo stesso file riletto: l'allenamento c'è già, e i campioni non si scrivono di nuovo")
    void aReplayWritesNoSamples() {
        theWorkoutIs(WriteDisposition.REPLAYED);

        assertThat(importer.importJob(job)).isEqualTo(WORKOUT);

        verify(samples, never()).accept(any(), any(), any(), any(), any());
        verify(events, never()).publishEvent(any());
    }

    @Test
    @DisplayName("un file che si fonde con l'allenamento di Strava porta lì i suoi campioni")
    void aMergedFileBringsItsSamples() {
        theWorkoutIs(WriteDisposition.MERGED);

        importer.importJob(job);

        verify(samples).accept(eq(ATHLETE), eq(WORKOUT), any(), any(), any());
    }

    @Test
    @DisplayName("e un file nuovo li scrive, come sempre")
    void aNewFileWritesItsSamples() {
        theWorkoutIs(WriteDisposition.CREATED);

        importer.importJob(job);

        verify(samples).accept(eq(ATHLETE), eq(WORKOUT), any(), any(), any());
    }
}
