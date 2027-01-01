package app.myono.controller;

import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import app.myono.model.Role;
import app.myono.security.CurrentUser;
import app.myono.security.CurrentUserProvider;
import app.myono.service.GymBuilder;
import app.myono.service.ScheduleVisionService;
import app.myono.service.TrainingPlanService;
import app.myono.service.UserService;
import app.myono.service.WorkoutSessionService;

/**
 * Una scheda cancellata in un'altra scheda del browser non mette la libreria dentro al costruttore (scan S-257).
 *
 * <p>Il costruttore aperto, la stessa scheda cancellata dalla libreria in un'altra scheda del browser o dal
 * telefono, poi «+ Aggiungi esercizio»: il server rispondeva {@code 302 /plans} a una richiesta htmx, l'XHR lo
 * seguiva e la libreria intera - testata, avvisi, barra e script - prendeva il posto di {@code #plan-builder}
 * (visto in Chromium nello scan: due {@code <main>}, sette barre). La regola di
 * {@code src/main/resources/templates/CLAUDE.md}: una richiesta htmx non riceve mai un {@code redirect:}, riceve {@code HX-Redirect}
 * con un 204. Tutti i comandi del costruttore passano dallo stesso ramo, quindi la prova li prova tutti. Dal 24/10 la
 * libreria non c'e' piu', e l'{@code HX-Redirect} porta a «Scegli la scheda».
 */
class APlanGoneElsewhereIsNotAPageInsideAPageTest {

    private static final UUID ATHLETE = UUID.randomUUID();
    private static final UUID PLAN = UUID.randomUUID();
    private static final UUID EXERCISE = UUID.randomUUID();

    private final MockMvc mvc;

    APlanGoneElsewhereIsNotAPageInsideAPageTest() {
        // Il servizio finto non trova la scheda: find vuoto, nessun esercizio aggiunto, nessuna serie.
        TrainingPlanService plans = mock(TrainingPlanService.class);
        CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
        when(currentUser.get()).thenReturn(new CurrentUser(ATHLETE, "d@example.com", "Davide", Role.USER));
        TrainingPlanController controller = new TrainingPlanController(plans,
                mock(WorkoutSessionService.class, RETURNS_DEEP_STUBS),
                mock(ScheduleVisionService.class, RETURNS_DEEP_STUBS),
                mock(UserService.class, RETURNS_DEEP_STUBS),
                currentUser,
                mock(PhotoUploadLimit.class),
                mock(PhotoIntake.class),
                mock(GymBuilder.class),
                mock(app.myono.service.ScheduleTemplates.class), mock(app.myono.service.PlanBookService.class), org.mockito.Mockito.mock(app.myono.service.TrashService.class),
                app.myono.controller.GymWishesForTests.page(mock(UserService.class)), app.myono.controller.PlanPagesForTests.carousel());
        mvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "/plans/{plan}/save",
            "/plans/{plan}/exercises",
            "/plans/{plan}/exercises/{exercise}/delete"})
    void withHtmxTheBrowserIsToldToGoToTheChoice(String path) throws Exception {
        String url = path.replace("{plan}", PLAN.toString()).replace("{exercise}", EXERCISE.toString());

        mvc.perform(post(url).header("HX-Request", "true").param("name", "Forza A")
                        .param("exercises[0].id", EXERCISE.toString()).param("exercises[0].name", "Squat")
                        .param("command", "addSet"))
                .andExpect(status().isNoContent())
                .andExpect(header().string("HX-Redirect", "/allenamento"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"/plans/{plan}/exercises", "/plans/{plan}/save",
            // «Riordina» e' una pagina intera: il salva e le frecce sono invii veri, e un redirect a una scheda che non
            // c'e' piu' porta a «Scegli la scheda» da se'.
            "/plans/{plan}/exercises/order", "/plans/{plan}/exercises/{exercise}/move"})
    void withoutHtmxItIsStillARedirect(String path) throws Exception {
        String url = path.replace("{plan}", PLAN.toString()).replace("{exercise}", EXERCISE.toString());

        mvc.perform(post(url)).andExpect(status().is3xxRedirection());
    }
}
