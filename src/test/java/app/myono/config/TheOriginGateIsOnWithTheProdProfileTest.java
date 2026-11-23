package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * La porta di Cloudflare si accende con il profilo {@code prod}, e con nient'altro (23/11, Luca: «su Fedelix non c'è quindi
 * non ci deve essere nemmeno qui», e poi «APP_ORIGIN_AUTH_REQUIRED su Railway non c'è»). Fino ad allora l'obbligo era una
 * variabile, {@code APP_ORIGIN_AUTH_REQUIRED}, spenta per difetto: su Railway non c'era, e chi chiamava Railway saltando
 * Cloudflare entrava. Come in Fedelix ({@code WebConfig.edgeSettings}, profili {@code test} e {@code production}): il profilo
 * lo mette l'immagine, e senza il segreto l'app non parte.
 */
class TheOriginGateIsOnWithTheProdProfileTest {

    private static final String SECRET = "un-segreto-lungo-di-prova-per-la-porta";

    private static int statusOf(OriginGate gate) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/dashboard");
        request.setServletPath("/dashboard");
        request.setRemoteAddr("10.0.0.5");
        MockHttpServletResponse response = new MockHttpServletResponse();
        gate.doFilter(request, response, new MockFilterChain());
        return response.getStatus();
    }

    @Test
    @DisplayName("con il profilo prod chi non porta il segreto prende 403; senza il profilo passa")
    void theProfileDecides() throws Exception {
        SecurityConfig config = new SecurityConfig();
        MockEnvironment production = new MockEnvironment();
        production.setActiveProfiles("prod");

        assertThat(statusOf(config.originGate(SECRET, production).getFilter())).isEqualTo(403);
        assertThat(statusOf(config.originGate(SECRET, new MockEnvironment()).getFilter()))
                .as("sul computer di sviluppo è spenta").isEqualTo(200);
    }

    @Test
    @DisplayName("con il profilo prod e senza il segreto l'app non parte")
    void productionNeedsTheSecret() {
        MockEnvironment production = new MockEnvironment();
        production.setActiveProfiles("prod");

        assertThatThrownBy(() -> new SecurityConfig().originGate("", production))
                .isInstanceOf(IllegalStateException.class);
    }
}
