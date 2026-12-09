package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import app.myono.model.PhoneRead;
import app.myono.model.Role;
import app.myono.repository.HealthConsentRepository;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.HealthConsentService;
import app.myono.service.HealthSleepService;
import app.myono.service.HealthStepsService;
import app.myono.service.HealthWorkoutService;

/**
 * Il consenso lo dà la risposta, non l'arrivo dei dati.
 *
 * <p>Era scritto solo da un caricamento riuscito, e quindi mancava esattamente nel caso in cui
 * serve: l'atleta conferma, il telefono non restituisce niente per quell'ambito, e l'applicazione
 * ha letto i suoi dati sanitari sulla base di un accordo di cui non tiene traccia. L'articolo 7(1)
 * chiede di poterlo dimostrare, e questi sono dati dell'articolo 9.
 *
 * <p>Lo stesso buco si vedeva anche dall'altra parte: «ha acconsentito?» veniva risposto con «è mai
 * arrivato qualcosa?», quindi un telefono senza allenamenti si sentiva richiedere la conferma a
 * ogni visita — e la sincronizzazione all'apertura, che sulla home non ha nessuna conferma da
 * mostrare, non sarebbe mai partita.
 *
 * <p>Dal 25/10 la risposta è una per lettura, all'interruttore che la accende (Luca: <i>«Ogni interruttore deve chiedere
 * permesso solo di quello che riguarda se stesso»</i>), e la conferma unica di «Sincronizza» non c'è più.
 */
class ConsentIsGivenByTheAnswerTest {

    private static final UUID USER = UUID.randomUUID();

    private final HealthConsentRepository consents = mock(HealthConsentRepository.class);

    @Test
    @DisplayName("un sì concede e accende la sua lettura, e nient'altro")
    void oneAnswerGrantsItsOwnReading() {
        var service = new HealthConsentService(consents, true);
        Instant when = Instant.parse("2026-10-25T09:30:00Z");

        assertThat(service.grantFrom(USER, PhoneRead.SLEEP, when)).isTrue();

        verify(consents).grant(USER, HealthConsentRepository.SLEEP, when);
        verify(consents).switchTo(USER, PhoneRead.SLEEP, true, when);
        verifyNoMoreInteractions(consents);
    }

    @Test
    @DisplayName("il sì alle calorie vale anche per i passi, con cui viaggiano")
    void theCaloriesBringTheSteps() {
        var service = new HealthConsentService(consents, true);
        Instant when = Instant.parse("2026-10-25T09:30:00Z");

        service.grantFrom(USER, PhoneRead.ENERGY, when);

        verify(consents).grant(USER, HealthConsentRepository.ENERGY, when);
        verify(consents).grant(USER, HealthConsentRepository.STEPS, when);
        verify(consents).switchTo(USER, PhoneRead.ENERGY, true, when);
        verify(consents).switchTo(USER, PhoneRead.STEPS, true, when);
        verifyNoMoreInteractions(consents);
    }

    @Test
    @DisplayName("con il pilota spento non si legge nemmeno lo stato, e non se ne concede nessuno")
    void theFlagIsReadInOnePlace() {
        var off = new HealthConsentService(consents, false);

        assertThat(off.state(USER)).isEqualTo(HealthConsentRepository.State.NONE);
        verifyNoInteractions(consents);
    }

    @Test
    @DisplayName("basta una lettura concessa perché ci sia qualcosa da leggere")
    void oneReadingIsEnough() {
        var one = new HealthConsentRepository.State(Set.of(HealthConsentRepository.WORKOUTS), Map.of());

        assertThat(one.any()).as("un consenso per lettura: si legge quello che c'è").isTrue();
        assertThat(HealthConsentRepository.State.NONE.any()).isFalse();
    }

    @Test
    @DisplayName("la riga dice l'ultima delle due letture, e «mai» quando non ce n'è nessuna")
    void theRowSpeaksForThePair() {
        Instant older = Instant.parse("2026-09-20T07:00:00Z");
        Instant newer = Instant.parse("2026-09-21T19:40:00Z");
        var state = new HealthConsentRepository.State(
                Set.of(HealthConsentRepository.STEPS, HealthConsentRepository.WORKOUTS),
                Map.of(HealthConsentRepository.STEPS, older,
                        HealthConsentRepository.WORKOUTS, newer));

        assertThat(state.lastRead()).isEqualTo(newer);
        assertThat(state.lastReadMillis()).isEqualTo(newer.toEpochMilli());
        assertThat(HealthConsentRepository.State.NONE.lastRead()).isNull();
        assertThat(HealthConsentRepository.State.NONE.lastReadMillis())
                .as("null e non zero: l'attributo non viene scritto e lo script legge «mai»")
                .isNull();
    }

    @Test
    @DisplayName("la conferma unica non c'è più, e senza letture concesse il contesto risponde CONSENT")
    void theSyncAsksNothing() throws Exception {
        var consent = mock(HealthConsentService.class);
        var steps = mock(HealthStepsService.class);
        var workouts = mock(HealthWorkoutService.class);
        var currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(USER, "a@b.c", "Athlete", Role.USER));

        when(consent.readable(USER)).thenReturn(List.of());
        var mvc = MockMvcBuilders.standaloneSetup(new HealthSyncController(currentUser,
                        mock(CurrentAthlete.class), steps, workouts,
                        mock(HealthSleepService.class), consent, true, org.mockito.Mockito.mock(app.myono.service.DashboardService.class),
                        new app.myono.service.AthleteTouches(), org.mockito.Mockito.mock(app.myono.service.HealthSeriesService.class),
                        mock(app.myono.service.HealthHeartService.class)))
                .build();

        mvc.perform(post("/api/health/consent")).andExpect(status().isNotFound());
        mvc.perform(post("/api/health/context")).andExpect(status().isConflict());
        verify(consent).readable(USER);
        verifyNoMoreInteractions(consent);
        verifyNoInteractions(steps, workouts);
    }
}
