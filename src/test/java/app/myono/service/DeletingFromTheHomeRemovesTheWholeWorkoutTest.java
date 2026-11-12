package app.myono.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.myono.model.Activity;
import app.myono.model.SportType;
import app.myono.model.WorkoutSession;
import app.myono.repository.ActivityRepository;
import app.myono.repository.ActivitySourceRepository;
import app.myono.repository.WorkoutSessionRepository;
import app.myono.util.IdGenerator;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

/**
 * Cancellare un allenamento dalla home lo toglie anche dallo storico.
 *
 * <p><b>Riferito così:</b> <i>«gli allenamenti cancellati dalla home continuano a rimanere in
 * storico»</i>, con la fotografia di tre sedute «Spinta» ancora in elenco.
 *
 * <p><b>Perché succedeva.</b> Una seduta di palestra sta in due tabelle di proposito: in
 * {@code workout_sessions} con esercizi, serie e note, e in {@code activities} con una riga
 * compagna, perché il volume settimanale, il carico e il calendario leggono quella e non saprebbero
 * altrimenti che un'ora di bilanciere è stata fatta. Le due porte per cancellarla però non erano
 * simmetriche: dallo storico si passa da {@link WorkoutSessionService#delete}, che toglie la seduta
 * <i>e</i> dimentica la compagna; dalla home si passa da {@link ActivityService#delete}, che
 * toglieva la sola compagna — e la seduta restava.
 *
 * <p>Il difetto non si vedeva sulla home, perché lì la riga spariva davvero.
 */
class DeletingFromTheHomeRemovesTheWholeWorkoutTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID ACTIVITY = UUID.randomUUID();
    private static final UUID SESSION = UUID.randomUUID();

    private ActivityRepository activities;
    private ActivitySourceRepository sources;
    private WorkoutSessionRepository sessions;
    private ActivityService service;

    @BeforeEach
    void setUp() {
        activities = mock(ActivityRepository.class);
        sources = mock(ActivitySourceRepository.class);
        sessions = mock(WorkoutSessionRepository.class);
        service = new ActivityService(activities, sources,
                mock(IdGenerator.class), mock(DuplicateWorkoutMerge.class),
                mock(ApplicationEventPublisher.class), sessions, new TrainingLoadCalculator(), null,
                mock(app.myono.repository.ActivityLapRepository.class));
    }

    /**
     * An activity, and the session the database says is behind it. Which rows have one - an in-app
     * row, a watch's workout a session was merged into, never a provider's id that looks like a
     * session's - is the query's to decide, and {@code AWorkoutTheWatchSawFirstIsOneWorkoutIT}
     * proves it on PostgreSQL; here, what the service does with the answer.
     */
    private void activityWithSession(Optional<UUID> behind) {
        Activity activity = new Activity(ACTIVITY, ATHLETE,
                Instant.parse("2026-09-22T19:09:00Z"), SportType.STRENGTH.id());
        when(activities.findByIdAndUserId(ACTIVITY, ATHLETE)).thenReturn(Optional.of(activity));
        when(sources.sessionBehind(ATHLETE, ACTIVITY)).thenReturn(behind);
    }

    @Test
    @DisplayName("la riga compagna di una seduta si porta via la seduta")
    void deletingTheCompanionTakesTheSessionWithIt() {
        activityWithSession(Optional.of(SESSION));
        WorkoutSession session = mock(WorkoutSession.class);
        when(sessions.findByIdAndUserId(SESSION, ATHLETE)).thenReturn(Optional.of(session));

        service.delete(ACTIVITY, ATHLETE);

        verify(sessions).delete(session);
        verify(activities).deleteByIdAndUserId(ACTIVITY, ATHLETE);
    }

    @Test
    @DisplayName("un allenamento senza seduta dietro non fa cercare nessuna seduta")
    void anImportedWorkoutTouchesNoSession() {
        activityWithSession(Optional.empty());

        service.delete(ACTIVITY, ATHLETE);

        verify(sessions, never()).findByIdAndUserId(any(), any());
        verify(activities).deleteByIdAndUserId(ACTIVITY, ATHLETE);
    }

    @Test
    @DisplayName("una compagna la cui seduta non c'e' piu' si cancella lo stesso")
    void aCompanionWhoseSessionIsGoneStillGoes() {
        activityWithSession(Optional.of(SESSION));
        when(sessions.findByIdAndUserId(SESSION, ATHLETE)).thenReturn(Optional.empty());

        service.delete(ACTIVITY, ATHLETE);

        verify(activities).deleteByIdAndUserId(ACTIVITY, ATHLETE);
    }
}
