package app.myono.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import app.myono.controller.MedicalReportController;
import app.myono.service.MedicalReportService;

/**
 * La carta «Novità» dei referti sulla Home (20/11, Luca: «Manda nuovo consenso spiegando che ora utente può caricare e
 * memorizzare referti»): c'è per chi non ha risposto e non ha dato il consenso, dice cosa cambia e il consenso è una casella
 * da spuntare; non c'è quando il servizio dice di no. E le tre risposte vanno dove devono: «carica» ai referti, «dopo» e «Non
 * ora» alla Home, e un «Accetto» senza casella torna alla Home con la frase.
 */
class TheReportNoticeIsOnTheHomeTest {

    @Test
    @DisplayName("la carta ha le tre risposte, la casella del consenso e il rimando all'informativa")
    void theCardAsksForTheConsent() throws Exception {
        HomePages home = new HomePages();
        MedicalReportService reports = mock(MedicalReportService.class);
        when(reports.noticeDue(BodyPages.ATHLETE)).thenReturn(true);
        home.controller.setMedicalReports(reports);

        String page = home.render(Map.of());

        Matcher form = Pattern.compile("(?s)<form\\b[^>]*\\bid=\"novita-referti\"[^>]*>(.*?)</form>").matcher(page);
        assertThat(form.find()).as("la carta").isTrue();
        assertThat(form.group().substring(0, form.group().indexOf('>') + 1)).contains("method=\"post\"")
                .contains("action=\"/referti/novita\"");
        assertThat(form.group(1)).contains("Novità").contains("Ora puoi caricare i tuoi referti medici")
                .contains("Le foto si leggono e si buttano")
                .contains("Accetto che Myono legga e conservi i miei referti medici.")
                .containsPattern("name=\"consenso\"[^>]*required")
                .containsPattern("name=\"risposta\" value=\"carica\"[^>]*>Accetto e carico un referto<")
                .containsPattern("name=\"risposta\" value=\"dopo\"[^>]*>Accetto, lo faccio dopo<")
                .containsPattern("name=\"risposta\" value=\"no\" formnovalidate[^>]*>Non ora<")
                .contains("href=\"/privacy-policy\"");
        assertThat(form.start()).as("sopra a «Oggi»").isLessThan(page.indexOf("id=\"sezione-oggi\""));
    }

    @Test
    @DisplayName("senza novità da dire la carta non c'è")
    void noCardWhenAnswered() throws Exception {
        HomePages home = new HomePages();
        MedicalReportService reports = mock(MedicalReportService.class);
        when(reports.noticeDue(BodyPages.ATHLETE)).thenReturn(false);
        home.controller.setMedicalReports(reports);

        assertThat(home.render(Map.of())).doesNotContain("novita-referti");
    }

    @Test
    @DisplayName("le risposte: carica porta ai referti, dopo e no alla Home, senza casella resta in Home con la frase")
    void theAnswersGoWhereTheySay() throws Exception {
        MedicalReportService reports = mock(MedicalReportService.class);
        when(reports.answerNotice(any(), eq(true), eq(true), any())).thenReturn(true);
        when(reports.answerNotice(any(), eq(false), anyBoolean(), any())).thenReturn(true);
        when(reports.answerNotice(any(), eq(true), eq(false), any())).thenReturn(false);
        HomePages home = new HomePages();
        MedicalReportController controller = new MedicalReportController(reports,
                mock(app.myono.service.ReportVisionService.class), mock(app.myono.controller.PhotoUploadLimit.class),
                mock(app.myono.controller.PhotoIntake.class), home.currentUser, home.athlete);
        var mvc = MockMvcBuilders.standaloneSetup(controller).build();

        mvc.perform(post("/referti/novita").param("risposta", "carica").param("consenso", "true"))
                .andExpect(redirectedUrl("/referti?carica"));
        mvc.perform(post("/referti/novita").param("risposta", "dopo").param("consenso", "true"))
                .andExpect(redirectedUrl("/dashboard"));
        mvc.perform(post("/referti/novita").param("risposta", "no")).andExpect(redirectedUrl("/dashboard"));
        verify(reports).answerNotice(any(), eq(false), eq(false), any());
        mvc.perform(post("/referti/novita").param("risposta", "dopo")).andExpect(redirectedUrl("/dashboard"));
        mvc.perform(post("/referti/novita").param("risposta", "boh")).andExpect(redirectedUrl("/dashboard"));
    }
}
