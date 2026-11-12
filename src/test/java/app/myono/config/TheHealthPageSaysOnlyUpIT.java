package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;

/**
 * <b>La pagina di salute è una, sulla porta del sito, e dice solo «UP»</b> (Luca, 12/11: <i>«Toglierei healthz e userei
 * /actuator/health con la config che ti ho detto e con un rate limit»</i>).
 *
 * <p>Fino al 12/11 le pagine di Actuator erano quattro - salute, info, metriche, prometheus - su una porta a parte, la
 * 9091, che nessuno pubblicava, e il deploy chiedeva «sei pronto?» a una pagina nostra, {@code /healthz}. Ora la porta
 * a parte non c'è, la pagina è {@code /actuator/health}, aperta a tutti, e il resto non esiste. Aperta a tutti vuol
 * dire tre cose da tenere, e qui si guardano su un server vero, perché sono proprietà che si vedono solo a runtime:
 * non dice niente oltre lo stato; nient'altro di Actuator risponde; e chi la chiama in un ciclo viene fermato.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@RequiresDocker
class TheHealthPageSaysOnlyUpIT extends DatabaseIntegrationTestBase {

    @Autowired
    private ServletWebServerApplicationContext context;

    private final HttpClient browser = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    private HttpResponse<String> get(String path) throws Exception {
        return browser.send(HttpRequest.newBuilder(
                URI.create("http://localhost:" + context.getWebServer().getPort() + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    @DisplayName("senza accesso risponde UP e nient'altro, e oltre il tetto di un minuto risponde 429")
    void itSaysUpAndThenStopsAnsweringALoop() throws Exception {
        HttpResponse<String> first = get("/actuator/health");

        assertThat(first.statusCode()).isEqualTo(200);
        assertThat(first.body().replaceAll("\\s", "")).as("lo stato, senza componenti né dettagli")
                .isEqualTo("{\"status\":\"UP\"}");
        assertThat(first.headers().allValues("Set-Cookie"))
                .as("una pagina che chiunque chiama in un ciclo non apre una sessione a ogni chiamata").isEmpty();

        int refusedAt = 0;
        for (int call = 2; call <= HealthPageThrottle.PER_MINUTE + 1; call++) {
            HttpResponse<String> next = get("/actuator/health");
            if (next.statusCode() == 429) {
                refusedAt = call;
                assertThat(next.body()).as("un rifiuto non dice niente").isEmpty();
                assertThat(next.headers().firstValue("Retry-After")).isPresent();
                break;
            }
            assertThat(next.statusCode()).as("chiamata " + call).isEqualTo(200);
        }
        assertThat(refusedAt).as("le prime " + HealthPageThrottle.PER_MINUTE + " passano, quella dopo no")
                .isEqualTo(HealthPageThrottle.PER_MINUTE + 1);
    }

    @Test
    @DisplayName("nient'altro di Actuator risponde, e la pagina di prima non c'è più")
    void nothingElseAnswers() throws Exception {
        for (String path : new String[] {"/actuator", "/actuator/", "/actuator/metrics", "/actuator/prometheus",
                "/actuator/info", "/actuator/env", "/actuator/health/db", "/actuator/health/liveness",
                "/actuator/health/readiness", "/healthz"}) {
            HttpResponse<String> answer = get(path);
            assertThat(answer.statusCode()).as(path + " non è una pagina aperta").isIn(302, 401, 403, 404);
            assertThat(answer.body()).as(path).doesNotContain("\"status\"").doesNotContain("jvm_");
        }
    }
}
