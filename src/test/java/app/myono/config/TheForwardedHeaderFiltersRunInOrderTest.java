package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * L'igiene delle intestazioni inoltrate gira prima del filtro di Spring che le applica.
 *
 * <p>Audit del 22/09, A-2: nell'ordine opposto il filtro di Spring riscrive indirizzo e schema da
 * intestazioni ancora sporche, e l'IP falsificato arriva al limitatore dei login. La guardia
 * confrontava due posizioni nel testo di {@code SecurityConfig}, e con i due {@code setOrder}
 * scambiati restava verde mentre il sesto accesso non era più un 429 (scan S-128). Qui l'ordine si
 * legge dai due bean veri.
 */
class TheForwardedHeaderFiltersRunInOrderTest {

    @Test
    @DisplayName("il filtro d'igiene viene prima di ForwardedHeaderFilter")
    void theHygieneRunsFirst() {
        SecurityConfig config = new SecurityConfig();

        assertThat(config.forwardedHeaderHygiene("https://www.myono.it").getOrder())
                .isLessThan(config.forwardedHeaders().getOrder());
    }

    /**
     * La porta di Cloudflare prima di tutti (21/11): dopo il tetto delle pagine di salute, una richiesta che deve
     * passare da Cloudflare e non ci passa sarebbe già stata contata, e l'indirizzo di Cloudflare letto per primo.
     */
    @Test
    @DisplayName("la porta di Cloudflare viene prima dell'igiene, del filtro di Spring e del tetto della salute")
    void theGateRunsFirst() {
        SecurityConfig config = new SecurityConfig();
        int gate = config.originGate("", new org.springframework.mock.env.MockEnvironment()).getOrder();

        assertThat(gate).isLessThan(config.forwardedHeaderHygiene("https://www.myono.it").getOrder());
        assertThat(gate).isLessThan(config.healthPageThrottle(null, null).getOrder());
    }
}
