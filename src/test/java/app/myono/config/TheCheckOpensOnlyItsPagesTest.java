package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * La CSP si apre a Cloudflare solo sulle pagine della verifica (21/11, Turnstile): lo script e il riquadro di
 * {@code challenges.cloudflare.com} sulla registrazione, e su ogni altra pagina la politica di sempre, solo {@code 'self'}.
 */
class TheCheckOpensOnlyItsPagesTest {

    private static final String SEMPRE = "default-src 'self'; script-src 'self'; style-src 'self'; "
            + "img-src 'self' data:; connect-src 'self'; object-src 'none'; frame-ancestors 'none'; base-uri 'self'; "
            + "form-action 'self'";

    private static String policyOf(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setServletPath(path);
        MockHttpServletResponse response = new MockHttpServletResponse();
        new PageContentSecurity(SEMPRE).writeHeaders(request, response);
        return response.getHeader(PageContentSecurity.HEADER);
    }

    @Test
    @DisplayName("la registrazione, il suo invio e la registrazione scaduta ammettono lo script e il riquadro di Cloudflare")
    void theRegistrationAllowsTheCheck() {
        for (String[] page : new String[][] {{"GET", "/register"}, {"POST", "/register"}, {"POST", "/register/expired"}}) {
            String policy = policyOf(page[0], page[1]);
            assertThat(policy).as(page[1]).contains("script-src 'self' https://challenges.cloudflare.com;")
                    .endsWith("; frame-src https://challenges.cloudflare.com")
                    .contains("default-src 'self'").contains("object-src 'none'").contains("frame-ancestors 'none'");
        }
    }

    @Test
    @DisplayName("ogni altra pagina, l'accesso compreso, ha la politica di sempre")
    void everyOtherPageIsAsBefore() {
        for (String path : new String[] {"/", "/login", "/dashboard", "/registerx", "/register/other", "/api/health/steps"}) {
            assertThat(policyOf("GET", path)).as(path).isEqualTo(SEMPRE);
        }
    }

    @Test
    @DisplayName("la politica di SecurityConfig è quella che la prova chiama «di sempre»")
    void theConfiguredPolicyIsTheSame() throws Exception {
        java.lang.reflect.Field field = SecurityConfig.class.getDeclaredField("CONTENT_SECURITY_POLICY");
        field.setAccessible(true);
        assertThat(field.get(null)).isEqualTo(SEMPRE);
    }
}
