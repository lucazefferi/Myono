package app.myono.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The tab the home opens on (14/12): the one the address asks for, or the one that holds the sheet or fold the address
 * opens, so that a sheet sent open without the script is never inside a hidden tab; «Oggi» for anything else.
 */
class TheHomeOpensOnItsTabTest {

    @Test
    @DisplayName("la scheda chiesta, quella del foglio che si apre, e «Oggi» per il resto")
    void theTab() {
        assertThat(DashboardController.homeTab(Map.of("tab", "feed"))).isEqualTo("feed");
        assertThat(DashboardController.homeTab(Map.of("tab", "nessuna"))).isEqualTo("oggi");
        assertThat(DashboardController.homeTab(Map.of())).isEqualTo("oggi");
        assertThat(DashboardController.homeTab(Map.of("pasto", ""))).isEqualTo("alimentazione");
        assertThat(DashboardController.homeTab(Map.of("seduta", "x", "foglio", "quando"))).isEqualTo("piano");
        assertThat(DashboardController.homeTab(Map.of("inserisci", ""))).isEqualTo("allenamenti");
        assertThat(DashboardController.HOME_TABS).containsExactly("oggi", "feed", "allenamenti", "piano", "alimentazione");
    }
}
