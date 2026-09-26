package app.hybrx.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Lo storico allenamenti, {@code /sessions}, reso con il controller vero ({@link HistoryPages}).
 */
class TheHistoryRowsTest {

    /**
     * <b>«Attività eliminata.» non si vedeva mai</b> (taglio 5, D5): {@code ActivityController.delete}
     * la metteva in flash e rimandava allo storico, che non disegnava {@code successKey}. Il giro
     * intero: l'eliminazione per HTTP, il suo flash, lo storico reso con quel flash.
     */
    @Test
    @DisplayName("eliminata un'attivita', lo storico lo dice")
    void aDeletedActivitySaysSo() throws Exception {
        ActivityPages.Server server = new ActivityPages.Server();
        var run = ActivityPages.corsa();
        MvcResult deleted = server.mvc.perform(post("/activities/" + run.id() + "/delete")).andReturn();
        assertThat(deleted.getResponse().getRedirectedUrl()).isEqualTo("/sessions");

        String page = HistoryPages.render(new HistoryPages.Server()
                .list(0, 5, HistoryPages.giulia(), deleted.getFlashMap()));

        assertThat(TemplatePages.element(page, "role=\"status\""))
                .as("un avviso che si legge, con il ruolo che lo fa leggere")
                .contains("alert-success").contains("Attività eliminata.");
        assertThat(HistoryPages.render(new HistoryPages.Server().list(0, 5, HistoryPages.giulia(), Map.of())))
                .as("e senza niente da dire, niente avviso").doesNotContain("alert-success");
    }
}
