package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.myono.model.PlanInForce;
import app.myono.service.PlanFeatures.Feature;

/**
 * Cosa può ogni piano (22/11, lotto 6): la tabella della decisione 2026-11-21 (7) e i piani della (6), in una classe sola.
 * Il Gratuito non ha niente di questo elenco, il Pro e la prova tutto, «Senza limiti» tutto. Fino al 24/11 i piani gara
 * erano del Premium, che non c'è più (DA-FARE §107).
 */
class PlanFeaturesTest {

    @Test
    @DisplayName("il Gratuito non ha nessuna funzione dell'elenco; Pro, prova e Senza limiti tutte, i piani gara compresi")
    void theTable() {
        for (Feature feature : Feature.values()) {
            assertThat(PlanFeatures.allows(PlanInForce.FREE, feature)).as("Gratuito, %s", feature).isFalse();
            for (PlanInForce plan : TestPlans.FROM_PRO) {
                assertThat(PlanFeatures.allows(plan, feature)).as("%s, %s", plan, feature).isTrue();
            }
        }
        assertThat(PlanFeatures.allows((PlanInForce) null, Feature.HOME_COMMENTS)).as("un piano che manca è il lato chiuso").isFalse();
    }

    @Test
    @DisplayName("il piano è quello in vigore dell'atleta, e un template legge i nomi")
    void asAPageReadsIt() {
        UUID athlete = UUID.randomUUID();
        assertThat(TestPlans.on(PlanInForce.FREE).allows(athlete, Feature.DIET_PLAN)).isFalse();
        assertThat(TestPlans.on(PlanInForce.TRIAL).allows(athlete, Feature.RACE_PLANS)).isTrue();
        assertThat(TestPlans.on(PlanInForce.FREE).of(athlete).allows("DIET_PLAN")).isFalse();
        assertThat(TestPlans.on(PlanInForce.PRO).of(athlete).allows("DIET_PLAN")).isTrue();
        assertThat(TestPlans.on(PlanInForce.FREE).of(athlete).allows("NON_ESISTE"))
                .as("un nome sbagliato non chiude niente: decide il server").isTrue();
        assertThat(PlanFeatures.everything().allows(athlete, Feature.RACE_PLANS)).isTrue();
    }

    @Test
    @DisplayName("ogni funzione ha la sua frase, e la frase nomina il piano che serve")
    void everyFeatureSaysItsPlan() throws Exception {
        java.util.Properties italian = new java.util.Properties();
        try (var in = new java.io.InputStreamReader(getClass().getResourceAsStream("/messages_it.properties"),
                java.nio.charset.StandardCharsets.UTF_8)) {
            italian.load(in);
        }
        for (Feature feature : Feature.values()) {
            String sentence = italian.getProperty(feature.messageKey());
            assertThat(sentence).as(feature.messageKey()).isNotBlank()
                    .contains("Pro").doesNotContain("Premium");
        }
        assertThat(PlanFeatures.PLANS_PAGE).as("non i piani di allenamento").isNotEqualTo("/piani").startsWith("/");
    }
}
