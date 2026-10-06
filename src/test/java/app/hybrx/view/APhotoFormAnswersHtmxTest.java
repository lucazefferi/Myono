package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import app.hybrx.controller.DietPlanController;
import app.hybrx.controller.NutritionCardModel;
import app.hybrx.controller.PhotoIntake;
import app.hybrx.controller.PhotoUploadLimit;
import app.hybrx.controller.ProfilePhotoController;
import app.hybrx.service.DashboardCommentService;
import app.hybrx.service.DietPlanStore;
import app.hybrx.service.DietVisionService;
import app.hybrx.service.ProfilePhotoService;

/**
 * <b>I quattro moduli delle foto rispondono a HTMX nei suoi termini</b> (DA-FARE §35, 06/10). La dieta, la scheda da
 * importare, la foto del profilo e quella dell'ingresso partono con HTMX, perché l'invio si veda come per il pasto e
 * la chat: «Sto inviando la foto… 40%», e «La foto non è arrivata» quando resta ferma. Il server risponde come
 * prima a un invio normale; a HTMX la stessa strada con {@code HX-Redirect} e un 204, e il flash con lei - un
 * {@code redirect:} l'XHR lo seguirebbe, e la pagina intera finirebbe dentro al modulo.
 *
 * <p>Il caso è un rifiuto, perché è quello che porta una frase nel flash: è la frase che la pagina deve dire.
 */
class APhotoFormAnswersHtmxTest {

    private static final MockMultipartFile EMPTY = new MockMultipartFile("photo", "", "image/jpeg", new byte[0]);

    @Test
    @DisplayName("la dieta: troppe foto oggi, con HTMX 204 e HX-Redirect al foglio della scheda")
    void theDietScan() {
        PhotoUploadLimit limit = mock(PhotoUploadLimit.class);
        when(limit.blocks(any(), any())).thenReturn(true);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new DietPlanController(mock(DietVisionService.class),
                mock(DietPlanStore.class), BodyPages.signedIn(), BodyPages.athlete(), mock(NutritionCardModel.class),
                mock(DashboardCommentService.class), limit, mock(PhotoIntake.class))).build();

        sameWay(htmx -> BodyPages.perform(mvc, send("/diet/scan", htmx)), "/diet?scheda=true#scheda");
    }

    @Test
    @DisplayName("la scheda da importare: troppe foto oggi, con HTMX 204 e HX-Redirect alla carta della foto")
    void thePlanImport() {
        GymPages.Server server = new GymPages.Server();
        when(server.photoLimit.blocks(any(), any())).thenReturn(true);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(server.controller).build();

        sameWay(htmx -> BodyPages.perform(mvc, send("/plans/import", htmx)), "/plans/new?strada=foto#foto");
    }

    @Test
    @DisplayName("la foto del profilo: nessuna foto, con HTMX 204 e HX-Redirect al foglio «La tua foto»")
    void theProfilePhoto() {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ProfilePhotoController(mock(ProfilePhotoService.class),
                BodyPages.signedIn(), mock(PhotoUploadLimit.class), mock(PhotoIntake.class))).build();

        sameWay(htmx -> BodyPages.perform(mvc, send("/profile/photo", htmx)), "/profile?foto=true#foto");
    }

    @Test
    @DisplayName("la foto dell'ingresso: nessuna foto, con HTMX 204 e HX-Redirect al passo della foto")
    void theWelcomePhoto() {
        OnboardingPages pages = new OnboardingPages();

        sameWay(htmx -> answer(pages.perform(send("/welcome/photo", htmx))), "/welcome/photo");
    }

    /** Senza HTMX il redirect di sempre; con HTMX la stessa strada detta con HX-Redirect, e mai un Location. */
    private static void sameWay(Function<Boolean, BodyPages.Answer> post, String target) {
        BodyPages.Answer plain = post.apply(false);
        BodyPages.Answer htmx = post.apply(true);

        assertThat(plain.status()).isEqualTo(302);
        assertThat(plain.redirect()).isEqualTo(target);
        assertThat(htmx.status()).as("a HTMX un 204, che non si segue").isEqualTo(204);
        assertThat(htmx.redirect()).as("e nessun Location, che l'XHR seguirebbe").isNull();
        assertThat(htmx.hxRedirect()).as("la stessa strada di chi non ha HTMX").isEqualTo(target);
        assertThat(htmx.flash()).as("con la frase che la pagina deve dire").isEqualTo(plain.flash()).isNotEmpty();
    }

    private static MockMultipartHttpServletRequestBuilder send(String path, boolean htmx) {
        MockMultipartHttpServletRequestBuilder post = MockMvcRequestBuilders.multipart(path);
        post.file(EMPTY);
        if (htmx) {
            post.header("HX-Request", "true");
        }
        return post;
    }

    private static BodyPages.Answer answer(MvcResult result) {
        Map<String, Object> flash = new HashMap<>(result.getFlashMap());
        return new BodyPages.Answer(null, Map.of(), result.getResponse().getRedirectedUrl(), flash,
                result.getResponse().getStatus(), result.getResponse().getHeader("HX-Redirect"));
    }
}
