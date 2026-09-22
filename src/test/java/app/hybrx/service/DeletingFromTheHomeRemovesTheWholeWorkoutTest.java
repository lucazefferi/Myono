package app.hybrx.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.hybrx.model.Activity;
import app.hybrx.model.SportType;
import app.hybrx.model.WorkoutSession;
import app.hybrx.repository.ActivityRepository;
import app.hybrx.repository.ActivitySourceRepository;
import app.hybrx.repository.WorkoutSessionRepository;
import app.hybrx.util.IdGenerator;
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
    private WorkoutSessionRepository sessions;
    private ActivityService service;

    @BeforeEach
    void setUp() {
        activities = mock(ActivityRepository.class);
        sessions = mock(WorkoutSessionRepository.class);
        service = new ActivityService(activities, mock(ActivitySourceRepository.class),
                mock(IdGenerator.class), mock(DuplicateWorkoutMerge.class),
                mock(ApplicationEventPublisher.class), sessions);
    }

    private Activity companion(String source, String externalId) {
        Activity activity = new Activity(ACTIVITY, ATHLETE,
                Instant.parse("2026-09-22T19:09:00Z"), SportType.STRENGTH.id());
        activity.setSource(source);
        activity.setExternalId(externalId);
        when(activities.findByIdAndUserId(ACTIVITY, ATHLETE)).thenReturn(Optional.of(activity));
        return activity;
    }

    @Test
    @DisplayName("la riga compagna di una seduta si porta via la seduta")
    void deletingTheCompanionTakesTheSessionWithIt() {
        companion(Activity.SOURCE_IN_APP, SESSION.toString());
        WorkoutSession session = mock(WorkoutSession.class);
        when(sessions.findByIdAndUserId(SESSION, ATHLETE)).thenReturn(Optional.of(session));

        service.delete(ACTIVITY, ATHLETE);

        verify(sessions).delete(session);
        verify(activities).deleteByIdAndUserId(ACTIVITY, ATHLETE);
    }

    @Test
    @DisplayName("un allenamento importato non fa cercare nessuna seduta")
    void animportedWorkoutTouchesNoSession() {
        // external_id porta anche gli id dei provider - "en-3" di Strava - e leggerlo come un id di
        // seduta senza guardare la sorgente farebbe esplodere la cancellazione di un'importazione.
        companion("STRAVA", "en-3");

        service.delete(ACTIVITY, ATHLETE);

        verify(sessions, never()).findByIdAndUserId(any(), any());
        verify(activities).deleteByIdAndUserId(ACTIVITY, ATHLETE);
    }

    @Test
    @DisplayName("e nemmeno se il suo id somiglia a quello di una seduta")
    void aProviderIdThatLooksLikeASessionIdIsStillNotOne() {
        // Il guardiano vero e' la SORGENTE, non la forma dell'id: un provider che identificasse i
        // suoi allenamenti con degli UUID manderebbe a cancellare una seduta che non e' sua.
        companion("STRAVA", SESSION.toString());

        service.delete(ACTIVITY, ATHLETE);

        verify(sessions, never()).findByIdAndUserId(any(), any());
    }

    @Test
    @DisplayName("una compagna la cui seduta non c'e' piu' si cancella lo stesso")
    void aCompanionWhoseSessionIsGoneStillGoes() {
        companion(Activity.SOURCE_IN_APP, SESSION.toString());
        when(sessions.findByIdAndUserId(SESSION, ATHLETE)).thenReturn(Optional.empty());

        service.delete(ACTIVITY, ATHLETE);

        verify(activities).deleteByIdAndUserId(ACTIVITY, ATHLETE);
    }
}
