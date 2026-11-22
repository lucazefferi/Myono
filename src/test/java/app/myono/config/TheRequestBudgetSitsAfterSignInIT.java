package app.myono.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import jakarta.servlet.Filter;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.rememberme.RememberMeAuthenticationFilter;

import app.myono.DatabaseIntegrationTestBase;
import app.myono.RequiresDocker;

/**
 * Il conto delle richieste sta nella catena vera dopo l'accesso, e una volta sola (15/11, revisione).
 *
 * <p>Dopo il filtro di «Mantieni l'accesso» e dopo quello anonimo - l'atleta rientrato dal cookie è già noto - e prima
 * dell'autorizzazione; e non anche come filtro del servlet, dove girerebbe prima della sicurezza, senza atleta.
 */
@SpringBootTest
@RequiresDocker
class TheRequestBudgetSitsAfterSignInIT extends DatabaseIntegrationTestBase {

    @Autowired private FilterChainProxy security;
    @Autowired private FilterRegistrationBean<AthleteRequestBudget> disableRequestBudgetRegistration;

    @Test
    @DisplayName("dopo il «ricordami» e l'anonimo, prima dell'autorizzazione; spento come filtro del servlet")
    void afterSignIn() {
        SecurityFilterChain chain = security.getFilterChains().get(0);
        List<Class<?>> order = chain.getFilters().stream().map(Filter::getClass).<Class<?>>map(c -> c).toList();
        int budget = order.indexOf(AthleteRequestBudget.class);
        assertThat(budget).as("nella catena della sicurezza").isGreaterThanOrEqualTo(0);
        assertThat(order.indexOf(RememberMeAuthenticationFilter.class)).isLessThan(budget);
        assertThat(order.indexOf(AnonymousAuthenticationFilter.class)).isLessThan(budget);
        assertThat(order.indexOf(AuthorizationFilter.class)).isGreaterThan(budget);
        // L'uscita la risponde il LogoutFilter, prima: chi ha passato un tetto esce lo stesso (22/11, rifiuto acceso).
        assertThat(order.indexOf(org.springframework.security.web.authentication.logout.LogoutFilter.class))
                .as("l'uscita prima del conto").isBetween(0, budget - 1);
        assertThat(order.stream().filter(AthleteRequestBudget.class::equals).count()).as("una volta").isEqualTo(1);
        assertThat(disableRequestBudgetRegistration.isEnabled()).as("non anche come filtro del servlet").isFalse();
    }
}
