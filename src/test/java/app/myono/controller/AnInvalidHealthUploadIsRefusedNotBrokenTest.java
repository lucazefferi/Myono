package app.myono.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import app.myono.exception.GlobalMvcExceptionHandler;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.model.Role;
import app.myono.service.HealthSleepService;
import app.myono.service.HealthStepsService;
import app.myono.service.HealthWorkoutService;

/**
 * Un corpo che questo endpoint è fatto per rifiutare è un rifiuto, non un guasto nostro.
 *
 * <p>Mancava, e il difetto era vero: {@code MethodArgumentNotValidException} non era fra le
 * eccezioni del controller, quindi un consenso assente, un numero di passi fuori scala o una data
 * fuori finestra finivano nel gestore applicativo generale — quello che risponde con la pagina 500
 * e scrive uno stack trace. Una richiesta prevista veniva contata sul tasso di errore che serve ad
 * accorgersi che qualcosa si è rotto, e l'unico test che lo avrebbe visto (`HealthSyncIT`) chiede
 * Docker e quindi non gira dappertutto.
 *
 * <p>Qui il contesto è montato a mano — il controller, il validatore vero e lo stesso
 * {@code @ControllerAdvice} della produzione — perché quello che si verifica è proprio chi dei due
 * risponde per primo, e con un controller da solo la domanda non si pone nemmeno.
 */
class AnInvalidHealthUploadIsRefusedNotBrokenTest {

    private MockMvc mvc;
    private HealthStepsService steps;
    private HealthWorkoutService workouts;

    @BeforeEach
    void setUp() {
        steps = mock(HealthStepsService.class);
        workouts = mock(HealthWorkoutService.class);
        var currentUser = mock(CurrentUserProvider.class);
        org.mockito.Mockito.when(currentUser.get()).thenReturn(
                new CurrentUser(UUID.randomUUID(), "a@b.c", "Athlete", Role.USER));

        mvc = MockMvcBuilders
                .standaloneSetup(new HealthSyncController(
                        currentUser, mock(CurrentAthlete.class), steps, workouts,
                        mock(app.myono.service.HealthSleepService.class),
                        mock(app.myono.service.HealthConsentService.class), true, org.mockito.Mockito.mock(app.myono.service.DashboardService.class),
                        new app.myono.service.AthleteTouches()))
                .setControllerAdvice(new GlobalMvcExceptionHandler(app.myono.controller.LayoutModels.anonymous()))
                .setValidator(new LocalValidatorFactoryBean() {{ afterPropertiesSet(); }})
                .build();
    }

    @Test
    @DisplayName("un upload senza consenso è 400 con un codice, non 500 con uno stack trace")
    void aMissingConsentIsARefusal() throws Exception {
        mvc.perform(post("/api/health/steps").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"ticket":"t","provider":"HEALTHKIT",
                                 "days":[{"date":"2026-09-15","steps":100}]}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_HEALTH_DATA"));

        verify(steps, never()).save(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("e lo stesso vale per un valore fuori scala")
    void anImpossibleStepCountIsARefusal() throws Exception {
        mvc.perform(post("/api/health/steps").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"ticket":"t","consent":true,"provider":"HEALTHKIT",
                                 "days":[{"date":"2026-09-15","steps":200001}]}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_HEALTH_DATA"));
    }

    @Test
    @DisplayName("e per un riepilogo di allenamento che si contraddice")
    void aWorkoutThatContradictsItselfIsARefusal() throws Exception {
        mvc.perform(post("/api/health/workouts").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"ticket":"t","consent":true,"provider":"HEALTH_CONNECT",
                                 "workouts":[{"externalId":"x","startTime":"2026-09-15T10:00:00Z",
                                 "endTime":"2026-09-15T11:00:00Z","sportType":"RUNNING",
                                 "averageHeartRate":400}]}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_HEALTH_DATA"));

        verify(workouts, never()).save(any(), any(), any());
    }

    /**
     * I lap dal telefono (25/09) passano dalla stessa validazione: numeri veri, non stringhe; al più
     * 500; nessun tempo nullo e nessuna distanza negativa. Quelli buoni arrivano fino al controllo del
     * biglietto (409 senza una lettura aperta), cioè la validazione li ha lasciati passare.
     */
    @Test
    @DisplayName("i lap passano la validazione quando sono numeri veri, e sono un rifiuto quando non lo sono")
    void lapsAreValidatedLikeEveryOtherField() throws Exception {
        String good = "[{\"elapsedSeconds\":317.7,\"distanceMeters\":1000},{\"elapsedSeconds\":309.8}]";
        mvc.perform(post("/api/health/workouts").contentType(MediaType.APPLICATION_JSON)
                        .content(withLaps(good)))
                .andExpect(status().isConflict());

        String tooMany = "[" + String.join(",", java.util.Collections.nCopies(501,
                "{\"elapsedSeconds\":1}")) + "]";
        for (String bad : new String[] {
                "[{\"elapsedSeconds\":\"317.7\"}]",
                "[{\"elapsedSeconds\":0}]",
                "[{\"distanceMeters\":1000}]",
                "[{\"elapsedSeconds\":60,\"distanceMeters\":-1}]",
                "[null]",
                tooMany}) {
            mvc.perform(post("/api/health/workouts").contentType(MediaType.APPLICATION_JSON)
                            .content(withLaps(bad)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_HEALTH_DATA"));
        }
        verify(workouts, never()).save(any(), any(), any());
    }

    private static String withLaps(String laps) {
        return """
                {"ticket":"t","consent":true,"provider":"HEALTH_CONNECT",
                 "workouts":[{"externalId":"x","startTime":"2026-09-15T10:00:00Z",
                 "endTime":"2026-09-15T11:00:00Z","sportType":"RUNNING","laps":%s}]}""".formatted(laps);
    }
}
