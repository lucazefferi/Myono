package app.myono.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Chi progetta le schede ragiona a {@code medium} di partenza, con un tetto più alto solo per lui (05/12). Dal 04/12
 * ragionava ad alto, e in produzione sette proposte si sono fermate al tetto dell'uscita (5.000 della scheda più 8.000 del
 * ragionamento) dopo 78-94 secondi: il ragionamento si mangiava lo spazio, il JSON arrivava a metà e la pagina diceva «Myono
 * non è riuscito a scrivere una scheda utilizzabile» (Davide, 05/12: «fai tu la scheda utilizzando pesi liberi per
 * pettorali, spalle e schiena, niente»).
 */
class TheGymCardsFitTheirReplyTest {

    /** Il ritmo più lento misurato in produzione il 05/12: 13.000 token in 94 secondi. */
    private static final int TOKENS_PER_SECOND = 138;

    @Test
    @DisplayName("chi progetta le schede ragiona a medium di partenza, la lettura della foto resta alta")
    void theDesignerReasonsAtMedium() throws Exception {
        assertThat(GymDesigner.CARDS_REASONING).isEqualTo("medium");
        String properties = Files.readString(Path.of("src/main/resources/application.properties"));
        assertThat(properties)
                .contains("app.ai.reasoning.cards-design=${APP_AI_REASONING_CARDS_DESIGN:medium}")
                .contains("app.ai.reasoning.cards=${APP_AI_REASONING_CARDS:high}");
    }

    @Test
    @DisplayName("il tetto delle schede è più alto di prima, e la risposta al tetto sta nell'attesa del modello")
    void theCapIsHigherAndStillFitsTheWait() {
        assertThat(GymDesigner.MAX_REPLY_TOKENS).isGreaterThan(5000);
        int most = GymDesigner.MAX_REPLY_TOKENS + 8000;
        assertThat(most / TOKENS_PER_SECOND)
                .isLessThanOrEqualTo((int) app.myono.config.AiConfig.REASONING_READ_TIMEOUT.toSeconds());
    }
}
