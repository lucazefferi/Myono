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

        assertThat(config.forwardedHeaderHygiene("https://www.hybrx.it").getOrder())
                .isLessThan(config.forwardedHeaders().getOrder());
    }
}
