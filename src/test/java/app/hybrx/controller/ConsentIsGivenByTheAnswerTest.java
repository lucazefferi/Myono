package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import app.hybrx.model.Role;
import app.hybrx.repository.HealthConsentRepository;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.HealthConsentService;
import app.hybrx.service.HealthSleepService;
import app.hybrx.service.HealthStepsService;
import app.hybrx.service.HealthWorkoutService;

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
 */
class ConsentIsGivenByTheAnswerTest {

    private static final UUID USER = UUID.randomUUID();

    private final HealthConsentRepository consents = mock(HealthConsentRepository.class);

    @Test
    @DisplayName("un sì solo registra tutti gli ambiti, nello stesso momento")
    void oneAnswerGrantsBoth() {
        var service = new HealthConsentService(consents, true);
        Instant when = Instant.parse("2026-09-21T09:30:00Z");

        service.grantAll(USER, when);

        verify(consents).grant(USER, HealthConsentRepository.STEPS, when);
        verify(consents).grant(USER, HealthConsentRepository.WORKOUTS, when);
        verify(consents).grant(USER, HealthConsentRepository.SLEEP, when);
    }

    @Test
    @DisplayName("con il pilota spento non si legge nemmeno lo stato, e non se ne concede nessuno")
    void theFlagIsReadInOnePlace() {
        var off = new HealthConsentService(consents, false);

        assertThat(off.state(USER)).isEqualTo(HealthConsentRepository.State.NONE);
        verifyNoInteractions(consents);
    }

    @Test
    @DisplayName("la carta torna a chiedere finché uno dei due ambiti manca")
    void aHalfConsentIsNotAConsent() {
        var both = new HealthConsentRepository.State(
                Set.of(HealthConsentRepository.STEPS, HealthConsentRepository.WORKOUTS,
                        HealthConsentRepository.SLEEP), Map.of());
        var half = new HealthConsentRepository.State(
                Set.of(HealthConsentRepository.WORKOUTS), Map.of());

        assertThat(both.complete()).isTrue();
        assertThat(half.complete())
                .as("cancellare i passi ne ritira il consenso: la prossima lettura torna a chiedere")
                .isFalse();
        assertThat(HealthConsentRepository.State.NONE.complete()).isFalse();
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
    @DisplayName("l'endpoint concede e non legge; con il pilota spento non esiste")
    void theEndpointOnlyRecords() throws Exception {
        var consent = mock(HealthConsentService.class);
        var steps = mock(HealthStepsService.class);
        var workouts = mock(HealthWorkoutService.class);
        var currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(USER, "a@b.c", "Athlete", Role.USER));

        MockMvcBuilders.standaloneSetup(new HealthSyncController(currentUser,
                        mock(CurrentAthlete.class), steps, workouts,
                        mock(HealthSleepService.class), consent,
                        mock(app.hybrx.service.PhoneImports.class), true))
                .build()
                .perform(post("/api/health/consent"))
                .andExpect(status().isNoContent());
        verify(consent).grantAll(eq(USER), any());
        verifyNoInteractions(steps, workouts);

        MockMvcBuilders.standaloneSetup(new HealthSyncController(currentUser,
                        mock(CurrentAthlete.class), steps, workouts,
                        mock(HealthSleepService.class), consent,
                        mock(app.hybrx.service.PhoneImports.class), false))
                .build()
                .perform(post("/api/health/consent"))
                .andExpect(status().isNotFound());
        // Sempre la sola concessione di prima: il 404 non ne ha aggiunta un'altra.
        verify(consent, times(1)).grantAll(eq(USER), any());
    }
}
