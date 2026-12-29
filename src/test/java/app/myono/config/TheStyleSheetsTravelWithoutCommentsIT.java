package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.resource.ResourceUrlProvider;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;

/**
 * The style sheets reach the browser without their comments, with the hash in the name and the year of cache they had.
 *
 * <p>Found by the audit of 25/12: {@code app.css} was 395 KB compressed, most of it comments nobody reads in a browser.
 */
@SpringBootTest
@AutoConfigureMockMvc
@RequiresDocker
class TheStyleSheetsTravelWithoutCommentsIT extends DatabaseIntegrationTestBase {

    @Autowired private MockMvc mvc;
    @Autowired private ResourceUrlProvider urls;

    @Test
    @DisplayName("ogni foglio arriva senza commenti, con il nome che cambia e la cache di un anno")
    void withoutComments() throws Exception {
        for (String sheet : new String[] {"app", "checkin", "footer", "health-sync", "landing", "live"}) {
            String address = urls.getForLookupPath("/css/" + sheet + ".css");
            assertThat(address).as("il nome con l'impronta").matches("/css/" + sheet + "-[0-9a-f]{32}\\.css");
            var answer = mvc.perform(get(address)).andExpect(status().isOk()).andReturn().getResponse();
            String served = answer.getContentAsString(StandardCharsets.UTF_8);
            String source = new ClassPathResource("static/css/" + sheet + ".css").getContentAsString(StandardCharsets.UTF_8);

            assertThat(served.replace("/**/", "")).as(sheet).doesNotContain("/*").contains("{");
            assertThat(answer.getHeader("Cache-Control")).as(sheet).contains("max-age=31536000").contains("public");
            assertThat(answer.getContentType()).as(sheet).startsWith("text/css");
            if (sheet.equals("app")) {
                assertThat(served.length()).as("app.css").isLessThan(source.length() * 2 / 3);
            }
        }
    }

    @Test
    @DisplayName("un pezzo chiesto da htmx porta i nomi veri di app.css e app.js, con l'impronta (29/12)")
    void aPieceSaysItsFiles() throws Exception {
        var piece = mvc.perform(get("/login").header("HX-Request", "true")).andReturn().getResponse();
        assertThat(piece.getHeader("X-Page-Files"))
                .isEqualTo(urls.getForLookupPath("/css/app.css") + " " + urls.getForLookupPath("/js/app.js"))
                .matches("/css/app-[0-9a-f]{32}\\.css /js/app-[0-9a-f]{32}\\.js");
        assertThat(mvc.perform(get("/login")).andReturn().getResponse().getHeader("X-Page-Files")).isNull();
    }
}
