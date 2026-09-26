package app.hybrx.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import app.hybrx.dto.EffectiveTimeForm;
import app.hybrx.security.CurrentUser;
import app.hybrx.security.CurrentUserProvider;
import app.hybrx.service.ActivityQueryService;
import app.hybrx.service.ActivityService;
import app.hybrx.service.DashboardService;
import app.hybrx.service.TelemetryQueryService;
import app.hybrx.service.strava.StravaCharts;
import app.hybrx.view.ActivityPages;
import app.hybrx.view.TemplatePages;

/**
 * Il modulo del tempo effettivo: tre caselle, tutte vuote è tornare al tempo del dispositivo, e i
 * limiti delle caselle controllati dal server (quelli del browser sono un suggerimento).
 */
class TheEffectiveTimeFormTest {

    private final UUID athlete = UUID.randomUUID();
    private final UUID activity = UUID.randomUUID();
    private final ActivityService activities = mock(ActivityService.class);
    private final DashboardService dashboard = mock(DashboardService.class);

    private ActivityController controller() {
        CurrentUserProvider users = mock(CurrentUserProvider.class);
        when(users.get()).thenReturn(new CurrentUser(athlete, "a@example.com", "A", null));
        return new ActivityController(mock(ActivityQueryService.class), activities, dashboard,
                mock(TelemetryQueryService.class), users, mock(StravaCharts.class));
    }

    @Test
    @DisplayName("hours, minutes and seconds add up; three empty boxes are no time at all")
    void theBoxesAddUp() {
        // Dal 26/09 le caselle arrivano come testo, e la somma la fa il modulo (EffectiveTimeForm).
        assertThat(new EffectiveTimeForm("0", "28", "59").totalSeconds()).isEqualTo(1739);
        assertThat(new EffectiveTimeForm(null, "25", "").totalSeconds()).isEqualTo(1500);
        assertThat(new EffectiveTimeForm("", null, "").totalSeconds()).isNull();
    }

    @Test
    @DisplayName("a box out of its range is refused before the service is asked")
    void aBoxOutOfRangeIsRefused() {
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String view = controller().setEffectiveTime(activity, "0", "75", "0", redirect);

        // Nella carta del tempo, con la frase che dice la forma delle caselle (taglio 5, D2): era
        // «deve essere più di zero e non più lungo dell'intera attività», una ragione falsa per 75.
        assertThat(view).isEqualTo("redirect:/activities/" + activity + "#tempo");
        assertThat(redirect.getFlashAttributes().get("timeError")).isEqualTo("activity.time.boxes");
        verify(activities, never()).setEffectiveTime(any(), any(), any());
    }

    @Test
    @DisplayName("a saved time says so and refreshes the figures built on it")
    void aSavedTimeRefreshesTheFigures() {
        when(activities.setEffectiveTime(athlete, activity, 1500)).thenReturn(ActivityService.TimeCorrection.SAVED);
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        controller().setEffectiveTime(activity, "", "25", "0", redirect);

        assertThat(redirect.getFlashAttributes().get("successKey")).isEqualTo("activity.time.saved");
        verify(dashboard).invalidate(athlete);
    }

    /*
     * ---------- un tempo respinto torna com'era scritto, e la frase si vede (taglio 5, D2) ----------
     *
     * Riprodotto sull'app di prova: «2 h 5 min» su una corsa da 49:00, «Salva il tempo». Con lo script
     * la pagina tornava al pixel di prima e la frase stava in cima, 248 punti sopra lo schermo; con o
     * senza, le tre caselle tornavano vuote e le 2 h 5 min sparivano. E «5.0» nei minuti - che il
     * browser accetta in un campo numerico - apriva la pagina «non trovata» (critica del server, E4):
     * il controller leggeva interi, e Spring non converte «5.0». Per HTTP, come il browser.
     */

    private final ActivityPages.Server SERVER = new ActivityPages.Server();

    private MvcResult send(java.util.UUID id, String hours, String minutes, String seconds) throws Exception {
        return SERVER.mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/activities/" + id + "/time")
                .param("hours", hours).param("minutes", minutes).param("seconds", seconds))
                .andReturn();
    }

    @Test
    @DisplayName("un tempo respinto torna alla sua carta con quello che era stato scritto")
    void aRefusedTimeComesBackAsTyped() throws Exception {
        var run = ActivityPages.corsa();
        when(SERVER.activities.setEffectiveTime(ActivityPages.ATHLETE, run.id(), 7500))
                .thenReturn(ActivityService.TimeCorrection.OUT_OF_RANGE);

        MvcResult refused = send(run.id(), "2", "5", "");

        assertThat(refused.getResponse().getRedirectedUrl())
                .as("senza script l'ancora porta alla carta del tempo, dove sta la frase")
                .isEqualTo("/activities/" + run.id() + "#tempo");
        Map<String, Object> flash = refused.getFlashMap();
        assertThat((Map<String, Object>) flash).containsEntry("timeError", "activity.time.refused")
                .as("in cima alla pagina non va niente").doesNotContainKey("errorKey");

        String page = ActivityPages.render(SERVER.open(run, flash));
        String card = TemplatePages.element(page, "class=\"card effective-time\"");
        assertThat(card).as("la carta ha la sua ancora").contains("id=\"tempo\"");
        assertThat(card).as("la frase e' nella carta, e si porta in vista")
                .containsPattern("<p class=\"alert alert-error\" data-arrive-here[^>]*>Questo tempo non si può usare");
        assertThat(count(page, "alert-error")).as("e solo li'").isEqualTo(1);
        assertThat(box(card, "hours")).contains("value=\"2\"");
        assertThat(box(card, "minutes")).contains("value=\"5\"");
        assertThat(box(card, "seconds")).isNotEmpty().doesNotContainPattern("value=\"[^\"]");
    }

    @Test
    @DisplayName("«5.0», «1e1» o «abc» non aprono la pagina non trovata: la frase, e i valori scritti")
    void anUnreadableBoxIsARefusalNotAMissingPage() throws Exception {
        var run = ActivityPages.corsa();
        for (String minutes : new String[] {"5.0", "1e1", "abc", "-5", "75"}) {
            MvcResult refused = send(run.id(), "", minutes, "");

            assertThat(refused.getResponse().getStatus()).as("«%s»: un rifiuto, non un 404", minutes)
                    .isEqualTo(302);
            assertThat(refused.getResponse().getRedirectedUrl()).endsWith("#tempo");
            assertThat((Map<String, Object>) refused.getFlashMap()).containsEntry("timeError", "activity.time.boxes");
            String card = TemplatePages.element(ActivityPages.render(SERVER.open(run, refused.getFlashMap())),
                    "class=\"card effective-time\"");
            assertThat(box(card, "minutes")).as("«%s» torna com'era scritto", minutes)
                    .contains("value=\"" + minutes + "\"");
            assertThat(card).contains("Ore, minuti e secondi in numeri interi");
        }
        org.mockito.Mockito.verify(SERVER.activities, never()).setEffectiveTime(any(), eq(run.id()), any());
    }

    /**
     * La forma di una casella è una, per la pagina e per il server: quello che il campo lascia partire il
     * server lo legge, e quello che il campo ferma il server lo rifiuta con la stessa frase. Era il
     * contrario: un campo numerico lasciava partire «5.0», e il server rispondeva 404.
     */
    @Test
    @DisplayName("quello che la casella lascia partire il server lo legge, e viceversa")
    void thePageAndTheServerReadABoxTheSameWay() throws Exception {
        var run = ActivityPages.corsa();
        String card = TemplatePages.element(ActivityPages.render(SERVER.open(run, Map.of())),
                "class=\"card effective-time\"");
        for (String name : new String[] {"hours", "minutes", "seconds"}) {
            String box = box(card, name);
            assertThat(box).as("%s: un campo di testo con la tastiera dei numeri", name)
                    .contains("type=\"text\"").contains("inputmode=\"numeric\"");
            Matcher pattern = Pattern.compile("pattern=\"([^\"]+)\"").matcher(box);
            assertThat(pattern.find()).as("%s: la forma del server nel campo", name).isTrue();
            assertThat(box).as("e la frase che dice cosa scrivere").contains("title=\"Ore, minuti e secondi");
            for (String typed : List.of("0", "5", "05", "9", "24", "25", "59", "60", "99", "5.0", "1e1",
                    "-1", "abc", "123")) {
                boolean pageTakesIt = typed.matches(pattern.group(1));
                MvcResult result = send(run.id(), name.equals("hours") ? typed : "",
                        name.equals("minutes") ? typed : "", name.equals("seconds") ? typed : "");
                boolean serverTakesIt = !"activity.time.boxes".equals(result.getFlashMap().get("timeError"));
                assertThat(serverTakesIt).as("%s «%s»: la pagina %s", name, typed,
                        pageTakesIt ? "lo lascia partire" : "lo ferma").isEqualTo(pageTakesIt);
            }
        }
    }

    @Test
    @DisplayName("un tempo salvato lo dice come prima, con l'avviso che compare e sparisce")
    void aSavedTimeSaysSoAsBefore() throws Exception {
        var run = ActivityPages.corsa();
        when(SERVER.activities.setEffectiveTime(ActivityPages.ATHLETE, run.id(), 2700))
                .thenReturn(ActivityService.TimeCorrection.SAVED);

        MvcResult saved = send(run.id(), "0", "45", "0");

        assertThat(saved.getResponse().getRedirectedUrl()).isEqualTo("/activities/" + run.id());
        assertThat((Map<String, Object>) saved.getFlashMap()).containsEntry("successKey", "activity.time.saved")
                .doesNotContainKey("timeError").doesNotContainKey("timeTyped");
    }

    private static String box(String card, String name) {
        Matcher m = Pattern.compile("<input[^>]*name=\"" + name + "\"[^>]*>").matcher(card);
        return m.find() ? m.group() : "";
    }

    private static int count(String text, String needle) {
        int n = 0;
        for (int at = text.indexOf(needle); at >= 0; at = text.indexOf(needle, at + 1)) {
            n++;
        }
        return n;
    }
}
