package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;

import app.myono.controller.LayoutModels;
import app.myono.dto.AthleteProfile;
import app.myono.exception.GlobalMvcExceptionHandler;
import app.myono.exception.NotFoundException;
import app.myono.model.Accent;
import app.myono.model.LookStyle;
import app.myono.model.Role;
import app.myono.model.SupportedLanguage;
import app.myono.model.Theme;
import app.myono.security.CurrentUser;

/**
 * The sync button in the app's top bar (10/12, Luca: «Aggiungi un bottone così in alto a dx che sincronizza con stessa
 * animazione», then «Bottone sincro e palette invertili»): in the app only, after the look control and before the profile,
 * and turning while health-sync.js reads.
 */
class TheSyncSitsAtTheTopTest {

    private static final CurrentUser LUCA = new CurrentUser(UUID.randomUUID(), "luca@example.com", "Luca", Role.USER);

    /** A page that is not there: the error page carries the whole layout. */
    @Controller
    static class Nowhere {
        @GetMapping("/non-c-e-sync")
        String nowhere() {
            throw new NotFoundException("nothing here");
        }
    }

    private static String page(boolean nativeApp) throws Exception {
        AthleteProfile profile = new AthleteProfile("Luca", "luca@example.com", LocalDate.of(1990, 5, 14), null, null, null,
                SupportedLanguage.ITALIAN, Theme.DARK, Accent.PINK, null, null, null, null, null, null, "Europe/Rome",
                false, LookStyle.BENTO, false);
        MvcResult result = MockMvcBuilders.standaloneSetup(new Nowhere())
                .setControllerAdvice(new GlobalMvcExceptionHandler(LayoutModels.of(profile, LUCA))).build()
                .perform(MockMvcRequestBuilders.get("/non-c-e-sync")).andReturn();
        Map<String, Object> model = new HashMap<>(result.getModelAndView().getModel());
        model.put("nativeApp", nativeApp);
        return LayoutPages.render(result.getModelAndView().getViewName(), model, true);
    }

    @Test
    @DisplayName("nell'app il bottone è il primo comando della testata, prima della fiamma; nella web app non c'è")
    void inTheAppFirstOfTheHeader() throws Exception {
        String app = page(true);
        int sync = app.indexOf("data-health-sync-top");
        int flame = app.indexOf("notif-btn", sync);
        // The round control of the colours was before it until 24/12: it is in the menu now (LanguageSwitcherTest).
        assertThat(sync).isPositive();
        assertThat(flame).as("prima della fiamma").isGreaterThan(sync);
        assertThat(app.indexOf("<details class=\"appearance\"")).as("i colori sono nel menu, dopo la testata").isGreaterThan(flame);
        assertThat(app).containsPattern("<a class=\"rbtn top-sync\" href=\"/dashboard\" data-health-sync-top[^>]*"
                + "aria-label=\"Sincronizza\"");

        assertThat(page(false)).doesNotContain("data-health-sync-top");
    }

    /** What a tap does, and when the ring closes and the tick shows, run for real in mobile/tests/top-sync.test.mjs. */
    @Test
    void itTurnsWhileAReadRuns() throws Exception {
        assertThat(Path.of("mobile/tests/top-sync.test.mjs")).exists();
        String css = Files.readString(Path.of("src/main/resources/static/css/app.css"));
        assertThat(css).contains("nav.top .top-sync.is-syncing .ico { animation: top-sync-turn 1s linear infinite; }");
        assertThat(css).contains("nav.top .top-sync.is-closing .top-sync-ring circle { animation: none; "
                + "transition: stroke-dashoffset var(--sync-close, 600ms) linear; }");
        assertThat(css).contains("nav.top .top-sync.is-done .top-sync-tick path { opacity: 1;");
    }

    /** The ring and the tick are inside the button, so the class health-sync.js puts on it reaches them. */
    @Test
    void theRingAndTheTickAreInTheButton() throws Exception {
        String app = page(true);
        int sync = app.indexOf("data-health-sync-top");
        String button = app.substring(sync, app.indexOf("</a>", sync));
        assertThat(button).contains("<svg class=\"top-sync-ring\"").contains("pathLength=\"100\"");
        assertThat(button).contains("<svg class=\"top-sync-tick\"");
    }
}
